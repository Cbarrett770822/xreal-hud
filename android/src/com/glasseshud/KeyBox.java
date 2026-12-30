package com.glasseshud;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Keeps the Claude API key encrypted with a secret that stays in Android's own key store. */
final class KeyBox {
    private static final String NAME = "claude-key";
    private final SharedPreferences store;
    KeyBox(Context c) { store = c.getSharedPreferences("key", Context.MODE_PRIVATE); }

    boolean has() { return store.contains("data"); }
    void clear() { store.edit().clear().apply(); }

    void save(String key) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, secret());
        byte[] data = c.doFinal(key.getBytes("UTF-8"));
        store.edit().putString("iv", Base64.encodeToString(c.getIV(), Base64.NO_WRAP)).putString("data", Base64.encodeToString(data, Base64.NO_WRAP)).apply();
    }

    String read() throws Exception {
        if (!has()) return null;
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, secret(), new GCMParameterSpec(128, Base64.decode(store.getString("iv", ""), Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(store.getString("data", ""), Base64.NO_WRAP)), "UTF-8");
    }

    private static SecretKey secret() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        java.security.Key k = ks.getKey(NAME, null);
        if (k != null) return (SecretKey) k;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
}
