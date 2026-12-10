package de.offlinekonverter.videotomp3;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.RandomAccessFile;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * Ausführliches Debug-Protokoll als .txt-Datei (eine Datei pro App-Start).
 *
 * Regeln, wann protokolliert wird:
 *  1. in den ersten 24 Stunden nach der Erstinstallation immer,
 *  2. danach nur in den ersten N Minuten nach jedem App-Start
 *     (Standard N = 1; einstellbar in Minuten oder „dauerhaft“),
 *  3. jederzeit, solange die manuelle Sofort-Aktivierung eingeschaltet ist.
 *
 * Das Protokoll bleibt im privaten App-Speicher und wird nur auf ausdrücklichen
 * Wunsch über das Menü angezeigt oder gespeichert.
 */
final class DebugLog {

    enum Reason { NONE, MANUAL, FIRST_24H, PERMANENT, AFTER_START }

    /** Wert für „dauerhaft protokollieren“. */
    static final int PERMANENT = -1;
    static final long FIRST_INSTALL_WINDOW_MS = 24L * 60L * 60L * 1000L;

    private static final String TAG = "DebugLog";
    private static final String DIR = "debug_logs";
    private static final int MAX_FILES = 30;
    private static final long MAX_TOTAL_BYTES = 20L * 1024L * 1024L;

    private static final Object LOCK = new Object();

    private static Context appContext;
    private static long processStartElapsed;
    private static long processStartWall;
    private static long firstInstallTime;
    private static File sessionFile;
    private static BufferedWriter writer;

    private DebugLog() {}

    // ─────────────────────────────────────────────────────────────────────
    // Initialisierung
    // ─────────────────────────────────────────────────────────────────────

