package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;

/**
 * "Giao diện Fragma": looks redrawn in Android after pieces of Fragma UI (github minh-kendo25/Fragma-UI, MIT,
 * React for the web; only the shapes and motion are taken, no code). Off by default: the app then looks exactly
 * as before. On: each of five parts can still be turned off on its own.
 */
final class Fragma {

    private Fragma() { }

    static final int TABS = 0, PLAYER = 1, LIBRARY = 2, FILES = 3, LOGIN = 4;
    private static final String[] KEYS = {"tabs", "player", "library", "files", "login"};

    /** Bottom-bar looks: 0 the app's own liquid glass, then Orbit Dock, Liquid Dock, Bubble Nav. */
    static final int TAB_OLD = 0, TAB_ORBIT = 1, TAB_LIQUID = 2, TAB_BUBBLE = 3;

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("fragma", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return sp(c).getBoolean("on", false); }

    static void setOn(Context c, boolean v) { sp(c).edit().putBoolean("on", v).apply(); }

    /** The part's own switch (each starts on, so turning Fragma on changes all five). */
    static boolean partPref(Context c, int part) { return sp(c).getBoolean(KEYS[part], true); }

    static void setPart(Context c, int part, boolean v) { sp(c).edit().putBoolean(KEYS[part], v).apply(); }

    /** True when this part shows the Fragma look now. */
    static boolean part(Context c, int part) { return on(c) && partPref(c, part); }

    /** The chosen Fragma bar (Liquid unless picked otherwise). */
    static int tabPick(Context c) { return Math.max(TAB_ORBIT, Math.min(TAB_BUBBLE, sp(c).getInt("tab_style", TAB_LIQUID))); }

    static void setTabPick(Context c, int v) { sp(c).edit().putInt("tab_style", v).apply(); }

    /** The bar to draw now: the old one unless Fragma and its tab part are on. */
    static int tabStyle(Context c) { return part(c, TABS) ? tabPick(c) : TAB_OLD; }

    static int accent(Context c) { return c.getColor(R.color.accent); }

    static int onAccent(Context c) { return c.getColor(R.color.on_accent); }

    static float dp(Context c) { return c.getResources().getDisplayMetrics().density; }

    static int alpha(int color, float a) {
        return (Math.round(Math.max(0, Math.min(1, a)) * 255) << 24) | (color & 0xFFFFFF);
    }

    /** A frosted panel: the theme's surface, see-through, with a thin bright edge (Fragma's glass cards). */
    static GradientDrawable frost(Context c, float radiusDp) {
        boolean dark = Glass.dark(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                alpha(c.getColor(R.color.surface), dark ? 0.78f : 0.86f),
                alpha(c.getColor(R.color.surface2), dark ? 0.62f : 0.74f)});
        g.setCornerRadius(radiusDp * dp(c));
        g.setStroke(Math.max(1, Math.round(dp(c))), dark ? 0x30FFFFFF : alpha(c.getColor(R.color.stroke), 0.9f));
        return g;
    }

    /** A filled circle (or pill) in one colour. */
    static GradientDrawable round(Context c, int color, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        if (strokeColor != 0) g.setStroke(Math.max(1, Math.round(dp(c))), strokeColor);
        return g;
    }

    /** Buttons give a little when pressed (Fragma's :active scale), unless motion is turned down. */
    @SuppressLint("ClickableViewAccessibility")
    static void press(View v) {
        v.setOnTouchListener((x, e) -> {
            if (Fx.reduced(x.getContext())) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x.animate().scaleX(0.89f).scaleY(0.89f).setDuration(120).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    x.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(Fx.pop()).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }
}
