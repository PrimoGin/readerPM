package com.sonhoang.pikpakreader;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebResponse;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * In-app browser on GeckoView (Firefox engine), works without a PikPak login: start page with pinned
 * sites, uBlock Origin + other Firefox extensions, pop-up / redirect guard, page videos handed to the
 * app's players (play only), PikPak links opened in the app.
 */
public class BrowserActivity extends AppCompatActivity implements Gecko.Listener {

    private GeckoView geckoView;
    private GeckoSession session;
    private EditText url;
    private ImageView star;
    private ProgressBar progress;
    private TextView banner, playBtn;
    private View startPage, bar, navBox;
    private GridLayout speedDial;

    private String currentUrl = "", currentTitle = "", userAgent = "";
    private boolean canGoBack = false, fullScreen = false;
    private final List<PikPakApi.Share> pageShares = new ArrayList<>();
    private String pageCode;
    /** Video streams seen on the current page, newest first: url -> {referer, cookie}. */
    private final LinkedHashMap<String, String[]> media = new LinkedHashMap<>();
    private int blockedPopups, blockedRedirects;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_browser);
        geckoView = findViewById(R.id.web);
        url = findViewById(R.id.url);
        star = findViewById(R.id.bStar);
        progress = findViewById(R.id.pageProgress);
        banner = findViewById(R.id.banner);
        playBtn = findViewById(R.id.playInApp);
        startPage = findViewById(R.id.startPage);
        speedDial = findViewById(R.id.speedDial);
        bar = findViewById(R.id.bar);
        navBox = findViewById(R.id.navBox);

        Gecko.setListener(this);
        Gecko.setPromptHost(this);
        Gecko.setup(this);

        session = new GeckoSession(new GeckoSessionSettings.Builder()
                .usePrivateMode(false)
                .useTrackingProtection(true)
                .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .build());
        session.setContentDelegate(content);
        session.setNavigationDelegate(navigation);
        session.setProgressDelegate(progressDelegate);
        session.setPromptDelegate(new WebPrompts(this));
        session.open(Gecko.runtime(this));
        geckoView.setSession(session);
        session.getUserAgent().accept(ua -> userAgent = ua == null ? "" : ua, e -> { });

        url.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                go(url.getText().toString());
                return true;
            }
            return false;
        });
        findViewById(R.id.bReload).setOnClickListener(v -> { if (!isStartShown()) session.reload(); });
        star.setOnClickListener(v -> toggleBookmark());
        findViewById(R.id.bMenu).setOnClickListener(v -> menu());
        banner.setOnClickListener(v -> bannerClick());
        playBtn.setOnClickListener(v -> playInApp());
        playBtn.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setItems(new String[]{"▶  Phát bằng trình phát khác…", "💾  Lưu video về máy"}, (d, w) -> {
                        if (w == 0) { playWithChooser(); return; }
                        List<String> direct = new ArrayList<>();
                        for (String u : sortedMedia()) if (isDirectFile(u)) direct.add(u);
                        if (direct.isEmpty()) {
                            Toast.makeText(this, "Trang này phát dạng luồng chia nhỏ (HLS/DASH), không có file video trực tiếp để lưu",
                                    Toast.LENGTH_LONG).show();
                        } else if (direct.size() == 1) {
                            saveVideo(direct.get(0));
                        } else {
                            String[] labels = new String[direct.size()];
                            for (int i = 0; i < labels.length; i++) labels[i] = describe(direct.get(i));
                            new AlertDialog.Builder(this).setTitle("Lưu video nào?")
                                    .setItems(labels, (d2, w2) -> saveVideo(direct.get(w2))).show();
                        }
                    }).show();
            return true;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (fullScreen) session.exitFullScreen();
                else if (!isStartShown() && canGoBack) session.goBack();
                else if (!isStartShown()) showStart(true);
                else finish();
            }
        });

        String start = getIntent().getStringExtra("url");
        if (start != null && !start.isEmpty()) go(start);
        else showStart(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String u = intent.getStringExtra("url");
        if (u != null && !u.isEmpty()) go(u);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Gecko.setListener(this);
        Gecko.setPromptHost(this);
        session.setActive(true);
        NavBar.attach(this, R.id.nav_web, !fullScreen);
        if (isStartShown()) renderStart();
    }

    @Override
    protected void onPause() {
        super.onPause();
        session.setActive(false);
    }

    @Override
    protected void onDestroy() {
        geckoView.releaseSession();
        session.close();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ delegates

    private final GeckoSession.ContentDelegate content = new GeckoSession.ContentDelegate() {
        @Override
        public void onTitleChange(@NonNull GeckoSession s, @Nullable String title) {
            currentTitle = title == null ? "" : title;
            String code = JavCode.find(currentTitle);
            if (code != null) {
                pageCode = code;
                showInfoBanner();
            }
        }

        @Override
        public void onFullScreen(@NonNull GeckoSession s, boolean full) {
            fullScreen = full;
            bar.setVisibility(full ? View.GONE : View.VISIBLE);
            navBox.setVisibility(full ? View.GONE : View.VISIBLE);
            playBtn.setVisibility(full || media.isEmpty() ? View.GONE : View.VISIBLE);
            WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            if (full) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                c.hide(WindowInsetsCompat.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            } else {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                c.show(WindowInsetsCompat.Type.systemBars());
            }
        }

        /** Something the page can't show (a file): videos play in the app, extensions install, the rest is refused. */
        @Override
        public void onExternalResponse(@NonNull GeckoSession s, @NonNull WebResponse response) {
            String type = header(response.headers, "content-type");
            String u = response.uri;
            try { if (response.body != null) response.body.close(); } catch (Exception ignored) { }
            if (u.toLowerCase(Locale.ROOT).split("[?#]")[0].endsWith(".xpi")
                    || type.contains("x-xpinstall")) {
                installExtension(u);
            } else if (type.startsWith("video/") || isMedia(u)) {
                addMedia(u, currentUrl, "");
                play(u, null);
            } else {
                Toast.makeText(BrowserActivity.this, "Trình duyệt này không tải file", Toast.LENGTH_SHORT).show();
            }
        }

        /** Long press on a link, picture, video or audio. */
        @Override
        public void onContextMenu(@NonNull GeckoSession s, int screenX, int screenY,
                                  @NonNull ContextElement el) {
            contextMenu(el);
        }

        @Override
        public void onCrash(@NonNull GeckoSession s) {
            Toast.makeText(BrowserActivity.this, "Trang bị lỗi, đang tải lại…", Toast.LENGTH_SHORT).show();
            session.close();
            session.open(Gecko.runtime(BrowserActivity.this));
            if (!currentUrl.isEmpty()) session.loadUri(currentUrl);
        }
    };

    private final GeckoSession.NavigationDelegate navigation = new GeckoSession.NavigationDelegate() {
        @Override
        public void onLocationChange(@NonNull GeckoSession s, @Nullable String u,
                                     @NonNull List<GeckoSession.PermissionDelegate.ContentPermission> perms,
                                     @NonNull Boolean hasUserGesture) {
            if (u == null || u.equals("about:blank")) return;
            boolean newPage = !sameDocument(currentUrl, u);
            currentUrl = u;
            if (!url.hasFocus()) url.setText(u);
            if (newPage) resetPage();
            updateStar();
        }

        @Override
        public void onCanGoBack(@NonNull GeckoSession s, boolean can) { canGoBack = can; }

        @Nullable
        @Override
        public GeckoResult<AllowOrDeny> onLoadRequest(@NonNull GeckoSession s, @NonNull LoadRequest req) {
            String u = req.uri;
            PikPakApi.Share sh = u.contains("mypikpak.com/s/") ? PikPakApi.Share.parse(u, null) : null;
            if (sh != null) {
                openShare(sh);
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            String scheme = Uri.parse(u).getScheme();
            if (scheme != null && !scheme.startsWith("http") && !scheme.equals("about")
                    && !scheme.equals("moz-extension") && !scheme.equals("resource") && !scheme.equals("data")
                    && !scheme.equals("blob") && !scheme.equals("javascript")) {
                askLeave(u, true);   // intent:// market:// … usually ad redirects
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            if (req.target == TARGET_WINDOW_NEW) {
                // new window / pop-up: real link taps open here, the rest is dropped
                if (req.hasUserGesture && scheme != null && scheme.startsWith("http")) {
                    if (sameSite(u)) session.loadUri(u); else askLeave(u, false);
                } else {
                    blockedPopups++;
                    toastBlocked("Đã chặn cửa sổ bật lên");
                }
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            // jumping to another site without a tap (pop-under / tab-under trick): hold it
            if (Prefs.adblockOn(BrowserActivity.this) && !req.isDirectNavigation && !req.isRedirect
                    && !req.hasUserGesture && !currentUrl.isEmpty() && !sameSite(u)
                    && scheme != null && scheme.startsWith("http")) {
                blockedRedirects++;
                askLeave(u, false);
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            return GeckoResult.fromValue(AllowOrDeny.ALLOW);
        }

        @Nullable
        @Override
        public GeckoResult<GeckoSession> onNewSession(@NonNull GeckoSession s, @NonNull String uri) {
            return null;   // no extra windows
        }
    };

    private final GeckoSession.ProgressDelegate progressDelegate = new GeckoSession.ProgressDelegate() {
        @Override
        public void onPageStart(@NonNull GeckoSession s, @NonNull String u) {
            progress.setVisibility(View.VISIBLE);
            startPage.setVisibility(View.GONE);
        }

        @Override
        public void onPageStop(@NonNull GeckoSession s, boolean success) {
            progress.setVisibility(View.GONE);
        }

        @Override
        public void onProgressChange(@NonNull GeckoSession s, int p) {
            progress.setProgress(p);
            progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
        }
    };

    private static boolean sameDocument(String a, String b) {
        return a.split("#")[0].equals(b.split("#")[0]);
    }

    private void resetPage() {
        banner.setVisibility(View.GONE);
        media.clear();
        playBtn.setVisibility(View.GONE);
        pageShares.clear();
        pageCode = JavCode.find(currentUrl);
        blockedPopups = blockedRedirects = 0;
    }

    private static String header(Map<String, String> h, String name) {
        for (Map.Entry<String, String> e : h.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
                return e.getValue() == null ? "" : e.getValue().toLowerCase(Locale.ROOT);
            }
        }
        return "";
    }

    // ------------------------------------------------------------------ messages from the helper extension

    @Override
    public void onHelperMessage(JSONObject m) {
        String type = m.optString("type");
        if ("media".equals(type)) {
            addMedia(m.optString("url"), m.optString("referer"), m.optString("cookie"));
        } else if ("page".equals(type)) {
            if (!sameDocument(currentUrl, m.optString("url", currentUrl))) return;
            JSONArray links = m.optJSONArray("links");
            StringBuilder sb = new StringBuilder();
            if (links != null) for (int i = 0; i < links.length(); i++) sb.append(links.optString(i)).append('\n');
            pageShares.clear();
            pageShares.addAll(PikPakApi.Share.parseAll(sb.toString()));
            String code = JavCode.find(m.optString("title"));
            if (code != null) pageCode = code;
            showInfoBanner();
        }
    }

    private void showInfoBanner() {
        if (banner.getVisibility() == View.VISIBLE && banner.getText().toString().startsWith("⛔")) return;
        if (!pageShares.isEmpty()) {
            banner.setText("🔗  " + pageShares.size() + " link PikPak trên trang · Mở");
            banner.setVisibility(View.VISIBLE);
        } else if (pageCode != null && Prefs.metadataOn(this)) {
            banner.setText("ⓘ  Thông tin " + pageCode);
            banner.setVisibility(View.VISIBLE);
        }
    }

    /** A pop-up of an extension (uBlock Origin's panel) shown in a sheet over the page. */
    @Override
    public GeckoResult<GeckoSession> onExtensionPopup(WebExtension ext) {
        GeckoSession pop = new GeckoSession();
        pop.open(Gecko.runtime(this));
        GeckoView v = new GeckoView(this);
        v.setSession(pop);
        int h = Math.round(getResources().getDisplayMetrics().heightPixels * 0.72f);
        v.setLayoutParams(new android.view.ViewGroup.LayoutParams(-1, h));
        com.google.android.material.bottomsheet.BottomSheetDialog d =
                new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        d.setContentView(v);
        d.getBehavior().setPeekHeight(h);
        d.getBehavior().setDraggable(false);
        pop.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onCloseRequest(@NonNull GeckoSession s) { d.dismiss(); }
        });
        d.setOnDismissListener(x -> {
            v.releaseSession();
            pop.close();
            if (!isStartShown()) session.reload();   // apply changes made in the panel
        });
        d.show();
        return GeckoResult.fromValue(pop);
    }

    // ------------------------------------------------------------------ start page

    private boolean isStartShown() { return startPage.getVisibility() == View.VISIBLE; }

    private void showStart(boolean show) {
        startPage.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            url.setText("");
            playBtn.setVisibility(View.GONE);
            banner.setVisibility(View.GONE);
            star.setImageResource(R.drawable.ic_bookmark_border);
            renderStart();
        }
    }

    private void renderStart() {
        speedDial.removeAllViews();
        int w = (getResources().getDisplayMetrics().widthPixels - dp(32)) / 4;
        for (JSONObject b : Prefs.bookmarks(this)) {
            final String u = b.optString("url");
            String title = b.optString("title");
            Uri bu = Uri.parse(u);
            String host = bu.getHost() == null ? u : bu.getHost().replaceFirst("^www\\.", "");
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(dp(4), dp(10), dp(4), dp(10));
            tile.setBackgroundResource(R.drawable.bg_row);
            TextView icon = new TextView(this);
            icon.setText(host.isEmpty() ? "?" : host.substring(0, 1).toUpperCase(Locale.ROOT));
            icon.setTextColor(0xFFFFFFFF);
            icon.setTextSize(20);
            icon.setTypeface(icon.getTypeface(), android.graphics.Typeface.BOLD);
            icon.setGravity(Gravity.CENTER);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(colorFor(host));
            icon.setBackground(circle);
            tile.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
            TextView name = new TextView(this);
            name.setText(title.isEmpty() || title.equals(u) ? host : title);
            name.setTextColor(getColor(R.color.text));
            name.setTextSize(12);
            name.setGravity(Gravity.CENTER);
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setPadding(0, dp(6), 0, 0);
            tile.addView(name, new LinearLayout.LayoutParams(-1, -2));
            tile.setOnClickListener(v -> go(u));
            tile.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setMessage("Bỏ ghim " + host + "?")
                        .setPositiveButton("Bỏ ghim", (d, x) -> { Prefs.setBookmark(this, u, null, false); renderStart(); })
                        .setNegativeButton("Huỷ", null)
                        .show();
                return true;
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = w - dp(8);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            speedDial.addView(tile, lp);
        }
        ((TextView) findViewById(R.id.startHint)).setText(Prefs.bookmarks(this).isEmpty()
                ? "Gõ địa chỉ hoặc từ khoá vào thanh trên cùng. Bấm 🔖 để ghim trang vào đây."
                : "Bấm 🔖 trên thanh địa chỉ để ghim thêm trang. Nhấn giữ một ô để bỏ ghim.");
        TextView info = findViewById(R.id.adInfo);
        Gecko.runtime(this).getWebExtensionController().list().accept(list -> {
            WebExtension ubo = Gecko.find(list, Gecko.UBO_ID);
            int others = 0;
            if (list != null) for (WebExtension x : list) if (!x.isBuiltIn && !Gecko.UBO_ID.equals(x.id)) others++;
            String s = ubo == null ? "🛡 uBlock Origin: đang cài (cần mạng lần đầu)…"
                    : ubo.metaData.enabled ? "🛡 uBlock Origin " + ubo.metaData.version + " đang chặn quảng cáo"
                    : "🛡 uBlock Origin đang tắt";
            if (others > 0) s += " · " + others + " tiện ích khác";
            info.setText(s + "\nLõi trình duyệt: Firefox (GeckoView)");
        }, e -> info.setText(""));
    }

    private static int colorFor(String s) {
        int[] c = {0xFF7C5CFF, 0xFF1E88E5, 0xFF43A047, 0xFFF4511E, 0xFF8E24AA, 0xFF00897B, 0xFFE53935, 0xFF6D4C41};
        return c[Math.abs(s.hashCode() % c.length)];
    }

    // ------------------------------------------------------------------ long-press menu

    private void contextMenu(GeckoSession.ContentDelegate.ContextElement el) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        String src = el.srcUri, link = el.linkUri;
        String title = el.title != null && !el.title.isEmpty() ? el.title
                : el.altText != null && !el.altText.isEmpty() ? el.altText : null;

        if (el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE && src != null) {
            if (src.startsWith("http")) {
                labels.add("💾  Lưu ảnh vào " + DownloadService.folderName(this));
                acts.add(() -> saveImage(src));
            }
            labels.add("🖼  Mở ảnh");
            acts.add(() -> session.loadUri(src));
            labels.add("📋  Sao chép địa chỉ ảnh");
            acts.add(() -> copy(src));
        }
        if ((el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO
                || el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO)) {
            String media0 = src != null && src.startsWith("http") ? src : null;
            if (media0 == null && !media.isEmpty()) media0 = sortedMedia().get(0);   // blob: players
            final String m = media0;
            if (m != null) {
                addMedia(m, currentUrl, "");
                labels.add("▶  Phát trong app");
                acts.add(() -> play(m, null));
                if (isDirectFile(m)) {
                    labels.add("💾  Lưu video vào " + DownloadService.folderName(this));
                    acts.add(() -> saveVideo(m));
                } else {
                    labels.add("💾  Lưu video: không hỗ trợ luồng HLS/DASH (chỉ lưu file video trực tiếp)");
                    acts.add(() -> Toast.makeText(this,
                            "Video này phát dạng luồng chia nhỏ (HLS/DASH), app chỉ lưu được file video trực tiếp như Firefox",
                            Toast.LENGTH_LONG).show());
                }
                labels.add("🔗  Link video (sao chép / mở bằng trình phát khác)");
                acts.add(() -> {
                    String[] info = media.get(m);
                    PlayerLauncher.linkMenu(this, m, currentTitle, info == null ? currentUrl : info[0], userAgent,
                            info == null ? "" : info[1]);
                });
            } else {
                labels.add("▶  Video này chưa lấy được link: bấm phát trên trang trước");
                acts.add(() -> { });
            }
        }
        if (link != null && !link.isEmpty()) {
            PikPakApi.Share sh = link.contains("mypikpak.com/s/") ? PikPakApi.Share.parse(link, null) : null;
            if (sh != null) {
                labels.add("☁  Mở link PikPak trong app");
                acts.add(() -> openShare(sh));
            }
            labels.add("↗  Mở link");
            acts.add(() -> { currentUrl = link; session.loadUri(link); });
            labels.add("📋  Sao chép link");
            acts.add(() -> copy(link));
            labels.add("🔖  Ghim link vào trang đầu");
            acts.add(() -> {
                Prefs.setBookmark(this, link, title, true);
                Toast.makeText(this, "Đã ghim", Toast.LENGTH_SHORT).show();
            });
        }
        if (labels.isEmpty()) return;
        String head = title != null ? title : link != null ? link : src;
        String sub = link != null && head != link ? link : null;
        Ui.Sheet sheet = new Ui.Sheet(this).header(head != null && head.length() > 80 ? head.substring(0, 79) + "…" : head,
                sub, el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE ? src : null, ImageLoader.FULL);
        for (int i = 0; i < labels.size(); i++) sheet.add(labels.get(i), acts.get(i));
        sheet.show();
    }

    /** Same rule as Firefox's "Save Video As": only a whole video file, not a segmented stream. */
    private static boolean isDirectFile(String u) {
        String p = Uri.parse(u).getPath();
        p = p == null ? "" : p.toLowerCase(Locale.ROOT);
        return !(p.endsWith(".m3u8") || p.endsWith(".mpd") || u.toLowerCase(Locale.ROOT).contains(".m3u8?"));
    }

    private void saveVideo(String u) {
        String[] info = media.get(u);
        String referer = info != null && !info[0].isEmpty() ? info[0] : currentUrl;
        String cookie = info != null ? info[1] : "";
        String last = Uri.parse(u).getLastPathSegment();
        String ext = last != null && last.matches("(?i).*\\.(mp4|webm|mkv|mov|m4v|flv)$")
                ? last.substring(last.lastIndexOf('.')) : ".mp4";
        String base = currentTitle.isEmpty() ? (last == null ? "video" : last) : currentTitle;
        base = base.replaceAll("[\\\\/:*?\"<>|]", " ").trim();
        if (base.length() > 80) base = base.substring(0, 80).trim();
        if (!base.toLowerCase(Locale.ROOT).endsWith(ext.toLowerCase(Locale.ROOT))) base += ext;
        DownloadService.enqueueWeb(this, u, base, referer, cookie, userAgent);
        Toast.makeText(this, "Đang lưu video vào " + DownloadService.folderName(this)
                + " — xem tiến độ ở thanh thông báo", Toast.LENGTH_LONG).show();
    }

    private void copy(String text) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("link", text));
        Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show();
    }

    private void saveImage(String src) {
        String name = Uri.parse(src).getLastPathSegment();
        if (name == null || name.isEmpty()) name = "image";
        if (!name.matches("(?i).*\\.(jpe?g|png|gif|webp|bmp|avif|svg)$")) name = name + ".jpg";
        DownloadService.enqueueUrl(this, src, name, 0);
        Toast.makeText(this, "Đang lưu ảnh vào " + DownloadService.folderName(this), Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ pop-up / redirect guard

    private boolean sameSite(String link) {
        String h = Uri.parse(link).getHost();
        String cur = Uri.parse(currentUrl).getHost();
        return h != null && cur != null && AdBlock.baseDomain(h).equals(AdBlock.baseDomain(cur));
    }

    private void askLeave(String target, boolean app) {
        Uri t = Uri.parse(target);
        String where = app ? "một app khác" : (t.getHost() == null ? target : t.getHost());
        banner.setText("⛔  Trang muốn chuyển sang " + where + " · Bấm để mở");
        banner.setVisibility(View.VISIBLE);
        banner.setOnClickListener(v -> {
            banner.setVisibility(View.GONE);
            banner.setOnClickListener(x -> bannerClick());
            if (app) {
                try { startActivity(Intent.parseUri(target, Intent.URI_INTENT_SCHEME)); } catch (Exception ignored) { }
            } else {
                currentUrl = target;   // chosen by the user: not a redirect any more
                session.loadUri(target);
            }
        });
        banner.removeCallbacks(hideBanner);
        banner.postDelayed(hideBanner, 6000);
    }

    private final Runnable hideBanner = () -> {
        banner.setVisibility(View.GONE);
        banner.setOnClickListener(v -> bannerClick());
        showInfoBanner();
    };

    private long lastToast = 0;

    private void toastBlocked(String s) {
        long now = System.currentTimeMillis();
        if (now - lastToast < 4000) return;
        lastToast = now;
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ page videos -> the app's players

    static boolean isMedia(String u) {
        String p = u.toLowerCase(Locale.ROOT).split("[?#]")[0];
        if (p.endsWith(".m3u8") || p.endsWith(".mpd")) return true;
        if (p.endsWith(".mp4") || p.endsWith(".webm") || p.endsWith(".mkv") || p.endsWith(".mov")
                || p.endsWith(".m4v") || p.endsWith(".flv")) return true;
        String q = u.toLowerCase(Locale.ROOT);
        return q.contains("mime=video") || q.contains(".m3u8?");
    }

    private void addMedia(String u, String referer, String cookie) {
        if (u == null || !u.startsWith("http")) return;
        if (AdBlock.blocked(Uri.parse(u))) return;   // known ad networks' preroll clips
        String[] info = media.remove(u);
        if (info == null) info = new String[]{referer == null || referer.isEmpty() ? currentUrl : referer,
                cookie == null ? "" : cookie};
        else if (cookie != null && !cookie.isEmpty()) info[1] = cookie;
        LinkedHashMap<String, String[]> next = new LinkedHashMap<>();
        next.put(u, info);
        next.putAll(media);
        media.clear();
        int n = 0;
        for (Map.Entry<String, String[]> e : next.entrySet()) { if (n++ >= 12) break; media.put(e.getKey(), e.getValue()); }
        playBtn.setText(media.size() == 1 ? "▶  Phát trong app" : "▶  Phát trong app (" + media.size() + ")");
        playBtn.setVisibility(fullScreen ? View.GONE : View.VISIBLE);
    }

    private List<String> sortedMedia() {
        List<String> list = new ArrayList<>(media.keySet());
        list.sort((a, b) -> Integer.compare(rank(b), rank(a)));
        return list;
    }

    private void pickStream(String title, PlayerLauncher.Chosen then) {
        List<String> list = sortedMedia();
        if (list.size() == 1) { then.go(list.get(0)); return; }
        String[] labels = new String[list.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = describe(list.get(i));
        new AlertDialog.Builder(this).setTitle(title).setItems(labels, (d, w) -> then.go(list.get(w))).show();
    }

    private void playInApp() {
        if (media.isEmpty()) return;
        pickStream("Chọn luồng video", u -> play(u, null));
    }

    private void playWithChooser() {
        if (media.isEmpty()) {
            Toast.makeText(this, "Chưa thấy video nào trên trang, hãy bấm phát video trước", Toast.LENGTH_SHORT).show();
            return;
        }
        PlayerLauncher.choosePlayer(this, p -> pickStream("Chọn luồng video", u -> play(u, p)));
    }

    private static int rank(String u) {
        String p = u.toLowerCase(Locale.ROOT);
        if (p.contains("master") && p.contains(".m3u8")) return 3;
        if (p.contains(".m3u8") || p.contains(".mpd")) return 2;
        return 1;
    }

    private static String describe(String u) {
        Uri x = Uri.parse(u);
        String last = x.getLastPathSegment() == null ? "" : x.getLastPathSegment();
        String kind = u.contains(".m3u8") ? "HLS" : u.contains(".mpd") ? "DASH" : "Video";
        return kind + " · " + x.getHost() + "\n" + (last.length() > 48 ? last.substring(0, 47) + "…" : last);
    }

    /** @param player null = default from settings; VLC/Exo constant or an app's package name */
    private void play(String u, String player) {
        if (fullScreen) session.exitFullScreen();
        session.setActive(false);   // pauses the page's own player
        String[] info = media.get(u);
        String referer = info != null && !info[0].isEmpty() ? info[0] : currentUrl;
        String cookie = info != null ? info[1] : "";
        String title = currentTitle.isEmpty() ? "Video" : currentTitle;
        if (player == null) player = Prefs.player(this);
        if (Prefs.PLAYER_ASK.equals(player)) {
            PlayerLauncher.choosePlayer(this, p -> play(u, p));
            return;
        }
        if (!Prefs.PLAYER_VLC.equals(player) && !Prefs.PLAYER_EXO.equals(player)) {
            PlayerLauncher.openStreamExternal(this, u, player, title, referer, userAgent, cookie);
            return;
        }
        Class<?> target = Prefs.PLAYER_EXO.equals(player) ? PlayerActivity.class : VlcPlayerActivity.class;
        startActivity(new Intent(this, target)
                .putExtra("url", u)
                .putExtra("name", title)
                .putExtra("referer", referer)
                .putExtra("ua", userAgent)
                .putExtra("cookie", cookie)
                .putExtra("web", true));
    }

    // ------------------------------------------------------------------ navigation

    private void go(String text) {
        String t = text.trim();
        if (t.isEmpty()) return;
        String target;
        if (t.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")) target = t;
        else if (!t.contains(" ") && t.matches("^[^\\s]+\\.[a-zA-Z]{2,}(/.*)?$")) target = "https://" + t;
        else {
            try { target = "https://duckduckgo.com/?q=" + URLEncoder.encode(t, "UTF-8"); }
            catch (Exception e) { target = "https://duckduckgo.com/?q=" + t; }
        }
        url.clearFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(), 0);
        PikPakApi.Share sh = target.contains("mypikpak.com/s/") ? PikPakApi.Share.parse(target, null) : null;
        if (sh != null) { openShare(sh); return; }
        startPage.setVisibility(View.GONE);
        currentUrl = target;   // typed by the user: never treated as a redirect
        session.loadUri(target);
    }

    private void openShare(PikPakApi.Share sh) {
        Prefs.addShareLink(this, sh.id, sh.passCode, null);
        if (!App.api(this).isLoggedIn()) {
            Toast.makeText(this, "Đã lưu link. Đăng nhập PikPak (tab Thư viện) để mở.", Toast.LENGTH_LONG).show();
            return;
        }
        startActivity(new Intent(this, MainActivity.class).putExtra("share", sh));
    }

    private void bannerClick() {
        if (!pageShares.isEmpty()) {
            if (pageShares.size() == 1) { openShare(pageShares.get(0)); return; }
            String[] labels = new String[pageShares.size() + 1];
            labels[0] = "Lưu tất cả vào \"Link chia sẻ đã lưu\"";
            for (int i = 0; i < pageShares.size(); i++) labels[i + 1] = "mypikpak.com/s/" + pageShares.get(i).id;
            new AlertDialog.Builder(this)
                    .setTitle("Link PikPak trên trang")
                    .setItems(labels, (d, w) -> {
                        if (w == 0) {
                            int n = 0;
                            for (PikPakApi.Share s : pageShares) if (Prefs.addShareLink(this, s.id, s.passCode, null)) n++;
                            Toast.makeText(this, "Đã lưu " + n + " link mới", Toast.LENGTH_SHORT).show();
                        } else openShare(pageShares.get(w - 1));
                    })
                    .show();
        } else if (pageCode != null) {
            showMeta(pageCode);
        }
    }

    private void showMeta(String code) {
        Toast.makeText(this, "Đang tìm " + code + "…", Toast.LENGTH_SHORT).show();
        MetaFetcher.get(this, code, false, m -> {
            if (isFinishing()) return;
            if (m == null) {
                Toast.makeText(this, "Không tìm thấy thông tin " + code, Toast.LENGTH_SHORT).show();
                return;
            }
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            int pad = dp(18);
            box.setPadding(pad, pad / 2, pad, 0);
            ImageView cover = new ImageView(this);
            cover.setAdjustViewBounds(true);
            box.addView(cover, new LinearLayout.LayoutParams(-1, -2));
            ImageLoader.load(cover, m.cover, ImageLoader.FULL, 900);
            TextView t = new TextView(this);
            StringBuilder sb = new StringBuilder(m.displayTitle());
            if (!m.releaseDate.isEmpty()) sb.append("\n\n📅 ").append(m.releaseDate);
            if (m.runtimeMin > 0) sb.append("   ⏱ ").append(m.runtimeMin).append(" phút");
            if (!m.maker.isEmpty()) sb.append("\n🏢 ").append(m.maker);
            if (!m.actorNames().isEmpty()) sb.append("\n👤 ").append(m.actorNames());
            if (!m.displayTags().isEmpty()) sb.append("\n🏷 ").append(String.join(", ", m.displayTags()));
            t.setText(sb.toString());
            t.setTextColor(getColor(R.color.text));
            t.setTextSize(14);
            t.setPadding(0, pad / 2, 0, 0);
            box.addView(t);
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            sv.addView(box);
            new AlertDialog.Builder(this).setTitle(code).setView(sv).setPositiveButton("Đóng", null).show();
        });
    }

    private void updateStar() {
        boolean on = !currentUrl.isEmpty() && !isStartShown() && Prefs.isBookmarked(this, currentUrl);
        star.setImageResource(on ? R.drawable.ic_bookmark : R.drawable.ic_bookmark_border);
    }

    private void toggleBookmark() {
        if (currentUrl.isEmpty() || isStartShown()) return;
        boolean on = !Prefs.isBookmarked(this, currentUrl);
        Prefs.setBookmark(this, currentUrl, currentTitle, on);
        Toast.makeText(this, on ? "Đã ghim vào trang đầu" : "Đã bỏ ghim", Toast.LENGTH_SHORT).show();
        updateStar();
    }

    // ------------------------------------------------------------------ extensions

    private void installExtension(String xpiUrl) {
        Toast.makeText(this, "Đang tải tiện ích…", Toast.LENGTH_SHORT).show();
        Gecko.install(this, xpiUrl).accept(ext -> {
            if (ext != null) {
                Toast.makeText(this, "Đã cài " + ext.metaData.name, Toast.LENGTH_SHORT).show();
                if (Gecko.UBO_ID.equals(ext.id)) getSharedPreferences("settings", MODE_PRIVATE)
                        .edit().putBoolean("ubo_removed", false).apply();
            }
        }, e -> Toast.makeText(this, "Không cài được: " + (e == null ? "" : e.getMessage()), Toast.LENGTH_LONG).show());
    }

    /** "addons.mozilla.org/…/addon/ublock-origin/" or a plain name -> the latest .xpi of that add-on. */
    static String xpiFor(String text) {
        String t = text.trim();
        if (t.toLowerCase(Locale.ROOT).contains(".xpi")) return t;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("/addon/([^/?#]+)").matcher(t);
        String slug = m.find() ? m.group(1) : t.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "-");
        if (slug.isEmpty()) return null;
        return "https://addons.mozilla.org/firefox/downloads/latest/" + slug + "/latest.xpi";
    }

    private void extensionsDialog() {
        Gecko.runtime(this).getWebExtensionController().list().accept(list -> {
            List<WebExtension> exts = new ArrayList<>();
            if (list != null) for (WebExtension x : list) if (!x.isBuiltIn) exts.add(x);
            List<String> labels = new ArrayList<>();
            for (WebExtension x : exts) {
                labels.add((x.metaData.enabled ? "🧩  " : "⏸  ") + x.metaData.name
                        + (x.metaData.version == null ? "" : "  " + x.metaData.version)
                        + (x.metaData.enabled ? "" : " (đang tắt)"));
            }
            labels.add("＋  Cài thêm tiện ích…");
            labels.add("🌐  Mở kho tiện ích Firefox (addons.mozilla.org)");
            new AlertDialog.Builder(this)
                    .setTitle("Tiện ích mở rộng")
                    .setItems(labels.toArray(new String[0]), (d, w) -> {
                        if (w < exts.size()) extensionMenu(exts.get(w));
                        else if (w == exts.size()) askInstall();
                        else go("https://addons.mozilla.org/android/");
                    })
                    .show();
        }, e -> Toast.makeText(this, "Không đọc được danh sách tiện ích", Toast.LENGTH_SHORT).show());
    }

    private void extensionMenu(WebExtension x) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        WebExtension.Action action = Gecko.ACTIONS.get(x.id);
        if (action != null && x.metaData.enabled) {
            labels.add("▣  Mở bảng điều khiển (trên trang này)");
            acts.add(action::click);
        }
        if (x.metaData.optionsPageUrl != null && !x.metaData.optionsPageUrl.isEmpty()) {
            labels.add("⚙  Cài đặt của tiện ích");
            acts.add(() -> { startPage.setVisibility(View.GONE); session.loadUri(x.metaData.optionsPageUrl); });
        }
        labels.add(x.metaData.enabled ? "⏸  Tắt" : "▶  Bật");
        acts.add(() -> {
            GeckoResult<WebExtension> r = x.metaData.enabled
                    ? Gecko.runtime(this).getWebExtensionController().disable(x, org.mozilla.geckoview.WebExtensionController.EnableSource.USER)
                    : Gecko.runtime(this).getWebExtensionController().enable(x, org.mozilla.geckoview.WebExtensionController.EnableSource.USER);
            r.accept(ext -> { if (!isStartShown()) session.reload(); else renderStart(); }, e -> { });
        });
        labels.add("↻  Cập nhật");
        acts.add(() -> Gecko.runtime(this).getWebExtensionController().update(x).accept(
                ext -> Toast.makeText(this, ext == null ? "Đã là bản mới nhất" : "Đã cập nhật", Toast.LENGTH_SHORT).show(),
                e -> Toast.makeText(this, "Chưa cập nhật được", Toast.LENGTH_SHORT).show()));
        labels.add("🗑  Gỡ");
        acts.add(() -> new AlertDialog.Builder(this)
                .setMessage("Gỡ " + x.metaData.name + "?")
                .setPositiveButton("Gỡ", (d, w) -> Gecko.runtime(this).getWebExtensionController().uninstall(x).accept(v -> {
                    if (Gecko.UBO_ID.equals(x.id)) getSharedPreferences("settings", MODE_PRIVATE)
                            .edit().putBoolean("ubo_removed", true).apply();
                    Toast.makeText(this, "Đã gỡ", Toast.LENGTH_SHORT).show();
                    if (isStartShown()) renderStart();
                }, e -> { }))
                .setNegativeButton("Huỷ", null)
                .show());
        new AlertDialog.Builder(this)
                .setTitle(x.metaData.name)
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .show();
    }

    private void askInstall() {
        EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setHint("vd: darkreader hoặc link addons.mozilla.org/…");
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(in);
        new AlertDialog.Builder(this)
                .setTitle("Cài tiện ích Firefox")
                .setMessage("Dán link trang tiện ích trên addons.mozilla.org, hoặc tên ngắn của nó (phần sau /addon/ trong link).")
                .setView(box)
                .setPositiveButton("Cài", (d, w) -> {
                    String x = xpiFor(in.getText().toString());
                    if (x != null) installExtension(x);
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    private void openUboPanel() {
        WebExtension.Action a = Gecko.ACTIONS.get(Gecko.UBO_ID);
        if (a != null) a.click();
        else Toast.makeText(this, "uBlock Origin chưa sẵn sàng (đang cài hoặc đang tắt)", Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ menu

    private void menu() {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        labels.add("🏠  Trang đầu");
        acts.add(() -> showStart(true));
        if (!isStartShown()) {
            labels.add("🛡  uBlock Origin cho trang này (bật/tắt, số đã chặn)");
            acts.add(this::openUboPanel);
            if (blockedPopups + blockedRedirects > 0) {
                labels.add("⛔  App đã chặn: " + blockedPopups + " cửa sổ bật lên, " + blockedRedirects + " chuyển hướng");
                acts.add(() -> { });
            }
            if (!media.isEmpty()) {
                labels.add("🔗  Link video trên trang");
                acts.add(() -> pickStream("Chọn luồng video", u -> {
                    String[] info = media.get(u);
                    PlayerLauncher.linkMenu(this, u, currentTitle, info == null ? currentUrl : info[0], userAgent,
                            info == null ? "" : info[1]);
                }));
            }
            labels.add("▶  Phát video bằng trình phát khác… (MX, Just Player…)");
            acts.add(this::playWithChooser);
            String host = Uri.parse(currentUrl).getHost();
            if (host != null && host.endsWith("addons.mozilla.org") && currentUrl.contains("/addon/")) {
                labels.add("🧩  Cài tiện ích đang xem");
                acts.add(() -> { String x = xpiFor(currentUrl); if (x != null) installExtension(x); });
            }
            labels.add("⇱  Mở bằng trình duyệt ngoài");
            acts.add(() -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl))); }
                catch (Exception ignored) { }
            });
        }
        labels.add("🧩  Tiện ích mở rộng…");
        acts.add(this::extensionsDialog);
        labels.add((Prefs.adblockOn(this) ? "✓" : "○") + "  Chặn cửa sổ bật lên & chuyển hướng lạ");
        acts.add(() -> {
            Prefs.setAdblockOn(this, !Prefs.adblockOn(this));
            Toast.makeText(this, Prefs.adblockOn(this) ? "Đã bật" : "Đã tắt", Toast.LENGTH_SHORT).show();
        });
        labels.add("⚙  Cài đặt");
        acts.add(() -> SettingsDialog.show(this, null));
        new AlertDialog.Builder(this)
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .show();
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
