package app.mtndalepatches.extension.swiftkey.tidy;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import app.mtndalepatches.extension.swiftkey.PatchSettingsActivity;

/**
 * Keeps the app running while the browser has the screen and a sign-in waits to come back. If the process is closed
 * anyway, Android starts this again and it listens again.
 */
public final class ConnectService extends Service {
    private static final String CHANNEL = "mtndale_tidy_signin";
    private static final int ID = 0x6d77;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            if (Connect.waiting()) main.postDelayed(this, 2000);
            else stopSelf();
        }
    };

    public static void hold(Context context) {
        Intent intent = new Intent(context, ConnectService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
            else context.startService(intent);
        } catch (RuntimeException refused) {
            // Still listening, only without the protection.
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(ID, note());
        } catch (RuntimeException refused) {
            // Android may refuse after a restart; listening still resumes below.
        }
        main.removeCallbacks(watch);
        Context app = getApplicationContext();
        if (!Connect.resume(app, problem -> PatchSettingsActivity.signInAnswered(app, problem))) {
            stopSelf();
            return START_NOT_STICKY;
        }
        main.postDelayed(watch, 2000);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        main.removeCallbacks(watch);
        super.onDestroy();
    }

    private Notification note() {
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                    CHANNEL, "Cloudflare sign-in", NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, CHANNEL);
        } else builder = new Notification.Builder(this);
        return builder.setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("Waiting for Cloudflare sign-in").setOnlyAlertOnce(true).build();
    }
}
