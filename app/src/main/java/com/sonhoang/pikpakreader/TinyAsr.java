package com.sonhoang.pikpakreader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

/**
 * Telegram's TinyASR (github.com/dkaraush/tinyasr, Apache-2.0; 30/12/2026): about 40 MB and 100 MB of memory a
 * language, writes punctuation, and takes names to listen for. One model hears one language. Runs through the small
 * JNI library libreaderpm_tinyasr.so (built by CI from ci/tinyasr-jni); a build without it simply does not offer it.
 */
final class TinyAsr {

    private static boolean tried, ok;

    /** This build carries the library and the phone can open it. */
    static synchronized boolean available() {
        if (!tried) {
            tried = true;
            try {
                System.loadLibrary("readerpm_tinyasr");
                ok = nVersion() > 0;
            } catch (Throwable e) {
                ok = false;
            }
        }
        return ok;
    }

    private static native int nVersion();
    private static native long nOpen(byte[] asr, byte[] vad, int threads);
    private static native byte[] nHear(long h, byte[] lang, float[] pcm, byte[] names);
    private static native void nFree(long h);

    private long h;
    private final byte[] lang, names;

    /**
     * @param lang  the film's language ("ja", "vi", "zh"…)
     * @param names words to listen for, one a row (may be empty)
     */
    TinyAsr(String asrPath, String vadPath, String lang, String names, int threads) {
        if (!available()) throw new IllegalStateException("bản app này thiếu bộ chạy TinyASR");
        this.lang = utf8("zh".equals(lang) ? "zh-Hans" : lang);
        this.names = utf8(names == null ? "" : names);
        h = nOpen(utf8(asrPath), utf8(vadPath), threads);
    }

    /** What is said in one line of 16 kHz sound; "" when nothing. Same thread as {@link #release}. */
    String hear(float[] pcm) {
        if (h == 0) return "";
        byte[] b = nHear(h, lang, pcm, names);
        return b == null ? "" : text(new String(b, StandardCharsets.UTF_8));
    }

    void release() {
        if (h != 0) nFree(h);
        h = 0;
    }

    private static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    /** The pieces ([{"text","start","end","join"}…], one array a row) as one line of text. */
    static String text(String rows) {
        StringBuilder b = new StringBuilder();
        for (String row : rows.split("\n")) {
            if (row.isEmpty()) continue;
            try {
                JSONArray a = new JSONArray(row);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject w = a.getJSONObject(i);
                    if (b.length() > 0 && !w.optBoolean("join")) b.append(' ');
                    b.append(w.optString("text"));
                }
            } catch (Exception ignored) { }
        }
        // a sentence cut in two gets both ends: "舞い。 .看板も" -> "舞い。看板も"
        return b.toString().replaceAll("([。！？!?])\\s*\\.(?!\\.)", "$1").replaceAll("^[\\s.。、,]+(?=[\\p{L}\\p{N}])", "").trim();
    }
}
