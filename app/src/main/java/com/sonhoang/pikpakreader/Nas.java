package com.sonhoang.pikpakreader;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/**
 * A NAS reached by SMB, FTP or WebDAV, at a home address and/or a Tailscale address.
 * The home address is tried first; when it does not answer quickly the Tailscale one is used.
 */
public class Nas implements java.io.Serializable {

    public static final String SMB = "smb", FTP = "ftp", DAV = "webdav";

    public String id = "", name = "", type = SMB, lan = "", ts = "", path = "", user = "", pass = "";
    public int port;            // 0 = default for the type
    public boolean https;       // WebDAV only
    public boolean qb;          // qBittorrent Web UI on the same NAS
    public int qbPort = 8080;
    public String qbUser = "", qbPass = "";

    /** Host chosen by {@link #host()} and when, plus which route. */
    private transient volatile String chosen;
    private transient volatile long chosenAt;
    private transient volatile boolean viaTs;

    public int port() {
        if (port > 0) return port;
        switch (type) {
            case FTP: return 21;
            case DAV: return https ? 443 : 80;
            default: return 445;
        }
    }

    public String typeLabel() {
        return SMB.equals(type) ? "SMB" : FTP.equals(type) ? "FTP" : "WebDAV";
    }

    // ------------------------------------------------------------------ route: home network or Tailscale

    private static boolean reachable(String host, int port, int ms) {
        if (host == null || host.trim().isEmpty()) return false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host.trim(), port), ms);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** The address to use now (blocking, call off the UI thread). Cached for two minutes. */
    /**
     * Probing takes seconds (Tailscale up to 6 s). It runs under its own lock, so that {@link #route()} and
     * {@link #resetRoute()}, called on the main thread (the source menu), never wait for it (ANR 20/12).
     */
    private final Object probe = new Object();

    public String host() throws java.io.IOException {
        String c0 = chosen;
        if (c0 != null && System.currentTimeMillis() - chosenAt < 120_000) return c0;
        synchronized (probe) { return probeHost(); }
    }

    private String probeHost() throws java.io.IOException {
        String c0 = chosen;
        if (c0 != null && System.currentTimeMillis() - chosenAt < 120_000) return c0;
        int p = port();
        String got;
        if (reachable(lan, p, 1500)) { got = lan.trim(); viaTs = false; }
        else if (reachable(ts, p, 6000)) { got = ts.trim(); viaTs = true; }
        else {
            chosen = null;
            throw new java.io.IOException(ts.trim().isEmpty()
                    ? "Không vào được " + name + " (" + lan + "). Điện thoại có đang dùng wifi nhà không?"
                    : "Không vào được " + name + " qua wifi nhà lẫn Tailscale. Kiểm tra Tailscale trên điện thoại đã bật chưa.");
        }
        chosenAt = System.currentTimeMillis();
        chosen = got;
        return got;
    }

    /** Forget the route (network changed or a call failed). */
    public void resetRoute() { chosen = null; }

    public String route() {
        if (chosen == null) return "";
        return viaTs ? "qua Tailscale" : "qua wifi nhà";
    }

    // ------------------------------------------------------------------ storage

    JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id); o.put("name", name); o.put("type", type); o.put("lan", lan); o.put("ts", ts);
            o.put("path", path); o.put("user", user); o.put("pass", Secret.enc(pass)); o.put("port", port); o.put("https", https);
            o.put("qb", qb); o.put("qbPort", qbPort); o.put("qbUser", qbUser); o.put("qbPass", Secret.enc(qbPass));
        } catch (Exception ignored) { }
        return o;
    }

    static Nas fromJson(JSONObject o) {
        Nas n = new Nas();
        n.id = o.optString("id"); n.name = o.optString("name"); n.type = o.optString("type", SMB);
        n.lan = o.optString("lan"); n.ts = o.optString("ts"); n.path = o.optString("path");
        n.user = o.optString("user"); n.pass = Secret.dec(o.optString("pass")); n.port = o.optInt("port");
        n.https = o.optBoolean("https"); n.qb = o.optBoolean("qb"); n.qbPort = o.optInt("qbPort", 8080);
        n.qbUser = o.optString("qbUser"); n.qbPass = Secret.dec(o.optString("qbPass"));
        return n;
    }

    private static final List<Nas> CACHE = new ArrayList<>();

    /** Same objects every time, so the chosen route is shared across screens. */
    public static synchronized List<Nas> all(Context c) {
        if (CACHE.isEmpty()) {
            try {
                JSONArray a = new JSONArray(c.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("nas_list", "[]"));
                boolean plain = false;
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    String p = o.optString("pass"), q = o.optString("qbPass");
                    if ((!p.isEmpty() && !p.startsWith("enc1:")) || (!q.isEmpty() && !q.startsWith("enc1:"))) plain = true;
                    CACHE.add(fromJson(o));
                }
                if (plain) write(c);          // passwords saved by an older version: encrypt them now
            } catch (Exception ignored) { }
        }
        return new ArrayList<>(CACHE);
    }

    public static synchronized Nas get(Context c, String id) {
        for (Nas n : all(c)) if (n.id.equals(id)) return n;
        return null;
    }

    public static synchronized void save(Context c, Nas n) {
        all(c);
        if (n.id.isEmpty()) n.id = Long.toString(System.currentTimeMillis(), 36);
        boolean found = false;
        for (int i = 0; i < CACHE.size(); i++) {
            if (CACHE.get(i).id.equals(n.id)) { CACHE.set(i, n); found = true; }
        }
        if (!found) CACHE.add(n);
        write(c);
        NasFs.forget(n.id);
    }

    public static synchronized void remove(Context c, String id) {
        all(c);
        CACHE.removeIf(n -> n.id.equals(id));
        write(c);
        NasFs.forget(id);
    }

    private static void write(Context c) {
        JSONArray a = new JSONArray();
        for (Nas n : CACHE) a.put(n.toJson());
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("nas_list", a.toString()).apply();
    }

    /** The first NAS with qBittorrent turned on, or null. */
    public static Nas withQb(Context c) {
        for (Nas n : all(c)) if (n.qb) return n;
        return null;
    }
}
