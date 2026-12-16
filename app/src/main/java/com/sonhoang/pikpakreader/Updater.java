package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;


import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Checks the GitHub release for a newer build (needs the repository to be public). */
public final class Updater {

    private Updater() { }

    static final String REPO = "PrimoGin/readerPM-Public-APK";
    static final String PAGE = "https://github.com/" + REPO + "/releases/tag/latest";
    private static final long EVERY_MS = 12L * 3600 * 1000;

    public static class Info {
        public int code;
        public String name = "", apkUrl = "", notes = "";
        public boolean privateRepo;
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static long current(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode(); }
        catch (Exception e) { return 0; }
    }

    static Info fetch() throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(
                "https://api.github.com/repos/" + REPO + "/releases/tags/latest").openConnection();
        con.setRequestProperty("Accept", "application/vnd.github+json");
        con.setConnectTimeout(15000);
        con.setReadTimeout(20000);
        Info info = new Info();
        int code = con.getResponseCode();
        if (code == 404) { info.privateRepo = true; con.disconnect(); return info; }
        if (code >= 400) throw new Exception("HTTP " + code);
        String body;
        try (InputStream in = con.getInputStream()) { body = PikPakApi.readAll(in); }
        finally { con.disconnect(); }
        JSONObject r = new JSONObject(body);
        String text = r.optString("body", "");
        Matcher m = Pattern.compile("versionCode=(\\d+)").matcher(text);
        if (m.find()) info.code = Integer.parseInt(m.group(1));
        Matcher n = Pattern.compile("versionName=([^\\s]+)").matcher(text);
        if (n.find()) info.name = n.group(1);
        int notesAt = text.indexOf("---");
        if (notesAt >= 0) info.notes = text.substring(notesAt + 3).trim();
        String abi = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "arm64-v8a";
        JSONArray assets = r.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null) continue;
                String nm = a.optString("name");
                if (nm.endsWith(".apk") && nm.contains(abi)) info.apkUrl = a.optString("browser_download_url");
            }
        }
        return info;
    }

    // ---- the update card (readestPM style): check, download inside the app, install ----------

    /** The newer build last seen, kept so the Settings card and the tab dot show it. */
    public static Info pending(Context c) {
        try {
            JSONObject o = new JSONObject(sp(c).getString("upd_info", "{}"));
            Info i = new Info();
            i.code = o.optInt("code");
            i.name = o.optString("name");
            i.apkUrl = o.optString("apk");
            i.notes = o.optString("notes");
            return i.code > current(c) && !i.apkUrl.isEmpty() ? i : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void remember(Context c, Info i) {
        try {
            sp(c).edit().putString("upd_info", new JSONObject().put("code", i.code).put("name", i.name)
                    .put("apk", i.apkUrl).put("notes", i.notes).toString()).apply();
        } catch (Exception ignored) { }
    }

    /** When the last check (quiet or by hand) was made; 0 if never. */
    public static long lastChecked(Context c) { return sp(c).getLong("upd_checked", 0); }

    /** True while a check started from Settings is running. */
    public static volatile boolean checking;

    public static boolean autoOn(Context c) { return sp(c).getBoolean("upd_auto", true); }

    public static void setAutoOn(Context c, boolean v) { sp(c).edit().putBoolean("upd_auto", v).apply(); }

    /** The release notes as short bullet lines. */
    public static java.util.List<String> bullets(Info i) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String t = i.notes == null ? "" : i.notes.trim();
        boolean bullets = t.contains("\n-") || t.contains("\n•");
        for (String line : t.split("\\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("-") || line.startsWith("•")) { out.add(line.substring(1).trim()); continue; }
            if (bullets) continue;   // the title line ("4.6.1: sửa lỗi") when the notes have bullets
            // a one-line message: "4.6: a; b; c" or "4.6: a, b, c"
            int colon = line.indexOf(':');
            String rest = colon > 0 && colon < 12 ? line.substring(colon + 1) : line;
            for (String part : rest.split(";")) if (!part.trim().isEmpty()) out.add(part.trim());
        }
        return out.size() > 6 ? out.subList(0, 6) : out;
    }

    /** Quiet check at most twice a day: remembers a newer build for the card and the dot. */
    public static void autoCheck(Activity a) {
        if (!autoOn(a)) return;
        long last = sp(a).getLong("upd_checked", 0);
        if (System.currentTimeMillis() - last < EVERY_MS) return;
        sp(a).edit().putLong("upd_checked", System.currentTimeMillis()).apply();
        App.bg(Updater::fetch, info -> {
            if (info.privateRepo) return;
            remember(a, info);
            if (pending(a) != null) NavBar.refreshDots(a);
        }, e -> { });
    }

    /** "Kiểm tra bản mới" in Settings; {@code done} redraws the screen. */
    public static void manualCheck(Activity a, Runnable done) {
        checking = true;
        if (done != null) done.run();
        App.bg(Updater::fetch, info -> {
            checking = false;
            sp(a).edit().putLong("upd_checked", System.currentTimeMillis()).apply();
            if (info.privateRepo) { open(a, PAGE); if (done != null) done.run(); return; }
            remember(a, info);
            if (pending(a) == null) Toasts.show(a, "Đang dùng bản mới nhất (" + CrashLog.version(a) + ")");
            NavBar.refreshDots(a);
            if (done != null) done.run();
        }, e -> {
            checking = false;
            Toasts.show(a, "Không kiểm tra được: " + App.errorText(e));
            if (done != null) done.run();
        });
    }

    // ---- download inside the app -----------------------------------------------------------------

    /** 0..1 while downloading, -1 idle; the finished file once done. */
    public static volatile float progress = -1;
    public static volatile long total;
    public static volatile java.io.File ready;
    public static volatile String error;

    private static java.io.File target(Context c, Info i) {
        java.io.File dir = new java.io.File(c.getCacheDir(), "updates");
        dir.mkdirs();
        return new java.io.File(dir, "readerPM-" + i.code + ".apk");
    }

    /**
     * Deletes update APKs this app downloaded that are already installed (their versionCode is not
     * newer than the running build), with any half-finished download of them. Only touches
     * cache/updates/readerPM-<code>.apk[.part]; a newer APK not yet installed is kept.
     */
    public static void cleanInstalled(Context ctx) {
        Context c = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                java.io.File dir = new java.io.File(c.getCacheDir(), "updates");
                java.io.File[] files = dir.listFiles();
                if (files == null) return;
                long cur = current(c);
                if (cur <= 0) return;
                SharedPreferences.Editor ed = sp(c).edit();
                Matcher m;
                for (java.io.File f : files) {
                    m = Pattern.compile("^readerPM-(\\d+)\\.apk(\\.part)?$").matcher(f.getName());
                    if (!m.matches()) continue;
                    long code = Long.parseLong(m.group(1));
                    if (code > cur) continue;
                    if (f.delete()) ed.remove("upd_len_" + code);
                }
                ed.apply();
            } catch (Exception ignored) { }
        }, "update-clean").start();
    }

    /** Starts the download (once); progress, ready and error tell how it goes. */
    public static void download(Context ctx, Info i) {
        if (progress >= 0) return;
        Context c = ctx.getApplicationContext();
        java.io.File out = target(c, i);
        if (out.exists() && out.length() > 1_000_000 && sp(c).getLong("upd_len_" + i.code, -1) == out.length()) {
            ready = out;
            return;
        }
        progress = 0;
        error = null;
        ready = null;
        new Thread(() -> {
            java.io.File part = new java.io.File(out.getPath() + ".part");
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(i.apkUrl).openConnection();
                con.setInstanceFollowRedirects(true);
                con.setConnectTimeout(15000);
                con.setReadTimeout(30000);
                total = con.getContentLengthLong();
                long got = 0;
                try (InputStream in = con.getInputStream(); java.io.OutputStream o = new java.io.FileOutputStream(part)) {
                    byte[] b = new byte[65536];
                    int n;
                    while ((n = in.read(b)) > 0) {
                        o.write(b, 0, n);
                        got += n;
                        if (total > 0) progress = Math.min(0.999f, got / (float) total);
                    }
                } finally { con.disconnect(); }
                if (total > 0 && got != total) throw new java.io.IOException("Tải thiếu (" + got + "/" + total + ")");
                if (!part.renameTo(out)) throw new java.io.IOException("Không ghi được file");
                sp(c).edit().putLong("upd_len_" + i.code, out.length()).apply();
                ready = out;
                Island.show("Đã tải xong readerPM " + i.name, true);
            } catch (Exception e) {
                part.delete();
                error = App.errorText(e);
            } finally {
                progress = -1;
            }
        }, "update-download").start();
    }

    /** Opens Android's installer for the downloaded APK (asks for the permission the first time). */
    public static void install(Activity a) {
        java.io.File f = ready;
        if (f == null || !f.exists()) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            Toasts.show(a, "Cho phép readerPM cài ứng dụng, rồi quay lại bấm Cài đặt");
            a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName())));
            return;
        }
        Uri u = androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".files", f);
        a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static void open(Activity a, String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { Toast.makeText(a, url, Toast.LENGTH_LONG).show(); }
    }
}
