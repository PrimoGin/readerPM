package com.sonhoang.pikpakreader;

import android.content.Context;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * When a movie is saved to the phone ("Tải về" or "Tải tạm"), fetches its information and cover
 * in the background if they are not there yet, keeps the cover outside the cache (so it still
 * shows offline after the cache is cleared) and fills it into the "Tải tạm" list entry.
 */
final class DownloadMeta {

    private DownloadMeta() { }

    private static final ExecutorService ONE = Executors.newSingleThreadExecutor();
    private static final Set<String> BUSY = ConcurrentHashMap.newKeySet();

    static boolean isVideoName(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return n.matches(".*\\.(mp4|mkv|avi|wmv|mov|m4v|ts|m2ts|flv|webm|rmvb|mpg|mpeg|3gp|iso)$");
    }

    /** The code used for metadata: the one found in the name, or the one set by hand. */
    static String codeFor(Context c, String fileId, String name) {
        String code = JavCode.find(name);
        Library.Entry e = new Library.Entry();
        e.code = code;
        e.key = code != null ? code : "file:" + (fileId == null ? "" : fileId);
        String m = Prefs.metaCode(c, e);
        return m == null || m.isEmpty() ? null : m;
    }

    /** Fetches information and cover for a movie being saved; {@code fileId} may be null. */
    static void ensure(Context ctx, String fileId, String name) {
        if (ctx == null || !isVideoName(name)) return;
        Context c = ctx.getApplicationContext();
        String found;
        try { found = codeFor(c, fileId, name); } catch (Exception e) { return; }
        final String code = found;
        if (code == null || !BUSY.add(code)) return;
        final String key = "meta:" + code;
        DownloadService.hold(c, key, new DownloadService.Bg() {
            @Override public String title() { return "Lấy thông tin phim"; }
            @Override public String text() { return code; }
            @Override public int percent() { return -1; }
            @Override public boolean active() { return BUSY.contains(code); }
        });
        ONE.execute(() -> {
            try {
                if (MetaFetcher.fetchNow(c, code) == 0) MetaMissing.addFromIndex(c, code);
                MovieMeta m = MetaFetcher.cached(c, code);
                if (m != null) {
                    ImageLoader.keep(c, m.cover);
                    if (fileId != null) Prefs.fillOffline(c, fileId, code, m.displayTitle(), m.cover);
                }
            } catch (Exception ignored) {
            } finally {
                BUSY.remove(code);
                DownloadService.release(key);
            }
        });
    }
}
