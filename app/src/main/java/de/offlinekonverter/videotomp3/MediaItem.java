package de.offlinekonverter.videotomp3;

import android.net.Uri;

/** Eine ausgewählte Eingabedatei mit ihrem Verarbeitungsstatus. */
final class MediaItem {
    static final int STATUS_WAITING = 0;
    static final int STATUS_WORKING = 1;
    static final int STATUS_DONE    = 2;
    static final int STATUS_ERROR   = 3;
    static final int STATUS_STOPPED = 4;

    final Uri    uri;
    final String name;
    final long   size;
    volatile int    status  = STATUS_WAITING;
    volatile String message = null;

    MediaItem(Uri uri, String name, long size) {
        this.uri  = uri;
        this.name = name;
        this.size = size;
    }
}
