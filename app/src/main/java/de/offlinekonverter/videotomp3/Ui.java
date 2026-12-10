package de.offlinekonverter.videotomp3;

import android.content.Context;

import java.util.Locale;

/** Kleine Formatierungshilfen für Oberfläche und Benachrichtigung. */
final class Ui {

    private Ui() {}

    /** „m:ss“ bzw. „h:mm:ss“. */
    static String formatDuration(long ms) {
        if (ms < 0) ms = 0;
        long totalSec = (ms + 500L) / 1000L;
        long h = totalSec / 3600L;
        long m = (totalSec % 3600L) / 60L;
        long s = totalSec % 60L;
        return h > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
                : String.format(Locale.ROOT, "%d:%02d", m, s);
    }

    /** „45 % · Vergangen: 1:23 · Restzeit: ca. 1:40“ */
    static String progressLine(Context c, JobState st) {
        String remaining;
        long rem = st.remainingMs();
        if (!st.running) remaining = null;
        else if (rem < 0) remaining = c.getString(R.string.progress_remaining_unknown);
        else remaining = c.getString(R.string.progress_remaining, formatDuration(rem));
        String line = c.getString(R.string.progress_percent, st.percent())
                + "  ·  " + c.getString(R.string.progress_elapsed, formatDuration(st.elapsedMs()));
        return remaining == null ? line : line + "  ·  " + remaining;
    }

    static String formatSize(long bytes, String name, Locale locale) {
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) ext = name.substring(dot + 1).toUpperCase(Locale.ROOT);
        if (ext.isEmpty()) ext = "?";
        if (bytes < 0) return ext;
        double mb = bytes / (1024d * 1024d);
        if (mb < 1d) return String.format(locale, "%.0f KB · %s", bytes / 1024d, ext);
        return String.format(locale, "%.1f MB · %s", mb, ext);
    }

    static String formatBytes(long bytes, Locale locale) {
        if (bytes < 1024L * 1024L) return String.format(locale, "%.0f KB", bytes / 1024d);
        return String.format(locale, "%.1f MB", bytes / (1024d * 1024d));
    }
}
