package org.genesis.preview;

import java.io.IOException;
import javax.crypto.SecretKey;

/** Android Keystore key for {@link MediaVault} (Update 31). */
final class MediaKeys {
    private MediaKeys() {}
    /** Phone key: AES-256-GCM in the Android Keystore, never leaves secure hardware where available. */
    static synchronized SecretKey androidKey() throws IOException {      // two threads at the very first use must not create two keys
        try {
            java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
            final String alias = "genesis-media-v31";
            if (ks.containsAlias(alias)) return (SecretKey) ks.getKey(alias, null);
            javax.crypto.KeyGenerator g = javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            g.init(new android.security.keystore.KeyGenParameterSpec.Builder(alias,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build());
            return g.generateKey();
        } catch (Exception e) { throw new IOException("Secure media key unavailable."); }
    }

    static MediaVault vault(android.content.Context c) {
        return new MediaVault(StorageHome.dir(c, "genesis-media"), MediaKeys::androidKey);
    }
}
