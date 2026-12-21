package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;

/** Light / dark theme and the glass settings (how see-through the frosted bars are). */
public final class Glass {

    private Glass() { }

    public static final int CLEAR = 0, MEDIUM = 1, FROSTED = 2;
    public static final int THEME_DARK = 0, THEME_LIGHT = 1, THEME_SYSTEM = 2;

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    public static int level(Context c) { return sp(c).getInt("glass_level2", MEDIUM); }

    public static void setLevel(Context c, int v) { sp(c).edit().putInt("glass_level2", v).apply(); }

    /** Live blur can be turned off (old or slow phones): the bars are then frosted and still. */
    public static boolean enabled(Context c) { return sp(c).getBoolean("glass_live", true); }

    public static void setEnabled(Context c, boolean v) { sp(c).edit().putBoolean("glass_live", v).apply(); }

    /**
     * The web page runs under the browser's bottom bar and shows through its glass (WebView pages
     * can be copied, Gecko pages could not). The bar slides away while scrolling down.
     */
    public static boolean webGlass(Context c) { return sp(c).getBoolean("glass_web", true); }

    public static void setWebGlass(Context c, boolean v) { sp(c).edit().putBoolean("glass_web", v).apply(); }

    /** True when the browser's bottom bar floats over the page as glass. */
    public static boolean webFloat(Context c) { return webGlass(c) && enabled(c); }

    public static int theme(Context c) { return sp(c).getInt("theme", THEME_DARK); }

    public static void setTheme(Context c, int t) {
        sp(c).edit().putInt("theme", t).apply();
        applyTheme(c);
    }

    /** Applies the saved theme to the whole app (call in Application.onCreate and after a change). */
    public static void applyTheme(Context c) {
        int t = theme(c);
        int compat = t == THEME_LIGHT ? AppCompatDelegate.MODE_NIGHT_NO
                : t == THEME_DARK ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        if (Build.VERSION.SDK_INT >= 31) {
            UiModeManager um = (UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
            if (um != null) um.setApplicationNightMode(t == THEME_LIGHT ? UiModeManager.MODE_NIGHT_NO
                    : t == THEME_DARK ? UiModeManager.MODE_NIGHT_YES : UiModeManager.MODE_NIGHT_AUTO);
        }
        AppCompatDelegate.setDefaultNightMode(compat);
    }

    public static boolean dark(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** The tint over the blurred copy: the clearer the glass, the lighter the tint. */
    public static int tint(Context c) {
        int lv = level(c);
        boolean live = enabled(c);
        if (dark(c)) {
            int a = !live ? 0xE6 : lv == CLEAR ? 0x99 : lv == MEDIUM ? 0xC4 : 0xE2;
            return (a << 24) | (c.getColor(R.color.surface) & 0xFFFFFF);
        }
        int a = !live ? 0xEB : lv == CLEAR ? 0xAA : lv == MEDIUM ? 0xD0 : 0xEB;
        return (a << 24) | (c.getColor(R.color.surface) & 0xFFFFFF);
    }

    public static int line(Context c) { return dark(c) ? 0x2EFFFFFF : 0xD9FFFFFF; }

    public static int shine(Context c) { return dark(c) ? 0x1FFFFFFF : 0x66FFFFFF; }

    /** Height of the floating bottom bar, in px (content scrolls under it). */
    public static int barHeight(Context c) { return Ui.dp(c, 96); }

    /**
     * Lets the screen's content run under the floating bottom bar: the part with weight in the
     * screen's column reaches the bottom, and its lists get room at the end so the last row
     * can scroll above the bar.
     */
    public static void floatUnder(Activity a, View navBox) {
        if (!(navBox.getParent() instanceof LinearLayout)) return;
        LinearLayout col = (LinearLayout) navBox.getParent();
        int h = barHeight(a);
        col.setClipChildren(false);
        overlap(col, navBox, h);
        padLists(col, h, navBox);
        if (!Boolean.TRUE.equals(col.getTag(R.id.glass_padded))) {
            col.setTag(R.id.glass_padded, true);
            col.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                overlap(col, navBox, h);
                padLists(col, h, navBox);
                unstick(navBox);
            });
        }
    }

