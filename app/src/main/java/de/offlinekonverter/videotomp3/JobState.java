package de.offlinekonverter.videotomp3;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Gemeinsamer Zustand der Stapelkonvertierung.
 *
 * Die Oberfläche (MainActivity) und der Hintergrunddienst (ConversionService)
 * greifen auf dieselbe Instanz zu. Dadurch bleibt der Fortschritt sichtbar,
 * auch wenn die Activity zwischendurch geschlossen oder neu aufgebaut wird
 * (z. B. nach einem Sprachwechsel).
 */
final class JobState {

    static final JobState INSTANCE = new JobState();

    // Phasen der aktuellen Datei
    static final int PHASE_IDLE = 0;
    static final int PHASE_PREPARING = 1;
    static final int PHASE_ENCODING = 2;
    static final int PHASE_SAVING = 3;

    interface Listener {
        /** Wird auf dem Hauptthread aufgerufen. */
        void onJobChanged(boolean listChanged);
    }

    // ── Dateiliste ────────────────────────────────────────────────────────
    final ArrayList<MediaItem> items = new ArrayList<>();

    // ── Optionen des laufenden Durchgangs ─────────────────────────────────
    volatile Uri outputTreeUri;
    volatile int bitrate = 192;
    volatile boolean aacOutput;
    volatile long cutStartUs;
    volatile long cutEndUs = Long.MAX_VALUE;
    volatile long chunkDurationUs;

    // ── Laufzustand ───────────────────────────────────────────────────────
    volatile boolean running;
    volatile boolean cancelRequested;
    volatile boolean finished;
    volatile boolean stoppedByTimeLimit;
    volatile long startedAtElapsed;
    volatile long endedAtElapsed;
    /** Gesamtfortschritt 0..1 über alle Dateien. */
    volatile double fraction;
    volatile int currentIndex;
    volatile int total;
    volatile String currentName = "";
    volatile int phase = PHASE_IDLE;
    /** Fortschritt innerhalb der Kodierung der aktuellen Datei, -1 = unbekannt. */
    volatile int encodePercent = -1;
    volatile int savePart;
    volatile int saveParts;
    volatile int successCount;
    volatile int errorCount;

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private Handler main;
    private volatile long lastProgressPost;
    private volatile boolean progressPostPending;

    private JobState() {}

    void addListener(Listener l) { listeners.add(l); }

    void removeListener(Listener l) { listeners.remove(l); }

    /** Setzt alles für einen neuen Durchgang zurück und markiert ihn als laufend. */
    synchronized void begin(Uri outputTree, int bitrate, boolean aac,
                            long cutStartUs, long cutEndUs, long chunkDurationUs) {
        this.outputTreeUri = outputTree;
        this.bitrate = bitrate;
        this.aacOutput = aac;
        this.cutStartUs = cutStartUs;
        this.cutEndUs = cutEndUs;
        this.chunkDurationUs = chunkDurationUs;
        for (MediaItem item : items) {
            item.status = MediaItem.STATUS_WAITING;
            item.message = null;
        }
        running = true;
        cancelRequested = false;
        finished = false;
        stoppedByTimeLimit = false;
        startedAtElapsed = SystemClock.elapsedRealtime();
        endedAtElapsed = 0L;
        fraction = 0d;
        currentIndex = 0;
        total = items.size();
        currentName = "";
        phase = PHASE_PREPARING;
        encodePercent = -1;
        savePart = 0;
        saveParts = 0;
        successCount = 0;
        errorCount = 0;
        notifyChanged(true);
    }

    void requestCancel() {
        if (!running) return;
        cancelRequested = true;
        notifyChanged(false);
    }

    void markFinished(int saved, int failed) {
        successCount = saved;
        errorCount = failed;
        running = false;
        finished = true;
        phase = PHASE_IDLE;
        endedAtElapsed = SystemClock.elapsedRealtime();
        if (!cancelRequested) fraction = 1d;
        notifyChanged(true);
    }

    /** Leert Liste und Ergebnis (nur im Leerlauf). */
    synchronized void clearAll() {
        if (running) return;
        items.clear();
        finished = false;
        fraction = 0d;
        phase = PHASE_IDLE;
        notifyChanged(true);
    }

    long elapsedMs() {
        if (startedAtElapsed == 0L) return 0L;
        long end = running ? SystemClock.elapsedRealtime()
                : (endedAtElapsed > 0 ? endedAtElapsed : SystemClock.elapsedRealtime());
        return Math.max(0L, end - startedAtElapsed);
    }

    /** Geschätzte Restzeit in ms, -1 = noch nicht abschätzbar. */
    long remainingMs() {
        return estimateRemaining(elapsedMs(), fraction);
    }

    static long estimateRemaining(long elapsedMs, double fraction) {
        if (fraction <= 0.005 || elapsedMs < 2_000L) return -1L;
        if (fraction >= 1d) return 0L;
        return Math.round(elapsedMs * (1d - fraction) / fraction);
    }

    int percent() {
        return (int) Math.max(0, Math.min(100, Math.floor(fraction * 100d)));
    }

    private synchronized Handler main() {
        if (main == null) main = new Handler(Looper.getMainLooper());
        return main;
    }

    void notifyChanged(boolean listChanged) {
        main().post(() -> {
            for (Listener l : listeners) l.onJobChanged(listChanged);
        });
    }

    /** Fortschrittsmeldung, höchstens etwa fünfmal pro Sekunde. */
    void notifyProgress() {
        long now = SystemClock.elapsedRealtime();
        if (progressPostPending || now - lastProgressPost < 200L) return;
        progressPostPending = true;
        lastProgressPost = now;
        main().post(() -> {
            progressPostPending = false;
            for (Listener l : listeners) l.onJobChanged(false);
        });
    }
}
