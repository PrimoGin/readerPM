package com.sonhoang.pikpakreader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.FormBody;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** qBittorrent Web API v2 on the NAS: add magnets, list torrents, find the video inside the NAS share. */
public final class QBit {

    private QBit() { }

    public static class Torrent {
        public String hash, name, state, savePath, contentPath;
        public double progress;
        public long dlspeed, eta, size, left;
        public boolean seq;
        public boolean done() { return progress >= 0.999; }
    }

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();
    private static final Map<String, String> SID = new HashMap<>();   // nas id -> cookie

    private static String base(Nas n) throws IOException {
        return "http://" + n.host() + ":" + n.qbPort;
    }

    private static Request.Builder req(Nas n, String path) throws IOException {
        String b = base(n);
        Request.Builder r = new Request.Builder().url(b + path).header("Referer", b + "/").header("Origin", b);
        String sid = SID.get(n.id);
        if (sid != null) r.header("Cookie", sid);
        return r;
    }

    private static void login(Nas n) throws IOException {
        RequestBody body = new FormBody.Builder().add("username", n.qbUser).add("password", n.qbPass).build();
        try (Response r = HTTP.newCall(req(n, "/api/v2/auth/login").post(body).build()).execute()) {
            String text = r.body() == null ? "" : r.body().string();
            if (r.code() == 403) throw new IOException("qBittorrent tạm chặn đăng nhập (sai mật khẩu nhiều lần), thử lại sau");
            String cookie = null;
            for (String c : r.headers("Set-Cookie")) if (c.startsWith("SID=")) cookie = c.split(";")[0];
            if (cookie == null && !text.trim().startsWith("Ok")) throw new IOException("Sai tên đăng nhập hoặc mật khẩu qBittorrent");
            if (cookie != null) SID.put(n.id, cookie);
        }
    }

