package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;
import android.view.View;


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
        if (v == null) return;
        v.setVisibility(visible ? View.VISIBLE : View.GONE);
        int on = a.getColor(R.color.text), off = a.getColor(R.color.text2), accent = a.getColor(R.color.accent);
        for (int id : new int[]{R.id.nav_library, R.id.nav_offline}) {
            android.view.ViewGroup item = v.findViewById(id);
            if (item == null) continue;
            boolean cur = id == current;
            ((android.widget.ImageView) item.getChildAt(0)).setImageTintList(
                    android.content.res.ColorStateList.valueOf(cur ? accent : off));
            android.widget.TextView t = (android.widget.TextView) item.getChildAt(1);
            t.setTextColor(cur ? on : off);
            t.setTypeface(null, cur ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            item.setOnClickListener(x -> { if (!cur) go(a, id); });
        }
        android.widget.TextView webLabel = v.findViewById(R.id.navWebLabel);
        boolean web = current == R.id.nav_web;
        if (webLabel != null) {
            webLabel.setTextColor(web ? on : off);
            webLabel.setTypeface(null, web ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
        View fab = v.findViewById(R.id.nav_web);
        if (fab != null) {
            fab.setScaleX(web ? 1.06f : 1f);
            fab.setScaleY(web ? 1.06f : 1f);
            fab.setOnClickListener(x -> {
                x.animate().scaleX(0.88f).scaleY(0.88f).setDuration(90).withEndAction(() ->
                        x.animate().scaleX(1f).scaleY(1f).setDuration(140).start()).start();
                if (!web) go(a, R.id.nav_web);
            });
        }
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
