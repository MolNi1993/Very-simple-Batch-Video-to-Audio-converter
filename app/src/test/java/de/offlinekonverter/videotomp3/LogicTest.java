package de.offlinekonverter.videotomp3;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

/** Reine Logik ohne Android-Laufzeit. */
public class LogicTest {

    @Test
    public void formatsDurations() {
        assertEquals("0:00", Ui.formatDuration(0));
        assertEquals("0:59", Ui.formatDuration(59_000));
        assertEquals("1:23", Ui.formatDuration(83_000));
        assertEquals("1:00:05", Ui.formatDuration(3_605_000));
    }

    @Test
    public void estimatesRemainingTime() {
        assertEquals(-1L, JobState.estimateRemaining(1_000, 0.5));   // zu früh
        assertEquals(-1L, JobState.estimateRemaining(60_000, 0.0));  // noch kein Fortschritt
        assertEquals(60_000L, JobState.estimateRemaining(60_000, 0.5));
        assertEquals(30_000L, JobState.estimateRemaining(90_000, 0.75));
        assertEquals(0L, JobState.estimateRemaining(90_000, 1.0));
    }

    @Test
    public void buildsOutputNames() {
        assertEquals("clip.mp3", Converter.outputNameFor("clip.mp4", 1, false, false));
        assertEquals("clip.aac", Converter.outputNameFor("clip.mkv", 1, false, true));
        assertEquals("clip_007.mp3", Converter.outputNameFor("clip.mp4", 7, true, false));
        assertEquals("a_b_c.mp3", Converter.outputNameFor("a:b?c.mp4", 1, false, false));
        assertEquals("Audio.mp3", Converter.outputNameFor(".mp4", 1, false, false));
    }

    @Test
    public void avoidsNameCollisions() {
        Set<String> existing = new HashSet<>();
        existing.add("clip.mp3");
        existing.add("clip (2).mp3");
        assertEquals("clip (3).mp3", Converter.availableName(existing, "clip.mp3"));
        assertEquals("other.mp3", Converter.availableName(existing, "other.mp3"));
        assertEquals("CLIP (3).MP3", Converter.availableName(existing, "CLIP.MP3"));
    }

    @Test
    public void infersExtensions() {
        assertEquals(".mkv", Converter.inferExt("movie.MKV"));
        assertEquals(".mp4", Converter.inferExt("noextension"));
        assertEquals(".mp4", Converter.inferExt("archive.zip"));
    }

    @Test
    public void adtsHeaderHasSyncWordAndLength() {
        byte[] h = Converter.adtsHeader(Converter.adtsSampleRateIndex(44100), 2, 100);
        assertEquals((byte) 0xFF, h[0]);
        assertEquals((byte) 0xF1, h[1]);
        int frameLen = ((h[3] & 0x03) << 11) | ((h[4] & 0xFF) << 3) | ((h[5] & 0xE0) >> 5);
        assertEquals(107, frameLen);
        assertTrue(Converter.adtsSampleRateIndex(12345) == 4);
    }
}
