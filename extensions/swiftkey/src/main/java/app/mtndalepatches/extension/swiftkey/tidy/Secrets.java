package app.mtndalepatches.extension.swiftkey.tidy;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Properties;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** The saved key or sign-in, encrypted with a key that never leaves this phone's key store. */
final class Secrets {
    private Secrets() {}

    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "mtndale_tidy";

    // Outside both phone backup and the settings export.
    private static File file(Context context) {
        return new File(context.getNoBackupFilesDir(), "mtndale_tidy.bin");
    }

    private static File staging(Context context) {
        return new File(context.getNoBackupFilesDir(), "mtndale_tidy.bin.new");
    }

    private static SecretKey key() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(ALIAS, null);
        if (key != null) return key;
        KeyGenerator maker = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        maker.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return maker.generateKey();
    }

    private static final long MAX_BYTES = 64 * 1024;

    /** Removes a part-written file. False if it is still there. */
    private static boolean clean(Context context) {
        File left = staging(context);
        return !left.exists() || left.delete();
    }

    /** Empty when nothing is saved or it can no longer be read. */
    static synchronized Properties load(Context context) {
        Properties values = new Properties();
        // Left over only if the app was killed while saving.
        clean(context);
        long size = file(context).length();
        if (size < 2 || size > MAX_BYTES) return values;
        try (DataInputStream in = new DataInputStream(new FileInputStream(file(context)))) {
            byte[] all = new byte[(int) size];
            in.readFully(all);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 1, all[0]));
            values.load(new ByteArrayInputStream(cipher.doFinal(all, 1 + all[0], all.length - 1 - all[0])));
        } catch (IOException | GeneralSecurityException | RuntimeException unreadable) {
            values.clear();
        }
        return values;
    }

    /** Something is saved but cannot be opened any more. */
    static synchronized boolean unreadable(Context context) {
        return !clean(context) || file(context).exists() && load(context).isEmpty();
    }

    static synchronized boolean store(Context context, Properties values) {
        File next = staging(context);
        boolean saved = false;
        if (!clean(context)) return false;
        try {
            ByteArrayOutputStream plain = new ByteArrayOutputStream();
            values.store(plain, null);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] sealed = cipher.doFinal(plain.toByteArray());
            try (FileOutputStream out = new FileOutputStream(next)) {
                out.write(iv.length);
                out.write(iv);
                out.write(sealed);
                out.getFD().sync();
            }
            saved = next.renameTo(file(context));
        } catch (IOException | GeneralSecurityException | RuntimeException failure) {
            saved = false;
        } finally {
            if (!saved) clean(context);
        }
        return saved;
    }

    /** False if anything is still on the phone. */
    static synchronized boolean delete(Context context) {
        staging(context).delete();
        file(context).delete();
        return !staging(context).exists() && !file(context).exists();
    }
}
