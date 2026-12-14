package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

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

    static final String REPO = "PrimoGin/PikPak-Reader";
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

    /** Quiet check at most twice a day; shows a dialog only when a newer build exists. */
    public static void autoCheck(Activity a) {
        long last = sp(a).getLong("upd_checked", 0);
        if (System.currentTimeMillis() - last < EVERY_MS) return;
        sp(a).edit().putLong("upd_checked", System.currentTimeMillis()).apply();
        App.bg(Updater::fetch, info -> {
            if (a.isFinishing() || info.privateRepo || info.code <= current(a)) return;
            if (info.code == sp(a).getInt("upd_skipped", 0)) return;
            offer(a, info);
        }, e -> { });
    }

    /** "Kiểm tra bản mới" in Settings. */
    public static void manualCheck(Activity a) {
        Toast.makeText(a, "Đang kiểm tra…", Toast.LENGTH_SHORT).show();
        App.bg(Updater::fetch, info -> {
            if (info.privateRepo) {
                new AlertDialog.Builder(a)
                        .setTitle("Không kiểm tra tự động được")
                        .setMessage("Repo " + REPO + " đang ở chế độ Private nên app không đọc được trang Releases. "
                                + "Mở trang bằng trình duyệt (đã đăng nhập GitHub) để xem bản mới nhất.")
                        .setPositiveButton("Mở trang Releases", (d, w) -> open(a, PAGE))
                        .setNegativeButton("Đóng", null)
                        .show();
            } else if (info.code > current(a)) {
                offer(a, info);
            } else {
                Toast.makeText(a, "Bạn đang dùng bản mới nhất (" + CrashLog.version(a) + ")", Toast.LENGTH_LONG).show();
            }
        }, e -> Toast.makeText(a, "Không kiểm tra được: " + App.errorText(e), Toast.LENGTH_LONG).show());
    }

    private static void offer(Activity a, Info info) {
        new AlertDialog.Builder(a)
                .setTitle("Có bản mới " + (info.name.isEmpty() ? "" : info.name))
                .setMessage("Đang dùng: " + CrashLog.version(a) + "\nBản mới: " + info.name + " (" + info.code + ")"
                        + (info.notes.isEmpty() ? "" : "\n\n" + info.notes)
                        + "\n\nTải APK rồi mở để cài đè lên bản hiện tại (không mất dữ liệu).")
                .setPositiveButton("Tải bản mới", (d, w) -> open(a, info.apkUrl.isEmpty() ? PAGE : info.apkUrl))
                .setNeutralButton("Bỏ qua bản này", (d, w) -> sp(a).edit().putInt("upd_skipped", info.code).apply())
                .setNegativeButton("Để sau", null)
                .show();
    }

    private static void open(Activity a, String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { Toast.makeText(a, url, Toast.LENGTH_LONG).show(); }
    }
}
