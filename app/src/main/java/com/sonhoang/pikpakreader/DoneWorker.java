package com.sonhoang.pikpakreader;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** About every 15 minutes: tells when PikPak cloud downloads or NAS qBittorrent torrents have finished. */
public class DoneWorker extends Worker {

    private static final String NAME = "done-check";

    public DoneWorker(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    public static void schedule(Context c) {
        WorkManager wm = WorkManager.getInstance(c);
        if (!Prefs.doneNotify(c)) { wm.cancelUniqueWork(NAME); return; }
        PeriodicWorkRequest r = new PeriodicWorkRequest.Builder(DoneWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build();
        wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, r);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context c = getApplicationContext();
        if (!Prefs.doneNotify(c)) return Result.success();
        SharedPreferences sp = c.getSharedPreferences("done_seen", Context.MODE_PRIVATE);
        Set<String> seen = new HashSet<>(sp.getStringSet("ids", new HashSet<>()));
        boolean first = !sp.getBoolean("init", false);   // first run: remember what is already done, no alerts
        Set<String> now = new HashSet<>();
        int n = 0;
        try {
            PikPakApi api = App.api(c);
            if (api.isLoggedIn()) {
                for (PikPakApi.OfflineTask t : api.offlineTasks()) {
                    if (!t.done()) continue;
                    String k = "pp:" + t.id;
                    now.add(k);
                    if (!first && !seen.contains(k)) notify(c, ++n, "PikPak tải xong", t.name);
                }
            }
        } catch (Exception ignored) { }
        try {
            Nas q = Nas.withQb(c);
            if (q != null) {
                List<QBit.Torrent> list = QBit.list(q);
                for (QBit.Torrent t : list) {
                    if (!t.done()) continue;
                    String k = "qb:" + t.hash;
                    now.add(k);
                    if (!first && !seen.contains(k)) notify(c, ++n, q.name + " tải xong", t.name);
                }
            }
        } catch (Exception ignored) { }
        // keep everything seen so far (a NAS out of reach this time must not alert again later)
        seen.addAll(now);
        if (seen.size() > 2000) seen = now;
        sp.edit().putStringSet("ids", seen).putBoolean("init", true).apply();
        return Result.success();
    }

    private static void notify(Context c, int i, String title, String name) {
        Island.show(title + " · " + name, true);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("done", "Tải xong", NotificationManager.IMPORTANCE_DEFAULT));
        }
        PendingIntent pi = PendingIntent.getActivity(c, 900 + i, new Intent(c, TorrentActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            nm.notify(("done" + name).hashCode(), new NotificationCompat.Builder(c, "done")
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(title)
                    .setContentText(name)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(name))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build());
        } catch (SecurityException ignored) { }
    }
}
