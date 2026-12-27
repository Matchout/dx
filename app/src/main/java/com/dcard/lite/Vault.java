package com.dcard.lite;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import static java.nio.charset.StandardCharsets.UTF_8;
import org.json.JSONObject;

final class Vault {
    private static final String ALIAS = "dcard.session.v1";
    private final SharedPreferences prefs;

    Vault(SharedPreferences prefs) { this.prefs = prefs; }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey)store.getKey(ALIAS, null);
        KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
        return gen.generateKey();
    }

    JSONObject load() {
        String value = prefs.getString("session", null);
        if (value != null) try {
            String[] parts = value.split(":");
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], 0)));
            return new JSONObject(new String(c.doFinal(Base64.decode(parts[1], 0)), UTF_8));
        } catch (Exception invalid) { clear(); }
        return new JSONObject();
    }

    String seal(JSONObject session) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        return Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + ":" +
                Base64.encodeToString(c.doFinal(session.toString().getBytes(UTF_8)), Base64.NO_WRAP);
    }

    void put(String blob) { prefs.edit().putString("session", blob).apply(); }
    void clear() { prefs.edit().remove("session").apply(); }
}
