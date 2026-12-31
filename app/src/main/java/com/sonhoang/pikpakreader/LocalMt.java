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

    /** Sơn 20/12: Groq can be the translator itself, not only Gemini's stand-in. "gemini", "groq" or "local". */
    static String engine(Context c) { return sp(c).getString("mt_engine", "gemini"); }

    static void setEngine(Context c, String e) { sp(c).edit().putString("mt_engine", e).apply(); }

    static boolean groqChosen(Context c) { return "groq".equals(engine(c)); }

    /** The online translator in use, for the menus. */
    static String cloudName(Context c) { return groqChosen(c) ? "Groq" : "Gemini"; }

    static String speedText() {
        double s = secPerLine;
        return s <= 0 ? "đang mở mô hình" : String.format(java.util.Locale.ROOT, "khoảng %.1f giây mỗi câu", s);
    }

    // ------------------------------------------------------------------ translating

    /**
     * Translates {@code lines} into {@code target} ("vi" or "en"). {@code spoken} holds each line's language as the
     * speech model heard it ("zh", "en", …; may be empty). {@code context} holds the lines just before (original and
     * translation): the last few go with the first try as Tencent's "background information", so the same people
     * keep the same words for "I" and "you" from line to line. Blocks; runs on the caller's thread.
     *
     * Asks the way Tencent's Hy-MT3 guide says: in Chinese (with Chinese language names) when the line is Chinese,
     * in English otherwise; several lines at once with the guide's "keep the delimiters" prompt. A translated line
     * that still has Chinese/Japanese/Korean script, or is the source line copied back, is translated again on its
     * own with the surest words (no random sampling, no background); when it is still wrong it is left empty, so
     * the subtitle shows the spoken line and it is not tried again.
     */
    static String[] translate(Context c, List<Gemini.Item> context, List<String> lines, List<String> spoken,
                              String target, List<NameList.Name> names, BooleanSupplier stop) throws IOException {
        synchronized (LOCK) {
            stopped = false;
            long h = open(c);
            lastUse = System.currentTimeMillis();
            long t0 = System.currentTimeMillis();
            int n = lines.size();
            String[] out = new String[n];
            // lines asked in Chinese and lines asked in English go in separate calls
            for (int pass = 0; pass < 2; pass++) {
                List<Integer> idx = new ArrayList<>();
                for (int i = 0; i < n; i++)
                    if (isChinese(lines.get(i), i < spoken.size() ? spoken.get(i) : "") == (pass == 0)) idx.add(i);
                if (idx.isEmpty()) continue;
                boolean zh = pass == 0;
                String bg = background(context, zh);
                if (idx.size() > 1) {
                    StringBuilder src = new StringBuilder();
                    for (int i : idx) src.append(src.length() == 0 ? "" : "\n" + SEP + "\n").append(oneLine(lines.get(i)));
                    String r = run(h, NameList.terms(names, src.toString(), zh) + prompt(src.toString(), target, zh, true, bg), 64 + src.length() * 2, 0.7f);
                    checkStop(stop);
                    if (r != null) {
                        String[] rows = r.split(java.util.regex.Pattern.quote(SEP), -1);
                        if (rows.length == idx.size())
                            for (int k = 0; k < rows.length; k++) out[idx.get(k)] = clean(rows[k].replace('\n', ' '));
                    }
                } else if (!bg.isEmpty()) {
                    // one line, with the lines before it
                    int i = idx.get(0);
                    String src = oneLine(lines.get(i));
                    String r = run(h, NameList.terms(names, src, zh) + prompt(src, target, zh, false, bg), 32 + src.length() * 3, 0f);
                    checkStop(stop);
                    if (r != null) out[i] = clean(r.replace('\n', ' '));
                }
                for (int i : idx) {
                    String src = oneLine(lines.get(i));
                    if (out[i] != null && !bad(src, out[i])) continue;
                    checkStop(stop);
                    // on its own, with the surest words
                    String r = run(h, NameList.terms(names, src, zh) + prompt(src, target, zh, false, ""), 32 + src.length() * 3, 0f);
                    checkStop(stop);
                    if (r == null) {
                        // the model still answers a plain line: this one is too much for it, and would be for ever
                        boolean works = run(h, prompt("Hello, how are you?", target, false, false, ""), 32, 0f) != null;
                        checkStop(stop);
                        if (!works) throw new IOException("Hy-MT3 không dịch được câu này");
                        out[i] = "";
                        continue;
                    }
                    String t = clean(r.replace('\n', ' '));
                    out[i] = bad(src, t) ? "" : t;
                }
            }
            checkStop(stop);
            double per = (System.currentTimeMillis() - t0) / 1000.0 / Math.max(1, n);
            secPerLine = secPerLine <= 0 ? per : secPerLine * 0.7 + per * 0.3;
            lastUse = System.currentTimeMillis();
            return out;
        }
    }

    private static final String SEP = "|||";

    private static void checkStop(BooleanSupplier stop) throws IOException {
        if (stopped || stop.getAsBoolean()) throw new IOException("Đã dừng");
    }

    /** How many lines before go with a call as background. */
    private static final int BACKGROUND = 3;

    /**
     * The last few lines before, each original and translation, for Tencent's "background information" prompt;
     * "" when there are none. Only the source text and the translation the user already saw: nothing else.
     */
    private static String background(List<Gemini.Item> context, boolean zh) {
        if (context == null || context.isEmpty()) return "";
        StringBuilder b = new StringBuilder(zh ? "前面的台词（原文 → 译文）：" : "The lines just before (original → translation):");
        int from = Math.max(0, context.size() - BACKGROUND);
        int n = 0;
        for (int i = from; i < context.size(); i++) {
            Gemini.Item it = context.get(i);
            if (it.done == null || it.done.isEmpty()) continue;
            b.append('\n').append(oneLine(it.text)).append(" → ").append(oneLine(it.done));
            n++;
        }
        return n == 0 ? "" : b.toString();
    }

    /**
     * The prompts from Tencent's Hy-MT3 guide: default, "keep the delimiters" for several lines, and with
     * {@code bg} the guide's "background information" form (joined with the delimiters rule for several lines).
     */
    private static String prompt(String src, String target, boolean zh, boolean several, String bg) {
        boolean en = "en".equals(target);
        boolean withBg = bg != null && !bg.isEmpty();
        if (zh) {
            String lang = en ? "英语" : "越南语";
            String keep = "\n你必须在译文中保留等量的分隔符，绝对不可遗漏、转义或翻译该符号，并注意分隔符的位置。";
            if (withBg)
                return "【背景信息】\n" + bg + "\n\n请结合背景信息将以下文本" + (several ? "准确" : "") + "翻译为" + lang + "。"
                        + (several ? keep : "注意只需要输出翻译后的结果，不要额外解释。") + "\n\n【待翻译文本】\n" + src;
            return several
                    ? "请将以下文本准确翻译为" + lang + "。" + keep + "\n\n" + src
                    : "将以下文本翻译为" + lang + "，注意只需要输出翻译后的结果，不要额外解释：\n\n" + src;
        }
        String lang = en ? "English" : "Vietnamese";
        String keep = "\nYou must retain the exact same number of delimiters in the translation. Strictly do not omit, "
                + "escape, or translate these symbols, and pay close attention to their placement.";
        if (withBg)
            return "[Background Information]\n" + bg + "\n\nPlease " + (several ? "accurately " : "") + "translate the "
                    + "following text into " + lang + ", taking the provided background information into consideration."
                    + (several ? keep : " Only output the translated result without any additional explanation.")
                    + "\n\n[Source Text]\n" + src;
        return several
                ? "Please accurately translate the following text into " + lang + "." + keep + "\n\n" + src
                : "Translate the following text into " + lang + ". Note that you should only output the translated "
                    + "result without any additional explanation:\n\n" + src;
    }

    /** Chinese as the speech model heard it, or Chinese characters with no Japanese kana. */
    static boolean isChinese(String text, String spoken) {
        String sp = spoken == null ? "" : spoken.toLowerCase(java.util.Locale.ROOT);
        if (sp.equals("zh") || sp.equals("yue")) return true;
        if (!sp.isEmpty()) return false;
        boolean han = false;
        for (int i = 0; i < text.length(); i++) {
            Character.UnicodeScript u = Character.UnicodeScript.of(text.charAt(i));
            if (u == Character.UnicodeScript.HIRAGANA || u == Character.UnicodeScript.KATAKANA) return false;
            if (u == Character.UnicodeScript.HAN) han = true;
        }
        return han;
    }

    /**
     * A translation into Vietnamese or English that is plainly wrong: empty, still in Chinese/Japanese/Korean
     * script, or the source line copied back (lines of three words or more, so a name or "OK" can stay).
     */
    static boolean bad(String src, String tr) {
        if (tr == null || tr.trim().isEmpty()) return true;
        for (int i = 0; i < tr.length(); i++) {
            Character.UnicodeScript u = Character.UnicodeScript.of(tr.charAt(i));
            if (u == Character.UnicodeScript.HAN || u == Character.UnicodeScript.HIRAGANA
                    || u == Character.UnicodeScript.KATAKANA || u == Character.UnicodeScript.HANGUL) return true;
        }
        String a = letters(src), b = letters(tr);
        return !a.isEmpty() && a.equals(b) && src.trim().split("\\s+").length >= 3;
    }

    private static String letters(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) b.append(Character.toLowerCase(s.charAt(i)));
        return b.toString();
    }

    /** One generation with the model's own chat format; temp 0.7 with Tencent's other settings, or 0 = surest. */
    private static String run(long h, String user, int maxTokens, float temp) {
        String prompt = "<｜hy_begin▁of▁sentence｜><｜hy_User｜>" + user + "<｜hy_Assistant｜>";
        busyHandle = h;
        try {
            byte[] r = nGenerate(h, prompt.getBytes(StandardCharsets.UTF_8), Math.min(1500, maxTokens),
                    temp, 20, 0.6f, 1.05f, (int) (System.nanoTime() & 0x7fffffff));
            return r == null ? null : new String(r, StandardCharsets.UTF_8).trim();
        } finally {
            busyHandle = 0;
        }
    }

    private static String oneLine(String s) { return s == null ? "" : s.replace('\n', ' ').replace('\r', ' ').replace(SEP, " ").trim(); }

    /** Drops what a model sometimes puts around a row: quotes, the model's own end marks. */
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
        CrashLog.mark(c, "mở bộ dịch Hy-MT3 (" + (f.length() >> 20) + " MB, " + threads + " luồng)");
        try {
            h = nInit(f.getAbsolutePath(), 3072, threads);
        } catch (Throwable e) {
            throw new Fatal("không mở được Hy-MT3: " + e.getMessage());
        } finally {
            CrashLog.done(c);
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
