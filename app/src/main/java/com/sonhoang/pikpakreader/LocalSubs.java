package com.sonhoang.pikpakreader;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Subtitles downloaded from the web, kept per movie inside the app's private storage. */
public final class LocalSubs {

    public static final String PREFIX = "local:";

    private LocalSubs() { }

    static File dir(Context c, String movieKey) {
        File d = new File(new File(c.getFilesDir(), "subs"), movieKey.replaceAll("[^A-Za-z0-9_.-]", "_"));
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    public static boolean isLocal(PikPakApi.PFile f) {
        return f != null && f.id != null && f.id.startsWith(PREFIX);
    }

    public static List<PikPakApi.PFile> list(Context c, String movieKey) {
        List<PikPakApi.PFile> out = new ArrayList<>();
        File[] fs = dir(c, movieKey).listFiles();
        if (fs == null) return out;
        java.util.Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File f : fs) {
            if (!f.isFile() || f.length() == 0) continue;
            PikPakApi.PFile p = new PikPakApi.PFile();
            p.id = PREFIX + f.getAbsolutePath();
            p.name = "⬇ " + f.getName();
            p.size = f.length();
            p.kind = "drive#file";
            p.webContentLink = Uri.fromFile(f).toString();
            out.add(p);
        }
        return out;
    }

    /** Put downloaded subtitles first in the movie's subtitle list (no duplicates). */
    public static void attach(Context c, Library.Entry e) {
        if (e == null || e.key == null || e.key.isEmpty()) return;
        List<PikPakApi.PFile> local = list(c, e.key);
        List<PikPakApi.PFile> rest = new ArrayList<>();
        for (PikPakApi.PFile s : e.subs) if (!isLocal(s)) rest.add(s);
        e.subs.clear();
        e.subs.addAll(local);
        e.subs.addAll(rest);
    }

    public static PikPakApi.PFile save(Context c, String movieKey, String fileName, byte[] data) throws IOException {
        String name = fileName == null || fileName.trim().isEmpty() ? "subtitle.srt" : fileName.trim();
        name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        String low = name.toLowerCase(Locale.ROOT);
        if (!low.matches(".*\\.(srt|ass|ssa|vtt)$")) {
            String head = new String(data, 0, Math.min(data.length, 200), StandardCharsets.UTF_8);
            name = name.replaceAll("\\.[A-Za-z0-9]{1,5}$", "")
                    + (head.contains("[Script Info]") ? ".ass" : head.startsWith("WEBVTT") ? ".vtt" : ".srt");
        }
        File f = new File(dir(c, movieKey), name);
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(data); }
        for (PikPakApi.PFile p : list(c, movieKey)) if (p.id.equals(PREFIX + f.getAbsolutePath())) return p;
        throw new IOException("Không lưu được phụ đề");
    }

    public static void deleteAll(Context c, String movieKey) {
        File[] fs = dir(c, movieKey).listFiles();
        if (fs != null) for (File f : fs) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }
}
