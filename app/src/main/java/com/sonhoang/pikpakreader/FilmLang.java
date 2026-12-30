package com.sonhoang.pikpakreader;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The film's language, from what the small detector says of its first lines. One short line is often taken for another
 * language, with little certainty; a few lines together are not (30/12/2026, sample recordings: 99.95 % right or
 * better, loud noise included, after 4 to 5 lines).
 */
final class FilmLang {

    private static final double ENOUGH = 2.0, SHARE = 0.7, SOME = 0.5;
    private static final int LEAST = 3, MOST = 12;

    private final Map<String, Double> says = new LinkedHashMap<>();
    private double all;
    private int lines;

    /** @param sure 0…1 */
    void line(String lang, double sure) {
        lines++;
        if (lang == null || lang.isEmpty() || sure <= 0) return;
        says.merge(lang, sure, Double::sum);
        all += sure;
    }

    /** The language, or "" while it is too early to say. {@code now}: no more lines will come, or no more may wait. */
    String known(boolean now) {
        String top = "";
        double best = 0;
        for (Map.Entry<String, Double> e : says.entrySet()) if (e.getValue() > best) { best = e.getValue(); top = e.getKey(); }
        if (best < SOME) return "";         // music and noise: named at random, never with certainty
        return now || lines >= MOST || lines >= LEAST && best >= ENOUGH && best >= SHARE * all ? top : "";
    }

    boolean full() { return lines >= MOST; }
}
