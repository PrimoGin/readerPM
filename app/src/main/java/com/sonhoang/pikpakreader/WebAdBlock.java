package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mlm.adblock.AdblockEngine;
import org.mlm.adblock.BlockDecision;
import org.mlm.adblock.CosmeticResources;
import org.mlm.adblock.RequestTypeMapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.StringReader;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Ad / tracker blocking for the WebView browser (WebBrowserActivity), on Brave's adblock-rust engine
 * (library io.github.mlm-games:adblock, MPL-2.0). Reads the same filter lists as uBlock Origin.
 *
 * Five layers:
 * 1. network requests, checked in WebViewClient.shouldInterceptRequest and for service workers (the engine);
 *    the request type comes from the page script (XHR / fetch / beacon), the headers and the file name;
 * 2. site rules and scriptlets for the page (the engine), applied by assets/rpm/adblock.js at the start of
 *    every page and frame; the scriptlets are also registered as a start script for the site, so pages that
 *    forbid eval still get them in time;
 * 3. generic hide rules keyed by class / id ("##.ad-banner", "###top-ad"), which the library does not expose:
 *    kept here (Generic) and matched against the classes and ids the page actually uses, like uBlock does;
 * 4. uBlock's procedural rules (:has-text, :upward, :xpath, :remove, :style …), which the library parses but
 *    does not hand out: kept here (Proc) and run by the page script;
 * 5. the user's own rules and the elements hidden with the picker ("site##selector").
 *
 * Lists are picked in Settings (LISTS, on/off each), plus list addresses the user adds and the user's own rules.
 * Downloaded lists are kept in files/webadblock/lists so a change of the picks only downloads what is new;
 * the compiled engine is saved to disk so later starts are fast. Everything refreshes weekly.
 */
public final class WebAdBlock {

    private WebAdBlock() { }

    /** One filter list: id, name, short note, on by default, address, mirrors. */
    static final class List_ {
        final String id, name, note;
        final boolean def;
        final String[] urls;
        List_(String id, String name, String note, boolean def, String... urls) {
            this.id = id; this.name = name; this.note = note; this.def = def; this.urls = urls;
        }
    }

    private static final String GH = "https://raw.githubusercontent.com/";
    private static final String UA = GH + "uBlockOrigin/uAssets/master/";

    /** The same set uBlock Origin turns on by default, then extra lists that are off until picked. */
    static final List_[] LISTS = {
            new List_("easylist", "EasyList", "Quảng cáo, danh sách chính", true,
                    "https://easylist.to/easylist/easylist.txt", GH + "easylist/easylist/gh-pages/easylist.txt"),
            new List_("easyprivacy", "EasyPrivacy", "Chặn theo dõi", true,
                    "https://easylist.to/easylist/easyprivacy.txt", GH + "easylist/easylist/gh-pages/easyprivacy.txt"),
            new List_("ubo", "uBlock filters", "Bộ lọc riêng của uBlock", true,
                    "https://ublockorigin.github.io/uAssets/filters/filters.txt", UA + "filters/filters.txt"),
            new List_("ubo-unbreak", "uBlock: sửa trang lỗi", "Gỡ chặn nhầm", true,
                    "https://ublockorigin.github.io/uAssets/filters/unbreak.txt", UA + "filters/unbreak.txt"),
            new List_("ubo-quick", "uBlock: sửa nhanh", "Quảng cáo mới, chống chặn quảng cáo", true,
                    "https://ublockorigin.github.io/uAssets/filters/quick-fixes.txt", UA + "filters/quick-fixes.txt"),
            new List_("ubo-badware", "uBlock: trang độc hại", "Lừa đảo, tải về giả", true,
                    "https://ublockorigin.github.io/uAssets/filters/badware.txt", UA + "filters/badware.txt"),
            new List_("ubo-privacy", "uBlock: riêng tư", "Theo dõi thêm", true,
                    "https://ublockorigin.github.io/uAssets/filters/privacy.txt", UA + "filters/privacy.txt"),
            new List_("pgl", "Peter Lowe", "Máy chủ quảng cáo", true,
                    "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=1&mimetype=plaintext",
                    UA + "thirdparties/pgl.yoyo.org/as/serverlist"),
            new List_("urlhaus", "Malware URLhaus", "Link phát tán mã độc", true,
                    "https://malware-filter.gitlab.io/malware-filter/urlhaus-filter-ag-online.txt",
                    "https://malware-filter.pages.dev/urlhaus-filter-ag-online.txt"),
            new List_("abpvn", "ABPVN", "Trang Việt Nam", true,
                    "https://abpvn.com/filter/abpvn-ublock.txt", GH + "abpvn/abpvn/master/filter/abpvn_ublock.txt"),
            new List_("adg-dns", "AdGuard DNS filter", "Danh sách tên miền mà DNS AdGuard chặn (bật bằng công tắc DNS AdGuard)", false,
                    "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
                    GH + "AdguardTeam/FiltersRegistry/master/filters/filter_15_DnsFilter/filter.txt"),
            new List_("adg-base", "AdGuard Base", "Quảng cáo, bổ sung EasyList (nặng)", false,
                    "https://filters.adtidy.org/extension/ublock/filters/2.txt",
                    GH + "AdguardTeam/FiltersRegistry/master/filters/filter_2_Base/filter.txt"),
            new List_("adg-mobile", "AdGuard Mobile Ads", "Quảng cáo trên trang di động", false,
                    "https://filters.adtidy.org/extension/ublock/filters/11.txt",
                    GH + "AdguardTeam/FiltersRegistry/master/filters/filter_11_Mobile/filter.txt"),
            new List_("cookies", "Bảng hỏi cookie", "Ẩn bảng xin đồng ý cookie (uBlock)", false,
                    "https://ublockorigin.github.io/uAssets/filters/annoyances-cookies.txt", UA + "filters/annoyances-cookies.txt"),
            new List_("annoy", "Cửa sổ phiền", "Bảng mời đăng ký, nút mạng xã hội, cửa sổ nổi (uBlock)", false,
                    "https://ublockorigin.github.io/uAssets/filters/annoyances-others.txt", UA + "filters/annoyances-others.txt"),
            new List_("fanboy-annoy", "Fanboy Annoyances", "Cửa sổ phiền, bản đầy đủ hơn", false,
                    "https://secure.fanboy.co.nz/fanboy-annoyance.txt", GH + "easylist/easylist/gh-pages/fanboy-annoyance.txt"),
    };

