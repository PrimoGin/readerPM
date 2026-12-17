package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ad / tracker / pop-up blocking for the in-app browser.
 * Layer 1: host lists (StevenBlack hosts + AdGuard DNS filter, ~100k domains, refreshed weekly).
 * Layer 2: pop-ups and redirects (handled in WebBrowserActivity).
 * Layer 3: page clean-up script (hides ad boxes, removes full-screen click-trap overlays).
 */
public final class AdBlock {

    private AdBlock() { }

    static final String[][] LISTS = {
            {"StevenBlack hosts", "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"},
            {"AdGuard DNS filter", "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt"},
    };
    private static final long UPDATE_EVERY_MS = 7L * 24 * 3600 * 1000;

    /** Always-on fallback, used before the big lists are downloaded. */
    private static final String[] BUILTIN = {
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
            "googletagmanager.com", "googletagservices.com", "adservice.google.com", "adnxs.com",
            "adsrvr.org", "amazon-adsystem.com", "criteo.com", "criteo.net", "taboola.com", "outbrain.com",
            "scorecardresearch.com", "quantserve.com", "moatads.com", "pubmatic.com", "rubiconproject.com",
            "openx.net", "casalemedia.com", "smartadserver.com", "yieldmo.com", "adform.net",
            "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "onclickads.net",
            "onclkds.com", "exoclick.com", "exosrv.com", "juicyads.com", "trafficjunky.net",
            "trafficjunky.com", "adsterra.com", "adsterratools.com", "hilltopads.net", "clickadu.com",
            "plugrush.com", "trafficstars.com", "tsyndicate.com", "a-ads.com", "mgid.com", "revcontent.com",
            "zedo.com", "adcash.com", "adskeeper.com", "realsrv.com", "magsrv.com", "pemsrv.com",
            "highperformanceformat.com", "profitablecpmrate.com", "displayvertising.com", "dtscout.com",
            "bidgear.com", "hotjar.com", "mc.yandex.ru", "an.yandex.ru", "ads.twitter.com",
            "static.ads-twitter.com", "acint.net", "adtng.com", "ad-maven.com", "admaven.com", "monetag.com",
            "richads.com", "rollerads.com", "galaksion.com", "clickaine.com", "pushame.com", "evadav.com",
    };

