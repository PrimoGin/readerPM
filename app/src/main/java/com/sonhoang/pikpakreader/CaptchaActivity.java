package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.appcompat.app.AppCompatActivity;

/** Shows PikPak's human-verification page and returns the captcha_token from its redirect. */
public class CaptchaActivity extends AppCompatActivity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TOKEN = "captcha_token";

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Xác minh PikPak");
        WebView web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            // every WebView shares one renderer: a client that does not handle its loss lets Android kill the app
            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                try { ((android.view.ViewGroup) view.getParent()).removeView(view); } catch (Exception ignored) { }
                try { view.destroy(); } catch (Exception ignored) { }
                android.widget.Toast.makeText(CaptchaActivity.this, "Trang bị lỗi, mở lại giúp nhé", android.widget.Toast.LENGTH_SHORT).show();
                finish();
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handle(request.getUrl().toString());
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handle(url);
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (handle(url)) view.stopLoading();
            }
        });
        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url == null) { finish(); return; }
        web.loadUrl(url);
    }

    private boolean handle(String url) {
        if (url == null) return false;
        if (url.startsWith("xlaccsdk01:") || url.contains("captcha_token=")) {
            String token = null;
            try { token = Uri.parse(url).getQueryParameter("captcha_token"); } catch (Exception ignored) { }
            if (token == null) {
                int i = url.indexOf("captcha_token=");
                if (i >= 0) {
                    token = url.substring(i + 14);
                    int amp = token.indexOf('&');
                    if (amp >= 0) token = token.substring(0, amp);
                    token = Uri.decode(token);
                }
            }
            if (token != null && !token.isEmpty()) {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_TOKEN, token));
                finish();
                return true;
            }
        }
        return false;
    }
}
