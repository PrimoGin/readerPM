package com.sonhoang.pikpakreader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * The speech-recognition model for the phone's own subtitles ({@link AutoSub}): SenseVoice (Chinese, English,
 * Japanese, Korean, Cantonese; int8, 2024-07-17) and the Silero voice detector, both from sherpa-onnx.
 * Not in the APK: downloaded only when the user turns it on, from the release "asr-models" of the public repo
 * (the CI puts them there), checked by SHA-256, and kept in Android/data/…/files/asr until "Xoá".
 */
final class AsrModel {

    private AsrModel() { }

    private static final String BASE = "https://github.com/PrimoGin/readerPM-Public-APK/releases/download/asr-models/";

    /** One file: name on the release, name on the phone, size and SHA-256 of the file on the phone. */
    private static final class Part {
        final String asset, local, sha;
        final long size;
        final boolean gz;
        Part(String asset, String local, long size, String sha, boolean gz) {
            this.asset = asset; this.local = local; this.size = size; this.sha = sha; this.gz = gz;
        }
    }

    private static final Part[] PARTS = {
            new Part("silero_vad.onnx", "silero_vad.onnx", 643_854L,
                    "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6", false),
            new Part("sensevoice-tokens.txt", "tokens.txt", 315_894L,
                    "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc", false),
            new Part("sensevoice-int8-2024-07-17.onnx.gz", "model.int8.onnx", 239_233_841L,
                    "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51", true),
    };

    /** About what the download takes (the model is sent gzipped). */
    static final String DOWNLOAD_SIZE = "khoảng 160 MB";
    static final String DISK_SIZE = "khoảng 240 MB";

    interface Listener {
        /** Main thread. {@code error} set when it stopped with an error; {@code done} when everything is there. */
        void on(long got, long total, boolean done, String error);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Thread job;
    private static volatile boolean cancel;
    private static volatile long got, total;
    private static volatile String lastError;

    static File dir(Context c) { return AppDirs.keep(c, "asr"); }
    static File model(Context c) { return new File(dir(c), "model.int8.onnx"); }
    static File tokens(Context c) { return new File(dir(c), "tokens.txt"); }
    static File vad(Context c) { return new File(dir(c), "silero_vad.onnx"); }

    /** All files there, with the right sizes (checked by SHA-256 when they were downloaded). */
    static boolean ready(Context c) {
        for (Part p : PARTS) {
            File f = new File(dir(c), p.local);
            if (!f.isFile() || f.length() != p.size) return false;
        }
        return true;
    }

    static boolean downloading() { return job != null; }

    static long onDisk(Context c) {
        long n = 0;
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) n += f.length();
        return n;
    }

    /** For the settings row. */
    static String summary(Context c) {
        if (downloading()) {
            long t = total;
            return t > 0 ? "Đang tải " + (got * 100 / t) + "% (" + App.humanSize(got) + " / " + App.humanSize(t) + ")" : "Đang tải…";
        }
        if (ready(c)) return "Đã tải · " + App.humanSize(onDisk(c)) + " trên máy";
        String e = lastError;
        return (e != null ? "Lỗi lần trước: " + e + " · " : "") + "Chưa tải · tải về " + DOWNLOAD_SIZE + ", chiếm " + DISK_SIZE;
    }

    static void listen(Listener l) { if (l != null) LISTENERS.addIfAbsent(l); }
    static void unlisten(Listener l) { LISTENERS.remove(l); }

    /** Starts the download (or carries on with a stopped one). Nothing happens if it is already running. */
    static synchronized void download(Context ctx) {
        if (job != null) return;
        Context c = ctx.getApplicationContext();
        cancel = false;
        lastError = null;
        Thread t = new Thread(() -> {
            String err = null;
            try {
                fetchAll(c);
            } catch (Exception e) {
                err = cancel ? null : App.errorText(e);
            } finally {
                lastError = err;
                job = null;
                final String fe = err;
                final boolean ok = ready(c);
                MAIN.post(() -> { for (Listener l : LISTENERS) l.on(got, total, ok, fe); });
            }
        }, "asr-model-download");
        job = t;
        t.start();
    }

    static void cancel() { cancel = true; }

    /** Deletes the model (and any half-downloaded file). */
    static void delete(Context c) {
        cancel();
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    // ------------------------------------------------------------------ download

    private static void fetchAll(Context c) throws Exception {
        OkHttpClient http = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(true)
                .build();
        File d = dir(c);
        long all = 0, have = 0;
        for (Part p : PARTS) {
            all += p.gz ? 160_300_000L : p.size;      // the gzipped model is about 160 MB
            File f = new File(d, p.local);
            if (f.isFile() && f.length() == p.size) have += p.gz ? 160_300_000L : p.size;
        }
        total = all;
        got = have;
        progress();
        for (Part p : PARTS) {
            File f = new File(d, p.local);
            if (f.isFile() && f.length() == p.size) continue;
            File part = new File(d, p.asset + ".part");
            long before = got;
            fetch(http, BASE + p.asset, part, before);
            if (cancel) throw new IOException("Đã dừng");
            File tmp = new File(d, p.local + ".tmp");
            if (p.gz) {
                try (InputStream in = new GZIPInputStream(new FileInputStream(part), 1 << 16);
                     OutputStream out = new FileOutputStream(tmp)) {
                    copy(in, out);
                }
            } else {
                AppDirs.replace(part, tmp);
            }
            if (tmp.length() != p.size || !p.sha.equalsIgnoreCase(sha256(tmp))) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                throw new IOException("File " + p.local + " tải về bị hỏng, thử tải lại");
            }
            AppDirs.replace(tmp, f);
            //noinspection ResultOfMethodCallIgnored
            part.delete();
        }
    }

    /** Downloads {@code url} into {@code part}, carrying on from what is already there. */
    private static void fetch(OkHttpClient http, String url, File part, long before) throws IOException {
        for (int attempt = 0; ; attempt++) {
            long from = part.isFile() ? part.length() : 0;
            Request.Builder rb = new Request.Builder().url(url).header("User-Agent", "readerPM");
            if (from > 0) rb.header("Range", "bytes=" + from + "-");
            try (Response r = http.newCall(rb.build()).execute()) {
                if (r.code() == 416) return;                      // already complete
                if (r.code() == 404) throw new IOException("Chưa có mô hình trên máy chủ (cần dựng bản mới)");
                if (!r.isSuccessful() || r.body() == null) throw new IOException("Máy chủ trả lỗi " + r.code());
                boolean append = from > 0 && r.code() == 206;
                if (!append) from = 0;
                got = before + from;
                byte[] buf = new byte[1 << 16];
                try (InputStream in = r.body().byteStream(); OutputStream out = new FileOutputStream(part, append)) {
                    long last = 0;
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (cancel) return;
                        out.write(buf, 0, n);
                        got += n;
                        long now = System.currentTimeMillis();
                        if (now - last > 400) { last = now; progress(); }
                    }
                }
                return;
            } catch (IOException e) {
                if (cancel || attempt >= 4) throw e;
                try { Thread.sleep(2000L * (attempt + 1)); } catch (InterruptedException ie) { throw e; }
            }
        }
    }

    private static void progress() {
        final long g = got, t = total;
        MAIN.post(() -> { for (Listener l : LISTENERS) l.on(g, t, false, null); });
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (cancel) throw new IOException("Đã dừng");
            out.write(buf, 0, n);
        }
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }
}
