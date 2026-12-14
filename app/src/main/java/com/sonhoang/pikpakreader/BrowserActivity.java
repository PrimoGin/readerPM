package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Message;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-app browser (works without a PikPak login): start page with pinned sites, ad / pop-up / redirect
 * blocking, page videos handed to the app's players (play only), PikPak links opened in the app.
 */
public class BrowserActivity extends AppCompatActivity {

    private WebView web;
    private EditText url;
    private ImageView star;
    private ProgressBar progress;
    private TextView banner, playBtn;
    private View startPage;
    private GridLayout speedDial;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;

    private final List<PikPakApi.Share> pageShares = new ArrayList<>();
    private String pageCode;
    /** Video streams seen on the current page (newest first). */
    private final LinkedHashSet<String> media = new LinkedHashSet<>();
    /** Things blocked on the current page: requests, pop-ups, redirects, overlays. */
    private final AtomicInteger blockedReq = new AtomicInteger();
    private int blockedPopups, blockedRedirects, removedOverlays;
    /** Host of the page being shown, read from any thread. */
    private volatile String pageHost = "";
    private volatile boolean adblockHere = true;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_browser);
        web = findViewById(R.id.web);
        url = findViewById(R.id.url);
        star = findViewById(R.id.bStar);
        progress = findViewById(R.id.pageProgress);
        banner = findViewById(R.id.banner);
        playBtn = findViewById(R.id.playInApp);
        startPage = findViewById(R.id.startPage);
        speedDial = findViewById(R.id.speedDial);
        AdBlock.init(this);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        // pop-ups are created as separate windows and then thrown away (see onCreateWindow)
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void video(String src) { App.MAIN.post(() -> addMedia(src)); }

            @JavascriptInterface
            public void cleaned(int n) { App.MAIN.post(() -> removedOverlays += n); }
        }, "PikPakReader");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (adblockHere && Prefs.adblockOn(BrowserActivity.this) && !req.isForMainFrame()
                        && AdBlock.blocked(u)) {
                    blockedReq.incrementAndGet();
                    return AdBlock.empty();
                }
                String s = u.toString();
                if (isMedia(s)) App.MAIN.post(() -> addMedia(s));
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                if (!req.isForMainFrame()) return false;
                String u = req.getUrl().toString();
                PikPakApi.Share sh = u.contains("mypikpak.com/s/") ? PikPakApi.Share.parse(u, null) : null;
                if (sh != null) {
                    openShare(sh);
                    return true;
                }
                String scheme = req.getUrl().getScheme();
                if (scheme != null && !scheme.startsWith("http")) {
                    // intent:// market:// … are almost always ad redirects inside a browser: ask first
                    askLeave(u, true);
                    return true;
                }
                return blockRedirect(req);
            }

            @Override
            public void onPageStarted(WebView view, String u, Bitmap favicon) {
                Uri pu = Uri.parse(u);
                pageHost = pu.getHost() == null ? "" : pu.getHost();
                adblockHere = !AdBlock.allowedSite(BrowserActivity.this, pageHost);
                if (!url.hasFocus()) url.setText(u);
                banner.setVisibility(View.GONE);
                media.clear();
                playBtn.setVisibility(View.GONE);
                pageShares.clear();
                pageCode = null;
                blockedReq.set(0);
                blockedPopups = blockedRedirects = removedOverlays = 0;
                startPage.setVisibility(View.GONE);
                updateStar();
            }

            @Override
            public void onPageFinished(WebView view, String u) {
                if (!url.hasFocus()) url.setText(u);
                updateStar();
                if (adblockHere && Prefs.adblockOn(BrowserActivity.this)) {
                    view.evaluateJavascript("(function(){var s=document.createElement('style');s.textContent="
                            + JSONObject.quote(AdBlock.HIDE_CSS) + ";(document.head||document.documentElement)"
                            + ".appendChild(s);})()", null);
                    view.evaluateJavascript(AdBlock.CLEANUP_JS, null);
                }
                view.evaluateJavascript("(function(){if(window.__ppr)return;window.__ppr=1;"
                        + "document.addEventListener('play',function(e){var v=e.target;"
                        + "if(v&&v.currentSrc&&v.currentSrc.indexOf('blob:')!==0)PikPakReader.video(v.currentSrc);},true);"
                        + "document.querySelectorAll('video,video source').forEach(function(v){var s=v.currentSrc||v.src;"
                        + "if(s&&s.indexOf('blob:')!==0&&s.indexOf('http')===0)PikPakReader.video(s);});})()", null);
                scanPage();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
                progress.setProgress(p);
            }

            /** Pop-up / new window: open real "new tab" links in place, drop everything else. */
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                WebView.HitTestResult hit = view.getHitTestResult();
                int t = hit == null ? 0 : hit.getType();
                String link = hit == null ? null : hit.getExtra();
                boolean tappedLink = t == WebView.HitTestResult.SRC_ANCHOR_TYPE
                        || t == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE;
                if (isUserGesture && tappedLink && link != null && link.startsWith("http")
                        && !(adblockHere && AdBlock.blocked(Uri.parse(link)))) {
                    if (sameSite(link)) view.loadUrl(link);
                    else askLeave(link, false);
                } else {
                    blockedPopups++;
                    toastBlocked("Đã chặn cửa sổ bật lên");
                }
                return false;
            }

            @Override
            public void onShowCustomView(View v, CustomViewCallback cb) {   // full-screen video
                if (customView != null) { cb.onCustomViewHidden(); return; }
                customView = v;
                customCallback = cb;
                FrameLayout decor = (FrameLayout) getWindow().getDecorView();
                decor.addView(v, new FrameLayout.LayoutParams(-1, -1));
                v.setBackgroundColor(0xFF000000);
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), decor);
                c.hide(WindowInsetsCompat.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }

            @Override
            public void onHideCustomView() {
                if (customView == null) return;
                ((ViewGroup) getWindow().getDecorView()).removeView(customView);
                customView = null;
                if (customCallback != null) customCallback.onCustomViewHidden();
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                        .show(WindowInsetsCompat.Type.systemBars());
            }
        });

        // no downloads in this browser: a video link is played in the app instead
        web.setDownloadListener((u, ua, disposition, mime, length) -> {
            if ((mime != null && mime.startsWith("video/")) || isMedia(u)) {
                addMedia(u);
                play(u, null);
            } else {
                Toast.makeText(this, "Trình duyệt này không tải file", Toast.LENGTH_SHORT).show();
            }
        });

        url.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                go(url.getText().toString());
                return true;
            }
            return false;
        });
        findViewById(R.id.bReload).setOnClickListener(v -> { if (!isStartShown()) web.reload(); });
        star.setOnClickListener(v -> toggleBookmark());
        findViewById(R.id.bMenu).setOnClickListener(v -> menu());
        banner.setOnClickListener(v -> bannerClick());
        playBtn.setOnClickListener(v -> playInApp());
        playBtn.setOnLongClickListener(v -> { playWithChooser(); return true; });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (customView != null) web.getWebChromeClient().onHideCustomView();
                else if (!isStartShown() && web.canGoBack()) web.goBack();
                else if (!isStartShown()) showStart(true);
                else finish();
            }
        });

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
            if (web.getUrl() == null) showStart(true); else startPage.setVisibility(View.GONE);
        } else {
            String start = getIntent().getStringExtra("url");
            if (start != null && !start.isEmpty()) go(start);
            else showStart(true);
        }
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
        web.onResume();
        NavBar.attach(this, R.id.nav_web, true);
        if (isStartShown()) renderStart();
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
        long upd = AdBlock.updatedAt(this);
        ((TextView) findViewById(R.id.adInfo)).setText(!Prefs.adblockOn(this) ? "Chặn quảng cáo: đang tắt"
                : "🛡 Chặn quảng cáo: " + String.format(Locale.ROOT, "%,d", AdBlock.count()) + " tên miền"
                + (upd == 0 ? " (đang tải danh sách lớn…)"
                : " · cập nhật " + android.text.format.DateFormat.format("dd/MM", upd)));
    }

    private static int colorFor(String s) {
        int[] c = {0xFF7C5CFF, 0xFF1E88E5, 0xFF43A047, 0xFFF4511E, 0xFF8E24AA, 0xFF00897B, 0xFFE53935, 0xFF6D4C41};
        return c[Math.abs(s.hashCode() % c.length)];
    }

    // ------------------------------------------------------------------ blocking helpers

    private boolean sameSite(String link) {
        String h = Uri.parse(link).getHost();
        return h != null && AdBlock.baseDomain(h).equals(AdBlock.baseDomain(pageHost));
    }

    /**
     * Stop the page from jumping to another site on its own (pop-under trick). Real link taps go through;
     * anything else that sends you elsewhere is held and shown in a banner.
     */
    private boolean blockRedirect(WebResourceRequest req) {
        if (!adblockHere || !Prefs.adblockOn(this) || pageHost.isEmpty()) return false;
        String u = req.getUrl().toString();
        if (sameSite(u)) return false;
        if (AdBlock.blocked(req.getUrl())) {
            blockedRedirects++;
            toastBlocked("Đã chặn chuyển hướng quảng cáo");
            return true;
        }
        WebView.HitTestResult hit = web.getHitTestResult();
        int t = hit == null ? 0 : hit.getType();
        boolean tappedLink = t == WebView.HitTestResult.SRC_ANCHOR_TYPE
                || t == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE;
        if (req.hasGesture() && tappedLink) return false;
        blockedRedirects++;
        askLeave(u, false);
        return true;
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
                pageHost = t.getHost() == null ? "" : t.getHost();   // user chose it: allow this jump
                web.loadUrl(target);
            }
        });
        banner.removeCallbacks(hideBanner);
        banner.postDelayed(hideBanner, 6000);
    }

    private final Runnable hideBanner = () -> {
        banner.setVisibility(View.GONE);
        banner.setOnClickListener(v -> bannerClick());
        if (!pageShares.isEmpty() || pageCode != null) scanPage();
    };

    private long lastToast = 0;

    private void toastBlocked(String s) {
        long now = System.currentTimeMillis();
        if (now - lastToast < 4000) return;
        lastToast = now;
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ play page video in the app's player

    static boolean isMedia(String u) {
        String p = u.toLowerCase(Locale.ROOT).split("[?#]")[0];
        if (p.endsWith(".m3u8") || p.endsWith(".mpd")) return true;
        if (p.endsWith(".mp4") || p.endsWith(".webm") || p.endsWith(".mkv") || p.endsWith(".mov")
                || p.endsWith(".m4v") || p.endsWith(".flv")) return true;
        String q = u.toLowerCase(Locale.ROOT);
        return q.contains("mime=video") || q.contains(".m3u8?");
    }

    private void addMedia(String u) {
        if (u == null || !u.startsWith("http")) return;
        if (Prefs.adblockOn(this) && adblockHere && AdBlock.blocked(Uri.parse(u))) return;
        if (media.contains(u)) return;
        LinkedHashSet<String> next = new LinkedHashSet<>();
        next.add(u);
        next.addAll(media);
        media.clear();
        int n = 0;
        for (String x : next) { if (n++ >= 12) break; media.add(x); }
        playBtn.setText(media.size() == 1 ? "▶  Phát trong app" : "▶  Phát trong app (" + media.size() + ")");
        playBtn.setVisibility(View.VISIBLE);
    }

    private List<String> sortedMedia() {
        List<String> list = new ArrayList<>(media);
        list.sort((a, b) -> Integer.compare(rank(b), rank(a)));
        return list;
    }

    private void playInApp() {
        if (media.isEmpty()) return;
        List<String> list = sortedMedia();
        if (list.size() == 1) { play(list.get(0), null); return; }
        String[] labels = new String[list.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = describe(list.get(i));
        new AlertDialog.Builder(this)
                .setTitle("Chọn luồng video")
                .setItems(labels, (d, w) -> play(list.get(w), null))
                .show();
    }

    private void playWithChooser() {
        if (media.isEmpty()) {
            Toast.makeText(this, "Chưa thấy video nào trên trang, hãy bấm phát video trước", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> list = sortedMedia();
        PlayerLauncher.choosePlayer(this, p -> {
            if (list.size() == 1) { play(list.get(0), p); return; }
            String[] labels = new String[list.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = describe(list.get(i));
            new AlertDialog.Builder(this)
                    .setTitle("Chọn luồng video")
                    .setItems(labels, (d, w) -> play(list.get(w), p))
                    .show();
        });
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
        web.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){try{v.pause()}catch(e){}})", null);
        if (customView != null) web.getWebChromeClient().onHideCustomView();
        String referer = web.getUrl() == null ? "" : web.getUrl();
        String ua = web.getSettings().getUserAgentString();
        String cookie = CookieManager.getInstance().getCookie(u);
        String title = web.getTitle() == null ? "Video" : web.getTitle();
        if (player == null) player = Prefs.player(this);
        if (Prefs.PLAYER_ASK.equals(player)) {
            PlayerLauncher.choosePlayer(this, p -> play(u, p));
            return;
        }
        if (!Prefs.PLAYER_VLC.equals(player) && !Prefs.PLAYER_EXO.equals(player)) {
            playExternal(u, player, title, referer, ua, cookie);
            return;
        }
        Class<?> target = Prefs.PLAYER_EXO.equals(player) ? PlayerActivity.class : VlcPlayerActivity.class;
        startActivity(new Intent(this, target)
                .putExtra("url", u)
                .putExtra("name", title)
                .putExtra("referer", referer)
                .putExtra("ua", ua)
                .putExtra("cookie", cookie));
    }

    /** Installed player (MX Player, Just Player…) with the page's headers in MX Player's intent format. */
    private void playExternal(String u, String pkg, String title, String referer, String ua, String cookie) {
        String mime = u.contains(".m3u8") ? "application/x-mpegURL" : u.contains(".mpd") ? "application/dash+xml" : "video/*";
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse(u), mime);
        i.setPackage(pkg);
        i.putExtra("title", title);
        List<String> h = new ArrayList<>();
        if (referer != null && !referer.isEmpty()) { h.add("Referer"); h.add(referer); }
        if (ua != null && !ua.isEmpty()) { h.add("User-Agent"); h.add(ua); }
        if (cookie != null && !cookie.isEmpty()) { h.add("Cookie"); h.add(cookie); }
        if (!h.isEmpty()) i.putExtra("headers", h.toArray(new String[0]));
        try {
            startActivity(i);
        } catch (Exception e) {
            try {
                i.setDataAndType(Uri.parse(u), "video/*");
                startActivity(i);
            } catch (Exception e2) {
                Toast.makeText(this, "Không mở được bằng app này", Toast.LENGTH_SHORT).show();
            }
        }
    }

    // ------------------------------------------------------------------ navigation

    private void go(String text) {
        String t = text.trim();
        if (t.isEmpty()) return;
        String target;
        if (t.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")) target = t;
        else if (!t.contains(" ") && t.matches("^[^\\s]+\\.[a-zA-Z]{2,}(/.*)?$")) target = "https://" + t;
        else {
            try { target = "https://duckduckgo.com/?q=" + URLEncoder.encode(t, "UTF-8"); }
            catch (Exception e) { target = "https://duckduckgo.com/?q=" + t; }
        }
        url.clearFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(), 0);
        PikPakApi.Share sh = target.contains("mypikpak.com/s/") ? PikPakApi.Share.parse(target, null) : null;
        if (sh != null) { openShare(sh); return; }
        Uri tu = Uri.parse(target);
        pageHost = tu.getHost() == null ? "" : tu.getHost();   // typed by the user: never a "redirect"
        startPage.setVisibility(View.GONE);
        web.loadUrl(target);
    }

    private void openShare(PikPakApi.Share sh) {
        Prefs.addShareLink(this, sh.id, sh.passCode, null);
        if (!App.api(this).isLoggedIn()) {
            Toast.makeText(this, "Đã lưu link. Đăng nhập PikPak (tab Thư viện) để mở.", Toast.LENGTH_LONG).show();
            return;
        }
        startActivity(new Intent(this, MainActivity.class).putExtra("share", sh));
    }

    /** Find PikPak share links on the page and a movie code in the title. */
    private void scanPage() {
        String js = "(function(){var o=[];document.querySelectorAll('a[href*=\"mypikpak.com/s/\"]')"
                + ".forEach(function(a){o.push(a.href)});"
                + "var t=document.body?document.body.innerText:'';var m=t.match(/https?:\\/\\/mypikpak\\.com\\/s\\/[A-Za-z0-9_-]+/g);"
                + "if(m)o=o.concat(m);return JSON.stringify({links:o,title:document.title||''});})()";
        web.evaluateJavascript(js, r -> {
            try {
                String raw = new JSONArray("[" + r + "]").getString(0);
                JSONObject o = new JSONObject(raw);
                pageShares.clear();
                pageShares.addAll(PikPakApi.Share.parseAll(o.optJSONArray("links") == null ? ""
                        : o.optJSONArray("links").join("\n").replace("\\/", "/")));
                pageCode = JavCode.find(o.optString("title"));
                if (pageCode == null) pageCode = JavCode.find(String.valueOf(web.getUrl()));
                if (!pageShares.isEmpty()) {
                    banner.setText("🔗  " + pageShares.size() + " link PikPak trên trang · Mở");
                    banner.setVisibility(View.VISIBLE);
                } else if (pageCode != null && Prefs.metadataOn(this)) {
                    banner.setText("ⓘ  Thông tin " + pageCode);
                    banner.setVisibility(View.VISIBLE);
                }
            } catch (Exception ignored) { }
        });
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
        String u = web.getUrl();
        boolean on = u != null && !isStartShown() && Prefs.isBookmarked(this, u);
        star.setImageResource(on ? R.drawable.ic_bookmark : R.drawable.ic_bookmark_border);
    }

    private void toggleBookmark() {
        String u = web.getUrl();
        if (u == null || isStartShown()) return;
        boolean on = !Prefs.isBookmarked(this, u);
        Prefs.setBookmark(this, u, web.getTitle(), on);
        Toast.makeText(this, on ? "Đã ghim vào trang đầu" : "Đã bỏ ghim", Toast.LENGTH_SHORT).show();
        updateStar();
    }

    private void menu() {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        labels.add("🏠  Trang đầu");
        acts.add(() -> showStart(true));
        if (!isStartShown()) {
            int total = blockedReq.get() + blockedPopups + blockedRedirects + removedOverlays;
            labels.add("🛡  Đã chặn trên trang này: " + total);
            acts.add(() -> new AlertDialog.Builder(this)
                    .setTitle("Đã chặn trên trang này")
                    .setMessage("Quảng cáo & theo dõi: " + blockedReq.get()
                            + "\nCửa sổ bật lên: " + blockedPopups
                            + "\nChuyển hướng: " + blockedRedirects
                            + "\nLớp phủ che video: " + removedOverlays)
                    .setPositiveButton("Đóng", null).show());
            boolean allowed = AdBlock.allowedSite(this, pageHost);
            labels.add(allowed ? "🛡  Bật lại chặn quảng cáo cho " + AdBlock.baseDomain(pageHost)
                    : "⚠  Tắt chặn cho " + AdBlock.baseDomain(pageHost) + " (nếu trang bị lỗi)");
            acts.add(() -> {
                AdBlock.setAllowedSite(this, pageHost, !allowed);
                web.reload();
            });
            labels.add("▶  Phát video bằng trình phát khác… (MX, Just Player…)");
            acts.add(this::playWithChooser);
            labels.add("⇱  Mở bằng trình duyệt ngoài");
            acts.add(() -> {
                if (web.getUrl() != null) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(web.getUrl()))); }
                    catch (Exception ignored) { }
                }
            });
        }
        labels.add((Prefs.adblockOn(this) ? "✓" : "○") + "  Chặn quảng cáo (tất cả trang)");
        acts.add(() -> {
            Prefs.setAdblockOn(this, !Prefs.adblockOn(this));
            if (isStartShown()) renderStart(); else web.reload();
        });
        labels.add("↻  Cập nhật danh sách chặn quảng cáo");
        acts.add(() -> {
            Toast.makeText(this, "Đang tải danh sách chặn…", Toast.LENGTH_SHORT).show();
            App.bg(() -> AdBlock.update(this), n -> {
                Toast.makeText(this, "Đã cập nhật: " + String.format(Locale.ROOT, "%,d", n) + " tên miền",
                        Toast.LENGTH_LONG).show();
                if (isStartShown()) renderStart();
            }, e -> Toast.makeText(this, App.errorText(e), Toast.LENGTH_LONG).show());
        });
        labels.add("⚙  Cài đặt");
        acts.add(() -> SettingsDialog.show(this, null));
        new AlertDialog.Builder(this)
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .show();
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onPause() {
        super.onPause();
        web.onPause();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
