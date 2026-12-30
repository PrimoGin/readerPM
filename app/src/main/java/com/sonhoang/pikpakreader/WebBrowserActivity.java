package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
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
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.ScriptHandler;
import androidx.webkit.ServiceWorkerClientCompat;
import androidx.webkit.ServiceWorkerControllerCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The in-app browser, on the phone's own WebView with Brave's ad blocker (WebAdBlock). It replaced the
 * GeckoView browser (removed after 4.6.5 tests): tabs, history, pins, start page, PikPak link catch,
 * video button and long-press menu carried over; Firefox extensions are gone.
 */
public class WebBrowserActivity extends AppCompatActivity {

    /** On screen (between onResume and onPause). */
    private boolean resumed;
    /** The page's renderer died while the browser was hidden (e.g. behind the player): reload when back. */
    private boolean reloadOnResume;

    private FrameLayout host;
    /** WebView of the active tab. */
    private WebView web;
    private EditText url;
    private ImageView star;
    private ProgressBar progress;
    private TextView banner, playBtn;
    /** Small round "i" button for the movie info of the page's code; can be dragged, keeps its place. */
    private ImageView infoDot;
    /** The page runs under the bottom bar, which shows it through its glass (Glass.webFloat). */
    private boolean glassBar;
    /** The element picker's bar is on the page: keep the app's floating buttons off it. */
    private boolean picking;
    private View startPage, bar, navBox;
    private GridLayout speedDial;