    /** Call with one re-login when the session expired. */
    private static String call(Nas n, String path, RequestBody post) throws IOException {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!SID.containsKey(n.id) && !n.qbUser.isEmpty()) login(n);
            Request.Builder b = req(n, path);
            if (post != null) b.post(post);
            try (Response r = HTTP.newCall(b.build()).execute()) {
                if (r.code() == 403 && attempt == 0) { SID.remove(n.id); login(n); continue; }
                if (!r.isSuccessful()) throw new IOException("qBittorrent trả lỗi " + r.code());
                return r.body() == null ? "" : r.body().string();
            } catch (java.net.ConnectException e) {
                n.resetRoute();
                throw new IOException("Không vào được qBittorrent ở cổng " + n.qbPort + " trên " + n.name);
            }
        }
        throw new IOException("Không đăng nhập được qBittorrent");
    }

    public static String version(Nas n) throws IOException {
        return call(n, "/api/v2/app/version", null).trim();
    }

    public static List<Torrent> list(Nas n) throws IOException {
        JSONArray a;
        try { a = new JSONArray(call(n, "/api/v2/torrents/info?sort=added_on&reverse=true", null)); }
        catch (org.json.JSONException e) { throw new IOException("qBittorrent trả dữ liệu lạ"); }
        List<Torrent> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Torrent t = new Torrent();
            t.hash = o.optString("hash");
            t.name = o.optString("name");
            t.state = o.optString("state");
            t.savePath = o.optString("save_path");
            t.contentPath = o.optString("content_path");
            t.progress = o.optDouble("progress", 0);
            t.dlspeed = o.optLong("dlspeed");
            t.eta = o.optLong("eta");
            t.size = o.optLong("size");
            t.left = o.optLong("amount_left");
            t.seq = o.optBoolean("seq_dl");
            out.add(t);
        }
        return out;
    }

    /** Add a magnet; streaming-friendly order (sequential, first and last pieces first). */
    public static void add(Nas n, String magnet) throws IOException {
        RequestBody body = new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("urls", magnet)
                .addFormDataPart("sequentialDownload", "true")
                .addFormDataPart("firstLastPiecePrio", "true")
                .build();
        String r = call(n, "/api/v2/torrents/add", body).trim();
        if (r.startsWith("Fails")) throw new IOException("qBittorrent không nhận magnet này (có thể đã có sẵn)");
    }

    /**
     * Adds the torrent's info (fetched on the phone) with only the ticked files: added stopped, the
     * other files set to "do not download", then started. {@code skip} are file indexes in the torrent.
     */
    public static void addPicked(Nas n, byte[] torrent, String hash, java.util.Set<Integer> skip) throws IOException {
        boolean hold = skip != null && !skip.isEmpty();
        MultipartBody.Builder b = new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("torrents", "readerPM.torrent",
                        RequestBody.create(torrent, okhttp3.MediaType.get("application/x-bittorrent")))
                .addFormDataPart("sequentialDownload", "true")
                .addFormDataPart("firstLastPiecePrio", "true");
        // qBittorrent 4 says "paused", 5 says "stopped"
        if (hold) b.addFormDataPart("paused", "true").addFormDataPart("stopped", "true");
        String r = call(n, "/api/v2/torrents/add", b.build()).trim();
        if (r.startsWith("Fails")) throw new IOException("qBittorrent không nhận torrent này (có thể đã có sẵn)");
        if (!hold) return;
        StringBuilder ids = new StringBuilder();
        for (int i : skip) ids.append(ids.length() == 0 ? "" : "|").append(i);
        IOException last = null;
        for (int k = 0; k < 10; k++) {
            try {
                call(n, "/api/v2/torrents/filePrio", new FormBody.Builder().add("hash", hash)
                        .add("id", ids.toString()).add("priority", "0").build());
                last = null;
                break;
            } catch (IOException e) {
                last = e;   // just added: qBittorrent may not list it yet
                try { Thread.sleep(500); } catch (InterruptedException ie) { throw new IOException(ie); }
            }
        }
        boolean started = false;
        for (String p : new String[]{"/api/v2/torrents/start", "/api/v2/torrents/resume"}) {
            try {
                call(n, p, new FormBody.Builder().add("hashes", hash).build());
                started = true;
                break;
            } catch (IOException ignored) { }
        }
        if (last != null) throw new IOException("Đã gửi torrent nhưng chưa bỏ được file không chọn: " + last.getMessage());
        if (!started) throw new IOException("Đã gửi torrent đang dừng, bấm chạy trong qBittorrent");
    }

    public static void delete(Nas n, String hash, boolean files) throws IOException {
        call(n, "/api/v2/torrents/delete", new FormBody.Builder().add("hashes", hash)
                .add("deleteFiles", files ? "true" : "false").build());
    }

    public static void sequential(Nas n, String hash) throws IOException {
        call(n, "/api/v2/torrents/toggleSequentialDownload", new FormBody.Builder().add("hashes", hash).build());
    }

    /** The biggest video of a torrent: where it is on the NAS and where it starts inside the torrent. */
    public static class Video {
        public String nasPath, name;
        public long size, torrentOffset;
        public int pieceSize;
    }

    public static Video mainVideo(Nas n, Torrent t) throws IOException {
        JSONArray a;
        try { a = new JSONArray(call(n, "/api/v2/torrents/files?hash=" + t.hash, null)); }
        catch (org.json.JSONException e) { throw new IOException("qBittorrent trả dữ liệu lạ"); }
        Video best = null;
        long offset = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject f = a.optJSONObject(i);
            if (f == null) continue;
            String name = f.optString("name");
            long size = f.optLong("size");
            boolean video = name.toLowerCase().matches(".*\\.(mp4|mkv|avi|mov|wmv|webm|m4v|ts|m2ts|flv|rmvb|mpg|mpeg)$");
            if (video && (best == null || size > best.size)) {
                best = new Video();
                best.name = name;
                best.size = size;
                best.torrentOffset = offset;
            }
            offset += size;
        }
        if (best == null) throw new IOException("Torrent này không có file video");
        String sp = t.savePath.endsWith("/") ? t.savePath : t.savePath + "/";
        best.nasPath = sp + best.name;
        try {
            best.pieceSize = new JSONObject(call(n, "/api/v2/torrents/properties?hash=" + t.hash, null)).optInt("piece_size");
        } catch (org.json.JSONException e) {
            best.pieceSize = 0;
        }
        return best;
    }

    /** 2 = downloaded, per piece. */
    static int[] pieceStates(Nas n, String hash) throws IOException {
        try {
            JSONArray a = new JSONArray(call(n, "/api/v2/torrents/pieceStates?hash=" + hash, null));
            int[] out = new int[a.length()];
            for (int i = 0; i < out.length; i++) out[i] = a.optInt(i);
            return out;
        } catch (org.json.JSONException e) {
            throw new IOException("qBittorrent trả dữ liệu lạ");
        }
    }

    /**
     * The video read through the NAS share; while the torrent is still downloading, a read waits until
     * qBittorrent has the pieces it covers (instead of returning the empty parts of the file).
     */
    public static LocalServer.Source source(Nas n, Torrent t, Video v, String sharePath) {
        LocalServer.Source file = LocalServer.nasFile(n, sharePath, v.size);
        if (t.done() || v.pieceSize <= 0) return file;
        return new LocalServer.Source() {
            int[] states;
            long statesAt;

            synchronized boolean have(long pos) throws IOException {
                int piece = (int) ((v.torrentOffset + pos) / v.pieceSize);
                if (states == null || System.currentTimeMillis() - statesAt > 1500) {
                    states = pieceStates(n, t.hash);
                    statesAt = System.currentTimeMillis();
                }
                return piece < states.length && states[piece] == 2;
            }

            @Override public long size() { return v.size; }
            @Override public String name() { return NasFs.nameOf(sharePath); }
            @Override public java.io.InputStream open(long offset) throws IOException {
                for (int i = 0; i < 600 && !have(offset); i++) {           // up to ~2 minutes
                    try { Thread.sleep(200); } catch (InterruptedException e) { throw new IOException(e); }
                }
                java.io.InputStream in = file.open(offset);
                return new java.io.FilterInputStream(in) {
                    long pos = offset;
                    @Override public int read(byte[] b, int off, int len) throws IOException {
                        long pieceEnd = ((v.torrentOffset + pos) / v.pieceSize + 1) * v.pieceSize - v.torrentOffset;
                        int i = 0;
                        while (!have(pos)) {
                            if (++i > 600) return -1;
                            try { Thread.sleep(200); } catch (InterruptedException e) { throw new IOException(e); }
                        }
                        int r = super.read(b, off, (int) Math.max(1, Math.min(len, pieceEnd - pos)));
                        if (r > 0) pos += r;
                        return r;
                    }
                };
            }
        };
    }

    /** NAS save path prefix -> share-relative prefix, learned once per NAS. */
    private static final Map<String, String[]> MAP = new HashMap<>();

    /**
     * The same file as seen through the NAS share: tries the path's tails ("srv/.../Phim/x.mkv",
     * "Phim/x.mkv", "x.mkv"…) until one exists in the share.
     */
    public static String toShare(Nas n, String nasPath) throws IOException {
        String p = NasFs.trim(nasPath);
        String[] known = MAP.get(n.id);
        if (known != null && p.startsWith(known[0])) {
            String cand = NasFs.join(known[1], p.substring(known[0].length()));
            if (NasFs.exists(n, cand)) return cand;
        }
        String[] parts = p.split("/");
        for (int i = 0; i < parts.length; i++) {
            StringBuilder sb = new StringBuilder();
            for (int k = i; k < parts.length; k++) { if (sb.length() > 0) sb.append('/'); sb.append(parts[k]); }
            String cand = sb.toString();
            if (NasFs.exists(n, cand)) {
                StringBuilder pre = new StringBuilder();
                for (int k = 0; k < i; k++) { if (pre.length() > 0) pre.append('/'); pre.append(parts[k]); }
                MAP.put(n.id, new String[]{pre.length() == 0 ? "" : pre + "/", ""});
                return cand;
            }
        }
        throw new IOException("Không thấy file này trong thư mục chia sẻ \"" + n.path
                + "\". Thư mục tải của qBittorrent cần nằm trong thư mục chia sẻ đó.");
    }
}