    private static final long UPDATE_EVERY_MS = 7L * 24 * 3600 * 1000;

    /**
     * Downloading and building the lists takes a while and a lot of memory: it runs on its own low-priority
     * thread so pictures and folder lists (the shared pool) do not wait behind it.
     */
    static final java.util.concurrent.ExecutorService EXEC = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "adblock-build");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static volatile AdblockEngine engine;
    private static volatile Generic generic = new Generic();
    private static volatile Proc proc = new Proc();
    private static volatile Map<String, List<String>> userHides = new HashMap<>();
    private static volatile boolean loading;
    private static volatile String status = "Chưa tải bộ lọc";
    private static volatile String libError;
    private static final Object BUILD = new Object();

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("webadblock", Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ banners no list names
    // Many sites (Vietnamese film sites above all) serve their own banners from their own domain, which no
    // list has rules for. The page script (assets/rpm/adblock.js, part 7) finds them by look: common class
    // names, pictures that float over the page or link out, banner shapes, ad words in the address.

    private static volatile boolean banners = true;
    private static volatile Set<String> bannerOffSites = new HashSet<>();

    /** Settings > Chặn quảng cáo > "Tự nhận biết banner quảng cáo" (default on). */
    public static boolean bannersOn(Context c) { return sp(c).getBoolean("banners", true); }

    public static void setBannersOn(Context c, boolean v) {
        sp(c).edit().putBoolean("banners", v).apply();
        banners = v;
    }

    /** Sites where the banner finder is off (it hid something it should not). */
    public static boolean bannersOffOn(Context c, String host) {
        String b = baseOf(host);
        return b != null && sp(c).getStringSet("banner_off", new HashSet<>()).contains(b);
    }

    public static void setBannersOffOn(Context c, String host, boolean off) {
        String b = baseOf(host);
        if (b == null) return;
        Set<String> s = new HashSet<>(sp(c).getStringSet("banner_off", new HashSet<>()));
        if (off) s.add(b); else s.remove(b);
        sp(c).edit().putStringSet("banner_off", s).apply();
        bannerOffSites = s;
    }

    private static void loadBannerPrefs(Context c) {
        banners = bannersOn(c);
        bannerOffSites = new HashSet<>(sp(c).getStringSet("banner_off", new HashSet<>()));
    }

    private static String baseOf(String host) {
        return host == null || host.isEmpty() ? null : AdBlock.baseDomain(host.toLowerCase(Locale.ROOT));
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "webadblock");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    private static File listDir(Context c) {
        File d = new File(dir(c), "lists");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    public static boolean ready() { return engine != null; }

    public static String status() { return libError != null ? "Không nạp được bộ chặn: " + libError : status; }

    public static long updatedAt(Context c) { return sp(c).getLong("updated", 0); }

    public static int listCount(Context c) { return sp(c).getInt("lists", 0); }

    // ------------------------------------------------------------------ the user's picks

    /** The AdGuard DNS list follows the "DNS AdGuard" switch in Settings (one switch for both browsers). */
    static final String DNS_LIST = "adg-dns";

    public static boolean listOn(Context c, List_ l) {
        if (DNS_LIST.equals(l.id)) return Prefs.adguardDns(c);
        return sp(c).getBoolean("on_" + l.id, l.def);
    }

    public static void setListOn(Context c, List_ l, boolean on) {
        if (DNS_LIST.equals(l.id)) { Prefs.setAdguardDns(c, on); return; }
        sp(c).edit().putBoolean("on_" + l.id, on).apply();
    }

    /** Addresses of lists the user added, one per line. */
    public static String customUrls(Context c) { return sp(c).getString("custom_urls", ""); }

    public static void setCustomUrls(Context c, String s) { sp(c).edit().putString("custom_urls", s.trim()).apply(); }

    /** The user's own rules, one per line, uBlock / EasyList syntax. Picker hides land here too. */
    public static String myRules(Context c) { return sp(c).getString("my_rules", ""); }

    public static void setMyRules(Context c, String s) {
        sp(c).edit().putString("my_rules", s.trim()).apply();
        userHides = parseUserHides(s);
    }

    /** Lines of the custom-address box that look like web addresses. */
    static List<String> customList(Context c) {
        List<String> out = new ArrayList<>();
        for (String l : customUrls(c).split("\n")) {
            l = l.trim();
            if (l.startsWith("https://") || l.startsWith("http://")) out.add(l);
        }
        return out;
    }

    /** Count of lists in use (picked + added). */
    public static int picked(Context c) {
        int n = 0;
        for (List_ l : LISTS) if (listOn(c, l)) n++;
        return n + customList(c).size();
    }

    /** Hide an element picked on a page: adds "host##selector" to the user's rules. */
    public static void hideOnSite(Context c, String host, String selector) {
        if (host == null || host.isEmpty() || selector == null || selector.trim().isEmpty()) return;
        String rule = host + "##" + selector.trim();
        String now = myRules(c);
        for (String l : now.split("\n")) if (l.trim().equals(rule)) return;
        setMyRules(c, now.isEmpty() ? rule : now + "\n" + rule);
    }

    /** How many elements the user hid on this site (rules "host##..." written for exactly this host). */
    public static int hiddenOnSite(Context c, String host) {
        if (host == null) return 0;
        int n = 0;
        for (String l : myRules(c).split("\n")) if (l.trim().startsWith(host + "##")) n++;
        return n;
    }

    /** Remove the picker's rules for this host. */
    public static void unhideSite(Context c, String host) {
        if (host == null) return;
        StringBuilder sb = new StringBuilder();
        for (String l : myRules(c).split("\n")) {
            if (l.trim().startsWith(host + "##")) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(l);
        }
        setMyRules(c, sb.toString());
    }

    /** "site.com,other.com##.x" lines of the user's rules, by host, so a new hide works without a rebuild. */
    private static Map<String, List<String>> parseUserHides(String rules) {
        Map<String, List<String>> m = new HashMap<>();
        for (String l : rules.split("\n")) {
            l = l.trim();
            int k = l.indexOf("##");
            if (k <= 0 || l.startsWith("!") || l.charAt(k + 2) == '+') continue;
            String sel = l.substring(k + 2).trim();
            if (sel.isEmpty() || !Generic.plainCss(sel)) continue;
            for (String h : l.substring(0, k).split(",")) {
                h = h.trim().toLowerCase(Locale.ROOT);
                if (h.isEmpty() || h.startsWith("~")) continue;
                List<String> list = m.get(h);
                if (list == null) m.put(h, list = new ArrayList<>());
                list.add(sel);
            }
        }
        return m;
    }

    // ------------------------------------------------------------------ loading and building

    /** Load the saved engine (fast); download the lists if there are none or they are a week old. */
    public static void init(Context ctx) {
        final Context c = ctx.getApplicationContext();
        if (loading) return;
        loading = true;
        EXEC.execute(() -> {
            try {
                loadBannerPrefs(c);
                userHides = parseUserHides(myRules(c));
                if (engine == null) {
                    File bin = new File(dir(c), "engine.bin");
                    if (bin.exists()) {
                        AdblockEngine e = AdblockEngine.Companion.create();
                        if (e.deserializeFrom(bin)) {
                            loadResources(c, e);
                            generic = Generic.load(new File(dir(c), "generic.txt"));
                            proc = Proc.load(new File(dir(c), "proc.txt"));
                            engine = e;
                            status = "Sẵn sàng";
                        } else {
                            e.close();
                        }
                    }
                }
                boolean old = System.currentTimeMillis() - updatedAt(c) > UPDATE_EVERY_MS || sp(c).getInt("format", 1) < FORMAT;
                boolean noTables = !new File(dir(c), "generic.txt").exists() || !new File(dir(c), "proc.txt").exists();
                if (engine == null || old || noTables) doBuild(c, old);
            } catch (Throwable t) {
                if (t instanceof LinkageError) libError = String.valueOf(t.getMessage());
                else if (engine == null) status = "Chưa tải được bộ lọc: " + t.getMessage();
            } finally {
                loading = false;
            }
        });
    }

    /** Download every picked list again and rebuild. Runs on the caller's thread. Returns lists loaded. */
    public static int update(Context ctx) throws Exception { return build(ctx, true); }

    /** Rebuild after the picks or the user's rules changed: only lists not on the phone yet are downloaded. */
    public static int rebuild(Context ctx) throws Exception { return build(ctx, false); }

    private static int build(Context ctx, boolean refresh) throws Exception {
        try {
            return doBuild(ctx.getApplicationContext(), refresh);
        } catch (LinkageError t) {   // native part missing for this phone
            libError = t.getMessage();
            throw new Exception("Không nạp được bộ chặn: " + t.getMessage());
        }
    }

    private static int doBuild(Context c, boolean refresh) throws Exception {
        synchronized (BUILD) {
            status = "Đang tải bộ lọc…";
            List<String[]> sources = new ArrayList<>();   // {cache file name, url, mirror...}
            for (List_ l : LISTS) {
                if (!listOn(c, l)) continue;
                String[] s = new String[l.urls.length + 1];
                s[0] = l.id;
                System.arraycopy(l.urls, 0, s, 1, l.urls.length);
                sources.add(s);
            }
            for (String u : customList(c)) sources.add(new String[]{"u" + Integer.toHexString(u.hashCode()), u});

            StringBuilder all = new StringBuilder(8_000_000);
            Generic g = new Generic();
            Proc pr = new Proc();
            int ok = 0, failed = 0;
            Set<String> keep = new HashSet<>();
            for (String[] s : sources) {
                File f = new File(listDir(c), s[0] + ".txt");
                keep.add(f.getName());
                // straight to the file and read back line by line: a big list (AdGuard DNS, ~200 000 lines)
                // is never held whole in memory next to the rules being built
                if (refresh || !f.exists()) {
                    boolean got = false;
                    for (int k = 1; k < s.length && !got; k++) {
                        try { fetchTo(s[k], f); got = true; } catch (Exception ignored) { }
                    }
                }
                if (!f.exists()) { failed++; continue; }   // offline: the last copy, if any
                try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 1 << 16)) {
                    addList(r, all, g, pr);
                } catch (Exception ex) { failed++; continue; }
                ok++;
            }
            String mine = myRules(c);
            if (!mine.isEmpty()) addList(new BufferedReader(new StringReader(mine)), all, g, pr);
            // lists no longer picked
            File[] old = listDir(c).listFiles();
            if (old != null) for (File f : old) if (!keep.contains(f.getName())) //noinspection ResultOfMethodCallIgnored
                f.delete();

            if (ok == 0 && mine.isEmpty()) {
                status = engine == null ? "Chưa tải được bộ lọc (kiểm tra mạng)" : "Sẵn sàng (lần cập nhật cuối bị lỗi mạng)";
                throw new Exception("Không tải được bộ lọc (kiểm tra mạng)");
            }
            status = "Đang dựng bộ chặn…";
            AdblockEngine e = AdblockEngine.Companion.create();
            String rules = all.toString();
            all.setLength(0);
            all.trimToSize();   // only one copy of the rules in memory while the engine reads them
            boolean read = e.loadFilterList(rules);
            rules = null;
            if (!read) {
                e.close();
                status = engine == null ? "Bộ lọc bị lỗi" : "Sẵn sàng";
                throw new Exception("Bộ chặn không đọc được danh sách lọc");
            }
            loadResources(c, e);
            File binTmp = new File(dir(c), "engine.bin.tmp");   // whole or not at all, if the app is killed meanwhile
            if (e.serializeTo(binTmp)) {
                try { AppDirs.replace(binTmp, new File(dir(c), "engine.bin")); } catch (Exception ignored) { }
            } else binTmp.delete();
            g.save(new File(dir(c), "generic.txt"));
            pr.save(new File(dir(c), "proc.txt"));
            AdblockEngine before = engine;
            engine = e;
            generic = g;
            proc = pr;
            synchronized (CACHE) { CACHE.clear(); }
            userHides = parseUserHides(mine);
            if (before != null) App.MAIN.postDelayed(before::close, 30_000);   // requests in flight may still use it
            SharedPreferences.Editor ed = sp(c).edit().putInt("lists", ok).putInt("failed", failed)
                    .putInt("generic", g.size()).putInt("proc", pr.size());
            if (refresh || updatedAt(c) == 0) ed.putLong("updated", System.currentTimeMillis());
            if (refresh && failed == 0) ed.putInt("format", FORMAT);
            ed.apply();
            status = failed > 0 ? "Sẵn sàng (" + failed + " danh sách chưa tải được)" : "Sẵn sàng";
            return ok;
        }
    }

    /** Feed one list to the engine text and the generic table; hosts-file lines become "||host^". */
    private static void addList(BufferedReader r, StringBuilder all, Generic g, Proc pr) {
        try {
            for (String line; (line = r.readLine()) != null; ) {
                String l = line.trim();
                if (l.isEmpty() || l.charAt(0) == '!' || l.startsWith("[Adblock")) continue;
                if (l.startsWith("127.0.0.1 ") || l.startsWith("0.0.0.0 ") || l.startsWith("127.0.0.1\t")
                        || l.startsWith("0.0.0.0\t")) {
                    String[] p = l.split("\\s+");
                    if (p.length < 2 || p[1].startsWith("#") || p[1].equals("localhost") || p[1].equals("0.0.0.0")) continue;
                    all.append("||").append(p[1]).append("^\n");
                    continue;
                }
                if (l.charAt(0) == '#' && !l.startsWith("##") && !l.startsWith("#@#")) continue;   // hosts comment
                all.append(l).append('\n');
                g.offer(l);
                pr.offer(l);
            }
        } catch (Exception ignored) { }
    }

    private static void loadResources(Context c, AdblockEngine e) {
        try (InputStream in = c.getAssets().open("adblock/resources.json")) {
            e.loadResources(readAll(in));
        } catch (Exception ignored) { }
    }

    /** Downloads a list into its file (through a temporary file, so a failed download keeps the old copy). */
    private static BufferedReader reader(InputStream in) {
        return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
    }

    /** One part of a list ({@link FilterParts}). */
    private static BufferedReader part(String u) throws java.io.IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
        con.setConnectTimeout(20000);
        con.setReadTimeout(60000);
        con.setRequestProperty("User-Agent", "Mozilla/5.0");
        if (con.getResponseCode() != 200) {
            con.disconnect();
            throw new java.io.IOException("HTTP " + con.getResponseCode());
        }
        return reader(con.getInputStream());
    }

    /** How the kept lists are written: 2 = whole, with uBlock's parts (30/12/2026). Older ones are fetched again once. */
    private static final int FORMAT = 2;

    private static void fetchTo(String u, File f) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
        con.setConnectTimeout(20000);
        con.setReadTimeout(60000);
        con.setRequestProperty("User-Agent", "Mozilla/5.0");
        File tmp = new File(f.getPath() + ".part");
        try {
            if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
            long n = 0;
            byte[] head = new byte[256];
            int headLen = 0;
            try (InputStream in = con.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] b = new byte[64 * 1024];
                for (int k; (k = in.read(b)) > 0; ) {
                    if (headLen < head.length) {
                        int c = Math.min(k, head.length - headLen);
                        System.arraycopy(b, 0, head, headLen, c);
                        headLen += c;
                    }
                    out.write(b, 0, k);
                    n += k;
                }
            }
            String start = new String(head, 0, headLen, StandardCharsets.UTF_8).trim();
            if (n < 200 || start.startsWith("<")) throw new Exception("Không phải danh sách lọc");
            // uBlock's lists come in parts: made whole here, so the rest of the app reads one file
            File whole = new File(f.getPath() + ".whole");
            try (BufferedReader r = reader(new FileInputStream(tmp));
                 java.io.Writer w = new java.io.BufferedWriter(new java.io.OutputStreamWriter(new FileOutputStream(whole), StandardCharsets.UTF_8))) {
                int missing = FilterParts.write(WebAdBlock::part, u, r, w);
                w.flush();
                // some parts did not come: last week's whole list is better than a new one with holes
                if (missing > 0 && f.exists() && f.length() > whole.length()) throw new Exception("Thiếu " + missing + " phần của danh sách");
            } catch (Exception e) {
                //noinspection ResultOfMethodCallIgnored
                whole.delete();
                throw e;
            }
            AppDirs.replace(whole, f);
        } finally {
            con.disconnect();
            if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
                tmp.delete();
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[64 * 1024];
        for (int n; (n = in.read(b)) > 0; ) bo.write(b, 0, n);
        return bo.toString("UTF-8");
    }

    private static String readFile(File f) {
        try (InputStream in = new FileInputStream(f)) { return readAll(in); } catch (Exception e) { return null; }
    }

    private static void writeFile(File f, String s) {
        try { AppDirs.writeAtomic(f, s.getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------ requests

    /**
     * Decide a request seen by WebView. Returns null to let it load, or the response to serve instead
     * (empty, or a harmless stand-in script the filter asks for).
     * @param pageUrl the page that made the request (the tab's current address)
     * @param kind 'x' when the page script saw this address go to XHR / fetch, 'p' for a beacon, 0 when unknown
     */
    public static WebResourceResponse check(WebResourceRequest req, String pageUrl, char kind) {
        Uri u = req.getUrl();
        String scheme = u.getScheme();
        if (scheme == null || !scheme.startsWith("http")) return null;
        String url = u.toString();
        String source = pageUrl == null || pageUrl.isEmpty() ? url : pageUrl;
        AdblockEngine e = engine;
        if (e == null) return AdBlock.blocked(u) && !req.isForMainFrame() ? AdBlock.empty() : null;
        BlockDecision d = e.checkNetworkRequest(url, source, type(req, kind));
        if (!d.getMatched() || (d.getException() && !d.getImportant())) return null;
        if (req.isForMainFrame()) return null;   // whole pages are never blanked, only what they load
        String redirect = d.getRedirect();
        if (redirect != null && redirect.startsWith("data:")) {
            WebResourceResponse r = fromDataUrl(redirect);
            if (r != null) return r;
        }
        return AdBlock.empty();
    }

    /**
     * The request's type for the filters ($script, $xhr, $image …). WebView does not say it, so: what the page
     * script saw (XHR / fetch / beacon), then the Accept header and the file name, then the method and the headers.
     * A request that accepts any type and has no telling file name is taken as a script, as it mostly is.
     */
    static String type(WebResourceRequest req, char kind) {
        if (req.isForMainFrame()) return "document";
        if (kind == 'x') return "xmlhttprequest";
        if (kind == 'p') return "ping";
        Map<String, String> h = req.getRequestHeaders();
        String accept = null, range = null, dest = null, xrw = null;
        if (h != null) for (Map.Entry<String, String> x : h.entrySet()) {
            String k = x.getKey();
            if (k == null) continue;
            if ("accept".equalsIgnoreCase(k)) accept = x.getValue();
            else if ("range".equalsIgnoreCase(k)) range = x.getValue();
            else if ("sec-fetch-dest".equalsIgnoreCase(k)) dest = x.getValue();
            else if ("x-requested-with".equalsIgnoreCase(k)) xrw = x.getValue();
        }
        if (dest != null) switch (dest) {
            case "script": case "worker": case "sharedworker": case "serviceworker": return "script";
            case "style": return "stylesheet";
            case "image": return "image";
            case "font": return "font";
            case "iframe": case "frame": case "embed": case "object": return "subdocument";
            case "audio": case "video": case "track": return "media";
            case "empty": return "xmlhttprequest";
            default: break;
        }
        Uri u = req.getUrl();
        String t = RequestTypeMapper.INSTANCE.from(u, accept);
        if (!"other".equals(t)) return t;
        String path = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
        if (path.endsWith(".json") || path.endsWith(".xml")) return "xmlhttprequest";
        if (path.endsWith(".mpd") || path.endsWith(".ts") || path.endsWith(".m4s") || range != null) return "media";
        String m = req.getMethod();
        if (m != null && !m.equalsIgnoreCase("GET") && !m.equalsIgnoreCase("HEAD")) return "xmlhttprequest";
        if ("XMLHttpRequest".equalsIgnoreCase(xrw)) return "xmlhttprequest";
        if (accept == null || accept.trim().isEmpty() || accept.contains("*/*")) return "script";
        return "other";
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

    /** The host and every parent domain: a.b.example.com, b.example.com, example.com. */
    static List<String> hostChain(String host) {
        List<String> out = new ArrayList<>();
        if (host == null) return out;
        host = host.toLowerCase(Locale.ROOT);
        while (true) {
            out.add(host);
            int dot = host.indexOf('.');
            if (dot < 0 || host.indexOf('.', dot + 1) < 0) break;
            host = host.substring(dot + 1);
        }
        return out;
    }

    /** What the engine gives for one site: hide CSS and scriptlets. Cosmetic rules depend on the host only. */
    private static final class SiteRules {
        final AdblockEngine engine;
        final String css, js;
        SiteRules(AdblockEngine engine, String css, String js) { this.engine = engine; this.css = css; this.js = js; }
    }

    /** The last sites asked for: every frame of a page asks again. */
    private static final LinkedHashMap<String, SiteRules> CACHE = new LinkedHashMap<String, SiteRules>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, SiteRules> e) { return size() > 12; }
    };

    private static SiteRules siteRules(String pageUrl) {
        AdblockEngine e = engine;
        String host = pageUrl == null ? null : Uri.parse(pageUrl).getHost();
        if (e == null || host == null || !pageUrl.startsWith("http")) return null;
        synchronized (CACHE) {
            SiteRules r = CACHE.get(host);
            if (r != null && r.engine == e) return r;
        }
        StringBuilder css = new StringBuilder();
        String js = "";
        CosmeticResources r = e.cosmeticResources(pageUrl);
        if (r != null) {
            for (String s : r.getSelectors()) css.append('\n').append(s).append("{display:none!important}");
            js = r.getJs() == null ? "" : r.getJs();
        }
        SiteRules out = new SiteRules(e, css.toString(), js);
        synchronized (CACHE) { CACHE.put(host, out); }
        return out;
    }

    /** The filters' scriptlets for a site, or "" (for the start script the browser registers per site). */
    public static String scriptlets(String pageUrl) {
        SiteRules r = siteRules(pageUrl);
        return r == null ? "" : r.js;
    }

    /** "div.x:style(color:red)": a plain selector and a style, which CSS can do without the page script. */
    private static final java.util.regex.Pattern STYLE = java.util.regex.Pattern.compile("^(.*):style\\((.*)\\)$");

    /**
     * Hide rules and scriptlets for a page, as JSON for the page-start script (assets/rpm/adblock.js):
     * on, css, js, generic (look for class / id rules; false where the site turned them off),
     * proc (procedural rules), pre (the scriptlets are already registered as a start script for this site),
     * kinds (report XHR / fetch / beacon addresses), banners (find ad banners by look, part 7 of the script).
     */
    public static String cosmeticJson(String pageUrl, boolean on, boolean pre) {
        JSONObject o = new JSONObject();
        try {
            o.put("on", on);
            if (!on) return o.toString();
            StringBuilder css = new StringBuilder(AdBlock.HIDE_CSS);
            String host = pageUrl == null ? null : Uri.parse(pageUrl).getHost();
            AdblockEngine e = engine;
            SiteRules sr = siteRules(pageUrl);
            String js = "";
            if (sr != null) { css.append(sr.css); js = sr.js; }
            Map<String, List<String>> mine = userHides;
            for (String h : hostChain(host)) {
                List<String> l = mine.get(h);
                if (l != null) for (String s : l) css.append('\n').append(s).append("{display:none!important}");
            }
            JSONArray pa = new JSONArray();
            if (e != null && host != null) for (String sel : proc.forHost(host, generic)) {
                java.util.regex.Matcher m = STYLE.matcher(sel);
                if (m.matches() && Generic.plainCss(m.group(1)) && safeStyle(m.group(2))) {
                    css.append('\n').append(m.group(1)).append('{').append(m.group(2)).append('}');
                } else if (pa.length() < 300) {
                    pa.put(sel);
                }
            }
            o.put("css", css.toString());
            o.put("js", js);
            o.put("pre", pre && !js.isEmpty());
            o.put("generic", e != null && !generic.off(host));
            String hb = baseOf(host);
            o.put("banners", banners && !generic.off(host) && (hb == null || !bannerOffSites.contains(hb)));
            o.put("proc", pa);
            o.put("kinds", e != null);
        } catch (Exception ignored) { }
        return o.toString();
    }

    private static boolean safeStyle(String d) {
        String l = d.toLowerCase(Locale.ROOT);
        return !(l.contains("url(") || l.contains("\\") || l.contains("{") || l.contains("}") || l.contains("expression")
                || l.contains("@import") || l.contains("</"));
    }

    /**
     * Generic hide rules for the classes and ids a page uses.
     * @param tokensJson JSON array of ".class" / "#id" strings seen on the page
     * @return CSS that hides the matches, or "" when none
     */
    public static String genericCss(String tokensJson, String pageUrl) {
        Generic g = generic;
        if (g.size() == 0) return "";
        String host = pageUrl == null ? null : Uri.parse(pageUrl).getHost();
        if (g.off(host)) return "";
        Set<String> skip = g.exceptions(host);
        StringBuilder css = new StringBuilder();
        try {
            JSONArray a = new JSONArray(tokensJson);
            for (int i = 0; i < a.length(); i++) {
                List<String> sels = g.keyed.get(a.optString(i));
                if (sels == null) continue;
                for (String s : sels) {
                    if ((skip != null && skip.contains(s)) || g.never.contains(s)) continue;
                    css.append(s).append("{display:none!important}\n");
                }
            }
        } catch (Exception ignored) { }
        return css.toString();
    }

    /** Generic rules keyed by the first class or id of the selector (uBlock does the same). */
    static final class Generic {
        final Map<String, List<String>> keyed = new HashMap<>();
        /** host -> selectors not hidden there ("site.com#@#.ad"). */
        final Map<String, Set<String>> except = new HashMap<>();
        /** hosts where generic hiding is off ("@@||site.com^$generichide"). */
        final Set<String> noGeneric = new HashSet<>();
        /** "#@#.ad" without a site: never hide that selector. */
        final Set<String> never = new HashSet<>();
        private int count;

        int size() { return count; }

        boolean off(String host) {
            for (String h : hostChain(host)) if (noGeneric.contains(h)) return true;
            return false;
        }

        Set<String> exceptions(String host) {
            Set<String> out = null;
            for (String h : hostChain(host)) {
                Set<String> s = except.get(h);
                if (s == null) continue;
                if (out == null) out = new HashSet<>();
                out.addAll(s);
            }
            return out;
        }

        /** Look at one list line; keep it when it is a generic class / id rule or an exception to one. */
        void offer(String l) {
            if (l.startsWith("@@")) {
                int dollar = l.lastIndexOf('$');
                if (dollar < 0) return;
                String opts = l.substring(dollar + 1);
                if (!(opts.contains("generichide") || opts.contains("ghide") || opts.contains("elemhide")
                        || opts.contains("ehide"))) return;
                String pat = l.substring(2, dollar);
                if (!pat.startsWith("||")) return;
                String h = pat.substring(2);
                int end = 0;
                while (end < h.length() && "^/:*|".indexOf(h.charAt(end)) < 0) end++;
                h = h.substring(0, end).toLowerCase(Locale.ROOT);
                if (!h.isEmpty()) noGeneric.add(h);
                return;
            }
            int k = l.indexOf("#@#"), w = 3;
            if (k < 0) { k = l.indexOf("#@?#"); w = 4; }
            if (k >= 0) {
                String sel = l.substring(k + w).trim();
                if (sel.isEmpty()) return;
                if (k == 0) { never.add(sel); return; }
                for (String h : l.substring(0, k).split(",")) {
                    h = h.trim().toLowerCase(Locale.ROOT);
                    if (h.isEmpty() || h.startsWith("~")) continue;
                    Set<String> s = except.get(h);
                    if (s == null) except.put(h, s = new HashSet<>());
                    s.add(sel);
                }
                return;
            }
            k = l.indexOf("##");
            if (k < 0) return;
            String domains = l.substring(0, k);
            // generic, or generic but "not on these sites" (~a.com,~b.com##.ad)
            List<String> notOn = null;
            if (!domains.isEmpty()) {
                notOn = new ArrayList<>();
                for (String h : domains.split(",")) {
                    h = h.trim().toLowerCase(Locale.ROOT);
                    if (!h.startsWith("~")) return;   // a site rule: the engine has it
                    notOn.add(h.substring(1));
                }
            }
            String sel = l.substring(k + 2).trim();
            if (sel.isEmpty() || sel.charAt(0) == '+' || sel.charAt(0) == '^' || !plainCss(sel)) return;
            String key = key(sel);
            if (key == null) return;   // not keyed by class / id: the engine gives those itself
            add(key, sel);
            if (notOn != null) for (String h : notOn) {
                Set<String> s = except.get(h);
                if (s == null) except.put(h, s = new HashSet<>());
                s.add(sel);
            }
        }

        private void add(String key, String sel) {
            List<String> l = keyed.get(key);
            if (l == null) keyed.put(key, l = new ArrayList<>(1));
            if (!l.contains(sel)) { l.add(sel); count++; }
        }

        /** ".ad-banner > div" -> ".ad-banner", "#top_ad" -> "#top_ad"; null when the selector starts otherwise. */
        static String key(String sel) {
            char c0 = sel.charAt(0);
            if (c0 != '.' && c0 != '#') return null;
            int i = 1;
            while (i < sel.length()) {
                char c = sel.charAt(i);
                if (Character.isLetterOrDigit(c) || c == '-' || c == '_') i++;
                else break;
            }
            if (i == 1) return null;
            return sel.substring(0, i);
        }

        /** uBlock's own extensions (":has-text(", ":style(" …) are not CSS a page understands. */
        static boolean plainCss(String sel) {
            return !(sel.contains(":-abp-") || sel.contains(":has-text(") || sel.contains(":upward(")
                    || sel.contains(":xpath(") || sel.contains(":style(") || sel.contains(":remove(")
                    || sel.contains(":matches-") || sel.contains(":min-text-length(") || sel.contains(":watch-attr(")
                    || sel.contains(":others(") || sel.contains(":contains(") || sel.contains(":remove-attr(")
                    || sel.contains(":remove-class(") || sel.contains(":if(") || sel.contains(":if-not(")
                    || sel.contains(":nth-ancestor(") || sel.contains(":matches-path(") || sel.contains("{"));
        }

        /** One rule per line: "G sel", "E host sel", "N host". */
        void save(File f) {
            File tmp = new File(f.getPath() + ".tmp");
            try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
                for (List<String> l : keyed.values()) for (String s : l) w.write("G\t" + s + "\n");
                for (Map.Entry<String, Set<String>> e : except.entrySet())
                    for (String s : e.getValue()) w.write("E\t" + e.getKey() + "\t" + s + "\n");
                for (String h : noGeneric) w.write("N\t" + h + "\n");
                for (String x : never) w.write("X\t" + x + "\n");
            } catch (Exception e) { tmp.delete(); return; }
            try { AppDirs.replace(tmp, f); } catch (Exception ignored) { }
        }

        static Generic load(File f) {
            Generic g = new Generic();
            if (!f.exists()) return g;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                for (String l; (l = r.readLine()) != null; ) {
                    if (l.startsWith("G\t")) {
                        String sel = l.substring(2);
                        String key = key(sel);
                        if (key != null) g.add(key, sel);
                    } else if (l.startsWith("E\t")) {
                        int t = l.indexOf('\t', 2);
                        if (t < 0) continue;
                        String h = l.substring(2, t);
                        Set<String> s = g.except.get(h);
                        if (s == null) g.except.put(h, s = new HashSet<>());
                        s.add(l.substring(t + 1));
                    } else if (l.startsWith("N\t")) {
                        g.noGeneric.add(l.substring(2));
                    } else if (l.startsWith("X\t")) {
                        g.never.add(l.substring(2));
                    }
                }
            } catch (Exception ignored) { }
            return g;
        }
    }

    /**
     * uBlock's procedural rules ("site##div:has-text(Quảng cáo)", "site#?#.x:upward(2)", "site##.y:remove()",
     * "site##body:style(overflow:auto!important)"). The library parses them but only hands out plain selectors,
     * so they are kept here by site and run by the page script. Generic ones are skipped, as uBlock does.
     * Exceptions ("site#@#…", "#@?#") come from the Generic table.
     */
    static final class Proc {
        /** site ("a.com", or an entity "google.*") -> {selector, sites it is not for ("b.a.com,c.a.com") or null}. */
        final Map<String, List<String[]>> bySite = new HashMap<>();
        final List<String> lines = new ArrayList<>();
        boolean entities;

        int size() { return lines.size(); }

        void offer(String l) {
            int k = l.indexOf("#?#"), w = 3;
            if (k < 0) { k = l.indexOf("##"); w = 2; }
            if (k <= 0) return;
            String sel = l.substring(k + w).trim();
            if (sel.isEmpty() || sel.charAt(0) == '+' || sel.charAt(0) == '^' || Generic.plainCss(sel)) return;
            if (sel.indexOf('{') >= 0) return;   // AdGuard's "sel { style }" form is not uBlock syntax
            List<String> on = new ArrayList<>();
            StringBuilder notOn = new StringBuilder();
            for (String h : l.substring(0, k).split(",")) {
                h = h.trim().toLowerCase(Locale.ROOT);
                if (h.isEmpty()) continue;
                if (h.startsWith("~")) { if (notOn.length() > 0) notOn.append(','); notOn.append(h.substring(1)); }
                else on.add(h);
            }
            if (on.isEmpty()) return;
            String[] rule = {sel, notOn.length() == 0 ? null : notOn.toString()};
            for (String h : on) {
                if (h.endsWith(".*")) entities = true;
                List<String[]> list = bySite.get(h);
                if (list == null) bySite.put(h, list = new ArrayList<>(1));
                list.add(rule);
            }
            lines.add(l);
        }

        /** The rules for a host, minus the ones the lists turn off there. */
        Set<String> forHost(String host, Generic g) {
            Set<String> out = new LinkedHashSet<>();
            if (host == null || bySite.isEmpty()) return out;
            List<String> chain = hostChain(host);
            List<String> keys = new ArrayList<>(chain);
            if (entities) keys.addAll(entities(host));
            Set<String> skip = g.exceptions(host);
            for (String k : keys) {
                List<String[]> l = bySite.get(k);
                if (l == null) continue;
                for (String[] r : l) {
                    if ((skip != null && skip.contains(r[0])) || g.never.contains(r[0])) continue;
                    if (r[1] != null && excluded(r[1], chain)) continue;
                    out.add(r[0]);
                }
            }
            return out;
        }

        private static boolean excluded(String notOn, List<String> chain) {
            for (String n : notOn.split(",")) if (chain.contains(n)) return true;
            return false;
        }

        /** "www.google.co.uk" -> "www.google.co.*", "google.co.*", "www.google.*", "google.*" … (uBlock's "site.*"). */
        static List<String> entities(String host) {
            List<String> out = new ArrayList<>();
            String[] p = host.toLowerCase(Locale.ROOT).split("\\.");
            for (int j = p.length - 2; j >= 0 && j >= p.length - 3; j--) {
                StringBuilder sb = new StringBuilder();
                for (int i = j; i >= 0; i--) {
                    sb.insert(0, i == j ? p[i] : p[i] + ".");
                    out.add(sb + ".*");
                }
            }
            return out;
        }

        void save(File f) {
            File tmp = new File(f.getPath() + ".tmp");
            try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
                for (String l : lines) w.write(l + "\n");
            } catch (Exception e) { tmp.delete(); return; }
            try { AppDirs.replace(tmp, f); } catch (Exception ignored) { }
        }

        static Proc load(File f) {
            Proc p = new Proc();
            if (!f.exists()) return p;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                for (String l; (l = r.readLine()) != null; ) if (!l.isEmpty()) p.offer(l);
            } catch (Exception ignored) { }
            return p;
        }
    }

    private static volatile String pageJs;

    /**
     * The script that runs at the start of every page and frame (assets/rpm/adblock.js): asks the app for that
     * page's rules and applies them.
     */
    public static String pageJs(Context c) {
        String s = pageJs;
        if (s != null) return s;
        try (InputStream in = c.getAssets().open("rpm/adblock.js")) {
            s = readAll(in);
        } catch (Exception e) {
            s = "";
        }
        pageJs = s;
        return s;
    }

    /** Size of the files kept on the phone (downloaded lists and the compiled engine). */
    public static long diskSize(Context c) {
        long n = 0;
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) n += f.length();
        File[] ls = listDir(c).listFiles();
        if (ls != null) for (File f : ls) n += f.length();
        return n;
    }

    public static String summary(Context c) {
        long at = updatedAt(c);
        String when = at == 0 ? "chưa tải" : "cập nhật " + new java.text.SimpleDateFormat("dd/MM HH:mm", Locale.ROOT)
                .format(new java.util.Date(at));
        int g = sp(c).getInt("generic", 0), pr = sp(c).getInt("proc", 0);
        return listCount(c) + " danh sách lọc" + (g > 0 ? " · " + g + " quy tắc ẩn chung" : "")
                + (pr > 0 ? " · " + pr + " quy tắc ẩn nâng cao" : "") + " · " + when
                + " · " + status();
    }

    /** Names of the lists in use, for a subtitle. */
    public static String pickedNames(Context c) {
        Set<String> names = new LinkedHashSet<>();
        for (List_ l : LISTS) if (listOn(c, l)) names.add(l.name);
        int custom = customList(c).size();
        String s = android.text.TextUtils.join(", ", names);
        return custom > 0 ? s + " + " + custom + " link riêng" : s;
    }
}
