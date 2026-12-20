package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * TorBox (torbox.app): a cloud that fetches a torrent on its own servers and plays it back over HTTPS, so the phone
 * downloads nothing but the stream (Sơn 20/12, PikPak's 10 TB is full). Sơn's own account and API key, typed in the
 * app; only what he pastes himself (no search). API: https://api-docs.torbox.app (form data to create, Bearer key,
 * the key as ?token= for download links).
 */
final class TorBox {

    private TorBox() { }

    private static final String API = "https://api.torbox.app/v1/api";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build();

    /** A TorBox answer with success false: {@code code} is TorBox's error ("MONTHLY_LIMIT", "BAD_TOKEN"…). */
    static final class Error extends IOException {
        final String code;
        Error(String code, String msg) { super(msg); this.code = code == null ? "" : code; }
    }

    static final class File {
        int id;
        String name, mime;
        long size;
        boolean video() {
            String n = name.toLowerCase(Locale.ROOT);
            return (mime != null && mime.startsWith("video/"))
                    || n.matches(".*\\.(mp4|mkv|avi|mov|wmv|webm|m4v|ts|m2ts|flv|rmvb|mpg|mpeg)$");
        }
    }

    static final class Item {
        int id;
        String name = "", state = "";
        long size, speed;
        float progress;
        boolean ready;
        String expires = "";
        final List<File> files = new ArrayList<>();

        /** Video files, largest first. */
        List<File> videos() {
            List<File> v = new ArrayList<>();
            for (File f : files) if (f.video()) v.add(f);
            java.util.Collections.sort(v, (a, b) -> Long.compare(b.size, a.size));
            return v;
        }
    }

