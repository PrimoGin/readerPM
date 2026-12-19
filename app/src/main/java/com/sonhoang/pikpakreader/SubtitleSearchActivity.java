package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.util.Base64;
import android.view.Menu;
import android.view.MenuItem;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Subtitle Nexus inside the app: searches the movie code, and any .srt/.ass/.vtt the user downloads
 * there is saved for this movie and used by the players.
 */
public class SubtitleSearchActivity extends AppCompatActivity {

    public static final String START = "https://subtitlenexus.com/products/user-subtitles/";

    private WebView web;
    private String code, movieKey;
    private boolean searched = false;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        code = getIntent().getStringExtra("code");
        movieKey = getIntent().getStringExtra("movieKey");
        setTitle("Phụ đề · " + (code == null ? "" : code));
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Bridge(), "PikPakReader");

        web.setWebViewClient(new WebViewClient() {
            // every WebView shares one renderer: a client that does not handle its loss lets Android kill the app
            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                try { ((android.view.ViewGroup) view.getParent()).removeView(view); } catch (Exception ignored) { }
                try { view.destroy(); } catch (Exception ignored) { }
                Toast.makeText(SubtitleSearchActivity.this, "Trang bị lỗi, mở lại giúp nhé", Toast.LENGTH_SHORT).show();
                finish();
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String u = request.getUrl().toString();
                if (looksLikeSubtitle(u)) {
                    download(u, null, null);
                    return true;
                }
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (!searched && code != null && url.startsWith(START)) {
                    searched = true;
                    fillSearch();
                }
            }
        });
        web.setDownloadListener((url, ua, disposition, mime, length) -> download(url, disposition, mime));

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(START);
        Toast.makeText(this, "Mở phụ đề phù hợp rồi bấm tải .srt, app sẽ tự gắn vào phim",
                Toast.LENGTH_LONG).show();
    }

    /** Type the movie code into the site's search box (whatever its field is called) and submit. */
    private void fillSearch() {
        String js = "(function(){var c=" + org.json.JSONObject.quote(code) + ";"
                + "var i=document.querySelector('input[type=search]')"
                + "||document.querySelector('input[name*=search i]')"
                + "||document.querySelector('input[name=q]')"
                + "||document.querySelector('input[placeholder*=earch]');"
                + "if(!i)return 'none';i.value=c;"
                + "i.dispatchEvent(new Event('input',{bubbles:true}));"
                + "if(i.form){i.form.submit();return 'form';}"
                + "i.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',keyCode:13,bubbles:true}));"
                + "return 'key';})()";
        web.evaluateJavascript(js, r -> {
            if (r != null && r.contains("none")) {
                Toast.makeText(this, "Không thấy ô tìm kiếm, hãy tự gõ mã " + code, Toast.LENGTH_LONG).show();
            }
        });
    }

    static boolean looksLikeSubtitle(String u) {
        String p = u.toLowerCase(Locale.ROOT).split("[?#]")[0];
        return p.endsWith(".srt") || p.endsWith(".ass") || p.endsWith(".ssa") || p.endsWith(".vtt");
    }

    private void download(String url, String disposition, String mime) {
        if (url.startsWith("blob:")) {
            String name = URLUtil.guessFileName(url, disposition, mime);
            web.evaluateJavascript("fetch(" + org.json.JSONObject.quote(url) + ").then(r=>r.blob())"
                    + ".then(b=>{var f=new FileReader();f.onload=function(){"
                    + "PikPakReader.saveBase64(" + org.json.JSONObject.quote(name) + ",f.result.split(',')[1]);};"
                    + "f.readAsDataURL(b);})", null);
            return;
        }
        if (url.startsWith("data:")) {
            int comma = url.indexOf(',');
            byte[] data = url.substring(0, comma).contains("base64")
                    ? Base64.decode(url.substring(comma + 1), Base64.DEFAULT)
                    : android.net.Uri.decode(url.substring(comma + 1)).getBytes();
            saved(URLUtil.guessFileName(url, disposition, mime), data);
            return;
        }
        final String cookies = CookieManager.getInstance().getCookie(url);
        App.bg(() -> {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("User-Agent", web.getSettings().getUserAgentString());
            if (cookies != null) c.setRequestProperty("Cookie", cookies);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            String name = URLUtil.guessFileName(url, c.getHeaderField("Content-Disposition"),
                    c.getContentType() != null ? c.getContentType() : mime);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > 20 * 1024 * 1024) throw new Exception("File quá lớn, không phải phụ đề?");
                }
                return new Object[]{name, bo.toByteArray()};
            } finally {
                c.disconnect();
            }
        }, r -> saved((String) r[0], (byte[]) r[1]),
                e -> Toast.makeText(this, "Tải phụ đề lỗi: " + App.errorText(e), Toast.LENGTH_LONG).show());
    }

    private void saved(String name, byte[] data) {
        String head = new String(data, 0, Math.min(data.length, 400)).trim();
        if (head.startsWith("<") && !head.startsWith("<?xml")) {
            Toast.makeText(this, "Link này không trả về file phụ đề (có thể cần đăng nhập trang)",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            PikPakApi.PFile p = LocalSubs.save(this, movieKey, name, data);
            Toast.makeText(this, "Đã gắn phụ đề: " + p.name, Toast.LENGTH_LONG).show();
            setResult(RESULT_OK, new Intent().putExtra("subId", p.id));
            finish();
        } catch (Exception e) {
            Toast.makeText(this, App.errorText(e), Toast.LENGTH_LONG).show();
        }
    }

    class Bridge {
        @JavascriptInterface
        public void saveBase64(String name, String b64) {
            byte[] data = Base64.decode(b64, Base64.DEFAULT);
            App.MAIN.post(() -> saved(name, data));
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 1, 0, "Tìm lại mã " + code);
        menu.add(0, 2, 1, "Đóng");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            searched = false;
            web.loadUrl(START);
            return true;
        }
        if (item.getItemId() == 2) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }
}
