package ru.dram.tabel;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Keystore keeps the wrapping key. Only the per-installation data key enters WebCrypto. */
final class VaultKey {
    private static final String ALIAS = "ru.dram.tabel.storage.v1";

    private static SecretKey wrappingKey(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey)store.getKey(ALIAS, null);
        if (!create) throw new IllegalStateException();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    static synchronized String open(String envelope) {
        byte[] raw = new byte[32];
        try {
            boolean create = "".equals(envelope);
            SecretKey key = wrappingKey(create);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            if (create) {
                new SecureRandom().nextBytes(raw);
                cipher.init(Cipher.ENCRYPT_MODE, key);
                byte[] iv = cipher.getIV();
                if (iv.length != 12) return null;
                byte[] sealed = cipher.doFinal(raw);
                byte[] bytes = Arrays.copyOf(iv, iv.length + sealed.length);
                System.arraycopy(sealed, 0, bytes, iv.length, sealed.length);
                envelope = Base64.encodeToString(bytes, Base64.NO_WRAP);
            } else {
                if (envelope == null || envelope.length() != 80) return null;
                byte[] bytes = Base64.decode(envelope, Base64.NO_WRAP);
                if (bytes.length != 60) return null;
                cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, bytes, 0, 12));
                raw = cipher.doFinal(bytes, 12, bytes.length - 12);
            }
            return envelope + "." + Base64.encodeToString(raw, Base64.NO_WRAP);
        } catch (Exception unavailable) {
            return null;
        } finally {
            Arrays.fill(raw, (byte)0);
        }
    }
}