    // ------------------------------------------------------------------ key

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("torbox", Context.MODE_PRIVATE);
    }

    static String key(Context c) {
        String s = sp(c).getString("key", "");
        return s.isEmpty() ? "" : Secret.dec(s);
    }

    static boolean hasKey(Context c) { return !key(c).isEmpty(); }

    static void setKey(Context c, String k) {
        String v = k == null ? "" : k.trim();
        sp(c).edit().putString("key", v.isEmpty() ? "" : Secret.enc(v)).remove("plan").apply();
    }

    static String keyHint(Context c) {
        String k = key(c);
        return k.length() < 8 ? "" : "…" + k.substring(k.length() - 4);
    }

    /** "Free", "Essential"… from the last check, or "". */
    static String plan(Context c) { return sp(c).getString("plan", ""); }

    // ------------------------------------------------------------------ calls

    private static JSONObject send(Request.Builder b, Context c) throws IOException {
        String key = key(c);
        if (key.isEmpty()) throw new Error("NO_KEY", "Chưa có khoá TorBox");
        try (Response r = HTTP.newCall(b.header("Authorization", "Bearer " + key).build()).execute()) {
            String s = r.body() != null ? r.body().string() : "";
            JSONObject j;
            try { j = new JSONObject(s); } catch (Exception e) { throw new IOException("TorBox trả lỗi " + r.code()); }
            if (!j.optBoolean("success", false)) {
                String code = j.optString("error", "");
                throw new Error(code, message(code, j.optString("detail", ""), j.optJSONObject("data")));
            }
            return j;
        }
    }

    /** TorBox's error codes in Vietnamese; its own sentence otherwise. */
    private static String message(String code, String detail, JSONObject data) {
        switch (code == null ? "" : code) {
            case "BAD_TOKEN": case "AUTH_ERROR": case "NO_AUTH": return "TorBox không nhận khoá (khoá sai hoặc đã đổi)";
            case "MONTHLY_LIMIT": return "Hết lượt tải tháng này của gói TorBox"
                    + (data != null && data.has("monthly_limit") ? " (" + data.optInt("monthly_limit") + " lượt)" : "");
            case "ACTIVE_LIMIT": return "Gói TorBox chỉ tải được " + (data != null ? data.optInt("active_limit", 1) : 1)
                    + " torrent cùng lúc: xoá bớt hoặc chờ cái đang tải xong";
            case "DOWNLOAD_TOO_LARGE": return "Torrent lớn quá giới hạn gói TorBox (gói miễn phí tối đa 10 GB)";
            case "DOWNLOAD_NOT_CACHED": return "TorBox chưa có sẵn torrent này";
            case "COOLDOWN_LIMIT": return "TorBox bắt chờ một lúc rồi mới thêm tiếp";
            default: return detail != null && !detail.isEmpty() ? "TorBox: " + detail : "TorBox báo lỗi " + code;
        }
    }

    /** Checks the key and remembers the plan. */
    static String checkPlan(Context c) throws IOException {
        JSONObject d = send(new Request.Builder().url(API + "/user/me").get(), c).optJSONObject("data");
        int p = d == null ? -1 : d.optInt("plan", -1);
        String name = p == 0 ? "Free" : p == 1 ? "Essential" : p == 2 ? "Pro" : p == 3 ? "Standard" : "";
        sp(c).edit().putString("plan", name).apply();
        return name;
    }

    /** Adds a magnet; TorBox's id for it. */
    static int add(Context c, String magnet) throws IOException {
        RequestBody body = new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("magnet", magnet)
                .addFormDataPart("seed", "3")          // don't seed from TorBox once done
                .addFormDataPart("allow_zip", "false")
                .build();
        JSONObject d = send(new Request.Builder().url(API + "/torrents/createtorrent").post(body), c).optJSONObject("data");
        if (d == null || !d.has("torrent_id")) throw new IOException("TorBox không trả mã torrent");
        return d.optInt("torrent_id");
    }

    /** Adds a .torrent file. */
    static int addFile(Context c, java.io.File torrent) throws IOException {
        RequestBody body = new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", torrent.getName(), RequestBody.create(torrent, MediaType.get("application/x-bittorrent")))
                .addFormDataPart("seed", "3")
                .addFormDataPart("allow_zip", "false")
                .build();
        JSONObject d = send(new Request.Builder().url(API + "/torrents/createtorrent").post(body), c).optJSONObject("data");
        if (d == null || !d.has("torrent_id")) throw new IOException("TorBox không trả mã torrent");
        return d.optInt("torrent_id");
    }

    static List<Item> list(Context c) throws IOException {
        JSONObject j = send(new Request.Builder().url(API + "/torrents/mylist?bypass_cache=true").get(), c);
        List<Item> out = new ArrayList<>();
        JSONArray a = j.optJSONArray("data");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(item(o));
        }
        return out;
    }

    static Item get(Context c, int id) throws IOException {
        JSONObject j = send(new Request.Builder().url(API + "/torrents/mylist?bypass_cache=true&id=" + id).get(), c);
        JSONObject o = j.optJSONObject("data");
        if (o == null) {
            JSONArray a = j.optJSONArray("data");
            o = a != null && a.length() > 0 ? a.optJSONObject(0) : null;
        }
        if (o == null) throw new IOException("TorBox không còn torrent này");
        return item(o);
    }

    private static Item item(JSONObject o) {
        Item it = new Item();
        it.id = o.optInt("id");
        it.name = o.optString("name", "");
        it.size = o.optLong("size", 0);
        it.progress = (float) o.optDouble("progress", 0);
        it.speed = o.optLong("download_speed", 0);
        it.state = o.optString("download_state", "");
        it.ready = o.optBoolean("download_finished", false) && o.optBoolean("download_present", false);
        it.expires = o.optString("expires_at", "");
        if ("null".equals(it.expires)) it.expires = "";
        JSONArray fs = o.optJSONArray("files");
        for (int i = 0; fs != null && i < fs.length(); i++) {
            JSONObject f = fs.optJSONObject(i);
            if (f == null) continue;
            File x = new File();
            x.id = f.optInt("id");
            x.name = f.optString("short_name", f.optString("name", ""));
            int slash = x.name.lastIndexOf('/');
            if (slash >= 0) x.name = x.name.substring(slash + 1);
            x.size = f.optLong("size", 0);
            x.mime = f.optString("mimetype", "");
            it.files.add(x);
        }
        if (it.name.isEmpty() && !it.files.isEmpty()) it.name = it.files.get(0).name;
        return it;
    }

    /** A playable HTTPS link for one file (valid a few hours). */
    static String link(Context c, int torrentId, int fileId) throws IOException {
        HttpUrl u = HttpUrl.get(API + "/torrents/requestdl").newBuilder()
                .addQueryParameter("token", key(c))
                .addQueryParameter("torrent_id", String.valueOf(torrentId))
                .addQueryParameter("file_id", String.valueOf(fileId))
                .build();
        JSONObject j = send(new Request.Builder().url(u).get(), c);
        String url = j.optString("data", "");
        if (!url.startsWith("http")) throw new IOException("TorBox không trả link xem");
        return url;
    }

    static void delete(Context c, int id) throws IOException {
        JSONObject b;
        try { b = new JSONObject().put("torrent_id", id).put("operation", "delete"); } catch (Exception e) { throw new IOException(e); }
        send(new Request.Builder().url(API + "/torrents/controltorrent").post(RequestBody.create(b.toString(), JSON)), c);
    }

    /** "45% · 3,2 MB/s", "Xong", "Đang chờ"… */
    static String info(Item it) {
        if (it.ready) return "Xong · " + App.humanSize(it.size) + (it.expires.isEmpty() ? "" : " · xoá nếu 30 ngày không mở");
        String st = it.state.toLowerCase(Locale.ROOT);
        String s = Math.round(it.progress * 100) + "%";
        if (it.speed > 0) s += " · " + App.humanSize(it.speed) + "/s";
        if (st.contains("metadl") || st.contains("checking")) s += " · đang lấy thông tin";
        else if (st.contains("stalled")) s += " · chưa có nguồn";
        else if (st.contains("queued")) s += " · đang xếp hàng";
        else if (!st.isEmpty() && !st.contains("download")) s += " · " + it.state;
        return s;
    }
}
