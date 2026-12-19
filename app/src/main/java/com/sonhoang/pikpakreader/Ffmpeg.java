package com.sonhoang.pikpakreader;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The small ffmpeg built from Mister Download Manager's recipe (branch ffmpeg-build, release
 * "ffmpeg"; LGPL 3, licences in assets/licenses/ffmpeg). It ships as lib/arm64-v8a/libffmpeg.so,
 * a program that runs from the app's native library folder (legacy packaging extracts it there).
 * When an APK was built without it, {@link #available} is false and the download manager joins
 * with MediaMuxer as before.
 */
final class Ffmpeg {
    private Ffmpeg() { }

    /** Thrown when ffmpeg ends with an error: the last lines it printed. */
    static final class Failed extends Exception {
        Failed(String m) { super(m); }
    }

    interface Progress {
        /** Called a few times a second: microseconds written, length of the input (0 unknown), bytes written. */
        void at(long us, long totalUs, long bytes) throws Exception;
    }

    interface Stop {
        /** true: end ffmpeg now (it closes the output cleanly on SIGTERM). */
        boolean now();
    }

    static File bin(Context c) {
        return new File(c.getApplicationInfo().nativeLibraryDir, "libffmpeg.so");
    }

    static boolean available(Context c) {
        File f = bin(c);
        return f.isFile() && f.length() > 0;
    }

    private static volatile String version;

    /** "9.1", or "" when there is no ffmpeg in this APK. */
    static String version(Context c) {
        if (!available(c)) return "";
        if (version != null) return version;
        try {
            Process p = start(c, Arrays.asList("-version"));
            String first;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                first = r.readLine();
                while (r.readLine() != null) { /* drain */ }
            }
            p.waitFor();
            Matcher m = Pattern.compile("ffmpeg version (\\S+)").matcher(first == null ? "" : first);
            version = m.find() ? m.group(1) : "?";
        } catch (Exception e) {
            version = "?";
        }
        return version;
    }

    /**
     * Runs ffmpeg with these arguments (after -hide_banner -nostdin -y). Returns normally when it
     * ended well or was stopped by {@code stop}; throws {@link Failed} with its last lines otherwise.
     */
    static void run(Context c, List<String> args, Progress progress, Stop stop) throws Exception {
        List<String> all = new ArrayList<>(Arrays.asList("-hide_banner", "-nostdin", "-y", "-nostats",
                "-progress", "pipe:1", "-stats_period", "0.5"));
        all.addAll(args);
        Process p = start(c, all);
        StringBuilder tail = new StringBuilder();
        long[] total = {0};
        Thread err = new Thread(() -> {
            Pattern dur = Pattern.compile("Duration: (\\d+):(\\d\\d):(\\d\\d)\\.(\\d\\d)");
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (total[0] == 0) {
                        Matcher m = dur.matcher(line);
                        if (m.find()) {
                            total[0] = ((Long.parseLong(m.group(1)) * 60 + Long.parseLong(m.group(2))) * 60
                                    + Long.parseLong(m.group(3))) * 1_000_000L + Long.parseLong(m.group(4)) * 10_000L;
                        }
                    }
                    synchronized (tail) {
                        tail.append(line).append('\n');
                        if (tail.length() > 4000) tail.delete(0, tail.length() - 3000);
                    }
                }
            } catch (Exception ignored) { }
        }, "ffmpeg-err");
        err.start();
        boolean[] stopped = {false};
        Thread watch = new Thread(() -> {
            try {
                while (p.isAlive()) {
                    if (stop != null && stop.now()) {
                        stopped[0] = true;
                        p.destroy();   // SIGTERM: ffmpeg finishes the file it writes
                        return;
                    }
                    Thread.sleep(300);
                }
            } catch (InterruptedException ignored) { }
        }, "ffmpeg-stop");
        watch.start();
        Exception fromProgress = null;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            long us = 0, bytes = 0;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("out_time_us=")) us = num(line.substring(12));
                else if (line.startsWith("total_size=")) bytes = num(line.substring(11));
                else if (line.startsWith("progress=") && progress != null && fromProgress == null) {
                    try {
                        progress.at(Math.max(0, us), total[0], Math.max(0, bytes));
                    } catch (Exception e) {
                        fromProgress = e;   // e.g. cancelled: end ffmpeg, then rethrow
                        p.destroy();
                    }
                }
            }
        }
        int code = p.waitFor();
        watch.interrupt();
        err.join(2000);
        if (fromProgress != null) throw fromProgress;
        if (code != 0 && !stopped[0]) {
            String t;
            synchronized (tail) { t = tail.toString().trim(); }
            String[] lines = t.split("\n");
            StringBuilder last = new StringBuilder();
            for (int i = Math.max(0, lines.length - 3); i < lines.length; i++) last.append(lines[i]).append('\n');
            throw new Failed("ffmpeg lỗi (" + code + "): " + last.toString().trim());
        }
    }

    /**
     * What ffmpeg says about a file (its "Input #0 … Stream #0:…" lines), without writing anything: ffmpeg
     * ends with "no output" there, which is expected. Gives up after {@code timeoutMs}.
     */
    static String probe(Context c, String input, long timeoutMs) throws Exception {
        Process p = start(c, Arrays.asList("-hide_banner", "-nostdin", "-i", input));
        StringBuilder out = new StringBuilder();
        Thread err = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    synchronized (out) { if (out.length() < 200_000) out.append(line).append('\n'); }
                }
            } catch (Exception ignored) { }
        }, "ffmpeg-probe");
        err.start();
        try (InputStream in = p.getInputStream()) { while (in.read() >= 0) { /* drain */ } }
        if (!p.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)) p.destroyForcibly();
        err.join(2000);
        synchronized (out) { return out.toString(); }
    }

    private static long num(String s) {
        try { return Long.parseLong(s.trim()); } catch (Exception e) { return 0; }
    }

    /** ffmpeg with these arguments, its output read by the caller (the AI subtitles read a web film's sound through it). */
    static Process pipe(Context c, List<String> args) throws Exception { return start(c, args); }

    private static Process start(Context c, List<String> args) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add(bin(c).getAbsolutePath());
        cmd.addAll(args);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        Map<String, String> env = pb.environment();
        String libs = c.getApplicationInfo().nativeLibraryDir;
        String old = env.get("LD_LIBRARY_PATH");
        env.put("LD_LIBRARY_PATH", old == null || old.isEmpty() ? libs : libs + ":" + old);
        env.put("TMPDIR", c.getCacheDir().getAbsolutePath());
        env.put("HOME", c.getFilesDir().getAbsolutePath());
        File certs = certs(c);
        if (certs != null) env.put("SSL_CERT_FILE", certs.getAbsolutePath());
        pb.directory(c.getCacheDir());
        return pb.start();
    }

    /**
     * ffmpeg's OpenSSL cannot read Android's own certificate folder (other file names), so the
     * phone's trusted certificates, the user's own included, are written to one PEM file once a day.
     */
    private static synchronized File certs(Context c) {
        File f = new File(c.getFilesDir(), "ffmpeg/cacerts.pem");
        if (f.isFile() && System.currentTimeMillis() - f.lastModified() < 24L * 3600_000) return f;
        try {
            KeyStore ks = KeyStore.getInstance("AndroidCAStore");
            ks.load(null, null);
            File dir = f.getParentFile();
            //noinspection ResultOfMethodCallIgnored
            if (dir != null) dir.mkdirs();
            File tmp = new File(f.getPath() + ".tmp");
            try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.US_ASCII)) {
                Enumeration<String> names = ks.aliases();
                while (names.hasMoreElements()) {
                    Certificate cert = ks.getCertificate(names.nextElement());
                    if (cert == null) continue;
                    String b64 = android.util.Base64.encodeToString(cert.getEncoded(), android.util.Base64.NO_WRAP);
                    w.write("-----BEGIN CERTIFICATE-----\n");
                    for (int i = 0; i < b64.length(); i += 64) {
                        w.write(b64, i, Math.min(64, b64.length() - i));
                        w.write('\n');
                    }
                    w.write("-----END CERTIFICATE-----\n");
                }
            }
            if (!tmp.renameTo(f)) return f.isFile() ? f : null;
            return f;
        } catch (Exception e) {
            android.util.Log.w("Ffmpeg", "certificates", e);
            return f.isFile() ? f : null;
        }
    }

    // ------------------------------------------------------------------ common jobs

    /** The output format ffmpeg should write for a file name. */
    static String formatFor(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith(".webm")) return "webm";
        if (n.endsWith(".mkv")) return "matroska";
        if (n.endsWith(".m4a")) return "ipod";
        if (n.endsWith(".mp3")) return "mp3";
        if (n.endsWith(".opus")) return "opus";
        if (n.endsWith(".flac")) return "flac";
        if (n.endsWith(".ts")) return "mpegts";
        return "mp4";
    }

    /**
     * Joins a picture file and a sound file (or rewraps one file) without re-encoding: the first
     * input's video and every input's sound.
     */
    static List<String> joinArgs(List<File> in, File out, String format) {
        List<String> a = new ArrayList<>();
        for (File f : in) { a.add("-i"); a.add(f.getAbsolutePath()); }
        a.addAll(Arrays.asList("-map", "0:v?"));
        for (int i = 0; i < in.size(); i++) { a.add("-map"); a.add(i + ":a?"); }
        a.addAll(Arrays.asList("-c", "copy", "-dn", "-sn", "-ignore_unknown"));
        if ("mp4".equals(format) || "ipod".equals(format)) a.addAll(Arrays.asList("-movflags", "+faststart"));
        a.addAll(Arrays.asList("-f", format, out.getAbsolutePath()));
        return a;
    }

    /** The sound of a file, re-encoded: "mp3" (LAME VBR ~190 kbps), "opus" (160 kbps) or "flac". */
    static List<String> audioArgs(File in, File out, String to) {
        List<String> a = new ArrayList<>(Arrays.asList("-i", in.getAbsolutePath(), "-vn", "-sn", "-dn",
                "-map_metadata", "0"));
        switch (to) {
            case "mp3": a.addAll(Arrays.asList("-c:a", "libmp3lame", "-q:a", "2", "-f", "mp3")); break;
            case "opus": a.addAll(Arrays.asList("-c:a", "libopus", "-b:a", "160k", "-f", "opus")); break;
            default: a.addAll(Arrays.asList("-c:a", "flac", "-f", "flac")); break;
        }
        a.add(out.getAbsolutePath());
        return a;
    }

    /** Records a live HLS stream as it plays into a .ts file (which stays playable if cut off). */
    static List<String> recordArgs(String url, String audioUrl, String ua, String referer, String cookie, File out) {
        List<String> a = new ArrayList<>();
        input(a, url, ua, referer, cookie);
        if (audioUrl != null) input(a, audioUrl, ua, referer, cookie);
        a.addAll(Arrays.asList("-map", "0:v?", "-map", (audioUrl != null ? "1" : "0") + ":a?",
                "-c", "copy", "-dn", "-sn", "-f", "mpegts", out.getAbsolutePath()));
        return a;
    }

    /** One live HLS input with the page's user agent, referer and cookie (they go to every piece too). */
    private static void input(List<String> a, String url, String ua, String referer, String cookie) {
        if (ua != null && !ua.isEmpty()) { a.add("-user_agent"); a.add(ua); }
        StringBuilder h = new StringBuilder();
        if (referer != null && !referer.isEmpty()) h.append("Referer: ").append(referer).append("\r\n");
        if (cookie != null && !cookie.isEmpty()) h.append("Cookie: ").append(cookie).append("\r\n");
        if (h.length() > 0) { a.add("-headers"); a.add(h.toString()); }
        a.addAll(Arrays.asList("-rw_timeout", "30000000", "-live_start_index", "-1", "-i", url));
    }

    /** Text of a licence file in assets/licenses/ffmpeg, or "" if there is none. */
    static String licence(Context c, String file) {
        try (InputStream in = c.getAssets().open("licenses/ffmpeg/" + file)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    static String[] licenceFiles(Context c) {
        try {
            String[] l = c.getAssets().list("licenses/ffmpeg");
            return l == null ? new String[0] : l;
        } catch (Exception e) {
            return new String[0];
        }
    }
}
