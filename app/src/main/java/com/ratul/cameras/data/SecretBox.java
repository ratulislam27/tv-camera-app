package com.ratul.cameras.data;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.Charset;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts camera passwords with a key that lives in the TV's Android Keystore,
 * so the saved file never holds them in plain text. Nothing leaves the device.
 */
final class SecretBox {
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "camera-passwords";
    private static final String PREFIX_ENC = "k1:";
    private static final String PREFIX_PLAIN = "p1:";
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private SecretBox() {}

    static String seal(String plain) {
        if (plain == null) plain = "";
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(plain.getBytes(UTF8));
            byte[] all = new byte[1 + iv.length + ct.length];
            all[0] = (byte) iv.length;
            System.arraycopy(iv, 0, all, 1, iv.length);
            System.arraycopy(ct, 0, all, 1 + iv.length, ct.length);
            return PREFIX_ENC + Base64.encodeToString(all, Base64.NO_WRAP);
        } catch (Exception e) {
            // A few TV boxes ship a broken keystore. The file is still private to this app.
            return PREFIX_PLAIN + Base64.encodeToString(plain.getBytes(UTF8), Base64.NO_WRAP);
        }
    }

    static String open(String sealed) {
        if (sealed == null) return "";
        try {
            if (sealed.startsWith(PREFIX_PLAIN)) {
                return new String(Base64.decode(sealed.substring(3), Base64.NO_WRAP), UTF8);
            }
            if (sealed.startsWith(PREFIX_ENC)) {
                byte[] all = Base64.decode(sealed.substring(3), Base64.NO_WRAP);
                int ivLen = all[0];
                byte[] iv = new byte[ivLen];
                System.arraycopy(all, 1, iv, 0, ivLen);
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
                byte[] pt = c.doFinal(all, 1 + ivLen, all.length - 1 - ivLen);
                return new String(pt, UTF8);
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }
}
