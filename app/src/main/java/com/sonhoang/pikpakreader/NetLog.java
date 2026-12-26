package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.TextView;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Nhật ký mạng" (Sơn 26/12): where the browser, the packet-splitting proxy and the player's relay (HlsProxy) went,
 * which way, what the server answered and how long it took, to tell how a network blocks a site and where a player
 * waits. Only servers' names and file names: no cookie, no query, no full address. A file of 96 KB at most
 * ({@link DlLog}), kept between starts, shown in Settings → "Nhật ký mạng" with "Sao chép".
 */
final class NetLog {

    private NetLog() { }

    /** Last time a connection that worked was written, per server: one line every few minutes, not every request. */
    private static final Map<String, Long> SEEN = new ConcurrentHashMap<>();

    private static File file() {
        Context c = App.MAIN_CONTEXT;
        return c == null ? null : new File(c.getFilesDir(), "netlog/net.txt");
    }

    static void add(String line) {
        File f = file();
        if (f != null) DlLog.add(f, "[" + net() + "] " + line);
    }

    /** Wi-Fi or mobile data, on every line (Sơn 26/12: lines from Wi-Fi and 4G were mixed up). */
    private static String net() {
        try {
            android.net.ConnectivityManager cm = App.MAIN_CONTEXT == null ? null
                    : App.MAIN_CONTEXT.getSystemService(android.net.ConnectivityManager.class);
            android.net.NetworkCapabilities nc = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
            if (nc == null) return "không mạng";
            String vpn = nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) ? " VPN" : "";
            if (nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi" + vpn;
            if (nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) return "4G/5G" + vpn;
            if (nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)) return "cáp" + vpn;
            return vpn.isEmpty() ? "mạng khác" : "VPN";
        } catch (RuntimeException e) {
            return "?";
        }
    }

    /** A line that is written once per {@code key} every 5 minutes (a server reached again and again). */
    static void now(String key, String line) {
        long t = System.currentTimeMillis();
        Long was = SEEN.get(key);
        if (was != null && t - was < 5 * 60_000L) return;
        SEEN.put(key, t);
        add(line);
    }

    static void show(Activity a) {
        File f = file();
        String all = f == null ? "" : DlLog.read(f);
        if (all.isEmpty()) all = "Chưa có gì. Mở trang hoặc xem phim rồi quay lại đây.";
        String text = all;
        String shown = text.length() > 16000 ? "…\n" + text.substring(text.length() - 16000) : text;
        TextView t = Ui.text(a, shown, 11, a.getColor(R.color.text));
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        int p = Ui.dp(a, 16);
        t.setPadding(p, Ui.dp(a, 8), p, Ui.dp(a, 8));
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(t);
        sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        new android.app.AlertDialog.Builder(a)
                .setTitle("Nhật ký mạng")
                .setView(sv)
                .setPositiveButton("Sao chép", (d, w) -> {
                    android.content.ClipboardManager cm = a.getSystemService(android.content.ClipboardManager.class);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Nhật ký mạng", text));
                    Toasts.show(a, "Đã chép nhật ký mạng");
                })
                .setNeutralButton("Xoá", (d, w) -> {
                    if (f != null) DlLog.delete(f);
                    SEEN.clear();
                    Toasts.show(a, "Đã xoá nhật ký mạng");
                })
                .setNegativeButton("Đóng", null)
                .show();
    }
}
