package app.mtndalepatches.extension.swiftkey.voice;

import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Where the model lives. Both SwiftKey's own process and the voice process read this, so everything is a file read
 * each time: preferences are cached per process.
 */
public final class Store {
    private Store() {}

    private static File root(Context context) { return new File(context.getFilesDir(), "mtndale-voice"); }

    /** The switch on the settings page. A file that is there means off, so a new install starts on. */
    public static boolean on(Context context) { return !new File(root(context), "off").exists(); }

    public static boolean setOn(Context context, boolean on) {
        File off = new File(root(context), "off");
        if (on) off.delete();
        else write(off, "off");
        // What is on disk is what counts: a failed change must not look like it worked.
        return on(context) == on;
    }

    /** The switch for the new voice bar and punctuation. A file that is there means the earlier way. */
    public static boolean fresh(Context context) { return !new File(root(context), "classic").exists(); }

    public static boolean setFresh(Context context, boolean fresh) {
        File classic = new File(root(context), "classic");
        if (fresh) classic.delete();
        else write(classic, "classic");
        return fresh(context) == fresh;
    }

    /**
     * The model voice typing runs: the picked one once it is downloaded, and until then any that is, the first one
     * first. Picking a model that is not there yet must not send voice typing back to SwiftKey's own.
     */
    public static String model(Context context) {
        String picked = picked(context);
        if (ready(context, picked)) return picked;
        for (String other : Catalog.MODELS) if (ready(context, other)) return other;
        return Catalog.MODELS[0];
    }

    /** The model chosen on the settings page. */
    public static String picked(Context context) {
        String picked = read(new File(root(context), "model"));
        return picked != null && Catalog.files(picked) != null ? picked : Catalog.MODELS[0];
    }

    public static boolean setModel(Context context, String model) {
        write(new File(root(context), "model"), model);
        return model.equals(picked(context));
    }

    public static String[] models() { return Catalog.MODELS.clone(); }

    public static String title(String model) { return Catalog.title(model); }

    public static int megabytes(String model) { return (int) Math.round(bytes(model) / 1_000_000.0); }

    static File dir(Context context, String model) { return new File(root(context), "models/" + model); }

    private static String read(File file) {
        try (InputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[512];
            int length = 0, got;
            while (length < bytes.length && (got = in.read(bytes, length, bytes.length - length)) > 0) length += got;
            return new String(bytes, 0, length, StandardCharsets.UTF_8);
        } catch (IOException | SecurityException unreadable) {
            return null;
        }
    }

    private static boolean write(File file, String text) {
        File parent = file.getParentFile();
        if (parent != null) parent.mkdirs();
        File part = new File(file.getPath() + "~");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException failed) {
            return false;
        }
        return part.renameTo(file);
    }

    private static String stamp(File file, String sha256) {
        return sha256 + " " + file.length() + " " + file.lastModified();
    }

    private static File mark(File file) { return new File(file.getPath() + ".ok"); }

    /** Records that this exact file passed its hash check. */
    static void passed(File file, String sha256) throws IOException {
        if (!write(mark(file), stamp(file, sha256))) throw new IOException("mark");
    }

    /** A record that cannot be read counts as no record. */
    static boolean checked(File file, String sha256) {
        return file.isFile() && stamp(file, sha256).equals(read(mark(file)));
    }

    /** A file that cannot be read does not match, so it is fetched again. */
    static boolean matches(File file, String sha256) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            int got;
            while ((got = in.read(buffer)) >= 0) digest.update(buffer, 0, got);
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format("%02x", b & 0xff));
            return sha256.contentEquals(hex);
        } catch (IOException | SecurityException | NoSuchAlgorithmException unreadable) {
            return false;
        }
    }

    /** A model counts only while every file is the one whose pinned hash was verified. */
    public static boolean ready(Context context, String model) {
        Catalog.ModelFile[] files = Catalog.files(model);
        if (files == null) return false;
        for (Catalog.ModelFile file : files) {
            if (!checked(new File(dir(context, model), file.name), file.sha256)) return false;
        }
        return true;
    }

    /** Reads every byte before the native code does; a changed or unreadable file is removed. */
    static void verify(Context context, String model) {
        for (Catalog.ModelFile file : Catalog.files(model)) {
            File local = new File(dir(context, model), file.name);
            if (!matches(local, file.sha256)) {
                mark(local).delete();
                local.delete();
                throw new IllegalStateException("model changed");
            }
        }
    }

    /** Removes the downloaded model, finished files and partial ones. False if anything is left. */
    public static boolean delete(Context context, String model) {
        File[] files = dir(context, model).listFiles();
        boolean gone = true;
        if (files != null) for (File file : files) gone &= file.delete();
        return gone;
    }

    static long bytes(String model) {
        long total = 0;
        for (Catalog.ModelFile file : Catalog.files(model)) total += file.size;
        return total;
    }
}
