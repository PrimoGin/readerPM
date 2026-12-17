package com.sonhoang.pikpakreader;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import org.json.JSONArray;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Saves one file over several connections at once, the way download managers do (MDM, IDM):
 * the file is cut into parts, each part comes over its own connection with a Range request and
 * is written straight to its place in the file. When a part finishes early it takes over half of
 * the biggest part still left, so all connections stay busy to the end.
 * <p>
 * Parts and how far each has come are kept in the job ({@link Part#toJson}), so a download that
 * was stopped (app closed, connection lost, paused) carries on every part from where it was.
 */
final class MultiGet {

    private MultiGet() { }

    /** Thrown when the file should simply be tried again later (network trouble). */
    static class Retry extends Exception {
        Retry(String m) { super(m); }
        Retry(Exception e) { super(e.getMessage(), e); }
    }

    /** Thrown when the user paused the job: nothing is wrong, the parts are kept. */
    static class Paused extends Exception {
        Paused() { super("Đã tạm dừng"); }
    }

    /** A byte range of the file and how much of it is on disk. Its end can move (work stealing). */
    static final class Part {
        final long start;
        long end;      // exclusive
        long done;

        Part(long start, long end, long done) { this.start = start; this.end = end; this.done = done; }

        synchronized long pos() { return start + done; }
        synchronized long left() { return Math.max(0, end - start - done); }
        synchronized boolean finished() { return start + done >= end; }

        static JSONArray toJson(List<Part> parts) {
            JSONArray a = new JSONArray();
            if (parts == null) return a;
            for (Part p : parts) {
                synchronized (p) {
                    JSONArray x = new JSONArray();
                    x.put(p.start).put(p.end).put(p.done);
                    a.put(x);
                }
            }
            return a;
        }

        static List<Part> fromJson(JSONArray a) {
            if (a == null || a.length() == 0) return null;
            List<Part> l = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                JSONArray x = a.optJSONArray(i);
                if (x == null || x.length() < 3) return null;
                l.add(new Part(x.optLong(0), x.optLong(1), x.optLong(2)));
            }
            return l;
        }
    }

    /** What the job needs to tell this class. */
    interface Host {
        HttpURLConnection open(long from, long toInclusive) throws IOException;
        /** Called often: progress, and throws {@link Paused} or an exception for a cancel. */
        void progress(long done) throws Exception;
        /** Asks for the parts to be written to disk (the job is saved). */
        void savePoint();
    }

    /** What the server says about the file: its size, and whether it can send a part of it. */
    static final class Probe {
        long size = -1;
        boolean ranges;
        String type, disposition;
    }

    /** One small request (the first byte) to learn the size and whether parts can be asked for. */
    static Probe probe(Host h) throws Retry {
        Probe p = new Probe();
        HttpURLConnection c = null;
        try {
            c = h.open(0, 0);
            int code = c.getResponseCode();
            if (code >= 400) throw new Retry("Máy chủ trả lỗi " + code);
            p.type = c.getContentType();
            p.disposition = c.getHeaderField("Content-Disposition");
            if (code == 206) {
                String cr = c.getHeaderField("Content-Range");     // bytes 0-0/12345
                if (cr != null && cr.contains("/")) {
                    try { p.size = Long.parseLong(cr.substring(cr.lastIndexOf('/') + 1).trim()); } catch (Exception ignored) { }
                }
                p.ranges = p.size > 0;
            } else {
                p.size = c.getContentLengthLong();
            }
        } catch (Retry e) {
            throw e;
        } catch (IOException e) {
            throw new Retry(e);
        } finally {
            if (c != null) {
                try { InputStream in = c.getInputStream(); in.close(); } catch (Exception ignored) { }
                c.disconnect();
            }
        }
        return p;
    }

    /** The first plan: the file cut into {@code n} parts of the same size. */
    static List<Part> plan(long size, int n) {
        List<Part> l = new ArrayList<>();
        long step = size / n;
        for (int i = 0; i < n; i++) {
            long s = i * step, e = i == n - 1 ? size : (i + 1) * step;
            l.add(new Part(s, e, 0));
        }
        return l;
    }

    /** How many connections suit a file of this size (no point cutting a small file in 8). */
    static int connectionsFor(long size, int wanted) {
        long mb = size / (1024 * 1024);
        return (int) Math.max(1, Math.min(wanted, mb / 2));
    }

    /**
     * Fills {@code target} with the parts' bytes, {@code connections} at a time.
     *
     * @param chunk largest range asked for in one request (0 = the whole part); YouTube's video
     *              servers slow down requests over about 10 MB, so those are asked for in pieces.
     */
    static void run(Context c, Uri target, List<Part> parts, int connections, long chunk, Host h) throws Exception {
        ParcelFileDescriptor pfd = c.getContentResolver().openFileDescriptor(target, "rw");
        if (pfd == null) throw new IOException("Không mở được file đích");
        FileOutputStream fos = new FileOutputStream(pfd.getFileDescriptor());
        FileChannel ch = fos.getChannel();
        AtomicReference<Exception> failed = new AtomicReference<>();
        List<Thread> threads = new ArrayList<>();
        Object lock = new Object();
        try {
            int n = Math.max(1, Math.min(connections, 32));
            for (int i = 0; i < n; i++) {
                Thread t = new Thread(() -> {
                    try {
                        Part p;
                        while (failed.get() == null && (p = next(parts, lock)) != null) {
                            fetch(p, ch, chunk, h, failed);
                        }
                    } catch (Exception e) {
                        failed.compareAndSet(null, e);
                    }
                }, "dl-part-" + i);
                threads.add(t);
                t.start();
            }
            // the calling thread reports progress (and checks for pause / cancel) while parts run
            long lastSave = System.currentTimeMillis();
            while (true) {
                boolean alive = false;
                for (Thread t : threads) if (t.isAlive()) { alive = true; break; }
                long done = 0;
                for (Part p : parts) synchronized (p) { done += Math.min(p.done, p.end - p.start); }
                try {
                    h.progress(done);
                } catch (Exception e) {
                    failed.compareAndSet(null, e);
                }
                if (!alive) break;
                if (System.currentTimeMillis() - lastSave > 4000) { h.savePoint(); lastSave = System.currentTimeMillis(); }
                try { Thread.sleep(250); } catch (InterruptedException e) { failed.compareAndSet(null, e); }
            }
            for (Thread t : threads) try { t.join(); } catch (InterruptedException ignored) { }
            h.savePoint();
            Exception e = failed.get();
            if (e != null) throw e;
            for (Part p : parts) if (!p.finished()) throw new Retry("Còn phần chưa tải xong");
            ch.force(false);
        } finally {
            try { ch.close(); } catch (Exception ignored) { }
            try { pfd.close(); } catch (Exception ignored) { }
        }
    }

    /**
     * The next part to work on: one nobody works on yet, else half of the biggest part still left
     * (split off as a new part, so two connections share it).
     */
    private static Part next(List<Part> parts, Object lock) {
        synchronized (lock) {
            for (Part p : parts) {
                synchronized (p) {
                    if (!p.finished() && !BUSY.contains(p)) { BUSY.add(p); return p; }
                }
            }
            Part big = null;
            long most = 0;
            for (Part p : parts) {
                long left = p.left();
                if (left > most) { most = left; big = p; }
            }
            if (big == null || most < 2L * 1024 * 1024) return null;   // too little left to share
            Part split;
            synchronized (big) {
                long pos = big.start + big.done;
                long mid = pos + (big.end - pos) / 2;
                split = new Part(mid, big.end, 0);
                big.end = mid;
            }
            parts.add(split);
            BUSY.add(split);
            return split;
        }
    }

    /** Parts a connection works on right now (by identity). */
    private static final java.util.Set<Part> BUSY =
            java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    /** One connection: fetches the part to its end (which may move closer), trying a few times. */
    private static void fetch(Part p, FileChannel ch, long chunk, Host h, AtomicReference<Exception> failed) throws Exception {
        int tries = 0;
        byte[] buf = new byte[128 * 1024];
        try {
            while (!p.finished() && failed.get() == null) {
                long from = p.pos();
                long to;
                synchronized (p) { to = p.end - 1; }
                if (chunk > 0) to = Math.min(to, from + chunk - 1);
                HttpURLConnection c = null;
                InputStream in = null;
                try {
                    c = h.open(from, to);
                    int code = c.getResponseCode();
                    if (code >= 400) throw new Retry("Máy chủ trả lỗi " + code);
                    if (code != 206) {
                        // the server sends the whole file: only fine for a part starting at 0
                        if (from != 0) throw new Retry("Máy chủ không cho tải nhiều luồng");
                    }
                    in = c.getInputStream();
                    long pos = from;
                    boolean got = false;
                    int n;
                    while (failed.get() == null) {
                        n = in.read(buf);
                        if (n <= 0) break;
                        long end;
                        synchronized (p) { end = p.end; }
                        int keep = (int) Math.min(n, Math.max(0, end - pos));
                        if (keep > 0) {
                            ByteBuffer bb = ByteBuffer.wrap(buf, 0, keep);
                            long at = pos;
                            while (bb.hasRemaining()) at += ch.write(bb, at);
                            pos += keep;
                            synchronized (p) { p.done = pos - p.start; }
                            tries = 0;
                            got = true;
                        }
                        if (pos >= end || (chunk > 0 && pos > to)) break;
                    }
                    if (!got && !p.finished() && failed.get() == null) throw new Retry("Máy chủ không gửi dữ liệu");
                } catch (Retry e) {
                    if (++tries > 3) throw e;
                    Thread.sleep(1500L * tries);
                } catch (IOException e) {
                    if (++tries > 3) throw new Retry(e);
                    Thread.sleep(1500L * tries);
                } finally {
                    try { if (in != null) in.close(); } catch (Exception ignored) { }
                    if (c != null) c.disconnect();
                }
            }
        } finally {
            BUSY.remove(p);
        }
    }

    /** A file name from the Content-Disposition header, or null. */
    static String nameFromDisposition(String cd) {
        if (cd == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)filename\\*\\s*=\\s*[^']*'[^']*'([^;]+)").matcher(cd);
        try {
            if (m.find()) return java.net.URLDecoder.decode(m.group(1).trim(), "UTF-8");
        } catch (Exception ignored) { }
        m = java.util.regex.Pattern.compile("(?i)filename\\s*=\\s*\"?([^\";]+)\"?").matcher(cd);
        if (m.find()) return m.group(1).trim();
        return null;
    }

    static String lower(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }
}
