package com.sonhoang.pikpakreader;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * All cache in one place: Android/data/com.sonhoang.pikpakreader/cache/
 *   media/  video kept by "Tải tạm" and while watching
 *   img/    covers and thumbnails
 *   meta/   movie metadata
 *   subs/   subtitles downloaded from the web
 */
public final class AppDirs {

    private AppDirs() { }

    public static File base(Context c) {
        File b = c.getExternalCacheDir();
        return b != null ? b : c.getCacheDir();
    }

    public static File sub(Context c, String name) {
        File d = new File(base(c), name);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** Human-readable location for the settings screen. */
    public static String display(Context c) {
        String p = base(c).getAbsolutePath();
        int i = p.indexOf("/Android/");
        return i >= 0 ? p.substring(i + 1) : p;
    }

    /** One-time move from the older scattered locations. */
    public static void migrate(Context c) {
        if (c.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("dirs_v2", false)) return;
        SettingsDialog.wipe(new File(c.getCacheDir(), "img"));
        SettingsDialog.wipe(new File(c.getFilesDir(), "meta"));
        File oldSubs = new File(c.getFilesDir(), "subs");
        copyTree(oldSubs, sub(c, "subs"));
        SettingsDialog.wipe(oldSubs);
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("dirs_v2", true).apply();
    }

    private static void copyTree(File from, File to) {
        File[] fs = from.listFiles();
        if (fs == null) return;
        //noinspection ResultOfMethodCallIgnored
        to.mkdirs();
        for (File f : fs) {
            File dst = new File(to, f.getName());
            if (f.isDirectory()) { copyTree(f, dst); continue; }
            try (InputStream in = new FileInputStream(f); OutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } catch (Exception ignored) { }
        }
    }
}
