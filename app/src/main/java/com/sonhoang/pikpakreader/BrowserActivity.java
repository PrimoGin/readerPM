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

    /** Text the app itself just put on the clipboard (not shown back as a "page copied a link" sheet). */
    private String ownCopy;
    private String currentUrl = "", currentTitle = "", userAgent = "";
    private boolean canGoBack = false, canGoForward = false, fullScreen = false;
    private List<PikPakApi.Share> pageShares = new ArrayList<>();
    private String pageCode;
    /** Video streams seen on the current page, newest first: url -> {referer, cookie}. */
    private LinkedHashMap<String, String[]> media = new LinkedHashMap<>();
    private int blockedPopups, blockedRedirects;

    // ------------------------------------------------------------------ tabs

    /** One browser tab; the activity's page fields above belong to the active one while it is shown. */
    static class Tab {
        GeckoSession s;
        String url = "", title = "";
        boolean canBack, canFwd, start = true, desktop;
        LinkedHashMap<String, String[]> media = new LinkedHashMap<>();
        List<PikPakApi.Share> shares = new ArrayList<>();
        String code;
        int popups, redirects;
        android.graphics.Bitmap thumb;
        long used;
    }

    /** Sessions kept open at once; older tabs sleep and reload when chosen. */
    private static final int MAX_LIVE = 8;
    private final List<Tab> tabs = new ArrayList<>();
    private Tab active;
    private LinearLayout tabStrip;
    private TextView tabCount;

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

        tabStrip = findViewById(R.id.tabStrip);
        tabCount = findViewById(R.id.bTabs);
        tabCount.setBackgroundResource(0);
        tabCount.setOnClickListener(v -> tabManager());
        findViewById(R.id.bNewTab).setOnClickListener(v -> newTab(null, true));
        setupFind();
        setupPalette();
        restoreTabs();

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
        playBtn.setOnClickListener(v -> mediaSheet());
        playBtn.setOnLongClickListener(v -> {
            new Ui.Sheet(this)
                    .add(R.drawable.ic_open_in_new, "Phát bằng trình phát khác…", this::playWithChooser)
                    .add(R.drawable.ic_download, "Lưu video về máy", () -> {
                        List<String> direct = new ArrayList<>();
                        for (String u : sortedMedia()) if (isDirect(u)) direct.add(u);
                        if (direct.isEmpty()) {
                            Toast.makeText(this, "Trang này phát dạng luồng chia nhỏ (HLS/DASH), không có file video trực tiếp để lưu",
                                    Toast.LENGTH_LONG).show();
                        } else if (direct.size() == 1) {
                            saveVideo(direct.get(0));
                        } else {
                            Ui.Sheet pick = new Ui.Sheet(this).title("Lưu video nào?");
                            for (String u : direct) pick.add(R.drawable.ic_download, describe(u), () -> saveVideo(u));
                            pick.show();
                        }
                    })
                    .show();
            return true;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (findViewById(R.id.palette).getVisibility() == View.VISIBLE) hidePalette();
                else if (findViewById(R.id.findBar).getVisibility() == View.VISIBLE) closeFind();
                else if (fullScreen) session.exitFullScreen();
                else if (!isStartShown() && canGoBack) session.goBack();
                else if (!isStartShown()) showStart(true);
                else finish();
            }
        });

        String start = getIntent().getStringExtra("url");
        if (start != null && !start.isEmpty()) newTab(start, true);
        else if (active.start) showStart(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String u = intent.getStringExtra("url");
        if (u != null && !u.isEmpty()) newTab(u, true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Gecko.setListener(this);
        Gecko.setPromptHost(this);
        session.setActive(true);
        try { ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).addPrimaryClipChangedListener(clipWatch); }
        catch (Exception ignored) { }
        NavBar.attach(this, R.id.nav_web, !fullScreen);
        if (isStartShown()) renderStart();
    }

    /**
     * Pages often offer magnet / ed2k links as "Copy" buttons (script, not a real link, so a long press finds
     * nothing). When such a link lands on the clipboard while the browser is open, offer where to send it.
     */
    private final android.content.ClipboardManager.OnPrimaryClipChangedListener clipWatch = () -> {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) return;
            CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (t == null) return;
            String text = t.toString().trim();
            if (text.equals(this.ownCopy)) { this.ownCopy = null; return; }
            String low = text.toLowerCase(Locale.ROOT);
            int k = low.indexOf("magnet:?");
            if (k < 0) k = low.indexOf("ed2k://");
            if (k < 0) return;
            String link = text.substring(k).split("\\s")[0];
            if (link.length() < 20) return;
            App.MAIN.post(() -> magnetMenu(link));
        } catch (Exception ignored) { }
    };

    @Override
    protected void onPause() {
        super.onPause();
        try { ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).removePrimaryClipChangedListener(clipWatch); }
        catch (Exception ignored) { }
        session.setActive(false);
        saveTabs();
    }

    @Override
    protected void onDestroy() {
        geckoView.releaseSession();
        for (Tab t : tabs) if (t.s != null) t.s.close();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ tabs

    private GeckoSession openSession(Tab t) {
        GeckoSession s = new GeckoSession(new GeckoSessionSettings.Builder()
                .usePrivateMode(false)
                .useTrackingProtection(true)
                .userAgentMode(t.desktop ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                        : GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
                .viewportMode(t.desktop ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                        : GeckoSessionSettings.VIEWPORT_MODE_MOBILE)
                .build());
        s.setContentDelegate(new TabContent(t));
        s.setNavigationDelegate(new TabNavigation(t));
        s.setProgressDelegate(new TabProgress(t));
        s.setPromptDelegate(new WebPrompts(this));
        s.open(Gecko.runtime(this));
        return s;
    }

    /** Keep the page state of the tab being left. */
    private void stashActive() {
        if (active == null) return;
        active.url = isStartShown() ? "" : currentUrl;
        active.title = currentTitle;
        active.canBack = canGoBack;
        active.canFwd = canGoForward;
        active.start = isStartShown();
        active.media = media;
        active.shares = pageShares;
        active.code = pageCode;
        active.popups = blockedPopups;
        active.redirects = blockedRedirects;
    }

    private void captureThumb(Tab t, Runnable then) {
        if (t == null || t.start || t.s == null) { if (then != null) then.run(); return; }
        try {
            geckoView.capturePixels().accept(b -> {
                if (b != null) {
                    int w = 360, h = Math.max(1, Math.round(b.getHeight() * 360f / Math.max(1, b.getWidth())));
                    t.thumb = android.graphics.Bitmap.createScaledBitmap(b, w, h, true);
                }
                if (then != null) then.run();
            }, e -> { if (then != null) then.run(); });
        } catch (Exception e) {
            if (then != null) then.run();
        }
    }

    private void activate(Tab t) {
        if (t == active && session != null) { renderTabs(); return; }
        closeFind();
        if (active != null) {
            stashActive();
            Tab old = active;
            captureThumb(old, null);
            if (old.s != null) old.s.setActive(false);
            geckoView.releaseSession();
        }
        active = t;
        t.used = System.currentTimeMillis();
        boolean fresh = t.s == null;
        if (fresh) t.s = openSession(t);
        session = t.s;
        geckoView.setSession(session);
        session.setActive(true);
        session.getUserAgent().accept(ua -> userAgent = ua == null ? "" : ua, e -> { });

        currentUrl = t.url;
        currentTitle = t.title;
        canGoBack = t.canBack;
        canGoForward = t.canFwd;
        media = t.media;
        pageShares = t.shares;
        pageCode = t.code;
        blockedPopups = t.popups;
        blockedRedirects = t.redirects;
        progress.setVisibility(View.GONE);
        banner.setVisibility(View.GONE);
        if (t.start || t.url.isEmpty()) {
            showStart(true);
        } else {
            startPage.setVisibility(View.GONE);
            url.setText(t.url);
            if (fresh) session.loadUri(t.url);
            shownMediaCount = media.size();
            paintMediaButton();
            showInfoBanner();
        }
        updateUrlIcon();
        sleepOldTabs();
        renderTabs();
    }

    /** Close the sessions of the least recently used tabs beyond MAX_LIVE (they reload when chosen). */
    private void sleepOldTabs() {
        List<Tab> live = new ArrayList<>();
        for (Tab t : tabs) if (t.s != null && t != active) live.add(t);
        live.sort((a, b) -> Long.compare(a.used, b.used));
        while (live.size() > MAX_LIVE - 1) {
            Tab t = live.remove(0);
            t.s.close();
            t.s = null;
        }
    }

    private Tab newTab(String u, boolean show) {
        Tab t = new Tab();
        int at = active == null ? tabs.size() : tabs.indexOf(active) + 1;
        tabs.add(Math.max(0, Math.min(at, tabs.size())), t);
        if (show) {
            activate(t);
            if (u != null && !u.isEmpty()) go(u);
            else {
                showStart(true);
                url.requestFocus();
            }
        } else {
            t.url = u == null ? "" : u;
            t.start = t.url.isEmpty();
            t.title = t.url;
            renderTabs();
        }
        return t;
    }

    private void closeTab(Tab t) {
        int i = tabs.indexOf(t);
        if (i < 0) return;
        if (t == active) stashActive();
        final String u = t.url, title = t.title;
        if (t == active) {
            geckoView.releaseSession();
            active = null;
            session = null;
        }
        if (t.s != null) t.s.close();
        t.s = null;
        tabs.remove(i);
        if (tabs.isEmpty()) {
            newTab(null, true);
        } else if (active == null) {
            activate(tabs.get(Math.max(0, Math.min(i, tabs.size()) - (i >= tabs.size() ? 1 : 0))));
        } else {
            renderTabs();
        }
        if (!u.isEmpty()) {
            Ui.undoable(this, "Đã đóng thẻ " + (title.isEmpty() ? Uri.parse(u).getHost() : title),
                    () -> newTab(u, true), null);
        }
    }

    private void closeAllTabs() {
        geckoView.releaseSession();
        for (Tab t : tabs) if (t.s != null) t.s.close();
        tabs.clear();
        active = null;
        session = null;
        newTab(null, true);
    }

    private void saveTabs() {
        stashActive();
        JSONArray a = new JSONArray();
        for (Tab t : tabs) {
            try {
                JSONObject o = new JSONObject();
                o.put("url", t.url);
                o.put("title", t.title);
                o.put("desktop", t.desktop);
                a.put(o);
            } catch (Exception ignored) { }
        }
        Prefs.saveTabs(this, a.toString(), Math.max(0, tabs.indexOf(active)));
    }

    private void restoreTabs() {
        try {
            JSONArray a = new JSONArray(Prefs.tabs(this));
            for (int i = 0; i < a.length() && i < 50; i++) {
                JSONObject o = a.getJSONObject(i);
                Tab t = new Tab();
                t.url = o.optString("url");
                t.title = o.optString("title");
                t.desktop = o.optBoolean("desktop");
                t.start = t.url.isEmpty();
                tabs.add(t);
            }
        } catch (Exception ignored) { }
        if (tabs.isEmpty()) tabs.add(new Tab());
        activate(tabs.get(Math.max(0, Math.min(Prefs.tabActive(this), tabs.size() - 1))));
    }

    private static String hostOf(String u) {
        String h = Uri.parse(u == null ? "" : u).getHost();
        return h == null ? "" : h.replaceFirst("^www\\.", "");
    }

    private View favicon(String host, int size) {
        TextView f = new TextView(this);
        f.setText(host.isEmpty() ? "+" : host.substring(0, 1).toUpperCase(Locale.ROOT));
        f.setTextColor(0xFFFFFFFF);
        f.setTextSize(size > 20 ? 12 : 10);
        f.setTypeface(null, android.graphics.Typeface.BOLD);
        f.setGravity(Gravity.CENTER);
        GradientDrawable c = new GradientDrawable();
        c.setShape(GradientDrawable.OVAL);
        c.setColor(host.isEmpty() ? getColor(R.color.stroke) : colorFor(host));
        f.setBackground(c);
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return f;
    }

    private String tabLabel(Tab t) {
        boolean cur = t == active;
        String title = cur ? currentTitle : t.title;
        String u = cur ? (isStartShown() ? "" : currentUrl) : t.url;
        if (u.isEmpty()) return "Thẻ mới";
        return title == null || title.isEmpty() ? hostOf(u) : title;
    }

    private void renderTabs() {
        if (tabStrip == null) return;
        tabStrip.removeAllViews();
        View activeChip = null;
        for (Tab t : tabs) {
            boolean cur = t == active;
            LinearLayout chip = new LinearLayout(this);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackgroundResource(cur ? R.drawable.bg_tab_on : R.drawable.bg_tab);
            chip.setPadding(dp(8), dp(6), dp(cur ? 4 : 12), dp(6));
            String u = cur ? (isStartShown() ? "" : currentUrl) : t.url;
            chip.addView(favicon(hostOf(u), 18));
            TextView name = new TextView(this);
            name.setText(tabLabel(t));
            name.setTextColor(getColor(cur ? R.color.text : R.color.text2));
            name.setTextSize(13);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setMaxWidth(dp(cur ? 120 : 96));
            name.setPadding(dp(7), 0, dp(2), 0);
            chip.addView(name);
            if (cur) {
                ImageView x = new ImageView(this);
                x.setImageResource(R.drawable.ic_close);
                x.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.text2)));
                x.setPadding(dp(5), dp(5), dp(5), dp(5));
                x.setOnClickListener(v -> closeTab(t));
                chip.addView(x, new LinearLayout.LayoutParams(dp(26), dp(26)));
            }
            chip.setOnClickListener(v -> activate(t));
            chip.setOnLongClickListener(v -> { closeTab(t); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(36));
            lp.setMarginEnd(dp(6));
            tabStrip.addView(chip, lp);
            if (cur) activeChip = chip;
        }
        tabCount.setText(tabs.size() > 99 ? ":D" : String.valueOf(tabs.size()));
        tabCount.setBackground(null);
        GradientDrawable box = new GradientDrawable();
        box.setStroke(dp(1.8f), getColor(R.color.text));
        box.setCornerRadius(dp(5));
        android.graphics.drawable.InsetDrawable inset = new android.graphics.drawable.InsetDrawable(box, dp(11));
        tabCount.setBackground(inset);
        final View ac = activeChip;
        if (ac != null) findViewById(R.id.tabScroll).post(() ->
                ((android.widget.HorizontalScrollView) findViewById(R.id.tabScroll)).smoothScrollTo(
                        Math.max(0, ac.getLeft() - dp(40)), 0));
    }

    /** Grid of all tabs with their pictures. */
    private void tabManager() {
        stashActive();
        captureThumb(active, this::showTabManager);
    }

    private void showTabManager() {
        android.app.Dialog d = new android.app.Dialog(this, R.style.Theme_PikPakReader_NoBar);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(18), dp(14), dp(10), dp(10));
        TextView title = Ui.text(this, tabs.size() + " thẻ", 18, getColor(R.color.text));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView done = Ui.text(this, "Xong", 15, getColor(R.color.accent));
        done.setPadding(dp(12), dp(8), dp(12), dp(8));
        done.setOnClickListener(v -> d.dismiss());
        head.addView(done);
        root.addView(head);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        grid.setPadding(dp(10), 0, dp(10), dp(10));
        int w = (getResources().getDisplayMetrics().widthPixels - dp(20)) / 2 - dp(12);
        for (Tab t : tabs) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(getColor(R.color.surface));
            bg.setCornerRadius(dp(14));
            if (t == active) bg.setStroke(dp(2), getColor(R.color.accent));
            card.setBackground(bg);
            card.setClipToOutline(true);
            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.setPadding(dp(8), dp(6), dp(2), dp(6));
            top.addView(favicon(hostOf(t.url), 18));
            TextView name = Ui.text(this, tabLabel(t), 12, getColor(R.color.text));
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setPadding(dp(6), 0, 0, 0);
            top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            ImageView x = new ImageView(this);
            x.setImageResource(R.drawable.ic_close);
            x.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.text2)));
            x.setPadding(dp(8), dp(8), dp(8), dp(8));
            top.addView(x, new LinearLayout.LayoutParams(dp(34), dp(34)));
            card.addView(top);
            ImageView pic = new ImageView(this);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setBackgroundColor(getColor(R.color.surface2));
            if (t.thumb != null) pic.setImageBitmap(t.thumb);
            card.addView(pic, new LinearLayout.LayoutParams(-1, dp(150)));
            if (t.thumb == null) {
                TextView hint = Ui.text(this, t.url.isEmpty() ? "Trang đầu" : hostOf(t.url), 12, getColor(R.color.text2));
                hint.setGravity(Gravity.CENTER);
                hint.setPadding(0, -dp(90), 0, dp(76));
                card.addView(hint, new LinearLayout.LayoutParams(-1, -2));
            }
            card.setOnClickListener(v -> { d.dismiss(); activate(t); });
            x.setOnClickListener(v -> { d.dismiss(); closeTab(t); if (tabs.size() > 1) showTabManager(); });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = w;
            lp.setMargins(dp(6), dp(6), dp(6), dp(6));
            grid.addView(card, lp);
        }
        TextView add = Ui.text(this, "＋\nThẻ mới", 14, getColor(R.color.text2));
        add.setGravity(Gravity.CENTER);
        GradientDrawable dash = new GradientDrawable();
        dash.setCornerRadius(dp(14));
        dash.setStroke(dp(1.5f), getColor(R.color.stroke), dp(6), dp(4));
        add.setBackground(dash);
        add.setOnClickListener(v -> { d.dismiss(); newTab(null, true); });
        GridLayout.LayoutParams al = new GridLayout.LayoutParams();
        al.width = w;
        al.height = dp(196);
        al.setMargins(dp(6), dp(6), dp(6), dp(6));
        grid.addView(add, al);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(grid);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView closeAll = Ui.text(this, "Đóng tất cả thẻ", 15, 0xFFFF6B6B);
        closeAll.setGravity(Gravity.CENTER);
        closeAll.setPadding(0, dp(14), 0, dp(18));
        closeAll.setOnClickListener(v -> Ui.slideConfirm(this, "Đóng tất cả " + tabs.size() + " thẻ?", null,
                "Trượt để đóng hết", () -> { if (d.isShowing()) d.dismiss(); closeAllTabs(); }));
        root.addView(closeAll);
        d.setContentView(root);
        d.show();
    }

    private void updateUrlIcon() {
        ImageView ic = findViewById(R.id.urlIcon);
        boolean secure = !isStartShown() && currentUrl.startsWith("https://");
        ic.setImageResource(isStartShown() || currentUrl.isEmpty() ? R.drawable.ic_search
                : secure ? R.drawable.ic_lock : R.drawable.ic_info);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(
                secure ? getColor(R.color.green) : getColor(R.color.text2)));
    }

    // ------------------------------------------------------------------ per-tab delegates: the active tab
    // goes through the main delegates below, background tabs only keep their own state

    private class TabContent implements GeckoSession.ContentDelegate {
        final Tab t;
        TabContent(Tab t) { this.t = t; }

        @Override public void onTitleChange(@NonNull GeckoSession s, @Nullable String title) {
            String u = t == active ? currentUrl : t.url;
            if (title != null && !title.isEmpty() && u.startsWith("http")) Prefs.addHistory(BrowserActivity.this, u, title);
            if (t == active) content.onTitleChange(s, title);
            else t.title = title == null ? "" : title;
            renderTabs();
        }
        @Override public void onFullScreen(@NonNull GeckoSession s, boolean full) {
            if (t == active) content.onFullScreen(s, full);
        }
        @Override public void onExternalResponse(@NonNull GeckoSession s, @NonNull WebResponse r) {
            if (t == active) content.onExternalResponse(s, r);
            else try { if (r.body != null) r.body.close(); } catch (Exception ignored) { }
        }
        @Override public void onContextMenu(@NonNull GeckoSession s, int x, int y, @NonNull ContextElement el) {
            if (t == active) content.onContextMenu(s, x, y, el);
        }
        @Override public void onCrash(@NonNull GeckoSession s) {
            if (t == active) { content.onCrash(s); return; }
            s.close();
            t.s = null;   // reloads when chosen again
        }
        @Override public void onCloseRequest(@NonNull GeckoSession s) { closeTab(t); }
    }

    private class TabNavigation implements GeckoSession.NavigationDelegate {
        final Tab t;
        TabNavigation(Tab t) { this.t = t; }

        @Override public void onLocationChange(@NonNull GeckoSession s, @Nullable String u,
                                               @NonNull List<GeckoSession.PermissionDelegate.ContentPermission> perms,
                                               @NonNull Boolean gesture) {
            if (t == active) { navigation.onLocationChange(s, u, perms, gesture); updateUrlIcon(); renderTabs(); return; }
            if (u == null || u.equals("about:blank")) return;
            if (!sameDocument(t.url, u)) { t.media = new LinkedHashMap<>(); t.shares = new ArrayList<>(); t.code = JavCode.find(u); }
            t.url = u;
            t.start = false;
        }
        @Override public void onCanGoBack(@NonNull GeckoSession s, boolean can) {
            if (t == active) canGoBack = can; else t.canBack = can;
        }
        @Override public void onCanGoForward(@NonNull GeckoSession s, boolean can) {
            if (t == active) canGoForward = can; else t.canFwd = can;
        }
        @Nullable @Override public GeckoResult<AllowOrDeny> onLoadRequest(@NonNull GeckoSession s, @NonNull LoadRequest req) {
            if (t == active) return navigation.onLoadRequest(s, req);
            return GeckoResult.fromValue(req.target == TARGET_WINDOW_NEW ? AllowOrDeny.DENY : AllowOrDeny.ALLOW);
        }
        @Nullable @Override public GeckoResult<GeckoSession> onNewSession(@NonNull GeckoSession s, @NonNull String uri) {
            return null;
        }
    }

    private class TabProgress implements GeckoSession.ProgressDelegate {
        final Tab t;
        TabProgress(Tab t) { this.t = t; }
        @Override public void onPageStart(@NonNull GeckoSession s, @NonNull String u) {
            if (t == active) progressDelegate.onPageStart(s, u);
        }
        @Override public void onPageStop(@NonNull GeckoSession s, boolean ok) {
            if (t == active) progressDelegate.onPageStop(s, ok);
        }
        @Override public void onProgressChange(@NonNull GeckoSession s, int p) {
            if (t == active) progressDelegate.onProgressChange(s, p);
        }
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
            if (u.startsWith("magnet:") || u.toLowerCase(Locale.ROOT).startsWith("ed2k:")) {
                startActivity(new Intent(BrowserActivity.this, TorrentActivity.class).putExtra("magnet", u));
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
                    if (sameSite(u)) newTab(u, true); else askLeave(u, false);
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
        shownMediaCount = 0;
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
            String ref = m.optString("referer");
            if (!ref.isEmpty() && !sameDocument(currentUrl, ref)) {
                for (Tab t : tabs) {
                    if (t != active && !t.url.isEmpty() && sameDocument(t.url, ref)) {
                        String u = m.optString("url");
                        if (u.startsWith("http") && !AdBlock.blocked(Uri.parse(u))) {
                            t.media.put(u, new String[]{ref, m.optString("cookie")});
                        }
                        return;
                    }
                }
            }
            String mu = m.optString("url");
            if (m.optLong("size") > 0) mediaSize.put(mu, m.optLong("size"));
            if (m.optBoolean("stream")) streams.add(mu);
            addMedia(mu, m.optString("referer"), m.optString("cookie"));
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
        if (banner.getVisibility() == View.VISIBLE && banner.getText().toString().startsWith("Trang muốn chuyển")) return;
        if (!pageShares.isEmpty()) {
            iconText(banner, R.drawable.ic_link, pageShares.size() + " link PikPak trên trang · Mở", 0xFFFFFFFF);
            banner.setVisibility(View.VISIBLE);
        } else if (pageCode != null && Prefs.metadataOn(this)) {
            iconText(banner, R.drawable.ic_info_fill, "Thông tin " + pageCode, 0xFFFFFFFF);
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
            closeFind();
            updateUrlIcon();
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

    /** Long press (or a page's "Copy" button) on a magnet / ed2k link: NAS, PikPak, Torrent screen, other apps. */
    private void magnetMenu(String m) {
        boolean ed2k = m.toLowerCase(Locale.ROOT).startsWith("ed2k:");
        Nas q = ed2k ? null : Nas.withQb(this);
        Ui.Sheet sh = new Ui.Sheet(this).header(TorrentStream.nameOf(m), ed2k ? "Link ed2k (eMule)" : "Link magnet", null, 0);
        if (App.api(this).isLoggedIn()) {
            sh.add(R.drawable.ic_cloud, "Gửi lên PikPak (tải trên mây)", "Vào thư mục My Pack khi xong", null, false,
                    () -> App.bg(() -> { App.api(this).addOffline(m); return true; },
                            ok -> Ui.snack(this, "PikPak đã nhận link", "Xem", () ->
                                    startActivity(new Intent(this, TorrentActivity.class))),
                            e -> Ui.snack(this, "PikPak chưa nhận: " + App.errorText(e))));
        }
        if (q != null) {
            sh.add(R.drawable.ic_dns, "Gửi về qBittorrent trên " + q.name, "NAS tải, xem trong mục Torrent", null, false,
                    () -> App.bg(() -> { QBit.add(q, m); return true; },
                            ok -> Ui.snack(this, "Đã gửi về " + q.name, "Xem", () ->
                                    startActivity(new Intent(this, TorrentActivity.class))),
                            e -> Ui.snack(this, "Chưa gửi được: " + App.errorText(e))));
        }
        sh.add(R.drawable.ic_download, "Mở mục Torrent & ed2k", ed2k ? "Xem tiến độ trên PikPak" : "Chọn NAS, PikPak hoặc xem trên máy", null, false,
                () -> startActivity(new Intent(this, TorrentActivity.class).putExtra("magnet", m)));
        // other apps that open magnet links (MDM, torrent apps…)
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(m));
        for (android.content.pm.ResolveInfo ri : getPackageManager().queryIntentActivities(view, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            String name = ri.loadLabel(getPackageManager()).toString();
            sh.add(R.drawable.ic_open_in_new, "Mở bằng " + name, null, null, false, () -> {
                try { startActivity(new Intent(view).setClassName(pkg, ri.activityInfo.name)); }
                catch (Exception e) { Ui.snack(this, "Không mở được " + name); }
            });
        }
        sh.group()
                .add(R.drawable.ic_share, "Gửi link sang app khác…", "Chọn MDM hoặc app tải bất kỳ", null, false, () ->
                        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, m), "Gửi link")))
                .add(R.drawable.ic_copy, "Sao chép link", () -> copy(m));
        sh.show();
    }

    private void contextMenu(GeckoSession.ContentDelegate.ContextElement el) {
        if (el.linkUri != null && (el.linkUri.startsWith("magnet:") || el.linkUri.toLowerCase(Locale.ROOT).startsWith("ed2k:"))) {
            magnetMenu(el.linkUri);
            return;
        }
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
                labels.add("Phát trong app");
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
                labels.add("Video này chưa lấy được link: bấm phát trên trang trước");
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

    private boolean isDirect(String u) {
        return isDirectFile(u) && !streams.contains(u);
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
        ownCopy = text;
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
        iconText(banner, R.drawable.ic_block, "Trang muốn chuyển sang " + where + " · Bấm để mở", 0xFFFFFFFF);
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

    private final Map<String, Long> mediaSize = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<String> streams = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private int shownMediaCount;

    private void addMedia(String u, String referer, String cookie) {
        if (u == null || !u.startsWith("http")) return;
        if (AdBlock.blocked(Uri.parse(u))) return;   // known ad networks' preroll clips
        if (!media.containsKey(u) && isDirectFile(u) && !mediaSize.containsKey(u)) probeSize(u, referer, cookie);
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
        paintMediaButton();
    }

    /** A floating button's text with its icon in a small round badge before it. */
    private void iconText(TextView tv, int icon, String text, int color) {
        int s = Ui.dp(this, 26), pad = Ui.dp(this, 6);
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setColor((color & 0x00FFFFFF) | 0x2E000000);
        android.graphics.drawable.Drawable ic = getDrawable(icon).mutate();
        ic.setTint(color);
        android.graphics.drawable.LayerDrawable badge = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{ring, ic});
        badge.setLayerInset(1, pad, pad, pad, pad);
        badge.setBounds(0, 0, s, s);
        tv.setCompoundDrawablesRelative(badge, null, null, null);
        tv.setCompoundDrawablePadding(Ui.dp(this, 10));
        tv.setText(text);
    }

    /** The floating "video found" button, like a download manager's: count, and whether it can be saved. */
    private void paintMediaButton() {
        int direct = 0;
        for (String u : media.keySet()) if (isDirect(u)) direct++;
        boolean any = !media.isEmpty();
        iconText(playBtn, direct > 0 ? R.drawable.ic_download : R.drawable.ic_play_fill,
                (direct > 0 ? "Tải video" : "Video trên trang") + (media.size() > 1 ? " · " + media.size() : ""), getColor(R.color.on_accent));
        playBtn.setVisibility(any && !fullScreen ? View.VISIBLE : View.GONE);
        if (any && media.size() != shownMediaCount) {
            if (shownMediaCount == 0) {
                playBtn.setScaleX(.6f);
                playBtn.setScaleY(.6f);
                playBtn.setAlpha(0f);
                playBtn.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(450).setInterpolator(Fx.pop()).start();
            } else {
                Fx.popScale(playBtn);
            }
        }
        shownMediaCount = media.size();
    }

    /** File size of a direct video (HEAD, with the page's cookie), for the list. */
    private void probeSize(String u, String referer, String cookie) {
        App.bg(() -> {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(6000);
            c.setReadTimeout(6000);
            c.setInstanceFollowRedirects(true);
            if (userAgent != null) c.setRequestProperty("User-Agent", userAgent);
            if (referer != null && !referer.isEmpty()) c.setRequestProperty("Referer", referer);
            if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
            long len = c.getContentLengthLong();
            String ct = c.getContentType();
            c.disconnect();
            if (ct != null && ct.toLowerCase(Locale.ROOT).contains("mpegurl")) streams.add(u);
            return len;
        }, len -> { if (len > 0) mediaSize.put(u, len); }, e -> { });
    }

    /** Everything found on the page: saving a whole file is one tap; streams can be watched. */
    private void mediaSheet() {
        if (media.isEmpty()) return;
        List<String> list = sortedMedia();
        list.sort((a, b) -> {
            boolean da = isDirect(a), db = isDirect(b);
            if (da != db) return da ? -1 : 1;
            return Long.compare(mediaSize.getOrDefault(b, 0L), mediaSize.getOrDefault(a, 0L));
        });
        Ui.Sheet sh = new Ui.Sheet(this).header(currentTitle.isEmpty() ? "Video trên trang" : currentTitle,
                media.size() + " video tìm thấy trên trang này", null, 0);
        boolean anyStream = false;
        for (String u : list) {
            Uri x = Uri.parse(u);
            String last = x.getLastPathSegment() == null ? "" : x.getLastPathSegment();
            if (last.length() > 42) last = last.substring(0, 41) + "…";
            if (isDirect(u)) {
                Long size = mediaSize.get(u);
                String ext = last.matches("(?i).*\\.(mp4|webm|mkv|mov|m4v|flv)$") ? last.substring(last.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT) : "Video";
                sh.add(R.drawable.ic_download, ext + (size != null ? " · " + App.humanSize(size) : ""),
                        x.getHost() + (last.isEmpty() ? "" : " · " + last), "Tải", false, () -> saveVideo(u));
            } else {
                anyStream = true;
                sh.add(R.drawable.ic_play, (u.contains(".mpd") ? "DASH" : "HLS") + " · dạng luồng",
                        "Chỉ xem được, không tải trực tiếp · " + x.getHost(), "Phát", false, () -> play(u, null));
            }
        }
        sh.group()
                .add(R.drawable.ic_play, "Phát trong app", this::playInApp)
                .add(R.drawable.ic_open_in_new, "Phát bằng trình phát khác…", this::playWithChooser);
        if (anyStream) {
            sh.group().add(R.drawable.ic_info, "Vì sao luồng không tải được?",
                    "Trang phát video thành nhiều mảnh nhỏ (HLS/DASH), không có file trọn vẹn để lưu", null, false, () -> { });
        }
        sh.show();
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
            target = Prefs.searchUrl(this, t);
        }
        url.clearFocus();
        findViewById(R.id.palette).setVisibility(View.GONE);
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
            Ui.Sheet sh = new Ui.Sheet(this).title("Tiện ích mở rộng");
            if (list != null) for (WebExtension x : list) {
                if (x.isBuiltIn) continue;
                sh.add(R.drawable.ic_extension, x.metaData.name,
                        (x.metaData.version == null ? "" : "Bản " + x.metaData.version) + (x.metaData.enabled ? "" : " · đang tắt"),
                        null, false, () -> extensionMenu(x));
            }
            sh.group()
                    .add(R.drawable.ic_add, "Cài thêm tiện ích…", this::askInstall)
                    .add(R.drawable.ic_globe, "Mở kho tiện ích Firefox", "addons.mozilla.org", null, false,
                            () -> go("https://addons.mozilla.org/android/"));
            sh.show();
        }, e -> Toast.makeText(this, "Không đọc được danh sách tiện ích", Toast.LENGTH_SHORT).show());
    }

    private void extensionMenu(WebExtension x) {
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        WebExtension.Action action = Gecko.ACTIONS.get(x.id);
        if (action != null && x.metaData.enabled) {
            labels.add("🛡  Mở bảng điều khiển (trên trang này)");
            acts.add(action::click);
        }
        if (x.metaData.optionsPageUrl != null && !x.metaData.optionsPageUrl.isEmpty()) {
            labels.add("⚙  Cài đặt của tiện ích");
            acts.add(() -> { startPage.setVisibility(View.GONE); session.loadUri(x.metaData.optionsPageUrl); });
        }
        labels.add(x.metaData.enabled ? "Tắt tiện ích" : "Bật tiện ích");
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
        Ui.Sheet sh = new Ui.Sheet(this).header(x.metaData.name, x.metaData.description, null, 0);
        for (int i = 0; i < labels.size(); i++) sh.add(labels.get(i), acts.get(i));
        sh.show();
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
        stashActive();
        Gecko.runtime(this).getWebExtensionController().list().accept(this::showMenu, e -> showMenu(null));
    }

    private void showMenu(@Nullable List<WebExtension> exts) {
        boolean page = !isStartShown() && !currentUrl.isEmpty();
        List<String> extNames = new ArrayList<>();
        if (exts != null) for (WebExtension x : exts) if (!x.isBuiltIn) extNames.add(x.metaData.name);
        Ui.Sheet sh = new Ui.Sheet(this);
        sh.actions(
                new Ui.Sheet.Item(R.drawable.ic_arrow_back, "Quay lại", page && canGoBack, () -> session.goBack()),
                new Ui.Sheet.Item(R.drawable.ic_arrow_forward, "Tiến", page && canGoForward, () -> session.goForward()),
                new Ui.Sheet.Item(R.drawable.ic_share, "Chia sẻ", page, () -> {
                    Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, currentUrl);
                    startActivity(Intent.createChooser(i, "Chia sẻ trang"));
                }),
                new Ui.Sheet.Item(R.drawable.ic_refresh, "Làm mới", page, () -> session.reload()));
        if (page) {
            boolean pinned = Prefs.isBookmarked(this, currentUrl);
            sh.add(pinned ? R.drawable.ic_star : R.drawable.ic_star_border,
                    pinned ? "Bỏ ghim khỏi trang đầu" : "Ghim vào trang đầu", this::toggleBookmark);
            sh.add(R.drawable.ic_search, "Tìm trong trang", this::showFind);
            sh.toggle(R.drawable.ic_desktop, "Trang web cho máy tính", null, active.desktop, this::setDesktop);
        }
        sh.add(R.drawable.ic_extension, "Tiện ích", extNames.isEmpty() ? "Chưa có tiện ích" : String.join(", ", extNames),
                String.valueOf(extNames.size()), false, this::extensionsDialog);
        if (page) sh.add(R.drawable.ic_shield, "uBlock Origin cho trang này", "Bật/tắt chặn quảng cáo, xem số đã chặn",
                null, false, this::openUboPanel);
        sh.toggle(R.drawable.ic_block, "Chặn cửa sổ bật lên và chuyển hướng lạ",
                page && blockedPopups + blockedRedirects > 0
                        ? "Trang này: đã chặn " + blockedPopups + " cửa sổ, " + blockedRedirects + " chuyển hướng" : null,
                Prefs.adblockOn(this), v -> Prefs.setAdblockOn(this, v));

        if (page) {
            sh.group();
            if (!media.isEmpty()) {
                sh.add(R.drawable.ic_link, "Link video trên trang", null, String.valueOf(media.size()), false,
                        () -> pickStream("Chọn luồng video", u -> {
                            String[] info = media.get(u);
                            PlayerLauncher.linkMenu(this, u, currentTitle, info == null ? currentUrl : info[0], userAgent,
                                    info == null ? "" : info[1]);
                        }));
            }
            String host = Uri.parse(currentUrl).getHost();
            if (host != null && host.endsWith("addons.mozilla.org") && currentUrl.contains("/addon/")) {
                sh.add(R.drawable.ic_extension, "Cài tiện ích đang xem", () -> {
                    String x = xpiFor(currentUrl);
                    if (x != null) installExtension(x);
                });
            }
            sh.add(R.drawable.ic_open_in_new, "Mở bằng trình duyệt ngoài", () -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl))); }
                catch (Exception ignored) { }
            });
            sh.add(R.drawable.ic_home, "Trang đầu", () -> { showStart(true); renderTabs(); });
        }
        sh.tiles(
                new Ui.Sheet.Item(R.drawable.ic_history, "Lịch sử", true, this::historySheet),
                new Ui.Sheet.Item(R.drawable.ic_bookmarks_tile, "Đã ghim", true, this::pinnedSheet),
                new Ui.Sheet.Item(R.drawable.ic_download, "Tải xuống", true, () -> Transfers.show(this)),
                new Ui.Sheet.Item(R.drawable.ic_play, "Trình phát", true, this::playWithChooser));
        sh.group().add(R.drawable.ic_settings, "Cài đặt", () -> SettingsDialog.show(this, null));
        sh.show();
    }

    private void setDesktop(boolean on) {
        active.desktop = on;
        session.getSettings().setUserAgentMode(on ? GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                : GeckoSessionSettings.USER_AGENT_MODE_MOBILE);
        session.getSettings().setViewportMode(on ? GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                : GeckoSessionSettings.VIEWPORT_MODE_MOBILE);
        session.getUserAgent().accept(ua -> userAgent = ua == null ? "" : ua, e -> { });
        session.reload();
    }

    private void historySheet() {
        List<JSONObject> list = Prefs.history(this);
        Ui.Sheet sh = new Ui.Sheet(this).title("Lịch sử");
        if (list.isEmpty()) sh.add(R.drawable.ic_info, "Chưa có trang nào", null);
        java.text.DateFormat df = android.text.format.DateFormat.getTimeFormat(this);
        int n = 0;
        for (JSONObject o : list) {
            if (n++ >= 80) break;
            final String u = o.optString("url");
            String t = o.optString("title");
            long time = o.optLong("time");
            boolean today = android.text.format.DateUtils.isToday(time);
            String when = today ? df.format(new java.util.Date(time))
                    : android.text.format.DateFormat.format("dd/MM", time).toString();
            sh.add(R.drawable.ic_history, t.isEmpty() ? u : t, hostOf(u) + " · " + when, null, false, () -> go(u));
        }
        if (!list.isEmpty()) sh.group().add(R.drawable.ic_delete, "Xoá toàn bộ lịch sử", null, null, true, () -> {
            List<JSONObject> backup = Prefs.history(this);
            Prefs.clearHistory(this);
            Ui.undoable(this, "Đã xoá lịch sử", () -> {
                for (int k = backup.size() - 1; k >= 0; k--)
                    Prefs.addHistory(this, backup.get(k).optString("url"), backup.get(k).optString("title"));
            }, null);
        });
        sh.show();
    }

    private void pinnedSheet() {
        List<JSONObject> list = Prefs.bookmarks(this);
        Ui.Sheet sh = new Ui.Sheet(this).title("Đã ghim");
        if (list.isEmpty()) sh.add(R.drawable.ic_info, "Chưa ghim trang nào", "Menu ⋮ → Ghim vào trang đầu", null, false, null);
        for (JSONObject b : list) {
            final String u = b.optString("url");
            String t = b.optString("title");
            sh.add(R.drawable.ic_star, t.isEmpty() ? hostOf(u) : t, hostOf(u), null, false, () -> go(u));
        }
        sh.show();
    }

    // ------------------------------------------------------------------ address bar as a command palette (#046)

    private void setupPalette() {
        url.setOnFocusChangeListener((v, has) -> {
            findViewById(R.id.palette).setVisibility(has ? View.VISIBLE : View.GONE);
            if (has) renderPalette("");
        });
        url.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                if (url.hasFocus()) {
                    String q = e.toString().trim();
                    renderPalette(q.equals(currentUrl) ? "" : q);
                }
            }
        });
    }

    private void hidePalette() {
        url.clearFocus();
        findViewById(R.id.palette).setVisibility(View.GONE);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(), 0);
    }

    private static boolean matches(String q, String... fields) {
        if (q.isEmpty()) return true;
        String low = q.toLowerCase(Locale.ROOT);
        for (String f : fields) if (f != null && f.toLowerCase(Locale.ROOT).contains(low)) return true;
        return false;
    }

    private void paletteSection(LinearLayout box, String name) {
        TextView t = Ui.text(this, name, 12, getColor(R.color.text2));
        t.setPadding(dp(28), dp(12), 0, dp(6));
        box.addView(t);
    }

    private String suggestFor = "";

    /** Search suggestions from the chosen engine, added under "Đi tới" while the query is unchanged. */
    private void suggest(String q, LinearLayout group) {
        suggestFor = q;
        App.bg(() -> {
            String e = java.net.URLEncoder.encode(q, "UTF-8");
            String api = Prefs.searchDdg(this) ? "https://duckduckgo.com/ac/?type=list&q=" + e
                    : "https://suggestqueries.google.com/complete/search?client=firefox&hl=vi&q=" + e;
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(api).openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0");
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) bo.write(b, 0, n);
            in.close();
            org.json.JSONArray arr = new org.json.JSONArray(bo.toString("UTF-8")).getJSONArray(1);
            java.util.List<String> out = new java.util.ArrayList<>();
            for (int k = 0; k < arr.length() && out.size() < 5; k++) {
                String s2 = arr.optString(k);
                if (!s2.isEmpty() && !s2.equalsIgnoreCase(q)) out.add(s2);
            }
            return out;
        }, list -> {
            if (!q.equals(suggestFor) || group.getParent() == null) return;
            for (String s2 : list) {
                Ui.addRow(this, group, Ui.row(this, R.drawable.ic_search, s2, null, null, false,
                        () -> { hidePalette(); go(Prefs.searchUrl(this, s2)); }));
            }
        }, e -> { });
    }

    private void renderPalette(String q) {
        LinearLayout box = findViewById(R.id.paletteBox);
        box.removeAllViews();
        stashActive();

        LinearLayout g = null;
        int n = 0;
        for (Tab t : tabs) {
            if (t == active || t.url.isEmpty() || !matches(q, t.title, t.url) || n >= 5) continue;
            if (g == null) { paletteSection(box, "Thẻ đang mở"); g = Ui.group(this); box.addView(g); }
            n++;
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_open_in_new, t.title.isEmpty() ? hostOf(t.url) : t.title,
                    hostOf(t.url), "Chuyển", false, () -> { hidePalette(); activate(t); }));
        }
        g = null;
        n = 0;
        for (JSONObject b : Prefs.bookmarks(this)) {
            String u = b.optString("url"), t = b.optString("title");
            if (!matches(q, t, u) || n >= 5) continue;
            if (g == null) { paletteSection(box, "Đã ghim"); g = Ui.group(this); box.addView(g); }
            n++;
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_star, t.isEmpty() ? hostOf(u) : t, hostOf(u), null, false,
                    () -> { hidePalette(); go(u); }));
        }
        g = null;
        n = 0;
        for (JSONObject h : Prefs.history(this)) {
            String u = h.optString("url"), t = h.optString("title");
            if (!matches(q, t, u) || n >= (q.isEmpty() ? 6 : 10)) continue;
            if (g == null) { paletteSection(box, q.isEmpty() ? "Xem gần đây" : "Lịch sử"); g = Ui.group(this); box.addView(g); }
            n++;
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_history, t.isEmpty() ? u : t, hostOf(u), null, false,
                    () -> { hidePalette(); go(u); }));
        }
        if (!q.isEmpty()) {
            paletteSection(box, "Đi tới");
            LinearLayout gg = Ui.group(this);
            box.addView(gg);
            boolean looksUrl = !q.contains(" ") && q.matches("^[^\\s]+\\.[a-zA-Z]{2,}(/.*)?$");
            if (looksUrl) Ui.addRow(this, gg, Ui.row(this, R.drawable.ic_globe, "Mở " + q, null, null, false,
                    () -> { hidePalette(); go(q); }));
            Ui.addRow(this, gg, Ui.row(this, R.drawable.ic_search, "Tìm \"" + q + "\" trên " + Prefs.searchName(this), null, null, false,
                    () -> {
                        hidePalette();
                        go(Prefs.searchUrl(this, q));
                    }));
            if (!looksUrl) suggest(q, gg);
        }
        if (box.getChildCount() == 0) {
            TextView t = Ui.text(this, "Gõ địa chỉ hoặc từ khoá. Thẻ đang mở, trang đã ghim và lịch sử sẽ hiện ở đây.",
                    14, getColor(R.color.text2));
            t.setPadding(dp(28), dp(20), dp(28), 0);
            box.addView(t);
        }
    }

    // ------------------------------------------------------------------ find in page

    private void setupFind() {
        EditText ft = findViewById(R.id.findText);
        ft.setOnEditorActionListener((v, id, ev) -> { find(false); return true; });
        ft.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) { find(false); }
        });
        findViewById(R.id.findUp).setOnClickListener(v -> find(true));
        findViewById(R.id.findDown).setOnClickListener(v -> find(false));
        findViewById(R.id.findClose).setOnClickListener(v -> closeFind());
    }

    private void showFind() {
        findViewById(R.id.urlRow).setVisibility(View.GONE);
        findViewById(R.id.findBar).setVisibility(View.VISIBLE);
        EditText ft = findViewById(R.id.findText);
        ft.requestFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(ft, 0);
    }

    private void find(boolean back) {
        String q = ((EditText) findViewById(R.id.findText)).getText().toString();
        TextView count = findViewById(R.id.findCount);
        if (q.isEmpty() || session == null) { count.setText(""); if (session != null) session.getFinder().clear(); return; }
        session.getFinder().find(q, back ? GeckoSession.FINDER_FIND_BACKWARDS : 0).accept(r -> {
            if (r == null) return;
            count.setText(r.total == 0 ? "0/0" : r.current + "/" + r.total);
        }, e -> { });
    }

    private void closeFind() {
        View fb = findViewById(R.id.findBar);
        if (fb == null || fb.getVisibility() != View.VISIBLE) return;
        fb.setVisibility(View.GONE);
        findViewById(R.id.urlRow).setVisibility(View.VISIBLE);
        if (session != null) session.getFinder().clear();
        EditText ft = findViewById(R.id.findText);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(ft.getWindowToken(), 0);
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
