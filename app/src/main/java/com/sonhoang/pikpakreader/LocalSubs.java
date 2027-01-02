package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Every subtitle the app keeps (from the web, heard by the AI, translated) in one folder the user can open:
 * Download/readerPM/Phu de (Sơn 28/12: not in Android/data, which the phone's cleaner empties). A film finds its
 * files by the code in their names, by its title, or by the note kept of what a file was saved for; so a file
 * put there by hand is found too.
 */
public final class LocalSubs {

    public static final String PREFIX = "local:";
    static final String SHOWN = "Tải xuống/readerPM/Phu de";
    private static final int MOST = 12;
    /** In the name of a file saved from a film not heard or translated to its end: to take out, not to watch with. */
    static final String PART = ".dang-do.";

    private LocalSubs() { }

    // ------------------------------------------------------------------ the folder

    private static volatile File where;
    private static volatile boolean open;
    private static long triedAt;

    /** The folder; the app's own files folder only while the phone does not let it write to Download. */
    static synchronized File dir(Context c) {
        if (where != null && (open || System.currentTimeMillis() - triedAt < 10_000)) return where;
        triedAt = System.currentTimeMillis();
        File own = AppDirs.keep(c, "subs");
        File pub = new File(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "readerPM"), "Phu de");
        open = writable(pub);
        where = open ? pub : own;
        bring(c, where, own);
        return where;
    }

    /** The files are in Download, where the user sees them. */
    static boolean inDownload(Context c) { dir(c); return open; }

    private static boolean writable(File d) {
        try {
            //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
            if (!d.isDirectory()) return false;
            File t = new File(d, "thu-" + System.nanoTime() + ".srt");
            try (FileOutputStream o = new FileOutputStream(t)) { o.write('1'); }
            return t.delete();
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Files from the places used before (a folder a film in the cache, "autosub", the app's own folder) move in, once. */
    private static void bring(Context c, File to, File own) {
        File old = new File(AppDirs.base(c), "subs");
        File[] films = old.listFiles();
        if (films != null) for (File film : films) {
            File[] fs = film.isDirectory() ? film.listFiles() : null;
            if (fs == null) continue;
            String k = film.getName(), code = k.startsWith("file_") ? null : JavCode.find(k.startsWith("cat_") ? k.substring(4) : k);
            for (File f : fs) {
                String n = f.getName();
                if (code != null && !code.equals(JavCode.find(n))) n = code + " " + n;
                move(c, f, to, n, "k:" + k);
            }
            //noinspection ResultOfMethodCallIgnored
            film.delete();
        }
        File[] heard = AppDirs.keep(c, "autosub").listFiles();
        if (heard != null) for (File f : heard) if (f.getName().toLowerCase(Locale.ROOT).endsWith(".srt")) move(c, f, to, f.getName(), null);
        if (to.equals(own)) return;
        File[] mine = own.listFiles();
        if (mine != null) for (File f : mine) if (f.isFile()) move(c, f, to, f.getName(), notes(c).getString(f.getName(), null));
    }

    private static void move(Context c, File f, File to, String name, String note) {
        try {
            if (f.length() > 0) {
                File t = free(c, to, name, note);
                Files.copy(f.toPath(), t.toPath(), StandardCopyOption.REPLACE_EXISTING);
                //noinspection ResultOfMethodCallIgnored
                t.setLastModified(f.lastModified());
                SharedPreferences.Editor e = notes(c).edit().putString(AS + t.getName(), stamp(t));
                if (note != null) e.putString(t.getName(), note);
                e.apply();
            }
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        } catch (IOException | RuntimeException ignored) { }   // stays where it was: tried again next time
    }

    // ------------------------------------------------------------------ which film a file is for

    /** What each file was saved for: "k:" and the film's key in the library, or "t:" and its title. */
    private static SharedPreferences notes(Context c) {
        return c.getApplicationContext().getSharedPreferences("sub_notes", Context.MODE_PRIVATE);
    }

    private static String note(String movieKey, String title) {
        if (movieKey != null && !movieKey.isEmpty()) return "k:" + safe(movieKey);
        String t = words(base(title));
        return t.isEmpty() ? null : "t:" + t;
    }

    private static String safe(String key) { return key.replaceAll("[^A-Za-z0-9_.-]", "_"); }

    /** A film's title as the start of a file name: short enough for the phone, its code always in it. */
    static String base(String title) {
        String t = title == null ? "" : title.replaceAll("\\.[A-Za-z0-9]{2,4}$", "").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (t.isEmpty()) return "phim";
        String code = JavCode.find(t);
        if (t.codePointCount(0, t.length()) > 60) t = t.substring(0, t.offsetByCodePoints(0, 60)).trim();
        return code != null && !code.equals(JavCode.find(t)) ? code + " " + t : t;
    }

    /** Letters and digits only, one space between words. */
    static String words(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    static String codeOf(String movieKey, String title) {
        String k = movieKey == null || movieKey.startsWith("file:") ? null : JavCode.find(movieKey);
        return k != null ? k : JavCode.find(title);
    }

    /** Whether file {@code name}, saved for {@code note} (null: put there by hand), belongs to this film. */
    static boolean fits(String name, String note, String movieKey, String title) {
        if (note != null && (note.equals(note(movieKey, null)) || note.equals(note(null, title)) && !"t:phim".equals(note))) return true;
        String code = codeOf(movieKey, title), its = JavCode.find(name);
        if (code != null || its != null) return code != null && code.equals(its);
        if (note != null && note.startsWith("k:")) return false;       // another film of the library
        String t = words(base(title)), n = words(name.replaceAll("\\.[A-Za-z0-9]{2,4}$", ""));
        if (t.length() < 4 || t.equals("phim")) return false;
        // "Iron Man 2 …" is not for "Iron Man"
        return n.equals(t) || n.startsWith(t + " ") && !n.substring(t.length() + 1).matches("\\d{1,2}( .*)?");
    }

    /** {@code name}, or with a number behind it when another film's file, or one Sơn put there, has that name. */
    private static File free(Context c, File d, String name, String note) {
        File f = new File(d, name);
        if (mayWrite(c, f, note)) return f;
        int dot = name.lastIndexOf('.');
        for (int i = 2; i < 1000; i++) {
            f = new File(d, name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
            if (mayWrite(c, f, note)) return f;
        }
        return new File(d, name.substring(0, dot) + " (" + System.currentTimeMillis() + ")" + name.substring(dot));
    }

    private static boolean mayWrite(Context c, File f, String note) {
        if (!f.exists()) return true;
        String was = notes(c).getString(f.getName(), null);
        return ours(c, f) && (was == null || note == null || was.equals(note) || JavCode.find(f.getName()) != null);
    }

    /** With a "/" in front of the file's name (no name has one): the file as the app wrote it, or {@link #HAND}. */
    private static final String AS = "/", HAND = "hand";

    private static String stamp(File f) { return f.length() + ":" + f.lastModified(); }

    /** The app wrote this file and nobody changed it since: it may be written again. */
    private static boolean ours(Context c, File f) {
        String s = notes(c).getString(AS + f.getName(), null);
        if (s != null) return s.equals(stamp(f));
        // from before 31/12/2026, or before the app was installed again: a note, or a name only the app gives
        return notes(c).getString(f.getName(), null) != null || !AutoSub.subLabel(f.getName()).equals(f.getName());
    }

    private static boolean same(File f, byte[] data) {
        try { return f.length() == data.length && java.util.Arrays.equals(Files.readAllBytes(f.toPath()), data); }
        catch (IOException | RuntimeException e) { return false; }
    }

    // ------------------------------------------------------------------ files

    public static boolean isLocal(PikPakApi.PFile f) {
        return f != null && f.id != null && f.id.startsWith(PREFIX);
    }

    private static boolean isSub(String n) { return n.toLowerCase(Locale.ROOT).matches(".*\\.(srt|ass|ssa|vtt)"); }

    static boolean vietnamese(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        return l.contains("tiếng việt") || l.matches(".*[ ._-](vi|vie|viet|vietnamese|vietsub)[ ._-].*");
    }

    public static List<PikPakApi.PFile> list(Context c, String movieKey) { return list(c, movieKey, null); }

    /** The film's subtitles: Vietnamese first, then the newest. */
    static List<PikPakApi.PFile> list(Context c, String movieKey, String title) { return list(c, movieKey, title, false); }

    private static List<PikPakApi.PFile> list(Context c, String movieKey, String title, boolean parts) {
        List<PikPakApi.PFile> out = new ArrayList<>();
        File[] fs = dir(c).listFiles();
        if (fs == null) return out;
        SharedPreferences notes = notes(c);
        List<File> mine = new ArrayList<>();
        for (File f : fs)
            if (isSub(f.getName()) && (parts || !f.getName().contains(PART)) && fits(f.getName(), notes.getString(f.getName(), null), movieKey, title) && f.isFile() && f.length() > 0) mine.add(f);
        java.util.Map<File, Long> at = new java.util.HashMap<>();
        for (File f : mine) at.put(f, f.lastModified());
        mine.sort((a, b) -> vietnamese(a.getName()) != vietnamese(b.getName()) ? (vietnamese(a.getName()) ? -1 : 1) : Long.compare(at.get(b), at.get(a)));
        for (File f : mine) out.add(file(f));
        return out;
    }

    /** Every subtitle in the folder, the newest first. */
    static List<PikPakApi.PFile> all(Context c) {
        List<PikPakApi.PFile> out = new ArrayList<>();
        File[] fs = dir(c).listFiles((d, n) -> isSub(n));
        if (fs == null) return out;
        java.util.Map<File, Long> at = new java.util.HashMap<>();
        for (File f : fs) at.put(f, f.lastModified());
        java.util.Arrays.sort(fs, (a, b) -> Long.compare(at.get(b), at.get(a)));
        for (File f : fs) out.add(file(f));
        return out;
    }

    /** A file whose name says nothing, chosen for this film by hand: found again the next time. */
    static void tie(Context c, String name, String movieKey, String title) {
        String note = note(movieKey, title);
        if (note == null || JavCode.find(name) != null || notes(c).getString(name, null) != null) return;
        notes(c).edit().putString(name, note).putString(AS + name, HAND).apply();
    }

    private static PikPakApi.PFile file(File f) {
        PikPakApi.PFile p = new PikPakApi.PFile();
        p.id = PREFIX + f.getAbsolutePath();
        p.name = f.getName();
        p.size = f.length();
        p.kind = "drive#file";
        p.webContentLink = Uri.fromFile(f).toString();
        return p;
    }

    /** Put the folder's subtitles first in the movie's subtitle list (no duplicates). */
    public static void attach(Context c, Library.Entry e) {
        if (e == null || e.key == null || e.key.isEmpty()) return;
        List<PikPakApi.PFile> local = list(c, e.key, e.name());
        List<PikPakApi.PFile> rest = new ArrayList<>();
        for (PikPakApi.PFile s : e.subs) if (!isLocal(s)) rest.add(s);
        e.subs.clear();
        e.subs.addAll(local);
        e.subs.addAll(rest);
    }

    /**
     * A player opens a film: what the folder has for it goes behind the subtitles it was opened with, all to choose
     * from; the first one shows. Not when the user chose "Không dùng phụ đề" ("subsOff").
     */
    static void forPlayer(Context c, Intent i, String movieKey, String title) {
        if (i.getBooleanExtra("subsOff", false)) return;
        ArrayList<String> urls = AutoSubUi.with(i.getStringArrayListExtra("subUrls"), null), names = AutoSubUi.with(i.getStringArrayListExtra("subNames"), null);
        while (names.size() < urls.size()) names.add("Phụ đề " + (names.size() + 1));
        int n = 0;
        for (PikPakApi.PFile f : list(c, movieKey, title)) {
            if (urls.contains(f.webContentLink) || ++n > MOST) continue;
            urls.add(f.webContentLink);
            names.add(f.name);
        }
        if (!urls.isEmpty()) i.putStringArrayListExtra("subUrls", urls).putStringArrayListExtra("subNames", names);
    }

    public static PikPakApi.PFile save(Context c, String movieKey, String fileName, byte[] data) throws IOException {
        return save(c, movieKey, null, fileName, data);
    }

    /** {@code title}: the film's, for films that are not in the library ({@code movieKey} null). */
    static PikPakApi.PFile save(Context c, String movieKey, String title, String fileName, byte[] data) throws IOException {
        String name = fileName == null || fileName.trim().isEmpty() ? "subtitle.srt" : fileName.trim();
        name = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        if (!isSub(name)) {
            String head = new String(data, 0, Math.min(data.length, 200), StandardCharsets.UTF_8);
            name = name.replaceAll("\\.[A-Za-z0-9]{1,5}$", "")
                    + (head.contains("[Script Info]") ? ".ass" : head.startsWith("WEBVTT") ? ".vtt" : ".srt");
        }
        // a downloaded file may be called anything: the film's code in front, so it is found by name alone
        String code = codeOf(movieKey, title);
        if (code != null && !code.equals(JavCode.find(name))) name = code + " " + name;
        String note = note(movieKey, title);
        File f = new File(dir(c), name);
        if (!ours(c, f) && same(f, data)) {     // already there, put by hand: no second copy
            tie(c, name, movieKey, title);
            return file(f);
        }
        return write(c, name, note, data);
    }

    /** A file made from {@code src} (its translation): for the same film. Never in the place of {@code src}. */
    static File saveLike(Context c, File src, String name, byte[] data) throws IOException {
        return new File(dir(c), write(c, name, notes(c).getString(src.getName(), null), data).name);
    }

    /** The library's key of the film {@code f} was saved for, or null. */
    static String filmOf(Context c, File f) {
        String n = notes(c).getString(f.getName(), "");
        return n.startsWith("k:") ? n.substring(2) : null;
    }

    private static PikPakApi.PFile write(Context c, String name, String note, byte[] data) throws IOException {
        File f = free(c, dir(c), name, note);
        AppDirs.writeAtomic(f, data);           // a full phone leaves the old file whole
        SharedPreferences.Editor e = notes(c).edit().putString(AS + f.getName(), stamp(f));
        if (note != null) e.putString(f.getName(), note);
        e.apply();
        return file(f);
    }

    /** Another name for a file of the folder; it stays with its film. Null when that name is taken or refused. */
    static File rename(Context c, File f, String to) {
        String name = to == null ? "" : to.trim().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        int dot = f.getName().lastIndexOf('.');
        if (!isSub(name)) name += f.getName().substring(Math.max(0, dot));
        File t = new File(f.getParentFile(), name);
        if (name.startsWith(".") || t.exists() || !f.renameTo(t)) return null;
        String was = notes(c).getString(f.getName(), null);
        SharedPreferences.Editor e = notes(c).edit().remove(f.getName()).remove(AS + f.getName()).putString(AS + name, HAND);
        if (was != null) e.putString(name, was);
        e.apply();
        SubLook.renamed(c, f.getName(), name);
        return t;
    }

    static void delete(Context c, File f) {
        if (f.delete()) notes(c).edit().remove(f.getName()).remove(AS + f.getName()).apply();
    }

    static void deleteAll(Context c, String movieKey, String title) {
        SharedPreferences.Editor e = notes(c).edit();
        for (PikPakApi.PFile p : list(c, movieKey, title, true)) {
            //noinspection ResultOfMethodCallIgnored
            new File(p.id.substring(PREFIX.length())).delete();
            e.remove(p.name).remove(AS + p.name);
        }
        e.apply();
    }

    /** Everything ("Bộ nhớ đệm", ticked by the user). */
    static void clear(Context c) {
        SettingsDialog.wipe(dir(c));
        notes(c).edit().clear().apply();
    }

    static int count(Context c) {
        String[] fs = dir(c).list((d, n) -> isSub(n));
        return fs == null ? 0 : fs.length;
    }
}
