package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;

/**
 * The colour sets, each matching one app icon: Kỳ lân (default), Phượng hoàng, Rồng biển.
 * A set is a style of colour attributes (values/sets.xml for light, values-night/sets.xml for
 * dark) laid over every screen's theme as it is created; the app's colours (res/color/*.xml)
 * read those attributes. Choosing a set also switches the launcher icon, as readestPM does.
 */
public final class ColorSet {
    public static final int UNICORN = 0, PHOENIX = 1, DRAGON = 2;
    public static final String[] NAMES = {"Kỳ lân", "Phượng hoàng", "Rồng biển"};
    public static final String[] MOODS = {"Tím đêm · hồng", "Nâu ấm · san hô · vàng", "Xanh đá · san hô · kem"};
    public static final int[] STYLES = {R.style.Set_Unicorn, R.style.Set_Phoenix, R.style.Set_Dragon};
    public static final int[] ICONS = {R.drawable.ic_launcher_art, R.drawable.ic_launcher_phoenix, R.drawable.ic_launcher_dragon};
    public static final int[] ICON_BG = {0xFF453D81, 0xFFFFF0D6, 0xFFE8F6F7};
    /** The launcher entries declared in the manifest (activity-alias), one per set. */
    private static final String[] ALIASES = {".LaunchUnicorn", ".LaunchPhoenix", ".LaunchDragon"};

    private static final java.util.Map<Activity, Integer> MADE_WITH = new java.util.WeakHashMap<>();

    private ColorSet() { }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    public static int current(Context c) {
        int v = sp(c).getInt("color_set", UNICORN);
        return v < 0 || v >= STYLES.length ? UNICORN : v;
    }

    /** Lays the chosen set over every screen as it opens (before its views are made). */
    public static void install(Application app) {
        app.getTheme().applyStyle(STYLES[current(app)], true);
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity a, Bundle b) {
                int set = current(a);
                a.getTheme().applyStyle(STYLES[set], true);
                MADE_WITH.put(a, set);
            }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityResumed(Activity a) {
                // a screen left open behind the one where the set changed redraws itself
                Integer made = MADE_WITH.get(a);
                if (made != null && made != current(a)) a.recreate();
            }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    /** Saves the set, switches the launcher icon and redraws the screen. */
    public static void choose(Activity a, int set) {
        if (set == current(a)) return;
        sp(a).edit().putInt("color_set", set).commit();
        a.getApplicationContext().getTheme().applyStyle(STYLES[set], true);
        PackageManager pm = a.getPackageManager();
        String pkg = a.getPackageName();
        try {
            // the new icon first, then the old ones off, so the app always has a way in
            pm.setComponentEnabledSetting(new ComponentName(pkg, pkg + ALIASES[set]),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            for (int i = 0; i < ALIASES.length; i++) {
                if (i == set) continue;
                pm.setComponentEnabledSetting(new ComponentName(pkg, pkg + ALIASES[i]),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            }
        } catch (Exception ignored) { }
        a.recreate();
    }
}
