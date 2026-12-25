package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * A film link ran out while it was being saved: opens the same page again in a WebView nobody sees, waits for the
 * page to ask for its playlist, and takes the first one that is the same film (the iPhone app's LinkFinder).
 * Nothing on the page is pressed: a page that wants a tap, an ad clicked away or a "not a robot" check gives no link,
 * and the download stays stopped with what it saved, for the page to be opened by hand.
 */
final class LinkFinder {

    private LinkFinder() { }

    interface Fits {
        /** Background thread: whether this playlist is the film being saved. */
        boolean test(String url);
    }

    /** Every sound and picture of the page muted before it plays, in every frame. */
    private static final String MUTE = "(function(){try{var P=HTMLMediaElement.prototype,p=P.play;"
            + "P.play=function(){try{this.muted=true;this.volume=0;}catch(e){}return p.apply(this,arguments);};"
            + "document.addEventListener('play',function(e){try{e.target.muted=true;}catch(x){}},true);}catch(e){}})();";

    /** Waits up to {@code patienceMs}; null when no link from the page fits. Not on the main thread. */
    static String find(Context c, String page, String ua, Fits fits, long patienceMs) {
        if (page == null || !page.startsWith("http")) return null;
        Context a = c.getApplicationContext();
        LinkedBlockingQueue<String> found = new LinkedBlockingQueue<>();
        WebView[] holder = new WebView[1];
        String home = AdBlock.baseDomain(Uri.parse(page).getHost());
        App.MAIN.post(() -> {
            try { holder[0] = open(a, page, ua, home, found); } catch (Throwable ignored) { }
        });
        Set<String> tried = new LinkedHashSet<>();
        long until = System.currentTimeMillis() + patienceMs;
        try {
            while (System.currentTimeMillis() < until) {
                String u = found.poll(500, TimeUnit.MILLISECONDS);
                if (u == null || !tried.add(u)) continue;
                if (fits.test(u)) return u;
            }
            return null;
        } catch (InterruptedException e) {
            return null;
        } finally {
            App.MAIN.post(() -> {
                WebView w = holder[0];
                if (w == null) return;
                try { w.stopLoading(); w.loadUrl("about:blank"); w.destroy(); } catch (Throwable ignored) { }
            });
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private static WebView open(Context a, String page, String ua, String home, LinkedBlockingQueue<String> found) {
        WebView w = new WebView(a);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSupportMultipleWindows(true);         // a pop-up ad opens nowhere (no window is ever made for it)
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        if (ua != null && !ua.isEmpty()) s.setUserAgentString(ua);
        boolean muted = false;
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(w, MUTE, Collections.singleton("*"));
                muted = true;
            }
        } catch (Throwable ignored) { }
        // with no way to mute every frame, players wait for a tap (pages that start the playlist on their own still do)
        s.setMediaPlaybackRequiresUserGesture(!muted);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                // stays on the film's site: no other site, no app link
                Uri u = req.getUrl();
                String scheme = u.getScheme() == null ? "" : u.getScheme();
                if (!scheme.startsWith("http")) return true;
                return !home.equals(AdBlock.baseDomain(u.getHost())) && req.isForMainFrame();
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (u.toLowerCase(Locale.ROOT).contains(".m3u8")) found.offer(u);
                return null;
            }
        });
        w.loadUrl(page);
        return w;
    }
}
