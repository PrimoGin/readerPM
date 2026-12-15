package com.sonhoang.pikpakreader;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The login file: PikPak, the Telegram API keys and the NAS list in one JSON document, written either
 * encrypted with a password of the user's (".pkcred": AES-256-GCM, key from PBKDF2-SHA256) or read
 * back as plain JSON that the user wrote themselves.
 *
 * Plain format:
 * <pre>
 * { "pikpak":   { "username": "...", "password": "...", "refresh_token": "..." },
 *   "telegram": { "api_id": 123456, "api_hash": "0123...abcd" },
 *   "nas": [ { "name": "NAS nhà", "type": "smb|ftp|webdav", "lan": "192.168.1.10", "ts": "100.x.y.z",
 *              "port": 0, "path": "share/phim", "user": "...", "pass": "...", "https": false,
 *              "qb": true, "qbPort": 8080, "qbUser": "admin", "qbPass": "..." } ] }
 * </pre>
 */
public final class Cred {

    static final String MAGIC = "PKCRED1";
    private static final int ITER = 120_000;

    private Cred() { }

    public static class WrongPassword extends Exception {
        WrongPassword() { super("Sai mật khẩu file"); }
    }

    /** Everything this phone knows, as the plain JSON document. */
    public static JSONObject collect(Context c) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "PikPak Reader");
        root.put("created", System.currentTimeMillis());
        PikPakApi api = App.api(c);
        if (api.isLoggedIn()) {
            JSONObject p = new JSONObject();
            p.put("username", api.username());
            String pw = api.rememberedPassword();
            if (!pw.isEmpty()) p.put("password", pw);
            p.put("refresh_token", api.refreshTokenValue());
            root.put("pikpak", p);
        }
        if (Tg.hasKeys(c)) {
            JSONObject t = new JSONObject();
            t.put("api_id", Tg.apiId(c));
            t.put("api_hash", Tg.apiHash(c));
            root.put("telegram", t);
        }
        List<Nas> list = Nas.all(c);
        if (!list.isEmpty()) {
            JSONArray arr = new JSONArray();
            for (Nas n : list) {
                JSONObject o = n.toJson();
                o.put("pass", n.pass);
                o.put("qbPass", n.qbPass);
                arr.put(o);
            }
            root.put("nas", arr);
        }
        return root;
    }

    public static byte[] encrypt(JSONObject doc, String password) throws Exception {
        byte[] salt = new byte[16], iv = new byte[12];
        SecureRandom r = new SecureRandom();
        r.nextBytes(salt);
        r.nextBytes(iv);
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.ENCRYPT_MODE, key(password, salt), new GCMParameterSpec(128, iv));
        byte[] ct = ci.doFinal(doc.toString().getBytes(StandardCharsets.UTF_8));
        ByteBuffer b = ByteBuffer.allocate(salt.length + iv.length + ct.length);
        b.put(salt).put(iv).put(ct);
        return (MAGIC + "\n" + Base64.encodeToString(b.array(), Base64.NO_WRAP) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    public static boolean isEncrypted(byte[] file) {
        String head = new String(file, 0, Math.min(file.length, 16), StandardCharsets.UTF_8).trim();
        return head.startsWith(MAGIC);
    }

    /** The document inside a file: decrypted with {@code password}, or the plain JSON as it is. */
    public static JSONObject read(byte[] file, String password) throws Exception {
        String text = new String(file, StandardCharsets.UTF_8).trim();
        if (text.startsWith("﻿")) text = text.substring(1);
        if (!text.startsWith(MAGIC)) return new JSONObject(text);
        byte[] all = Base64.decode(text.substring(MAGIC.length()).trim(), Base64.DEFAULT);
        if (all.length < 16 + 12 + 16) throw new Exception("File đăng nhập bị hỏng");
        byte[] salt = java.util.Arrays.copyOfRange(all, 0, 16);
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.DECRYPT_MODE, key(password == null ? "" : password, salt), new GCMParameterSpec(128, all, 16, 12));
        try {
            return new JSONObject(new String(ci.doFinal(all, 28, all.length - 28), StandardCharsets.UTF_8));
        } catch (javax.crypto.AEADBadTagException e) {
            throw new WrongPassword();
        }
    }

    private static SecretKeySpec key(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITER, 256);
        byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        return new SecretKeySpec(k, "AES");
    }

    /** One line per part, for the "Trong file có" list. */
    public static String[] summary(JSONObject doc) {
        JSONObject p = doc.optJSONObject("pikpak");
        JSONObject t = doc.optJSONObject("telegram");
        JSONArray n = doc.optJSONArray("nas");
        int qb = 0;
        if (n != null) for (int i = 0; i < n.length(); i++) if (n.optJSONObject(i) != null && n.optJSONObject(i).optBoolean("qb")) qb++;
        return new String[]{
                p == null ? null : "PikPak · " + p.optString("username", "") + (p.optString("password").isEmpty()
                        ? (p.optString("refresh_token").isEmpty() ? "" : " (refresh token)") : " (tài khoản + mật khẩu)"),
                t == null ? null : "Telegram API ID " + t.optInt("api_id") + ", API hash",
                n == null || n.length() == 0 ? null : n.length() + " NAS" + (qb > 0 ? " + qBittorrent" : ""),
        };
    }

    /** Saves the Telegram keys and the NAS list (PikPak is signed in separately: it may need a captcha). */
    public static void applyLocal(Context c, JSONObject doc, boolean telegram, boolean nas) throws Exception {
        JSONObject t = doc.optJSONObject("telegram");
        if (telegram && t != null && t.optInt("api_id") > 0 && !t.optString("api_hash").isEmpty()) {
            if (Tg.apiId(c) != t.optInt("api_id") || !Tg.apiHash(c).equals(t.optString("api_hash"))) {
                if (Tg.hasKeys(c)) Tg.reset(c);
                Tg.saveKeys(c, t.optInt("api_id"), t.optString("api_hash"));
            }
        }
        JSONArray arr = doc.optJSONArray("nas");
        if (nas && arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Nas n = Nas.fromJson(o);
                if (n.name.isEmpty()) n.name = n.lan.isEmpty() ? n.ts : n.lan;
                Nas same = null;
                for (Nas old : Nas.all(c)) {
                    if ((!n.id.isEmpty() && old.id.equals(n.id)) || (old.name.equals(n.name) && old.type.equals(n.type))) same = old;
                }
                n.id = same != null ? same.id : (n.id.isEmpty() ? java.util.UUID.randomUUID().toString() : n.id);
                Nas.save(c, n);
            }
        }
    }
}
