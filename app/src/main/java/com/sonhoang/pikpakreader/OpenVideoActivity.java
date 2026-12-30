package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * "Mở bằng readerPM" on a video in the phone's file manager (Sơn 30/12/2026, as on the iPhone). Shows nothing itself:
 * a file the app may read is played as one of the phone's own; any other through the app's local server, from the
 * open file the other app handed over (that right ends with this screen, the open file does not).
 */
public class OpenVideoActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent in = getIntent();
        Uri u = in == null ? null : in.getData();
        if (u == null && in != null) u = in.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u == null) { finish(); return; }
        final Uri uri = u;
        App.bg(() -> open(uri), r -> {
            if (isFinishing()) return;
            String title = Library.stripExt(r.name);
            String p = Prefs.player(this);
            // ExoPlayer only when Sơn set it: files from anywhere may be in any format, which VLC takes best
            Class<?> target = Prefs.PLAYER_EXO.equals(p) ? PlayerActivity.class : VlcPlayerActivity.class;
            startActivity(new Intent(this, target).putExtra("url", r.url).putExtra("name", title).putExtra("fileId", r.key)
                    .putExtra("resume", Prefs.resumeMs(this, r.key)).putExtra("noCache", true));
            finish();
        }, e -> {
            Toast.makeText(getApplicationContext(), "Không mở được video này: " + App.errorText(e), Toast.LENGTH_LONG).show();
            finish();
        });
    }

    private static final class Film { String url, name, key; }

    private Film open(Uri u) throws Exception {
        Film f = new Film();
        File file = path(u);
        if (file != null && file.canRead()) {
            f.url = Uri.fromFile(file).toString();
            f.name = file.getName();
            f.key = "local:" + f.url;           // the same place kept as when played from "Thư mục trên máy"
            return f;
        }
        String name = null;
        long size = -1;
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                name = c.getString(0);
                if (!c.isNull(1)) size = c.getLong(1);
            }
        } catch (Exception ignored) { }
        if (name == null || name.isEmpty()) name = u.getLastPathSegment() == null ? "Video" : u.getLastPathSegment().replaceAll("^.*[/:]", "");
        ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(u, "r");
        if (fd == null) throw new IOException("app kia không đưa file");
        long real = fd.getStatSize();
        if (real < 0) {
            fd.close();
            throw new IOException("app kia chỉ đưa file từng đoạn, không tua được. Anh chép file vào máy rồi mở lại");
        }
        if (real > 0) size = real;
        f.name = name;
        f.key = "open:" + name + ":" + size;
        f.url = LocalServer.url(source(fd, name, size));
        return f;
    }

    /** The file's real place, when the address says it. */
    private File path(Uri u) {
        if ("file".equals(u.getScheme())) return u.getPath() == null ? null : new File(u.getPath());
        try (Cursor c = getContentResolver().query(u, new String[]{"_data"}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return new File(c.getString(0));
        } catch (Exception ignored) { }
        return null;
    }

    private static LocalServer.Source source(ParcelFileDescriptor fd, String name, long size) {
        final FileChannel ch = new FileInputStream(fd.getFileDescriptor()).getChannel();
        return new LocalServer.Source() {
            /** Kept so the open file is not closed behind our back. */
            private final ParcelFileDescriptor held = fd;

            @Override public long size() { return size; }
            @Override public String name() { return name; }

            /** Reads by place: several readers (the picture, the AI's ears) do not disturb one another. */
            @Override public InputStream open(long offset) {
                return new InputStream() {
                    long at = offset;
                    @Override public int read() throws IOException {
                        byte[] one = new byte[1];
                        return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
                    }
                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        if (len == 0) return 0;
                        if (!held.getFileDescriptor().valid()) throw new IOException("file đã đóng");
                        int n = ch.read(ByteBuffer.wrap(b, off, len), at);
                        if (n > 0) at += n;
                        return n;
                    }
                };
            }
        };
    }
}
