package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/** Bottom bar (liquid glass) with the five top-level places. */
public final class NavBar {

    private NavBar() { }

    /** The tab that was current before the last switch, so the next screen's bubble can spring from it. */
    static int lastTab;

    /** Redraws the tab dots (a newer build found). */
    public static void refreshDots(Activity a) {
        LiquidTabBar nav = a.findViewById(R.id.navTabs);
        if (nav != null) nav.setDot(R.id.nav_settings, Updater.pending(a) != null);
    }

    /** @param visible false on sub-screens (folders, share links…), where the bar is hidden */
    public static void attach(Activity a, int current, boolean visible) { attach(a, current, visible, true); }

    /**
     * @param floatOver false when the screen places the bar itself (the Telegram chat puts it under its
     *                  message box and slides it away on its own), so the shared float/pad setup is skipped
     */
    public static void attach(Activity a, int current, boolean visible, boolean floatOver) {
        CrashLog.offer(a);
        View v = a.findViewById(R.id.navBox);
        if (v == null) return;
        v.setVisibility(visible ? View.VISIBLE : View.GONE);
        LiquidTabBar nav = v.findViewById(R.id.navTabs);
        if (nav == null) return;
        // the bar floats over the screen so its glass shows the content scrolling under it; the
        // web page (a video-like surface) cannot be seen through, so there it keeps its own strip
        if (!floatOver) { /* placed by the screen */ }
        else if (!(a instanceof WebBrowserActivity) || Glass.webFloat(a)) {
            Glass.floatUnder(a, v);
            Glass.reveal(v);   // a screen opened or came back: never keep the bar slid away from before
        }
        else {
            v.setBackgroundColor(a.getColor(R.color.bg));
            android.view.ViewGroup.MarginLayoutParams m = (android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams();
            if (m.topMargin != 0) { m.topMargin = 0; v.setLayoutParams(m); }   // glass was turned off
        }
        nav.setStyle(Fragma.tabStyle(a));   // Giao diện Fragma: takes effect as soon as a screen comes back
        nav.setTabs(new int[]{R.id.nav_library, R.id.nav_telegram, R.id.nav_web, R.id.nav_offline, R.id.nav_settings},
                new int[]{R.drawable.ic_library, R.drawable.ic_send, R.drawable.ic_globe, R.drawable.ic_download, R.drawable.ic_settings},
                new String[]{"Thư viện", "Telegram", "Duyệt web", "Tải xuống", "Cài đặt"});
        nav.setSelectedIcons(new int[]{R.drawable.ic_library_fill, R.drawable.ic_send_fill, R.drawable.ic_globe_fill,
                R.drawable.ic_download_fill, R.drawable.ic_settings_fill});
        nav.setOnTab(id -> go(a, id));
        nav.setDot(R.id.nav_settings, Updater.pending(a) != null);
        int from = lastTab;
        lastTab = current;
        nav.select(current, from);
    }

    /** For screens built in code: adds the bar at the bottom of {@code root} (a vertical LinearLayout). */
    public static void addTo(Activity a, LinearLayout root) {
        View bar = a.getLayoutInflater().inflate(R.layout.view_bottom_nav, root, false);
        bar.setId(R.id.navBox);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 96)));
    }

    public static void go(Activity a, int id) {
        Class<?> target;
        if (id == R.id.nav_web) target = Prefs.browserClass(a);
        else if (id == R.id.nav_offline) target = OfflineActivity.class;
        else if (id == R.id.nav_telegram) target = TelegramActivity.class;
        else if (id == R.id.nav_settings) target = SettingsActivity.class;
        else target = App.api(a).isLoggedIn() ? MainActivity.class : LoginActivity.class;
        if (a.getClass() == target) return;
        Intent i = new Intent(a, target).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (target == MainActivity.class) i.putExtra("tabRoot", true);
        a.startActivity(i);
        a.overridePendingTransition(0, 0);
    }
}
