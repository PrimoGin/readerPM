package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

import com.google.android.material.bottomnavigation.BottomNavigationView;

/** Bottom bar with the three top-level places: Thư viện (PikPak), Duyệt web, Ngoại tuyến. */
public final class NavBar {

    private NavBar() { }

    /** @param visible false on sub-screens (folders, share links…), where the bar is hidden */
    private static boolean startupChecks = false;

    public static void attach(Activity a, int current, boolean visible) {
        CrashLog.offer(a);
        if (!startupChecks) {
            startupChecks = true;
            Updater.autoCheck(a);
        }
        View v = a.findViewById(R.id.navBox);
        if (!(v instanceof BottomNavigationView)) return;
        BottomNavigationView nav = (BottomNavigationView) v;
        nav.setVisibility(visible ? View.VISIBLE : View.GONE);
        nav.setOnItemSelectedListener(null);
        nav.setSelectedItemId(current);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == current) return true;
            go(a, id);
            return false;   // keep this screen's tab highlighted; the other screen highlights its own
        });
    }

    public static void go(Activity a, int id) {
        Class<?> target;
        if (id == R.id.nav_web) target = BrowserActivity.class;
        else if (id == R.id.nav_offline) target = OfflineActivity.class;
        else target = App.api(a).isLoggedIn() ? MainActivity.class : LoginActivity.class;
        Intent i = new Intent(a, target).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (target == MainActivity.class) i.putExtra("tabRoot", true);
        a.startActivity(i);
        a.overridePendingTransition(0, 0);
    }
}
