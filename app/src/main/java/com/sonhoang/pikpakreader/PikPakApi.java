package com.sonhoang.pikpakreader;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal PikPak client (unofficial API, same flow as rclone / OpenList "web" client).
 * No Android classes here, so it can be reused and tested on plain Java.
 */
public class PikPakApi {

    // ---- web client constants (from rclone backend/pikpak and OpenList drivers/pikpak)
    static final String CLIENT_ID = "YUMx5nI8ZU8Ap8pm";
    static final String CLIENT_SECRET = "dbw2OtmVEeuUvIptb1Coyg";
    static final String CLIENT_VERSION = "2.0.0";
    static final String PACKAGE_NAME = "mypikpak.com";
    static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:129.0) Gecko/20100101 Firefox/129.0";
    static final String USER_HOST = "https://user.mypikpak.com";
    static final String DRIVE_HOST = "https://api-drive.mypikpak.com";
    public static final String CAPTCHA_REDIRECT = "xlaccsdk01://xbase.cloud/callback?state=harbor";

    private static final String[] SALTS = {
            "C9qPpZLN8ucRTaTiUMWYS9cQvWOE",
            "+r6CQVxjzJV6LCV",
            "F",
            "pFJRC",
            "9WXYIDGrwTCz2OiVlgZa90qpECPD6olt",
            "/750aCr4lm/Sly/c",
            "RB+DT/gZCrbV",
            "",
            "CyLsf7hdkIRxRm215hl",
            "7xHvLi2tOYP0Y92b",
            "ZGTXXxu8E/MIWaEDB+Sm/",
            "1UI3",
            "E7fP5Pfijd+7K+t6Tg/NhuLq0eEUVChpJSkrKxpO",
            "ihtqpG6FMt65+Xk+tWUH2",
            "NhXXU9rg4XXdzo7u5o",
    };

    /** Simple key/value persistence (SharedPreferences on Android). */
    public interface Store {
        String get(String key);
        void put(String key, String value);
    }

    public static class ApiException extends IOException {
        public final int code;
        public final String reason;
        public ApiException(int code, String reason, String message) {
            super(message == null || message.isEmpty() ? (reason + " (" + code + ")") : message);
            this.code = code;
            this.reason = reason;
        }
    }

    /** Thrown when PikPak wants a human verification. Open {@link #url} in a WebView. */
    public static class NeedCaptchaException extends IOException {
        public final String url;
        public NeedCaptchaException(String url) {
            super("PikPak yêu cầu xác minh");
            this.url = url;
        }
    }

    public static class PFile implements java.io.Serializable {
        public String id, name, kind, mimeType, category, thumbnail, extension, parentId;
        public long size;
        /** Video height of the original media if PikPak reports it (e.g. 1080, 2160), else 0. */
        public int height;
        public long durationSec;
        /** True when the app itself just created this copy (so it may delete it afterwards). */
        public boolean tempCopy;
        public String webContentLink, octetLink, mediaLink;
        /** PikPak's smallest ready-made copy (lowest height, not a playlist), for reading the sound ahead; null if none. */
        public String smallLink;
        public int smallHeight;
        /** PikPak's content id (GCID, upper case); "" if not reported. Used by AI subtitles. */
        public String hash = "";
        /** Path on a NAS ("nas:" ids); null for PikPak files. */
        public String nasPath;

        public boolean isFolder() { return "drive#folder".equals(kind); }

        public String ext() {
            if (extension != null && !extension.isEmpty()) return extension.toLowerCase().replace(".", "");
            int i = name == null ? -1 : name.lastIndexOf('.');
            return i < 0 ? "" : name.substring(i + 1).toLowerCase();
        }

        public boolean isVideo() {
            String e = ext();
            return "VIDEO".equalsIgnoreCase(category) || (mimeType != null && mimeType.startsWith("video/"))
                    || e.matches("mp4|mkv|avi|mov|wmv|flv|webm|m4v|ts|m2ts|3gp|rmvb|mpg|mpeg");
        }

        public boolean isAudio() {
            String e = ext();
            return "AUDIO".equalsIgnoreCase(category) || (mimeType != null && mimeType.startsWith("audio/"))
                    || e.matches("mp3|flac|m4a|aac|ogg|opus|wav|wma");
        }

        public boolean isImage() {
            String e = ext();
            return "IMAGE".equalsIgnoreCase(category) || (mimeType != null && mimeType.startsWith("image/"))
                    || e.matches("jpg|jpeg|png|gif|webp|bmp|heic|heif");
        }

        public boolean isSubtitle() {
            return ext().matches("srt|ass|ssa|vtt|sub");
        }

        public boolean isText() {
            String e = ext();
            return (mimeType != null && mimeType.startsWith("text/"))
                    || e.matches("txt|srt|ass|vtt|md|json|xml|log|csv|nfo|ini|cfg|yml|yaml|html|htm");
        }

        /** Best link for playing/opening: transcoded media link for video, else the original file. */
        public String bestLink(boolean preferMedia) {
            if (preferMedia && mediaLink != null && !mediaLink.isEmpty()) return mediaLink;
            if (octetLink != null && !octetLink.isEmpty()) return octetLink;
            if (webContentLink != null && !webContentLink.isEmpty()) return webContentLink;
            return mediaLink;
        }

        /** True when PikPak gave a link to the real file (not only its streaming playlist). */
        public boolean hasOriginal() {
            String l = (webContentLink != null && !webContentLink.isEmpty()) ? webContentLink
                    : (octetLink != null && !octetLink.isEmpty()) ? octetLink : null;
            return l != null && !isPlaylist(l);
        }

        static boolean isPlaylist(String u) {
            String p = u.toLowerCase(java.util.Locale.ROOT).split("[?#]")[0];
            return p.endsWith(".m3u8") || p.endsWith(".m3u") || p.endsWith(".mpd");
        }

        /** Link of the original file (used for downloads). */
        public String originalLink() {
            if (webContentLink != null && !webContentLink.isEmpty()) return webContentLink;
            if (octetLink != null && !octetLink.isEmpty()) return octetLink;
            return mediaLink;
        }
    }

    private final Store store;

    public PikPakApi(Store store) {
        this.store = store;
        String dev = store.get("device_id");
        if (dev == null || dev.length() != 32) store.put("device_id", genDeviceId());
    }

    // ------------------------------------------------------------------ session

    public boolean isLoggedIn() {
        String rt = store.get("refresh_token");
        return rt != null && !rt.isEmpty();
    }

    public void logout() {
        for (String k : new String[]{"access_token", "refresh_token", "expiry", "user_id",
                "captcha_token", "captcha_expiry", "username", "password_enc"}) {
            store.put(k, "");
        }
    }

    public String username() {
        String u = store.get("username");
        return u == null ? "" : u;
    }

    /** Store a captcha token obtained after the user solved the verification page. */
    public synchronized void setCaptchaToken(String token) {
        store.put("captcha_token", token);
        store.put("captcha_expiry", String.valueOf(System.currentTimeMillis() + 240_000L));
    }

    /**
     * Sign in with e-mail/phone + password.
     * @param solvedCaptchaToken null on first try; the token from the verification page on retry.
     */
    public synchronized void login(String username, String password, String solvedCaptchaToken) throws IOException {
        store.put("access_token", "");
        String captcha;
        if (solvedCaptchaToken != null && !solvedCaptchaToken.isEmpty()) {
            captcha = solvedCaptchaToken;
        } else {
            Map<String, String> meta = new LinkedHashMap<>();
            if (username.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) meta.put("email", username);
            else if (username.matches("^\\+?\\d{9,18}$")) meta.put("phone_number", username);
            else meta.put("username", username);
            captcha = captchaInit("POST:/v1/auth/signin", meta, "");
        }
        JSONObject body = new JSONObject();
        try {
            body.put("captcha_token", captcha);
            body.put("client_id", CLIENT_ID);
            body.put("client_secret", CLIENT_SECRET);
            body.put("username", username);
            body.put("password", password);
        } catch (JSONException e) { throw new IOException(e); }
        JSONObject tok;
        try {
            tok = checkError(http("POST", USER_HOST + "/v1/auth/signin?client_id=" + CLIENT_ID,
                    body.toString(), baseHeaders(false, null)));
        } catch (ApiException e) {
            if (e.code != 7 && !"permission_denied".equals(e.reason)) throw e;
            body.remove("client_secret");   // same rule as the token refresh
            tok = checkError(http("POST", USER_HOST + "/v1/auth/signin?client_id=" + CLIENT_ID,
                    body.toString(), baseHeaders(false, null)));
        }
        saveToken(tok);
        store.put("username", username);
        store.put("captcha_expiry", "0"); // drive calls get their own captcha token (old one passed along)
    }

    /** Sign in by pasting a refresh token (from rclone.conf / OpenList), skipping the password flow. */
    public synchronized void loginWithRefreshToken(String refreshToken) throws IOException {
        refresh(refreshToken.trim());
        if (username().isEmpty()) store.put("username", "refresh token");
    }

    /**
     * New access token from the refresh token. PikPak now refuses the web client when it sends the
     * client secret with a browser user agent ("Do Not Save Your client_secret in browser"), so the
     * request goes out without the secret first; the variant that worked is remembered. When the
     * refresh token itself is dead and the user let the app remember the password, it signs in again.
     */
    private void refresh(String refreshToken) throws IOException {
        int start = (int) parseLong(store.get("refresh_mode"));
        IOException last = null;
        for (int k = 0; k < 3; k++) {
            int mode = (start + k) % 3;
            JSONObject body = new JSONObject();
            Map<String, String> h = baseHeaders(false, null);
            try {
                body.put("client_id", CLIENT_ID);
                if (mode != 0) body.put("client_secret", CLIENT_SECRET);
                body.put("grant_type", "refresh_token");
                body.put("refresh_token", refreshToken);
            } catch (JSONException e) { throw new IOException(e); }
            if (mode == 1) { h.remove("User-Agent"); h.remove("Referer"); h.put("User-Agent", ""); }
            try {
                JSONObject tok = checkError(http("POST", USER_HOST + "/v1/auth/token?client_id=" + CLIENT_ID,
                        body.toString(), h));
                saveToken(tok);
                store.put("refresh_mode", String.valueOf(mode));
                return;
            } catch (ApiException e) {
                last = e;
                // a dead refresh token fails the same way in every variant
                if ("invalid_grant".equals(e.reason) || e.code == 4126 || e.code == 4011) break;
            } catch (IOException e) {
                throw e;   // network: no point trying the other variants
            }
        }
        if (reLogin()) return;
        throw last != null ? last : new IOException("Không làm mới được phiên đăng nhập");
    }

    /** The server refused this token: refresh, unless another request already did while this one waited. */
    private synchronized void refreshAfterReject(String usedToken) throws IOException {
        String now = store.get("access_token");
        if (now != null && !now.isEmpty() && !now.equals(usedToken)) return;
        refresh(store.get("refresh_token"));
    }

    /** Signs in again with the remembered password (encrypted on this phone); false if there is none. */
    private boolean reLogin() throws IOException {
        String u = username();
        String p = Secret.dec(store.get("password_enc"));
        if (u.isEmpty() || p == null || p.isEmpty() || u.equals("refresh token")) return false;
        login(u, p, null);
        return true;
    }

    /** Remember (encrypted) or forget the password used for silent re-login. */
    public void rememberPassword(String password) {
        store.put("password_enc", password == null || password.isEmpty() ? "" : Secret.enc(password));
    }

    /** For the login file: the refresh token and the remembered password (plain), if any. */
    public String refreshTokenValue() { String v = store.get("refresh_token"); return v == null ? "" : v; }

    public String rememberedPassword() { String p = Secret.dec(store.get("password_enc")); return p == null ? "" : p; }

    public boolean remembersPassword() {
        String p = store.get("password_enc");
        return p != null && !p.isEmpty();
    }

    private void saveToken(JSONObject tok) throws IOException {
        String at = tok.optString("access_token", "");
        String rt = tok.optString("refresh_token", "");
        if (at.isEmpty() || rt.isEmpty()) throw new IOException("Đăng nhập thất bại: máy chủ không trả token");
        store.put("access_token", at);
        store.put("refresh_token", rt);
        long expiresIn = tok.optLong("expires_in", 7200);
        store.put("expiry", String.valueOf(System.currentTimeMillis() + (expiresIn - 60) * 1000L));
        String sub = tok.optString("sub", "");
        if (!sub.isEmpty()) store.put("user_id", sub);
    }

    /**
     * Synchronized: when the token runs out, every request (browsing, downloads, movie info) would refresh at
     * once with the same refresh token, and the later ones fail once PikPak has replaced it. One refreshes, the
     * others wait and use the new token.
     */
    private synchronized void ensureAccessToken() throws IOException {
        String at = store.get("access_token");
        long exp = parseLong(store.get("expiry"));
        if (at == null || at.isEmpty() || System.currentTimeMillis() > exp) {
            String rt = store.get("refresh_token");
            if (rt == null || rt.isEmpty()) throw new ApiException(16, "unauthenticated", "Chưa đăng nhập");
            refresh(rt);
        }
    }

    // ------------------------------------------------------------------ drive

    /** One item of the drive by id (its name, parent…). */
    public PFile file(String id) throws IOException {
        return parseFile(drive("GET", "/drive/v1/files/" + id, new LinkedHashMap<>()));
    }

    /** The folder path of an item, like "Phim / 2024" (root folders first); "" at the root. */
    public String folderPath(String parentId) throws IOException {
        List<String> names = new ArrayList<>();
        String id = parentId;
        for (int i = 0; i < 6 && id != null && !id.isEmpty(); i++) {
            PFile f = file(id);
            names.add(0, f.name == null ? "?" : f.name);
            id = f.parentId;
        }
        return String.join(" / ", names);
    }

    /** List all completed, non-trashed items in a folder ("" = root). Folders first, then by name. */
    public List<PFile> list(String parentId) throws IOException {
        List<PFile> out = new ArrayList<>();
        String pageToken = "";
        int guard = 0;
        do {
            Map<String, String> q = new LinkedHashMap<>();
            if (parentId != null && !parentId.isEmpty()) q.put("parent_id", parentId);
            q.put("thumbnail_size", "SIZE_MEDIUM");
            q.put("limit", "500");
            q.put("with_audit", "true");
            q.put("filters", "{\"phase\":{\"eq\":\"PHASE_TYPE_COMPLETE\"},\"trashed\":{\"eq\":false}}");
            q.put("page_token", pageToken);
            JSONObject res = drive("GET", "/drive/v1/files", q);
            JSONArray files = res.optJSONArray("files");
            if (files == null || files.length() == 0) break;
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.optJSONObject(i);
                if (f != null) out.add(parseFile(f));
            }
            pageToken = res.optString("next_page_token", "");
        } while (!pageToken.isEmpty() && ++guard < 200);

        Collections.sort(out, (a, b) -> {
            if (a.isFolder() != b.isFolder()) return a.isFolder() ? -1 : 1;
            return naturalCompare(a.name == null ? "" : a.name, b.name == null ? "" : b.name);
        });
        return out;
    }

    /** Fetch one file with fresh download / media links. */
    public PFile getFile(String id) throws IOException {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("_magic", "2021");
        q.put("usage", "CACHE");
        q.put("thumbnail_size", "SIZE_LARGE");
        PFile f = parseFile(drive("GET", "/drive/v1/files/" + id, q));
        if (f.originalLink() == null || f.originalLink().isEmpty()) {
            // links can be missing right after an offline download finishes; ask once more for the original
            q.put("usage", "FETCH");
            PFile g = parseFile(drive("GET", "/drive/v1/files/" + id, q));
            if (f.mediaLink == null) f.mediaLink = g.mediaLink;
            f.webContentLink = g.webContentLink;
            f.octetLink = g.octetLink;
        }
        return f;
    }

    // ------------------------------------------------------------------ shared links

    /** A share link opened from someone else: https://mypikpak.com/s/VOxxxx (optional password). */
    public static class Share implements java.io.Serializable {
        public final String id;
        public String passCode;
        public String passCodeToken = "";

        public Share(String id, String passCode) {
            this.id = id;
            this.passCode = passCode == null ? "" : passCode.trim();
        }

        /** All share links found in a block of text (one link per line, or mixed in a message). */
        public static List<Share> parseAll(String text) {
            List<Share> out = new ArrayList<>();
            if (text == null) return out;
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("/s/([A-Za-z0-9_-]+)(?:[?&#](?:pwd|password|pass_code|code)=([^&#\\s]+))?")
                    .matcher(text);
            java.util.Set<String> seen = new java.util.HashSet<>();
            while (m.find()) {
                if (!seen.add(m.group(1))) continue;
                out.add(new Share(m.group(1), m.group(2)));
            }
            return out;
        }

        public String url() { return "https://mypikpak.com/s/" + id; }

        /** Accepts a full link, a message containing the link, or a bare share id. Null if nothing found. */
        public static Share parse(String text, String password) {
            if (text == null) return null;
            text = text.trim();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("/s/([A-Za-z0-9_-]+)").matcher(text);
            String id = null;
            if (m.find()) id = m.group(1);
            else if (text.matches("^[A-Za-z0-9_-]{10,}$")) id = text;
            if (id == null) return null;
            String pwd = password == null ? "" : password.trim();
            if (pwd.isEmpty()) {
                java.util.regex.Matcher p = java.util.regex.Pattern
                        .compile("[?&#](?:pwd|password|pass_code|code)=([^&#\\s]+)").matcher(text);
                if (p.find()) pwd = p.group(1);
            }
            return new Share(id, pwd);
        }
    }

    /** The share is password-protected and the password is missing (wrong = true if one was given). */
    public static class NeedPassCodeException extends IOException {
        public final boolean wrong;
        public NeedPassCodeException(boolean wrong) {
            super(wrong ? "Sai mật khẩu chia sẻ" : "Link này cần mật khẩu");
            this.wrong = wrong;
        }
    }

    /** List a folder inside someone's share ("" = top of the share). */
    public List<PFile> shareList(Share s, String parentId) throws IOException {
        List<PFile> out = new ArrayList<>();
        String pageToken = "";
        boolean triedPass = false;
        int guard = 0;
        while (guard++ < 200) {
            Map<String, String> q = new LinkedHashMap<>();
            q.put("parent_id", parentId == null ? "" : parentId);
            q.put("share_id", s.id);
            q.put("thumbnail_size", "SIZE_MEDIUM");
            q.put("with_audit", "true");
            q.put("limit", "100");
            q.put("filters", "{\"phase\":{\"eq\":\"PHASE_TYPE_COMPLETE\"},\"trashed\":{\"eq\":false}}");
            q.put("page_token", pageToken);
            q.put("pass_code_token", s.passCodeToken);
            JSONObject res = drive("GET", "/drive/v1/share/detail", q);
            String st = res.optString("share_status", "OK");
            if (!"OK".equals(st)) {
                if ("PASS_CODE_EMPTY".equals(st) || "PASS_CODE_ERROR".equals(st)) {
                    if (!triedPass && !s.passCode.isEmpty()) {
                        triedPass = true;
                        sharePassToken(s);
                        out.clear();
                        pageToken = "";
                        continue;
                    }
                    throw new NeedPassCodeException(!s.passCode.isEmpty());
                }
                String text = res.optString("share_status_text", "");
                throw new IOException(text.isEmpty() ? "Link chia sẻ không dùng được (" + st + ")" : text);
            }
            JSONArray files = res.optJSONArray("files");
            if (files != null) {
                for (int i = 0; i < files.length(); i++) {
                    JSONObject f = files.optJSONObject(i);
                    if (f != null) out.add(parseFile(f));
                }
            }
            pageToken = res.optString("next_page_token", "");
            if (pageToken.isEmpty() || files == null || files.length() == 0) break;
        }
        Collections.sort(out, (a, b) -> {
            if (a.isFolder() != b.isFolder()) return a.isFolder() ? -1 : 1;
            return naturalCompare(a.name == null ? "" : a.name, b.name == null ? "" : b.name);
        });
        return out;
    }

    /** One file inside a share, with its download / media links. */
    public PFile shareFile(Share s, String fileId) throws IOException {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("share_id", s.id);
        q.put("file_id", fileId);
        q.put("pass_code_token", s.passCodeToken);
        JSONObject res = drive("GET", "/drive/v1/share/file_info", q);
        JSONObject info = res.optJSONObject("file_info");
        if (info == null) {
            String text = res.optString("share_status_text", "");
            throw new IOException(text.isEmpty() ? "Không lấy được thông tin file chia sẻ" : text);
        }
        return parseFile(info);
    }

    private void sharePassToken(Share s) throws IOException {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("share_id", s.id);
        q.put("pass_code", s.passCode);
        q.put("thumbnail_size", "SIZE_MEDIUM");
        q.put("limit", "100");
        JSONObject res = drive("GET", "/drive/v1/share", q);
        String tok = res.optString("pass_code_token", "");
        if (tok.isEmpty()) throw new NeedPassCodeException(true);
        s.passCodeToken = tok;
    }

    // ------------------------------------------------------------------ save a shared file, delete it later

    /**
     * Copy one file of a share into the user's drive (PikPak's "Save"), wait until it is there and
     * return the new copy. Returns a file with {@code tempCopy=false} when no new copy could be told
     * apart from one the user already had (that one must never be deleted by the app).
     */
    public PFile saveFromShare(Share s, PFile shared) throws IOException {
        if (s.passCodeToken.isEmpty() && !s.passCode.isEmpty()) sharePassToken(s);
        // remember what is already there, so only the new copy is ever deleted
        java.util.Set<String> before = new java.util.HashSet<>();
        String packId = findFolder("", "Pack From Shared");
        if (packId != null) for (PFile f : list(packId)) if (same(f, shared)) before.add(f.id);

        JSONObject body = new JSONObject();
        try {
            body.put("share_id", s.id);
            body.put("pass_code_token", s.passCodeToken);
            body.put("file_ids", new JSONArray().put(shared.id));
        } catch (JSONException e) { throw new IOException(e); }
        JSONObject res = drive("POST", "/drive/v1/share/restore", null, body.toString());

        String direct = res.optString("file_id", "");
        if (!direct.isEmpty() && !before.contains(direct)) return mark(getFile(direct), true);
        String task = res.optString("restore_task_id", res.optString("task_id", ""));

        long until = System.currentTimeMillis() + 90_000;
        while (System.currentTimeMillis() < until) {
            if (!task.isEmpty()) {
                try {
                    JSONObject t = drive("GET", "/drive/v1/tasks/" + task, null);
                    String phase = t.optString("phase", "");
                    if ("PHASE_TYPE_ERROR".equals(phase)) {
                        String m = t.optString("message", "");
                        throw new IOException("PikPak không lưu được: " + (m.isEmpty() ? phase : m));
                    }
                    String fid = t.optString("file_id", "");
                    if (!fid.isEmpty() && !before.contains(fid) && "PHASE_TYPE_COMPLETE".equals(phase)) {
                        return mark(getFile(fid), true);
                    }
                } catch (ApiException ignored) { /* task endpoint may not exist for restores */ }
            }
            if (packId == null) packId = findFolder("", "Pack From Shared");
            if (packId != null) {
                PFile found = null;
                for (PFile f : list(packId)) {
                    if (!same(f, shared)) continue;
                    if (!before.contains(f.id)) return mark(getFile(f.id), true);
                    found = f;
                }
                if (found != null && task.isEmpty() && System.currentTimeMillis() > until - 80_000) {
                    return mark(getFile(found.id), false);   // already owned: play, never delete
                }
            }
            try { Thread.sleep(2500); } catch (InterruptedException e) { throw new IOException("Đã huỷ"); }
        }
        throw new IOException("Đã gửi lệnh lưu nhưng chưa thấy file trong \"Pack From Shared\". Thử lại sau ít phút.");
    }

    private static PFile mark(PFile f, boolean temp) {
        f.tempCopy = temp;
        return f;
    }

    private static boolean same(PFile a, PFile b) {
        return !a.isFolder() && a.name != null && a.name.equals(b.name) && (b.size == 0 || a.size == b.size);
    }

    private String findFolder(String parentId, String name) throws IOException {
        for (PFile f : list(parentId)) if (f.isFolder() && name.equals(f.name)) return f.id;
        return null;
    }

    /** Permanently delete files from the user's drive (frees quota right away). */
    public void deleteForever(List<String> ids) throws IOException {
        if (ids.isEmpty()) return;
        JSONObject body = new JSONObject();
        try { body.put("ids", new JSONArray(ids)); } catch (JSONException e) { throw new IOException(e); }
        drive("POST", "/drive/v1/files:batchDelete", null, body.toString());
    }

    // ------------------------------------------------------------------ cloud download (magnet / link -> PikPak)

    public static class OfflineTask {
        public String id, name, phase, fileId, message, url = "";
        public int progress;
        public long size;
        public boolean done() { return "PHASE_TYPE_COMPLETE".equals(phase); }
        public boolean failed() { return "PHASE_TYPE_ERROR".equals(phase); }
    }

    /** Ask PikPak to download a magnet or link into the drive (its own "Tải ngoại tuyến"). */
    public void addOffline(String link) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("kind", "drive#file");
            body.put("name", "");
            body.put("upload_type", "UPLOAD_TYPE_URL");
            JSONObject u = new JSONObject();
            u.put("url", link);
            body.put("url", u);
            body.put("folder_type", "DOWNLOAD");
        } catch (JSONException e) { throw new IOException(e); }
        drive("POST", "/drive/v1/files", null, body.toString());
    }

    public List<OfflineTask> offlineTasks() throws IOException {
        Map<String, String> q = new java.util.LinkedHashMap<>();
        q.put("type", "offline");
        q.put("thumbnail_size", "SIZE_SMALL");
        q.put("limit", "40");
        q.put("filters", "{\"phase\":{\"in\":\"PHASE_TYPE_RUNNING,PHASE_TYPE_ERROR,PHASE_TYPE_COMPLETE,PHASE_TYPE_PENDING\"}}");
        JSONObject j = drive("GET", "/drive/v1/tasks", q);
        List<OfflineTask> out = new ArrayList<>();
        JSONArray a = j.optJSONArray("tasks");
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject t = a.optJSONObject(i);
            if (t == null) continue;
            OfflineTask o = new OfflineTask();
            o.id = t.optString("id");
            o.name = t.optString("name", t.optString("file_name"));
            o.phase = t.optString("phase");
            o.fileId = t.optString("file_id");
            o.message = t.optString("message");
            o.progress = t.optInt("progress");
            o.size = t.optLong("file_size");
            JSONObject pa = t.optJSONObject("params");
            if (pa != null) o.url = pa.optString("url", "");
            out.add(o);
        }
        return out;
    }

    /**
     * The task in Sơn's "Tải ngoại tuyến" that already took this magnet (same info hash, or the same
     * name when PikPak does not echo the link), among the last 100; null when none.
     */
    public OfflineTask findOffline(String magnet) throws IOException {
        String hash = TorrentStream.btih(magnet);
        String dn = TorrentStream.nameOf(magnet);
        Map<String, String> q = new java.util.LinkedHashMap<>();
        q.put("type", "offline");
        q.put("limit", "100");
        q.put("filters", "{\"phase\":{\"in\":\"PHASE_TYPE_RUNNING,PHASE_TYPE_COMPLETE,PHASE_TYPE_PENDING\"}}");
        JSONObject j = drive("GET", "/drive/v1/tasks", q);
        JSONArray a = j.optJSONArray("tasks");
        if (a == null) return null;
        OfflineTask byName = null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject t = a.optJSONObject(i);
            if (t == null) continue;
            JSONObject pa = t.optJSONObject("params");
            String url = pa == null ? "" : pa.optString("url", "");
            String name = t.optString("name", t.optString("file_name"));
            boolean same = hash != null && hash.equals(TorrentStream.btih(url));
            if (!same && byName == null && !"Torrent".equals(dn) && dn.equalsIgnoreCase(name)) {
                byName = task(t);
                continue;
            }
            if (same) return task(t);
        }
        return byName;
    }

    private static OfflineTask task(JSONObject t) {
        OfflineTask o = new OfflineTask();
        o.id = t.optString("id");
        o.name = t.optString("name", t.optString("file_name"));
        o.phase = t.optString("phase");
        o.fileId = t.optString("file_id");
        o.progress = t.optInt("progress");
        o.size = t.optLong("file_size");
        return o;
    }

    public void deleteOfflineTask(String taskId) throws IOException {
        Map<String, String> q = new java.util.LinkedHashMap<>();
        q.put("task_ids", taskId);
        q.put("delete_files", "false");
        drive("DELETE", "/drive/v1/tasks", q);
    }

    /** {limit, usage} of the drive in bytes (limit 0 = unknown). */
    public long[] quota() throws IOException {
        JSONObject j = drive("GET", "/drive/v1/about", null);
        JSONObject q = j.optJSONObject("quota");
        if (q == null) return new long[]{0, 0};
        return new long[]{q.optLong("limit", 0), q.optLong("usage", 0)};
    }

    // ------------------------------------------------------------------ AI subtitles

    /**
     * PikPak's "AI Subtitle" (Premium): where to stream the audio of a video, with the languages and the
     * user's quota. Same call as the official app (GET /subsrelay/v1/node). Answer fields: url (websocket),
     * source_language, supported_languages [{code, name}], quota {usage, limit, exceeded, next_reset_time}.
     */
    public JSONObject aiSubtitleNode(String gcid) throws IOException {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("gcid", gcid);
        q.put("accept_protocol", "default_v1.0");
        JSONObject j = drive("GET", "/subsrelay/v1/node", q);
        JSONObject d = j.optJSONObject("data");
        return d != null && d.has("url") ? d : j;
    }

    /** A current access token (refreshed first if it ran out), for the AI subtitle websocket. */
    public String accessToken() throws IOException {
        ensureAccessToken();
        String t = store.get("access_token");
        return t == null ? "" : t;
    }

    /** Authenticated drive call with automatic token refresh and captcha renewal (one retry each). */
    private JSONObject drive(String method, String path, Map<String, String> query) throws IOException {
        return drive(method, path, query, null);
    }

    private JSONObject drive(String method, String path, Map<String, String> query, String body) throws IOException {
        String action = method + ":" + path;
        boolean refreshed = false, recaptcha = false;
        while (true) {
            ensureAccessToken();
            final String usedToken = store.get("access_token");
            String captcha = currentCaptcha(action);
            String url = DRIVE_HOST + path + (query == null || query.isEmpty() ? "" : "?" + encode(query));
            HttpResult r = http(method, url, body, baseHeaders(true, captcha));
            JSONObject json = parse(r);
            int code = json.optInt("error_code", 0);
            if (code == 0 && r.status >= 200 && r.status < 300) return json;
            if ((code == 16 || code == 4121 || code == 4122 || r.status == 401) && !refreshed) {
                refreshed = true;
                refreshAfterReject(usedToken);
                continue;
            }
            if ((code == 9 || code == 4002 || "captcha_invalid".equals(json.optString("error"))) && !recaptcha) {
                recaptcha = true;
                store.put("captcha_token", "");
                store.put("captcha_expiry", "0");
                continue;
            }
            throw toError(json, r.status);
        }
    }

    private String currentCaptcha(String action) throws IOException {
        String tok = store.get("captcha_token");
        long exp = parseLong(store.get("captcha_expiry"));
        if (tok != null && !tok.isEmpty() && System.currentTimeMillis() < exp) return tok;
        String ts = String.valueOf(System.currentTimeMillis());
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("captcha_sign", captchaSign(store.get("device_id"), ts));
        meta.put("client_version", CLIENT_VERSION);
        meta.put("package_name", PACKAGE_NAME);
        meta.put("timestamp", ts);
        String uid = store.get("user_id");
        meta.put("user_id", uid == null ? "" : uid);
        return captchaInit(action, meta, tok == null ? "" : tok);
    }

    private String captchaInit(String action, Map<String, String> meta, String oldToken) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("action", action);
            body.put("captcha_token", oldToken);
            body.put("client_id", CLIENT_ID);
            body.put("device_id", store.get("device_id"));
            JSONObject m = new JSONObject();
            for (Map.Entry<String, String> e : meta.entrySet()) m.put(e.getKey(), e.getValue());
            body.put("meta", m);
            body.put("redirect_uri", CAPTCHA_REDIRECT);
        } catch (JSONException e) { throw new IOException(e); }
        JSONObject res = checkError(http("POST", USER_HOST + "/v1/shield/captcha/init?client_id=" + CLIENT_ID,
                body.toString(), baseHeaders(false, null)));
        String url = res.optString("url", "");
        String tok = res.optString("captcha_token", "");
        if (!url.isEmpty()) throw new NeedCaptchaException(url);
        if (tok.isEmpty()) throw new IOException("Không lấy được captcha token");
        long expiresIn = res.optLong("expires_in", 300);
        store.put("captcha_token", tok);
        store.put("captcha_expiry", String.valueOf(System.currentTimeMillis() + (expiresIn - 15) * 1000L));
        return tok;
    }

    // ------------------------------------------------------------------ helpers

    private Map<String, String> baseHeaders(boolean auth, String captcha) {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("User-Agent", USER_AGENT);
        h.put("Referer", "https://mypikpak.com/");
        h.put("Content-Type", "application/json; charset=utf-8");
        h.put("x-client-id", CLIENT_ID);
        h.put("x-client-version", CLIENT_VERSION);
        h.put("x-device-id", store.get("device_id"));
        if (captcha != null && !captcha.isEmpty()) h.put("x-captcha-token", captcha);
        if (auth) h.put("Authorization", "Bearer " + store.get("access_token"));
        return h;
    }

    static class HttpResult {
        int status;
        String body;
    }

    private static HttpResult http(String method, String url, String body, Map<String, String> headers)
            throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setRequestMethod(method);
        for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        if (body != null) {
            c.setDoOutput(true);
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(b.length);
            try (OutputStream os = c.getOutputStream()) { os.write(b); }
        }
        HttpResult r = new HttpResult();
        r.status = c.getResponseCode();
        InputStream is = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
        r.body = is == null ? "" : readAll(is);
        c.disconnect();
        return r;
    }

    static String readAll(InputStream is) throws IOException {
        try (InputStream in = is) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        }
    }

    private static JSONObject parse(HttpResult r) throws IOException {
        try {
            return new JSONObject(r.body == null || r.body.isEmpty() ? "{}" : r.body);
        } catch (JSONException e) {
            throw new IOException("Phản hồi lạ từ máy chủ (HTTP " + r.status + ")");
        }
    }

    private static JSONObject checkError(HttpResult r) throws IOException {
        JSONObject json = parse(r);
        if (json.optInt("error_code", 0) != 0 || r.status >= 400) throw toError(json, r.status);
        return json;
    }

    private static ApiException toError(JSONObject json, int status) {
        int code = json.optInt("error_code", status);
        String reason = json.optString("error", "HTTP " + status);
        String desc = json.optString("error_description", "");
        return new ApiException(code, reason, desc.isEmpty() ? null : desc + " [" + reason + " " + code + "]");
    }

    private static PFile parseFile(JSONObject f) {
        PFile p = new PFile();
        p.id = f.optString("id", "");
        p.name = f.optString("name", "");
        p.kind = f.optString("kind", "");
        p.mimeType = f.optString("mime_type", "");
        p.category = f.optString("file_category", "");
        p.extension = f.optString("file_extension", "");
        p.thumbnail = f.optString("thumbnail_link", "");
        p.size = parseLong(f.optString("size", "0"));
        p.parentId = f.optString("parent_id", "");
        p.hash = f.optString("hash", "").toUpperCase(java.util.Locale.ROOT).trim();
        p.webContentLink = f.optString("web_content_link", "");
        JSONObject links = f.optJSONObject("links");
        if (links != null) {
            JSONObject oct = links.optJSONObject("application/octet-stream");
            if (oct != null) p.octetLink = oct.optString("url", "");
        }
        JSONArray medias = f.optJSONArray("medias");
        if (medias != null) {
            String fallback = null;
            for (int i = 0; i < medias.length(); i++) {
                JSONObject m = medias.optJSONObject(i);
                if (m == null) continue;
                JSONObject l = m.optJSONObject("link");
                String u = l == null ? "" : l.optString("url", "");
                if (u.isEmpty()) {
                    JSONObject v0 = m.optJSONObject("video");
                    if (v0 != null && p.height == 0) p.height = v0.optInt("height", 0);
                    continue;
                }
                JSONObject v = m.optJSONObject("video");
                int mh = v == null ? 0 : v.optInt("height", 0);
                if (mh > 0 && !u.toLowerCase(java.util.Locale.ROOT).contains(".m3u8") && (p.smallLink == null || mh < p.smallHeight)) {
                    p.smallLink = u;
                    p.smallHeight = mh;
                }
                if (v != null && (m.optBoolean("is_origin", false) || p.height == 0)) {
                    p.height = v.optInt("height", p.height);
                    p.durationSec = v.optLong("duration", p.durationSec);
                }
                if (p.mediaLink == null && (m.optBoolean("is_origin", false) || m.optBoolean("is_default", false))) p.mediaLink = u;
                if (fallback == null) fallback = u;
            }
            if (p.mediaLink == null) p.mediaLink = fallback;
        }
        return p;
    }

    static String encode(Map<String, String> q) {
        StringBuilder sb = new StringBuilder();
        try {
            for (Map.Entry<String, String> e : q.entrySet()) {
                if (sb.length() > 0) sb.append('&');
                sb.append(URLEncoder.encode(e.getKey(), "UTF-8")).append('=')
                        .append(URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), "UTF-8"));
            }
        } catch (java.io.UnsupportedEncodingException ignored) { }
        return sb.toString();
    }

    static String captchaSign(String deviceId, String timestamp) {
        String s = CLIENT_ID + CLIENT_VERSION + PACKAGE_NAME + deviceId + timestamp;
        for (String salt : SALTS) s = md5(s + salt);
        return "1." + s;
    }

    static String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    static String genDeviceId() {
        SecureRandom r = new SecureRandom();
        char[] base = "xxxxxxxxxxxx4xxxyxxxxxxxxxxxxxxx".toCharArray();
        for (int i = 0; i < base.length; i++) {
            int t = r.nextInt(16);
            if (base[i] == 'x') base[i] = Character.forDigit(t, 16);
            else if (base[i] == 'y') base[i] = Character.forDigit((t & 3) | 8, 16);
        }
        return new String(base);
    }

    static long parseLong(String s) {
        try { return s == null || s.isEmpty() ? 0 : Long.parseLong(s.trim()); } catch (NumberFormatException e) { return 0; }
    }

    /** "Tập 2" before "Tập 10". */
    static int naturalCompare(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char ca = a.charAt(i), cb = b.charAt(j);
            if (Character.isDigit(ca) && Character.isDigit(cb)) {
                int si = i, sj = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
                while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
                String na = a.substring(si, i).replaceFirst("^0+(?=.)", "");
                String nb = b.substring(sj, j).replaceFirst("^0+(?=.)", "");
                if (na.length() != nb.length()) return na.length() - nb.length();
                int c = na.compareTo(nb);
                if (c != 0) return c;
            } else {
                int c = Character.compare(Character.toLowerCase(ca), Character.toLowerCase(cb));
                if (c != 0) return c;
                i++; j++;
            }
        }
        return (a.length() - i) - (b.length() - j);
    }
}
