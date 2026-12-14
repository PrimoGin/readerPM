package com.sonhoang.pikpakreader;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Passwords at rest: AES-GCM with a key that lives in the Android Keystore (it never leaves the phone's secure
 * hardware and cannot be copied out with the app's data). Stored as "enc1:" + base64(iv + ciphertext).
 */
final class Secret {

    private Secret() { }

    private static final String ALIAS = "pikpakreader-secrets";
    private static final String PREFIX = "enc1:";

    private static synchronized SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return g.generateKey();
    }

    static String enc(String plain) {
        if (plain == null || plain.isEmpty() || plain.startsWith(PREFIX)) return plain == null ? "" : plain;
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            ByteBuffer b = ByteBuffer.allocate(1 + iv.length + ct.length);
            b.put((byte) iv.length).put(iv).put(ct);
            return PREFIX + Base64.encodeToString(b.array(), Base64.NO_WRAP);
        } catch (Exception e) {
            return plain;          // keystore unavailable on this phone: keep working rather than lose the setting
        }
    }

    static String dec(String stored) {
        if (stored == null || !stored.startsWith(PREFIX)) return stored == null ? "" : stored;   // old plain value
        try {
            byte[] all = Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP);
            int ivLen = all[0];
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 1, ivLen));
            return new String(c.doFinal(all, 1 + ivLen, all.length - 1 - ivLen), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
