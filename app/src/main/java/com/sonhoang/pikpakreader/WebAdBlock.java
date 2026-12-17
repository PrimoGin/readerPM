package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import org.json.JSONObject;
import org.mlm.adblock.AdblockEngine;
import org.mlm.adblock.BlockDecision;
import org.mlm.adblock.CosmeticResources;
import org.mlm.adblock.RequestTypeMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/**
 * Ad / tracker blocking for the test WebView browser (WebBrowserActivity), on Brave's adblock-rust engine
 * (library io.github.mlm-games:adblock, MPL-2.0). Reads the same filter lists as uBlock Origin:
 * EasyList, EasyPrivacy, uBlock filters (+ unbreak) and ABPVN for Vietnamese sites.
 *
 * Network requests are checked in WebViewClient.shouldInterceptRequest; per-page hide rules and scriptlets
 * are handed to a small script that runs at the start of every page. Lists are downloaded on first use and
 * refreshed weekly; the compiled engine is saved to disk so later starts are fast. Until the engine is ready
 * the old built-in host list (AdBlock) still blocks the biggest ad networks.
 */
public final class WebAdBlock {

    private WebAdBlock() { }

    /** {name, main address, mirror}. */
    static final String[][] LISTS = {
            {"EasyList", "https://easylist.to/easylist/easylist.txt",
                    "https://easylist-downloads.adblockplus.org/easylist.txt"},
            {"EasyPrivacy", "https://easylist.to/easylist/easyprivacy.txt",
                    "https://easylist-downloads.adblockplus.org/easyprivacy.txt"},
            {"uBlock filters", "https://ublockorigin.github.io/uAssets/filters/filters.txt",
                    "https://cdn.jsdelivr.net/gh/uBlockOrigin/uAssets@latest/filters/filters.txt"},
            {"uBlock unbreak", "https://ublockorigin.github.io/uAssets/filters/unbreak.txt",
                    "https://cdn.jsdelivr.net/gh/uBlockOrigin/uAssets@latest/filters/unbreak.txt"},
            {"ABPVN (Việt Nam)", "https://raw.githubusercontent.com/abpvn/abpvn/master/filter/abpvn_ublock.txt",
                    "https://cdn.jsdelivr.net/gh/abpvn/abpvn@master/filter/abpvn_ublock.txt"},
    };
    private static final long UPDATE_EVERY_MS = 7L * 24 * 3600 * 1000;

