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
                pw.println("PikPak Reader " + version(c) + " · Android " + Build.VERSION.RELEASE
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
                    cm.setPrimaryClip(ClipData.newPlainText("PikPak Reader crash", log));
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
