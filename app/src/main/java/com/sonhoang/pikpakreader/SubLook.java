package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.Locale;

/**
 * How subtitles look, like the iPhone app (SubtitleStyle, SubtitleOffset): the size and height of the letters for
 * every film, how much earlier or later the words come, kept for each subtitle of each film, and whether a
 * translation shows the original under it ("Hiện cả tiếng gốc").
 */
final class SubLook {

    private SubLook() { }

    static final int SIZE_MIN = 60, SIZE_MAX = 240, LIFT_MAX = 80;
    static final long OFFSET_MOST = 600_000;
    private static final int KEEP = 200;
    /** The size of the original under a translation, as on the iPhone. */
    static final float ORIGINAL = 0.72f;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("sublook", Context.MODE_PRIVATE);
    }

    /** Size of the letters in percent (100 usual). */
    static int size(Context c) { return Math.max(SIZE_MIN, Math.min(SIZE_MAX, sp(c).getInt("size", 100))); }
    static void setSize(Context c, int v) { sp(c).edit().putInt("size", Math.max(SIZE_MIN, Math.min(SIZE_MAX, v))).apply(); }

    /** How far the words are lifted from the bottom, in percent of the screen height (0: at the bottom). */
    static int lift(Context c) { return Math.max(0, Math.min(LIFT_MAX, sp(c).getInt("lift", 0))); }
    static void setLift(Context c, int v) { sp(c).edit().putInt("lift", Math.max(0, Math.min(LIFT_MAX, v))).apply(); }

    /** A translation shows the original under it. On by default, as on the iPhone. */
    static boolean both(Context c) { return sp(c).getBoolean("both", true); }
    static void setBoth(Context c, boolean v) { sp(c).edit().putBoolean("both", v).apply(); }

    // ------------------------------------------------------------------ the letters (Sơn 28/12), for every film and both players

    static final int[] COLORS = {0xFFFFFFFF, 0xFFFFE45C, 0xFFA8E6FF, 0xFF9BF6A5, 0xFFFFB3D1, 0xFFFFB366, 0xFFD0D0D0};
    static final String[] COLOR_NAMES = {"Trắng", "Vàng", "Xanh trời", "Xanh lá", "Hồng", "Cam", "Xám"};
    /** The fonts (assets/fonts, SIL Open Font License, all with Vietnamese); "" is the phone's own. */
    static final String[] FONTS = {"", "be", "nunito", "oswald", "lora", "hand"};
    static final String[] FONT_NAMES = {"Của máy", "Be Vietnam", "Nunito (tròn)", "Oswald (hẹp)", "Lora (có chân)", "Viết tay"};

    static int color(Context c) { return sp(c).getInt("color", COLORS[0]) | 0xFF000000; }
    static void setColor(Context c, int v) { sp(c).edit().putInt("color", v).apply(); }
    /** Black behind the words, in percent. */
    static int box(Context c) { return Math.max(0, Math.min(100, sp(c).getInt("box", 0))); }
    static void setBox(Context c, int v) { sp(c).edit().putInt("box", v).apply(); }
    /** 0 none, 1 usual, 2 thick. */
    static int outline(Context c) { return Math.max(0, Math.min(2, sp(c).getInt("outline", 1))); }
    static void setOutline(Context c, int v) { sp(c).edit().putInt("outline", v).apply(); }
    /** 0 none, 1 light, 2 dark. */
    static int shadow(Context c) { return Math.max(0, Math.min(2, sp(c).getInt("shadow", 1))); }
    static void setShadow(Context c, int v) { sp(c).edit().putInt("shadow", v).apply(); }
    static boolean bold(Context c) { return sp(c).getBoolean("bold", false); }
    static void setBold(Context c, boolean v) { sp(c).edit().putBoolean("bold", v).apply(); }
    static String font(Context c) { return sp(c).getString("font", ""); }
    static void setFont(Context c, String v) { sp(c).edit().putString("font", v).apply(); }

    private static final java.util.Map<String, Typeface> FACES = new java.util.concurrent.ConcurrentHashMap<>();

    static Typeface face(Context c) { return face(c, font(c)); }

    static Typeface face(Context c, String font) {
        if (font == null || font.isEmpty()) return Typeface.DEFAULT;
        Typeface t = FACES.get(font);
        if (t == null) {
            try { t = Typeface.createFromAsset(c.getApplicationContext().getAssets(), "fonts/" + font + ".ttf"); }
            catch (RuntimeException e) { t = Typeface.DEFAULT; }
            FACES.put(font, t);
        }
        return t;
    }

    static void usualLetters(Context c) {
        sp(c).edit().remove("color").remove("box").remove("outline").remove("shadow").remove("bold").remove("font").apply();
    }

    /** The same letters for the subtitles VLC draws (its own font: libVLC takes no font of the app). */
    static void vlc(Context c, java.util.List<String> opts) {
        opts.add("--freetype-color=" + (color(c) & 0xFFFFFF));
        if (bold(c)) opts.add("--freetype-bold");
        opts.add("--freetype-background-opacity=" + Math.round(255 * box(c) / 100f));
        opts.add("--freetype-outline-thickness=" + new int[]{0, 4, 6}[outline(c)]);
        opts.add("--freetype-outline-opacity=" + (outline(c) == 0 ? 0 : 255));
        opts.add("--freetype-shadow-opacity=" + new int[]{0, 128, 255}[shadow(c)]);
    }

    static boolean usual(Context c) { return size(c) == 100 && lift(c) == 0; }

    /** Milliseconds the words of subtitle {@code key} come later (positive) or earlier (negative). */
    static long offset(Context c, String key) {
        if (key == null) return 0;
        try {
            JSONObject all = new JSONObject(sp(c).getString("offsets", "{}"));
            JSONObject o = all.optJSONObject(key);
            return o == null ? 0 : o.optLong("ms", 0);
        } catch (Exception e) {
            return 0;
        }
    }

    /** Kept with when it was set, so the oldest go first once there are many. */
    static void setOffset(Context c, String key, long ms) {
        if (key == null) return;
        ms = Math.max(-OFFSET_MOST, Math.min(OFFSET_MOST, ms));
        try {
            JSONObject all = new JSONObject(sp(c).getString("offsets", "{}"));
            if (ms == 0) all.remove(key);
            else all.put(key, new JSONObject().put("ms", ms).put("at", System.currentTimeMillis()));
            while (all.length() > KEEP) {
                String oldest = null;
                long when = Long.MAX_VALUE;
                for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                    String k = it.next();
                    long at = all.optJSONObject(k) != null ? all.optJSONObject(k).optLong("at", 0) : 0;
                    if (at < when) { when = at; oldest = k; }
                }
                if (oldest == null) break;
                all.remove(oldest);
            }
            sp(c).edit().putString("offsets", all.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** A subtitle file has another name now: its offsets go with it, in every film. */
    static void renamed(Context c, String was, String name) {
        try {
            JSONObject all = new JSONObject(sp(c).getString("offsets", "{}"));
            java.util.List<String> keys = new java.util.ArrayList<>();
            for (Iterator<String> it = all.keys(); it.hasNext(); ) {
                String k = it.next();
                if (k.endsWith(key("", "file:" + was))) keys.add(k);
            }
            if (keys.isEmpty()) return;
            for (String k : keys) all.put(k.substring(0, k.length() - was.length()) + name, all.remove(k));
            sp(c).edit().putString("offsets", all.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** "Đúng giờ gốc", "Muộn 1,5 giây". */
    static String words(long ms) {
        if (ms == 0) return "Đúng giờ gốc";
        String s = String.format(Locale.ROOT, "%.1f", Math.abs(ms) / 1000.0).replace('.', ',');
        return (ms > 0 ? "Muộn " : "Sớm ") + s + " giây";
    }

    /** Which subtitle of which film an offset belongs to. */
    static String key(String film, String subtitle) { return (film == null ? "" : film) + "|" + (subtitle == null ? "" : subtitle); }

    /**
     * Puts a line on the app's own subtitle view: the translation in medium weight with the original under it,
     * smaller, when both are shown ({@code original} null or the same: one line).
     */
    static void show(TextView tv, String text, String original) {
        if (tv == null) return;
        boolean on = text != null && !text.isEmpty();
        if (on) {
            if (original == null || original.isEmpty() || original.equals(text)) {
                tv.setText(text);
            } else {
                SpannableStringBuilder b = new SpannableStringBuilder(text);
                b.setSpan(new StyleSpan(Typeface.BOLD), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                int at = b.length();
                b.append('\n').append(original);
                b.setSpan(new RelativeSizeSpan(ORIGINAL), at + 1, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                tv.setText(b);
            }
        }
        tv.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    /** How far "Sát đáy" is from the edge of a picture {@code h} high: the same for every subtitle in both players. */
    static int foot(int h) { return Math.round(h * 0.03f); }

    /** While the player's buttons show, words that would lie under them ({@code bar} pixels) stand above; 0: back down. */
    static void raise(View v, int bar) {
        if (v == null || !(v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
        float y = -Math.max(0, bar - ((ViewGroup.MarginLayoutParams) v.getLayoutParams()).bottomMargin);
        v.animate().cancel();
        if (v.getTranslationY() == y) return;
        if (v.getVisibility() != View.VISIBLE || Fx.reduced(v.getContext())) v.setTranslationY(y);
        else v.animate().translationY(y).setDuration(180).start();
    }

    /** Size and height of the app's own subtitle view. {@code baseSp}: its usual size. */
    static void place(TextView tv, float baseSp) {
        if (tv == null) return;
        Context c = tv.getContext();
        if (tv instanceof SubText) ((SubText) tv).style();
        tv.setTextSize(baseSp * size(c) / 100f);
        tv.setMaxLines(both(c) ? 6 : 5);
        ViewGroup.LayoutParams lp = tv.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            View parent = (View) tv.getParent();
            int h = parent != null && parent.getHeight() > 0 ? parent.getHeight() : c.getResources().getDisplayMetrics().heightPixels;
            ((ViewGroup.MarginLayoutParams) lp).bottomMargin = foot(h) + h * lift(c) / 100;
            tv.setLayoutParams(lp);
        }
    }
}
