package com.sonhoang.pikpakreader;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Video cache on the phone's storage (app cache folder, removable any time).
 * Keyed by PikPak file id, so it survives link changes. Used by ExoPlayer while streaming and by
 * "Tải tạm" which fills it in the background.
 */
@OptIn(markerClass = UnstableApi.class)
public final class MediaCache {

    private MediaCache() { }

    public interface Progress { void on(long done, long total, boolean finished, Exception error); }

    private static SimpleCache cache;
    private static final ExecutorService JOBS = Executors.newSingleThreadExecutor();
    private static final Map<String, CacheWriter> RUNNING = Collections.synchronizedMap(new HashMap<>());
    private static final Map<String, long[]> PROGRESS = Collections.synchronizedMap(new HashMap<>());
    private static final Map<String, Progress> LISTENERS = Collections.synchronizedMap(new HashMap<>());

    static File dir(Context c) {
        return new File(AppDirs.base(c), "media");
    }

    /** Null when the cache is switched off in settings. */
    public static synchronized SimpleCache get(Context ctx) {
        if (Prefs.diskCacheGb(ctx) <= 0) return null;
        if (cache == null) {
            Context c = ctx.getApplicationContext();
            long max = Prefs.diskCacheGb(c) * 1024L * 1024 * 1024;
            cache = new SimpleCache(dir(c), new LeastRecentlyUsedCacheEvictor(max), new StandaloneDatabaseProvider(c));
        }
        return cache;
    }

    public static CacheDataSource.Factory factory(Context c, DefaultHttpDataSource.Factory http) {
        SimpleCache sc = get(c);
        if (sc == null) return null;
        return new CacheDataSource.Factory()
                .setCache(sc)
                .setUpstreamDataSourceFactory(new DefaultDataSource.Factory(c, http))
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
    }

    /** Bytes of this file already on the phone. */
    public static long cachedBytes(Context c, String fileId, long size) {
        SimpleCache sc = get(c);
        if (sc == null || fileId == null) return 0;
        return sc.getCachedBytes(fileId, 0, size > 0 ? size : Long.MAX_VALUE);
    }

    public static long totalBytes(Context c) {
        SimpleCache sc = get(c);
        return sc == null ? SettingsDialog.size(dir(c)) : sc.getCacheSpace();
    }

    public static boolean isRunning(String fileId) { return RUNNING.containsKey(fileId); }

    /** File ids of "Tải tạm" jobs running or queued. */
    public static java.util.List<String> running() { return new java.util.ArrayList<>(RUNNING.keySet()); }

    public static long[] progress(String fileId) { return PROGRESS.get(fileId); }

    public static void listen(String fileId, Progress p) {
        if (p == null) LISTENERS.remove(fileId); else LISTENERS.put(fileId, p);
    }

    /** Download the whole file into the cache in the background (one job at a time, queued). */
    public static void prefetch(Context ctx, String fileId, String url, long size, String name) {
        final Context c = ctx.getApplicationContext();
        if (RUNNING.containsKey(fileId)) return;
        PROGRESS.put(fileId, new long[]{cachedBytes(c, fileId, size), size});
        RUNNING.put(fileId, null);
        // keep going with the screen off or the app in the background, with progress in the notification
        final String label = name == null || name.isEmpty() ? "Tải tạm" : "Tải tạm · " + name;
        DownloadService.hold(c, "temp:" + fileId, new DownloadService.Bg() {
            @Override public String title() { return label; }
            @Override public String text() {
                long[] p = PROGRESS.get(fileId);
                if (p == null) return "Đang chờ";
                return App.humanSize(p[0]) + (p[1] > 0 ? " / " + App.humanSize(p[1]) : "");
            }
            @Override public int percent() {
                long[] p = PROGRESS.get(fileId);
                return p == null || p[1] <= 0 ? -1 : (int) Math.min(100, p[0] * 100 / p[1]);
            }
            @Override public boolean active() { return RUNNING.containsKey(fileId); }
        });
        JOBS.execute(() -> {
            Exception err = null;
            try {
                DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                        .setUserAgent(PikPakApi.USER_AGENT)
                        .setAllowCrossProtocolRedirects(true)
                        .setConnectTimeoutMs(20000)
                        .setReadTimeoutMs(30000);
                CacheDataSource src = factory(c, http).createDataSource();
                DataSpec spec = new DataSpec.Builder().setUri(Uri.parse(url)).setKey(fileId).build();
                CacheWriter w = new CacheWriter(src, spec, null, (len, done, newBytes) -> {
                    PROGRESS.put(fileId, new long[]{done, len > 0 ? len : size});
                    Progress p = LISTENERS.get(fileId);
                    if (p != null) App.MAIN.post(() -> p.on(done, len > 0 ? len : size, false, null));
                });
                if (!RUNNING.containsKey(fileId)) return;   // cancelled while queued
                RUNNING.put(fileId, w);
                w.cache();
            } catch (Exception e) {
                err = e;
            } finally {
                RUNNING.remove(fileId);
                DownloadService.release("temp:" + fileId);
            }
            final Exception error = err;
            long done = cachedBytes(c, fileId, size);
            PROGRESS.put(fileId, new long[]{done, size});
            Progress p = LISTENERS.get(fileId);
            if (p != null) App.MAIN.post(() -> p.on(done, size, true, error));
            if (error == null && size > 0 && done >= size) Island.show("Tải tạm xong · " + App.humanSize(size), true);
        });
    }

    public static void cancel(String fileId) {
        CacheWriter w = RUNNING.remove(fileId);
        if (w != null) w.cancel();
    }

    public static void remove(Context c, String fileId) {
        cancel(fileId);
        PROGRESS.remove(fileId);
        SimpleCache sc = get(c);
        if (sc != null) JOBS.execute(() -> {
            try { sc.removeResource(fileId); } catch (Exception ignored) { }
            try { sc.removeResource(fileId + "#m"); } catch (Exception ignored) { }
        });
    }

    public static void clearAll(Context c) {
        for (String id : new ArrayList<>(RUNNING.keySet())) cancel(id);
        PROGRESS.clear();
        SimpleCache sc = get(c);
        if (sc == null) {
            SettingsDialog.wipe(dir(c));
            return;
        }
        List<String> keys = new ArrayList<>(sc.getKeys());
        for (String k : keys) {
            try { sc.removeResource(k); } catch (Exception ignored) { }
        }
    }
}
