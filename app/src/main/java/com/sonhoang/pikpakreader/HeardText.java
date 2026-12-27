package com.sonhoang.pikpakreader;

/** Tells words SenseVoice made up from music or noise from words really said (rules of the iPhone app, found there 23/12/2026). */
final class HeardText {

    private HeardText() { }

    /** Made up: "The." or "I" alone; in a film held to Japanese, Chinese or Korean ({@code held}), one or two words of another writing. */
    static boolean noise(String text, String held) {
        String letters = letters(text);
        String low = letters.toLowerCase(java.util.Locale.ROOT);
        if (low.equals("the") || low.equals("i")) return true;
        boolean ja = "ja".equals(held);
        if (!ja && !"zh".equals(held) && !"ko".equals(held) && !"yue".equals(held)) return false;
        if (ja && letters.codePointCount(0, letters.length()) <= 1) return true;
        return letters.codePoints().noneMatch(c -> asian(c) || Character.isDigit(c)) && words(text) <= 2;
    }

    /** One sound held on ("ああああああ" -> "ああ"), and a word or phrase said over and over by a listener stuck in a loop (WhisperJAV's idea). */
    private static final java.util.regex.Pattern HELD = java.util.regex.Pattern.compile("([\\u3041-\\u3096\\u30A1-\\u30FA\\u554A])\\1{2,}");
    private static final java.util.regex.Pattern LONG = java.util.regex.Pattern.compile("([ー〜～])\\1+");
    private static final java.util.regex.Pattern LOOP = java.util.regex.Pattern.compile("([^\\d\\s、。，,.!?！？…・]{2,12}?[、。，,!！…・\\s]*)\\1{3,}");
    private static final java.util.regex.Pattern BEAT = java.util.regex.Pattern.compile("([\\u3041-\\u3096\\u30A1-\\u30FA\\u554A]{1,2}[っッ]?[、。，,!！…・\\s]+)\\1{2,}");

    /** The line without what a listener repeats: shorter to read, and to translate. Only for lines in Asian writing. */
    static String tidy(String text) {
        if (text == null || text.codePoints().noneMatch(HeardText::asian)) return text;
        String t = HELD.matcher(text).replaceAll("$1$1");
        t = LONG.matcher(t).replaceAll("$1");
        t = BEAT.matcher(t).replaceAll("$1$1");
        t = LOOP.matcher(t).replaceAll("$1$1");
        return t.trim();
    }

    /** One breath or moan in Japanese (or 啊 in Chinese). Words that look alike stay out: はい, いい, うん, ええ, いえ, へえ… */
    private static final java.util.regex.Pattern SOUND = java.util.regex.Pattern.compile(
            "[はひふへほ]?(?:[あぁ]{1,}|[うぅ]{1,}|[おぉ]{1,}|[ぃ]{1,}|[ぇ]{1,}|い{3,}|え{3,})[んっ]{0,3}|[んっ]{1,}|[はふひ][っ]+|[はふひ]|啊+");
    private static final java.util.Set<String> WORDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "うん", "ううん", "ほう", "ほお", "おお", "おっ", "はう", "ふん", "ひあ", "へあ"));

    /** Only breathing and moaning, no word: a line the viewer may leave out. A question ("え？", "ん？") is talk. */
    static boolean sounds(String text) {
        if (text == null || text.indexOf('?') >= 0 || text.indexOf('？') >= 0) return false;
        boolean any = false;
        for (String w : text.split("[^\\p{L}\\p{N}ー〜～]+")) {
            String k = hiragana(w.replaceAll("[ー〜～]", ""));
            if (k.isEmpty()) continue;
            if (WORDS.contains(k) || !SOUND.matcher(k).matches()) return false;
            any = true;
        }
        return any;
    }

    private static String hiragana(String t) {
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            b.append(c >= 0x30A1 && c <= 0x30F6 ? (char) (c - 0x60) : c);
        }
        return b.toString();
    }

    /** Clear enough to count as proof that the film speaks {@code lang}: short lines are often taken for another language. */
    static boolean sure(String text, String lang) {
        if (text == null || lang == null) return false;
        switch (lang) {
            case "en": return words(text) >= 3;
            case "ja": return text.trim().length() >= 3 && text.codePoints().anyMatch(c -> c >= 0x3041 && c <= 0x30FA);
            default: return letters(text).length() >= 2;
        }
    }

    private static int words(String t) {
        String s = t == null ? "" : t.trim();
        return s.isEmpty() ? 0 : s.split("\\s+").length;
    }

    private static String letters(String t) {
        StringBuilder b = new StringBuilder();
        if (t != null) t.codePoints().filter(Character::isLetterOrDigit).forEach(b::appendCodePoint);
        return b.toString();
    }

    private static boolean asian(int c) {
        return c >= 0x3000 && c <= 0x30FF || c >= 0x3400 && c <= 0x4DBF || c >= 0x4E00 && c <= 0x9FFF
                || c >= 0xAC00 && c <= 0xD7A3 || c >= 0x1100 && c <= 0x11FF || c >= 0x3130 && c <= 0x318F
                || c >= 0xF900 && c <= 0xFAFF || c >= 0xFF01 && c <= 0xFF9F;
    }
}
