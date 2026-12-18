package com.sonhoang.pikpakreader;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Translation on the phone with Hy-MT3 1.8B (Tencent, Apache-2.0), 4-bit GGUF run by llama.cpp through the
 * small JNI library libreaderpm_llama.so (built by CI from ci/llama-jni). The model is {@link ModelPack#HYMT}.
 *
 * Subtitle lines go a few at a time, one per row; when the reply has a different number of rows, each line
 * is translated on its own instead, so a line is never matched with another line's translation.
 */
final class LocalMt {

    private LocalMt() { }

    /** Thrown when the translator can't run at all (no library, the model won't open): don't keep trying. */
    static final class Fatal extends IOException {
        Fatal(String m) { super(m); }
    }

    private static final Object LOCK = new Object();
    private static long handle;
    private static volatile long busyHandle;
    private static volatile long lastUse;
    private static volatile boolean libTried, libOk;
    private static volatile String libError;
    private static volatile double secPerLine;
    /** Set by {@link #stop()}: the running call gives up instead of trying line by line. */
    private static volatile boolean stopped;

    private static native long nInit(String path, int nCtx, int threads);
    private static native byte[] nGenerate(long h, byte[] prompt, int maxTokens, float temp, int topK, float topP,
                                           float repeat, int seed);
    private static native void nStop(long h);
    private static native void nFree(long h);

    // ------------------------------------------------------------------ the user's choice

    private static android.content.SharedPreferences sp(Context c) {
        return c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    /** True when the user picked "Trên máy (Hy-MT3)" for translating subtitles (default: Gemini). */
    static boolean chosen(Context c) { return "local".equals(sp(c).getString("mt_engine", "gemini")); }

    static void setChosen(Context c, boolean local) {
        sp(c).edit().putString("mt_engine", local ? "local" : "gemini").apply();
    }

    static String speedText() {
        double s = secPerLine;
        return s <= 0 ? "đang mở mô hình" : String.format(java.util.Locale.ROOT, "khoảng %.1f giây mỗi câu", s);
    }

    // ------------------------------------------------------------------ translating

    /**
     * Translates {@code lines} into {@code target} ("vi" or "en"). {@code context} is not sent: the small model
     * does better on the lines alone. Blocks; runs on the caller's thread.
     */
    static String[] translate(Context c, List<Gemini.Item> context, List<String> lines, String target,
                              BooleanSupplier stop) throws IOException {
        String lang = "en".equals(target) ? "English" : "Vietnamese";
        synchronized (LOCK) {
            stopped = false;
            long h = open(c);
            lastUse = System.currentTimeMillis();
            long t0 = System.currentTimeMillis();
            String[] out = null;
            if (lines.size() > 1) {
                StringBuilder src = new StringBuilder();
                for (String l : lines) src.append(src.length() == 0 ? "" : "\n").append(oneLine(l));
                String r = run(h, src.toString(), lang, 48 + src.length() * 2);
                if (stopped || stop.getAsBoolean()) throw new IOException("Đã dừng");
                if (r != null) {
                    List<String> rows = new ArrayList<>();
                    for (String row : r.split("\n")) if (!row.trim().isEmpty()) rows.add(clean(row));
                    if (rows.size() == lines.size()) out = rows.toArray(new String[0]);
                }
            }
            if (out == null) {
                out = new String[lines.size()];
                for (int i = 0; i < lines.size(); i++) {
                    if (stopped || stop.getAsBoolean()) throw new IOException("Đã dừng");
                    String src = oneLine(lines.get(i));
                    String r = run(h, src, lang, 32 + src.length() * 3);
                    if (r == null) throw new IOException(stop.getAsBoolean() ? "Đã dừng" : "Hy-MT3 không dịch được câu này");
                    out[i] = clean(r.replace('\n', ' '));
                }
            }
            if (stop.getAsBoolean()) throw new IOException("Đã dừng");
            double per = (System.currentTimeMillis() - t0) / 1000.0 / Math.max(1, lines.size());
            secPerLine = secPerLine <= 0 ? per : secPerLine * 0.7 + per * 0.3;
            lastUse = System.currentTimeMillis();
            return out;
        }
    }

    /** One generation with the model's own chat format and the sampling Tencent recommends. */
    private static String run(long h, String src, String lang, int maxTokens) {
        String user = "Translate the following text into " + lang + ". Note that you should only output the "
                + "translated result without any additional explanation:\n\n" + src;
        String prompt = "<｜hy_begin▁of▁sentence｜><｜hy_User｜>" + user + "<｜hy_Assistant｜>";
        busyHandle = h;
        try {
            byte[] r = nGenerate(h, prompt.getBytes(StandardCharsets.UTF_8), Math.min(1500, maxTokens),
                    0.7f, 20, 0.6f, 1.05f, (int) (System.nanoTime() & 0x7fffffff));
            return r == null ? null : new String(r, StandardCharsets.UTF_8).trim();
        } finally {
            busyHandle = 0;
        }
    }

    private static String oneLine(String s) { return s == null ? "" : s.replace('\n', ' ').replace('\r', ' ').trim(); }

    /** Drops what a model sometimes puts around a row: numbering, quotes, the model's own end marks. */
    private static String clean(String s) {
        String t = s.replaceAll("<｜[^｜]*｜>", "").trim();
        if (t.length() > 1 && (t.startsWith("\"") && t.endsWith("\"") || t.startsWith("“") && t.endsWith("”")))
            t = t.substring(1, t.length() - 1).trim();
        return t;
    }

    // ------------------------------------------------------------------ the engine

    /** Opens the model once and keeps it while subtitles use it. Holds LOCK. */
    private static long open(Context c) throws IOException {
        if (handle != 0) return handle;
        loadLib();
        if (!ModelPack.HYMT.ready(c)) throw new Fatal("chưa tải Hy-MT3");
        File f = ModelPack.HYMT.file(c, "hy-mt3-1.8b-q4_k_m.gguf");
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        long h;
        try {
            h = nInit(f.getAbsolutePath(), 3072, threads);
        } catch (Throwable e) {
            throw new Fatal("không mở được Hy-MT3: " + e.getMessage());
        }
        if (h == 0) throw new Fatal("không mở được Hy-MT3 (máy thiếu bộ nhớ hoặc file hỏng)");
        handle = h;
        watchIdle();
        return h;
    }

    private static void loadLib() throws Fatal {
        if (!libTried) {
            libTried = true;
            try {
                System.loadLibrary("readerpm_llama");
                libOk = true;
            } catch (Throwable e) {
                libError = e.getMessage();
            }
        }
        if (!libOk) throw new Fatal("bản này chưa có bộ chạy Hy-MT3" + (libError != null ? " (" + libError + ")" : ""));
    }

    /** Stops the line being translated now (closing the subtitles, or deleting the model). */
    static void stop() {
        stopped = true;
        long b = busyHandle;
        if (b != 0) try { nStop(b); } catch (Throwable ignored) { }
    }

    /** Frees the model (deleting it, or idle for a while). Waits for a running line to stop. */
    static void release() {
        stop();
        synchronized (LOCK) {
            if (handle != 0) {
                try { nFree(handle); } catch (Throwable ignored) { }
                handle = 0;
            }
        }
    }

    private static Thread idle;

    /** Gives the memory back two minutes after the last translation. */
    private static void watchIdle() {
        if (idle != null) return;
        Thread t = new Thread(() -> {
            try {
                while (true) {
                    Thread.sleep(30_000);
                    if (busyHandle == 0 && System.currentTimeMillis() - lastUse > 120_000) {
                        synchronized (LOCK) {
                            if (handle != 0 && System.currentTimeMillis() - lastUse > 120_000) {
                                try { nFree(handle); } catch (Throwable ignored) { }
                                handle = 0;
                            }
                            if (handle == 0) { idle = null; return; }
                        }
                    }
                }
            } catch (InterruptedException ignored) {
                idle = null;
            }
        }, "hymt-idle");
        t.setDaemon(true);
        idle = t;
        t.start();
    }
}
