package app.mtndalepatches.extension.settings;

import android.os.Handler;
import android.os.Looper;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import app.mtndalepatches.extension.BuildConfig;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

public final class ReleaseCheck {
    public static final String VERSION = BuildConfig.PATCH_BUNDLE_VERSION;
    public static final String REPOSITORY_URL = "https://github.com/MtndaleRedneck/MtndalePatches";
    public static final String ISSUES_URL = REPOSITORY_URL + "/issues";
    public static final String MANAGER_PACKAGE = "app.morphe.manager";
    public static final String MANAGER_SOURCE = "https://morphe.software/add-source?github=MtndaleRedneck%2FMtndalePatches";
    private static final ExecutorService REQUESTS = Executors.newSingleThreadExecutor(r -> new Thread(r, "Mtndale-release-check"));
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<WeakReference<Entry>> PENDING = new ArrayList<>();
    private static boolean running;
    private static final String MANIFEST_ROOT =
        "https://raw.githubusercontent.com/MtndaleRedneck/MtndalePatches/";
    private static final String RELEASE_ASSET_ROOT =
        "https://github.com/MtndaleRedneck/MtndalePatches/releases/download/v";

    private ReleaseCheck() {}

    /** One visit to settings, retained across rotation but never persisted as an update claim. */
    public static final class Entry {
        private String result = "";
        private Runnable listener;

        public void observe(Runnable observer) {
            listener = observer;
            if (observer != null) observer.run();
        }

        public String result() { return result; }

        private void complete(String latest) {
            result = latest;
            if (listener != null) listener.run();
        }
    }

    // Entry creation, listener changes and result delivery all happen on the UI thread.
    public static Entry checkOnEntry() {
        Entry entry = new Entry();
        PENDING.add(new WeakReference<>(entry));
        if (running) return entry;
        running = true;
        REQUESTS.execute(() -> {
            String latest = latest();
            MAIN.post(() -> {
                List<WeakReference<Entry>> entries = new ArrayList<>(PENDING);
                PENDING.clear();
                running = false;
                for (WeakReference<Entry> pending : entries) {
                    Entry target = pending.get();
                    if (target != null) target.complete(latest);
                }
            });
        });
        return entry;
    }

    private static String latest() {
        BundleVersion installed = BundleVersion.parse(VERSION);
        if (installed == null) return "";
        BundleVersion stable = readFeedOrNull("main");
        if (!installed.isDev()) return stable == null || stable.isDev() ? "" : stable.toString();
        BundleVersion dev = readFeedOrNull("dev");
        BundleVersion latest = dev == null || (stable != null && stable.compareTo(dev) >= 0) ? stable : dev;
        return latest == null ? "" : latest.toString();
    }

    private static BundleVersion readFeedOrNull(String branch) {
        try { return readManifest(branch); }
        catch (Exception unavailable) {
            Failures.log(unavailable);
            return null;
        }
    }

    private static BundleVersion readManifest(String branch) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection)
            new URL(MANIFEST_ROOT + branch + "/patches-bundle.json").openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(4500);
            connection.setReadTimeout(4500);
            connection.setRequestProperty("Accept", "application/json");
            if (connection.getResponseCode() != 200) throw new IOException("Update manifest unavailable");
            try (InputStream body = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                for (int count; (count = body.read(buffer)) != -1;) {
                    if (output.size() + count > 262_144) throw new IOException("Update manifest too large");
                    output.write(buffer, 0, count);
                }
                JSONObject release = new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
                BundleVersion version = BundleVersion.parse(release.getString("version"));
                // Test versions are also published from main, so only the dev feed is held to one kind.
                if (version == null || ("dev".equals(branch) && !version.isDev())) {
                    throw new IOException("Unrecognized release channel or version");
                }
                if (!(RELEASE_ASSET_ROOT + version + "/patches-" + version + ".mpp")
                    .equals(release.getString("download_url"))) {
                    throw new IOException("Unexpected release asset");
                }
                // This feature only reports the version. Morphe Manager downloads and verifies the bundle.
                return version;
            }
        } finally {
            connection.disconnect();
        }
    }

    public static boolean newer(String latest, String current) {
        BundleVersion candidate = BundleVersion.parse(latest);
        BundleVersion installed = BundleVersion.parse(current);
        return candidate != null && installed != null
            && (installed.isDev() || !candidate.isDev()) && candidate.compareTo(installed) > 0;
    }
}