    /**
     * The bar sits at the very bottom over the content. A LinearLayout ignores a negative margin on
     * the stretching child (the bar then floated a bar's height too high), so the bar itself takes
     * the negative top margin; a strip shown just above it (the resume bar) keeps clear of it.
     */
    private static void overlap(LinearLayout col, View navBox, int h) {
        View lastAbove = null;
        int navAt = col.indexOfChild(navBox);
        for (int i = 0; i < navAt; i++) {
            View v = col.getChildAt(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            if (Boolean.TRUE.equals(v.getTag(R.id.glass_floated)) && lp.bottomMargin != 0) {
                lp.bottomMargin = 0;   // undo the old way
                v.setLayoutParams(lp);
            }
            if (lp.weight > 0) { v.setTag(R.id.glass_floated, true); lastAbove = null; }
            else if (v.getVisibility() != View.GONE) lastAbove = v;
        }
        for (int i = 0; i < navAt; i++) {
            View v = col.getChildAt(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            if (lp.weight > 0) continue;
            int want = v == lastAbove ? h : 0;
            if (lp.bottomMargin != want) { lp.bottomMargin = want; v.setLayoutParams(lp); }
        }
        LinearLayout.LayoutParams nl = (LinearLayout.LayoutParams) navBox.getLayoutParams();
        if (nl.topMargin != -h) { nl.topMargin = -h; navBox.setLayoutParams(nl); }
    }

    /**
     * #212: scrolling a list down slides the tab bar away, scrolling up (or reaching the top)
     * brings it back, so more of the list shows.
     * Ported from Lucian UX/UI Prompt #212 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
     */
    static void scrolled(View list, View nav, int dy) {
        nav.setTag(R.id.nav_list, new java.lang.ref.WeakReference<>(list));
        boolean atTop = !list.canScrollVertically(-1);
        boolean hide = !atTop && dy > 0;
        if (Math.abs(dy) < 4 && !atTop) return;
        Object was = nav.getTag(R.id.nav_autohide);
        if (Boolean.valueOf(hide).equals(was)) return;
        nav.setTag(R.id.nav_autohide, hide);
        nav.animate().translationY(hide ? nav.getHeight() : 0).setDuration(hide ? 260 : 420)
                .setInterpolator(hide ? Fx.inOut() : Fx.spring()).start();
    }

    /**
     * Brings the slid-away bar back at once (a screen opened or came back): the bar is never left hidden
     * with nothing to scroll that could bring it back.
     */
    static void reveal(View nav) {
        if (nav == null) return;
        nav.setTag(R.id.nav_autohide, false);
        nav.animate().cancel();
        nav.setTranslationY(0);
    }

    /**
     * After a layout (a new folder, a shorter list): if the list that slid the bar away is back at its top,
     * can no longer scroll or is gone, the bar comes back, since no scroll could bring it back any more.
     */
    private static void unstick(View nav) {
        if (!Boolean.TRUE.equals(nav.getTag(R.id.nav_autohide))) return;
        Object ref = nav.getTag(R.id.nav_list);
        View list = ref instanceof java.lang.ref.WeakReference ? (View) ((java.lang.ref.WeakReference<?>) ref).get() : null;
        if (list == null || !list.isShown() || !list.canScrollVertically(-1)) {
            nav.setTag(R.id.nav_autohide, false);
            nav.animate().translationY(0).setDuration(Fx.reduced(nav.getContext()) ? 0 : 420).setInterpolator(Fx.spring()).start();
        }
    }

    private static void padLists(View v, int h, View nav) {
        if (v.getVisibility() == View.GONE) return;
        if (v instanceof RecyclerView || v instanceof NestedScrollView || v instanceof ScrollView
                || v instanceof android.widget.AbsListView) {
            if (!Boolean.TRUE.equals(v.getTag(R.id.glass_padded))) {
                v.setTag(R.id.glass_padded, true);
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), v.getPaddingBottom() + h);
                if (v instanceof ViewGroup) ((ViewGroup) v).setClipToPadding(false);
                if (v instanceof RecyclerView) {
                    ((RecyclerView) v).addOnScrollListener(new RecyclerView.OnScrollListener() {
                        @Override public void onScrolled(RecyclerView r, int dx, int dy) { scrolled(r, nav, dy); }
                    });
                } else if (v instanceof NestedScrollView) {
                    ((NestedScrollView) v).setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                            (sv, x, y, ox, oy) -> scrolled(sv, nav, y - oy));
                } else {
                    v.setOnScrollChangeListener((sv, x, y, ox, oy) -> scrolled(sv, nav, y - oy));
                }
            }
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) padLists(g.getChildAt(i), h, nav);
        }
    }
}
