package com.sonhoang.pikpakreader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small image loader: memory + disk cache, optional "poster" crop of wide JAV covers. */
public final class ImageLoader {

    public static final int FULL = 0;
    /** Right part of a wide DVD cover = the front poster (portrait). */
    public static final int POSTER = 1;

    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(
            (int) Math.min(64L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final ExecutorService IO = Executors.newFixedThreadPool(4);

    private ImageLoader() { }

    public static void load(ImageView iv, String url, int mode, int maxSide) {
        load(iv, url, mode, maxSide, null);
    }

    /** Load into an ImageView; onDone (may be null) runs on the UI thread with the bitmap or null. */
    public static void load(ImageView iv, String url, int mode, int maxSide, App.Done<Bitmap> onDone) {
        final String key = mode + "|" + maxSide + "|" + url;
        iv.setTag(R.id.image_url_tag, key);
        iv.animate().cancel();
        iv.setAlpha(1f);
        if (url == null || url.isEmpty()) {
            iv.setImageDrawable(null);
            if (onDone != null) onDone.ok(null);
            return;
        }
        Bitmap hit = MEM.get(key);
        if (hit != null) {
            iv.setImageBitmap(hit);
            if (onDone != null) onDone.ok(hit);
            return;
        }
        iv.setImageDrawable(null);
        final Context app = iv.getContext().getApplicationContext();
        IO.execute(() -> {
            Bitmap b = null;
            try {
                byte[] data = bytes(app, url);
                b = decode(data, maxSide);
                if (b != null && mode == POSTER) b = posterCrop(b);
            } catch (Exception ignored) { }
            final Bitmap bmp = b;
            if (bmp != null) MEM.put(key, bmp);
            App.MAIN.post(() -> {
                if (!key.equals(iv.getTag(R.id.image_url_tag))) return;
                if (bmp != null) {
                    iv.setImageBitmap(bmp);
                    iv.setAlpha(0f);
                    iv.animate().alpha(1f).setDuration(260).start();
                }
                if (onDone != null) onDone.ok(bmp);
            });
        });
    }

    static Bitmap posterCrop(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        if (w < h * 1.25f) return b;                // already portrait-ish
        int x = Math.round(w * 0.527f);
        return Bitmap.createBitmap(b, x, 0, w - x, h);
    }

    private static Bitmap decode(byte[] data, int maxSide) {
        if (data == null || data.length == 0) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int sample = 1;
        while (maxSide > 0 && Math.max(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
    }

    private static byte[] bytes(Context c, String url) throws Exception {
        File dir = AppDirs.sub(c, "img");
        // PikPak thumbnail links are signed and change every listing: key them without the query
        String cacheKey = url.contains("mypikpak") ? url.split("\\?")[0] : url;
        File kept = keptFile(c, cacheKey);
        if (kept.exists() && kept.length() > 0) return Files.readAllBytes(kept.toPath());
        File f = new File(dir, PikPakApi.md5(cacheKey));
        if (f.exists() && f.length() > 0) return Files.readAllBytes(f.toPath());

        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(12000);
        con.setReadTimeout(20000);
        con.setInstanceFollowRedirects(true);
        con.setRequestProperty("User-Agent", PikPakApi.USER_AGENT);
        if (url.contains("javbus")) {
            String host = url.replaceAll("^(https?://[^/]+).*$", "$1");
            con.setRequestProperty("Referer", host + "/");
        }
        byte[] data;
        try (InputStream in = con.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 30 * 1024 * 1024) throw new Exception("too big");
            }
            data = bo.toByteArray();
        } finally {
            con.disconnect();
        }
        if (data.length > 1024) {
            try (FileOutputStream out = new FileOutputStream(f)) { out.write(data); }
        }
        return data;
    }

    /** Covers of movies saved to the phone: kept outside the cache, so clearing the cache keeps them. */
    private static File keptFile(Context c, String cacheKey) {
        File d = c.getExternalFilesDir("covers");
        if (d == null) d = new File(c.getFilesDir(), "covers");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return new File(d, PikPakApi.md5(cacheKey));
    }

    /** Keeps a cover on the phone for good (movies that were saved for offline), off the UI thread. */
    static void keep(Context ctx, String url) {
        if (url == null || url.isEmpty()) return;
        Context c = ctx.getApplicationContext();
        try {
            String cacheKey = url.contains("mypikpak") ? url.split("\\?")[0] : url;
            File k = keptFile(c, cacheKey);
            if (k.exists() && k.length() > 0) return;
            byte[] data = bytes(c, url);
            if (data.length <= 1024) return;
            File tmp = new File(k.getPath() + ".part");
            try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(data); }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(k);
        } catch (Exception ignored) { }
    }

    /** Download a picture into the disk cache only (batch metadata), off the UI thread. */
    static void prefetch(Context c, String url) {
        if (url == null || url.isEmpty()) return;
        try { bytes(c.getApplicationContext(), url); } catch (Exception ignored) { }
    }

    /** Bitmap for full-screen viewing (not cached in memory to save RAM). */
    public static Bitmap loadLarge(Context c, String url, int maxSide) throws Exception {
        return decode(bytes(c.getApplicationContext(), url), maxSide);
    }
}
