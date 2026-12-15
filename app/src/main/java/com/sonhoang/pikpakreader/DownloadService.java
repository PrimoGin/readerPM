package com.sonhoang.pikpakreader;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import androidx.annotation.OptIn;
import androidx.core.app.NotificationCompat;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Saves files into the folder chosen in Settings (or Download/PikPak) and keeps running in the
 * background with a progress notification. Two kinds of job: a PikPak download link, or a video
 * already kept on the phone by "Tải tạm" (copied out of the cache, no network needed).
 */
@OptIn(markerClass = UnstableApi.class)
public class DownloadService extends Service {

    private static final String CHANNEL = "downloads";
    private static final int FG_ID = 4201;

    /** One download; also read by the in-app progress panel ({@link Transfers}). */
    public static class Job {
        String url, cacheKey, name, referer, cookie, ua;
        long size;
        public volatile long done, speed;
        /** 0 queued, 1 running, 2 done, 3 failed, 4 cancelled */
        public volatile int state;
        public volatile boolean paused, cancelled;
        public volatile String error = "";
        public String name() { return name; }
        public long size() { return size; }
    }

    /** Recent jobs, newest first (kept for this run of the app). */
    public static final java.util.concurrent.CopyOnWriteArrayList<Job> ALL = new java.util.concurrent.CopyOnWriteArrayList<>();

    private static final ConcurrentLinkedQueue<Job> QUEUE = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger NEXT_ID = new AtomicInteger(5000);
    private static volatile boolean running = false;

    public static void enqueueUrl(Context c, String url, String name, long size) {
        Job j = new Job();
        j.url = url;
        j.name = name;
        j.size = size;
        start(c, j);
    }

    /** A web page's video file, fetched with that page's referer/cookie like the browser would. */
    public static void enqueueWeb(Context c, String url, String name, String referer, String cookie, String ua) {
        Job j = new Job();
        j.url = url;
        j.name = name;
        j.referer = referer;
        j.cookie = cookie;
        j.ua = ua;
        start(c, j);
    }

    public static void enqueueCached(Context c, String fileId, String name, long size) {
        Job j = new Job();
        j.cacheKey = fileId;
        j.name = name;
        j.size = size;
        start(c, j);
    }