    static void init(Context context) {
        appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        processStartElapsed = SystemClock.elapsedRealtime();
        processStartWall = System.currentTimeMillis();
        firstInstallTime = readFirstInstallTime(appContext);

        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            e("Crash", "Uncaught exception in thread " + thread.getName(), error);
            close();
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    /** Nur für Tests: Startzeitpunkte und Installationszeit vorgeben. */
    static void initForTest(Context context, long firstInstall, long processStartElapsedMs) {
        appContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        firstInstallTime = firstInstall;
        processStartElapsed = processStartElapsedMs;
        processStartWall = System.currentTimeMillis();
        synchronized (LOCK) {
            closeLocked();
            sessionFile = null;
        }
    }

    private static long readFirstInstallTime(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.firstInstallTime;
        } catch (Exception ex) {
            return System.currentTimeMillis();
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Regeln
    // ─────────────────────────────────────────────────────────────────────

    static boolean isManual(Context context) {
        return AppSettings.prefs(context).getBoolean(AppSettings.KEY_LOG_MANUAL, false);
    }

    static void setManual(Context context, boolean on) {
        AppSettings.prefs(context).edit().putBoolean(AppSettings.KEY_LOG_MANUAL, on).apply();
        if (on) i(TAG, "Manual instant activation switched ON");
    }

    /** Minuten nach jedem Start, {@link #PERMANENT} = dauerhaft, 0 = nie. */
    static int afterStartMinutes(Context context) {
        return AppSettings.prefs(context).getInt(AppSettings.KEY_LOG_AFTER_START_MIN,
                AppSettings.DEFAULT_LOG_AFTER_START_MIN);
    }

    static void setAfterStartMinutes(Context context, int minutes) {
        if (minutes < PERMANENT) minutes = PERMANENT;
        AppSettings.prefs(context).edit().putInt(AppSettings.KEY_LOG_AFTER_START_MIN, minutes).apply();
        i(TAG, "Logging window after start set to "
                + (minutes == PERMANENT ? "permanent" : minutes + " min"));
    }

    static Reason activeReason() {
        if (appContext == null) return Reason.NONE;
        if (isManual(appContext)) return Reason.MANUAL;
        long now = System.currentTimeMillis();
        if (now >= firstInstallTime && now < firstInstallTime + FIRST_INSTALL_WINDOW_MS) {
            return Reason.FIRST_24H;
        }
        int minutes = afterStartMinutes(appContext);
        if (minutes == PERMANENT) return Reason.PERMANENT;
        if (minutes > 0 && SystemClock.elapsedRealtime() - processStartElapsed < minutes * 60_000L) {
            return Reason.AFTER_START;
        }
        return Reason.NONE;
    }

    static boolean isActive() {
        return activeReason() != Reason.NONE;
    }

    /** Uhrzeit, bis zu der das Protokoll aus dem genannten Grund aktiv bleibt (0 = unbegrenzt). */
    static long activeUntil(Reason reason) {
        switch (reason) {
            case FIRST_24H:
                return firstInstallTime + FIRST_INSTALL_WINDOW_MS;
            case AFTER_START:
                return processStartWall + afterStartMinutes(appContext) * 60_000L;
            default:
                return 0L;
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Schreiben
    // ─────────────────────────────────────────────────────────────────────

    static void i(String tag, String message) { write("I", tag, message, null); }
    static void w(String tag, String message) { write("W", tag, message, null); }
    static void w(String tag, String message, Throwable t) { write("W", tag, message, t); }
    static void e(String tag, String message, Throwable t) { write("E", tag, message, t); }

    private static void write(String level, String tag, String message, Throwable t) {
        if (!isActive()) return;
        StringBuilder line = new StringBuilder(128)
                .append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(new Date()))
                .append(' ').append(level)
                .append(" [").append(Thread.currentThread().getName()).append("] ")
                .append(tag).append(": ").append(message).append('\n');
        if (t != null) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            line.append(sw).append('\n');
        }
        synchronized (LOCK) {
            try {
                ensureOpenLocked();
                if (writer != null) {
                    writer.write(line.toString());
                    writer.flush();
                }
            } catch (IOException io) {
                Log.w(TAG, "Debug log could not be written", io);
                closeLocked();
            }
        }
    }

    private static void ensureOpenLocked() throws IOException {
        if (writer != null) return;
        File dir = logDir();
        if (dir == null) return;
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Log directory not available");
        boolean newFile = sessionFile == null;
        if (newFile) {
            String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT)
                    .format(new Date(processStartWall));
            sessionFile = new File(dir, "debug_" + stamp + ".txt");
            pruneLocked(dir);
        }
        writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(sessionFile, true), StandardCharsets.UTF_8));
        if (newFile) writer.write(header());
    }

    private static String header() {
        String label = "";
        String version = "";
        try {
            label = appContext.getString(R.string.app_name);
            PackageInfo info = appContext.getPackageManager().getPackageInfo(appContext.getPackageName(), 0);
            version = info.versionName + " (" + info.versionCode + ")";
        } catch (Exception ignored) {}
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        Reason r = activeReason();
        return "==================================================================\n"
                + "Debug log: " + label + "\n"
                + "App version: " + version + " | package " + appContext.getPackageName() + "\n"
                + "Default UI language: " + BuildConfig.DEFAULT_LANGUAGE
                + " | current UI language: " + LocaleHelper.getLanguage(appContext) + "\n"
                + "Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"
                + " | device: " + Build.MANUFACTURER + " " + Build.MODEL
                + " | ABIs: " + Arrays.toString(Build.SUPPORTED_ABIS) + "\n"
                + "Process start: " + f.format(new Date(processStartWall))
                + " | first install: " + f.format(new Date(firstInstallTime)) + "\n"
                + "Logging active because: " + r
                + " | window after start: " + afterStartMinutes(appContext) + " min (-1 = permanent)"
                + " | manual: " + isManual(appContext) + "\n"
                + "==================================================================\n";
    }

    static void close() {
        synchronized (LOCK) { closeLocked(); }
    }

    private static void closeLocked() {
        if (writer != null) {
            try { writer.close(); } catch (IOException ignored) {}
            writer = null;
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Dateien verwalten
    // ─────────────────────────────────────────────────────────────────────

    static File logDir() {
        return appContext == null ? null : new File(appContext.getFilesDir(), DIR);
    }

    /** Alle Protokolldateien, neueste zuerst. */
    static File[] listLogs() {
        File dir = logDir();
        File[] files = dir == null ? null : dir.listFiles((d, name) -> name.endsWith(".txt"));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        return files;
    }

    /** Protokoll der laufenden Sitzung, sonst das neueste vorhandene. */
    static File currentOrLatest() {
        synchronized (LOCK) {
            if (sessionFile != null && sessionFile.isFile()) return sessionFile;
        }
        File[] all = listLogs();
        return all.length > 0 ? all[0] : null;
    }

    static long totalSize() {
        long sum = 0;
        for (File f : listLogs()) sum += f.length();
        return sum;
    }

    static void deleteAll() {
        synchronized (LOCK) {
            closeLocked();
            for (File f : listLogs()) //noinspection ResultOfMethodCallIgnored
                f.delete();
            sessionFile = null;
        }
    }

    private static void pruneLocked(File dir) {
        File[] files = dir.listFiles((d, name) -> name.endsWith(".txt"));
        if (files == null) return;
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        long total = 0;
        for (int i = 0; i < files.length; i++) {
            total += files[i].length();
            if (i >= MAX_FILES - 1 || total > MAX_TOTAL_BYTES) //noinspection ResultOfMethodCallIgnored
                files[i].delete();
        }
    }

    /** Liest höchstens die letzten maxBytes einer Datei (für die Anzeige). */
    static String readTail(File file, int maxBytes) {
        if (file == null || !file.isFile()) return "";
        synchronized (LOCK) {
            if (writer != null) try { writer.flush(); } catch (IOException ignored) {}
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long len = raf.length();
            long start = Math.max(0, len - maxBytes);
            byte[] buf = new byte[(int) (len - start)];
            raf.seek(start);
            raf.readFully(buf);
            String text = new String(buf, StandardCharsets.UTF_8);
            return start > 0 ? "…\n" + text.substring(Math.max(0, text.indexOf('\n') + 1)) : text;
        } catch (IOException ex) {
            return "";
        }
    }

    /**
     * Schreibt das aktuelle Protokoll (all = false) oder alle Protokolle
     * hintereinander, neueste zuerst (all = true), an die gewählte Stelle.
     */
    static boolean exportTo(Context context, Uri target, boolean all) {
        synchronized (LOCK) {
            if (writer != null) try { writer.flush(); } catch (IOException ignored) {}
        }
        File[] files = all ? listLogs() : new File[]{currentOrLatest()};
        try (OutputStream out = context.getContentResolver().openOutputStream(target, "w")) {
            if (out == null) return false;
            byte[] buf = new byte[64 * 1024];
            for (File f : files) {
                if (f == null || !f.isFile()) continue;
                if (all) {
                    out.write(("\n##### " + f.getName() + " #####\n").getBytes(StandardCharsets.UTF_8));
                }
                try (InputStream in = new FileInputStream(f)) {
                    int n;
                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                }
            }
            out.flush();
            return true;
        } catch (Exception ex) {
            w(TAG, "Export failed", ex);
            return false;
        }
    }

    static String suggestedExportName(boolean all) {
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.ROOT).format(new Date());
        return (all ? "debug_all_" : "debug_") + stamp + ".txt";
    }
}
