package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.webkit.MimeTypeMap;
import android.widget.ImageView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The download folder (Download/PikPak, or the folder chosen in Settings) read inside the app, for the
 * "Đã tải về máy" part of the Tải xuống tab. Phones without a file manager that takes a folder
 * (HarmonyOS's Android layer) only showed an "Mở bằng" sheet of unrelated apps before.
 */
final class DlFolder {
    private DlFolder() { }

    static final class F {
        String name = "", mime = "";
        Uri uri;
        long size, modified;
        /** For the phone-folder browser: a folder, and its document id inside a picked folder. */
        boolean dir;
        String docId;
        /** Where the file really is, when the app may read it there; null: only through {@link #uri}. */
        String path;

        /** What a player opens: the real file when it can be read (VLC takes nothing else), else Android's address. */
        String url() { return path != null ? Uri.fromFile(new File(path)).toString() : String.valueOf(uri); }

        /**
         * What the film is known by (its place, the lines heard): the same however the file was reached ("Tải xuống",
         * "Thư mục trên máy", "Mở bằng readerPM").
         */
        String key() { return "local:" + url(); }

        boolean audio() {
            String n = name.toLowerCase(Locale.ROOT);
            return mime.startsWith("audio/") || n.endsWith(".mp3") || n.endsWith(".m4a") || n.endsWith(".flac")
                    || n.endsWith(".aac") || n.endsWith(".ogg") || n.endsWith(".opus") || n.endsWith(".wav");
        }

        /** Plays in the app's player: video and music. */
        boolean playable() { return !dir && (video() || audio()); }

        boolean video() {
            String n = name.toLowerCase(Locale.ROOT);
            return mime.startsWith("video/") || n.endsWith(".mkv") || n.endsWith(".mp4") || n.endsWith(".ts")
                    || n.endsWith(".webm") || n.endsWith(".avi") || n.endsWith(".mov") || n.endsWith(".m4v");
        }

        String ext() {
            int d = name.lastIndexOf('.');
            return d < 0 ? "" : name.substring(d + 1).toUpperCase(Locale.ROOT);
        }
    }

    /** The real file behind an address, readable or not; null when the address does not say. */
    static File realFile(Context c, Uri u) {
        if (u == null) return null;
        if ("file".equals(u.getScheme())) return u.getPath() == null ? null : real(u.getPath());
        if (!"content".equals(u.getScheme())) return null;
        try {
            if (DocumentsContract.isDocumentUri(c, u)) {
                String id = DocumentsContract.getDocumentId(u);
                if ("com.android.externalstorage.documents".equals(u.getAuthority())) return storage(id);
                if (id != null && id.startsWith("raw:")) return real(id.substring(4));
            }
        } catch (Exception ignored) { }
        try (Cursor q = c.getContentResolver().query(u, new String[]{"_data"}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getString(0) != null) return real(q.getString(0));
        } catch (Exception ignored) { }
        return null;
    }

    /** "primary:Download/x.mp4" of Android's folder picker. */
    private static File storage(String docId) {
        int i = docId == null ? -1 : docId.indexOf(':');
        if (i <= 0) return null;
        String vol = docId.substring(0, i), rest = docId.substring(i + 1);
        if ("primary".equals(vol)) return new File(Environment.getExternalStorageDirectory(), rest);
        return vol.matches("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}") ? new File("/storage/" + vol, rest) : null;
    }

    /** One name for the phone's storage, which has several. */
    private static File real(String path) {
        String root = Environment.getExternalStorageDirectory().getAbsolutePath();
        for (String other : new String[]{"/sdcard/", "/mnt/sdcard/", "/storage/self/primary/"})
            if (path.startsWith(other)) return new File(root, path.substring(other.length()));
        return new File(path);
    }

    /** Notes where the file really is. Its place kept under Android's address (before 2/1/2027) comes along. */
    static void locate(Context c, F f, File real) {
        if (f.dir || real == null || !f.playable() || !real.canRead()) return;
        f.path = real.getPath();
        Prefs.moveResume(c, "local:" + f.uri, f.key());
    }

    /**
     * Files in the folder, newest first. On Android 10+ without a chosen folder, Android shows the app only
     * the files it saved there itself (files from before a reinstall are not seen).
     */
    static List<F> list(Context c) {
        List<F> out = new ArrayList<>();
        ContentResolver cr = c.getContentResolver();
        String tree = Prefs.downloadTree(c);
        try {
            if (!tree.isEmpty()) {
                Uri t = Uri.parse(tree);
                Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(t, DocumentsContract.getTreeDocumentId(t));
                try (Cursor q = cr.query(kids, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_MIME_TYPE},
                        null, null, null)) {
                    while (q != null && q.moveToNext()) {
                        String mime = q.getString(4) == null ? "" : q.getString(4);
                        if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) continue;
                        F f = new F();
                        f.uri = DocumentsContract.buildDocumentUriUsingTree(t, q.getString(0));
                        f.name = q.getString(1) == null ? "" : q.getString(1);
                        f.size = q.getLong(2);
                        f.modified = q.getLong(3);
                        f.mime = mime;
                        locate(c, f, realFile(c, f.uri));
                        out.add(f);
                    }
                }
            } else if (Build.VERSION.SDK_INT >= 29) {
                String dir = Environment.DIRECTORY_DOWNLOADS + "/PikPak/";
                try (Cursor q = cr.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Downloads._ID,
                        MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE, MediaStore.Downloads.DATE_MODIFIED,
                        MediaStore.Downloads.MIME_TYPE, "_data"},
                        MediaStore.Downloads.RELATIVE_PATH + "=? AND " + MediaStore.Downloads.IS_PENDING + "=0",
                        new String[]{dir}, null)) {
                    while (q != null && q.moveToNext()) {
                        F f = new F();
                        f.uri = android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, q.getLong(0));
                        f.name = q.getString(1) == null ? "" : q.getString(1);
                        f.size = q.getLong(2);
                        f.modified = q.getLong(3) * 1000;
                        f.mime = q.getString(4) == null ? "" : q.getString(4);
                        if (q.getString(5) != null) locate(c, f, real(q.getString(5)));
                        out.add(f);
                    }
                }
            } else {
                File[] fs = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "PikPak").listFiles();
                if (fs != null) for (File x : fs) {
                    if (!x.isFile()) continue;
                    F f = new F();
                    f.uri = Uri.fromFile(x);
                    f.name = x.getName();
                    f.size = x.length();
                    f.modified = x.lastModified();
                    String ext = MimeTypeMap.getFileExtensionFromUrl(Uri.encode(f.name)).toLowerCase(Locale.ROOT);
                    String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                    f.mime = m == null ? "" : m;
                    f.path = x.getPath();
                    out.add(f);
                }
            }
        } catch (Exception ignored) {
            // folder gone or permission lost: show what we have (nothing)
        }
        out.sort((a, b) -> Long.compare(b.modified, a.modified));
        return out;
    }

    /** Video: plays in the app's player. Anything else: the phone's apps for that file type. */
    static void open(Activity a, F f) { open(a, f, null); }

    /** Plays {@code f}; with {@code folder}, the player's next / previous walk its other video and music files in that order. */
    static void open(Activity a, F f, java.util.List<F> folder) {
        if (f.playable()) playIn(a, f, folder, Prefs.player(a));
        else openWith(a, f);
    }

    /** "Phát bằng…": asks which player, for this once. */
    static void choose(Activity a, F f, java.util.List<F> folder) {
        PlayerLauncher.choosePlayer(a, p -> playIn(a, f, folder, p));
    }

    /** @param player as in Settings: VLC, ExoPlayer, ask, or another app's package */
    private static void playIn(Activity a, F f, java.util.List<F> folder, String player) {
        if (Prefs.PLAYER_ASK.equals(player)) { choose(a, f, folder); return; }
        String key = f.key();
        long resume = Prefs.resumeMs(a, key);
        if (!Prefs.PLAYER_VLC.equals(player) && !Prefs.PLAYER_EXO.equals(player)) {
            Uri u = shareable(a, f);
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, f.mime.isEmpty() ? "video/*" : f.mime).setPackage(player)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra("title", Library.stripExt(f.name));
            if (player.startsWith("org.videolan.vlc")) i.putExtra("position", resume);
            else i.putExtra("position", (int) resume);
            try {
                a.startActivity(i);
            } catch (Exception e) {
                Ui.snack(a, "Không mở được app này, chọn trình phát khác nhé");
            }
            return;
        }
        if (f.path != null) AutoSub.adopt(a, "local:" + f.uri, key);
        Intent i = new Intent(a, Prefs.PLAYER_VLC.equals(player) ? VlcPlayerActivity.class : PlayerActivity.class)
                .putExtra("url", f.url())
                .putExtra("name", Library.stripExt(f.name))
                .putExtra("fileId", key)
                .putExtra("resume", resume)
                .putExtra("noCache", true);
        if (folder != null) {
            java.util.ArrayList<String> urls = new java.util.ArrayList<>(), names = new java.util.ArrayList<>();
            int at = -1;
            for (F g : folder) {
                if (g == null || !g.playable() || g.uri == null) continue;
                if (g == f || g.uri.equals(f.uri)) at = urls.size();
                urls.add(g.url());
                names.add(Library.stripExt(g.name));
            }
            // keep the intent small in very big folders: 200 files either side of this one
            if (at >= 0 && urls.size() > 401) {
                int from = Math.max(0, Math.min(at - 200, urls.size() - 401)), to = from + 401;
                urls = new java.util.ArrayList<>(urls.subList(from, to));
                names = new java.util.ArrayList<>(names.subList(from, to));
                at -= from;
            }
            if (at >= 0 && urls.size() > 1)
                i.putStringArrayListExtra("queueUrls", urls).putStringArrayListExtra("queueNames", names).putExtra("queueIndex", at);
        }
        a.startActivity(i);
    }

    static void openWith(Activity a, F f) {
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(shareable(a, f), f.mime.isEmpty() ? Tg.guessMime(f.name) : f.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(Intent.createChooser(i, "Mở " + f.name));
        } catch (Exception e) {
            Ui.snack(a, "Không có app nào mở được file này");
        }
    }

    static void share(Activity a, F f) {
        Intent i = new Intent(Intent.ACTION_SEND)
                .setType(f.mime.isEmpty() ? "*/*" : f.mime)
                .putExtra(Intent.EXTRA_STREAM, shareable(a, f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(Intent.createChooser(i, "Gửi " + f.name));
        } catch (Exception e) {
            Ui.snack(a, "Không có app nào nhận file này");
        }
    }

    private static Uri shareable(Context c, F f) {
        if (!"file".equals(f.uri.getScheme())) return f.uri;
        try {
            return androidx.core.content.FileProvider.getUriForFile(c, c.getPackageName() + ".files", new File(f.uri.getPath()));
        } catch (Exception e) {
            return f.uri;
        }
    }

    static boolean delete(Context c, F f) {
        try {
            if ("file".equals(f.uri.getScheme())) return new File(f.uri.getPath()).delete();
            if (DocumentsContract.isDocumentUri(c, f.uri)) return DocumentsContract.deleteDocument(c.getContentResolver(), f.uri);
            return c.getContentResolver().delete(f.uri, null, null) > 0;
        } catch (Exception e) {
            return false;
        }
    }

    // ---- small video thumbnails --------------------------------------------------------------

    private static final LruCache<String, Bitmap> THUMBS = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    /** Frame of the video in the poster box (Android 10+); the box keeps its placeholder otherwise. */
    static void thumb(ImageView iv, F f) {
        String key = f.uri.toString();
        iv.setTag(key);
        Bitmap hit = THUMBS.get(key);
        iv.setImageBitmap(hit);
        if (hit != null || !f.video() || Build.VERSION.SDK_INT < 29) return;
        Context c = iv.getContext().getApplicationContext();
        App.bg(() -> "file".equals(f.uri.getScheme())
                ? android.media.ThumbnailUtils.createVideoThumbnail(new File(f.uri.getPath()), new Size(320, 240), null)
                : c.getContentResolver().loadThumbnail(f.uri, new Size(320, 480), null), b -> {
            if (b == null) return;
            THUMBS.put(key, b);
            if (key.equals(iv.getTag())) iv.setImageBitmap(b);
        }, e -> { });
    }
}
