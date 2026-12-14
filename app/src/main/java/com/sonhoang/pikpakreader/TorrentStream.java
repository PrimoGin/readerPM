package com.sonhoang.pikpakreader;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;

import org.libtorrent4j.FileStorage;
import org.libtorrent4j.Priority;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.SessionParams;
import org.libtorrent4j.SettingsPack;
import org.libtorrent4j.TorrentFlags;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentInfo;
import org.libtorrent4j.TorrentStatus;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/** Torrents downloaded on the phone while being watched (sequential, the video's pieces first). */
public final class TorrentStream {

    private TorrentStream() { }

    public static class Job {
        public final String magnet;
        public volatile String name = "", state = "Đang lấy thông tin torrent…";
        public volatile boolean failed, stopped;
        volatile TorrentHandle th;
        volatile TorrentInfo ti;
        volatile int file = -1;
        volatile long fileSize, fileOffset;
        File dir;
        Job(String m) { magnet = m; }

        public boolean ready() { return th != null && file >= 0; }

        public float progress() {
            try { return th == null ? 0 : th.status().progress(); } catch (Exception e) { return 0; }
        }

        public String info() {
            if (failed || stopped || th == null) return state;
            try {
                TorrentStatus st = th.status();
                return String.format(Locale.ROOT, "%d%% · %s/s · %d nguồn", Math.round(st.progress() * 100),
                        App.humanSize(st.downloadRate()), st.numPeers());
            } catch (Exception e) {
                return state;
            }
        }

        public String fileName() {
            try { return ti == null || file < 0 ? name : ti.files().fileName(file); } catch (Exception e) { return name; }
        }
    }

    public static final List<Job> JOBS = new CopyOnWriteArrayList<>();
    private static SessionManager session;

    private static synchronized SessionManager session() {
        if (session == null) {
            SettingsPack sp = new SettingsPack();
            sp.uploadRateLimit(300 * 1024);         // share back a little, not the whole line
            sp.connectionsLimit(200);
            session = new SessionManager(false);
            session.start(new SessionParams(sp));
        }
        return session;
    }

    public static boolean onWifi(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities nc = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
        return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    }

    public static Job start(Context ctx, String magnet) {
        Context c = ctx.getApplicationContext();
        for (Job j : JOBS) if (j.magnet.equals(magnet) && !j.stopped && !j.failed) return j;
        Job j = new Job(magnet);
        j.name = nameOf(magnet);
        j.dir = AppDirs.sub(c, "torrent/" + Long.toString(System.currentTimeMillis(), 36));
        JOBS.add(0, j);
        new Thread(() -> run(j), "torrent").start();
        return j;
    }

    static String nameOf(String magnet) {
        if (magnet.startsWith("ed2k://")) {
            String[] p = magnet.split("\\|");
            if (p.length > 2) return android.net.Uri.decode(p[2]);
            return "ed2k";
        }
        try {
            String dn = android.net.Uri.parse(magnet.replace("magnet:?", "magnet://x?")).getQueryParameter("dn");
            if (dn != null && !dn.isEmpty()) return dn;
        } catch (Exception ignored) { }
        return "Torrent";
    }

