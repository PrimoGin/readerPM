package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.widget.TextView;

import java.io.File;

/**
 * "Nhật ký lỗi phát" (Sơn 2/1/2027): what a player could not play and what the app did about it: the error's code,
 * picture or sound, the decoder, the format, the minute. Never the film's name, link or token. A file of 96 KB at
 * most ({@link DlLog}), shown in Settings with "Sao chép".
 */
final class PlayLog {

    private PlayLog() { }

    private static File file(Context c) { return new File(c.getFilesDir(), "netlog/play.txt"); }

    static void add(Context c, String line) { DlLog.add(file(c), line); }

    /** An error's own words without addresses and file names. */
    static String clean(String s) {
        if (s == null) return "";
        String t = s.replaceAll("(?i)\\b(?:https?|file|content)://\\S+", "<link>")
                .replaceAll("(?i)(?:/storage/|/data/|/sdcard/).*", "<file>")
                .replaceAll("(?i)(unable to resolve host|failed to connect to)\\s+\\S+", "$1 <máy chủ>")
                .replaceAll("\\s+", " ").trim();
        return t.length() > 240 ? t.substring(0, 240) + "…" : t;
    }

    /** The error and what caused it, the innermost last. */
    static String why(Throwable e) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Throwable t = e; t != null && n < 5; t = t.getCause(), n++) {
            String m = clean(t.getMessage());
            b.append(n == 0 ? "" : " ← ").append(t.getClass().getSimpleName()).append(m.isEmpty() ? "" : ": " + m);
            if (t.getCause() == t) break;
        }
        return b.toString();
    }

    /** Where the film comes from, in a word. */
    static String from(String url) {
        if (url == null) return "?";
        if (url.startsWith("file:") || url.startsWith("content:")) return "file trên máy";
        if (MediaCache.offline(url)) return "bản tải tạm";
        if (url.startsWith("http://127.0.0.1")) return "qua máy chủ trong app";
        return url.contains(".m3u8") ? "web (HLS)" : url.contains("mypikpak") ? "PikPak" : "web";
    }

    static void show(Activity a) {
        String all = DlLog.read(file(a));
        boolean none = all.isEmpty();
        String text = none ? "Chưa có lỗi nào. Khi một phim không phát được, lý do sẽ nằm ở đây." : all;
        TextView t = Ui.text(a, text.length() > 16000 ? "…\n" + text.substring(text.length() - 16000) : text, 11, a.getColor(R.color.text));
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        int p = Ui.dp(a, 16);
        t.setPadding(p, Ui.dp(a, 8), p, Ui.dp(a, 8));
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(t);
        sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(a).setTitle("Nhật ký lỗi phát").setView(sv)
                .setNegativeButton("Đóng", null);
        if (!none) b.setPositiveButton("Sao chép", (d, w) -> {
            android.content.ClipboardManager cm = a.getSystemService(android.content.ClipboardManager.class);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Nhật ký lỗi phát", text));
            Toasts.show(a, "Đã chép nhật ký lỗi phát");
        }).setNeutralButton("Xoá", (d, w) -> {
            DlLog.delete(file(a));
            Toasts.show(a, "Đã xoá nhật ký lỗi phát");
        });
        b.show();
    }
}
