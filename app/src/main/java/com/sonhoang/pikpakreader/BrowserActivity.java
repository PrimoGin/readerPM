package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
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
import java.util.List;

/** Plain in-app browser: bookmarks, ad blocking, full-screen video, downloads, PikPak links open in the app. */
public class BrowserActivity extends AppCompatActivity {

    private WebView web;
    private EditText url;
    private ImageView star;
    private ProgressBar progress;
    private TextView banner;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private final List<PikPakApi.Share> pageShares = new ArrayList<>();
    private String pageCode;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_browser);
        web = findViewById(R.id.web);
        url = findViewById(R.id.url);
        star = findViewById(R.id.bStar);
        progress = findViewById(R.id.pageProgress);
        banner = findViewById(R.id.banner);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(false);              // no pop-up windows
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (Prefs.adblockOn(BrowserActivity.this) && AdBlock.blocked(req.getUrl())) return AdBlock.empty();
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String u = req.getUrl().toString();
                PikPakApi.Share sh = u.contains("mypikpak.com/s/") ? PikPakApi.Share.parse(u, null) : null;
                if (sh != null) {
                    openShare(sh);
                    return true;
                }
                String scheme = req.getUrl().getScheme();
                if (scheme != null && !scheme.startsWith("http")) {
                    // intent://, market:// … : hand to Android, but never silently
                    try {
                        startActivity(Intent.parseUri(u, Intent.URI_INTENT_SCHEME));
                    } catch (Exception ignored) { }
                    return true;
                }
                return false;
            }

            @Override
            public void onPageStarted(WebView view, String u, Bitmap favicon) {
                if (!url.hasFocus()) url.setText(u);
                banner.setVisibility(View.GONE);
                pageShares.clear();
                pageCode = null;
                updateStar();
            }

            @Override
            public void onPageFinished(WebView view, String u) {
                if (!url.hasFocus()) url.setText(u);
                updateStar();
                if (Prefs.adblockOn(BrowserActivity.this)) {
                    view.evaluateJavascript("(function(){var s=document.createElement('style');s.textContent="
                            + JSONObject.quote(AdBlock.HIDE_CSS) + ";document.head&&document.head.appendChild(s);})()",
                            null);
                }
                scanPage();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int p) {
                progress.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
                progress.setProgress(p);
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

        web.setDownloadListener((u, ua, disposition, mime, length) -> {
            String name = URLUtil.guessFileName(u, disposition, mime);
            new AlertDialog.Builder(this)
                    .setTitle("Tải về?")
                    .setMessage(name + (length > 0 ? "\n" + App.humanSize(length) : ""))
                    .setPositiveButton("Tải", (d, w) -> {
                        try {
                            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(u))
                                    .setTitle(name)
                                    .setMimeType(mime)
                                    .addRequestHeader("User-Agent", ua)
                                    .setNotificationVisibility(
                                            DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                            String ck = CookieManager.getInstance().getCookie(u);
                            if (ck != null) r.addRequestHeader("Cookie", ck);
                            ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
                            Toast.makeText(this, "Đang tải về thư mục Download", Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(this, "Không tải được: " + App.errorText(e), Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton("Huỷ", null)
                    .show();
        });

        url.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                go(url.getText().toString());
                return true;
            }
            return false;
        });
        findViewById(R.id.bBack).setOnClickListener(v -> finish());
        findViewById(R.id.bReload).setOnClickListener(v -> web.reload());
        star.setOnClickListener(v -> toggleBookmark());
        findViewById(R.id.bMenu).setOnClickListener(v -> menu());
        banner.setOnClickListener(v -> bannerClick());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (customView != null) web.getWebChromeClient().onHideCustomView();
                else if (web.canGoBack()) web.goBack();
                else finish();
            }
        });

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
        } else {
            String start = getIntent().getStringExtra("url");
            if (start != null && !start.isEmpty()) go(start);
            else {
                url.requestFocus();
                getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            }
        }
    }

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
        web.loadUrl(target);
    }

    private void openShare(PikPakApi.Share sh) {
        Prefs.addShareLink(this, sh.id, sh.passCode, null);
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
            android.widget.LinearLayout box = new android.widget.LinearLayout(this);
            box.setOrientation(android.widget.LinearLayout.VERTICAL);
            int pad = Math.round(18 * getResources().getDisplayMetrics().density);
            box.setPadding(pad, pad / 2, pad, 0);
            ImageView cover = new ImageView(this);
            cover.setAdjustViewBounds(true);
            box.addView(cover, new android.widget.LinearLayout.LayoutParams(-1, -2));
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
        boolean on = u != null && Prefs.isBookmarked(this, u);
        star.setImageResource(on ? R.drawable.ic_bookmark : R.drawable.ic_bookmark_border);
    }

    private void toggleBookmark() {
        String u = web.getUrl();
        if (u == null) return;
        boolean on = !Prefs.isBookmarked(this, u);
        Prefs.setBookmark(this, u, web.getTitle(), on);
        Toast.makeText(this, on ? "Đã thêm vào trang chủ" : "Đã bỏ khỏi trang chủ", Toast.LENGTH_SHORT).show();
        updateStar();
    }

    private void menu() {
        List<JSONObject> bms = Prefs.bookmarks(this);
        List<String> labels = new ArrayList<>();
        labels.add((Prefs.adblockOn(this) ? "✓" : "○") + "  Chặn quảng cáo");
        labels.add("↻  Tải lại không dùng cache");
        labels.add("⇱  Mở bằng trình duyệt ngoài");
        for (JSONObject b : bms) labels.add("★  " + b.optString("title"));
        new AlertDialog.Builder(this)
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    if (w == 0) {
                        Prefs.setAdblockOn(this, !Prefs.adblockOn(this));
                        web.reload();
                    } else if (w == 1) {
                        web.clearCache(false);
                        web.reload();
                    } else if (w == 2) {
                        if (web.getUrl() != null) {
                            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(web.getUrl()))); }
                            catch (Exception ignored) { }
                        }
                    } else {
                        go(bms.get(w - 3).optString("url"));
                    }
                })
                .show();
    }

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
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
