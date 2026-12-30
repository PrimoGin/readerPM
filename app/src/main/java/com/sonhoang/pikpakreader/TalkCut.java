package com.sonhoang.pikpakreader;

import java.util.ArrayList;
import java.util.List;

/**
 * TinyASR often writes one sentence of a long stretch where people talk in turns and drops the rest (Sơn's film,
 * 30/12/2026: 36 % of the characters Cohere Nano heard in lines of 8-15 s, 96 % under 4 s). So a line is also heard in
 * short pieces, cut where the sound is lowest; the pieces are kept only when they hold clearly more words, because a
 * single speaker is heard better whole. Measured in tools/tests/tinyasr/run13.py.
 */
final class TalkCut {

    private static final int RATE = 16000, HOP = 320, WIN = 960;
    /** A piece is 1.2 to 3 s. */
    private static final int LEAST = RATE * 6 / 5, MOST = RATE * 3;

    /** Words heard from {@code from} to {@code to} (samples). */
    static final class Part {
        final int from, to;
        final String text;
        Part(int from, int to, String text) { this.from = from; this.to = to; this.text = text; }
    }

    private TalkCut() { }

    /** Where each piece begins, then the end of the sound. {0, length} when it is short already. */
    static int[] cuts(float[] x) {
        List<Integer> at = new ArrayList<>();
        at.add(0);
        int p = 0;
        while (x.length - p > MOST) {
            int best = p + LEAST;
            double low = Double.MAX_VALUE;
            for (int i = p + LEAST; i < p + MOST && i + WIN <= x.length; i += HOP) {
                double e = 0;
                for (int j = i; j < i + WIN; j++) e += x[j] * x[j];
                if (e < low) { low = e; best = i + WIN / 2; }
            }
            p = best;
            at.add(p);
        }
        at.add(x.length);
        int[] out = new int[at.size()];
        for (int i = 0; i < out.length; i++) out[i] = at.get(i);
        return out;
    }

    static int letters(String t) {
        int n = 0;
        for (int i = 0; i < t.length(); i++) if (Character.isLetterOrDigit(t.charAt(i))) n++;
        return n;
    }

    /** The pieces hold clearly more than the whole line. */
    static boolean better(String whole, List<Part> parts) {
        int n = 0;
        for (Part p : parts) n += letters(p.text);
        return n > 0 && n * 100 > letters(whole) * 115;
    }

    /**
     * Pieces put together into subtitle lines of about 14 characters or 4 s. The model ends every piece with a full
     * stop, also in the middle of a sentence, so that mark says nothing here; question and exclamation marks do.
     */
    static List<Part> lines(List<Part> parts) {
        List<Part> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        int from = 0, to = 0;
        for (Part p : parts) {
            String t = p.text.trim().replaceAll("[。．.…、,，\\s]+$", "");
            if (letters(t) == 0) continue;
            if (b.length() == 0) from = p.from;
            else b.append("、");
            b.append(t);
            to = p.to;
            if (letters(b.toString()) >= 14 || to - from >= RATE * 4 || t.matches("(?s).*[？！?!]")) {
                out.add(new Part(from, to, b.toString()));
                b.setLength(0);
            }
        }
        if (b.length() > 0) out.add(new Part(from, to, b.toString()));
        return out;
    }
}
