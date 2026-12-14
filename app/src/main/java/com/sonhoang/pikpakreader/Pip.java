package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.util.Rational;

import androidx.core.content.ContextCompat;

import java.util.Collections;

/** Picture-in-picture for the built-in players: the video keeps playing in a small window. */
final class Pip {

    private Pip() { }

    private static final String ACTION = "com.sonhoang.pikpakreader.PIP_TOGGLE";

    static boolean usable(Activity a) {
        return Build.VERSION.SDK_INT >= 26 && Prefs.pipOn(a)
                && a.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    static PictureInPictureParams params(Activity a, boolean playing, int w, int h) {
        PictureInPictureParams.Builder b = new PictureInPictureParams.Builder();
        if (w > 0 && h > 0) {
            double r = (double) w / h;
            if (r > 2.39) { w = 239; h = 100; } else if (r < 1 / 2.39) { w = 100; h = 239; }
            b.setAspectRatio(new Rational(w, h));
        } else {
            b.setAspectRatio(new Rational(16, 9));
        }
        Intent i = new Intent(ACTION).setPackage(a.getPackageName());
        PendingIntent pi = PendingIntent.getBroadcast(a, 41, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Icon icon = Icon.createWithResource(a, playing ? R.drawable.ic_pause : R.drawable.ic_play);
        String label = playing ? "Tạm dừng" : "Phát";
        b.setActions(Collections.singletonList(new RemoteAction(icon, label, label, pi)));
        if (Build.VERSION.SDK_INT >= 31) {
            b.setAutoEnterEnabled(playing && Prefs.pipOn(a));
            b.setSeamlessResizeEnabled(true);
        }
        return b.build();
    }

    /** Keep the window's button and auto-enter (Android 12+) in step with play / pause. */
    static void update(Activity a, boolean playing, int w, int h) {
        // also runs when the setting is off, so Android 12+ stops auto-entering (params carry the switch)
        if (Build.VERSION.SDK_INT < 26
                || !a.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return;
        try { a.setPictureInPictureParams(params(a, playing, w, h)); } catch (Exception ignored) { }
    }

    static boolean enter(Activity a, boolean playing, int w, int h) {
        if (!usable(a)) return false;
        try { return a.enterPictureInPictureMode(params(a, playing, w, h)); }
        catch (Exception e) { return false; }
    }

    static boolean active(Activity a) {
        return Build.VERSION.SDK_INT >= 24 && a.isInPictureInPictureMode();
    }

    /** Receives the window's play/pause button; unregister in onDestroy. */
    static BroadcastReceiver listen(Activity a, Runnable toggle) {
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { toggle.run(); }
        };
        ContextCompat.registerReceiver(a, r, new IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED);
        return r;
    }

    static void stop(Activity a, BroadcastReceiver r) {
        if (r == null) return;
        try { a.unregisterReceiver(r); } catch (Exception ignored) { }
    }
}
