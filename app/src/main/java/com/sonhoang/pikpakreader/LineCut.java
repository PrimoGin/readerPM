package com.sonhoang.pikpakreader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What was heard as one stretch, cut into subtitle lines. A listener that writes few marks (Haas-ja) gave Japanese
 * lines cut in the middle of a word and lines that stood for 16 s (Sơn's film, 31/12/2026). So Japanese is cut where
 * a phrase ends, shorter when it is said slowly, and each line gets the time its share of the voice takes, without
 * the silences between. Tested by tools/tests/linecut.
 */
final class LineCut {

    private static final int MOST = 24, LEAST = 8;
    /** A line should not stand longer than this while someone talks. */
    private static final int SLOW_MS = 6000;
    private static final String MARKS = "。！？!?.,，、;；";
    /** Ends of a phrase written in hiragana only. */
    private static final String[] ENDS = {"です", "ます", "ました", "ません", "でした", "ですね", "ますね", "ですよ", "けど", "から", "ので",
            "のに", "って", "とか", "たり", "ても", "じゃん", "だよね", "ですか", "ますか"};
    /** What goes on with the word before it. */
    private static final String GOES_ON = "ねよかがしもんのとたてなみくさはをにでけばりるれっゃゅょぁぃぅぇぉー";
    /** Never at the start of a line. */
    private static final String NOT_FIRST = "ゃゅょぁぃぅぇぉっんーャュョァィゥェォッンをがはに」』）)…・々";

    private LineCut() { }

    private static boolean hira(char c) { return c >= 0x3041 && c <= 0x3096; }
    private static boolean kata(char c) { return c >= 0x30A1 && c <= 0x30FE; }
    private static boolean han(char c) { return c >= 0x3400 && c <= 0x9FFF || c == '々' || c >= 0xF900 && c <= 0xFAFF; }
    private static boolean hangul(char c) { return c >= 0xAC00 && c <= 0xD7A3; }
    private static boolean mark(char c) { return MARKS.indexOf(c) >= 0; }

    /** @param ms how long there is a voice in it; 0 when not known */
    static List<String> split(String t, long ms) {
        boolean cjk = false;
        for (int i = 0; i < t.length() && !cjk; i++) cjk = hira(t.charAt(i)) || kata(t.charAt(i)) || han(t.charAt(i)) || hangul(t.charAt(i));
        return cjk ? asian(t, ms) : words(t);
    }

    /** Writing with spaces: at a mark, or at a space once the line is long. */
    private static List<String> words(String t) {
        List<String> out = new ArrayList<>();
        int max = 46, min = 16;
        if (t.length() <= max) { out.add(t); return out; }
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            cur.append(ch);
            if (ch == ' ' && (cur.length() >= max || cur.length() > min && afterMark(cur))) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            }
        }
        String rest = cur.toString().trim();
        if (!rest.isEmpty()) {
            if (!out.isEmpty() && rest.length() < min / 2) out.add((out.remove(out.size() - 1) + " " + rest).trim());
            else out.add(rest);
        }
        return out;
    }

    /** The words up to this space end with a mark, a closing quote behind it or not: "1,000", "nữa..." stay whole. */
    private static boolean afterMark(CharSequence s) {
        int i = s.length() - 2;
        while (i > 0 && "\"'”’»)]".indexOf(s.charAt(i)) >= 0) i--;
        return i >= 0 && mark(s.charAt(i));
    }

    /** The point or comma at {@code i} is inside a number: "1,000", "3.5". */
    private static boolean inNumber(String s, int i) {
        return i > 0 && i + 1 < s.length() && ".,，".indexOf(s.charAt(i)) >= 0
                && Character.isDigit(s.charAt(i - 1)) && Character.isDigit(s.charAt(i + 1));
    }

    private static List<String> asian(String t, long ms) {
        List<String> out = new ArrayList<>();
        int most = MOST;
        if (ms > SLOW_MS) most = (int) Math.max(LEAST, Math.min(MOST, (long) t.length() * SLOW_MS / ms));
        if (t.length() <= most) { out.add(t); return out; }
        int from = 0;
        for (int i = 0; i < t.length(); i++) {
            boolean last = i == t.length() - 1;
            // several marks in a row stay together
            if (!last && !(mark(t.charAt(i)) && i + 1 - from >= Math.min(LEAST, most) && !mark(t.charAt(i + 1)) && !inNumber(t, i))) continue;
            String run = t.substring(from, i + 1).trim();
            from = i + 1;
            if (run.isEmpty()) continue;
            if (last && !out.isEmpty() && run.length() < LEAST / 2) out.add(out.remove(out.size() - 1) + run);
            else phrases(run, most, out);
        }
        return out;
    }

    /** A run without a useful mark: cut where a phrase ends, into about equal lines. */
    private static void phrases(String s, int most, List<String> out) {
        while (s.length() > most + most / 4) {
            int n = (s.length() + most - 1) / most, want = s.length() / n, best = -1;
            double top = -1e9;
            for (int i = 4; i <= Math.min(s.length() - 4, most + most / 4); i++) {
                double v = score(s, i) - 1.2 * Math.abs(i - want);
                if (v > top) { top = v; best = i; }
            }
            if (best < 0) break;
            out.add(s.substring(0, best).trim());
            s = s.substring(best).trim();
        }
        if (!s.isEmpty()) out.add(s);
    }

    /** How good a place before character {@code i} is for a cut. */
    private static int score(String s, int i) {
        char a = s.charAt(i - 1), b = s.charAt(i);
        if (mark(b) || b == ' ' || NOT_FIRST.indexOf(b) >= 0) return -100;
        if (inNumber(s, i - 1)) return -100;
        if (mark(a)) return 30;
        if (a == ' ') return 25;
        boolean word = Character.isLetterOrDigit(a) && Character.isLetterOrDigit(b);
        if (word && (a < 0x3000 && b < 0x3000 || kata(a) && kata(b) || hangul(a) && hangul(b))) return -60;
        if (hira(a) && !hira(b)) {
            if (a == 'お' || a == 'ご') return -30;         // お嬢様
            return "はがをにでともねよかのへてらばどしり".indexOf(a) >= 0 ? 15 : 10;
        }
        if (hira(a) && GOES_ON.indexOf(b) < 0) for (String e : ENDS) if (s.startsWith(e, i - e.length())) return 18;
        if (a < 0x3000 && Character.isDigit(a) && han(b)) return -40;      // 2人
        return -20;
    }

    // ------------------------------------------------------------------ when each line is said

    /** Where in a stretch of sound there is a voice: how many of the 20 ms steps up to each one have it. */
    static final class Voice {
        final int[] sum;
        Voice(int[] sum) { this.sum = sum; }
        long ms() { return sum[sum.length - 1] * 20L; }
        /** The step where {@code part} (0..1) of the voice is over. */
        long until(double part) {
            int want = (int) Math.round(part * sum[sum.length - 1]), i = 0;
            while (i < sum.length - 1 && sum[i] < want) i++;
            return i * 20L;
        }
        /** The step where the voice goes on after {@code part} of it. */
        long after(double part) {
            int have = (int) Math.round(part * sum[sum.length - 1]), i = 0;
            while (i < sum.length - 1 && sum[i + 1] <= have) i++;
            return i * 20L;
        }
    }

    /** @param x sound at 16 kHz; the line is {@code said} samples from {@code from} on. Null: nothing to tell from. */
    static Voice voice(float[] x, int from, int said) {
        final int hop = 320;
        from = Math.max(0, Math.min(from, x.length));
        int n = Math.min(said, x.length - from) / hop;
        if (n < 50) return null;
        float[] loud = new float[n];
        for (int i = 0; i < n; i++) {
            double e = 0;
            for (int j = from + i * hop, z = j + hop; j < z; j++) e += x[j] * x[j];
            loud[i] = (float) Math.sqrt(e / hop);
        }
        float[] order = loud.clone();
        Arrays.sort(order);
        float low = order[n / 10], high = order[n * 95 / 100];
        if (high <= 1e-5f) return null;
        float line = low + 0.12f * (high - low);
        boolean[] on = new boolean[n];
        for (int i = 0; i < n; i++) on[i] = loud[i] > line;
        // the short stops inside words and between them belong to the voice
        for (int i = 0, end = -1; i < n; i++) {
            if (!(loud[i] > line)) continue;
            if (end >= 0 && i - end <= 20) for (int j = end + 1; j < i; j++) on[j] = true;
            end = i;
        }
        int[] sum = new int[n + 1];
        for (int i = 0; i < n; i++) sum[i + 1] = sum[i] + (on[i] ? 1 : 0);
        return sum[n] < 10 ? null : new Voice(sum);
    }

    /** Start and end of each line between {@code s} and {@code e}; {@code v} null: shared out by letters alone. */
    static long[][] times(List<String> parts, long s, long e, Voice v) {
        int n = parts.size(), total = 0;
        for (String p : parts) total += p.length();
        total = Math.max(1, total);
        long[][] out = new long[n][2];
        long at = s;
        int gone = 0;
        for (int i = 0; i < n; i++) {
            double a = gone / (double) total;
            gone += parts.get(i).length();
            double b = gone / (double) total;
            if (v == null) {
                out[i][0] = at;
                out[i][1] = at = i == n - 1 ? e : at + (e - s) * parts.get(i).length() / total;
            } else {
                out[i][0] = i == 0 ? s : Math.min(e, s + v.after(a));
                out[i][1] = i == n - 1 ? e : Math.min(e, s + v.until(b) + 300);
            }
        }
        for (int i = 0; i < n; i++) {
            if (i > 0) out[i][0] = Math.max(out[i][0], out[i - 1][0] + 1);
            out[i][1] = Math.max(out[i][1], out[i][0] + 1);
        }
        for (int i = 0; i + 1 < n; i++) out[i][1] = Math.min(out[i][1], out[i + 1][0]);
        return out;
    }
}