    private static void run(Job j) {
        try {
            SessionManager s = session();
            byte[] data = s.fetchMagnet(j.magnet, 120, j.dir);
            if (j.stopped) return;
            if (data == null) {
                j.failed = true;
                j.state = "Không lấy được thông tin torrent (không có nguồn nào trả lời)";
                return;
            }
            TorrentInfo ti = TorrentInfo.bdecode(data);
            FileStorage fs = ti.files();
            int best = -1;
            long bestSize = -1;
            for (int i = 0; i < fs.numFiles(); i++) {
                String n = fs.fileName(i).toLowerCase(Locale.ROOT);
                boolean video = n.matches(".*\\.(mp4|mkv|avi|mov|wmv|webm|m4v|ts|m2ts|flv|rmvb|mpg|mpeg)$");
                if (video && fs.fileSize(i) > bestSize) { best = i; bestSize = fs.fileSize(i); }
            }
            if (best < 0) {
                j.failed = true;
                j.state = "Torrent này không có file video";
                return;
            }
            Priority[] prio = new Priority[fs.numFiles()];
            for (int i = 0; i < prio.length; i++) prio[i] = i == best ? Priority.DEFAULT : Priority.IGNORE;
            j.name = ti.name();
            s.download(ti, j.dir, null, prio, null, TorrentFlags.SEQUENTIAL_DOWNLOAD);
            TorrentHandle th = null;
            for (int k = 0; k < 100 && th == null && !j.stopped; k++) {
                th = s.find(ti.infoHash());
                if (th == null || !th.isValid()) { th = null; Thread.sleep(100); }
            }
            if (th == null) {
                j.failed = true;
                j.state = "Không bắt đầu tải được";
                return;
            }
            j.ti = ti;
            j.fileOffset = fs.fileOffset(best);
            j.fileSize = fs.fileSize(best);
            j.file = best;
            j.th = th;
            // first pieces (header) and last pieces (MP4 index) before anything else
            int pl = ti.pieceLength();
            int first = (int) (j.fileOffset / pl), last = (int) ((j.fileOffset + j.fileSize - 1) / pl);
            for (int p = first; p <= Math.min(last, first + 4); p++) th.piecePriority(p, Priority.TOP_PRIORITY);
            for (int p = Math.max(first, last - 1); p <= last; p++) th.piecePriority(p, Priority.TOP_PRIORITY);
            j.state = "Đang tải";
        } catch (Exception e) {
            j.failed = true;
            j.state = "Lỗi: " + App.errorText(e);
        }
    }

    public static void stop(Job j) {
        j.stopped = true;
        j.state = "Đã dừng";
        TorrentHandle th = j.th;
        j.th = null;
        if (th != null) {
            try { session().remove(th); } catch (Exception ignored) { }
        }
        File d = j.dir;
        new Thread(() -> {
            try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
            SettingsDialog.wipe(d);
            //noinspection ResultOfMethodCallIgnored
            d.delete();
        }).start();
        JOBS.remove(j);
    }

    /** The video as a seekable source: reads wait for the pieces they need (and ask for them first). */
    public static LocalServer.Source source(Job j) {
        return new LocalServer.Source() {
            @Override public long size() { return j.fileSize; }
            @Override public String name() { return j.fileName(); }
            @Override public InputStream open(long offset) throws IOException {
                if (!j.ready()) throw new IOException("chưa sẵn sàng");
                File f = new File(j.dir, j.ti.files().filePath(j.file));
                return new InputStream() {
                    long pos = offset;
                    RandomAccessFile raf;
                    final byte[] one = new byte[1];

                    @Override public int read() throws IOException {
                        int r = read(one, 0, 1);
                        return r <= 0 ? -1 : one[0] & 0xff;
                    }

                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        if (pos >= j.fileSize) return -1;
                        int pl = j.ti.pieceLength();
                        long abs = j.fileOffset + pos;
                        int piece = (int) (abs / pl);
                        TorrentHandle th = j.th;
                        long waited = 0;
                        while (!j.stopped && th != null && !th.havePiece(piece)) {
                            if (waited % 2000 == 0) {
                                int last = (int) ((j.fileOffset + j.fileSize - 1) / pl);
                                for (int p = piece; p <= Math.min(last, piece + 6); p++) th.piecePriority(p, Priority.TOP_PRIORITY);
                            }
                            try { Thread.sleep(200); } catch (InterruptedException e) { throw new IOException(e); }
                            waited += 200;
                            th = j.th;
                        }
                        if (j.stopped || th == null) return -1;
                        long pieceEnd = (long) (piece + 1) * pl - j.fileOffset;   // don't read past the finished piece
                        int n = (int) Math.min(len, Math.min(pieceEnd, j.fileSize) - pos);
                        if (raf == null) {
                            for (int k = 0; k < 50 && !f.exists(); k++) {
                                try { Thread.sleep(100); } catch (InterruptedException e) { throw new IOException(e); }
                            }
                            raf = new RandomAccessFile(f, "r");
                        }
                        raf.seek(pos);
                        int r = raf.read(b, off, n);
                        if (r > 0) pos += r;
                        return r;
                    }

                    @Override public void close() throws IOException {
                        if (raf != null) raf.close();
                    }
                };
            }
        };
    }
}