    private static void start(Context c, Job j) {
        ALL.add(0, j);
        while (ALL.size() > 30) ALL.remove(ALL.size() - 1);
        QUEUE.add(j);
        Intent i = new Intent(c, DownloadService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    /** Where files go, for display. */
    public static String folderName(Context c) {
        String t = Prefs.downloadTree(c);
        if (t.isEmpty()) return "Download/PikPak";
        String id = DocumentsContract.getTreeDocumentId(Uri.parse(t));
        return id.replaceFirst("^primary:", "").replaceFirst("^([0-9A-F-]+):", "Thẻ nhớ/$1/")
                .replaceFirst("^$", "Bộ nhớ trong");
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        channel();
        Notification n = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Đang chuẩn bị tải…")
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(FG_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(FG_ID, n);
        if (!running) {
            running = true;
            new Thread(this::work, "pikpak-download").start();
        }
        return START_NOT_STICKY;
    }

    private void work() {
        try {
            Job j;
            while ((j = QUEUE.poll()) != null) run(j);
        } finally {
            running = false;
            if (QUEUE.isEmpty()) {
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            } else {
                running = true;
                new Thread(this::work, "pikpak-download").start();
            }
        }
    }

    public static void cancel(Job j) {
        j.cancelled = true;
        j.paused = false;
        if (j.state == 0) { j.state = 4; QUEUE.remove(j); }
    }

    /** Remove finished/failed/cancelled entries from the panel. */
    public static void clearFinished() {
        for (Job j : ALL) if (j.state >= 2) ALL.remove(j);
    }

    private void run(Job j) {
        if (j.cancelled) { j.state = 4; return; }
        j.state = 1;
        lastSpeedAt = System.currentTimeMillis();
        lastSpeedBytes = 0;
        int id = NEXT_ID.incrementAndGet();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(j.name)
                .setContentText("Đang lưu vào " + folderName(this))
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setProgress(100, 0, j.size <= 0)
                .setContentIntent(panelIntent());
        nm.notify(FG_ID, b.build());

        Uri target = null;
        OutputStream out = null;
        InputStream in = null;
        HttpURLConnection con = null;
        CacheDataSource cache = null;
        try {
            target = create(j.name);
            out = getContentResolver().openOutputStream(target, "w");
            if (out == null) throw new Exception("Không mở được file đích");

            byte[] buf = new byte[256 * 1024];
            long done = 0, lastUi = 0;
            if (j.cacheKey != null) {
                // copy a "Tải tạm" video out of the cache (fails rather than downloading if bytes are missing)
                DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory();
                CacheDataSource.Factory f = MediaCache.factory(this, http);
                if (f == null) throw new Exception("Bộ nhớ tạm đang tắt");
                f.setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
                cache = f.setUpstreamDataSourceFactory(null).createDataSource();
                cache.open(new DataSpec.Builder()
                        .setUri(Uri.parse("https://offline.pikpak.local/" + j.cacheKey))
                        .setKey(j.cacheKey).build());
                int n;
                while ((n = cache.read(buf, 0, buf.length)) != -1) {
                    if (n == 0) continue;
                    out.write(buf, 0, n);
                    done += n;
                    lastUi = step(j, nm, b, done, lastUi);
                }
            } else {
                con = (HttpURLConnection) new URL(j.url).openConnection();
                con.setRequestProperty("User-Agent", j.ua != null && !j.ua.isEmpty() ? j.ua : PikPakApi.USER_AGENT);
                if (j.referer != null && !j.referer.isEmpty()) con.setRequestProperty("Referer", j.referer);
                if (j.cookie != null && !j.cookie.isEmpty()) con.setRequestProperty("Cookie", j.cookie);
                con.setConnectTimeout(20000);
                con.setReadTimeout(60000);
                in = con.getInputStream();
                if (j.size <= 0) j.size = con.getContentLengthLong();
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    lastUi = step(j, nm, b, done, lastUi);
                }
            }
            out.flush();
            out.close();
            out = null;
            finishPending(target);
            j.done = done;
            j.state = 2;
            Island.show("Đã lưu: " + j.name, true);
            nm.notify(id, new NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Đã lưu: " + j.name)
                    .setContentText(App.humanSize(done) + " · " + folderName(this))
                    .setAutoCancel(true)
                    .build());
        } catch (Exception e) {
            if (target != null) {
                try { getContentResolver().delete(target, null, null); } catch (Exception ignored) { }
            }
            if (j.cancelled) { j.state = 4; return; }
            j.state = 3;
            j.error = App.errorText(e);
            Island.show("Lưu lỗi: " + j.name, false);
            nm.notify(id, new NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("Lưu lỗi: " + j.name)
                    .setContentText(App.errorText(e))
                    .setAutoCancel(true)
                    .build());
        } finally {
            try { if (out != null) out.close(); } catch (Exception ignored) { }
            try { if (in != null) in.close(); } catch (Exception ignored) { }
            try { if (cache != null) cache.close(); } catch (Exception ignored) { }
            if (con != null) con.disconnect();
        }
    }

    /** Per-chunk bookkeeping: speed, pause (waits here), cancel (throws), notification. */
    private long step(Job j, NotificationManager nm, NotificationCompat.Builder b, long done, long last) throws Exception {
        long now = System.currentTimeMillis();
        if (j.cancelled) throw new Exception("Đã huỷ");
        if (now - lastSpeedAt >= 1000) {
            j.speed = (done - lastSpeedBytes) * 1000 / Math.max(1, now - lastSpeedAt);
            lastSpeedAt = now;
            lastSpeedBytes = done;
        }
        j.done = done;
        if (j.paused) {
            b.setContentText("Đã tạm dừng · " + App.humanSize(done));
            nm.notify(FG_ID, b.build());
            j.speed = 0;
            while (j.paused && !j.cancelled) Thread.sleep(300);
            if (j.cancelled) throw new Exception("Đã huỷ");
            lastSpeedAt = System.currentTimeMillis();
            lastSpeedBytes = done;
        }
        return progress(nm, b, done, j.size, last);
    }

    private long lastSpeedAt = 0, lastSpeedBytes = 0;

    private PendingIntent panelIntent() {
        Intent i = new Intent(this, OfflineActivity.class).putExtra("transfers", true)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        return PendingIntent.getActivity(this, 7, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private long progress(NotificationManager nm, NotificationCompat.Builder b, long done, long size, long last) {
        long now = System.currentTimeMillis();
        if (now - last < 1000) return last;
        int pct = size > 0 ? (int) Math.min(100, done * 100 / size) : 0;
        b.setProgress(100, pct, size <= 0)
                .setContentText((size > 0 ? pct + "% · " : "") + App.humanSize(done)
                        + (size > 0 ? " / " + App.humanSize(size) : "") + " · " + folderName(this));
        nm.notify(FG_ID, b.build());
        return now;
    }

    /** A new file in the chosen folder (SAF), or in Download/PikPak by default. */
    private Uri create(String name) throws Exception {
        String safe = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        String ext = MimeTypeMap.getFileExtensionFromUrl(Uri.encode(safe)).toLowerCase(Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (mime == null) mime = "application/octet-stream";
        ContentResolver cr = getContentResolver();
        String tree = Prefs.downloadTree(this);
        if (!tree.isEmpty()) {
            Uri t = Uri.parse(tree);
            Uri dir = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t));
            Uri doc = DocumentsContract.createDocument(cr, dir, mime, safe);
            if (doc == null) throw new Exception("Không tạo được file trong thư mục đã chọn (cấp lại quyền trong Cài đặt)");
            return doc;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, safe);
            v.put(MediaStore.Downloads.MIME_TYPE, mime);
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PikPak");
            v.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (u == null) throw new Exception("Không tạo được file trong Download/PikPak");
            return u;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "PikPak");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File f = new File(dir, safe);
        new FileOutputStream(f).close();
        return Uri.fromFile(f);
    }

    private void finishPending(Uri u) {
        if (Build.VERSION.SDK_INT >= 29 && "media".equals(u.getAuthority())) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.IS_PENDING, 0);
            getContentResolver().update(u, v, null, null);
        }
    }

    private void channel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Tải về", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }
}
