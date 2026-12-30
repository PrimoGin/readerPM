package com.sonhoang.pikpakreader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * Keeps the film ready while the phone is locked: the notification with −10 s, play / pause and +10 s that the lock
 * screen shows. Only runs from the lock until the phone is opened again, and ends by itself after {@link #WAIT} paused.
 */
public class PlayService extends Service {

    private static final String CHANNEL = "play", DO = "do";
    private static final int ID = 4711;
    private static final long WAIT = 15 * 60_000L;

    private static PlayService on;
    /** Asked for and not running yet; and opened again before that. Stopped then, Android would close the whole app. */
    private static boolean coming, notAnyMore;
    private PowerManager.WakeLock awake;

    /** Locked with a film open. False: Android would not let it run, so the player lets the film go as before. */
    static boolean begin(Context c) {
        try {
            c.startForegroundService(new Intent(c, PlayService.class));
            coming = true;
            notAnyMore = false;
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    static void end(Context c) {
        App.MAIN.removeCallbacks(TIRED);
        if (coming) { notAnyMore = true; return; }
        if (on == null) return;
        try { c.stopService(new Intent(c, PlayService.class)); } catch (Throwable ignored) { }
    }

    static void changed(MediaKeys k) { if (on != null) on.show(k); }

    private static final Runnable TIRED = () -> {
        MediaKeys k = MediaKeys.current();
        if (on != null && k != null && !k.host.playing()) k.host.letGo();
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        on = this;
        MediaKeys k = MediaKeys.current();
        show(k);        // first of all: Android closes an app whose service shows nothing in time
        coming = false;
        if (k == null || notAnyMore) {
            notAnyMore = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        String what = i == null ? null : i.getStringExtra(DO);
        if (what != null) switch (what) {
            case "toggle": if (k.host.playing()) k.host.pause(); else k.host.play(); break;
            case "back": k.skip(-10_000); break;
            case "ahead": k.skip(10_000); break;
            case "close": k.host.letGo(); break;
            default: break;
        }
        return START_NOT_STICKY;
    }

    @Override public void onTaskRemoved(Intent root) {
        MediaKeys k = MediaKeys.current();
        if (k != null) k.host.letGo();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        on = null;
        hold(false);
        App.MAIN.removeCallbacks(TIRED);
        super.onDestroy();
    }

    private void hold(boolean yes) {
        try {
            if (yes) {
                if (awake == null) awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "readerPM:play");
                if (!awake.isHeld()) awake.acquire(4 * 3600_000L);
            } else if (awake != null && awake.isHeld()) awake.release();
        } catch (Throwable ignored) { }
    }

    private Notification.Action action(int icon, String label, String what, int code) {
        PendingIntent p = PendingIntent.getService(this, code, new Intent(this, PlayService.class).putExtra(DO, what),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), label, p).build();
    }

    private void show(MediaKeys k) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Đang xem phim", NotificationManager.IMPORTANCE_LOW);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
        boolean playing = k != null && k.host.playing();
        hold(playing);
        App.MAIN.removeCallbacks(TIRED);
        if (!playing) App.MAIN.postDelayed(TIRED, WAIT);
        Notification.MediaStyle style = new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2);
        if (k != null && k.token() != null) style.setMediaSession(k.token());
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_play_fill)
                .setContentTitle(k == null ? "readerPM" : k.title())
                .setContentText(playing ? "Đang nghe tiếng, mở máy để xem hình" : "Đang tạm dừng")
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setShowWhen(false)
                .setOngoing(playing)
                .setDeleteIntent(PendingIntent.getService(this, 14, new Intent(this, PlayService.class).putExtra(DO, "close"),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(action(R.drawable.ic_replay_10, "Lùi 10 giây", "back", 11))
                .addAction(action(playing ? R.drawable.ic_pause : R.drawable.ic_play, playing ? "Tạm dừng" : "Phát", "toggle", 12))
                .addAction(action(R.drawable.ic_forward_10, "Tới 10 giây", "ahead", 13))
                .setStyle(style)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(ID, n);
        } catch (Throwable e) {
            stopSelf();
        }
    }
}