    /** Text the app itself just put on the clipboard (not shown back as a "page copied a link" sheet). */
    private String ownCopy;
    private String currentUrl = "", currentTitle = "", userAgent = "";
    private boolean canGoBack = false, canGoForward = false, fullScreen = false;
    private List<PikPakApi.Share> pageShares = new ArrayList<>();
    private String pageCode;
    /**
     * The headers the page's player sent for a video stream (Origin, Accept, Sec-Fetch-…), so a download asks for its
     * pieces the same way (Sơn 25/12: the page played pieces the app was told were not there). Names on a short list
     * only: never Cookie, Range or Host.
     */
    static final Map<String, org.json.JSONObject> PAGE_HEADERS = java.util.Collections.synchronizedMap(
            new LinkedHashMap<String, org.json.JSONObject>(16, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, org.json.JSONObject> e) { return size() > 40; }
            });

    private static final java.util.Set<String> COPIED = new java.util.HashSet<>(java.util.Arrays.asList(
            "origin", "accept", "accept-language", "sec-fetch-dest", "sec-fetch-mode", "sec-fetch-site",
            "sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform"));

    static void keepHeaders(String url, Map<String, String> h) {
        if (h == null) return;
        org.json.JSONObject o = new org.json.JSONObject();
        try {
            for (Map.Entry<String, String> e : h.entrySet())
                if (e.getKey() != null && e.getValue() != null && COPIED.contains(e.getKey().toLowerCase(java.util.Locale.ROOT)))
                    o.put(e.getKey(), e.getValue());
        } catch (org.json.JSONException ignored) { }
        if (o.length() > 0) PAGE_HEADERS.put(url, o);
    }

    /** Video streams seen on the current page, newest first: url -> {referer, cookie}. */
    private LinkedHashMap<String, String[]> media = new LinkedHashMap<>();
    private int blockedPopups, blockedRedirects;

    /** The page's own full-screen video view (WebChromeClient.onShowCustomView). */
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private ValueCallback<Uri[]> fileCallback;
    /** WebView's own user agent, before our changes. */
    private static String baseUa;

    // ------------------------------------------------------------------ tabs

    /** One browser tab; the activity's page fields above belong to the active one while it is shown. */
    static class Tab {
        WebView w;
        /** Address of the page, read on WebView's network threads. */
        volatile String page = "";
        String url = "", title = "";
        boolean canBack, canFwd, start = true, desktop, docStart;
        /** When each page's request was sent, by address, for "Nhật ký mạng" (a finished page's own start only). */
        final Map<String, Long> starts = new ConcurrentHashMap<>();

        /** Milliseconds since {@code u} was asked for, or -1 when not known. */
        long since(String u) {
            Long s = u == null ? null : starts.get(u);
            return s == null ? -1 : System.currentTimeMillis() - s;
        }
        LinkedHashMap<String, String[]> media = new LinkedHashMap<>();
        List<PikPakApi.Share> shares = new ArrayList<>();
        String code;
        int popups, redirects;
        /** Subtitles the page has for its film. */
        final WebSub.Page subs = new WebSub.Page();
        /** Requests the ad blocker stopped on the current page. */
        final AtomicInteger blocked = new AtomicInteger();
        /** The current page came through AdGuard DNS; the last address that failed even that way. */
        volatile boolean viaDoh;
        String dohFailed;
        /** "Kiểu nguyên bản" (15bq): no script of ours in its pages, no ad blocking, WebView's own user agent. */
        volatile boolean plain;
        android.graphics.Bitmap thumb;
        long used;
        /** Addresses the page script saw go to XHR / fetch ('x') or a beacon ('p'), for the filters' request types. */
        final ConcurrentHashMap<String, Character> kinds = new ConcurrentHashMap<>();
        /** Site whose scriptlets are registered as a start script for this tab, and whether it has any. */
        volatile String slHost;
        volatile boolean slJs;
        ScriptHandler slHandle;
        /** Servers whose pages get the script that sends their data over HTTP/3 (15bo); main thread only. */
        Set<String> quicHosts = new HashSet<>();
    }

    /** WebViews kept open at once; older tabs sleep and reload when chosen. */
    private static final int MAX_LIVE = 6;
    private final List<Tab> tabs = new ArrayList<>();
    private Tab active;
    /** The tab a link from another screen (a Telegram message) opened: Back on its first page returns there. */
    private Tab linkTab;
    private LinearLayout tabStrip;
    private TextView tabCount;

    private final ActivityResultLauncher<Intent> pickFiles = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (fileCallback == null) return;
                fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.getResultCode(), r.getData()));
                fileCallback = null;
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_browser_web);
        host = findViewById(R.id.web);
        setupPull();
        url = findViewById(R.id.url);
        star = findViewById(R.id.bStar);
        progress = findViewById(R.id.pageProgress);
        banner = findViewById(R.id.banner);
        playBtn = findViewById(R.id.playInApp);
        startPage = findViewById(R.id.startPage);
        speedDial = findViewById(R.id.speedDial);
        bar = findViewById(R.id.bar);
        navBox = findViewById(R.id.navBox);
        glassBar = Glass.webFloat(this);
        if (glassBar) {
            // the page reaches under the bar: keep the floating buttons above it
            for (View v : new View[]{banner, playBtn}) {
                ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
                m.bottomMargin += Glass.barHeight(this);
                v.setLayoutParams(m);
            }
        }

        WebAdBlock.init(this);
        pageScripts = notInCheck(WebAdBlock.pageJs(this) + "\n" + HELPER_JS + "\n" + captureJs(this));
        live = this;
        swClient();
        // packet-splitting proxy (passes carrier blocking by site name); pages restored before it is ready load again
        boolean fragLate = Prefs.webFrag(this) && WebFrag.supported() && !WebFrag.webViewOn();
        WebFrag.apply(this, () -> { if (fragLate && !isFinishing()) reloadPage(); });

        tabStrip = findViewById(R.id.tabStrip);
        tabCount = findViewById(R.id.bTabs);
        tabCount.setBackgroundResource(0);
        tabCount.setOnClickListener(v -> tabManager());
        findViewById(R.id.bNewTab).setOnClickListener(v -> newTab(null, true));
        setupFind();
        setupPalette();
        setupInfoDot();   // before the tabs: activate() hides it
        restoreTabs();

        url.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                go(url.getText().toString());
                return true;
            }
            return false;
        });
        findViewById(R.id.bReload).setOnClickListener(v -> { if (!isStartShown() && web != null) web.reload(); });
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
                if (findViewById(R.id.palette).getVisibility() == View.VISIBLE) stopTyping();
                else if (findViewById(R.id.findBar).getVisibility() == View.VISIBLE) closeFind();
                else if (customView != null) hideCustom();
                else if (!isStartShown() && web != null && web.canGoBack()) web.goBack();
                else if (!isStartShown() && active != null && active == linkTab) { linkTab = null; finish(); }
                else if (!isStartShown()) showStart(true);
                else finish();
            }
        });

        String start = getIntent().getStringExtra("url");
        if (start != null && !start.isEmpty()) {
            Tab t = newTab(start, true);
            if (getIntent().getBooleanExtra("fromLink", false)) linkTab = t;
        }
        else if (active.start) showStart(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String u = intent.getStringExtra("url");
        if (u != null && !u.isEmpty()) {
            Tab t = newTab(u, true);
            linkTab = intent.getBooleanExtra("fromLink", false) ? t : null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (reloadOnResume) {
            // the page's renderer died while Sơn was in the app's player: bring the page back now
            reloadOnResume = false;
            if (active != null && web == null) {
                active.w = openView(active);
                web = active.w;
                host.addView(web);
                if (!currentUrl.isEmpty()) web.loadUrl(currentUrl);
                Toast.makeText(this, "Trang đã được tải lại", Toast.LENGTH_SHORT).show();
            }
        }
        if (web != null) web.onResume();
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
        resumed = false;
        try { ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).removePrimaryClipChangedListener(clipWatch); }
        catch (Exception ignored) { }
        if (web != null) web.onPause();
        CookieManager.getInstance().flush();
        saveTabs();
    }

    @Override
    protected void onDestroy() {
        if (live == this) live = null;
        host.removeAllViews();
        for (Tab t : tabs) destroyView(t);
        super.onDestroy();
    }

    // ------------------------------------------------------------------ WebView set-up

    private static void destroyView(Tab t) {
        if (t.w == null) return;
        try {
            ViewGroup p = (ViewGroup) t.w.getParent();
            if (p != null) p.removeView(t.w);
            t.w.stopLoading();
            t.w.destroy();
        } catch (Exception ignored) { }
        t.w = null;
    }

    /** Looks like the phone's Chrome rather than an app's WebView ("; wv", "Version/4.0"), so fewer sites refuse it. */
    private static String mobileUa(String ua) {
        return ua.replace("; wv)", ")").replaceAll("Version/[0-9.]+ ", "");
    }

    private static String desktopUa(String ua) {
        return mobileUa(ua).replaceAll("\\(Linux; Android[^)]*\\)", "(X11; Linux x86_64)").replace(" Mobile Safari", " Safari");
    }

    /** The name this tab's pages, and the app's own loads for them, give to servers. */
    private static String uaOf(Tab t) {
        return baseUa == null ? null : t.desktop ? desktopUa(baseUa) : t.plain ? baseUa : mobileUa(baseUa);
    }

    private static void applyDesktop(WebView w, Tab t) {
        boolean on = t.desktop;
        WebSettings s = w.getSettings();
        s.setUserAgentString(uaOf(t));
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(on);
    }

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    private WebView openView(Tab t) {
        WebView w = new PullWeb(this);
        // glass bar: slide it away while reading down the page, bring it back on the way up
        w.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (glassBar && v == web && !fullScreen) Glass.scrolled(v, navBox, y - oy);
        });
        WebSettings s = w.getSettings();
        if (baseUa == null) baseUa = s.getUserAgentString();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        applyDesktop(w, t);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
        if (!t.plain) w.addJavascriptInterface(new Bridge(t), "__rpm");
        t.docStart = false;
        t.slHost = null;
        t.slJs = false;
        t.slHandle = null;
        try {
            if (!t.plain && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(w, pageScripts, Collections.singleton("*"));
                t.docStart = true;
            }
        } catch (Exception ignored) { }
        t.quicHosts = new HashSet<>();
        for (String qh : WebFrag.directHostsNow()) quicScript(t, qh);
        w.setWebViewClient(new TabClient(t));
        w.setWebChromeClient(new TabChrome(t));
        w.setDownloadListener((u, ua, disposition, mime, length) -> {
            if (t != active) return;
            String type = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
            boolean video = type.startsWith("video/") || isMedia(u);
            if (video && !isDirectFile(u)) {   // a stream: watch it, or save it from the "video" button
                addMedia(u, currentUrl, CookieManager.getInstance().getCookie(u));
                play(u, null);
                return;
            }
            if (video) addMedia(u, currentUrl, CookieManager.getInstance().getCookie(u));
            fileDownload(u, ua, disposition, mime, length, video);
        });
        w.setFindListener((ordinal, total, done) -> {
            if (w != web) return;
            ((TextView) findViewById(R.id.findCount)).setText(total == 0 ? "0/0" : (ordinal + 1) + "/" + total);
        });
        w.setOnLongClickListener(v -> longPress(t));
        w.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        w.setBackgroundColor(getColor(R.color.bg));
        return w;
    }

    /**
     * The helper extension of the Firefox browser, as a page script: PikPak share links and the title
     * (top frame), and &lt;video&gt; elements that play a direct file.
     */
    static final String HELPER_JS = "(function(){if(window.__rpmH||!window.__rpm)return;window.__rpmH=1;"
            + "if(window===window.top)window.addEventListener('touchstart',function(e){var t=e.touches&&e.touches[0];"
            + "if(t)window.__rpmTouch=[t.clientX,t.clientY]},{capture:true,passive:true});"
            + "function scan(){try{var l=[];document.querySelectorAll('a[href*=\"mypikpak.com/s/\"]').forEach(function(a){l.push(a.href)});"
            + "var t=document.body?document.body.innerText:'';var m=t.match(/https?:\\/\\/mypikpak\\.com\\/s\\/[A-Za-z0-9_-]+/g);"
            + "if(m)l=l.concat(m);__rpm.page(JSON.stringify(l.slice(0,300)),document.title||'',location.href)}catch(x){}}"
            + "if(window===window.top){if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',"
            + "function(){scan();setTimeout(scan,3000)});else{scan();setTimeout(scan,3000)}}"
            + "document.addEventListener('play',function(e){var v=e.target;if(v&&v.currentSrc&&v.currentSrc.indexOf('http')===0)"
            + "__rpm.media(v.currentSrc,location.href)},true);})();";

    /**
     * Picker: tap an element to hide it ("Rộng hơn" takes its parent, "Hẹp hơn" goes back), "Ẩn" saves
     * "site##selector" to the user's rules through __rpm.hide. Call as PICKER_JS + "(null)" or with a point [x,y].
     * Built with DOM calls, not innerHTML, so pages that enforce Trusted Types still accept it.
     */
    static final String PICKER_JS = "(function(pre){try{if(window.__rpmPick)window.__rpmPick();"
            + "var d=document,de=d.documentElement;function mk(t,c,x){var e=d.createElement(t);if(c)e.className=c;if(x)e.textContent=x;return e}"
            + "var box=mk('div');box.style.cssText='position:fixed;z-index:2147483646;pointer-events:none;border:2px solid #e53935;"
            + "background:rgba(229,57,53,.2);border-radius:4px;display:none;box-sizing:border-box';"
            + "var host=mk('div');host.style.cssText='position:fixed;left:0;right:0;bottom:0;z-index:2147483647';"
            + "var root=host.attachShadow({mode:'closed'});var st=mk('style');"
            + "st.textContent='.b{margin:8px;padding:10px 10px 8px;background:#1f1f24;color:#fff;border-radius:16px;font:14px sans-serif;"
            + "box-shadow:0 4px 18px rgba(0,0,0,.45)}.s{font:12px monospace;color:#ddd;margin:0 4px 8px;word-break:break-all;"
            + "max-height:3.6em;overflow:hidden}.r{display:flex;gap:6px}button{flex:1;border:0;border-radius:10px;padding:10px 4px;"
            + "background:#3a3a42;color:#fff;font:600 13px sans-serif}button.p{background:#e53935}button:disabled{opacity:.4}';"
            + "root.appendChild(st);var bar=mk('div','b'),lab=mk('div','s'),row=mk('div','r');bar.appendChild(lab);bar.appendChild(row);"
            + "root.appendChild(bar);var B={};[['up','Rộng hơn'],['down','Hẹp hơn'],['hide','Ẩn'],['quit','Thoát']].forEach(function(x){"
            + "var e=mk('button',x[0]==='hide'?'p':'',x[1]);e.setAttribute('data-a',x[0]);B[x[0]]=e;row.appendChild(e)});"
            + "var cur=null,stack=[],HINT='Chạm vào quảng cáo muốn ẩn';"
            + "function esc(s){return window.CSS&&CSS.escape?CSS.escape(s):s.replace(/([^a-zA-Z0-9_-])/g,'\\\\$1')}"
            + "function part(e,nth){var t=e.tagName.toLowerCase();if(e.id&&e.id.length<40&&!/\\d{3}/.test(e.id))return'#'+esc(e.id);"
            + "var s=t;[].slice.call(e.classList).filter(function(c){return c.length<40&&!/\\d{4}/.test(c)}).slice(0,3)"
            + ".forEach(function(c){s+='.'+esc(c)});if(nth&&e.parentElement){var k=1,p=e;while((p=p.previousElementSibling))"
            + "if(p.tagName===e.tagName)k++;s+=':nth-of-type('+k+')'}return s}"
            + "function path(e,nth){var a=[],n=e,s='';for(var i=0;i<8&&n&&n.nodeType===1&&n!==de&&n!==d.body;i++){var p=part(n,nth);"
            + "a.unshift(p);s=a.join(' > ');try{if(d.querySelectorAll(s).length===1)return s}catch(x){}if(p.charAt(0)==='#')break;"
            + "n=n.parentElement}return nth?s:null}"
            + "function sel(e){return path(e,false)||path(e,true)}"
            + "function draw(){if(!cur){box.style.display='none';return}var r=cur.getBoundingClientRect();box.style.display='block';"
            + "box.style.left=r.left+'px';box.style.top=r.top+'px';box.style.width=r.width+'px';box.style.height=r.height+'px'}"
            + "function btn(){B.hide.disabled=!cur;B.down.disabled=!stack.length;var p=cur&&cur.parentElement;"
            + "B.up.disabled=!p||p===d.body||p===de}"
            + "function set(e){cur=e;lab.textContent=e?sel(e):HINT;draw();btn()}"
            + "function at(x,y){var e=d.elementFromPoint(x,y);return e&&e!==host&&e!==d.body&&e!==de?e:null}"
            + "function guard(ev){if(ev.target===host)return;ev.stopPropagation();ev.stopImmediatePropagation()}"
            + "function tap(ev){if(ev.target===host)return;ev.preventDefault();ev.stopPropagation();ev.stopImmediatePropagation();"
            + "var e=at(ev.clientX,ev.clientY);if(e){stack=[];set(e)}}"
            + "var G=['pointerdown','pointerup','mousedown','mouseup','touchstart','touchend','auxclick'];"
            + "function stop(){G.forEach(function(t){window.removeEventListener(t,guard,true)});window.removeEventListener('click',tap,true);"
            + "window.removeEventListener('scroll',draw,true);window.removeEventListener('resize',draw);box.remove();host.remove();"
            + "window.__rpmPick=null;try{__rpm.pickDone()}catch(x){}}"
            + "G.forEach(function(t){window.addEventListener(t,guard,true)});window.addEventListener('click',tap,true);"
            + "window.addEventListener('scroll',draw,true);window.addEventListener('resize',draw);window.__rpmPick=stop;"
            + "root.addEventListener('click',function(ev){var b=ev.target.closest&&ev.target.closest('button');if(!b||b.disabled)return;"
            + "var a=b.getAttribute('data-a');if(a==='up'){stack.push(cur);set(cur.parentElement)}"
            + "else if(a==='down'){set(stack.pop())}"
            + "else if(a==='hide'){var s=sel(cur);var h=mk('style');h.textContent=s+'{display:none!important}';(d.head||de).appendChild(h);"
            + "stop();try{__rpm.hide(s,location.href)}catch(x){}}else stop()});"
            + "de.appendChild(box);de.appendChild(host);set(pre?at(pre[0],pre[1]):null)"
            + "}catch(x){}})";

    /** Start the picker on the open page; at the last touched point when asked (long press). */
    private void startPicker(boolean atTouch) {
        if (web == null || isStartShown()) return;
        if (!Prefs.webAdblockOn(this)) Toast.makeText(this, "Chặn quảng cáo đang tắt: phần tử ẩn sẽ có tác dụng khi bật lại",
                Toast.LENGTH_LONG).show();
        picking = true;
        banner.setVisibility(View.GONE);
        infoDot.setVisibility(View.GONE);
        playBtn.setVisibility(View.GONE);
        web.evaluateJavascript(PICKER_JS + (atTouch ? "(window.__rpmTouch||null)" : "(null)"), null);
    }

    /** The picker bar closed (or the page changed): bring the floating buttons back. */
    private void pickerClosed() {
        if (!picking) return;
        picking = false;
        playBtn.setVisibility(fullScreen || media.isEmpty() || isStartShown() ? View.GONE : View.VISIBLE);
        showInfoBanner();
    }

    /** Is ad blocking on for this page (switch in the menu, and the per-site exception)? */
    private boolean adOn(String pageUrl) {
        if (!Prefs.webAdblockOn(this)) return false;
        String h = pageUrl == null ? null : Uri.parse(pageUrl).getHost();
        return h == null || !AdBlock.allowedSite(this, h);
    }

    /** Called by page scripts (on WebView's own thread, not the UI thread). */
    private class Bridge {
        final Tab t;
        Bridge(Tab t) { this.t = t; }

        @JavascriptInterface
        public String cosmetic(String pageUrl) {
            String h = pageUrl == null ? null : Uri.parse(pageUrl).getHost();
            boolean pre = t.slJs && h != null && h.equals(t.slHost);
            return WebAdBlock.cosmeticJson(pageUrl, adOn(pageUrl), pre);
        }

        /** The page script hid n banners it found by look (counted with the blocked requests). */
        @JavascriptInterface
        public void hid(int n) {
            if (n > 0 && n < 1000) t.blocked.addAndGet(n);
        }

        /** The page script saw this address go to XHR / fetch ("x") or a beacon ("p"). */
        @JavascriptInterface
        public void kind(String u, String k) {
            if (u == null || k == null || k.isEmpty()) return;
            if (t.kinds.size() > 3000) t.kinds.clear();
            t.kinds.put(u, k.charAt(0));
        }

        /** Generic hide rules for the classes and ids the page uses (JSON array of ".class" / "#id"). */
        @JavascriptInterface
        public String generic(String tokensJson, String pageUrl) {
            if (!adOn(pageUrl)) return "";
            return WebAdBlock.genericCss(tokensJson, pageUrl);
        }

        /** The picker's bar closed. */
        @JavascriptInterface
        public void pickDone() {
            if (t == active) App.MAIN.post(WebBrowserActivity.this::pickerClosed);
        }

        /** The picker hid an element: keep it hidden on this site from now on. */
        @JavascriptInterface
        public void hide(String selector, String pageUrl) {
            if (t != active) return;
            String host = pageUrl == null ? null : Uri.parse(pageUrl).getHost();
            if (host == null || selector == null || selector.isEmpty()) return;
            WebAdBlock.hideOnSite(getApplicationContext(), host, selector);
            App.MAIN.post(() -> Toast.makeText(WebBrowserActivity.this,
                    "Đã ẩn trên " + host + ". Bỏ ẩn ở mục Chặn quảng cáo", Toast.LENGTH_SHORT).show());
        }

        /** The page forbids eval (CSP) and the start script was not in place: run the scriptlets from the app. */
        @JavascriptInterface
        public void needEval(String pageUrl) {
            if (!adOn(pageUrl)) return;
            String js = WebAdBlock.scriptlets(pageUrl);
            if (js.isEmpty()) return;
            App.MAIN.post(() -> { if (t.w != null) t.w.evaluateJavascript(js, null); });
        }

        @JavascriptInterface
        public void page(String linksJson, String title, String pageUrl) {
            App.MAIN.post(() -> onPage(t, linksJson, title, pageUrl));
        }

        @JavascriptInterface
        public void media(String u, String referer) {
            String cookie = CookieManager.getInstance().getCookie(u);
            App.MAIN.post(() -> mediaFound(t, u, referer, cookie));
        }

        /**
         * A video link the page's own scripts asked for (capture.js, as the iPhone app): also a list with no .m3u8 in
         * its address, known by its answer (#EXTM3U) or its type (mpegurl). {@code page} is the frame that asked.
         */
        @JavascriptInterface
        public void found(String u, String type, String page) {
            if (u == null || !u.startsWith("http")) return;
            if (type != null && type.toLowerCase(Locale.ROOT).contains("mpegurl")) streams.add(u);
            String cookie = CookieManager.getInstance().getCookie(u);
            String ref = page != null && page.startsWith("http") ? page : null;
            App.MAIN.post(() -> mediaFound(t, u, ref, cookie));
        }

        /**
         * The page of a server cut with every way of splitting sends data (POST…) to its own server (15bo): sent over
         * HTTP/3 in the background; the script asks for the answer with {@link #quicTake}. "1" when it was taken.
         */
        @JavascriptInterface
        public String quicSend(String key, String id, String method, String url, String headersJson, String bodyB64, String pageUrl) {
            if (!WebQuic.KEY.equals(key) || id == null || id.length() > 64) return "0";
            String ua = uaOf(t);
            return WebQuic.send(getApplicationContext(), id, method, url, headersJson, bodyB64, pageUrl, ua) ? "1" : "0";
        }

        /**
         * Whether a send of the page to this address would go over HTTP/3 now (15bp): "1" only while its server goes
         * straight on the network the phone is on; otherwise the page sends it itself (Sơn 26/12: after Wi-Fi, on
         * mobile data the script stayed in the page and every send failed, so Play did nothing).
         */
        @JavascriptInterface
        public String quicOk(String key, String url) {
            return WebQuic.KEY.equals(key) && WebQuic.allowed(url) ? "1" : "0";
        }

        /** The answer of {@link #quicSend} as JSON, or "" while it is not in yet. */
        @JavascriptInterface
        public String quicTake(String key, String id) {
            if (!WebQuic.KEY.equals(key) || id == null) return "";
            return WebQuic.take(id);
        }

        /** A subtitle of the page's film: its address, its words when the page has them, its label and language. */
        @JavascriptInterface
        public void sub(String u, String text, String name, String lang, String page) {
            if (text != null && text.length() > 4_000_000 || u != null && u.length() > 4000) return;
            String cookie = u == null || u.isEmpty() ? "" : CookieManager.getInstance().getCookie(u);
            String ref = page != null && page.startsWith("http") ? page : "", ua = uaOf(t);
            String n = name == null ? "" : name.substring(0, Math.min(60, name.length())), l = lang == null ? "" : lang.substring(0, Math.min(12, lang.length()));
            App.MAIN.post(() -> t.subs.found(u, text, n, l, ref, ua, cookie));
        }

        /** Its words are only pictures for the seek bar. */
        @JavascriptInterface
        public void nosub(String u) { if (u != null) App.MAIN.post(() -> t.subs.drop(u)); }

        /** A list that lives only in the page (blob:): kept and served from the phone when its pieces have full addresses. */
        @JavascriptInterface
        public void foundText(String text, String page) {
            String u = savedList(text);
            if (u == null) return;
            streams.add(u);
            String ref = page != null && page.startsWith("http") ? page : null;
            // the cookie the pieces' server set for the page, so the player asks for them as the page does
            String seg = SAVED_HOSTS.get(u);
            String cookie = seg == null || seg.isEmpty() ? null : CookieManager.getInstance().getCookie("https://" + seg + "/");
            App.MAIN.post(() -> mediaFound(t, u, ref, cookie == null ? "" : cookie));
        }
    }

    /** The page script that finds video links (assets/capture.js, from the iPhone app's CaptureScript). */
    private static String captureJs(android.content.Context c) {
        try (java.io.InputStream in = c.getAssets().open("capture.js")) {
            return new String(HlsGrab.readAll(in), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return "";
        }
    }

    /** Writes a page's list to files/playlists (lists older than a month are cleared), or null. */
    private static java.io.File keepList(String text, int key) {
        android.content.Context c = App.MAIN_CONTEXT;
        if (c == null) return null;
        java.io.File dir = new java.io.File(c.getFilesDir(), "playlists");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        java.io.File[] old = dir.listFiles();
        long month = System.currentTimeMillis() - 30L * 86_400_000L;
        if (old != null) for (java.io.File o : old) if (o.lastModified() < month) //noinspection ResultOfMethodCallIgnored
            o.delete();
        java.io.File f = new java.io.File(dir, Integer.toHexString(key) + "-" + text.length() + ".m3u8");
        try (java.io.OutputStream o = new java.io.FileOutputStream(f)) {
            o.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return f;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private static final Map<Integer, String> SAVED_LISTS = java.util.Collections.synchronizedMap(new java.util.HashMap<>());
    /** A list kept on the phone (local address) -> the server of its pieces, to show in place of 127.0.0.1. */
    static final Map<String, String> SAVED_HOSTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** A list kept on the phone (local address) -> its copy in the app's files, for a download (iPhone: SavedPlaylist). */
    static final Map<String, java.io.File> SAVED_FILES = new java.util.concurrent.ConcurrentHashMap<>();

    /** A list taken from a page and kept on the phone (local address or its file copy). */
    static boolean pageList(String u) {
        return u != null && SAVED_HOSTS.containsKey(u);
    }

    private static String took(long ms) {
        return ms < 0 ? "" : " sau " + (ms < 10_000 ? ms + " ms" : ms / 1000 + " s");
    }

    /**
     * A file of the page (script, player, a request the page sends) that failed, for "Nhật ký mạng" (15bn, Sơn 26/12:
     * the page opened over HTTP/3 but its player's Play did nothing, and the log showed only the page itself).
     * The same server, kind and error are written once in 5 minutes.
     */
    private void subLog(WebResourceRequest req, String what) {
        android.net.Uri uri = req.getUrl();
        String host = uri.getHost();
        String m = req.getMethod() == null ? "GET" : req.getMethod().toUpperCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();
        if (path.length() > 50) path = path.substring(0, 47) + "…";
        String kind = m.equals("GET") || m.equals("HEAD") ? "lấy" : "gửi " + m;
        NetLog.now("sub:" + host + "|" + m + "|" + what, "file con: " + host + path + " (" + kind + ") " + what + route(host));
    }

    /** How the browser goes to a server now, for "Nhật ký mạng". */
    private String route(String host) {
        return " (" + (WebFrag.webViewOn() && !WebFrag.direct(host) ? "qua tách gói" : WebFrag.direct(host) ? "đi thẳng, HTTP/3" : "đi thẳng") + (host != null && WebDoh.on(this, host) ? ", DNS riêng" : "") + ")";
    }

    /** Where a stream comes from, for the list: its server, or "lấy từ trang" and its pieces' server for a list kept on the phone. */
    static String where(String u) {
        String h = Uri.parse(u).getHost();
        if (!"127.0.0.1".equals(h) && !u.startsWith("file:")) return h == null ? "" : h;
        String seg = SAVED_HOSTS.get(u);
        return "danh sách lấy từ trang" + (seg == null || seg.isEmpty() ? "" : " · mảnh ở " + seg);
    }

    /**
     * A playlist found only as text in the page (a blob: list) kept on the phone and served at a local address, or
     * null when it is no HLS list or a piece's address is relative (relative to a blob it leads nowhere).
     */
    static String savedList(String text) {
        if (text == null || text.length() > 4_000_000 || !text.trim().startsWith("#EXTM3U")) return null;
        for (String line : text.split("\\r?\\n")) {
            String l = line.trim();
            if (l.isEmpty()) continue;
            if (l.startsWith("#")) {
                int k = l.indexOf("URI=\"");
                if (k >= 0 && !l.startsWith("http", k + 5)) return null;
                continue;
            }
            if (!l.startsWith("http://") && !l.startsWith("https://")) return null;
        }
        Integer key = text.hashCode();
        String known = SAVED_LISTS.get(key);
        if (known != null) return known;
        byte[] b = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try {
            String u = LocalServer.url(new LocalServer.Source() {
                @Override public long size() { return b.length; }
                @Override public java.io.InputStream open(long offset) {
                    return new java.io.ByteArrayInputStream(b, (int) Math.min(offset, b.length), b.length - (int) Math.min(offset, b.length));
                }
                @Override public String name() { return "danh-sach-trong-trang.m3u8"; }
            });
            if (SAVED_LISTS.size() < 50) SAVED_LISTS.put(key, u);
            String segHost = "";
            for (String line : text.split("\\r?\\n")) {
                String l = line.trim();
                if (!l.isEmpty() && !l.startsWith("#")) { segHost = HlsGrab.host(l); break; }
            }
            SAVED_HOSTS.put(u, segHost);
            // a copy in the app's files, so a download of it carries on after the app was closed (iPhone: SavedPlaylist)
            java.io.File f = keepList(text, key);
            if (f != null) { SAVED_FILES.put(u, f); SAVED_HOSTS.put(f.toURI().toString(), segHost); }
            return u;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private void mediaFound(Tab t, String u, String referer, String cookie) {
        if (u == null || !u.startsWith("http")) return;
        if (t == active) { addMedia(u, referer, cookie); return; }
        if (AdBlock.blocked(Uri.parse(u))) return;
        t.media.put(u, new String[]{referer == null ? "" : referer, cookie == null ? "" : cookie});
    }

    private void onPage(Tab t, String linksJson, String title, String pageUrl) {
        if (t != active || !sameDocument(currentUrl, pageUrl)) return;
        StringBuilder sb = new StringBuilder();
        try {
            JSONArray links = new JSONArray(linksJson);
            for (int i = 0; i < links.length(); i++) sb.append(links.optString(i)).append('\n');
        } catch (Exception ignored) { }
        pageShares.clear();
        pageShares.addAll(PikPakApi.Share.parseAll(sb.toString()));
        String code = JavCode.find(title);
        if (code != null) pageCode = code;
        showInfoBanner();
    }

    // ------------------------------------------------------------------ tabs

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
        if (t == null || t.start || t.w == null || t.w.getWidth() == 0 || t.w.getHeight() == 0) {
            if (then != null) then.run();
            return;
        }
        try {
            int w = 360, h = Math.max(1, Math.round(t.w.getHeight() * 360f / t.w.getWidth()));
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            float sc = 360f / t.w.getWidth();
            c.scale(sc, sc);
            c.translate(-t.w.getScrollX(), -t.w.getScrollY());
            t.w.draw(c);
            t.thumb = b;
        } catch (Throwable ignored) { }
        if (then != null) then.run();
    }

    private void activate(Tab t) {
        if (t == active && web != null) { renderTabs(); return; }
        closeFind();
        if (active != null) {
            stashActive();
            Tab old = active;
            captureThumb(old, null);
            if (old.w != null) old.w.onPause();
            host.removeAllViews();
        }
        active = t;
        t.used = System.currentTimeMillis();
        boolean fresh = t.w == null;
        if (fresh) t.w = openView(t);
        web = t.w;
        host.addView(web);
        web.onResume();
        showBar();
        web.postDelayed(() -> fitShort(web), 300);
        userAgent = web.getSettings().getUserAgentString();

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
        infoDot.setVisibility(View.GONE);
        picking = false;
        if (t.start || t.url.isEmpty()) {
            showStart(true);
        } else {
            startPage.setVisibility(View.GONE);
            url.setText(t.url);
            if (fresh) web.loadUrl(t.url);
            shownMediaCount = media.size();
            paintMediaButton();
            showInfoBanner();
        }
        updateUrlIcon();
        sleepOldTabs();
        renderTabs();
    }

    /** Close the WebViews of the least recently used tabs beyond MAX_LIVE (they reload when chosen). */
    private void sleepOldTabs() {
        List<Tab> live = new ArrayList<>();
        for (Tab t : tabs) if (t.w != null && t != active) live.add(t);
        live.sort((a, b) -> Long.compare(a.used, b.used));
        while (live.size() > MAX_LIVE - 1) destroyView(live.remove(0));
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
            host.removeAllViews();
            active = null;
            web = null;
        }
        destroyView(t);
        tabs.remove(i);
        if (tabs.isEmpty()) {
            newTab(null, true);
        } else if (active == null) {
            activate(tabs.get(Math.max(0, Math.min(i, tabs.size()) - (i >= tabs.size() ? 1 : 0))));
        } else {
            renderTabs();
        }
        if (!u.isEmpty()) {
            CLOSED.addFirst(new String[]{u, title});
            while (CLOSED.size() > 20) CLOSED.removeLast();
            Ui.undoable(this, "Đã đóng thẻ " + (title.isEmpty() ? Uri.parse(u).getHost() : title),
                    this::reopenTab, null);
        }
    }

    /** Tabs closed since the app started, the last one first: {address, title}. */
    private static final java.util.ArrayDeque<String[]> CLOSED = new java.util.ArrayDeque<>();

    private void reopenTab() {
        String[] t = CLOSED.pollFirst();
        if (t != null) newTab(t[0], true);
    }

    private void closeAllTabs() {
        stashActive();
        for (Tab t : tabs) if (!t.url.isEmpty()) CLOSED.addFirst(new String[]{t.url, t.title});
        while (CLOSED.size() > 20) CLOSED.removeLast();
        host.removeAllViews();
        for (Tab t : tabs) destroyView(t);
        tabs.clear();
        active = null;
        web = null;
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
        TextView closeAll = Ui.text(this, "Đóng tất cả thẻ", 15, getColor(R.color.danger));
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

    // ------------------------------------------------------------------ per-tab WebView clients: background tabs
    // only keep their own state, the active tab updates the screen

    /**
     * Puts the script that sends the page's own data over HTTP/3 (15bo) into the pages of {@code host}, a server cut
     * with every way of splitting on this network. Only that server's frames get it, with a key the bridge checks,
     * so a frame of another site cannot use the app to send to it. A page already open gets it at its next load.
     */
    private void quicScript(Tab t, String host) {
        if (t == null || t.w == null || host == null || !t.docStart || t.quicHosts.contains(host)) return;
        try {
            WebViewCompat.addDocumentStartJavaScript(t.w, quicJs(this).replace("%KEY%", WebQuic.KEY),
                    Collections.singleton("https://" + host));
            t.quicHosts.add(host);
        } catch (Exception ignored) { }
    }

    private static String quicJsText;

    private static String quicJs(android.content.Context c) {
        if (quicJsText != null) return quicJsText;
        try (java.io.InputStream in = c.getAssets().open("quicsend.js")) {
            quicJsText = new String(HlsGrab.readAll(in), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            quicJsText = "";
        }
        return quicJsText;
    }

    /**
     * Cloudflare's "are you human" box refuses a browser whose own functions were replaced ("Trình duyệt không được
     * hỗ trợ", Sơn 28/12; capture.js replaces fetch, Worker… since 4.9). Our scripts stay out of its frame, and of the
     * frames inside it that have no address (about:blank, srcdoc). The box itself is left to the person to answer.
     */
    static String notInCheck(String js) {
        return "(function(){var L=location,A=L.ancestorOrigins,o=/^https?:/.test(L.href)?L.origin:"
                + "self.origin&&self.origin!=='null'?self.origin:A&&A.length?A[0]:'';"
                + "if(/^https:\\/\\/([a-z0-9-]+\\.)*challenges\\.cloudflare\\.com$/i.test(o)"
                + "||L.pathname.indexOf('/cdn-cgi/challenge-platform/')===0)return;\n" + js + "\n})();";
    }

    /** A request of Cloudflare's check: never blocked by the ad filters. */
    static boolean isCheck(Uri u) {
        String h = u.getHost(), p = u.getPath();
        if (h == null) return false;
        h = h.toLowerCase(Locale.ROOT);
        return h.equals("challenges.cloudflare.com") || h.endsWith(".challenges.cloudflare.com")
                || p != null && p.startsWith("/cdn-cgi/challenge-platform/");
    }

    /** The ad-blocking page script and the helper (video links, page info): every page and frame. */
    private String pageScripts = "";

    /**
     * Registers the site's scriptlets as a start script before its page arrives (called with the page request),
     * so they run before the page's own scripts even where the page forbids eval. Pages of the same site
     * that follow already have it. The page script runs them itself when this came too late.
     */
    private void preScripts(Tab t, String u) {
        if (!t.docStart) return;
        String host = Uri.parse(u).getHost();
        boolean on = adOn(u) && WebAdBlock.ready() && host != null;
        if (on && host.equals(t.slHost)) return;
        String js = on ? WebAdBlock.scriptlets(u) : "";
        t.slHost = on ? host : null;
        t.slJs = !js.isEmpty();
        App.MAIN.post(() -> {
            if (t.w == null) return;
            if (t.slHandle != null) { try { t.slHandle.remove(); } catch (Exception ignored) { } t.slHandle = null; }
            if (js.isEmpty() || host == null || !host.equals(t.slHost)) return;
            Set<String> origins = new HashSet<>();
            origins.add("https://" + host);
            origins.add("http://" + host);
            try {
                t.slHandle = WebViewCompat.addDocumentStartJavaScript(t.w,
                        "if(!window.__rpmSl){window.__rpmSl=1;\n" + js + "\n}", origins);
            } catch (Exception e) {
                t.slJs = false;
            }
        });
    }

    /** The open browser, for service-worker requests (one client for the whole app). */
    private static volatile WebBrowserActivity live;
    private static boolean swSet;

    /**
     * Requests a service worker makes do not reach the tabs' WebViewClient: check them too, against the active
     * tab's page (a service worker does not say which tab it serves).
     */
    private void swClient() {
        if (swSet) return;
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE)
                    || !WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST)) return;
            ServiceWorkerControllerCompat.getInstance().setServiceWorkerClient(new ServiceWorkerClientCompat() {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebResourceRequest req) {
                    WebBrowserActivity a = live;
                    if (a == null) return null;
                    Tab t = a.active;
                    String page = t == null ? null : t.page;
                    if (page == null || page.isEmpty()) return null;
                    WebResourceResponse r = !t.plain && a.adOn(page) && !isCheck(req.getUrl()) ? WebAdBlock.check(req, page, (char) 0) : null;
                    if (r != null) { t.blocked.incrementAndGet(); return r; }
                    // a page with a service worker fetches its video through it, and those requests never reach
                    // the tab's own shouldInterceptRequest: look for video links here too (Sơn 26/12: a page that
                    // once showed the download button no longer did, likely once its worker was installed)
                    String u = req.getUrl().toString();
                    if (isMedia(u)) {
                        String ref = null;
                        Map<String, String> h = req.getRequestHeaders();
                        if (h != null) for (Map.Entry<String, String> e : h.entrySet())
                            if ("referer".equalsIgnoreCase(e.getKey())) { ref = e.getValue(); break; }
                        String referer = ref == null || ref.isEmpty() ? page : ref;
                        String cookie = CookieManager.getInstance().getCookie(u);
                        keepHeaders(u, h);
                        App.MAIN.post(() -> a.mediaFound(t, u, referer, cookie));
                    }
                    return null;
                }
            });
            swSet = true;
        } catch (Exception ignored) { }
    }

    private class TabClient extends WebViewClient {
        final Tab t;
        TabClient(Tab t) { this.t = t; }

        /** Every request of the page (WebView's network thread): ad blocking and video detection. */
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            String u = req.getUrl().toString();
            String reqHost = req.getUrl().getHost();
            if (req.isForMainFrame()) {
                t.starts.put(u, System.currentTimeMillis());   // the request starts here; onPageStarted comes only once it commits
                t.page = u;
                t.blocked.set(0);
                t.viaDoh = false;
                t.kinds.clear();
                preScripts(t, u);
                // a server cut with every way of splitting goes straight: the app's own load would go through the proxy (15bl)
                if (WebQuic.wants(req)) {   // cut with every way of splitting: over HTTP/3 (15bm)
                    App.MAIN.post(() -> quicScript(t, reqHost));
                    return viaQuic(req);
                }
                return WebDoh.on(WebBrowserActivity.this, reqHost) && !WebFrag.direct(reqHost) ? viaDoh(req) : null;
            }
            String page = t.page;
            Character kind = t.kinds.remove(u);
            WebResourceResponse r = !t.plain && adOn(page) && !isCheck(req.getUrl()) ? WebAdBlock.check(req, page, kind == null ? (char) 0 : kind) : null;
            if (r != null) {
                t.blocked.incrementAndGet();
                return r;
            }
            if (isMedia(u)) {
                String ref = null;
                Map<String, String> h = req.getRequestHeaders();
                if (h != null) for (Map.Entry<String, String> e : h.entrySet()) {
                    if ("referer".equalsIgnoreCase(e.getKey())) { ref = e.getValue(); break; }
                }
                String referer = ref == null || ref.isEmpty() ? page : ref;
                String cookie = CookieManager.getInstance().getCookie(u);
                keepHeaders(u, h);
                App.MAIN.post(() -> mediaFound(t, u, referer, cookie));
            }
            if (WebQuic.wants(req)) return viaQuic(req);
            if (WebFrag.direct(reqHost)) {
                // a request that sends data cannot go over HTTP/3 here (WebView gives no body): it goes the usual way
                String m = req.getMethod() == null ? "GET" : req.getMethod().toUpperCase(Locale.ROOT);
                if (!m.equals("GET") && !m.equals("HEAD")) NetLog.now("post:" + reqHost, "file con: " + reqHost
                        + " trang gửi dữ liệu (" + m + "), không qua HTTP/3 được, đi đường thường (có thể bị cắt)");
            }
            return WebDoh.on(WebBrowserActivity.this, reqHost) && !WebFrag.direct(reqHost) ? viaDoh(req) : null;
        }

        /** Loads the request over HTTP/3 with Cronet (15bm): its server is cut with every way of splitting on this network. */
        private WebResourceResponse viaQuic(WebResourceRequest req) {
            String ua = uaOf(t);
            return WebQuic.fetch(WebBrowserActivity.this, req, ua);
        }

        /** Loads the request through AdGuard DNS (the carrier blocks this site by DNS). */
        private WebResourceResponse viaDoh(WebResourceRequest req) {
            String ua = uaOf(t);
            WebResourceResponse r = WebDoh.fetch(WebBrowserActivity.this, req, ua);
            if (r != null && req.isForMainFrame()) t.viaDoh = true;
            return r;
        }

        /** A site the carrier blocks by DNS fails with "connection refused" or "name not resolved": try it through AdGuard DNS. */
        @Override
        public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
            int code = err.getErrorCode();
            if (req.isForMainFrame()) NetLog.add("trang: " + req.getUrl().getHost() + " lỗi " + err.getDescription()
                    + took(t.since(req.getUrl().toString())) + route(req.getUrl().getHost()));
            else subLog(req, "lỗi " + err.getDescription());
            if (req.isForMainFrame()) {
                String dh = req.getUrl().getHost(), du = req.getUrl().toString();
                if (WebFrag.takeReload(dh)) {
                    quicScript(t, dh);   // its page's own sends go over HTTP/3 too (15bo)
                    // just switched to going straight on this network (15bl): load it once more, that way
                    NetLog.add("trang: " + dh + " tải lại, đi thẳng");
                    if (t == active) Toast.makeText(WebBrowserActivity.this, WebDoh.site(dh)
                            + " bị cắt khi tách gói trên mạng này, đang tải lại đi thẳng…", Toast.LENGTH_SHORT).show();
                    view.postDelayed(() -> view.loadUrl(du), 800);
                    return;
                }
                if (WebFrag.direct(dh)) WebFrag.directFailed(dh);
            }
            if (code != ERROR_CONNECT && code != ERROR_HOST_LOOKUP && code != ERROR_TIMEOUT) return;
            if (!Prefs.webDohOn(WebBrowserActivity.this)) return;
            String h = req.getUrl().getHost();
            String scheme = req.getUrl().getScheme();
            if (h == null || scheme == null || !scheme.startsWith("http")) return;
            String m = req.getMethod();
            if (m != null && !m.equalsIgnoreCase("GET")) return;
            if (!req.isForMainFrame()) {
                WebDoh.addForNow(h);   // a picture or script server of the page: next load goes around the block
                return;
            }
            String u = req.getUrl().toString();
            if (WebDoh.on(WebBrowserActivity.this, h)) {
                // already went through AdGuard DNS and still failed: the block is not by DNS
                if (t == active && !u.equals(t.dohFailed)) {
                    t.dohFailed = u;
                    Toast.makeText(WebBrowserActivity.this, "Vẫn không vào được " + WebDoh.site(h)
                            + " qua " + WebDoh.name(WebBrowserActivity.this)
                            + ": nhà mạng chặn theo cách khác, thử bật Tách gói trong bảng Chặn quảng cáo", Toast.LENGTH_LONG).show();
                }
                return;
            }
            WebDoh.setSite(WebBrowserActivity.this, h, true);
            if (t == active) Toast.makeText(WebBrowserActivity.this, WebDoh.site(h)
                    + " bị chặn, đang tải lại qua " + WebDoh.name(WebBrowserActivity.this) + "…", Toast.LENGTH_SHORT).show();
            view.post(() -> view.loadUrl(u));
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
            String u = req.getUrl().toString();
            String scheme = req.getUrl().getScheme();
            boolean inBrowser = scheme != null && (scheme.startsWith("http") || scheme.equals("about") || scheme.equals("data")
                    || scheme.equals("blob") || scheme.equals("javascript"));
            if (!req.isForMainFrame()) return !inBrowser;   // frames may not jump to apps
            PikPakApi.Share sh = u.contains("mypikpak.com/s/") ? PikPakApi.Share.parse(u, null) : null;
            if (sh != null) {
                if (t == active) openShare(sh);
                return true;
            }
            if (u.startsWith("magnet:") || u.toLowerCase(Locale.ROOT).startsWith("ed2k:")) {
                // the sheet with "Xem ngay" / TorBox / PikPak / NAS (Sơn 20/12), not straight to the Torrent page
                if (t == active) magnetMenu(u);
                return true;
            }
            if (!inBrowser) {
                if (t == active) askLeave(u, true);   // intent:// market:// … usually ad redirects
                return true;
            }
            // jumping to another site without a tap (pop-under / tab-under trick): hold it
            String cur = t == active ? currentUrl : t.url;
            if (Prefs.adblockOn(WebBrowserActivity.this) && !req.hasGesture() && !req.isRedirect()
                    && !cur.isEmpty() && !sameSite(u, cur) && scheme.startsWith("http")) {
                if (t == active) {
                    blockedRedirects++;
                    askLeave(u, false);
                }
                return true;
            }
            return false;
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest req, WebResourceResponse res) {
            if (req.isForMainFrame()) NetLog.add("trang: " + req.getUrl().getHost() + " trả " + res.getStatusCode()
                    + (res.getReasonPhrase() == null ? "" : " " + res.getReasonPhrase()) + route(req.getUrl().getHost()));
            else subLog(req, "trả " + res.getStatusCode());
        }

        @Override
        public void onPageStarted(WebView view, String u, Bitmap favicon) {
            if (u == null || u.equals("about:blank")) return;
            t.page = u;
            t.starts.putIfAbsent(u, System.currentTimeMillis());
            applyZoom(view, u);
            if (!t.docStart && !t.plain) view.evaluateJavascript(pageScripts, null);
            if (t != active) {
                if (!sameDocument(t.url, u)) { t.media = new LinkedHashMap<>(); t.subs.clear(); t.shares = new ArrayList<>(); t.code = JavCode.find(u); }
                t.url = u;
                t.start = false;
                return;
            }
            progress.setVisibility(View.VISIBLE);
            startPage.setVisibility(View.GONE);
            showBar();
            fitShort(null);
            currentUrl = u;
            resetPage();
            if (!url.hasFocus()) url.setText(u);
            updateStar();
            updateUrlIcon();
        }

        @Override
        public void onPageCommitVisible(WebView view, String u) {
            if (!t.docStart && !t.plain) view.evaluateJavascript(pageScripts, null);
        }

        @Override
        public void onPageFinished(WebView view, String u) {
            if (!t.docStart && !t.plain) view.evaluateJavascript(pageScripts, null);
            if (u != null && u.startsWith("http") && t.starts.containsKey(u)) {
                String h = android.net.Uri.parse(u).getHost();
                NetLog.add("trang: " + h + " xong" + took(t.since(u)) + route(h));
                t.starts.remove(u);
            }
            if (t == active) {
                progress.setVisibility(View.GONE);
                view.postDelayed(() -> fitShort(view), 600);
                canGoBack = view.canGoBack();
                canGoForward = view.canGoForward();
            } else {
                t.canBack = view.canGoBack();
                t.canFwd = view.canGoForward();
            }
        }

        /** Address changes, also those made by the page's script (history.pushState). */
        @Override
        public void doUpdateVisitedHistory(WebView view, String u, boolean isReload) {
            if (u == null || u.equals("about:blank") || u.startsWith("data:")) return;
            t.page = u;
            if (t != active) {
                if (!sameDocument(t.url, u)) { t.media = new LinkedHashMap<>(); t.subs.clear(); t.shares = new ArrayList<>(); t.code = JavCode.find(u); }
                t.url = u;
                t.start = false;
                t.canBack = view.canGoBack();
                t.canFwd = view.canGoForward();
                return;
            }
            boolean newPage = !sameDocument(currentUrl, u);
            currentUrl = u;
            if (!url.hasFocus()) url.setText(u);
            if (newPage) resetPage();
            canGoBack = view.canGoBack();
            canGoForward = view.canGoForward();
            updateStar();
            updateUrlIcon();
            renderTabs();
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            boolean wasActive = t == active && t.w == view;
            if (t.w == view) {
                if (wasActive) { host.removeAllViews(); web = null; }
                destroyView(t);
            } else {
                try { view.destroy(); } catch (Exception ignored) { }
            }
            if (wasActive && !resumed) {
                // hidden behind the player: Android freed the page to save memory; don't reload a video page
                // in the background (sound, memory), wait until the browser is back on screen
                reloadOnResume = true;
            } else if (wasActive) {
                Toast.makeText(WebBrowserActivity.this, "Trang bị lỗi, đang tải lại…", Toast.LENGTH_SHORT).show();
                t.w = openView(t);
                web = t.w;
                host.addView(web);
                if (!currentUrl.isEmpty()) web.loadUrl(currentUrl);
            }
            return true;   // the app keeps running; a sleeping tab reloads when chosen
        }

        @Override
        public void onReceivedHttpAuthRequest(WebView view, HttpAuthHandler handler, String h, String realm) {
            if (t != active) { handler.cancel(); return; }
            LinearLayout box = new LinearLayout(WebBrowserActivity.this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(20), dp(8), dp(20), 0);
            EditText user = new EditText(WebBrowserActivity.this);
            user.setHint("Tên đăng nhập");
            user.setSingleLine(true);
            EditText pass = new EditText(WebBrowserActivity.this);
            pass.setHint("Mật khẩu");
            pass.setSingleLine(true);
            pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            box.addView(user);
            box.addView(pass);
            new AlertDialog.Builder(WebBrowserActivity.this)
                    .setTitle(h)
                    .setMessage(realm)
                    .setView(box)
                    .setPositiveButton("Đăng nhập", (d, w) -> handler.proceed(user.getText().toString(), pass.getText().toString()))
                    .setNegativeButton("Huỷ", (d, w) -> handler.cancel())
                    .setOnCancelListener(d -> handler.cancel())
                    .show();
        }

        /** Certificate problems are refused, like a normal browser without an "accept anyway" button. */
        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            handler.cancel();
            if (t == active) Toast.makeText(WebBrowserActivity.this, "Trang có chứng chỉ bảo mật không hợp lệ, đã chặn",
                    Toast.LENGTH_LONG).show();
        }
    }

    private class TabChrome extends WebChromeClient {
        final Tab t;
        TabChrome(Tab t) { this.t = t; }

        @Override
        public void onReceivedTitle(WebView view, String title) {
            String u = t == active ? currentUrl : t.url;
            if (title != null && !title.isEmpty() && u.startsWith("http") && !u.equals(title)) {
                Prefs.addHistory(WebBrowserActivity.this, u, title);
            }
            if (t == active) {
                currentTitle = title == null ? "" : title;
                String code = JavCode.find(currentTitle);
                if (code != null) {
                    pageCode = code;
                    showInfoBanner();
                }
            } else {
                t.title = title == null ? "" : title;
            }
            renderTabs();
        }

        @Override
        public void onProgressChanged(WebView view, int p) {
            if (t != active) return;
            progress.setProgress(p);
            progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
        }

        @Override
        public void onShowCustomView(View v, CustomViewCallback cb) {
            if (t != active) { cb.onCustomViewHidden(); return; }
            if (customView != null) hideCustom();
            customView = v;
            customCallback = cb;
            ((FrameLayout) getWindow().getDecorView()).addView(v, new FrameLayout.LayoutParams(-1, -1));
            setFull(true);
        }

        @Override
        public void onHideCustomView() {
            if (customView == null) return;
            ((FrameLayout) getWindow().getDecorView()).removeView(customView);
            customView = null;
            customCallback = null;
            setFull(false);
        }

        /** New window / pop-up: real link taps open here, the rest is dropped. */
        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
            if (!isUserGesture || t != active) {
                if (t == active) {
                    blockedPopups++;
                    toastBlocked("Đã chặn cửa sổ bật lên");
                }
                return false;
            }
            WebView tmp = new WebView(WebBrowserActivity.this);
            boolean[] done = {false};
            tmp.setWebViewClient(new WebViewClient() {
                private void take(String u) {
                    if (done[0] || u == null || u.equals("about:blank")) return;
                    done[0] = true;
                    App.MAIN.post(() -> {
                        try { tmp.stopLoading(); tmp.destroy(); } catch (Exception ignored) { }
                        openWindow(u);
                    });
                }
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                    take(r.getUrl().toString());
                    return true;
                }
                // every WebView shares one renderer: a client that does not handle its loss lets Android kill the app
                @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                    done[0] = true;
                    try { v.destroy(); } catch (Exception ignored) { }
                    return true;
                }
                @Override public void onPageStarted(WebView v, String u, Bitmap f) { take(u); }
            });
            App.MAIN.postDelayed(() -> { if (!done[0]) { done[0] = true; try { tmp.destroy(); } catch (Exception ignored) { } } }, 15000);
            WebView.WebViewTransport tr = (WebView.WebViewTransport) resultMsg.obj;
            tr.setWebView(tmp);
            resultMsg.sendToTarget();
            return true;
        }

        @Override
        public void onCloseWindow(WebView window) {
            if (t.w == window) closeTab(t);
        }

        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = cb;
            try {
                pickFiles.launch(params.createIntent());
            } catch (Exception e) {
                fileCallback = null;
                cb.onReceiveValue(null);
                return false;
            }
            return true;
        }

        /** No grey "play" picture over videos before they start. */
        @Override
        public Bitmap getDefaultVideoPoster() {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        }
    }

    /** A link the page opened in a new window, after a tap. */
    private void openWindow(String u) {
        PikPakApi.Share sh = u.contains("mypikpak.com/s/") ? PikPakApi.Share.parse(u, null) : null;
        if (sh != null) { openShare(sh); return; }
        if (u.startsWith("magnet:") || u.toLowerCase(Locale.ROOT).startsWith("ed2k:")) {
            magnetMenu(u);
            return;
        }
        String scheme = Uri.parse(u).getScheme();
        if (scheme == null || !scheme.startsWith("http")) { askLeave(u, true); return; }
        if (sameSite(u)) newTab(u, true); else askLeave(u, false);
    }

    private void setFull(boolean full) {
        fullScreen = full;
        bar.setVisibility(full ? View.GONE : View.VISIBLE);
        navBox.setVisibility(full ? View.GONE : View.VISIBLE);
        playBtn.setVisibility(full || picking || media.isEmpty() ? View.GONE : View.VISIBLE);
        if (full) infoDot.setVisibility(View.GONE); else showInfoBanner();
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

    /** Leave the page's full-screen video. */
    private void hideCustom() {
        if (customView == null) return;
        WebChromeClient.CustomViewCallback cb = customCallback;
        ((FrameLayout) getWindow().getDecorView()).removeView(customView);
        customView = null;
        customCallback = null;
        setFull(false);
        if (cb != null) cb.onCustomViewHidden();
    }

    private static boolean sameDocument(String a, String b) {
        return a.split("#")[0].equals(b.split("#")[0]);
    }

    private void resetPage() {
        picking = false;
        banner.setVisibility(View.GONE);
        infoDot.setVisibility(View.GONE);
        media.clear();
        if (active != null) active.subs.clear();
        shownMediaCount = 0;
        playBtn.setVisibility(View.GONE);
        pageShares.clear();
        pageCode = JavCode.find(currentUrl);
        blockedPopups = blockedRedirects = 0;
        if (ytPage()) paintMediaButton();
    }

    private void showInfoBanner() {
        if (picking || fullScreen || isStartShown()) return;
        infoDot.setVisibility(pageCode != null && Prefs.metadataOn(this) ? View.VISIBLE : View.GONE);
        if (banner.getVisibility() == View.VISIBLE && banner.getText().toString().startsWith("Trang muốn chuyển")) return;
        if (!pageShares.isEmpty()) {
            iconText(banner, R.drawable.ic_link, pageShares.size() + " link PikPak trên trang · Mở", 0xFFFFFFFF);
            banner.setVisibility(View.VISIBLE);
        }
    }

    // ------------------------------------------------------------------ movie info button

    private void setupInfoDot() {
        final FrameLayout parent = (FrameLayout) banner.getParent();
        infoDot = new ImageView(this);
        infoDot.setImageResource(R.drawable.ic_info_fill);
        infoDot.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        int pad = dp(10);
        infoDot.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xCC202124);
        bg.setStroke(dp(1), 0x40FFFFFF);
        infoDot.setBackground(bg);
        infoDot.setElevation(dp(6));
        infoDot.setContentDescription("Thông tin phim");
        infoDot.setVisibility(View.GONE);
        parent.addView(infoDot, new FrameLayout.LayoutParams(dp(DOT), dp(DOT), Gravity.TOP | Gravity.START));
        parent.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) placeInfoDot(false);
        });
        infoDot.setOnClickListener(v -> { if (pageCode != null) showMeta(pageCode); });
        infoDot.setOnLongClickListener(v -> {
            if (pageCode != null) Toast.makeText(this, "Thông tin " + pageCode + " · giữ rồi kéo để dời nút", Toast.LENGTH_SHORT).show();
            return true;
        });
        final int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        infoDot.setOnTouchListener(new View.OnTouchListener() {
            float ox, oy, sx, sy;
            boolean drag;

            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        sx = e.getRawX(); sy = e.getRawY();
                        ox = v.getX() - sx; oy = v.getY() - sy;
                        drag = false;
                        v.setPressed(true);
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if (!drag && Math.hypot(e.getRawX() - sx, e.getRawY() - sy) > slop) {
                            drag = true;
                            v.setPressed(false);
                        }
                        if (drag) {
                            v.setX(Math.max(0, Math.min(parent.getWidth() - v.getWidth(), e.getRawX() + ox)));
                            v.setY(Math.max(0, Math.min(dotRoom(parent) - v.getHeight(), e.getRawY() + oy)));
                        }
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                        v.setPressed(false);
                        if (!drag) {
                            if (e.getEventTime() - e.getDownTime() >= android.view.ViewConfiguration.getLongPressTimeout())
                                v.performLongClick();
                            else v.performClick();
                            return true;
                        }
                        // stick to the nearer side, keep the height; remembered for every page
                        int m = dp(DOT_MARGIN);
                        float room = dotRoom(parent) - dp(DOT) - 2f * m;
                        float fy = room <= 0 ? 1f : (v.getY() - m) / room;
                        Prefs.setInfoDot(WebBrowserActivity.this,
                                v.getX() + v.getWidth() / 2f > parent.getWidth() / 2f,
                                Math.max(0f, Math.min(1f, fy)));
                        placeInfoDot(true);
                        return true;
                    case android.view.MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        placeInfoDot(true);
                        return true;
                }
                return false;
            }
        });
        parent.post(() -> placeInfoDot(false));
    }

    private static final int DOT = 40, DOT_MARGIN = 12;

    /** Puts the info button where it was left (bottom-right corner at first). */
    /** Height the info button may use: the page area, less the glass bar that floats over its bottom. */
    private int dotRoom(View parent) { return parent.getHeight() - (glassBar ? Glass.barHeight(this) : 0); }

    /** Brings the glass bar back (new page, other tab). */
    private void showBar() {
        if (!glassBar || navBox == null) return;
        navBox.setTag(R.id.nav_autohide, false);
        navBox.animate().translationY(0).setDuration(300).setInterpolator(Fx.spring()).start();
    }

    /**
     * A page too short to scroll would keep its bottom under the bar for good (its last button,
     * a cookie notice): such a page stops above the bar instead; the next page starts under it again.
     */
    private void fitShort(WebView v) {
        if (!glassBar || pull == null) return;
        boolean stuck = v != null && v == web && !v.canScrollVertically(1) && !v.canScrollVertically(-1);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) pull.getLayoutParams();   // host sits in it
        int want = stuck ? Glass.barHeight(this) : 0;
        if (lp.bottomMargin != want) { lp.bottomMargin = want; pull.setLayoutParams(lp); }
    }

    private void placeInfoDot(boolean animate) {
        View parent = (View) infoDot.getParent();
        int w = parent.getWidth(), h = dotRoom(parent);
        if (w == 0 || h <= 0) return;
        int s = dp(DOT), m = dp(DOT_MARGIN);
        float x = Prefs.infoDotEnd(this) ? w - s - m : m;
        float y = m + Math.max(0, h - s - 2 * m) * Prefs.infoDotY(this);
        if (animate) infoDot.animate().x(x).y(y).setDuration(180).start();
        else { infoDot.setX(x); infoDot.setY(y); }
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
            infoDot.setVisibility(View.GONE);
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
                ? "Gõ địa chỉ hoặc từ khoá vào thanh trên cùng. Bấm nút ghim trên thanh địa chỉ để ghim trang vào đây."
                : "Bấm nút ghim trên thanh địa chỉ để ghim thêm trang. Nhấn giữ một ô để bỏ ghim.");
        TextView info = findViewById(R.id.adInfo);
        Ui.lead(info, R.drawable.ic_shield, info.getCurrentTextColor(), 14, "Chặn quảng cáo (lõi Brave): " + (Prefs.webAdblockOn(this) ? WebAdBlock.status() : "đang tắt")
                + "\nLõi trình duyệt: WebView của máy (bản thử) · " + webviewVersion(this));
    }

    private static int colorFor(String s) {
        int[] c = {0xFF7C5CFF, 0xFF1E88E5, 0xFF43A047, 0xFFF4511E, 0xFF8E24AA, 0xFF00897B, 0xFFE53935, 0xFF6D4C41};
        return c[Math.abs(s.hashCode() % c.length)];
    }

    // ------------------------------------------------------------------ long-press menu

    /** Long press (or a page's "Copy" button) on a magnet / ed2k link: NAS, PikPak, Torrent screen, other apps. */
    /** The magnet sheet on screen: a page that fires the same link twice must not stack a second sheet (Sơn 20/12). */
    private android.app.Dialog magnetSheet;

    private void magnetMenu(String m) {
        if (magnetSheet != null && magnetSheet.isShowing()) return;
        boolean ed2k = m.toLowerCase(Locale.ROOT).startsWith("ed2k:");
        Nas q = ed2k ? null : Nas.withQb(this);
        Ui.Sheet sh = new Ui.Sheet(this).header(TorrentStream.nameOf(m), ed2k ? "Link ed2k (eMule)" : "Link magnet", null, 0);
        if (!ed2k) {
            android.widget.TextView swarm = TorrentQuick.swarmLine(this, "");
            sh.view(swarm);
            TorrentQuick.swarmInto(swarm, m, null, null);
            sh.add(R.drawable.ic_play, "Xem ngay (stream trên máy)", "Vừa tải vừa xem, chỉ tải phần sắp chiếu · thoát ra là xoá file tạm",
                    null, false, () -> TorrentQuick.watchNow(this, m));
            if (Prefs.torboxOn(this)) {
                if (TorBox.hasKey(this)) sh.add(R.drawable.ic_cloud, "Xem trên TorBox", "TorBox tải trên mây rồi phát, máy không phải tải torrent",
                        null, false, () -> TorrentQuick.torbox(this, m));
                else sh.add(R.drawable.ic_cloud, "Mở TorBox trên web", "Chép sẵn magnet, mở trang TorBox để dán (gói free không có API)",
                        null, false, () -> TorrentQuick.web(this, m));
            }
            sh.group();
        }
        if (App.api(this).isLoggedIn()) {
            // Sơn 20/12: say at once whether this torrent is already in his PikPak, so it is not added twice
            TextView have = Ui.text(this, "Đang xem PikPak đã có torrent này chưa…", 13, getColor(R.color.text2));
            have.setPadding(Ui.dp(this, 22), Ui.dp(this, 6), Ui.dp(this, 22), Ui.dp(this, 2));
            sh.view(have);
            App.bg(() -> ed2k ? null : App.api(this).findOffline(m), t -> {
                if (t == null) { have.setText(ed2k ? "" : "Chưa có trong PikPak của anh"); return; }
                have.setTextColor(getColor(R.color.green));
                have.setText("✓ Đã có trong PikPak của anh" + (t.done() ? "" : " (đang tải " + t.progress + "%)")
                        + (t.name == null || t.name.isEmpty() ? "" : ": " + t.name));
            }, e -> have.setText(""));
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
        magnetSheet = sh.show();
    }

    // ------------------------------------------------------------------ long-press menu

    /** What a long press hit: a link, a picture, or a picture inside a link. */
    private static class Hit {
        static final int LINK = 1, IMAGE = 2;
        int type;
        String link, src, title;
    }

    /** Long press on the page: links and pictures get the app's menu; text keeps WebView's own selection. */
    private boolean longPress(Tab t) {
        if (t != active || web == null) return false;
        WebView.HitTestResult r = web.getHitTestResult();
        if (r == null) return false;
        int type = r.getType();
        String extra = r.getExtra();
        if (type == WebView.HitTestResult.SRC_ANCHOR_TYPE || type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                || type == WebView.HitTestResult.IMAGE_TYPE) {
            Hit h = new Hit();
            if (type == WebView.HitTestResult.IMAGE_TYPE) {
                h.type = Hit.IMAGE;
                h.src = extra;
                contextMenu(h);
                return true;
            }
            if (type == WebView.HitTestResult.SRC_ANCHOR_TYPE) {
                h.type = Hit.LINK;
                h.link = extra;
            } else {
                h.type = Hit.IMAGE;
                h.src = extra;
            }
            // the link (and its title) under the finger comes back in a message
            Handler handler = new Handler(Looper.getMainLooper(), m -> {
                Bundle b = m.getData();
                String link = b.getString("url");
                if (link != null && !link.isEmpty()) h.link = link;
                String title = b.getString("title");
                if (title != null && !title.isEmpty()) h.title = title;
                if (h.src == null) {
                    String src = b.getString("src");
                    if (src != null && !src.isEmpty() && type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) h.src = src;
                }
                contextMenu(h);
                return true;
            });
            web.requestFocusNodeHref(handler.obtainMessage());
            return true;
        }
        return false;
    }

    private void contextMenu(Hit el) {
        if (el.link != null && (el.link.startsWith("magnet:") || el.link.toLowerCase(Locale.ROOT).startsWith("ed2k:"))) {
            magnetMenu(el.link);
            return;
        }
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        String src = el.src, link = el.link;
        String title = el.title != null && !el.title.isEmpty() ? el.title : null;

        if (el.type == Hit.IMAGE && src != null) {
            if (src.startsWith("http")) {
                labels.add("💾  Lưu ảnh vào " + DownloadService.folderName(this));
                acts.add(() -> saveImage(src));
            }
            labels.add("🖼  Mở ảnh");
            acts.add(() -> { startPage.setVisibility(View.GONE); web.loadUrl(src); });
            labels.add("📋  Sao chép địa chỉ ảnh");
            acts.add(() -> copy(src));
        }
        if (link != null && !link.isEmpty()) {
            PikPakApi.Share sh = link.contains("mypikpak.com/s/") ? PikPakApi.Share.parse(link, null) : null;
            if (sh != null) {
                labels.add("☁  Mở link PikPak trong app");
                acts.add(() -> openShare(sh));
            }
            labels.add("↗  Mở link");
            acts.add(() -> { currentUrl = link; web.loadUrl(link); });
            labels.add("➕  Mở trong thẻ mới");
            acts.add(() -> newTab(link, true));
            labels.add("📋  Sao chép link");
            acts.add(() -> copy(link));
            if (link.startsWith("http")) {
                labels.add("⬇  Tải file ở link này");
                acts.add(() -> downloadLink(link));
                labels.add("⬇  Tải video ở link này (yt-dlp)");
                acts.add(() -> ytdlp(link));
            }
            labels.add("🔖  Ghim link vào trang đầu");
            acts.add(() -> {
                Prefs.setBookmark(this, link, title, true);
                Toast.makeText(this, "Đã ghim", Toast.LENGTH_SHORT).show();
            });
        }
        if (!labels.isEmpty() && !isStartShown()) {
            labels.add("🚫  Ẩn phần tử này (chọn để ẩn)");
            acts.add(() -> startPicker(true));
        }
        if (labels.isEmpty()) return;
        String head = title != null ? title : link != null ? link : src;
        String sub = link != null && !link.equals(head) ? link : null;
        Ui.Sheet sheet = new Ui.Sheet(this).header(head != null && head.length() > 80 ? head.substring(0, 79) + "…" : head,
                sub, el.type == Hit.IMAGE ? src : null, ImageLoader.FULL);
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
        String base = videoName(last, ext);
        DownloadService.enqueueWeb(this, u, base, referer, cookie, userAgent, mediaSize.getOrDefault(u, 0L));
        keepSubs(base);
        Toast.makeText(this, "Đang lưu video vào " + DownloadService.folderName(this)
                + " — xem tiến độ ở thanh thông báo", Toast.LENGTH_LONG).show();
    }

    /** The page's title (or the file's own name) as a file name ending in ext. */
    private String videoName(String last, String ext) {
        String base = currentTitle.isEmpty() ? (last == null ? "video" : last) : currentTitle;
        base = base.replaceAll("[\\\\/:*?\"<>|]", " ").trim();
        if (base.length() > 80) base = base.substring(0, 80).trim();
        if (base.isEmpty()) base = "video";
        if (!base.toLowerCase(Locale.ROOT).endsWith(ext.toLowerCase(Locale.ROOT))) base += ext;
        return base;
    }

    /** An HLS stream: its qualities are read from the playlist, then it is saved piece by piece and made one MP4. */
    private void saveHls(String u) {
        String[] info = media.get(u);
        String referer = info != null && !info[0].isEmpty() ? info[0] : currentUrl;
        String cookie = info != null ? info[1] : CookieManager.getInstance().getCookie(u);
        String ua = userAgent;
        String name = videoName(null, ".mp4");
        HlsGrab.Net net = hlsNet(referer, cookie, ua, 10000);
        HlsGrab.Info known = hlsInfo.get(u);
        double secs = known != null && !known.failed && !known.live ? known.seconds : 0;
        Toast.makeText(this, "Đang đọc các chất lượng…", Toast.LENGTH_SHORT).show();
        App.bg(() -> HlsGrab.variants(net, u), vs -> {
            if (vs.size() <= 1) {
                String v = vs.isEmpty() ? u : vs.get(0).url, a = vs.isEmpty() ? null : vs.get(0).audioUrl;
                startHls(v, a, name, referer, cookie, ua);
                return;
            }
            Ui.Sheet sh = new Ui.Sheet(this).header(name, "Chọn chất lượng để tải", null, 0);
            for (HlsGrab.Variant v : vs) {
                long est = v.bandwidth > 0 && secs > 0 ? (long) (v.bandwidth / 8.0 * secs) : 0;
                String sub = est > 0 ? "khoảng " + App.humanSize(est) + (v.codecs != null ? " · " + v.codecs : "") : v.codecs;
                sh.add(R.drawable.ic_download, v.label(), sub, null, false,
                        () -> startHls(v.url, v.audioUrl, name, referer, cookie, ua));
            }
            sh.show();
        }, e -> Toast.makeText(this, "Không đọc được luồng: " + App.errorText(e), Toast.LENGTH_LONG).show());
    }

    /** Reads playlists with the page's agent, referer and cookie. */
    private static HlsGrab.Net hlsNet(String referer, String cookie, String ua, int timeout) {
        return (url, from, len) -> {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout * 2);
            c.setInstanceFollowRedirects(true);
            if (ua != null) c.setRequestProperty("User-Agent", ua);
            if (referer != null && !referer.isEmpty()) c.setRequestProperty("Referer", referer);
            if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
            if (from >= 0 && len > 0) c.setRequestProperty("Range", "bytes=" + from + "-" + (from + len - 1));
            return c;
        };
    }

    private void startHls(String playlist, String audio, String name, String referer, String cookie, String ua) {
        // a list kept from the page: the download reads its copy in the app's files (lasts when the app is closed)
        java.io.File kept = SAVED_FILES.get(playlist);
        if (kept != null) playlist = kept.toURI().toString();
        // the headers the page sent for this stream, or for the master list it came from
        org.json.JSONObject h = PAGE_HEADERS.get(playlist);
        if (h == null) synchronized (PAGE_HEADERS) {
            for (Map.Entry<String, org.json.JSONObject> e : PAGE_HEADERS.entrySet())
                if (HlsGrab.host(e.getKey()).equals(HlsGrab.host(playlist))) h = e.getValue();
        }
        DownloadService.enqueueHls(this, playlist, audio, name, referer, cookie, ua, h);
        Island.show("Đang tải · " + name, true);
        keepSubs(name);
    }

    /** The film goes to the phone: so do its page's subtitles, under its name. */
    private void keepSubs(String file) {
        List<WebSub> subs = active == null ? null : active.subs.list();
        if (subs == null || subs.isEmpty()) return;
        android.content.Context c = getApplicationContext();
        String film = Library.stripExt(file);
        App.bg(() -> WebSub.keep(c, subs, film), n -> {
            if (n > 0 && !isFinishing()) Toasts.show(this, "Đã lưu " + n + " phụ đề của trang vào thư mục phụ đề");
        }, e -> { });
    }

    /** A file the page started to download: name, size, and Tải (with the page's cookie, referer and agent). */
    private void fileDownload(String u, String ua, String disposition, String mime, long length, boolean video) {
        if (u == null || u.startsWith("blob:") || u.startsWith("data:")) {
            Toast.makeText(this, "Trang tự tạo file này ngay trong trình duyệt, chưa tải được", Toast.LENGTH_LONG).show();
            return;
        }
        String name = android.webkit.URLUtil.guessFileName(u, disposition, mime);
        String cookie = CookieManager.getInstance().getCookie(u);
        String referer = currentUrl;
        String agent = ua != null && !ua.isEmpty() ? ua : userAgent;
        Runnable go = () -> {
            DownloadService.enqueueWeb(this, u, name, referer, cookie, agent, Math.max(0, length));
            Island.show("Đang tải · " + name, true);
        };
        if (!video && !Prefs.dlAskWeb(this)) { go.run(); return; }
        Ui.Sheet sh = new Ui.Sheet(this).header(name,
                (length > 0 ? App.humanSize(length) + " · " : "") + Uri.parse(u).getHost(), null, 0);
        sh.add(R.drawable.ic_download, "Tải về", "Lưu vào " + DownloadService.folderName(this), null, false, go);
        if (video) sh.add(R.drawable.ic_play, "Phát", () -> play(u, null));
        sh.add(R.drawable.ic_copy, "Sao chép link", () -> copy(u));
        sh.show();
    }

    /** "Tải file ở link này" from the long-press menu. */
    private void downloadLink(String link) {
        if (link.toLowerCase(Locale.ROOT).contains(".m3u8")) { saveHls(link); return; }
        String name = android.webkit.URLUtil.guessFileName(link, null, null);
        DownloadService.enqueueWeb(this, link, name, currentUrl, CookieManager.getInstance().getCookie(link), userAgent, 0);
        Island.show("Đang tải · " + name, true);
    }

    private static boolean ytPage(String u) {
        if (u == null) return false;
        Uri x = Uri.parse(u);
        String h = x.getHost(), p = x.getPath() == null ? "" : x.getPath();
        if (h == null) return false;
        if (h.equals("youtu.be")) return p.length() > 1;
        return h.endsWith("youtube.com") && (p.startsWith("/watch") || p.startsWith("/shorts/") || p.startsWith("/live/"));
    }

    private boolean ytPage() { return !isStartShown() && ytPage(currentUrl); }

    /** Reads a page with yt-dlp and offers its qualities. */
    private void ytdlp(String page) {
        if (page == null || !page.startsWith("http")) return;
        Ytdl.offer(this, page, CookieManager.getInstance().getCookie(page), currentUrl, userAgent);
    }

    /** Opens a page in a new tab of this browser (TorBox's site from the magnet sheet). */
    void openTab(String url) { newTab(url, true); }

    /** Puts text on the clipboard without the magnet sheet popping up for it. */
    void copyQuiet(String text) {
        ownCopy = text;
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(android.content.ClipData.newPlainText("link", text));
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

    private boolean sameSite(String link) { return sameSite(link, currentUrl); }

    private static boolean sameSite(String link, String page) {
        String h = Uri.parse(link).getHost();
        String cur = Uri.parse(page).getHost();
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
                web.loadUrl(target);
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
        // YouTube's player fetches the video in small pieces (googlevideo …&mime=video): not a file to save;
        // YouTube is saved with yt-dlp instead
        if (q.contains("googlevideo.com/")) return false;
        return q.contains("mime=video") || q.contains(".m3u8?");
    }

    private final Map<String, Long> mediaSize = new java.util.concurrent.ConcurrentHashMap<>();
    /** HLS playlists read ahead (qualities, length), so the list can tell the streams apart. */
    private final Map<String, HlsGrab.Info> hlsInfo = new java.util.concurrent.ConcurrentHashMap<>();
    private boolean hlsReading;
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
        boolean yt = ytPage();
        boolean any = !media.isEmpty() || yt;
        int hls = 0;
        for (String u : media.keySet()) if (!isDirect(u) && !u.toLowerCase(Locale.ROOT).contains(".mpd")) hls++;
        boolean save = direct > 0 || hls > 0 || yt;
        iconText(playBtn, save ? R.drawable.ic_download : R.drawable.ic_play_fill,
                (save ? "Tải video" : "Video trên trang") + (media.size() > 1 ? " · " + media.size() : ""), getColor(R.color.on_accent));
        playBtn.setVisibility(any && !fullScreen && !picking ? View.VISIBLE : View.GONE);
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
        if (media.isEmpty() && ytPage()) { ytdlp(currentUrl); return; }
        if (media.isEmpty()) return;
        // read every HLS playlist first (a second or two), so each row can say what it is
        List<String[]> toRead = new ArrayList<>();
        for (Map.Entry<String, String[]> e : media.entrySet()) {
            String u = e.getKey();
            HlsGrab.Info old = hlsInfo.get(u);
            boolean stale = old == null || (old.failed && System.currentTimeMillis() - old.at > 20000);   // try a failed one again
            if (!isDirect(u) && !u.toLowerCase(Locale.ROOT).contains(".mpd") && stale)
                toRead.add(new String[]{u, e.getValue()[0], e.getValue()[1]});
        }
        if (!toRead.isEmpty()) {
            if (hlsReading) return;
            hlsReading = true;
            Toast.makeText(this, "Đang đọc các video trên trang…", Toast.LENGTH_SHORT).show();
            String ua = userAgent;
            App.bg(() -> {
                List<Thread> ts = new ArrayList<>();
                for (String[] r : toRead) {
                    Thread t = new Thread(() -> hlsInfo.put(r[0], HlsGrab.probe(hlsNet(r[1].isEmpty() ? null : r[1], r[2], ua, 6000), r[0])));
                    t.start();
                    ts.add(t);
                }
                for (Thread t : ts) t.join(15000);
                for (String[] r : toRead) {
                    HlsGrab.Info cur = hlsInfo.get(r[0]);
                    if (cur == null || System.currentTimeMillis() - cur.at > 16000) {   // still reading after 15 s
                        HlsGrab.Info f = new HlsGrab.Info();
                        f.failed = true;
                        f.why = "đọc quá lâu";
                        hlsInfo.put(r[0], f);
                    }
                }
                return true;
            }, ok -> { hlsReading = false; if (!isFinishing()) mediaSheet(); },
               e -> {
                hlsReading = false;
                for (String[] r : toRead) { HlsGrab.Info f = new HlsGrab.Info(); f.failed = true; f.why = App.errorText(e); hlsInfo.put(r[0], f); }
                if (!isFinishing()) mediaSheet();
            });
            return;
        }
        List<String> list = sortedMedia();
        // a quality of a master playlist that is also on the list is shown inside the master's row
        java.util.Set<String> inMaster = new java.util.HashSet<>();
        for (String u : list) {
            HlsGrab.Info in = hlsInfo.get(u);
            if (in != null && in.master) for (HlsGrab.Variant v : in.variants) {
                inMaster.add(noQuery(v.url));
                if (v.audioUrl != null) inMaster.add(noQuery(v.audioUrl));
            }
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<String> shown = new ArrayList<>();
        for (String u : list) {
            if (inMaster.contains(noQuery(u))) continue;   // a quality of a master on the list (token may differ)
            HlsGrab.Info in = hlsInfo.get(u);
            if (in != null && in.failed && !isDirect(u)) {
                if (!seen.add("f" + noQuery(u))) continue;   // same playlist, other token
            } else if (in != null && !in.failed) {
                // the same stream under another address (new token, other CDN) counts once
                String key = in.master ? "m" + in.variants.size() + ":" + Math.round(in.seconds) + ":" + in.firstSeg
                        : "p" + in.segs + ":" + Math.round(in.seconds) + ":" + in.firstSeg;
                if (!seen.add(key)) continue;
            }
            shown.add(u);
        }
        list = shown;
        list.sort((a, b) -> {
            boolean da = isDirect(a), db = isDirect(b);
            if (da != db) return da ? -1 : 1;
            if (!da) {   // longest stream first, short clips (ads, previews) last
                return Double.compare(hlsSecs(b), hlsSecs(a));
            }
            return Long.compare(mediaSize.getOrDefault(b, 0L), mediaSize.getOrDefault(a, 0L));
        });
        Ui.Sheet sh = new Ui.Sheet(this).header(currentTitle.isEmpty() ? "Video trên trang" : currentTitle,
                list.size() + " video tìm thấy trên trang này", null, 0);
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
            } else if (!u.toLowerCase(Locale.ROOT).contains(".mpd")) {
                String[] t = hlsText(hlsInfo.get(u));
                sh.add(R.drawable.ic_download, t[0], t[1] + " · " + where(u), "Tải", false, () -> saveHls(u));
            } else {
                anyStream = true;
                sh.add(R.drawable.ic_play, "DASH · dạng luồng",
                        "Chỉ xem được, chưa tải được · " + where(u), "Phát", false, () -> play(u, null));
            }
        }
        List<WebSub> subs = active == null ? new ArrayList<>() : active.subs.list();
        if (!subs.isEmpty()) {
            java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
            for (WebSub s : subs) names.add(s.title());
            sh.group().add(R.drawable.ic_cc, "Phụ đề của trang: " + String.join(", ", names),
                    "Có sẵn trong nút CC khi phát trong app, tải phim thì lưu kèm", null, false, () -> { });
        }
        sh.group()
                .add(R.drawable.ic_download, "Tải bằng yt-dlp", "Đọc cả trang, chọn chất lượng (YouTube và nhiều trang khác)",
                        null, false, () -> ytdlp(currentUrl))
                .add(R.drawable.ic_play, "Phát trong app", this::playInApp)
                .add(R.drawable.ic_open_in_new, "Phát bằng trình phát khác…", this::playWithChooser);
        if (anyStream) {
            sh.group().add(R.drawable.ic_info, "Vì sao DASH chưa tải được?",
                    "Trang phát video thành nhiều mảnh theo dạng DASH (.mpd). Thử Tải bằng yt-dlp", null, false, () -> { });
        }
        sh.show();
    }

    private static String noQuery(String u) {
        int q = u.indexOf('?');
        return q < 0 ? u : u.substring(0, q);
    }

    private double hlsSecs(String u) {
        HlsGrab.Info in = hlsInfo.get(u);
        return in == null || in.failed ? -1 : in.live ? Double.MAX_VALUE : in.seconds;
    }

    private static String clock(double secs) {
        long s = Math.round(secs);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Title and second line of an HLS row: qualities, length, rough size, or that it is short or live. */
    private static String[] hlsText(HlsGrab.Info in) {
        if (in == null) return new String[]{"HLS · chưa đọc được luồng", "Vẫn bấm Tải được"};
        if (in.failed) return new String[]{"HLS · chưa đọc được luồng",
                (in.why == null || in.why.isEmpty() ? "" : "Lý do: " + in.why + " · ") + "vẫn bấm Tải được"};
        StringBuilder q = new StringBuilder();
        if (in.master) {
            java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
            for (HlsGrab.Variant v : in.variants) names.add(v.height > 0 ? v.height + "p" : v.resolution != null ? v.resolution : "Tự động");
            q.append(String.join(", ", names));
        } else {
            q.append("1 chất lượng");
        }
        if (in.live) return new String[]{"Trực tiếp · " + q, "Ghi lại khi bấm Tải, bấm tạm dừng để dừng và lưu"};
        boolean small = in.seconds > 0 && in.seconds < 90;
        String title = (small ? "Đoạn ngắn" : "Video") + (in.seconds > 0 ? " " + clock(in.seconds) : "") + " · " + q;
        String sub;
        if (small) sub = "Có thể là quảng cáo hoặc đoạn xem trước";
        else if (in.master && in.variants.size() > 1) {
            long best = in.size(in.variants.get(0));
            sub = "Bấm Tải để chọn chất lượng" + (best > 0 ? " · bản cao nhất khoảng " + App.humanSize(best) : "");
        } else {
            long sz = in.master ? in.size(in.variants.get(0)) : 0;
            sub = sz > 0 ? "Khoảng " + App.humanSize(sz) : in.segs + " mảnh";
        }
        return new String[]{title, sub};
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
        return kind + " · " + where(u) + "\n" + (last.length() > 48 ? last.substring(0, 47) + "…" : last);
    }

    /** @param player null = default from settings; VLC/Exo constant or an app's package name */
    private void play(String u, String player) {
        hideCustom();
        if (web != null) web.evaluateJavascript(   // pauses the page's own player
                "document.querySelectorAll('video,audio').forEach(function(v){try{v.pause()}catch(x){}})", null);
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
        // the page's own subtitles go along: on by themselves when Vietnamese, else offered in the CC panel. Files Sơn
        // already has for this film come first.
        ArrayList<String> su = new ArrayList<>(), sn = new ArrayList<>();
        for (PikPakApi.PFile f : LocalSubs.list(this, null, title)) { su.add(f.webContentLink); sn.add(f.name); }
        List<WebSub> of = active == null ? new ArrayList<>() : active.subs.list();
        boolean quiet = su.isEmpty() && !of.isEmpty() && of.get(0).rank() != 0;
        for (WebSub s : of) { su.add(s.address()); sn.add(s.fileName()); }
        startActivity(new Intent(this, target)
                .putStringArrayListExtra("subUrls", su)
                .putStringArrayListExtra("subNames", sn)
                .putExtra("subsQuiet", quiet)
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
        web.loadUrl(target);
    }

    private void openShare(PikPakApi.Share sh) {
        PikLinks.open(this, sh);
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
            if (!m.releaseDate.isEmpty()) sb.append("\n\nPhát hành: ").append(m.releaseDate);
            if (m.runtimeMin > 0) sb.append(m.releaseDate.isEmpty() ? "\n\n" : " · ").append(m.runtimeMin).append(" phút");
            if (!m.maker.isEmpty()) sb.append("\nHãng: ").append(m.maker);
            if (!m.actorNames().isEmpty()) sb.append("\nDiễn viên: ").append(m.actorNames());
            if (!m.displayTags().isEmpty()) sb.append("\nThể loại: ").append(String.join(", ", m.displayTags()));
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

    // ------------------------------------------------------------------ ad blocker and engine info

    /** "WebView 132.0.6834.163 (com.huawei.webview)" — the phone's WebView, to see if it is new enough. */
    static String webviewVersion(android.content.Context c) {
        try {
            android.content.pm.PackageInfo p = WebView.getCurrentWebViewPackage();
            if (p == null) return "không rõ";
            return p.versionName + " (" + p.packageName + ")";
        } catch (Throwable t) {
            return "không rõ";
        }
    }

    private void adblockSheet() {
        String host = Uri.parse(currentUrl).getHost();
        boolean page = !isStartShown() && !currentUrl.isEmpty() && host != null;
        Ui.Sheet sh = new Ui.Sheet(this).header("Chặn quảng cáo", "Lõi chặn của Brave · " + WebAdBlock.summary(this)
                + (Prefs.webDnsAll(this) ? "\nMọi trang đi qua " + WebDoh.name(this) : ""), null, 0);
        sh.toggle(R.drawable.ic_shield, "Chặn quảng cáo và theo dõi",
                page && active != null ? "Trang này: đã chặn " + active.blocked.get() + " mục" : null,
                Prefs.webAdblockOn(this), v -> {
                    Prefs.setWebAdblockOn(this, v);
                    if (!isStartShown() && web != null) web.reload();
                });
        if (page) {
            sh.toggle(R.drawable.ic_block, "Chặn trên " + AdBlock.baseDomain(host),
                    "Tắt nếu trang bị lỗi khi chặn", !AdBlock.allowedSite(this, host), v -> {
                        AdBlock.setAllowedSite(this, host, !v);
                        if (web != null) web.reload();
                    });
            if (WebAdBlock.bannersOn(this) && !AdBlock.allowedSite(this, host))
                sh.toggle(R.drawable.ic_visibility_off, "Tự ẩn banner trên " + AdBlock.baseDomain(host),
                        "Tắt nếu trang bị ẩn nhầm phần không phải quảng cáo", !WebAdBlock.bannersOffOn(this, host), v -> {
                            WebAdBlock.setBannersOffOn(this, host, !v);
                            if (web != null) web.reload();
                        });
            if ((Prefs.webDohOn(this) || WebDoh.savedSite(this, host)) && !Prefs.webDnsAll(this))
                sh.toggle(R.drawable.ic_globe, "Đi vòng qua " + WebDoh.name(this) + " trên " + WebDoh.site(host),
                        active != null && active.viaDoh ? "Trang này đang tải qua " + WebDoh.name(this)
                                : "Bật khi nhà mạng chặn trang (lỗi connection refused)",
                        WebDoh.savedSite(this, host), v -> {
                            WebDoh.setSite(this, host, v);
                            reloadPage();
                        });
        }
        if (page) {
            sh.group().add(R.drawable.ic_visibility_off, "Chọn phần tử để ẩn",
                    "Chạm vào quảng cáo còn sót, bấm Ẩn: lần sau trang này tự ẩn", null, false, () -> startPicker(false));
            int hidden = WebAdBlock.hiddenOnSite(this, host);
            if (hidden > 0) sh.add(R.drawable.ic_visibility, "Bỏ các phần tử đã ẩn trên trang này", host, String.valueOf(hidden),
                    false, () -> {
                        WebAdBlock.unhideSite(this, host);
                        WebAdBlockUi.rebuild(this, this::reloadPage);
                        reloadPage();
                    });
        }
        if (WebFrag.supported()) {
            sh.group().toggle(R.drawable.ic_globe, "Tách gói để qua chặn tên trang", WebFrag.status(this),
                    Prefs.webFrag(this), v -> {
                        Prefs.setWebFrag(this, v);
                        WebFrag.apply(this, this::reloadPage);
                    });
            sh.add(R.drawable.ic_edit, "Cách tách gói", WebFrag.modeName(this), null, false, this::fragModeSheet);
        }
        sh.group().add(R.drawable.ic_shield, "Chọn danh sách lọc", WebAdBlock.pickedNames(this), null, false,
                () -> WebAdBlockUi.listsSheet(this, this::reloadPage));
        sh.add(R.drawable.ic_edit, "Quy tắc riêng và link danh sách", "Cú pháp uBlock, mỗi dòng một quy tắc", null, false,
                () -> new Ui.Sheet(this).title("Bộ lọc riêng")
                        .add(R.drawable.ic_edit, "Quy tắc riêng", () -> WebAdBlockUi.rulesDialog(this, this::reloadPage))
                        .add(R.drawable.ic_link, "Danh sách lọc bằng link", () -> WebAdBlockUi.customDialog(this, this::reloadPage))
                        .show());
        sh.add(R.drawable.ic_refresh, "Cập nhật bộ lọc ngay", "Tải lại mọi danh sách đang chọn",
                null, false, () -> {
                    Toast.makeText(this, "Đang tải bộ lọc…", Toast.LENGTH_SHORT).show();
                    App.bg(WebAdBlock.EXEC, () -> WebAdBlock.update(this),
                            n -> Toast.makeText(this, "Đã cập nhật " + n + " danh sách lọc", Toast.LENGTH_SHORT).show(),
                            e -> Toast.makeText(this, App.errorText(e), Toast.LENGTH_LONG).show());
                });
        sh.show();
    }

    private void startPicker0() { startPicker(false); }

    private void fragModeSheet() {
        Ui.Sheet sh = new Ui.Sheet(this).header("Cách tách gói", "Trang vẫn bị chặn thì thử cách khác", null, 0);
        String cur = Prefs.webFragMode(this);
        for (int i = 0; i < WebFrag.MODES.length; i++) {
            String m = WebFrag.MODES[i];
            sh.add(m.equals(cur) ? R.drawable.ic_check : 0, WebFrag.MODE_NAMES[i], null, null, false, () -> {
                Prefs.setWebFragMode(this, m);
                Prefs.setWebFrag(this, true);
                WebFrag.apply(this, this::reloadPage);
            });
        }
        sh.show();
    }

    private void reloadPage() {
        if (!isStartShown() && web != null) web.reload();
    }

    // ------------------------------------------------------------------ menu

    private void menu() {
        stashActive();
        boolean page = !isStartShown() && !currentUrl.isEmpty();
        Ui.Sheet sh = new Ui.Sheet(this);
        sh.actions(
                new Ui.Sheet.Item(R.drawable.ic_arrow_back, "Quay lại", page && web != null && web.canGoBack(), () -> web.goBack()),
                new Ui.Sheet.Item(R.drawable.ic_arrow_forward, "Tiến", page && web != null && web.canGoForward(), () -> web.goForward()),
                new Ui.Sheet.Item(R.drawable.ic_share, "Chia sẻ", page, () -> {
                    Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, currentUrl);
                    startActivity(Intent.createChooser(i, "Chia sẻ trang"));
                }),
                new Ui.Sheet.Item(R.drawable.ic_refresh, "Làm mới", page, () -> web.reload()));
        if (page) {
            boolean pinned = Prefs.isBookmarked(this, currentUrl);
            sh.add(pinned ? R.drawable.ic_star : R.drawable.ic_star_border,
                    pinned ? "Bỏ ghim khỏi trang đầu" : "Ghim vào trang đầu", this::toggleBookmark);
            sh.add(R.drawable.ic_search, "Tìm trong trang", this::showFind);
            sh.add(R.drawable.ic_style, "Cỡ chữ trang", null, zoomOf(currentUrl) + "%", false, this::zoomSheet);
            if (!active.plain) sh.add(R.drawable.ic_visibility_off, "Chọn phần tử để ẩn", this::startPicker0);
            sh.toggle(R.drawable.ic_desktop, "Trang web cho máy tính", null, active.desktop, this::setDesktop);
            sh.toggle(R.drawable.ic_globe, "Mở lại kiểu nguyên bản", active.plain
                            ? "Thẻ này đang không chặn quảng cáo, không bắt link theo nội dung"
                            : "Cho trang báo trình duyệt không được hỗ trợ; tạm tắt chặn quảng cáo ở thẻ này",
                    active.plain, this::setPlain);
        }
        if (!CLOSED.isEmpty()) {
            String[] last = CLOSED.peekFirst();
            sh.add(R.drawable.ic_history, "Mở lại thẻ vừa đóng", last[1] == null || last[1].isEmpty() ? hostOf(last[0]) : last[1], null, false, this::reopenTab);
        }
        String host = Uri.parse(currentUrl).getHost();
        boolean on = Prefs.webAdblockOn(this) && (!page || host == null || !AdBlock.allowedSite(this, host));
        sh.add(R.drawable.ic_shield, "Chặn quảng cáo",
                active != null && active.plain && page ? "Đang tắt: thẻ này mở kiểu nguyên bản"
                        : !on ? "Đang tắt" + (Prefs.webAdblockOn(this) ? " trên trang này" : "")
                        : page && active != null ? "Trang này: đã chặn " + active.blocked.get() + " mục · " + WebAdBlock.status()
                        : WebAdBlock.status(),
                null, false, this::adblockSheet);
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
            sh.add(R.drawable.ic_download, "Tải video trên trang (yt-dlp)", null, null, false, () -> ytdlp(currentUrl));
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

    // ------------------------------------------------------------------ pull down to load again

    private androidx.swiperefreshlayout.widget.SwipeRefreshLayout pull;

    private void setupPull() {
        pull = findViewById(R.id.webPull);
        ListFx.style(pull);
        pull.setOnChildScrollUpCallback((p, child) -> !(web instanceof PullWeb) || picking || fullScreen || isStartShown() || ((PullWeb) web).above());
        pull.setOnRefreshListener(() -> {
            reloadPage();
            // the thin bar at the top tells how far the page is; the circle only says the pull was taken
            pull.postDelayed(() -> pull.setRefreshing(false), 700);
        });
    }

    // ------------------------------------------------------------------ the letters' size, kept for each site

    private android.content.SharedPreferences zooms() { return getSharedPreferences("webzoom", MODE_PRIVATE); }

    private int zoomOf(String u) { return zooms().getInt(hostOf(u), 100); }

    private void applyZoom(WebView v, String u) {
        int z = zoomOf(u);
        if (v != null && v.getSettings().getTextZoom() != z) v.getSettings().setTextZoom(z);
    }

    private void zoomSheet() {
        final int[] sizes = {75, 90, 100, 110, 125, 150, 175, 200};
        String site = hostOf(currentUrl);
        int now = zoomOf(currentUrl), at = 2;
        String[] names = new String[sizes.length];
        for (int i = 0; i < sizes.length; i++) {
            names[i] = sizes[i] + "%" + (sizes[i] == 100 ? " (như trang)" : "");
            if (sizes[i] == now) at = i;
        }
        new AlertDialog.Builder(this).setTitle("Cỡ chữ của " + site)
                .setSingleChoiceItems(names, at, (d, w) -> {        // seen at once behind the box
                    if (sizes[w] == 100) zooms().edit().remove(site).apply();
                    else zooms().edit().putInt(site, sizes[w]).apply();
                    applyZoom(web, currentUrl);
                })
                .setPositiveButton("Xong", null).show();
    }

    private void setDesktop(boolean on) {
        active.desktop = on;
        if (web == null) return;
        applyDesktop(web, active);
        userAgent = web.getSettings().getUserAgentString();
        web.reload();
    }

    /** Our scripts and the bridge cannot be taken out of a WebView in use: the tab gets a new one, and loads its page again. */
    private void setPlain(boolean on) {
        Tab t = active;
        if (t == null || web == null) return;
        closeFind();
        picking = false;
        t.plain = on;
        String u = currentUrl;
        web = null;
        host.removeAllViews();
        destroyView(t);
        t.w = openView(t);
        web = t.w;
        host.addView(web);
        web.onResume();
        userAgent = web.getSettings().getUserAgentString();
        canGoBack = canGoForward = false;
        if (!u.isEmpty()) web.loadUrl(u);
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
            // as in Safari: while typing, the round × takes the place of the tabs and the menu
            findViewById(R.id.bTabs).setVisibility(has ? View.GONE : View.VISIBLE);
            findViewById(R.id.bMenu).setVisibility(has ? View.GONE : View.VISIBLE);
            findViewById(R.id.urlCancel).setVisibility(has ? View.VISIBLE : View.GONE);
            paintClear();
            if (has) renderPalette("");
        });
        findViewById(R.id.urlCancel).setOnClickListener(v -> stopTyping());
        findViewById(R.id.urlClear).setOnClickListener(v -> {
            url.setText("");
            url.requestFocus();
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(url, 0);
        });
        url.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                paintClear();
                if (url.hasFocus()) {
                    String q = e.toString().trim();
                    renderPalette(q.equals(currentUrl) ? "" : q);
                }
            }
        });
    }

    /** The small × in the address bar: only while typing, and only with something to clear. */
    private void paintClear() {
        findViewById(R.id.urlClear).setVisibility(url.hasFocus() && url.getText().length() > 0 ? View.VISIBLE : View.GONE);
    }

    /** Not going anywhere after all: the page stays, and so does its address. */
    private void stopTyping() {
        hidePalette();
        url.setText(isStartShown() ? "" : currentUrl);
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
                LinearLayout row = Ui.row(this, R.drawable.ic_search, s2, null, null, false,
                        () -> { hidePalette(); go(Prefs.searchUrl(this, s2)); });
                // ↖ puts the words in the address bar, to go on typing
                ImageView up = new ImageView(this);
                up.setImageResource(R.drawable.ic_fill_up);
                up.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.text2)));
                up.setPadding(dp(10), dp(8), dp(10), dp(8));
                up.setContentDescription("Đưa lên thanh địa chỉ để sửa");
                up.setOnClickListener(v -> {
                    url.setText(s2 + " ");
                    url.setSelection(url.getText().length());
                });
                row.addView(up, new LinearLayout.LayoutParams(dp(44), dp(40)));
                Ui.addRow(this, group, row);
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

    private String lastFind = "";

    private void setupFind() {
        EditText ft = findViewById(R.id.findText);
        ft.setOnEditorActionListener((v, id, ev) -> { find(false); return true; });
        ft.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                findViewById(R.id.findClear).setVisibility(e.length() > 0 ? View.VISIBLE : View.GONE);
                find(false);
            }
        });
        findViewById(R.id.findClear).setOnClickListener(v -> { ft.setText(""); ft.requestFocus(); });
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
        if (q.isEmpty() || web == null) {
            count.setText("");
            lastFind = "";
            if (web != null) web.clearMatches();
            return;
        }
        if (!q.equals(lastFind)) {
            lastFind = q;
            web.findAllAsync(q);
        } else {
            web.findNext(!back);
        }
    }

    private void closeFind() {
        View fb = findViewById(R.id.findBar);
        if (fb == null || fb.getVisibility() != View.VISIBLE) return;
        fb.setVisibility(View.GONE);
        findViewById(R.id.urlRow).setVisibility(View.VISIBLE);
        lastFind = "";
        if (web != null) web.clearMatches();
        EditText ft = findViewById(R.id.findText);
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(ft.getWindowToken(), 0);
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
