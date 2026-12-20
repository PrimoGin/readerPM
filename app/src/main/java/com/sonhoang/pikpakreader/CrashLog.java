package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Saves the error when the app crashes and offers to copy/share it on the next start. */
public final class CrashLog {

    private CrashLog() { }

    private static File file(Context c) { return new File(c.getFilesDir(), "last_crash.txt"); }

    public static void install(Context ctx) {
        final Context c = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);
                pw.println("readerPM " + version(c) + " · Android " + Build.VERSION.RELEASE
                        + " (API " + Build.VERSION.SDK_INT + ") · " + Build.MANUFACTURER + " " + Build.MODEL);
                pw.println(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())
                        + " · thread " + thread.getName());
                pw.println();
                error.printStackTrace(pw);
                pw.flush();
                try (FileOutputStream out = new FileOutputStream(file(c))) {
                    out.write(sw.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) { }
            if (previous != null) previous.uncaughtException(thread, error);
        });
        try { checkExit(c); } catch (Throwable ignored) { }
    }

    /**
     * The handler above only sees Java errors. When the app closed for another reason last time
     * (a crash in native code such as WebView, VLC or the AI models, the system freeing memory
     * while it was on screen, or a freeze), Android keeps the reason: write it to the same log, so
     * it shows on the next start and in Settings → "Log lỗi gần nhất".
     */
    /**
     * What the app is doing that can kill it from native code or by memory (opening an AI model…): kept on disk
     * until {@link #done}, so after a silent exit the next start can say what was going on (Sơn 20/12: the app
     * closed while switching to Hy-MT3 and the log showed nothing).
     */
    static void mark(Context c, String what) {
        try {
            Runtime r = Runtime.getRuntime();
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) am.getMemoryInfo(mi);
            String mem = "máy còn trống " + (mi.availMem >> 20) + " MB / " + (mi.totalMem >> 20) + " MB"
                    + (mi.lowMemory ? " (đang thiếu)" : "") + " · Java dùng " + ((r.totalMemory() - r.freeMemory()) >> 20) + " MB"
                    + " · native " + (android.os.Debug.getNativeHeapAllocatedSize() >> 20) + " MB";
            c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                    .putString("busy_what", what + "\n" + mem).putLong("busy_at", System.currentTimeMillis()).commit();
        } catch (Throwable ignored) { }
    }

    static void done(Context c) {
        try {
            c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                    .remove("busy_what").remove("busy_at").apply();
        } catch (Throwable ignored) { }
    }

    private static void checkExit(Context c) {
        android.content.SharedPreferences bp = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
        String busy = bp.getString("busy_what", null);
        long busyAt = bp.getLong("busy_at", 0);
        bp.edit().remove("busy_what").remove("busy_at").apply();
        if (Build.VERSION.SDK_INT < 30) return;
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return;
        java.util.List<android.app.ApplicationExitInfo> list = am.getHistoricalProcessExitReasons(null, 0, 5);
        if (list == null || list.isEmpty()) return;
        android.content.SharedPreferences sp = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
        long seen = sp.getLong("exit_seen", 0);
        android.app.ApplicationExitInfo info = null;
        for (android.app.ApplicationExitInfo i : list) {
            // the app's own process only (not WebView's renderer or a service process)
            if (!c.getPackageName().equals(i.getProcessName())) continue;
            if (info == null || i.getTimestamp() > info.getTimestamp()) info = i;
        }
        if (info == null) return;
        sp.edit().putLong("exit_seen", Math.max(seen, info.getTimestamp())).apply();
        if (seen == 0 || info.getTimestamp() <= seen) return;   // first run of this version: no old news
        String why = exitReason(info);
        // something risky was going on when it died (an AI model opening): always worth a log
        boolean wasBusy = busy != null && busyAt > 0 && info.getTimestamp() >= busyAt - 2000;
        if (why == null && wasBusy) why = "Hệ thống đóng app (reason=" + info.getReason() + ") trong lúc đang làm việc dưới đây";
        if (why == null) return;
        // a Java crash from this same exit already wrote the log; an older log (Sơn still saw a 4.6.6 one on 20/12) gives way
        if (file(c).exists() && file(c).lastModified() >= info.getTimestamp() - 5000) return;
        StringBuilder sb = new StringBuilder();
        sb.append("readerPM ").append(version(c)).append(" · Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(") · ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date(info.getTimestamp())))
                .append(" · app tự thoát, không phải lỗi Java\n\n");
        sb.append("Lý do: ").append(why).append('\n');
        sb.append("Mã hệ thống: reason=").append(info.getReason()).append(" status=").append(info.getStatus())
                .append(" importance=").append(info.getImportance())
                .append(" pss=").append(info.getPss() / 1024).append("MB rss=").append(info.getRss() / 1024).append("MB\n");
        if (info.getDescription() != null) sb.append("Mô tả: ").append(info.getDescription()).append('\n');
        if (wasBusy) sb.append("Lúc đó app đang: ").append(busy).append('\n');
        String trace = trace(info);
        if (trace != null && !trace.isEmpty()) sb.append('\n').append(trace);
        try (FileOutputStream out = new FileOutputStream(file(c))) {
            out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    /** Vietnamese reason worth showing, or null for ordinary exits (closed by the user, updated, killed in the background). */
    private static String exitReason(android.app.ApplicationExitInfo i) {
        boolean onScreen = i.getImportance() <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE;
        switch (i.getReason()) {
            case android.app.ApplicationExitInfo.REASON_CRASH_NATIVE:
                return "Lỗi trong phần native (WebView, VLC, mô hình AI hoặc thư viện C/C++)";
            case android.app.ApplicationExitInfo.REASON_ANR:
                return "App bị treo quá lâu, hệ thống đóng";
            case android.app.ApplicationExitInfo.REASON_LOW_MEMORY:
                return onScreen ? "Hệ thống đóng app vì máy thiếu bộ nhớ, lúc app đang mở" : null;
            case android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE:
                return "Hệ thống đóng app vì dùng quá nhiều tài nguyên (CPU, pin hoặc bộ nhớ)";
            case android.app.ApplicationExitInfo.REASON_SIGNALED:
                return onScreen ? "App bị hệ thống dừng (tín hiệu " + i.getStatus() + ") lúc đang mở" : null;
            case android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE:
                return "App không khởi động được";
            case android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED:
                return "Một thành phần app cần (ví dụ WebView của máy) bị dừng";
            case android.app.ApplicationExitInfo.REASON_OTHER:
                return onScreen ? "Hệ thống đóng app (lý do khác) lúc đang mở" : null;
            case android.app.ApplicationExitInfo.REASON_EXIT_SELF:
            case android.app.ApplicationExitInfo.REASON_USER_REQUESTED:
            case android.app.ApplicationExitInfo.REASON_PACKAGE_UPDATED:
                return null;
            default:
                // some phones (Huawei) give their own kill no named reason: still say it when the app was on screen
                return onScreen ? "Hệ thống đóng app lúc đang mở (reason=" + i.getReason() + ")" : null;
        }
    }

    /** The freeze report (text) or the useful lines of a native crash report (binary: keep readable bits). */
    private static String trace(android.app.ApplicationExitInfo i) {
        int r = i.getReason();
        if (r != android.app.ApplicationExitInfo.REASON_ANR && r != android.app.ApplicationExitInfo.REASON_CRASH_NATIVE) return null;
        try (java.io.InputStream in = i.getTraceInputStream()) {
            if (in == null) return null;
            byte[] buf = new byte[256 * 1024];
            int n = 0, k;
            while (n < buf.length && (k = in.read(buf, n, buf.length - n)) > 0) n += k;
            if (r == android.app.ApplicationExitInfo.REASON_ANR) {
                String s = new String(buf, 0, n, StandardCharsets.UTF_8);
                // the main thread's stack is what froze
                int m = s.indexOf("\"main\"");
                if (m >= 0) s = s.substring(m);
                return s.length() > 5000 ? s.substring(0, 5000) : s;
            }
            // tombstone (protobuf): pull out printable runs that name libraries, functions or the signal
            StringBuilder out = new StringBuilder("Dấu vết lỗi native:\n");
            StringBuilder run = new StringBuilder();
            int lines = 0;
            for (int p = 0; p <= n && lines < 80; p++) {
                int b = p < n ? buf[p] & 0xFF : 0;
                if (b >= 0x20 && b < 0x7F) { run.append((char) b); continue; }
                if (run.length() >= 6) {
                    String t = run.toString();
                    if (t.contains(".so") || t.contains("SIG") || t.contains("Abort") || t.contains("abort")
                            || t.contains("Fatal") || t.contains("::") || t.startsWith("Java_")) {
                        out.append(t).append('\n');
                        lines++;
                    }
                }
                run.setLength(0);
            }
            return lines == 0 ? null : out.toString();
        } catch (Exception e) {
            return null;
        }
    }

    static String version(Context c) {
        try {
            android.content.pm.PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return p.versionName + " (" + p.getLongVersionCode() + ")";
        } catch (Exception e) {
            return "?";
        }
    }

    public static String read(Context c) {
        File f = file(c);
        if (!f.exists()) return null;
        try { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
        catch (Exception e) { return null; }
    }

    /** Called when a top-level screen opens: tell the user about a crash from last time. */
    public static void offer(Activity a) {
        String log = read(a);
        if (log == null) return;
        //noinspection ResultOfMethodCallIgnored
        file(a).delete();
        show(a, log, true);
    }

    public static void show(Activity a, String log, boolean afterCrash) {
        TextView t = new TextView(a);
        t.setText(log.length() > 6000 ? log.substring(0, 6000) + "\n…" : log);
        t.setTextSize(11);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        int pad = Math.round(16 * a.getResources().getDisplayMetrics().density);
        t.setPadding(pad, pad / 2, pad, 0);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(t);
        new AlertDialog.Builder(a)
                .setTitle(afterCrash ? "App vừa bị lỗi lần trước" : "Log lỗi gần nhất")
                .setView(sv)
                .setPositiveButton("Sao chép log", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("readerPM crash", log));
                    Toast.makeText(a, "Đã chép log, dán vào chat để gửi", Toast.LENGTH_LONG).show();
                })
                .setNeutralButton("Chia sẻ", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, log);
                    a.startActivity(Intent.createChooser(i, "Gửi log lỗi"));
                })
                .setNegativeButton("Đóng", null)
                .show();
        // keep a copy for Settings → "Log lỗi gần nhất"
        a.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("last_crash", log).apply();
    }
}
