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
 *   (subtitles: Download/readerPM/Phu de, see LocalSubs)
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

    /**
     * Data to keep: Android/data/com.sonhoang.pikpakreader/files/. Unlike the cache folder, the phone's cleaner
     * and "Clear cache" in the system settings leave it alone.
     */
    public static File keep(Context c, String name) {
        File b = c.getExternalFilesDir(null);
        if (b == null) b = c.getFilesDir();
        File d = new File(b, name);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** Movie metadata, the movie index and the tag list. */
    public static File metaDir(Context c) { return keep(c, "meta"); }

    /** Human-readable location for the settings screen. */
    public static String display(Context c) {
        String p = base(c).getAbsolutePath();
        int i = p.indexOf("/Android/");
        return i >= 0 ? p.substring(i + 1) : p;
    }

    /** One-time move from the older scattered locations. */
    public static void migrate(Context c) {
        moveMeta(c);
        if (c.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("dirs_v2", false)) return;
        SettingsDialog.wipe(new File(c.getCacheDir(), "img"));
        SettingsDialog.wipe(new File(c.getFilesDir(), "meta"));
        File oldSubs = new File(c.getFilesDir(), "subs");
        copyTree(oldSubs, sub(c, "subs"));
        SettingsDialog.wipe(oldSubs);
        c.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("dirs_v2", true).apply();
    }

    /** One-time move of movie metadata out of the cache folder (cleaners used to delete it). */
    private static void moveMeta(Context c) {
        android.content.SharedPreferences sp = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
        if (sp.getBoolean("meta_kept", false)) return;
        File from = new File(base(c), "meta");
        File[] fs = from.listFiles();
        if (fs != null && fs.length > 0) {
            File to = metaDir(c);
            boolean ok = true;
            for (File f : fs) {
                if (f.isDirectory()) continue;
                File dst = new File(to, f.getName());
                if (dst.exists()) { //noinspection ResultOfMethodCallIgnored
                    f.delete(); continue; }
                if (f.renameTo(dst)) continue;
                try (InputStream in = new FileInputStream(f); OutputStream out = new FileOutputStream(dst)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                } catch (Exception e) { ok = false; continue; }
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
            if (!ok) return;   // try again next start
            //noinspection ResultOfMethodCallIgnored
            from.delete();
        }
        sp.edit().putBoolean("meta_kept", true).apply();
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

    /**
     * Writes a file whole or not at all: into a temporary file first, then renamed over the old one. If the app
     * is killed half way, the old file stays as it was instead of being cut off.
     */
    public static void writeAtomic(File f, byte[] data) throws java.io.IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
            o.write(data);
            o.getFD().sync();
        } catch (java.io.IOException e) {
            tmp.delete();       // a full phone: no half file left behind
            throw e;
        }
        replace(tmp, f);
    }

    /** Moves a finished temporary file over the real one (as one step where the system allows). */
    public static void replace(File tmp, File f) throws java.io.IOException {
        try {
            java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            if (!tmp.renameTo(f)) {
                tmp.delete();
                throw new java.io.IOException("Không ghi được " + f.getName());
            }
        }
    }
}
