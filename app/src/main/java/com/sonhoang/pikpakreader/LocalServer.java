package com.sonhoang.pikpakreader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tiny HTTP server on 127.0.0.1 that serves NAS files and torrents being downloaded, with Range support,
 * so every player (VLC, ExoPlayer, MX, Just Player…) can play and seek them like a normal web video.
 */
public final class LocalServer {

    private LocalServer() { }

    /** Something that can be read from any offset. */
    public interface Source {
        long size() throws IOException;
        InputStream open(long offset) throws IOException;
        String name();
    }

    private static ServerSocket server;
    private static final Map<String, Source> SOURCES = new ConcurrentHashMap<>();
    private static final ExecutorService POOL = Executors.newCachedThreadPool();

    private static synchronized int port() throws IOException {
        if (server == null || server.isClosed()) {
            server = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
            final ServerSocket ss = server;
            Thread t = new Thread(() -> {
                while (!ss.isClosed()) {
                    try {
                        Socket s = ss.accept();
                        POOL.execute(() -> serve(s));
                    } catch (IOException e) {
                        break;
                    }
                }
            }, "local-server");
            t.setDaemon(true);
            t.start();
        }
        return server.getLocalPort();
    }

    /** URL a player can open for this source (valid while the app runs). */
    public static String url(Source src) throws IOException {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        SOURCES.put(token, src);
        String name = src.name().replaceAll("[^A-Za-z0-9._-]+", "_");
        return "http://127.0.0.1:" + port() + "/" + token + "/" + name;
    }

    public static Source nasFile(Nas n, String path, long knownSize) {
        return new Source() {
            long size = knownSize;
            @Override public long size() throws IOException {
                if (size <= 0) size = NasFs.size(n, path);
                return size;
            }
            @Override public InputStream open(long offset) throws IOException { return NasFs.open(n, path, offset); }
            @Override public String name() { return NasFs.nameOf(path); }
        };
    }

    private static String mime(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".mp4") || n.endsWith(".m4v")) return "video/mp4";
        if (n.endsWith(".mkv")) return "video/x-matroska";
        if (n.endsWith(".webm")) return "video/webm";
        if (n.endsWith(".avi")) return "video/x-msvideo";
        if (n.endsWith(".mov")) return "video/quicktime";
        if (n.endsWith(".ts") || n.endsWith(".m2ts")) return "video/mp2t";
        if (n.endsWith(".m3u8")) return "application/vnd.apple.mpegurl";
        if (n.endsWith(".m4s")) return "video/iso.segment";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".flac")) return "audio/flac";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".srt")) return "application/x-subrip";
        return "application/octet-stream";
    }

    private static void serve(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(60000);
            BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.ISO_8859_1));
            String first = in.readLine();
            if (first == null) return;
            String[] parts = first.split(" ");
            if (parts.length < 2) return;
            boolean head = "HEAD".equals(parts[0]);
            long from = 0, to = -1;
            boolean ranged = false;
            String line;
            while ((line = in.readLine()) != null && !line.isEmpty()) {
                String low = line.toLowerCase(Locale.ROOT);
                if (low.startsWith("range:") && low.contains("bytes=")) {
                    String r = low.substring(low.indexOf("bytes=") + 6).trim();
                    int dash = r.indexOf('-');
                    try {
                        if (dash > 0) from = Long.parseLong(r.substring(0, dash).trim());
                        String end = r.substring(dash + 1).trim();
                        if (!end.isEmpty() && !end.contains(",")) to = Long.parseLong(end);
                        ranged = true;
                    } catch (Exception ignored) { }
                }
            }
            String path = parts[1];
            String[] seg = path.split("/");
            Source src = seg.length > 1 ? SOURCES.get(seg[1]) : null;
            OutputStream out = sock.getOutputStream();
            if (src == null) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                return;
            }
            long size = src.size();
            if (size > 0 && (to < 0 || to >= size)) to = size - 1;
            if (size > 0 && from >= size) {
                out.write(("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + size
                        + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                return;
            }
            long len = size > 0 ? to - from + 1 : -1;
            StringBuilder h = new StringBuilder();
            h.append(ranged ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
            h.append("Content-Type: ").append(mime(src.name())).append("\r\n");
            h.append("Accept-Ranges: bytes\r\n");
            if (len >= 0) h.append("Content-Length: ").append(len).append("\r\n");
            if (ranged && size > 0) h.append("Content-Range: bytes ").append(from).append('-').append(to).append('/').append(size).append("\r\n");
            h.append("Connection: close\r\n\r\n");
            out.write(h.toString().getBytes(StandardCharsets.ISO_8859_1));
            if (head) return;
            try (InputStream data = src.open(from)) {
                byte[] buf = new byte[256 * 1024];
                long left = len;
                while (left != 0) {
                    int want = left < 0 ? buf.length : (int) Math.min(buf.length, left);
                    int n = data.read(buf, 0, want);
                    if (n <= 0) break;
                    out.write(buf, 0, n);
                    if (left > 0) left -= n;
                }
                out.flush();
            }
        } catch (Exception ignored) {
            // player closed the connection (seek, stop): normal
        }
    }
}
