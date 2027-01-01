package app.mtndalepatches.extension.swiftkey.voice;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Fetches one model, resumes partial files and keeps a file only if its SHA-256 matches. */
public final class DownloadService extends Service {
    private static volatile String running;
    private static volatile int percent;
    private static volatile boolean failed;
    private int latest;

    /** The model being downloaded, or null. */
    public static String running() { return running; }
    public static int percent() { return percent; }
    public static boolean failed() { return failed; }

    @Override public IBinder onBind(Intent intent) { return null; }

    private Notification note(String text, int progress) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(
                    "mtndale_voice_download", "Voice model download", NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, "mtndale_voice_download");
        } else builder = new Notification.Builder(this);
        return builder.setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(text).setOnlyAlertOnce(true).setProgress(100, progress, false).build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String asked = intent == null ? null : intent.getStringExtra("model");
        final String model = Catalog.files(asked) != null ? asked : Store.picked(this);
        final String label = "Downloading " + Catalog.title(model) + " voice model";
        final int id = 0x6d76;
        if (Build.VERSION.SDK_INT >= 29) startForeground(id, note(label, 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(id, note(label, 0));
        latest = startId;
        if (running != null) return START_NOT_STICKY;
        running = model;
        failed = false;
        percent = 0;
        new Thread(() -> {
            try {
                fetch(model, label, id);
                percent = 100;
            } catch (IOException | RuntimeException failure) {
                failed = true;
            } finally {
                // On the main thread, so a new start is either seen by stopSelf or comes wholly after it.
                new Handler(Looper.getMainLooper()).post(() -> {
                    running = null;
                    stopForeground(true);
                    stopSelf(latest);
                });
            }
        }).start();
        return START_NOT_STICKY;
    }

    // Without the notification permission Android drops the progress updates; the download itself carries on.
    @SuppressLint("NotificationPermission")
    private void fetch(String model, String label, int id) throws IOException {
        NotificationManager manager = getSystemService(NotificationManager.class);
        long total = Store.bytes(model);
        long done = 0;
        File dir = Store.dir(this, model);
        dir.mkdirs();
        for (Catalog.ModelFile file : Catalog.files(model)) {
            File target = new File(dir, file.name);
            if (Store.checked(target, file.sha256)) {
                done += file.size;
                continue;
            }
            if (target.length() == file.size && Store.matches(target, file.sha256)) {
                Store.passed(target, file.sha256);
                done += file.size;
                continue;
            }
            target.delete();
            File part = new File(dir, file.name + ".part");
            if (part.length() > file.size) part.delete();
            long have = part.length();
            if (have < file.size) {
                HttpURLConnection connection = (HttpURLConnection) new URL(file.url).openConnection();
                try {
                    connection.setConnectTimeout(20000);
                    connection.setReadTimeout(30000);
                    if (have > 0) {
                        connection.setRequestProperty("Range", "bytes=" + have + "-");
                        if (connection.getResponseCode() != 206) have = 0;
                        else {
                            String range = connection.getHeaderField("Content-Range");
                            if (range == null || !range.startsWith("bytes " + have + "-")) {
                                part.delete();
                                throw new IOException("range");
                            }
                        }
                    }
                    // Only a real answer over HTTPS is ever written: no error pages or sign-in portals.
                    if (connection.getResponseCode() != (have > 0 ? 206 : 200)
                            || !"https".equals(connection.getURL().getProtocol())) throw new IOException("answer");
                    try (InputStream input = connection.getInputStream();
                            OutputStream output = new FileOutputStream(part, have > 0)) {
                        byte[] buffer = new byte[1 << 16];
                        int got;
                        while ((got = input.read(buffer)) >= 0) {
                            if (have + got > file.size) {
                                part.delete();
                                throw new IOException("too long");
                            }
                            output.write(buffer, 0, got);
                            have += got;
                            int now = (int) ((done + have) * 100 / total);
                            if (now != percent) {
                                percent = now;
                                manager.notify(id, note(label, now));
                            }
                        }
                    }
                } finally {
                    connection.disconnect();
                }
            }
            // A transfer that ended early keeps its partial file and resumes next time.
            if (part.length() < file.size) throw new IOException("incomplete");
            if (!Store.matches(part, file.sha256)) {
                part.delete();
                throw new IOException("checksum");
            }
            if (!part.renameTo(target)) throw new IOException("rename");
            Store.passed(target, file.sha256);
            done += file.size;
        }
    }
}
