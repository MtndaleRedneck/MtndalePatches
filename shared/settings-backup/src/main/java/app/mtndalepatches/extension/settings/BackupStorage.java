package app.mtndalepatches.extension.settings;

import android.content.ContentResolver;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Opens only the content URI selected in Android's document picker, and keeps no URI grants. */
public final class BackupStorage {
    private BackupStorage() {}

    public static Map<String, Boolean> read(ContentResolver resolver, Uri uri, String app,
        Set<String> allowed, CancellationSignal signal, BooleanSupplier abandoned) throws IOException {
        requireDocument(uri);
        check(signal, abandoned);
        try (AssetFileDescriptor document = resolver.openAssetFileDescriptor(uri, "r", signal)) {
            if (document == null) throw new IOException("Could not open the selected file.");
            check(signal, abandoned);
            try (InputStream input = document.createInputStream()) {
                Map<String, Boolean> decoded = BackupFormat.decode(input, app, allowed);
                check(signal, abandoned);
                return decoded;
            }
        }
    }

    public static void write(ContentResolver resolver, Uri uri, String app, Map<String, Boolean> values,
        CancellationSignal signal, BooleanSupplier abandoned) throws IOException {
        requireDocument(uri);
        byte[] data = BackupFormat.encode(app, values).getBytes(StandardCharsets.UTF_8);
        check(signal, abandoned);
        try (AssetFileDescriptor document = resolver.openAssetFileDescriptor(uri, "wt", signal)) {
            if (document == null) throw new IOException("Could not create the selected file.");
            check(signal, abandoned);
            try (OutputStream output = document.createOutputStream()) {
                check(signal, abandoned);
                output.write(data);
            }
        }
        check(signal, abandoned);
    }

    private static void check(CancellationSignal signal, BooleanSupplier abandoned) {
        if (abandoned.getAsBoolean()) throw new OperationCanceledException();
        signal.throwIfCanceled();
    }

    private static void requireDocument(Uri uri) throws IOException {
        if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            throw new IOException("Choose a file with the Android document picker.");
        }
    }
}
