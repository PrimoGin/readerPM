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

        /** The video files of the torrent (index in the torrent), largest first. */
        public final java.util.List<Integer> videos = new java.util.ArrayList<>();
        public String videoName(int i) { try { return ti.files().fileName(i); } catch (Exception e) { return "?"; } }
        public long videoSize(int i) { try { return ti.files().fileSize(i); } catch (Exception e) { return 0; } }

        /** Set when the user wants the finished video kept (copied to the download folder). */
        public volatile boolean keep, saved;
        /**
         * "Xem ngay" (Sơn 20/12): only the part about to play is fetched, and the torrent stops and its files go
         * once nothing has been read for a while (the player closed), unless Sơn chose to keep it.
         */
        public volatile boolean watchOnly;
        /** A player read waits for this piece since {@link #waitSince} (-1: nobody waits); shown on the player. */
        volatile int waitPiece = -1;
        volatile long waitSince;
        /** Pieces a player needs before the first picture: the start of the video and its MP4 index. */
        volatile int[] startNeed;
        /** From this piece on the end of the file stays wanted in "Xem ngay" (MP4 index at the end). */
        volatile int keepTailFrom = Integer.MAX_VALUE;

        /** Paused by Sơn: nothing is fetched or shared until he resumes it. */
        public volatile boolean paused;
        /** Files Sơn ticked in the list (index in the torrent); null = the biggest video only. */
        volatile java.util.Set<Integer> want;
        volatile long lastRead;
        volatile int winAt = -1000;

        public boolean complete() {
            try {
                if (th == null || file < 0) return false;
                long[] p = th.fileProgress();
                if (p == null) return false;
                if (want != null && want.size() > 1) {
                    for (int i : want) if (i >= p.length || p[i] < ti.files().fileSize(i)) return false;
                    return true;
                }
                return file < p.length && p[file] >= fileSize && fileSize > 0;
            } catch (Exception e) {
                return progress() >= 0.999f;
            }
        }

        public float progress() {
            try { return th == null ? 0 : th.status().progress(); } catch (Exception e) { return 0; }
        }

        public String info() {
            if (failed || stopped || th == null) return state;
            if (paused) return Math.round(progress() * 100) + "% · Tạm dừng";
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

    /** A .torrent file (copied into the app first). */
    public static Job startFile(Context ctx, File torrent, String name) {
        return startFile(ctx, torrent, name, null);
    }

    /** A .torrent (or a magnet's fetched info) with the files ticked in the list. */
    public static Job startFile(Context ctx, File torrent, String name, java.util.Set<Integer> want) {
        Job j = start(ctx, "file:" + torrent.getAbsolutePath(), want);
        if (name != null && !name.isEmpty()) j.name = name;
        return j;
    }

    /** Switch the torrent to another of its video files (the other files are not downloaded). */
    public static void choose(Job j, int index) {
        if (j.th == null || j.ti == null) return;
        try {
            FileStorage fs = j.ti.files();
            Priority[] prio = new Priority[fs.numFiles()];
            java.util.Set<Integer> want = j.want;
            for (int i = 0; i < prio.length; i++)
                prio[i] = i == index || want != null && want.contains(i) ? Priority.DEFAULT : Priority.IGNORE;
            j.th.prioritizeFiles(prio);
            j.fileOffset = fs.fileOffset(index);
            j.fileSize = fs.fileSize(index);
            j.file = index;
            j.saved = false;
            j.keep = false;
            int pl = j.ti.pieceLength();
            int first = (int) (j.fileOffset / pl), last = (int) ((j.fileOffset + j.fileSize - 1) / pl);
            edges(j, j.th, pl, first, last);
            locateIndex(j);
        } catch (Exception ignored) { }
    }

    public static Job start(Context ctx, String magnet) { return start(ctx, magnet, null); }

    public static Job start(Context ctx, String magnet, java.util.Set<Integer> want) {
        Context c = ctx.getApplicationContext();
        for (Job j : JOBS) if (j.magnet.equals(magnet) && !j.stopped && !j.failed) return j;
        Job j = new Job(magnet);
        j.want = want;
        j.name = nameOf(magnet);
        // one folder per torrent (its info hash): adding the same torrent again, after the app was closed or
        // killed, finds what was already fetched there and goes on from it instead of starting over (Sơn 20/12)
        String h = magnet.startsWith("file:") ? fileHash(magnet.substring(5)) : btih(magnet);
        if (h != null) for (Job o : JOBS) {
            if (!o.stopped && !o.failed && o.dir != null && o.dir.getName().equals(h)) return o;
        }
        j.dir = AppDirs.sub(c, "torrent/" + (h != null ? h : Long.toString(System.currentTimeMillis(), 36)));
        JOBS.add(0, j);
        new Thread(() -> run(j), "torrent").start();
        // keep downloading with the screen off or the app in the background, with progress in the notification
        DownloadService.hold(c, "torrent:" + j.dir.getName(), new DownloadService.Bg() {
            @Override public String title() { return "Torrent · " + j.fileName(); }
            @Override public String text() { return j.info(); }
            @Override public int percent() { return j.th == null ? -1 : Math.round(j.progress() * 100); }
            // also until a finished video that is to be kept has been handed to "Tải về"
            @Override public boolean active() { return !j.stopped && !j.failed && (!j.complete() || (j.keep && !j.saved)); }
        });
        return j;
    }

    private static String fileHash(String path) {
        try { return new TorrentInfo(new File(path)).infoHash().toHex(); } catch (Throwable e) { return null; }
    }

    /** Pause or carry on (the torrent keeps its place and its files). */
    public static void pause(Job j, boolean p) {
        TorrentHandle th = j.th;
        if (th == null) return;
        try {
            if (p) th.pause(); else th.resume();
            j.paused = p;
        } catch (Exception ignored) { }
    }

    /** The magnet's BitTorrent info hash in lower-case hex (base32 ones converted); null when there is none. */
    static String btih(String magnet) {
        if (magnet == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)urn:btih:([a-z0-9]+)").matcher(magnet);
        if (!m.find()) return null;
        String h = m.group(1);
        if (h.length() == 40) return h.toLowerCase(Locale.ROOT);
        if (h.length() != 32) return null;
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        StringBuilder out = new StringBuilder();
        long buf = 0;
        int bits = 0;
        for (char ch : h.toUpperCase(Locale.ROOT).toCharArray()) {
            int v = abc.indexOf(ch);
            if (v < 0) return null;
            buf = (buf << 5) | v;
            bits += 5;
            while (bits >= 8) {
                bits -= 8;
                out.append(String.format(Locale.ROOT, "%02x", (buf >> bits) & 0xff));
            }
        }
        return out.toString();
    }

    static String nameOf(String magnet) {
        if (magnet.startsWith("file:")) return new File(magnet).getName().replaceAll("\\.torrent$", "");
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
            byte[] data = j.magnet.startsWith("file:")
                    ? java.nio.file.Files.readAllBytes(new File(j.magnet.substring(5)).toPath())
                    : s.fetchMagnet(j.magnet, 120, j.dir);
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
            java.util.Set<Integer> want = j.want;
            for (int i = 0; i < fs.numFiles(); i++) {
                if (want != null && !want.contains(i)) continue;
                String n = fs.fileName(i).toLowerCase(Locale.ROOT);
                boolean video = n.matches(".*\\.(mp4|mkv|avi|mov|wmv|webm|m4v|ts|m2ts|flv|rmvb|mpg|mpeg)$");
                if (video && fs.fileSize(i) > bestSize) { best = i; bestSize = fs.fileSize(i); }
                if (video) j.videos.add(i);
            }
            // ticked files but no video among them: the biggest ticked file is the one shown
            if (best < 0 && want != null) for (int i : want) {
                if (i < fs.numFiles() && fs.fileSize(i) > bestSize) { best = i; bestSize = fs.fileSize(i); }
            }
            java.util.Collections.sort(j.videos, (x, y) -> Long.compare(fs.fileSize(y), fs.fileSize(x)));
            if (best < 0) {
                j.failed = true;
                j.state = "Torrent này không có file video";
                return;
            }
            Priority[] prio = new Priority[fs.numFiles()];
            for (int i = 0; i < prio.length; i++)
                prio[i] = i == best || want != null && want.contains(i) ? Priority.DEFAULT : Priority.IGNORE;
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
            edges(j, th, pl, first, last);
            j.state = "Đang tải";
            locateIndex(j);
        } catch (Exception e) {
            j.failed = true;
            j.state = "Lỗi: " + App.errorText(e);
        }
    }

    /**
     * Keeps the video: when every piece is on the phone it is copied to the download folder
     * (Download/PikPak) like any saved file; the torrent's own copy goes when it is stopped.
     */
    public static void keep(Context ctx, Job j) {
        Context c = ctx.getApplicationContext();
        if (j.keep) return;
        j.keep = true;
        if (j.watchOnly) wholeFile(j);
        new Thread(() -> {
            while (!j.stopped && !j.failed && !j.complete()) {
                try { Thread.sleep(4000); } catch (InterruptedException e) { return; }
            }
            if (j.stopped || j.failed || j.saved) return;
            try {
                String url = LocalServer.url(source(j));
                j.saved = true;
                DownloadService.enqueueUrl(c, url, j.fileName(), j.fileSize);
                java.util.Set<Integer> want = j.want;
                if (want != null) for (int i : want) {
                    if (i == j.file) continue;
                    File f = new File(j.dir, j.ti.files().filePath(i));
                    String nm = j.ti.files().fileName(i);
                    if (f.isFile()) DownloadService.enqueueUrl(c, LocalServer.url(doneFile(f, nm)), nm, f.length());
                }
            } catch (Exception e) {
                Island.show("Không lưu được: " + App.errorText(e), false);
            }
        }, "torrent-keep").start();
    }

    /** Back to fetching the whole chosen file (after "Xem ngay" kept only a window). */
    private static void wholeFile(Job j) {
        TorrentHandle th = j.th;
        if (th == null || j.ti == null || j.file < 0) return;
        try {
            Priority[] prio = new Priority[j.ti.files().numFiles()];
            java.util.Set<Integer> want = j.want;
            for (int i = 0; i < prio.length; i++)
                prio[i] = i == j.file || want != null && want.contains(i) ? Priority.DEFAULT : Priority.IGNORE;
            th.prioritizeFiles(prio);
        } catch (Exception ignored) { }
    }

    /** About this much of the film ahead of what plays is fetched in "Xem ngay" (some minutes of video). */
    private static final long WINDOW_BYTES = 256L * 1024 * 1024;

    /** "Xem ngay": fetch only the pieces from {@code piece} to a window ahead, plus the file's last pieces (MP4 index). */
    private static void window(Job j, int piece) {
        if (Math.abs(piece - j.winAt) < 8) return;
        j.winAt = piece;
        TorrentHandle th = j.th;
        if (th == null || j.ti == null) return;
        try {
            int pl = j.ti.pieceLength();
            int n = j.ti.numPieces();
            int first = (int) (j.fileOffset / pl), last = (int) ((j.fileOffset + j.fileSize - 1) / pl);
            int ahead = (int) Math.max(16, WINDOW_BYTES / pl);
            Priority[] pr = new Priority[n];
            for (int p = 0; p < n; p++) {
                boolean want = p >= first && p <= last
                        && (p >= piece && p <= piece + ahead || p >= Math.min(last - 1, j.keepTailFrom) || p <= first + 1);
                pr[p] = !want ? Priority.IGNORE : p <= piece + 6 ? Priority.TOP_PRIORITY : Priority.DEFAULT;
            }
            th.prioritizePieces(pr);
        } catch (Exception ignored) { }
    }

    /** Starts a "Xem ngay" torrent: a window of pieces, and a watcher that stops it when the player has gone. */
    public static Job watch(Context ctx, String magnet) {
        Job j = start(ctx, magnet);
        if (j.watchOnly) return j;
        j.watchOnly = true;
        j.lastRead = System.currentTimeMillis();
        new Thread(() -> {
            while (!j.stopped && !j.failed) {
                try { Thread.sleep(10_000); } catch (InterruptedException e) { return; }
                // nothing read for 2 minutes (player closed) and not kept: stop and delete its files
                if (!j.keep && j.ready() && System.currentTimeMillis() - j.lastRead > 120_000) {
                    stop(j);
                    Island.show("Đã dừng torrent xem ngay và xoá file tạm", true);
                    return;
                }
            }
        }, "torrent-watch").start();
        return j;
    }

    /** Folders under torrent/ that no running torrent uses (left when the app was closed mid-way), and saved .torrent files. */
    static List<File> leftovers(Context c) {
        List<File> out = new java.util.ArrayList<>();
        java.util.Set<String> busy = new java.util.HashSet<>();
        for (Job j : JOBS) if (j.dir != null) busy.add(j.dir.getAbsolutePath());
        File[] fs = AppDirs.sub(c, "torrent").listFiles();
        if (fs != null) for (File d : fs) if (!busy.contains(d.getAbsolutePath())) out.add(d);
        File[] tf = AppDirs.sub(c, "torrent-files").listFiles();
        if (tf != null) java.util.Collections.addAll(out, tf);
        return out;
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

    /**
     * The start of the video (header) and its end first: many MP4 keep their index ("moov", several MB for a
     * long 4K film) at the end, and a player shows nothing until it has read it (Sơn 20/12: stuck at 0:00).
     * At least 16 MB of each end, not just 2 pieces.
     */
    private static void edges(Job j, TorrentHandle th, int pl, int first, int last) {
        int head = (int) Math.max(2, (4L * 1024 * 1024 + pl - 1) / pl);
        int tail = (int) Math.max(2, (16L * 1024 * 1024 + pl - 1) / pl);
        java.util.List<Integer> need = new java.util.ArrayList<>();
        for (int p = first; p <= Math.min(last, first + head); p++) { th.piecePriority(p, Priority.TOP_PRIORITY); need.add(p); }
        for (int p = Math.max(first + head + 1, last - tail); p <= last; p++) { th.piecePriority(p, Priority.TOP_PRIORITY); need.add(p); }
        j.startNeed = toArray(need);
        j.keepTailFrom = Math.max(first, last - tail);
    }

    private static int[] toArray(java.util.List<Integer> l) {
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    /**
     * Finds where an MP4's index ("moov") is by reading the top-level boxes from the start (Sơn 20/12, faster
     * start): then only those pieces are fetched first, instead of 16 MB of the end. MKV and the rest keep
     * the 16 MB guess. Runs on its own thread; gives up quietly.
     */
    private static void locateIndex(Job j) {
        String n = j.fileName().toLowerCase(Locale.ROOT);
        if (!n.matches(".*\\.(mp4|m4v|mov)$")) return;
        new Thread(() -> {
            try {
                TorrentHandle th = j.th;
                TorrentInfo ti = j.ti;
                if (th == null || ti == null) return;
                int pl = ti.pieceLength();
                int first = (int) (j.fileOffset / pl), last = (int) ((j.fileOffset + j.fileSize - 1) / pl);
                long pos = 0, moovAt = -1, moovSize = 0;
                for (int k = 0; k < 40 && pos + 8 <= j.fileSize; k++) {
                    byte[] h = readAt(j, pos, (int) Math.min(16, j.fileSize - pos));
                    if (h == null || h.length < 8) return;
                    long size = ((h[0] & 0xffL) << 24) | ((h[1] & 0xffL) << 16) | ((h[2] & 0xffL) << 8) | (h[3] & 0xffL);
                    String type = new String(h, 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
                    if (size == 1 && h.length >= 16) {
                        size = 0;
                        for (int b = 8; b < 16; b++) size = (size << 8) | (h[b] & 0xffL);
                    } else if (size == 0) size = j.fileSize - pos;
                    if (size < 8) return;
                    if ("moov".equals(type)) { moovAt = pos; moovSize = size; break; }
                    pos += size;
                }
                if (moovAt < 0 || j.th != th) return;
                int mFirst = (int) ((j.fileOffset + moovAt) / pl);
                int mLast = (int) Math.min(last, (j.fileOffset + moovAt + moovSize - 1) / pl);
                int head = (int) Math.max(2, (4L * 1024 * 1024 + pl - 1) / pl);
                java.util.List<Integer> need = new java.util.ArrayList<>();
                for (int p = first; p <= Math.min(last, first + head); p++) need.add(p);
                for (int p = mFirst; p <= mLast; p++) if (!need.contains(p)) need.add(p);
                // the guessed end goes back to normal; only the index stays first
                int tail = (int) Math.max(2, (16L * 1024 * 1024 + pl - 1) / pl);
                for (int p = Math.max(first + head + 1, last - tail); p <= last; p++) {
                    if (p < mFirst || p > mLast) th.piecePriority(p, j.watchOnly && !j.keep ? Priority.IGNORE : Priority.DEFAULT);
                }
                for (int p = mFirst; p <= mLast; p++) th.piecePriority(p, Priority.TOP_PRIORITY);
                j.startNeed = toArray(need);
                j.keepTailFrom = mFirst > first + head ? mFirst : Integer.MAX_VALUE;
                if (j.watchOnly && !j.keep) { j.winAt = -1000; }
            } catch (Throwable ignored) { }
        }, "torrent-index").start();
    }

    /** Bytes of the video at {@code pos}, waiting (up to a minute) for the pieces that hold them. */
    private static byte[] readAt(Job j, long pos, int len) throws Exception {
        TorrentHandle th = j.th;
        if (th == null || len <= 0) return null;
        int pl = j.ti.pieceLength();
        int a = (int) ((j.fileOffset + pos) / pl), b = (int) ((j.fileOffset + pos + len - 1) / pl);
        for (int p = a; p <= b; p++) {
            th.piecePriority(p, Priority.TOP_PRIORITY);
            for (int w = 0; w < 600 && !th.havePiece(p); w++) {
                if (j.stopped || j.th != th) return null;
                Thread.sleep(100);
            }
            if (!th.havePiece(p)) return null;
        }
        File f = new File(j.dir, j.ti.files().filePath(j.file));
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            raf.seek(pos);
            byte[] out = new byte[len];
            raf.readFully(out);
            return out;
        }
    }

    /**
     * What the player waits for, when a read of a torrent has waited more than a moment (Sơn 20/12):
     * {text, done 0–1000 or -1, short text for the small pill}; null when nothing waits.
     */
    public static Object[] waitHint() {
        long now = System.currentTimeMillis();
        for (Job j : JOBS) {
            if (j.waitPiece < 0 || now - j.waitSince < 700 || j.stopped) continue;
            TorrentHandle th = j.th;
            if (th == null) continue;
            if (j.paused) return new Object[]{"Torrent đang tạm dừng · bấm Tải tiếp trong mục Torrent", -1, "Tạm dừng"};
            String speed;
            int peers;
            try {
                TorrentStatus st = th.status();
                speed = App.humanSize(st.downloadRate()) + "/s";
                peers = st.numPeers();
            } catch (Exception e) {
                speed = "";
                peers = -1;
            }
            if (peers == 0) return new Object[]{"Chưa có nguồn nào chia sẻ, đang tìm…", -1, "0 nguồn"};
            String tail = (speed.isEmpty() ? "" : " · " + speed) + (peers > 0 ? " · " + peers + " nguồn" : "");
            int[] need = j.startNeed;
            if (need != null && need.length > 0) {
                int have = 0;
                for (int p : need) if (th.havePiece(p)) have++;
                if (have < need.length) {
                    long pl = j.ti.pieceLength();
                    int pc = (int) (have * 100L / need.length);
                    return new Object[]{"Đang tải đầu phim " + mb(have * pl) + "/" + mb(need.length * pl) + " MB" + tail,
                            (int) (have * 1000L / need.length), pc + "%"};
                }
            }
            return new Object[]{"Đang tải đoạn phim tiếp theo" + tail, -1, speed.isEmpty() ? "Đang tải" : speed};
        }
        return null;
    }

    private static String mb(long b) {
        double m = b / 1048576.0;
        return m < 10 ? String.format(Locale.ROOT, "%.1f", m).replace('.', ',') : String.valueOf(Math.round(m));
    }

    /** A finished file of the torrent

    /** A finished file of the torrent, read as it is (the other ticked files when saving). */
    static LocalServer.Source doneFile(File f, String name) {
        return new LocalServer.Source() {
            @Override public long size() { return f.length(); }
            @Override public String name() { return name; }
            @Override public InputStream open(long offset) throws IOException {
                java.io.FileInputStream in = new java.io.FileInputStream(f);
                long left = offset;
                while (left > 0) {
                    long k = in.skip(left);
                    if (k <= 0) break;
                    left -= k;
                }
                return in;
            }
        };
    }

    /**
     * The torrent's file list, fetched from the swarm before anything is downloaded (for the list of
     * files to tick). Takes up to a minute when few people share it.
     */
    public static byte[] meta(Context ctx, String magnet) throws IOException {
        File d = AppDirs.sub(ctx.getApplicationContext(), "torrent/meta-" + Long.toString(System.currentTimeMillis(), 36));
        try {
            byte[] b = session().fetchMagnet(magnet, 60, d);
            if (b == null) throw new IOException("Không lấy được danh sách file (chưa có ai chia sẻ torrent này trả lời)");
            return b;
        } finally {
            SettingsDialog.wipe(d);
            //noinspection ResultOfMethodCallIgnored
            d.delete();
        }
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
                        j.lastRead = System.currentTimeMillis();
                        if (j.watchOnly && !j.keep) window(j, piece);
                        TorrentHandle th = j.th;
                        long waited = 0;
                        if (th != null && !th.havePiece(piece)) { j.waitSince = System.currentTimeMillis(); j.waitPiece = piece; }
                        while (!j.stopped && th != null && !th.havePiece(piece)) {
                            j.lastRead = System.currentTimeMillis();
                            if (waited % 2000 == 0) {
                                int last = (int) ((j.fileOffset + j.fileSize - 1) / pl);
                                for (int p = piece; p <= Math.min(last, piece + 6); p++) th.piecePriority(p, Priority.TOP_PRIORITY);
                            }
                            try { Thread.sleep(200); } catch (InterruptedException e) { throw new IOException(e); }
                            waited += 200;
                            th = j.th;
                        }
                        if (j.waitPiece == piece) j.waitPiece = -1;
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
