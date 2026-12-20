package com.sonhoang.pikpakreader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How many share a torrent (seeders) and how many are fetching it (leechers), asked of its trackers
 * (Sơn 20/12: to know whether to pick another source before waiting). UDP (BEP 15) and HTTP scrape,
 * several trackers at once, the best answer within a few seconds. A torrent with no tracker (DHT only)
 * has no count.
 */
final class TrackerScrape {

    private TrackerScrape() { }

    static final class Count {
        int seeders = -1, leechers = -1;
        int trackers;      // how many answered
        boolean known() { return seeders >= 0; }
    }

    /** Trackers of a magnet ("tr=") and of a .torrent's info (may be null). */
    static List<String> trackers(String magnet, byte[] torrent) {
        Set<String> out = new LinkedHashSet<>();
        if (magnet != null) {
            Matcher m = Pattern.compile("[?&]tr=([^&]+)").matcher(magnet);
            while (m.find()) {
                try { out.add(java.net.URLDecoder.decode(m.group(1), "UTF-8")); } catch (Exception ignored) { }
            }
        }
        if (torrent != null) {
            // tracker links are bencoded strings "<length>:<url>" in "announce" / "announce-list"
            String b = new String(torrent, StandardCharsets.ISO_8859_1);
            Matcher m = Pattern.compile("(\\d{1,4}):(?=(?:udp|https?)://)").matcher(b);
            while (m.find()) {
                int len = Integer.parseInt(m.group(1));
                if (m.end() + len <= b.length()) out.add(b.substring(m.end(), m.end() + len));
            }
        }
        return new ArrayList<>(out);
    }

    /** Asks up to 8 trackers at once, waits at most 6 s; the largest counts win. */
    static Count ask(String hashHex, List<String> trackers) {
        Count best = new Count();
        if (hashHex == null || hashHex.length() != 40 || trackers.isEmpty()) return best;
        byte[] hash = new byte[20];
        for (int i = 0; i < 20; i++) hash[i] = (byte) Integer.parseInt(hashHex.substring(i * 2, i * 2 + 2), 16);
        List<String> use = trackers.subList(0, Math.min(8, trackers.size()));
        CountDownLatch done = new CountDownLatch(use.size());
        for (String t : use) {
            new Thread(() -> {
                try {
                    int[] r = t.toLowerCase(Locale.ROOT).startsWith("udp://") ? udp(t, hash) : http(t, hash);
                    if (r != null) synchronized (best) {
                        best.trackers++;
                        if (r[0] > best.seeders) best.seeders = r[0];
                        if (r[1] > best.leechers) best.leechers = r[1];
                    }
                } catch (Throwable ignored) {
                } finally {
                    done.countDown();
                }
            }, "scrape").start();
        }
        try { done.await(6, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        synchronized (best) {
            Count c = new Count();
            c.seeders = best.seeders;
            c.leechers = best.leechers;
            c.trackers = best.trackers;
            return c;
        }
    }

    /** "120 seed · 35 leech" for the sheets, or why there is no number. */
    static String text(Count c, boolean anyTracker) {
        if (!anyTracker) return "Torrent không ghi tracker, không đếm được seed (chỉ tìm nguồn qua DHT)";
        if (!c.known()) return "Tracker không trả lời số seed";
        String s = c.seeders + " seed · " + Math.max(0, c.leechers) + " leech";
        if (c.seeders == 0) return s + " · không ai giữ đủ file, có thể không tải được";
        if (c.seeders < 5) return s + " · ít người chia sẻ, có thể chậm";
        return s;
    }

    private static int[] udp(String tracker, byte[] hash) throws Exception {
        URI u = URI.create(tracker);
        if (u.getHost() == null || u.getPort() <= 0) return null;
        InetAddress addr = InetAddress.getByName(u.getHost());
        try (DatagramSocket s = new DatagramSocket()) {
            s.setSoTimeout(3000);
            int tx = (int) (Math.random() * Integer.MAX_VALUE);
            ByteBuffer c = ByteBuffer.allocate(16);
            c.putLong(0x41727101980L).putInt(0).putInt(tx);
            s.send(new DatagramPacket(c.array(), 16, addr, u.getPort()));
            byte[] in = new byte[64];
            DatagramPacket p = new DatagramPacket(in, in.length);
            s.receive(p);
            ByteBuffer r = ByteBuffer.wrap(in, 0, p.getLength());
            if (p.getLength() < 16 || r.getInt() != 0 || r.getInt() != tx) return null;
            long conn = r.getLong();
            ByteBuffer q = ByteBuffer.allocate(36);
            q.putLong(conn).putInt(2).putInt(tx).put(hash);
            s.send(new DatagramPacket(q.array(), 36, addr, u.getPort()));
            p = new DatagramPacket(in, in.length);
            s.receive(p);
            r = ByteBuffer.wrap(in, 0, p.getLength());
            if (p.getLength() < 20 || r.getInt() != 2 || r.getInt() != tx) return null;
            int seeders = r.getInt();
            r.getInt();                        // completed
            int leechers = r.getInt();
            return new int[]{seeders, leechers};
        }
    }

    private static int[] http(String tracker, byte[] hash) throws Exception {
        int k = tracker.lastIndexOf('/');
        if (k < 0 || !tracker.startsWith("http") || !tracker.substring(k + 1).startsWith("announce")) return null;
        StringBuilder q = new StringBuilder();
        for (byte b : hash) q.append('%').append(String.format(Locale.ROOT, "%02X", b & 0xff));
        String url = tracker.substring(0, k + 1) + "scrape" + tracker.substring(k + 1 + "announce".length());
        url += (url.contains("?") ? "&" : "?") + "info_hash=" + q;
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(3000);
        h.setReadTimeout(3000);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0 && bo.size() < 65536) bo.write(buf, 0, n);
            String s = new String(bo.toByteArray(), StandardCharsets.ISO_8859_1);
            Matcher c = Pattern.compile("8:completei(\\d+)e").matcher(s);
            Matcher l = Pattern.compile("10:incompletei(\\d+)e").matcher(s);
            if (!c.find()) return null;
            return new int[]{Integer.parseInt(c.group(1)), l.find() ? Integer.parseInt(l.group(1)) : 0};
        } finally {
            h.disconnect();
        }
    }
}
