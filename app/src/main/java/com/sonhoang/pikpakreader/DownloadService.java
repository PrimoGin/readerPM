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
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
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
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Iterator;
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
 * <li>"Tải về": saves files into the folder chosen in Settings (or Download/PikPak). Several files
 * at once (Settings), each over several connections when the server allows it ({@link MultiGet}).
 * HLS videos are saved piece by piece ({@link HlsGrab}); a picture file and a sound file found by
 * yt-dlp are saved and joined ({@link Mux}). Jobs are kept on disk, so after the app was closed
 * they carry on from where they stopped next time it opens (PikPak gets a fresh link; every part
 * carries on with a Range request).</li>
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
    private static final int MAX_TRIES = 8;
    private static final String ACTION_STOP_ALL = "stop_all", ACTION_STOP_SUBS = "stop_subs";
    /** "Dịch bằng…" on the notification of a finished subtitle: extras "sub" (the file) and "groq". */
    static final String ACTION_TRANSLATE = "translate_sub";

    /** "" a file; "hls" an HLS stream (url, url2 = its separate sound); "av" picture url + sound url2 joined. */
    static final String KIND_FILE = "", KIND_HLS = "hls", KIND_AV = "av";

    /** One download; also read by the in-app progress panel ({@link Transfers}). */
    public static class Job {
        String uid = UUID.randomUUID().toString();
        String url, cacheKey, name, referer, cookie, ua;
        String kind = KIND_FILE;
        /** Second address: the sound of an HLS stream or of a yt-dlp video. */
        String url2;
        /** "mp3", "opus" or "flac": the saved sound is re-encoded by ffmpeg; null keeps it as it is. */
        String conv;
        /** Extra request headers (yt-dlp gives some per site). */
        JSONObject headers;
        /** PikPak file id: lets a resumed job ask for a fresh link (links expire after a few hours). */
        String fileId;
        /** The file being written (content uri), kept so a stopped job can carry on. */
        String target;
        /** Kept on disk so it can carry on after the app was closed. */
        boolean persist;
        int tries;
        /** "av": 0 picture, 1 sound, 2 joining. "hls": 0 picture, 1 sound, 2 joining. */
        int stage;
        /** HLS: stopped because its link ran out; what was saved is kept for a new link to the same film. */
        boolean expired;
        /** HLS: the link was changed, so one saved piece is compared with it first. */
        boolean check;
        /** HLS: how many pieces its playlist has (0 not known yet), so a new link can be told to be the same film. */
        int segs;
        /** HLS: seconds of the film the server no longer had (left out). */
        int missing;
        /** Times the page was opened again in the background for a new link since the job last moved on. */
        int pageTries;
        /** Parts of a several-connection download and how far each has come. */
        List<MultiGet.Part> parts;
        long size;
        public volatile long done, speed;
        /** 0 queued (or paused), 1 running, 2 done, 3 failed, 4 cancelled */
        public volatile int state;
        public volatile boolean paused, cancelled;
        /** Given up from its row ("Bỏ tải"): leaves the list once it has stopped. */
        public volatile boolean dropped;
        public volatile String error = "";
        /** What the job is doing when it is more than saving bytes ("Đang ghép hình và tiếng"). */
        public volatile String note = "";
        /** Connections working on it right now (1 for a plain download). */
        public volatile int conns;
        long lastAt, lastBytes;
        /** HLS: how fast the server lets it ask, kept across tries (not saved: a new start begins at full speed). */
        transient HlsGrab.Gate gate;
        /** Why it waits, shown on its row until {@link #saidUntil}. */
        transient volatile String said;
        transient volatile long saidUntil;
        public String name() { return name; }
        public long size() { return size; }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("uid", uid);
            o.put("url", url == null ? "" : url);
            o.put("url2", url2 == null ? "" : url2);
            o.put("kind", kind == null ? "" : kind);
            o.put("conv", conv == null ? "" : conv);
            o.put("headers", headers == null ? new JSONObject() : headers);
            o.put("cacheKey", cacheKey == null ? "" : cacheKey);
            o.put("name", name == null ? "" : name);
            o.put("referer", referer == null ? "" : referer);
            o.put("cookie", cookie == null ? "" : cookie);
            o.put("ua", ua == null ? "" : ua);
            o.put("fileId", fileId == null ? "" : fileId);
            o.put("target", target == null ? "" : target);
            o.put("size", size);
            o.put("tries", tries);
            o.put("stage", stage);
            o.put("expired", expired);
            o.put("check", check);
            o.put("segs", segs);
            o.put("parts", MultiGet.Part.toJson(parts));
            o.put("paused", paused);
            return o;
        }

        static Job fromJson(JSONObject o) {
            Job j = new Job();
            j.uid = o.optString("uid", j.uid);
            j.url = emptyToNull(o.optString("url"));
            j.url2 = emptyToNull(o.optString("url2"));
            j.kind = o.optString("kind", "");
            j.conv = emptyToNull(o.optString("conv"));
            j.headers = o.optJSONObject("headers");
            j.cacheKey = emptyToNull(o.optString("cacheKey"));
            j.name = o.optString("name", "file");
            j.referer = emptyToNull(o.optString("referer"));
            j.cookie = emptyToNull(o.optString("cookie"));
            j.ua = emptyToNull(o.optString("ua"));
            j.fileId = emptyToNull(o.optString("fileId"));
            j.target = emptyToNull(o.optString("target"));
            j.size = o.optLong("size", 0);
            j.tries = o.optInt("tries", 0);
            j.stage = o.optInt("stage", 0);
            j.expired = o.optBoolean("expired", false);
            j.check = o.optBoolean("check", false);
            j.segs = o.optInt("segs", 0);
            j.parts = MultiGet.Part.fromJson(o.optJSONArray("parts"));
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
    /** Download threads running (up to the number of files at once chosen in Settings). */
    private static int workers = 0;
    private static volatile boolean restored = false;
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

    /** A web page's file, fetched with that page's referer/cookie like the browser would. */
    public static void enqueueWeb(Context c, String url, String name, String referer, String cookie, String ua) {
        enqueueWeb(c, url, name, referer, cookie, ua, 0);
    }

    public static void enqueueWeb(Context c, String url, String name, String referer, String cookie, String ua, long size) {
        Job j = new Job();
        j.url = url;
        j.name = name;
        j.referer = referer;
        j.cookie = cookie;
        j.ua = ua;
        j.size = size;
        j.persist = !isLocal(url);
        start(c, j);
    }

    /** An HLS video (its playlist, and the playlist of its separate sound when there is one). */
    public static void enqueueHls(Context c, String playlist, String audioPlaylist, String name, String referer,
                                  String cookie, String ua) {
        enqueueHls(c, playlist, audioPlaylist, name, referer, cookie, ua, null);
    }

    /** {@code headers}: extra request headers (yt-dlp gives some per site). */
    public static void enqueueHls(Context c, String playlist, String audioPlaylist, String name, String referer,
                                  String cookie, String ua, JSONObject headers) {
        // the same film from the same page, stopped because its link ran out: carry on with the new link
        for (Job x : ALL) {
            if (!x.expired || !x.paused || x.state != 0 || !KIND_HLS.equals(x.kind)
                    || !java.util.Objects.equals(x.name, name) || !java.util.Objects.equals(x.referer, referer)
                    || (x.url2 == null) != (audioPlaylist == null)) continue;
            x.url = playlist;
            x.url2 = audioPlaylist;
            x.cookie = cookie;
            x.ua = ua;
            if (headers != null) x.headers = headers;
            x.check = true;
            resume(x);
            return;
        }
        Job j = new Job();
        j.kind = KIND_HLS;
        j.url = playlist;
        j.url2 = audioPlaylist;
        j.name = name;
        j.referer = referer;
        j.cookie = cookie;
        j.ua = ua;
        j.headers = headers;
        j.persist = true;
        start(c, j);
    }

    /** A picture file and a sound file (from yt-dlp) saved and joined into one video. */
    public static void enqueueAv(Context c, String video, String audio, String name, JSONObject headers,
                                 String referer, String cookie) {
        enqueueAv(c, video, audio, name, headers, referer, cookie, null);
    }

    /** As above; conv "mp3", "opus" or "flac" re-encodes the sound with ffmpeg once it is saved. */
    public static void enqueueAv(Context c, String video, String audio, String name, JSONObject headers,
                                 String referer, String cookie, String conv) {
        Job j = new Job();
        j.conv = conv;
        j.kind = KIND_AV;
        j.url = video;
        j.url2 = audio;
        j.name = name;
        j.headers = headers;
        j.referer = referer;
        j.cookie = cookie;
        j.persist = true;
        start(c, j);
    }

    /** One file with extra headers (yt-dlp's single-file formats). */
    public static void enqueueWithHeaders(Context c, String url, String name, JSONObject headers, String referer,
                                          String cookie, long size) {
        Job j = new Job();
        j.url = url;
        j.name = name;
        j.headers = headers;
        j.referer = referer;
        j.cookie = cookie;
        j.size = size;
        j.persist = true;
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
     * of the app; call it from a screen in the foreground). Paused ones stay paused.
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
        int going = 0;
        for (Job j : back) if (!j.paused) { QUEUE.add(j); going++; }
        if (going > 0) {
            Island.show("Tải tiếp " + going + " file chưa xong", true);
            kick(c);
        }
    }

    /** Stops a download for now; it keeps what it has and carries on with {@link #resume}. */
    public static void pause(Job j) {
        if (j.state >= 2) return;
        j.paused = true;
        if (j.state == 0) {
            QUEUE.remove(j);
            j.speed = 0;
            Context c = App.MAIN_CONTEXT;
            if (c != null) save(c);
        }
    }

    public static void resume(Job j) {
        if (j.state >= 2 || !j.paused) return;
        j.paused = false;
        j.expired = false;
        j.tries = 0;
        j.pageTries = 0;
        j.error = "";
        if (j.state == 0 && !QUEUE.contains(j)) QUEUE.add(j);
        Context c = App.MAIN_CONTEXT;
        if (c != null) { save(c); kick(c); }
    }

    /** "Dừng hết": pauses every download (each carries on from where it was with Tiếp tục). */
    public static void pauseAll() {
        for (Job j : ALL) if (j.state <= 1) pause(j);
    }

    public static void resumeAll() {
        for (Job j : ALL) if (j.state <= 1 && j.paused) resume(j);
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
        boolean wasPaused = j.paused;
        j.paused = false;
        if (j.state == 0) {
            j.state = 4;
            QUEUE.remove(j);
            Context c = App.MAIN_CONTEXT;
            if (c != null) {
                deleteTarget(c, j);
                HlsGrab.clean(tmpDir(c, j));
                save(c);
            }
        }
        if (wasPaused) j.speed = 0;
    }

    /** Remove finished/failed/cancelled entries from the panel. */
    /** "Bỏ tải" on a row, as the iPhone app: stops it, throws away what was saved, and takes the row off the list. */
    public static void discard(Job j) {
        j.dropped = true;
        if (j.state < 2) cancel(j);
        if (j.state >= 2) remove(j);
    }

    /** Takes a stopped row off the list (a saved file stays where it is). */
    public static void remove(Job j) {
        if (j.state < 2) return;
        ALL.remove(j);
        Context c = App.MAIN_CONTEXT;
        if (c != null) { DlLog.delete(DlLog.file(c.getFilesDir(), j.uid)); save(c); }
    }

    public static void clearFinished() {
        Context c = App.MAIN_CONTEXT;
        for (Job j : ALL) if (j.state >= 2) {
            ALL.remove(j);
            if (c != null) DlLog.delete(DlLog.file(c.getFilesDir(), j.uid));
        }
    }

    /** Where files go, for display. */
    public static String folderName(Context c) {
        String t = Prefs.downloadTree(c);
        if (t.isEmpty()) return "Download/PikPak";
        String id = DocumentsContract.getTreeDocumentId(Uri.parse(t));
        return id.replaceFirst("^primary:", "").replaceFirst("^([0-9A-F-]+):", "Thẻ nhớ/$1/")
                .replaceFirst("^$", "Bộ nhớ trong");
    }

    /** Files saved and waiting, for the notification: {running, waiting, paused}. */
    static int[] counts() {
        int run = 0, wait = 0, pause = 0;
        for (Job j : ALL) {
            if (j.state > 1 || j.cancelled) continue;
            if (j.paused) pause++;
            else if (j.state == 1) run++;
            else wait++;
        }
        return new int[]{run, wait, pause};
    }

    /** Every job the list knows (running, paused, saved for later), so cleaning leaves their pieces alone. */
    static java.util.Set<String> knownUids(Context c) {
        java.util.Set<String> u = new java.util.HashSet<>();
        for (Job j : ALL) u.add(j.uid);
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences(SP, Context.MODE_PRIVATE).getString("queue", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) u.add(o.optString("uid", ""));
            }
        } catch (Exception ignored) { }
        return u;
    }

    /** Pieces left by downloads no longer in the list. */
    static List<File> orphanTmp(Context c) {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        List<File> out = new ArrayList<>();
        File[] fs = new File(base, "dl-tmp").listFiles();
        if (fs == null) return out;
        java.util.Set<String> keep = knownUids(c);
        for (File d : fs) if (!keep.contains(d.getName())) out.add(d);
        return out;
    }

    /** A temporary folder of the app for a job's pieces (HLS, picture and sound before joining). */
    static File tmpDir(Context c, Job j) {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        return new File(new File(base, "dl-tmp"), j.uid);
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
        if (intent != null && ACTION_STOP_ALL.equals(intent.getAction())) {
            pauseAll();
            Island.show("Đã dừng hết, bấm Tiếp tục trong Đang tải để tải tiếp", true);
        }
        if (intent != null && ACTION_STOP_SUBS.equals(intent.getAction())) {
            WholeSub.stopAll();
            SubTranslate.stopAll();
        }
        if (intent != null && ACTION_TRANSLATE.equals(intent.getAction()) && intent.getStringExtra("sub") != null) {
            getSystemService(NotificationManager.class).cancel(intent.getIntExtra("note", 0));
            SubTranslate.start(this, new File(intent.getStringExtra("sub")), intent.getBooleanExtra("groq", false));
        }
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

    /** Starts download threads while jobs wait (up to the number at once), and the notification ticker. */
    private void wakeUp() {
        synchronized (LOCK) {
            int max = Math.max(1, Prefs.dlParallel(this));
            while (workers < max && hasWaiting()) {
                workers++;
                new Thread(this::work, "pikpak-download").start();
            }
            if (!ticking) {
                ticking = true;
                new Thread(this::tick, "bg-ticker").start();
            }
        }
    }

    private static boolean hasWaiting() {
        for (Job j : QUEUE) if (!j.paused && !j.cancelled) return true;
        return false;
    }

    /** Stops the service once no download and no held work is left. */
    private boolean stopIfIdle() {
        synchronized (LOCK) {
            if (workers > 0 || hasWaiting() || activeHolds() > 0) return false;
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
            for (Job j : ALL) if (j.state == 1) speed(j);
            try { nm.notify(FG_ID, summary()); } catch (Exception ignored) { }
            long now = System.currentTimeMillis();
            if (now - lastSave > 5000) { save(this); lastSave = now; }          // pause state, progress
            if (now - lastLock > 5 * 60_000) { acquireLocks(); lastLock = now; } // renew the timed wake lock
        }
    }

    /** Bytes per second over the last couple of seconds. */
    private static void speed(Job j) {
        long now = System.currentTimeMillis();
        if (j.lastAt == 0) { j.lastAt = now; j.lastBytes = j.done; return; }
        if (now - j.lastAt < 1500) return;
        long s = Math.max(0, (j.done - j.lastBytes) * 1000 / Math.max(1, now - j.lastAt));
        j.speed = j.speed == 0 ? s : (j.speed + s * 2) / 3;
        j.lastAt = now;
        j.lastBytes = j.done;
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

    static String jobText(Job j) {
        int pct = j.size > 0 ? (int) Math.min(100, j.done * 100 / j.size) : -1;
        if (j.paused && j.expired) {
            boolean ranOut = j.error == null || j.error.isEmpty() || j.error.contains("hết hạn");
            return "Dừng: " + (ranOut ? "có thể link hết hạn" : j.error) + " · đã giữ " + App.humanSize(j.done)
                    + (ranOut && j.referer != null && j.referer.startsWith("http") ? " · bấm quả địa cầu mở lại trang, tải lại phim này để tải tiếp" : " · bấm Tiếp tục để thử lại sau");
        }
        if (j.paused) return "Đã tạm dừng · " + App.humanSize(j.done) + (j.size > 0 ? " / " + App.humanSize(j.size) : "");
        if (j.state == 0 && j.tries > 0) return "Mất kết nối, đang thử lại (lần " + j.tries + "/" + MAX_TRIES + ")";
        String note = j.note == null || j.note.isEmpty() ? "" : j.note + " · ";
        return note + (pct >= 0 ? pct + "% · " : "") + App.humanSize(j.done)
                + (j.size > 0 ? " / " + App.humanSize(j.size) : "")
                + (j.speed > 0 ? " · " + App.humanSize(j.speed) + "/s" : "")
                + (j.conns > 1 ? " · " + j.conns + " luồng" : "");
    }

    /** One notification for everything that runs: the files being saved and the held work. */
    private Notification summary() {
        List<String[]> lines = new ArrayList<>();
        List<Integer> pcts = new ArrayList<>();
        long totalSpeed = 0;
        int running = 0;
        for (Job j : ALL) {
            if (j.cancelled || j.paused) continue;
            boolean retrying = j.state == 0 && j.tries > 0;
            if (j.state != 1 && !retrying) continue;
            if (j.state == 1) { running++; totalSpeed += j.speed; }
            lines.add(new String[]{j.name, jobText(j)});
            pcts.add(j.size > 0 ? (int) Math.min(100, j.done * 100 / j.size) : -1);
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
        int[] cnt = counts();
        int waiting = 0;
        for (Job q : QUEUE) if (!q.cancelled && !q.paused && q.state == 0 && q.tries == 0) waiting++;

        NotificationCompat.Builder nb = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setContentIntent(panelIntent());
        if (cnt[0] + cnt[1] > 0) {
            nb.addAction(android.R.drawable.ic_media_pause, "Dừng hết",
                    command(this, 9, new Intent(this, DownloadService.class).setAction(ACTION_STOP_ALL)));
        }
        if (WholeSub.busy() || SubTranslate.busy())
            nb.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dừng phụ đề",
                    command(this, 10, new Intent(this, DownloadService.class).setAction(ACTION_STOP_SUBS)));
        if (lines.isEmpty()) {
            nb.setContentTitle(waiting > 0 ? "Đang chờ tải " + waiting + " file" : "Đang chuẩn bị…");
            nb.setProgress(100, 0, true);
        } else {
            String[] first = lines.get(0);
            int pct = pcts.get(0);
            if (lines.size() == 1) {
                nb.setContentTitle(first[0]).setContentText(first[1]);
            } else {
                String head = running > 0
                        ? "Đang tải " + running + " file" + (totalSpeed > 0 ? " · " + App.humanSize(totalSpeed) + "/s" : "")
                        : "Đang chạy nền · " + lines.size() + " việc";
                nb.setContentTitle(head).setContentText(first[0] + " · " + first[1]);
                NotificationCompat.InboxStyle st = new NotificationCompat.InboxStyle();
                st.setBigContentTitle(head);
                for (String[] l : lines) st.addLine(l[0] + " · " + l[1]);
                nb.setStyle(st);
            }
            nb.setProgress(100, Math.max(0, pct), pct < 0);
            if (waiting > 0) nb.setSubText("Chờ tải: " + waiting);
        }
        return nb.build();
    }

    /** A button of a notification that tells this service to do something. */
    static PendingIntent command(Context c, int id, Intent i) {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        return Build.VERSION.SDK_INT >= 26 ? PendingIntent.getForegroundService(c, id, i, flags) : PendingIntent.getService(c, id, i, flags);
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

    // ------------------------------------------------------------------ the download threads

    private static Job nextJob() {
        synchronized (QUEUE) {
            for (Iterator<Job> it = QUEUE.iterator(); it.hasNext(); ) {
                Job j = it.next();
                if (j.cancelled) { it.remove(); continue; }
                if (j.paused) { it.remove(); continue; }
                it.remove();
                return j;
            }
            return null;
        }
    }

    private void work() {
        try {
            Job j;
            while ((j = nextJob()) != null) {
                if (j.cancelled) { j.state = 4; deleteTarget(this, j); HlsGrab.clean(tmpDir(this, j)); save(this); continue; }
                if (!run(j)) continue;
                // network trouble: wait for the network and a little more, then carry on from where it stopped
                long until = System.currentTimeMillis() + Math.min(30_000L, 4_000L * j.tries);
                while (!j.cancelled && !j.paused && (System.currentTimeMillis() < until || !online())) {
                    try { Thread.sleep(1000); } catch (InterruptedException e) { break; }
                }
                if (j.cancelled) { j.state = 4; deleteTarget(this, j); HlsGrab.clean(tmpDir(this, j)); save(this); continue; }
                if (j.paused) { j.state = 0; save(this); continue; }
                QUEUE.add(j);   // back in line (others may go first)
            }
        } finally {
            synchronized (LOCK) {
                workers--;
                if (instance == this) wakeUp();
            }
        }
    }

    private boolean online() {
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    /** Thrown for network trouble: the job is tried again and carries on where it stopped. */
    private static class NetError extends Exception {
        NetError(Exception cause) { super(cause.getMessage(), cause); }
        NetError(String m) { super(m); }
    }

    /** What a failed try of {@code j} leads to (see {@link RetryRule}); sets its tries. */
    static int afterFailure(Job j, boolean net, boolean progressed, boolean online, boolean hlsWithPieces) {
        int[] r = RetryRule.after(j.tries, MAX_TRIES, net, progressed, online, hlsWithPieces);
        if (progressed) j.pageTries = 0;
        j.tries = r[1];
        return r[0];
    }

    /** Saves one job; returns true when it should be tried again (network trouble). */
    private boolean run(Job j) {
        if (j.cancelled) { j.state = 4; deleteTarget(this, j); save(this); return false; }
        if (j.paused) { j.state = 0; save(this); return false; }
        j.state = 1;
        j.lastAt = 0;
        j.speed = 0;
        j.conns = 1;
        long before = j.done;
        int id = NEXT_ID.incrementAndGet();
        NotificationManager nm = getSystemService(NotificationManager.class);
        try {
            Uri target = j.target == null ? null : Uri.parse(j.target);
            if (target == null || !exists(target)) {
                if (target != null) j.parts = null;   // the file is gone: its parts too
                target = create(j.name);
                j.target = target.toString();
                save(this);
            }
            long done;
            if (KIND_HLS.equals(j.kind)) {
                log(j, "lượt mới · đã có " + App.humanSize(j.done) + " · đặt " + Prefs.dlConnections(this) + " luồng · "
                        + (online() ? "có mạng" : "mất mạng") + " · gửi " + sendsText(j, false));
                done = runHls(j, target);
            }
            else if (KIND_AV.equals(j.kind)) done = runAv(j, target);
            else done = runFile(j, target);
            finishPending(target);
            HlsGrab.clean(tmpDir(this, j));
            j.done = done;
            j.size = Math.max(j.size, done);
            j.note = j.missing > 0 ? "thiếu khoảng " + j.missing + " giây máy chủ không còn" : "";
            if (KIND_HLS.equals(j.kind)) log(j, "xong: " + App.humanSize(done) + (j.note.isEmpty() ? "" : " · " + j.note));
            j.conns = 0;
            j.speed = 0;
            j.state = 2;
            save(this);
            Island.show("Đã lưu: " + j.name, true);
            nm.notify(id, new NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Đã lưu: " + j.name)
                    .setContentText(App.humanSize(done) + " · " + folderName(this) + (j.note.isEmpty() ? "" : " · " + j.note))
                    .setContentIntent(panelIntent())
                    .setAutoCancel(true)
                    .build());
            return false;
        } catch (Exception e) {
            j.conns = 0;
            j.speed = 0;
            if (j.cancelled) {
                j.state = 4;
                deleteTarget(this, j);
                HlsGrab.clean(tmpDir(this, j));
                save(this);
                return false;
            }
            if (e instanceof MultiGet.Paused || j.paused) {
                // keep everything: Tiếp tục carries on from here
                j.state = 0;
                save(this);
                return false;
            }
            boolean net = e instanceof NetError || e instanceof MultiGet.Retry || e instanceof IOException;
            int next = afterFailure(j, net, j.done > before, online(), KIND_HLS.equals(j.kind) && holdsPieces(this, j));
            if (KIND_HLS.equals(j.kind)) log(j, "lượt hỏng: " + App.errorText(e) + " · tải thêm " + App.humanSize(Math.max(0, j.done - before))
                    + " · " + (next == RetryRule.AGAIN ? "thử lại (lượt " + j.tries + "/" + MAX_TRIES + ")" : next == RetryRule.HOLD ? "dừng, giữ phần đã tải" : "báo lỗi"));
            if (next == RetryRule.AGAIN) {
                j.state = 0;
                j.error = App.errorText(e);
                save(this);
                return true;
            }
            if (next == RetryRule.HOLD) {
                // the link most likely ran out: keep what was saved (Tiếp tục tries it again, a new link carries on)
                j.expired = true;
                j.paused = true;
                j.state = 0;
                j.note = "";
                j.error = App.errorText(e);
                save(this);
                Island.show("Tải dừng (" + j.error + "): " + j.name + " · phần đã tải vẫn giữ", false);
                return false;
            }
            deleteTarget(this, j);
            HlsGrab.clean(tmpDir(this, j));
            j.state = 3;
            j.note = "";
            j.error = App.errorText(e);
            save(this);
            Island.show("Lưu lỗi: " + j.name, false);
            nm.notify(id, new NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("Lưu lỗi: " + j.name)
                    .setContentText(App.errorText(e))
                    .setContentIntent(panelIntent())
                    .setAutoCancel(true)
                    .build());
            return false;
        }
    }

    // ------------------------------------------------------------------ kinds of download

    /** A plain file: several connections when the server allows it, else one with Range to carry on. */
    private long runFile(Job j, Uri target) throws Exception {
        if (j.cacheKey != null) return copyCached(j, target);
        // a PikPak link may have expired while the job waited: ask for a fresh one
        if (j.fileId != null && (j.tries > 0 || j.parts != null || sizeOf(target) > 0)) {
            try {
                String fresh = App.api(this).getFile(j.fileId).originalLink();
                if (fresh != null && !fresh.isEmpty()) j.url = fresh;
            } catch (Exception ignored) { }
        }
        int want = Prefs.dlConnections(this);
        if (j.parts == null && want > 1 && sizeOf(target) == 0) {
            MultiGet.Probe p = MultiGet.probe(host(j, j.url));
            if (p.size > 0) j.size = p.size;
            int n = p.ranges ? MultiGet.connectionsFor(p.size, want) : 1;
            if (n > 1 && canWriteAnywhere(target)) {
                j.parts = MultiGet.plan(p.size, n);
                save(this);
            }
        }
        if (j.parts != null) {
            j.conns = Math.min(want, Math.max(1, j.parts.size()));
            MultiGet.run(this, target, j.parts, want, 0, host(j, j.url));
            long sum = 0;
            for (MultiGet.Part p : j.parts) sum += p.end - p.start;
            return sum;
        }
        return single(j, target, j.url);
    }

    /** Whether the target can be written at any place (needed for several connections). */
    private boolean canWriteAnywhere(Uri target) {
        try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(target, "rw")) {
            return pfd != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** A connection for {@code url} with the job's headers; from/to -1 = the whole file. */
    private static HttpURLConnection openRange(Job j, String url, long from, long to) throws IOException {
        return openRange(j, url, from, to, false);
    }

    /** A file of a web page (not PikPak, not the NAS): fetched the way the in-app browser fetches it. */
    static boolean web(Job j) {
        return j.referer != null && j.referer.startsWith("http") && (j.headers == null || !j.headers.has("Authorization"));
    }

    /** {@code bare}: without the page's name (Referer, Origin), for stores that refuse requests naming another site. */
    private static HttpURLConnection openRange(Job j, String url, long from, long to, boolean bare) throws IOException {
        return openRange(j, url, from, to, bare, false);
    }

    /** Whether the requests of {@code j} go through the packet-splitting proxy (a web film, the setting on). */
    static boolean split(Job j) {
        return web(j) && App.MAIN_CONTEXT != null && Prefs.webFrag(App.MAIN_CONTEXT);
    }

    /** {@code otherRoute}: straight with the phone's DNS when it would go through the proxy (each may reach another server). */
    private static HttpURLConnection openRange(Job j, String url, long from, long to, boolean bare, boolean otherRoute) throws IOException {
        boolean web = web(j);
        URL u = new URL(url);
        HttpURLConnection con;
        // like the browser: through the packet-splitting proxy (and its DNS), so a carrier's block by name passes too
        int frag = !otherRoute && web && "https".equalsIgnoreCase(u.getProtocol()) && App.MAIN_CONTEXT != null ? WebFrag.forDownloads(App.MAIN_CONTEXT) : 0;
        if (frag > 0) con = (HttpURLConnection) u.openConnection(new java.net.Proxy(java.net.Proxy.Type.HTTP,
                new java.net.InetSocketAddress("127.0.0.1", frag)));
        else con = (HttpURLConnection) u.openConnection();
        con.setRequestProperty("User-Agent", j.ua != null && !j.ua.isEmpty() ? j.ua : PikPakApi.USER_AGENT);
        // what a page's player sends (HttpURLConnection's own Accept names a few picture types, which no browser does)
        if (web) con.setRequestProperty("Accept", "*/*");
        if (j.headers != null) {
            for (Iterator<String> it = j.headers.keys(); it.hasNext(); ) {
                String k = it.next();
                if (k.equalsIgnoreCase("Accept-Encoding")) continue;   // the bytes must arrive as they are
                if (bare && (k.equalsIgnoreCase("Origin") || k.equalsIgnoreCase("Referer"))) continue;
                con.setRequestProperty(k, j.headers.optString(k));
            }
        }
        if (!bare && j.referer != null && !j.referer.isEmpty()) {
            con.setRequestProperty("Referer", j.referer);
            // the app's player sends it too: some video servers refuse a request without it
            if (web && (j.headers == null || !j.headers.has("Origin"))) {
                Uri r = Uri.parse(j.referer);
                if (r.getScheme() != null && r.getHost() != null) con.setRequestProperty("Origin", r.getScheme() + "://" + r.getHost());
            }
        }
        // the browser's cookies for this very server, as they are now (a page renews them while it plays)
        String ck = web ? freshCookie(url) : null;
        if (ck == null || ck.isEmpty()) ck = j.cookie;
        if (ck != null && !ck.isEmpty()) con.setRequestProperty("Cookie", ck);
        if (from >= 0) con.setRequestProperty("Range", "bytes=" + from + "-" + (to >= 0 ? String.valueOf(to) : ""));
        con.setConnectTimeout(20000);
        con.setReadTimeout(60000);
        return con;
    }

    /** What the requests of {@code j} carry, for its log: names only, never the values. */
    static String sendsText(Job j, boolean bare) {
        boolean web = web(j);
        List<String> l = new ArrayList<>();
        if (!bare && j.referer != null && !j.referer.isEmpty()) { l.add("Referer"); if (web) l.add("Origin"); }
        if (j.ua != null && !j.ua.isEmpty()) l.add("UA của trang");
        if (j.headers != null && j.headers.length() > 0) {
            List<String> names = new ArrayList<>();
            for (Iterator<String> it = j.headers.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!(bare && (k.equalsIgnoreCase("Origin") || k.equalsIgnoreCase("Referer")))) names.add(k);
            }
            if (!names.isEmpty()) l.add("header của trang (" + String.join(", ", names) + ")");
        }
        String ck = j.cookie != null && !j.cookie.isEmpty() ? "cookie lúc bấm tải" : null;
        if (web) {
            String fresh = j.url == null ? null : freshCookie(j.url);
            if (fresh != null && !fresh.isEmpty()) ck = "cookie của trình duyệt";
        }
        if (ck != null) l.add(ck);
        if (web && WebFrag.port() > 0) l.add("qua tách gói");
        return l.isEmpty() ? "không thêm gì" : String.join(", ", l);
    }

    /** One line in the log of {@code j}. */
    static void log(Job j, String line) {
        Context c = App.MAIN_CONTEXT;
        if (c != null) DlLog.add(DlLog.file(c.getFilesDir(), j.uid), line);
    }

    /** The log of {@code j} to paste: a header (app version, what it saves, from where) and its lines. */
    static String logText(Context c, Job j) {
        String body = DlLog.read(DlLog.file(c.getFilesDir(), j.uid));
        String ver = "";
        try { ver = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception ignored) { }
        return "Nhật ký tải readerPM " + ver + " · " + j.name + "\n"
                + "Danh sách: " + (j.url == null ? "?" : "127.0.0.1".equals(HlsGrab.host(j.url)) || j.url.startsWith("file:") ? WebBrowserActivity.where(j.url) : HlsGrab.safe(j.url)) + (j.referer != null && j.referer.startsWith("http") ? " · trang " + Uri.parse(j.referer).getHost() : "")
                + " · " + j.segs + " mảnh · đặt " + Prefs.dlConnections(c) + " luồng\n" + body;
    }

    static boolean hasLog(Context c, Job j) { return DlLog.file(c.getFilesDir(), j.uid).exists(); }

    private static String freshCookie(String url) {
        try { return android.webkit.CookieManager.getInstance().getCookie(url); } catch (Throwable e) { return null; }
    }

    private MultiGet.Host host(Job j, String url) {
        return new MultiGet.Host() {
            @Override public HttpURLConnection open(long from, long to) throws IOException { return openRange(j, url, from, to); }
            @Override public void progress(long done) throws Exception { step(j, done); }
            @Override public void savePoint() { save(DownloadService.this); }
        };
    }

    /** One connection, adding to what is already in the file when the server allows it. */
    private long single(Job j, Uri target, String url) throws Exception {
        j.conns = 1;
        long have = sizeOf(target);
        OutputStream out = null;
        InputStream in = null;
        HttpURLConnection con = null;
        try {
            try {
                con = openRange(j, url, have > 0 ? have : -1, -1);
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
                out = openOut(target, false);
                con.disconnect();
                have = 0;
                try {
                    con = openRange(j, url, -1, -1);
                    if (con.getResponseCode() >= 400) throw new NetError("Máy chủ trả lỗi " + con.getResponseCode());
                    in = con.getInputStream();
                } catch (IOException ioe) {
                    throw new NetError(ioe);
                }
            }
            byte[] buf = new byte[256 * 1024];
            long done = have;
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
            out.flush();
            return done;
        } finally {
            closeQuietly(out, in, null, con);
        }
    }

    /** A "Tải tạm" video copied out of the cache (fails rather than downloading if bytes are missing). */
    private long copyCached(Job j, Uri target) throws Exception {
        OutputStream out = null;
        CacheDataSource cache = null;
        try {
            out = openOut(target, false);
            DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory();
            CacheDataSource.Factory f = MediaCache.factory(this, http);
            if (f == null) throw new Exception("Bộ nhớ tạm đang tắt");
            f.setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
            cache = f.setUpstreamDataSourceFactory(null).createDataSource();
            cache.open(new DataSpec.Builder()
                    .setUri(Uri.parse("https://offline.pikpak.local/" + j.cacheKey))
                    .setKey(j.cacheKey).build());
            byte[] buf = new byte[256 * 1024];
            long done = 0;
            int n;
            while ((n = cache.read(buf, 0, buf.length)) != -1) {
                if (n == 0) continue;
                out.write(buf, 0, n);
                done += n;
                step(j, done);
            }
            out.flush();
            return done;
        } finally {
            closeQuietly(out, null, cache, null);
        }
    }

    private static boolean holdsPieces(Context c, Job j) {
        File dir = tmpDir(c, j);
        String[] v = new File(dir, "v").list(), a = new File(dir, "a").list();
        return new File(dir, "video.ts").exists() || v != null && v.length > 0 || a != null && a.length > 0;
    }

    /** An HLS video: its pieces (and its sound's), then one MP4 (or the joined .ts if that fails). */
    private long runHls(Job j, Uri target) throws Exception {
        if (j.gate == null) j.gate = new HlsGrab.Gate(Prefs.dlConnections(this));
        try {
            return hlsOnce(j, target);
        } catch (Exception e) {
            // the list itself is refused when read again: open the page unseen for a new link, carry on with it
            // (iPhone: LinkFinder). Not for refused pieces whose list is unchanged: that is the server, not the link.
            if (j.cancelled || j.paused || !ranOut(e)) throw e;
            if (!web(j) || j.url2 != null || j.segs <= 0 || j.pageTries >= 2) {
                log(j, "link hết hạn, không mở lại trang (" + (!web(j) ? "không có trang" : j.url2 != null ? "hình và tiếng tách riêng"
                        : j.segs <= 0 ? "chưa biết số mảnh" : "đã mở lại 2 lần mà chưa tải thêm được") + ")");
                throw e;
            }
            j.pageTries++;
            j.note = "Link hết hạn, đang mở lại trang để lấy link mới";
            log(j, "mở lại trang ngầm (lần " + j.pageTries + "): " + Uri.parse(j.referer).getHost());
            String fresh = LinkFinder.find(this, j.referer, j.ua, url -> fits(j, url), 45_000);
            j.note = "";
            if (fresh == null) { log(j, "mở lại trang: không thấy link nào đúng phim này trong 45 giây"); throw e; }
            if (fresh.equals(j.url)) {
                // the page plays the very link that is refused here: it did not run out, the server refuses the app
                log(j, "mở lại trang: trang vẫn dùng đúng link cũ, vậy không phải hết hạn mà máy chủ từ chối app");
                j.pageTries = 2;
                Throwable c = e.getCause();
                throw new MultiGet.Retry(c instanceof HlsGrab.Refused ? (HlsGrab.Refused) c : new HlsGrab.Refused(403, 0, false, "danh sách"));
            }
            log(j, "mở lại trang: có link mới " + HlsGrab.safe(fresh) + ", một mảnh đã tải khớp, tải tiếp");
            j.url = fresh;
            j.check = true;
            save(this);
            return hlsOnce(j, target);
        }
    }

    /** The playlist itself was refused when read again: its link ran out. */
    private static boolean ranOut(Throwable e) {
        for (int i = 0; e != null && i < 4; i++, e = e.getCause()) if (e instanceof HlsGrab.Expired) return true;
        return false;
    }

    /** The network calls of one job. */
    private static HlsGrab.Net net(Job j) {
        return new HlsGrab.Net() {
            @Override public HttpURLConnection open(String u, long from, long len) throws IOException {
                return openRange(j, u, from, from >= 0 && len > 0 ? from + len - 1 : -1, false);
            }
            @Override public HttpURLConnection bare(String u, long from, long len) throws IOException {
                return openRange(j, u, from, from >= 0 && len > 0 ? from + len - 1 : -1, true);
            }
            @Override public String sends(boolean bare) { return sendsText(j, bare); }
            @Override public HttpURLConnection open(String u, long from, long len, int way) throws IOException {
                return openRange(j, u, from, from >= 0 && len > 0 ? from + len - 1 : -1, (way & HlsGrab.BARE) != 0, (way & HlsGrab.ROUTE) != 0);
            }
            @Override public int routes() { return split(j) ? 2 : 1; }
            @Override public String routeName(int route) { return split(j) == (route == 0) ? "qua tách gói" : "đi thẳng"; }
            @Override public String ip(String host, int way) {
                if (split(j) == ((way & HlsGrab.ROUTE) == 0)) return "";   // through the proxy: its own DNS
                try { return java.net.InetAddress.getByName(host).getHostAddress(); } catch (Exception e) { return "không phân giải được"; }
            }
        };
    }

    /**
     * Whether a link the page gave again is the film being saved: as many pieces, and a piece already saved comes
     * back the same (another film or another quality would not). A master list: the quality that fits.
     */
    private boolean fits(Job j, String url) {
        try {
            HlsGrab.Net net = net(j);
            File pieces = new File(tmpDir(this, j), "v");
            String[] got = HlsGrab.fetch(net, url);
            List<String> tries = new ArrayList<>();
            if (got[0].contains("#EXT-X-STREAM-INF")) for (HlsGrab.Variant v : HlsGrab.variantsOf(got[0], got[1])) tries.add(v.url);
            else tries.add(url);
            for (String t : tries) {
                HlsGrab.Media m = HlsGrab.media(net, t);
                if (m.live || m.segs.size() != j.segs) {
                    log(j, "mở lại trang: " + HlsGrab.safe(t) + " không đúng phim (" + (m.live ? "phát trực tiếp" : m.segs.size() + " mảnh, cần " + j.segs) + ")");
                    continue;
                }
                int same = HlsGrab.compare(net, m, pieces);
                if (same == 1) { j.cookie = freshCookie(t); return true; }
                log(j, "mở lại trang: " + HlsGrab.safe(t) + (same == 0 ? " có mảnh khác phần đã tải" : " không có mảnh nào để so"));
            }
        } catch (Exception e) {
            log(j, "mở lại trang: thử link trang đưa bị lỗi: " + e.getMessage());
        }
        return false;
    }

    private long hlsOnce(Job j, Uri target) throws Exception {
        File dir = tmpDir(this, j);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        HlsGrab.Net net = net(j);
        int conns = Prefs.dlConnections(this);
        File video = new File(dir, "video.ts"), audio = new File(dir, "audio.ts");
        if (j.gate != null) j.gate.clear();   // a pause the server asked for is still running
        if (j.stage == 0 && !video.exists()) {
            HlsGrab.Media m = HlsGrab.media(net, j.url);
            if (m.live) {
                if (!Ffmpeg.available(this)) throw new Exception("Đây là luồng phát trực tiếp, bản app này không có ffmpeg để ghi");
                return runLive(j, target, dir);
            }
            j.segs = m.segs.size();
            String url = j.url;
            grabTo(j, net, m, new File(dir, "v"), video, conns, j.url2 == null ? "" : "Hình", () -> HlsGrab.media(net, url));
            HlsGrab.clean(new File(dir, "v"));
        }
        if (j.url2 != null && !audio.exists()) {
            j.stage = 1;
            HlsGrab.Media m = HlsGrab.media(net, j.url2);
            String url = j.url2;
            grabTo(j, net, m, new File(dir, "a"), audio, conns, "Tiếng", () -> HlsGrab.media(net, url));
            HlsGrab.clean(new File(dir, "a"));
        }
        j.stage = 2;
        List<File> in = new ArrayList<>();
        in.add(video);
        if (audio.exists()) in.add(audio);
        return joinInto(j, in, target, video);
    }

    private void grabTo(Job j, HlsGrab.Net net, HlsGrab.Media m, File pieces, File out, int conns, String what,
                        HlsGrab.Renew renew) throws Exception {
        if (j.check) {
            if (!HlsGrab.same(net, m, pieces)) HlsGrab.clean(pieces);
            j.check = false;
        }
        j.conns = Math.min(conns, m.segs.size());
        File tmp = new File(out.getPath() + ".part");
        String tag = what.isEmpty() ? "" : what + ": ";
        int lost = HlsGrab.grab(net, m, pieces, tmp, conns, renew, new HlsGrab.Step() {
            @Override public void at(int segs, int total, long bytes) throws Exception {
                String why = j.said != null && System.currentTimeMillis() < j.saidUntil ? j.said + " · " : "";
                j.note = why + (what.isEmpty() ? "" : what + " · ") + "mảnh " + segs + "/" + total;
                j.size = segs > 0 ? bytes * total / segs : 0;
                if (j.gate != null) j.conns = Math.min(j.gate.allowed(), m.segs.size());
                step(j, bytes);
            }
            @Override public void say(String text, long ms) {
                j.said = text;
                j.saidUntil = System.currentTimeMillis() + ms + 4000;
            }
            @Override public void log(String line) { DownloadService.log(j, tag + line); }
        }, j.gate);
        if (lost > 0 && m.seconds > 0) j.missing = Math.max(j.missing, (int) Math.ceil(lost * m.seconds / m.segs.size()));
        if (!tmp.renameTo(out)) throw new IOException("Không ghi được file tạm");
    }

    /** A picture file and a sound file (yt-dlp): each over several connections, then joined. */
    private long runAv(Job j, Uri target) throws Exception {
        File dir = tmpDir(this, j);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File video = new File(dir, "video.bin"), audio = new File(dir, "audio.bin");
        if (j.stage == 0) {
            fetchTo(j, j.url, video, j.url2 == null ? "" : "Hình");
            j.stage = 1;
            j.parts = null;
            save(this);
        }
        if (j.stage == 1 && j.url2 != null) {
            fetchTo(j, j.url2, audio, "Tiếng");
            j.stage = 2;
            j.parts = null;
            save(this);
        }
        j.stage = 2;
        List<File> in = new ArrayList<>();
        in.add(video);
        if (j.url2 != null) in.add(audio);
        return joinInto(j, in, target, null);
    }

    /** One file of the app's own (a temporary file), several connections, YouTube-sized requests. */
    private void fetchTo(Job j, String url, File out, String what) throws Exception {
        j.note = what;
        //noinspection ResultOfMethodCallIgnored
        out.createNewFile();
        Uri u = Uri.fromFile(out);
        int want = Prefs.dlConnections(this);
        if (j.parts == null) {
            MultiGet.Probe p = MultiGet.probe(host(j, url));
            j.size = Math.max(0, p.size);
            if (p.ranges) j.parts = MultiGet.plan(p.size, MultiGet.connectionsFor(p.size, want));
            save(this);
        }
        if (j.parts == null) {
            // no parts possible: one connection, from the start
            //noinspection ResultOfMethodCallIgnored
            out.delete();
            //noinspection ResultOfMethodCallIgnored
            out.createNewFile();
            single(j, u, url);
            return;
        }
        long sz = 0;
        for (MultiGet.Part p : j.parts) sz = Math.max(sz, p.end);
        j.size = sz;
        j.conns = Math.min(want, j.parts.size());
        MultiGet.run(this, u, j.parts, want, 10L * 1024 * 1024, host(j, url));
    }

    /**
     * Joins the inputs into the target (MP4/WebM/MKV): with ffmpeg when this APK has it (it copies,
     * never re-encodes, and copes with more codecs and broken HLS pieces), else, or if it fails, with
     * MediaMuxer. A sound to convert (MP3/Opus/FLAC) needs ffmpeg. An HLS recording that cannot be
     * joined at all stays .ts.
     */
    private long joinInto(Job j, List<File> in, Uri target, File fallbackTs) throws Exception {
        j.conns = 0;
        j.speed = 0;
        if (j.conv != null) {
            if (!Ffmpeg.available(this)) throw new Exception("Bản app này không có ffmpeg để đổi sang " + j.conv.toUpperCase(Locale.ROOT));
            File out = new File(tmpDir(this, j), "out." + j.conv);
            ffmpeg(j, Ffmpeg.audioArgs(in.get(0), out, j.conv), "Đang đổi sang " + j.conv.toUpperCase(Locale.ROOT));
            return copyInto(out, target);
        }
        if (Ffmpeg.available(this)) {
            File out = new File(tmpDir(this, j), "out.bin");
            try {
                ffmpeg(j, Ffmpeg.joinArgs(in, out, Ffmpeg.formatFor(j.name)),
                        in.size() > 1 ? "Đang ghép hình và tiếng" : "Đang chuyển sang " + extOf(j.name));
                return copyInto(out, target);
            } catch (Ffmpeg.Failed e) {
                android.util.Log.w("DownloadService", "ffmpeg join failed, trying MediaMuxer", e);
                //noinspection ResultOfMethodCallIgnored
                out.delete();
            }
        }
        j.note = in.size() > 1 ? "Đang ghép hình và tiếng" : "Đang chuyển sang MP4";
        try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(target, "rwt")) {
            if (pfd == null) throw new IOException("Không mở được file đích");
            Mux.join(in, pfd.getFileDescriptor(), (us, total) -> {
                if (j.cancelled) throw new Exception("Đã huỷ");
                if (total > 0) j.note = (in.size() > 1 ? "Đang ghép hình và tiếng " : "Đang chuyển sang MP4 ")
                        + Math.min(100, us * 100 / total) + "%";
            });
        } catch (Exception e) {
            if (j.cancelled || fallbackTs == null || in.size() > 1) throw e;
            // keep the HLS recording as it is (.ts plays in VLC and most players)
            android.util.Log.w("DownloadService", "remux failed, keeping .ts", e);
            deleteTarget(this, j);
            String base = j.name.replaceAll("(?i)\\.(mp4|mkv|webm|m4v|mov)$", "");
            j.name = base + ".ts";
            Uri t2 = create(j.name);
            j.target = t2.toString();
            try (OutputStream o = openOut(t2, false); InputStream i = new FileInputStream(fallbackTs)) {
                byte[] b = new byte[256 * 1024];
                int n;
                while ((n = i.read(b)) > 0) o.write(b, 0, n);
            }
            finishPending(t2);
            return fallbackTs.length();
        }
        return sizeOf(target);
    }

    /** Runs ffmpeg for a job, showing how far it is; cancel ends it at once. */
    private void ffmpeg(Job j, List<String> args, String what) throws Exception {
        j.note = what;
        Ffmpeg.run(this, args, (us, total, bytes) -> {
            if (j.cancelled) throw new Exception("Đã huỷ");
            j.note = what + (total > 0 ? " " + Math.min(100, us * 100 / total) + "%" : "");
        }, null);
    }

    /** A live HLS stream: ffmpeg records it until Tạm dừng (which here means stop and save) or Huỷ. */
    private long runLive(Job j, Uri target, File dir) throws Exception {
        // every try (after a lost connection, or the app was closed) records into its own piece
        int n = 0;
        while (new File(dir, "rec-" + n + ".ts").exists()) n++;
        File piece = new File(dir, "rec-" + n + ".ts");
        long before = 0;
        for (int i = 0; i < n; i++) before += new File(dir, "rec-" + i + ".ts").length();
        long start = System.currentTimeMillis();
        long base = before;
        j.size = 0;
        Exception failed = null;
        try {
            Ffmpeg.run(this, Ffmpeg.recordArgs(j.url, j.url2, j.ua, j.referer, j.cookie, piece), (us, total, bytes) -> {
                if (j.cancelled) throw new Exception("Đã huỷ");
                long sec = (System.currentTimeMillis() - start) / 1000;
                j.note = "Đang ghi trực tiếp " + String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60)
                        + " · bấm tạm dừng để dừng ghi và lưu";
                j.done = base + bytes;
            }, () -> j.paused || j.cancelled);
        } catch (Exception e) {
            failed = e;
        }
        if (j.cancelled) throw new Exception("Đã huỷ");
        if (failed != null && !j.paused) {
            // the stream ended or the connection dropped: lost connection tries again into a new piece
            if (!online()) throw new NetError(failed.getMessage());
            if (piece.length() == 0 && n == 0) throw failed;
        }
        j.paused = false;
        // join the pieces (.ts can simply follow one another), then one MP4
        File all = new File(dir, "rec-all.ts");
        try (OutputStream o = new FileOutputStream(all)) {
            byte[] b = new byte[256 * 1024];
            for (int i = 0; i <= n; i++) {
                File f = new File(dir, "rec-" + i + ".ts");
                if (!f.exists()) continue;
                try (InputStream in = new FileInputStream(f)) {
                    int r;
                    while ((r = in.read(b)) > 0) o.write(b, 0, r);
                }
            }
        }
        if (all.length() == 0) throw new Exception("Chưa ghi được gì");
        List<File> in = new ArrayList<>();
        in.add(all);
        return joinInto(j, in, target, all);
    }

    /** Copies a finished temporary file into the saved file. */
    private long copyInto(File out, Uri target) throws Exception {
        try (OutputStream o = openOut(target, false); InputStream i = new FileInputStream(out)) {
            byte[] b = new byte[256 * 1024];
            int n;
            while ((n = i.read(b)) > 0) o.write(b, 0, n);
        }
        long len = out.length();
        //noinspection ResultOfMethodCallIgnored
        out.delete();
        return len;
    }

    private static String extOf(String name) {
        int d = name.lastIndexOf('.');
        return d < 0 ? "MP4" : name.substring(d + 1).toUpperCase(Locale.ROOT);
    }

    private static void closeQuietly(OutputStream out, InputStream in, CacheDataSource cache, HttpURLConnection con) {
        try { if (out != null) out.close(); } catch (Exception ignored) { }
        try { if (in != null) in.close(); } catch (Exception ignored) { }
        try { if (cache != null) cache.close(); } catch (Exception ignored) { }
        try { if (con != null) con.disconnect(); } catch (Exception ignored) { }
    }

    /** Per-chunk bookkeeping: progress, pause (throws {@link MultiGet.Paused}), cancel (throws). */
    private void step(Job j, long done) throws Exception {
        if (j.cancelled) throw new Exception("Đã huỷ");
        if (j.paused) throw new MultiGet.Paused();
        j.done = done;
    }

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
