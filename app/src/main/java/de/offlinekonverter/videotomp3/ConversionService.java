package de.offlinekonverter.videotomp3;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Vordergrunddienst, der die Stapelkonvertierung ausführt.
 *
 * Dadurch läuft die Konvertierung weiter, wenn die App in den Hintergrund geht
 * oder der Bildschirm ausgeschaltet wird. Ab Android 15 nutzt der Dienst den Typ
 * „mediaProcessing“; Android begrenzt diesen Typ auf insgesamt 6 Stunden pro
 * 24 Stunden. Wird die Grenze erreicht, ruft das System {@link #onTimeout(int, int)}
 * auf – die Konvertierung wird dann sauber beendet.
 */
public class ConversionService extends Service {

    static final String ACTION_START = "de.offlinekonverter.videotomp3.action.START";
    static final String ACTION_STOP  = "de.offlinekonverter.videotomp3.action.STOP";

    static final String CHANNEL_ID = "conversion";
    private static final int NOTIFICATION_ID = 4101;
    private static final int NOTIFICATION_DONE_ID = 4102;
    private static final long WAKE_LOCK_TIMEOUT_MS = 6L * 60L * 60L * 1000L + 60_000L;
    private static final String TAG = "Service";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExecutorService worker;
    private PowerManager.WakeLock wakeLock;
    private boolean jobStarted;

    private final Runnable notificationTicker = new Runnable() {
        @Override public void run() {
            JobState st = JobState.INSTANCE;
            if (st.running) {
                NotificationManager nm = getSystemService(NotificationManager.class);
                if (nm != null) nm.notify(NOTIFICATION_ID, buildProgressNotification());
                handler.postDelayed(this, 1000L);
            }
        }
    };

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW);
        ch.setDescription(context.getString(R.string.notif_channel_desc));
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        JobState st = JobState.INSTANCE;

        if (ACTION_STOP.equals(action)) {
            DebugLog.i(TAG, "Stop requested from notification");
            st.requestCancel();
            return START_NOT_STICKY;
        }

        if (!st.running || jobStarted) {
            if (!st.running) stopSelf(startId);
            return START_NOT_STICKY;
        }

        ensureChannel(this);
        try {
            Notification n = buildProgressNotification();
            if (Build.VERSION.SDK_INT >= 35) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
            DebugLog.i(TAG, "Foreground service started (API " + Build.VERSION.SDK_INT + ")");
        } catch (Exception e) {
            // Ohne Vordergrundstatus läuft die Konvertierung trotzdem, solange die App sichtbar ist.
            DebugLog.e(TAG, "startForeground failed", e);
        }

        acquireWakeLock();
        jobStarted = true;
        worker = Executors.newSingleThreadExecutor(r -> new Thread(r, "converter"));
        worker.submit(() -> {
            try {
                new Converter(this, st).runBatch();
            } catch (Throwable t) {
                DebugLog.e(TAG, "Unexpected error in batch", t);
                if (st.running) st.markFinished(st.successCount, st.errorCount + 1);
            }
            handler.post(this::onBatchFinished);
        });
        handler.postDelayed(notificationTicker, 1000L);
        return START_NOT_STICKY;
    }

    /** Android 15+: Die Zeitgrenze für diesen Dienst-Typ ist erreicht. */
    @Override
    public void onTimeout(int startId, int fgsType) {
        DebugLog.w(TAG, "System time limit for background work reached (type " + fgsType + ")");
        JobState st = JobState.INSTANCE;
        st.stoppedByTimeLimit = true;
        st.requestCancel();
        handler.removeCallbacks(notificationTicker);
        stopForegroundCompat();
        stopSelf();
    }

    private void onBatchFinished() {
        handler.removeCallbacks(notificationTicker);
        stopForegroundCompat();
        postDoneNotification();
        releaseWakeLock();
        jobStarted = false;
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(notificationTicker);
        releaseWakeLock();
        if (worker != null) worker.shutdown();
        DebugLog.i(TAG, "Service destroyed");
        super.onDestroy();
    }

    private void stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Exception ignored) {}
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = getSystemService(PowerManager.class);
            if (pm == null) return;
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VideoAudio:conversion");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS);
        } catch (Exception e) {
            DebugLog.w(TAG, "Wake lock not available", e);
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            try { wakeLock.release(); } catch (Exception ignored) {}
        }
        wakeLock = null;
    }

    // ─────────────────────────────────────────────────────────────────────
    // Benachrichtigungen
    // ─────────────────────────────────────────────────────────────────────

    private Notification.Builder builder() {
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Intent open = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return b.setSmallIcon(R.drawable.ic_stat_audio)
                .setContentIntent(content)
                .setShowWhen(false)
                .setOnlyAlertOnce(true);
    }

    private Notification buildProgressNotification() {
        JobState st = JobState.INSTANCE;
        String text = Ui.progressLine(this, st);
        String title = st.cancelRequested
                ? getString(R.string.stopping)
                : getString(R.string.notif_title, Math.min(st.currentIndex + 1, Math.max(1, st.total)),
                        Math.max(1, st.total));
        Intent stop = new Intent(this, ConversionService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = builder()
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(
                        (st.currentName == null ? "" : st.currentName + "\n") + text))
                .setOngoing(true)
                .setProgress(100, st.percent(), false);
        if (!st.cancelRequested) {
            b.addAction(new Notification.Action.Builder(null, getString(R.string.notif_stop), stopPi).build());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }

    private void postDoneNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        JobState st = JobState.INSTANCE;
        String title;
        if (st.stoppedByTimeLimit) title = getString(R.string.stopped_time_limit_short);
        else if (st.cancelRequested) title = getString(R.string.stopped);
        else title = getString(R.string.notif_done_title);
        String text = getString(R.string.finished, st.successCount, st.errorCount)
                + "  ·  " + getString(R.string.progress_total_time, Ui.formatDuration(st.elapsedMs()));
        Notification n = builder()
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .build();
        try { nm.notify(NOTIFICATION_DONE_ID, n); } catch (Exception ignored) {}
    }

    static void cancelDoneNotification(Context context) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(NOTIFICATION_DONE_ID);
    }
}
