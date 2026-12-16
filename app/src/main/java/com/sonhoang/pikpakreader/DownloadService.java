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
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import androidx.annotation.OptIn;
import androidx.core.app.NotificationCompat;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The app's one background service (foreground, with a notification), so work goes on with the
 * screen off or the app in the background:
 * <ul>
 * <li>"Tải về": saves files into the folder chosen in Settings (or Download/PikPak). Jobs are kept
 * on disk, so after the app was closed they carry on from where they stopped next time it opens
 * (PikPak gets a fresh link; the rest of the file is asked for with a Range request).</li>
 * <li>Other work that registers with {@link #hold} while it runs: "Tải tạm", torrents, Telegram
 * downloads, fetching movie information. The service shows their progress in its notification
 * and stops by itself once nothing is left.</li>
 * </ul>
 * While anything runs, the phone's CPU and Wi‑Fi are kept awake.
 */
@OptIn(markerClass = UnstableApi.class)
public class DownloadService extends Service {

    private static final String CHANNEL = "downloads";
    private static final int FG_ID = 4201;
    private static final String SP = "downloads";
    private static final int MAX_TRIES = 5;

    /** One download; also read by the in-app progress panel ({@link Transfers}). */
    public static class Job {
        String uid = UUID.randomUUID().toString();
        String url, cacheKey, name, referer, cookie, ua;
        /** PikPak file id: lets a resumed job ask for a fresh link (links expire after a few hours). */
        String fileId;
        /** The file being written (content uri), kept so a stopped job can carry on. */
        String target;
        /** Kept on disk so it can carry on after the app was closed. */
        boolean persist;
        int tries;
        long size;
        public volatile long done, speed;
        /** 0 queued, 1 running, 2 done, 3 failed, 4 cancelled */
        public volatile int state;
        public volatile boolean paused, cancelled;
        public volatile String error = "";
        public String name() { return name; }
        public long size() { return size; }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("uid", uid);
            o.put("url", url == null ? "" : url);
            o.put("cacheKey", cacheKey == null ? "" : cacheKey);
            o.put("name", name == null ? "" : name);
            o.put("referer", referer == null ? "" : referer);
            o.put("cookie", cookie == null ? "" : cookie);
            o.put("ua", ua == null ? "" : ua);
            o.put("fileId", fileId == null ? "" : fileId);
            o.put("target", target == null ? "" : target);
            o.put("size", size);
            o.put("tries", tries);
            o.put("paused", paused);
            return o;
        }

        static Job fromJson(JSONObject o) {
            Job j = new Job();
            j.uid = o.optString("uid", j.uid);
            j.url = emptyToNull(o.optString("url"));
            j.cacheKey = emptyToNull(o.optString("cacheKey"));
            j.name = o.optString("name", "file");
            j.referer = emptyToNull(o.optString("referer"));
            j.cookie = emptyToNull(o.optString("cookie"));
            j.ua = emptyToNull(o.optString("ua"));
            j.fileId = emptyToNull(o.optString("fileId"));
            j.target = emptyToNull(o.optString("target"));
            j.size = o.optLong("size", 0);
            j.tries = o.optInt("tries", 0);
            j.paused = o.optBoolean("paused", false);
            j.persist = true;
            return j;
        }
    }

    /** Other background work kept alive by this service while it runs. */
    public interface Bg {
        String title();
        String text();
        /** 0..100, or -1 when not known. */
        int percent();
        /** false once the work has ended: the service then lets it go by itself. */
        boolean active();
    }

    /** Recent jobs, newest first (kept for this run of the app). */
    public static final java.util.concurrent.CopyOnWriteArrayList<Job> ALL = new java.util.concurrent.CopyOnWriteArrayList<>();

    private static final ConcurrentLinkedQueue<Job> QUEUE = new ConcurrentLinkedQueue<>();
    private static final Map<String, Bg> HOLDS = new LinkedHashMap<>();
    private static final AtomicInteger NEXT_ID = new AtomicInteger(5000);
    private static final Object LOCK = new Object();
    private static volatile boolean running = false;
    private static volatile boolean restored = false;
    private static volatile Job current;
    /** The running service, or null; changed only under {@link #LOCK}. */
    private static DownloadService instance;

    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private volatile boolean ticking;

    // ------------------------------------------------------------------ public entry points

    /** A PikPak file: if the app is closed while saving, next time it asks PikPak for a fresh link. */
    public static void enqueuePikPak(Context c, String fileId, String url, String name, long size) {
        Job j = new Job();
        j.fileId = fileId;
        j.url = url;
        j.name = name;
        j.size = size;
        j.persist = true;
        start(c, j);
    }

    public static void enqueueUrl(Context c, String url, String name, long size) {
        Job j = new Job();
        j.url = url;
        j.name = name;
        j.size = size;
        j.persist = !isLocal(url);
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
        j.persist = !isLocal(url);
        start(c, j);
    }

    public static void enqueueCached(Context c, String fileId, String name, long size) {
        Job j = new Job();
        j.cacheKey = fileId;
        j.fileId = fileId;
        j.name = name;
        j.size = size;
        j.persist = true;
        start(c, j);
    }

    private static void start(Context ctx, Job j) {
        Context c = ctx.getApplicationContext();
        ALL.add(0, j);
        trimAll();
        QUEUE.add(j);
        save(c);
        // a movie being saved gets its information and cover too (for the offline lists)
        DownloadMeta.ensure(c, j.fileId, j.name);
        kick(c);
    }

    /**
     * Carries on the downloads that were not finished when the app was last closed (once per run
     * of the app; call it from a screen in the foreground).
     */
    public static void resumeSaved(Context ctx) {
        if (restored) return;
        restored = true;
        Context c = ctx.getApplicationContext();
        List<Job> back = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences(SP, Context.MODE_PRIVATE).getString("queue", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                Job j = Job.fromJson(o);
                boolean known = false;
                for (Job x : ALL) if (x.uid.equals(j.uid)) { known = true; break; }
                if (!known) back.add(j);
            }
        } catch (Exception ignored) { }
        if (back.isEmpty()) return;
        for (int i = back.size() - 1; i >= 0; i--) ALL.add(0, back.get(i));
        trimAll();
        QUEUE.addAll(back);
        Island.show("Tải tiếp " + back.size() + " file chưa xong", true);
        kick(c);
    }

    /** Keeps {@code bg} running in the background (with a notification) until it is no longer active. */
    public static void hold(Context ctx, String key, Bg bg) {
        if (ctx == null) ctx = App.MAIN_CONTEXT;
        if (ctx == null) return;
        synchronized (HOLDS) { HOLDS.put(key, bg); }
        kick(ctx.getApplicationContext());
    }

    /** Lets go of work registered with {@link #hold} (also happens by itself once it is not active). */
    public static void release(String key) {
        synchronized (HOLDS) { HOLDS.remove(key); }
    }

    public static void cancel(Job j) {
        j.cancelled = true;
        j.paused = false;
        if (j.state == 0) {
            j.state = 4;
            QUEUE.remove(j);
            Context c = App.MAIN_CONTEXT;
            if (c != null) {
                deleteTarget(c, j);
                save(c);
            }
        }
    }

    /** Remove finished/failed/cancelled entries from the panel. */
    public static void clearFinished() {
        for (Job j : ALL) if (j.state >= 2) ALL.remove(j);
    }

    /** Where files go, for display. */
    public static String folderName(Context c) {
        String t = Prefs.downloadTree(c);
        if (t.isEmpty()) return "Download/PikPak";
        String id = DocumentsContract.getTreeDocumentId(Uri.parse(t));
        return id.replaceFirst("^primary:", "").replaceFirst("^([0-9A-F-]+):", "Thẻ nhớ/$1/")
                .replaceFirst("^$", "Bộ nhớ trong");
    }

    // ------------------------------------------------------------------ service life

    /** Starts the service, or wakes the running one. */
    private static void kick(Context c) {
        synchronized (LOCK) {
            if (instance != null) {
                instance.wakeUp();
                return;
            }
            try {
                Intent i = new Intent(c, DownloadService.class);
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
            } catch (Exception e) {
                // Android may refuse to start it while the app is in the background; saved jobs
                // carry on next time the app opens.
                android.util.Log.w("DownloadService", "start refused", e);
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        channel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(FG_ID, summary(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(FG_ID, summary());
        } catch (Exception e) {
            android.util.Log.w("DownloadService", "startForeground refused", e);
            stopSelf();
            return START_NOT_STICKY;
        }
        synchronized (LOCK) { instance = this; }
        acquireLocks();
        wakeUp();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        synchronized (LOCK) { if (instance == this) instance = null; }
        ticking = false;
        releaseLocks();
        super.onDestroy();
    }

    /** Starts the download thread when jobs wait, and the ticker that draws the notification. */
    private void wakeUp() {
        synchronized (LOCK) {
            if (!running && !QUEUE.isEmpty()) {
                running = true;
                new Thread(this::work, "pikpak-download").start();
            }
            if (!ticking) {
                ticking = true;
                new Thread(this::tick, "bg-ticker").start();
            }
        }
    }

    /** Stops the service once no download and no held work is left. */
    private boolean stopIfIdle() {
        synchronized (LOCK) {
            if (running || !QUEUE.isEmpty() || activeHolds() > 0) return false;
            if (instance == this) instance = null;
            ticking = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return true;
        }
    }

    private void tick() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        long lastSave = 0, lastLock = System.currentTimeMillis();
        while (ticking) {
            try { Thread.sleep(1000); } catch (InterruptedException e) { break; }
            if (!ticking) break;
            if (stopIfIdle()) break;
            try { nm.notify(FG_ID, summary()); } catch (Exception ignored) { }
            long now = System.currentTimeMillis();
            if (now - lastSave > 5000) { save(this); lastSave = now; }          // pause state, progress
            if (now - lastLock > 5 * 60_000) { acquireLocks(); lastLock = now; } // renew the timed wake lock
        }
    }

    private static int activeHolds() {
        synchronized (HOLDS) {
            HOLDS.values().removeIf(b -> {
                try { return !b.active(); } catch (Exception e) { return true; }
            });
            return HOLDS.size();
        }
    }

    // ------------------------------------------------------------------ CPU and Wi‑Fi

    @SuppressWarnings("deprecation")
    private void acquireLocks() {
        try {
            if (wake == null) {
                PowerManager pm = getSystemService(PowerManager.class);
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "readerPM:background");
                wake.setReferenceCounted(false);
            }
            wake.acquire(15 * 60_000L);   // renewed by the ticker while work goes on
        } catch (Exception ignored) { }
        try {
            if (wifi == null) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "readerPM:background");
                wifi.setReferenceCounted(false);
            }
            if (!wifi.isHeld()) wifi.acquire();
        } catch (Exception ignored) { }
    }

    private void releaseLocks() {
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Exception ignored) { }
        try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (Exception ignored) { }
    }

    // ------------------------------------------------------------------ notification

    /** One notification for everything that runs: the file being saved and the held work. */
    private Notification summary() {
        List<String[]> lines = new ArrayList<>();
        List<Integer> pcts = new ArrayList<>();
        Job j = current;
        if (j != null && j.state == 0 && j.tries > 0 && !j.cancelled) {
            lines.add(new String[]{j.name, "Mất kết nối, đang thử lại (lần " + j.tries + "/" + MAX_TRIES + ")"});
            pcts.add(j.size > 0 ? (int) Math.min(100, j.done * 100 / j.size) : -1);
        } else if (j != null && j.state == 1) {
            int pct = j.size > 0 ? (int) Math.min(100, j.done * 100 / j.size) : -1;
            String text = j.paused ? "Đã tạm dừng · " + App.humanSize(j.done)
                    : (pct >= 0 ? pct + "% · " : "") + App.humanSize(j.done)
                    + (j.size > 0 ? " / " + App.humanSize(j.size) : "")
                    + (j.speed > 0 ? " · " + App.humanSize(j.speed) + "/s" : "");
            lines.add(new String[]{j.name, text});
            pcts.add(pct);
        }
        List<Bg> held;
        synchronized (HOLDS) { held = new ArrayList<>(HOLDS.values()); }
        for (Bg b : held) {
            try {
                if (!b.active()) continue;
                lines.add(new String[]{b.title(), b.text()});
                pcts.add(b.percent());
            } catch (Exception ignored) { }
        }
        int waiting = 0;
        for (Job q : QUEUE) if (!q.cancelled) waiting++;

        NotificationCompat.Builder nb = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setContentIntent(panelIntent());
        if (lines.isEmpty()) {
            nb.setContentTitle(waiting > 0 ? "Đang chờ tải " + waiting + " file" : "Đang chuẩn bị…");
            nb.setProgress(100, 0, true);
        } else {
            String[] first = lines.get(0);
            int pct = pcts.get(0);
            if (lines.size() == 1) {
                nb.setContentTitle(first[0]).setContentText(first[1]);
            } else {
                nb.setContentTitle("Đang chạy nền · " + lines.size() + " việc")
                        .setContentText(first[0] + " · " + first[1]);
                NotificationCompat.InboxStyle st = new NotificationCompat.InboxStyle();
                for (String[] l : lines) st.addLine(l[0] + " · " + l[1]);
                nb.setStyle(st);
            }
            nb.setProgress(100, Math.max(0, pct), pct < 0);
            if (waiting > 0) nb.setSubText("Chờ tải: " + waiting);
        }
        return nb.build();
    }

    private PendingIntent panelIntent() {
        Intent i = new Intent(this, OfflineActivity.class).putExtra("transfers", true)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        return PendingIntent.getActivity(this, 7, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void channel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Tải về", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    // ------------------------------------------------------------------ the download thread

    private void work() {
        try {
            Job j;
            while ((j = QUEUE.poll()) != null) {
                current = j;
                while (run(j)) {
                    // network trouble: wait a little, then carry on from where it stopped
                    try { Thread.sleep(Math.min(30_000L, 5_000L * j.tries)); } catch (InterruptedException e) { break; }
                    if (j.cancelled) { j.state = 4; deleteTarget(this, j); save(this); break; }
                }
                current = null;
            }
        } finally {
            current = null;
            synchronized (LOCK) {
                running = false;
                if (!QUEUE.isEmpty()) {
                    running = true;
                    new Thread(this::work, "pikpak-download").start();
                }
            }
        }
    }

    /** Thrown for network trouble: the job is tried again and carries on where it stopped. */
    private static class NetError extends Exception {
        NetError(Exception cause) { super(cause.getMessage(), cause); }
        NetError(String m) { super(m); }
    }

    /** Saves one job; returns true when it should be tried again (network trouble). */
    private boolean run(Job j) {
        if (j.cancelled) { j.state = 4; deleteTarget(this, j); save(this); return false; }
        j.state = 1;
        lastSpeedAt = System.currentTimeMillis();
        lastSpeedBytes = 0;
        int id = NEXT_ID.incrementAndGet();
        NotificationManager nm = getSystemService(NotificationManager.class);

        OutputStream out = null;
        InputStream in = null;
        HttpURLConnection con = null;
        CacheDataSource cache = null;
        try {
            Uri target = j.target == null ? null : Uri.parse(j.target);
            long have = 0;
            if (target != null && exists(target)) {
                have = sizeOf(target);
            } else {
                target = create(j.name);
                j.target = target.toString();
                save(this);
            }

            byte[] buf = new byte[256 * 1024];
            long done;
            if (j.cacheKey != null) {
                // copy a "Tải tạm" video out of the cache (fails rather than downloading if bytes are missing);
                // a copy that was stopped simply starts again, it needs no network
                out = openOut(target, false);
                DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory();
                CacheDataSource.Factory f = MediaCache.factory(this, http);
                if (f == null) throw new Exception("Bộ nhớ tạm đang tắt");
                f.setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
                cache = f.setUpstreamDataSourceFactory(null).createDataSource();
                cache.open(new DataSpec.Builder()
                        .setUri(Uri.parse("https://offline.pikpak.local/" + j.cacheKey))
                        .setKey(j.cacheKey).build());
                done = 0;
                int n;
                while ((n = cache.read(buf, 0, buf.length)) != -1) {
                    if (n == 0) continue;
                    out.write(buf, 0, n);
                    done += n;
                    step(j, done);
                }
            } else {
                // a PikPak link may have expired while the job waited: ask for a fresh one
                if (j.fileId != null && (j.tries > 0 || have > 0)) {
                    try {
                        String fresh = App.api(this).getFile(j.fileId).originalLink();
                        if (fresh != null && !fresh.isEmpty()) j.url = fresh;
                    } catch (Exception ignored) { }
                }
                try {
                    con = open(j, have);
                    int code = con.getResponseCode();
                    if (code >= 400) throw new NetError("Máy chủ trả lỗi " + code);
                    if (have > 0 && code != 206) have = 0;   // the server cannot carry on: start again
                    long len = con.getContentLengthLong();
                    if (len > 0) j.size = have + len;
                    in = con.getInputStream();
                } catch (NetError e) {
                    throw e;
                } catch (IOException e) {
                    throw new NetError(e);
                }
                try {
                    out = openOut(target, have > 0);
                } catch (Exception e) {
                    if (have == 0) throw e;
                    // this folder cannot add to a file: start the file again
                    con.disconnect();
                    deleteTarget(this, j);
                    target = create(j.name);
                    j.target = target.toString();
                    save(this);
                    have = 0;
                    try {
                        con = open(j, 0);
                        if (con.getResponseCode() >= 400) throw new NetError("Máy chủ trả lỗi " + con.getResponseCode());
                        in = con.getInputStream();
                    } catch (IOException ioe) {
                        throw new NetError(ioe);
                    }
                    out = openOut(target, false);
                }
                done = have;
                j.done = done;
                int n;
                while (true) {
                    try {
                        n = in.read(buf);
                    } catch (IOException e) {
                        throw new NetError(e);
                    }
                    if (n <= 0) break;
                    out.write(buf, 0, n);
                    done += n;
                    step(j, done);
                }
                if (j.size > 0 && done < j.size) throw new NetError("Mất kết nối giữa chừng");
            }
            out.flush();
            out.close();
            out = null;
            finishPending(target);
            j.done = done;
            j.state = 2;
            save(this);
            Island.show("Đã lưu: " + j.name, true);
            nm.notify(id, new NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Đã lưu: " + j.name)
                    .setContentText(App.humanSize(done) + " · " + folderName(this))
                    .setAutoCancel(true)
                    .build());
            return false;
        } catch (Exception e) {
            closeQuietly(out, in, cache, con);
            out = null; in = null; cache = null; con = null;
            if (j.cancelled) {
                j.state = 4;
                deleteTarget(this, j);
                save(this);
                return false;
            }
            if (e instanceof NetError && j.tries < MAX_TRIES) {
                // keep what was saved; try again shortly
                j.tries++;
                j.state = 0;
                j.speed = 0;
                j.error = App.errorText(e);
                save(this);
                return true;
            }
            deleteTarget(this, j);
            j.state = 3;
            j.error = App.errorText(e);
            save(this);
            Island.show("Lưu lỗi: " + j.name, false);
            nm.notify(id, new NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("Lưu lỗi: " + j.name)
                    .setContentText(App.errorText(e))
                    .setAutoCancel(true)
                    .build());
            return false;
        } finally {
            closeQuietly(out, in, cache, con);
        }
    }

    private static HttpURLConnection open(Job j, long from) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(j.url).openConnection();
        con.setRequestProperty("User-Agent", j.ua != null && !j.ua.isEmpty() ? j.ua : PikPakApi.USER_AGENT);
        if (j.referer != null && !j.referer.isEmpty()) con.setRequestProperty("Referer", j.referer);
        if (j.cookie != null && !j.cookie.isEmpty()) con.setRequestProperty("Cookie", j.cookie);
        if (from > 0) con.setRequestProperty("Range", "bytes=" + from + "-");
        con.setConnectTimeout(20000);
        con.setReadTimeout(60000);
        return con;
    }

    private static void closeQuietly(OutputStream out, InputStream in, CacheDataSource cache, HttpURLConnection con) {
        try { if (out != null) out.close(); } catch (Exception ignored) { }
        try { if (in != null) in.close(); } catch (Exception ignored) { }
        try { if (cache != null) cache.close(); } catch (Exception ignored) { }
        try { if (con != null) con.disconnect(); } catch (Exception ignored) { }
    }

    /** Per-chunk bookkeeping: speed, pause (waits here), cancel (throws). The ticker draws it. */
    private void step(Job j, long done) throws Exception {
        long now = System.currentTimeMillis();
        if (j.cancelled) throw new Exception("Đã huỷ");
        if (now - lastSpeedAt >= 1000) {
            j.speed = (done - lastSpeedBytes) * 1000 / Math.max(1, now - lastSpeedAt);
            lastSpeedAt = now;
            lastSpeedBytes = done;
        }
        j.done = done;
        if (j.paused) {
            j.speed = 0;
            save(this);
            while (j.paused && !j.cancelled) Thread.sleep(300);
            if (j.cancelled) throw new Exception("Đã huỷ");
            save(this);
            lastSpeedAt = System.currentTimeMillis();
            lastSpeedBytes = done;
        }
    }

    private long lastSpeedAt = 0, lastSpeedBytes = 0;

    // ------------------------------------------------------------------ saved queue

    /** Writes the jobs that are not finished, so they can carry on after the app is closed. */
    private static synchronized void save(Context c) {
        JSONArray a = new JSONArray();
        for (Job j : ALL) {
            if (!j.persist || j.cancelled || j.state >= 2) continue;
            try { a.put(j.toJson()); } catch (Exception ignored) { }
        }
        SharedPreferences sp = c.getSharedPreferences(SP, Context.MODE_PRIVATE);
        sp.edit().putString("queue", a.toString()).apply();
    }

    private static void trimAll() {
        // the panel keeps 30 entries; jobs still to do are never dropped
        for (int i = ALL.size() - 1; i >= 0 && ALL.size() > 30; i--) {
            if (ALL.get(i).state >= 2) ALL.remove(i);
        }
    }

    private static boolean isLocal(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h == null || h.equals("127.0.0.1") || h.equals("localhost") || h.equals("::1");
        } catch (Exception e) {
            return true;
        }
    }

    private static String emptyToNull(String s) { return s == null || s.isEmpty() ? null : s; }

    // ------------------------------------------------------------------ files

    private boolean exists(Uri u) {
        try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(u, "r")) {
            return pfd != null;
        } catch (Exception e) {
            return false;
        }
    }

    private long sizeOf(Uri u) {
        try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(u, "r")) {
            return pfd == null ? 0 : Math.max(0, pfd.getStatSize());
        } catch (Exception e) {
            return 0;
        }
    }

    /** Opens the target to add to it ("wa") or to write it from the start ("wt", else "w"). */
    private OutputStream openOut(Uri target, boolean append) throws Exception {
        ContentResolver cr = getContentResolver();
        OutputStream o;
        if (append) {
            o = cr.openOutputStream(target, "wa");
        } else {
            try { o = cr.openOutputStream(target, "wt"); }
            catch (Exception e) { o = cr.openOutputStream(target, "w"); }
        }
        if (o == null) throw new Exception("Không mở được file đích");
        return o;
    }

    private static void deleteTarget(Context c, Job j) {
        if (j.target == null) return;
        try { c.getContentResolver().delete(Uri.parse(j.target), null, null); } catch (Exception ignored) { }
        try {
            Uri u = Uri.parse(j.target);
            if ("file".equals(u.getScheme()) && u.getPath() != null) //noinspection ResultOfMethodCallIgnored
                new File(u.getPath()).delete();
        } catch (Exception ignored) { }
        j.target = null;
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
}