    private static volatile Set<String> hosts = new HashSet<>(Arrays.asList(BUILTIN));
    private static volatile Set<String> exceptions = new HashSet<>();
    private static volatile boolean loading = false;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("adblock", Context.MODE_PRIVATE);
    }

    private static File file(Context c, String name) {
        File d = new File(c.getFilesDir(), "adblock");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return new File(d, name);
    }

    /** Load saved lists in the background; download fresh ones when older than a week. */
    public static void init(Context ctx) {
        final Context c = ctx.getApplicationContext();
        if (loading) return;
        loading = true;
        App.IO.execute(() -> {
            try {
                loadFromDisk(c);
                if (System.currentTimeMillis() - sp(c).getLong("updated", 0) > UPDATE_EVERY_MS) update(c);
            } catch (Exception ignored) {
            } finally {
                loading = false;
            }
        });
    }

    public static int count() { return hosts.size(); }

    public static long updatedAt(Context c) { return sp(c).getLong("updated", 0); }

    private static void loadFromDisk(Context c) throws Exception {
        File h = file(c, "hosts.txt");
        if (!h.exists()) return;
        Set<String> set = new HashSet<>(160_000);
        set.addAll(Arrays.asList(BUILTIN));
        readLines(h, set);
        Set<String> ex = new HashSet<>();
        File e = file(c, "exceptions.txt");
        if (e.exists()) readLines(e, ex);
        hosts = set;
        exceptions = ex;
    }

    private static void readLines(File f, Set<String> into) throws Exception {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) if (!line.isEmpty()) into.add(line);
        }
    }

    private static final Pattern HOSTS_LINE = Pattern.compile("^(?:0\\.0\\.0\\.0|127\\.0\\.0\\.1)\\s+([a-z0-9._-]+)");
    private static final Pattern ABP_BLOCK = Pattern.compile("^\\|\\|([a-z0-9._-]+)\\^(?:\\$[a-z,~-]*)?$");
    private static final Pattern ABP_ALLOW = Pattern.compile("^@@\\|\\|([a-z0-9._-]+)\\^");

    /** Download every list, merge, save. Returns the number of blocked domains. Runs on the caller's thread. */
    public static int update(Context ctx) throws Exception {
        Context c = ctx.getApplicationContext();
        Set<String> set = new HashSet<>(160_000);
        Set<String> ex = new HashSet<>();
        set.addAll(Arrays.asList(BUILTIN));
        int ok = 0;
        for (String[] l : LISTS) {
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(l[1]).openConnection();
                con.setConnectTimeout(20000);
                con.setReadTimeout(60000);
                try (BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        line = line.trim().toLowerCase(Locale.ROOT);
                        if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue;
                        Matcher m = HOSTS_LINE.matcher(line);
                        if (m.find()) {
                            String h = m.group(1);
                            if (!h.equals("localhost") && !h.equals("0.0.0.0") && h.contains(".")) set.add(h);
                            continue;
                        }
                        m = ABP_ALLOW.matcher(line);
                        if (m.find()) { ex.add(m.group(1)); continue; }
                        m = ABP_BLOCK.matcher(line);
                        if (m.find()) set.add(m.group(1));
                    }
                } finally {
                    con.disconnect();
                }
                ok++;
            } catch (Exception ignored) { }
        }
        if (ok == 0) throw new Exception("Không tải được danh sách chặn (kiểm tra mạng)");
        write(file(c, "hosts.txt"), set);
        write(file(c, "exceptions.txt"), ex);
        hosts = set;
        exceptions = ex;
        sp(c).edit().putLong("updated", System.currentTimeMillis()).apply();
        return set.size();
    }

    private static void write(File f, Set<String> set) throws Exception {
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8))) {
            for (String s : set) { w.write(s); w.write('\n'); }
        }
    }

    // ------------------------------------------------------------------ matching

    /** True if this host or any parent domain is on a list (and not excepted). */
    public static boolean blockedHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        Set<String> hs = hosts, ex = exceptions;
        while (true) {
            if (ex.contains(h)) return false;
            if (hs.contains(h)) return true;
            int dot = h.indexOf('.');
            if (dot < 0 || h.indexOf('.', dot + 1) < 0) return false;   // stop at "example.com"
            h = h.substring(dot + 1);
        }
    }

    public static boolean blocked(Uri u) { return blockedHost(u.getHost()); }

    // ------------------------------------------------------------------ per-site switch-off

    public static boolean allowedSite(Context c, String pageHost) {
        if (pageHost == null) return false;
        return sp(c).getStringSet("allow", new HashSet<>()).contains(baseDomain(pageHost));
    }

    public static void setAllowedSite(Context c, String pageHost, boolean allow) {
        Set<String> s = new HashSet<>(sp(c).getStringSet("allow", new HashSet<>()));
        if (allow) s.add(baseDomain(pageHost)); else s.remove(baseDomain(pageHost));
        sp(c).edit().putStringSet("allow", s).apply();
    }

    /** "m.video.example.co.uk" -> "example.co.uk"; good enough to tell sites apart. */
    public static String baseDomain(String host) {
        if (host == null) return "";
        String[] p = host.toLowerCase(Locale.ROOT).split("\\.");
        if (p.length <= 2) return host.toLowerCase(Locale.ROOT);
        String last = p[p.length - 1], second = p[p.length - 2];
        boolean cc2 = last.length() == 2 && second.matches("co|com|net|org|gov|edu|ac|or|ne|go");
        int take = cc2 ? 3 : 2;
        StringBuilder sb = new StringBuilder();
        for (int i = Math.max(0, p.length - take); i < p.length; i++) {
            if (sb.length() > 0) sb.append('.');
            sb.append(p[i]);
        }
        return sb.toString();
    }

    public static WebResourceResponse empty() {
        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
    }

    // ------------------------------------------------------------------ page clean-up

    /** CSS hiding typical ad boxes. */
    public static final String HIDE_CSS =
            "ins.adsbygoogle,[id^='div-gpt-ad'],[id^='google_ads'],[class*='adsbox'],[class*='ad-banner'],"
                    + "[class*='ad-container'],[class*='ad-slot'],[class*='advert'],[id*='advert'],"
                    + "[class*='popunder'],[class*='sponsored'],iframe[src*='/ads/'],iframe[src*='adserver']"
                    + "{display:none!important}";

    /**
     * Removes big positioned layers sitting on top of the page that link to another site (the invisible
     * "click anywhere" traps that open ads when you tap the player). Keeps anything containing a video.
     */
    public static final String CLEANUP_JS = "(function(){if(window.__ppo)return;window.__ppo=1;"
            + "function base(h){var p=h.split('.');return p.slice(-2).join('.')}"
            + "var H=base(location.hostname);"
            + "function other(u){try{return base(new URL(u,location.href).hostname)!==H}catch(x){return false}}"
            + "function bad(e){if(!e.getBoundingClientRect||e.querySelector&&e.querySelector('video'))return false;"
            + "if(e.tagName==='VIDEO')return false;"
            + "var r=e.getBoundingClientRect();if(r.width*r.height<innerWidth*innerHeight*0.25)return false;"
            + "var s=getComputedStyle(e);if(s.position!=='fixed'&&s.position!=='absolute')return false;"
            + "if((parseInt(s.zIndex)||0)<100)return false;"
            + "var a=e.tagName==='A'?e:e.querySelector('a[href]');var f=e.tagName==='IFRAME'?e:e.querySelector('iframe[src]');"
            + "return !!((a&&other(a.href))||(f&&other(f.src)));}"
            + "function sweep(){var n=0;document.querySelectorAll('body>*,body>*>*,a[target=_blank],iframe')"
            + ".forEach(function(e){try{if(bad(e)){e.remove();n++}}catch(x){}});"
            + "if(n&&window.PikPakReader&&PikPakReader.cleaned)PikPakReader.cleaned(n);}"
            + "sweep();var t;new MutationObserver(function(){clearTimeout(t);t=setTimeout(sweep,500)})"
            + ".observe(document.documentElement,{childList:true,subtree:true});})()";
}