    private static volatile AdblockEngine engine;
    private static volatile boolean loading;
    private static volatile String status = "Chưa tải bộ lọc";
    private static volatile String libError;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("webadblock", Context.MODE_PRIVATE);
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "webadblock");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    public static boolean ready() { return engine != null; }

    public static String status() { return libError != null ? "Không nạp được bộ chặn: " + libError : status; }

    public static long updatedAt(Context c) { return sp(c).getLong("updated", 0); }

    public static int listCount(Context c) { return sp(c).getInt("lists", 0); }

    public static long ruleBytes(Context c) { return sp(c).getLong("bytes", 0); }

    /** Load the saved engine (fast); download the lists if there are none or they are a week old. */
    public static void init(Context ctx) {
        final Context c = ctx.getApplicationContext();
        if (loading) return;
        loading = true;
        App.IO.execute(() -> {
            try {
                if (engine == null) {
                    File bin = new File(dir(c), "engine.bin");
                    if (bin.exists()) {
                        AdblockEngine e = AdblockEngine.Companion.create();
                        if (e.deserializeFrom(bin)) {
                            loadResources(c, e);
                            engine = e;
                            status = "Sẵn sàng";
                        } else {
                            e.close();
                        }
                    }
                }
                if (engine == null || System.currentTimeMillis() - updatedAt(c) > UPDATE_EVERY_MS) doUpdate(c);
            } catch (Throwable t) {
                if (t instanceof LinkageError) libError = String.valueOf(t.getMessage());
                else if (engine == null) status = "Chưa tải được bộ lọc: " + t.getMessage();
            } finally {
                loading = false;
            }
        });
    }

    /** Download every list, build a new engine and save it. Runs on the caller's thread. Returns lists loaded. */
    public static int update(Context ctx) throws Exception {
        try {
            return doUpdate(ctx.getApplicationContext());
        } catch (LinkageError t) {   // native part missing for this phone
            libError = t.getMessage();
            throw new Exception("Không nạp được bộ chặn: " + t.getMessage());
        }
    }

    private static int doUpdate(Context c) throws Exception {
        status = "Đang tải bộ lọc…";
        StringBuilder all = new StringBuilder(6_000_000);
        int ok = 0;
        for (String[] l : LISTS) {
            String text = null;
            for (int k = 1; k < l.length && text == null; k++) {
                try { text = fetch(l[k]); } catch (Exception ignored) { }
            }
            if (text == null) continue;
            all.append(text).append('\n');
            ok++;
        }
        if (ok == 0) {
            status = engine == null ? "Chưa tải được bộ lọc (kiểm tra mạng)" : "Sẵn sàng (lần cập nhật cuối bị lỗi mạng)";
            throw new Exception("Không tải được bộ lọc (kiểm tra mạng)");
        }
        status = "Đang dựng bộ chặn…";
        AdblockEngine e = AdblockEngine.Companion.create();
        if (!e.loadFilterList(all.toString())) {
            e.close();
            status = engine == null ? "Bộ lọc bị lỗi" : "Sẵn sàng";
            throw new Exception("Bộ chặn không đọc được danh sách lọc");
        }
        loadResources(c, e);
        e.serializeTo(new File(dir(c), "engine.bin"));
        AdblockEngine old = engine;
        engine = e;
        if (old != null) App.MAIN.postDelayed(old::close, 30_000);   // requests in flight may still use it
        sp(c).edit().putLong("updated", System.currentTimeMillis()).putInt("lists", ok)
                .putLong("bytes", all.length()).apply();
        status = "Sẵn sàng";
        return ok;
    }

    private static void loadResources(Context c, AdblockEngine e) {
        try (InputStream in = c.getAssets().open("adblock/resources.json")) {
            e.loadResources(readAll(in));
        } catch (Exception ignored) { }
    }

    private static String fetch(String u) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
        con.setConnectTimeout(20000);
        con.setReadTimeout(60000);
        con.setRequestProperty("User-Agent", "Mozilla/5.0");
        try {
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            try (InputStream in = con.getInputStream()) {
                String s = readAll(in);
                if (s.length() < 1000) throw new Exception("Danh sách rỗng");
                return s;
            }
        } finally {
            con.disconnect();
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[64 * 1024];
        for (int n; (n = in.read(b)) > 0; ) bo.write(b, 0, n);
        return bo.toString("UTF-8");
    }

    // ------------------------------------------------------------------ requests

    /**
     * Decide a request seen by WebView. Returns null to let it load, or the response to serve instead
     * (empty, or a harmless stand-in script the filter asks for).
     * @param pageUrl the page that made the request (the tab's current address)
     */
    public static WebResourceResponse check(WebResourceRequest req, String pageUrl) {
        Uri u = req.getUrl();
        String scheme = u.getScheme();
        if (scheme == null || !scheme.startsWith("http")) return null;
        String url = u.toString();
        String source = pageUrl == null || pageUrl.isEmpty() ? url : pageUrl;
        AdblockEngine e = engine;
        if (e == null) return AdBlock.blocked(u) && !req.isForMainFrame() ? AdBlock.empty() : null;
        String type;
        if (req.isForMainFrame()) {
            type = "document";
        } else {
            Map<String, String> h = req.getRequestHeaders();
            String accept = null;
            if (h != null) for (Map.Entry<String, String> x : h.entrySet()) {
                if ("accept".equalsIgnoreCase(x.getKey())) { accept = x.getValue(); break; }
            }
            type = RequestTypeMapper.INSTANCE.from(u, accept);
        }
        BlockDecision d = e.checkNetworkRequest(url, source, type);
        if (!d.getMatched() || (d.getException() && !d.getImportant())) return null;
        if (req.isForMainFrame()) return null;   // whole pages are never blanked, only what they load
        String redirect = d.getRedirect();
        if (redirect != null && redirect.startsWith("data:")) {
            WebResourceResponse r = fromDataUrl(redirect);
            if (r != null) return r;
        }
        return AdBlock.empty();
    }

    /** "data:text/javascript;base64,..." -> a response. */
    private static WebResourceResponse fromDataUrl(String d) {
        try {
            int comma = d.indexOf(',');
            String meta = d.substring(5, comma);
            String body = d.substring(comma + 1);
            boolean b64 = meta.endsWith(";base64");
            String mime = b64 ? meta.substring(0, meta.length() - 7) : meta;
            int semi = mime.indexOf(';');
            if (semi >= 0) mime = mime.substring(0, semi);
            byte[] bytes = b64 ? Base64.decode(body, Base64.DEFAULT)
                    : Uri.decode(body).getBytes(StandardCharsets.UTF_8);
            return new WebResourceResponse(mime.isEmpty() ? "text/plain" : mime, "utf-8", new ByteArrayInputStream(bytes));
        } catch (Exception ex) {
            return null;
        }
    }

    // ------------------------------------------------------------------ cosmetic rules

    /**
     * Hide rules and scriptlets for a page, as JSON {css, js} for the page-start script.
     * The app's own generic hide list (AdBlock.HIDE_CSS) is added, because the engine gives only
     * the rules written for that site.
     */
    public static String cosmeticJson(String pageUrl, boolean on) {
        JSONObject o = new JSONObject();
        try {
            if (!on) {
                o.put("css", "");
                o.put("js", "");
                return o.toString();
            }
            StringBuilder css = new StringBuilder(AdBlock.HIDE_CSS);
            String js = "";
            AdblockEngine e = engine;
            if (e != null && pageUrl != null && pageUrl.startsWith("http")) {
                CosmeticResources r = e.cosmeticResources(pageUrl);
                if (r != null) {
                    int n = 0;
                    for (String s : r.getSelectors()) {
                        if (n++ > 3000) break;
                        css.append('\n').append(s).append("{display:none!important}");
                    }
                    js = r.getJs() == null ? "" : r.getJs();
                }
            }
            o.put("css", css.toString());
            o.put("js", js);
        } catch (Exception ignored) { }
        return o.toString();
    }

    /** Runs at the start of every page (and frame): asks the app for that page's rules and applies them. */
    public static final String PAGE_START_JS = "(function(){try{if(window.__rpmAb)return;window.__rpmAb=1;"
            + "if(!window.__rpm)return;var r=JSON.parse(__rpm.cosmetic(location.href)||'{}');"
            + "if(r.js){try{(0,eval)(r.js)}catch(x){if(window===window.top)__rpm.needEval(location.href)}}"
            + "if(r.css){var s=document.createElement('style');s.id='__rpm_ab';s.textContent=r.css;"
            + "(document.head||document.documentElement).appendChild(s);}"
            + "}catch(x){}})();";

    /** Size of the files kept on the phone (lists compiled into the engine). */
    public static long diskSize(Context c) {
        long n = 0;
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) n += f.length();
        return n;
    }

    public static String summary(Context c) {
        long at = updatedAt(c);
        String when = at == 0 ? "chưa tải" : "cập nhật " + new java.text.SimpleDateFormat("dd/MM HH:mm", Locale.ROOT)
                .format(new java.util.Date(at));
        return listCount(c) + " danh sách lọc · " + when + " · " + status();
    }
}
