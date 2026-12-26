package org.genesis.preview;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Update 30: unlock with fingerprint, face or the phone's PIN.
 *
 * The GENESIS passphrase is kept only in encrypted form. Its key lives in the Android Keystore,
 * never leaves the secure hardware where available, and can be used only for one operation right
 * after the owner authenticated with a strong biometric or the device credential. Adding a new
 * fingerprint invalidates the key. The passphrase itself keeps working at all times.
 */
final class BiometricVault {
    private BiometricVault() {}
    static final String ALIAS = "genesis-unlock-v30";
    private static final String PREFS = "genesis_unlock", DATA = "sealed";
    private static final int AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL;

    /** Exactly one of passphrase and problem is non-null; problem is empty when the owner simply cancelled. */
    interface Done { void result(String passphrase, String problem); }

    static boolean supported(Context c) {
        if (Build.VERSION.SDK_INT < 30) return false;
        BiometricManager m = c.getSystemService(BiometricManager.class);
        return m != null && m.canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS;
    }

    static boolean enrolled(Context c) { return Build.VERSION.SDK_INT >= 30 && prefs(c).getString(DATA, null) != null; }

    static void clear(Context c) {
        prefs(c).edit().remove(DATA).remove(TROUBLE).apply();
        try { KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null); ks.deleteEntry(ALIAS); } catch (Exception ignored) {}
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }

    @android.annotation.TargetApi(30)
    private static SecretKey createKey() throws Exception {
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL)
            .setInvalidatedByBiometricEnrollment(true);
        try { g.init(spec.build()); return g.generateKey(); }
        catch (Exception e) {
            // Some devices reject the enrollment flag together with the device credential; per-use authentication stays required.
            g.init(spec.setInvalidatedByBiometricEnrollment(false).build()); return g.generateKey();
        }
    }

    /** Store the (already verified) passphrase, protected by a fresh Keystore key. */
    static void enroll(Activity a, String passphrase, Done done) {
        if (Build.VERSION.SDK_INT < 30 || !supported(a)) { done.result(null, Lang.t("Set up a fingerprint or screen lock on this phone first.", "Richte zuerst einen Fingerabdruck oder eine Displaysperre auf dem Telefon ein.")); return; }
        Cipher cipher;
        try {
            clear(a);
            cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, createKey());
        } catch (Exception e) { clear(a); done.result(null, Lang.t("The phone's secure key storage is not available.", "Der sichere Schlüsselspeicher des Telefons ist nicht verfügbar.")); return; }
        prompt(a, cipher, Lang.t("Set up quick unlock", "Schnell-Entsperrung einrichten"), (c, problem) -> {
            if (c == null) { clear(a); done.result(null, problem); return; }
            byte[] plain = passphrase.getBytes(StandardCharsets.UTF_8);
            try {
                byte[] sealed = c.doFinal(plain), iv = c.getIV();
                byte[] blob = new byte[1 + iv.length + sealed.length];
                blob[0] = (byte) iv.length; System.arraycopy(iv, 0, blob, 1, iv.length); System.arraycopy(sealed, 0, blob, 1 + iv.length, sealed.length);
                prefs(a).edit().putString(DATA, Base64.encodeToString(blob, Base64.NO_WRAP)).commit();
                done.result("", null);
            } catch (Exception e) { clear(a); done.result(null, Lang.t("Quick unlock could not be saved.", "Schnell-Entsperrung konnte nicht gespeichert werden.")); }
            finally { Arrays.fill(plain, (byte) 0); }
        });
    }

    private static final String TROUBLE = "trouble";
    /** Update 78: the key store did not answer (it may be busy right after a restart). Quick unlock stays set up; only when it fails five times in a row is it turned off. */
    private static void trouble(Activity a, Done done) {
        int times = prefs(a).getInt(TROUBLE, 0) + 1; prefs(a).edit().putInt(TROUBLE, times).apply();
        if (times < 5) { done.result(null, Lang.t("The phone's key storage does not answer right now. Use your passphrase; quick unlock stays set up.", "Der Schlüsselspeicher des Telefons antwortet gerade nicht. Nutze deine Passphrase; die Schnell-Entsperrung bleibt eingerichtet.")); return; }
        clear(a); done.result(null, Lang.t("Quick unlock failed several times and was turned off. Use your passphrase and set it up again.", "Die Schnell-Entsperrung ist mehrmals fehlgeschlagen und wurde ausgeschaltet. Nutze deine Passphrase und richte sie neu ein."));
    }
    /** Ask for fingerprint, face or PIN and return the stored passphrase. */
    static void unlock(Activity a, Done done) {
        String stored = Build.VERSION.SDK_INT >= 30 ? prefs(a).getString(DATA, null) : null;
        if (stored == null) { done.result(null, Lang.t("Quick unlock is not set up.", "Schnell-Entsperrung ist nicht eingerichtet.")); return; }
        Cipher cipher; byte[] blob;
        try {
            blob = Base64.decode(stored, Base64.NO_WRAP);
            int ivLength = blob[0] & 0xff;
            if (ivLength < 12 || ivLength > 16 || blob.length < 1 + ivLength + 16) throw new IllegalArgumentException();
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
            SecretKey key = (SecretKey) ks.getKey(ALIAS, null);
            if (key == null && !ks.containsAlias(ALIAS)) throw new KeyPermanentlyInvalidatedException(); if (key == null) throw new IllegalStateException();
            cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, blob, 1, ivLength));
        } catch (KeyPermanentlyInvalidatedException e) {
            clear(a); done.result(null, Lang.t("Fingerprints or the screen lock changed, so quick unlock was turned off for safety. Unlock with your passphrase and set it up again.", "Fingerabdrücke oder Displaysperre wurden geändert, daher wurde die Schnell-Entsperrung sicherheitshalber ausgeschaltet. Mit der Passphrase entsperren und neu einrichten.")); return;
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {      // the stored data itself is broken
            clear(a); done.result(null, Lang.t("Quick unlock data is unreadable and was removed. Use your passphrase.", "Daten der Schnell-Entsperrung waren unlesbar und wurden entfernt. Nutze deine Passphrase.")); return;
        } catch (Exception e) { trouble(a, done); return; }
        final byte[] data = blob; final int offset = 1 + (blob[0] & 0xff);
        prompt(a, cipher, Lang.t("Unlock GENESIS", "GENESIS entsperren"), (c, problem) -> {
            if (c == null) { done.result(null, problem); return; }
            try {
                byte[] plain = c.doFinal(data, offset, data.length - offset);
                String pass = new String(plain, StandardCharsets.UTF_8); Arrays.fill(plain, (byte) 0);
                prefs(a).edit().remove(TROUBLE).apply(); done.result(pass, null);
            } catch (javax.crypto.IllegalBlockSizeException busy) { trouble(a, done); }      // the key store failed, not the data
            catch (Exception e) { clear(a); done.result(null, Lang.t("Quick unlock failed and was turned off. Use your passphrase.", "Schnell-Entsperrung fehlgeschlagen und ausgeschaltet. Nutze deine Passphrase.")); }
        });
    }

    private interface Authenticated { void run(Cipher cipher, String problem); }

    @android.annotation.TargetApi(30)
    private static void prompt(Activity a, Cipher cipher, String title, Authenticated then) {
        if (Build.VERSION.SDK_INT < 30) { then.run(null, ""); return; }
        BiometricPrompt p = new BiometricPrompt.Builder(a).setTitle(title)
            .setSubtitle(Lang.t("Fingerprint, face or phone PIN", "Fingerabdruck, Gesicht oder Telefon-PIN"))
            .setAllowedAuthenticators(AUTHENTICATORS).build();
        p.authenticate(new BiometricPrompt.CryptoObject(cipher), new CancellationSignal(), a.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                BiometricPrompt.CryptoObject o = r.getCryptoObject();
                then.run(o == null ? null : o.getCipher(), o == null ? Lang.t("Authentication incomplete.", "Anmeldung unvollständig.") : null);
            }
            @Override public void onAuthenticationError(int code, CharSequence message) {
                boolean cancelled = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED;
                then.run(null, cancelled ? "" : String.valueOf(message));
            }
        });
    }
}
