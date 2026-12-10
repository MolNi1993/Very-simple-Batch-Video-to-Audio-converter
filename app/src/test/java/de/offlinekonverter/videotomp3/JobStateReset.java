package de.offlinekonverter.videotomp3;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;

/** Testhilfe: setzt den gemeinsamen Zustand zurück bzw. füllt ihn mit Beispieldaten. */
final class JobStateReset {

    private JobStateReset() {}

    static void reset() {
        JobState st = JobState.INSTANCE;
        st.running = false;
        st.finished = false;
        st.cancelRequested = false;
        st.stoppedByTimeLimit = false;
        st.items.clear();
        st.fraction = 0;
        st.startedAtElapsed = 0;
        st.phase = JobState.PHASE_IDLE;
    }

    /** Beispiel: 3 Dateien, zweite wird gerade kodiert, 52 % insgesamt, 1:35 vergangen. */
    static void fillDemo(Context ctx) {
        JobState st = JobState.INSTANCE;
        st.items.clear();
        MediaItem a = new MediaItem(Uri.parse("content://demo/1"), "holiday_video.mp4", 412L * 1024 * 1024);
        MediaItem b = new MediaItem(Uri.parse("content://demo/2"), "lecture_recording.mkv", 268L * 1024 * 1024);
        MediaItem c = new MediaItem(Uri.parse("content://demo/3"), "podcast_episode.mp4", 95L * 1024 * 1024);
        a.status = MediaItem.STATUS_DONE;
        b.status = MediaItem.STATUS_WORKING;
        c.status = MediaItem.STATUS_WAITING;
        st.items.add(a);
        st.items.add(b);
        st.items.add(c);
        AppSettings.folderPrefs(ctx).edit().putString(AppSettings.KEY_OUTPUT_TREE,
                "content://com.android.externalstorage.documents/tree/primary%3AMusic").commit();
        st.running = true;
        st.finished = false;
        st.cancelRequested = false;
        st.total = 3;
        st.currentIndex = 1;
        st.currentName = b.name;
        st.phase = JobState.PHASE_ENCODING;
        st.bitrate = 192;
        st.aacOutput = false;
        st.encodePercent = 48;
        st.fraction = 0.52;
        st.startedAtElapsed = SystemClock.elapsedRealtime() - 95_000L;
    }
}
