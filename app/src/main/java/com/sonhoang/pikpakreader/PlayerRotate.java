package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;

/**
 * Which way the players stand. Until the picture's size is known the screen stays as the phone was held;
 * then a tall video (phone clips) turns the screen upright and a wide one turns it sideways. The rotate
 * button flips it by hand for this video. Music has no picture, so it keeps the way the phone is held.
 */
final class PlayerRotate {
    private final Activity a;
    private boolean byHand, decided;

    PlayerRotate(Activity a) {
        this.a = a;
        a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LOCKED);
    }

    /** The picture's size, already turned by any rotation stored in the file. */
    void video(int w, int h) {
        if (byHand || w <= 0 || h <= 0) return;
        boolean tall = h > w;
        if (decided && tall == upright()) return;
        decided = true;
        a.setRequestedOrientation(tall ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    /** The rotate button. Returns a word for the hint on screen. */
    String flip() {
        byHand = true;
        boolean toUpright = !upright();
        a.setRequestedOrientation(toUpright ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        return toUpright ? "Xem dọc" : "Xem ngang";
    }

    private boolean upright() {
        return a.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
    }
}
