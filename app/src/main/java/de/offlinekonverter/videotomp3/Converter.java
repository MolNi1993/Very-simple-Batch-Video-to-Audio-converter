package de.offlinekonverter.videotomp3;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.provider.DocumentsContract;

import com.naman14.androidlame.AndroidLame;
import com.naman14.androidlame.LameBuilder;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Vollständig lokale Stapelkonvertierung von Videos und Audiodateien.
 *
 * Eingabe:  MP4, MKV, AVI, MP3, AAC und weitere Formate
 * Ausgabe:  MP3 (nativer LAME-Encoder) oder AAC (Android-MediaCodec)
 * Extras:   Schneiden (Zeitbereich) und Aufteilen (Teilstücke)
 *
 * Läuft im Hintergrunddienst; den Fortschritt meldet die Klasse an {@link JobState}.
 */
final class Converter {

    private static final String TAG = "Converter";

    /** Bricht ab, wenn der Decoder diese Zeit lang keine Daten mehr liefert. */
    private static final long STALL_TIMEOUT_MS = 30_000L;

    /** Anteile der Arbeitsschritte am Fortschritt einer Datei. */
    private static final double SHARE_COPY = 0.15d;
    private static final double SHARE_ENCODE = 0.82d;

    // Sample-Rate-Index-Tabelle für den ADTS-Header (AAC-Ausgabe)
    private static final int[] ADTS_SAMPLE_RATES =
            {96000, 88200, 64000, 48000, 44100, 32000, 22050, 16000, 12000, 11025, 8000, 7350};

    static final String WORK_DIR = "mp3-converter";

    private final Context ctx;
    private final JobState st;

    private long[] weights;
    private long weightBefore;
    private long weightTotal;

    Converter(Context context, JobState state) {
        this.ctx = context;
        this.st = state;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Stapelverarbeitung
    // ─────────────────────────────────────────────────────────────────────────

    void runBatch() {
        int successCount = 0;
        int errorCount   = 0;
        List<MediaItem> items = new ArrayList<>(st.items);
        int total = items.size();
        String outputMime = st.aacOutput ? "audio/aac" : "audio/mpeg";

        DebugLog.i(TAG, "Batch start: " + total + " file(s), format=" + (st.aacOutput ? "AAC" : "MP3")
                + ", bitrate=" + st.bitrate + " kbit/s, cut=" + describeCut()
                + ", split=" + (st.chunkDurationUs > 0 ? st.chunkDurationUs / 60_000_000L + " min" : "off"));

        computeWeights(items);
        long batchStart = SystemClock.elapsedRealtime();

        for (int index = 0; index < total; index++) {
            if (st.cancelRequested) { markRemainingStopped(items, index); break; }

            MediaItem item = items.get(index);
            item.status = MediaItem.STATUS_WORKING;
            st.currentIndex = index;
            st.currentName = item.name;
            st.phase = JobState.PHASE_PREPARING;
            st.encodePercent = -1;
            setFileFraction(index, 0d);
            st.notifyChanged(true);
            long fileStart = SystemClock.elapsedRealtime();
            DebugLog.i(TAG, "File " + (index + 1) + "/" + total + ": " + item.name
                    + " (" + (item.size >= 0 ? item.size + " bytes" : "size unknown") + ")");

            File input = null;
            List<TempOutput> outputs = new ArrayList<>();
            List<Uri> createdDocs   = new ArrayList<>();
            final int fileIndex = index;

            try {
                ensureCacheCapacity(item.size);
                File workDir = new File(ctx.getCacheDir(), WORK_DIR);
                if (!workDir.exists() && !workDir.mkdirs()) {
                    throw new IOException(ctx.getString(R.string.err_temp_dir));
                }
                input = File.createTempFile("src-", inferExt(item.name), workDir);
                copyUriToFile(item.uri, input, item.size, copied -> {
                    if (item.size > 0) setFileFraction(fileIndex, SHARE_COPY * copied / (double) item.size);
                });
                DebugLog.i(TAG, "Copied to cache: " + input.length() + " bytes");

                if (st.cancelRequested) throw new IOException(ctx.getString(R.string.err_stopped));

                // Dekodieren + Enkodieren (gibt ≥1 Ausgabedatei zurück)
                st.phase = JobState.PHASE_ENCODING;
                setFileFraction(index, SHARE_COPY);
                outputs = convert(input, index);

                if (st.cancelRequested) throw new IOException(ctx.getString(R.string.err_stopped));

                // Alle Ausgabedateien in den Zielordner kopieren
                st.phase = JobState.PHASE_SAVING;
                st.saveParts = outputs.size();
                long totalOut = 0;
                for (TempOutput o : outputs) totalOut += o.file.length();
                long written = 0;
                for (int k = 0; k < outputs.size(); k++) {
                    TempOutput out = outputs.get(k);
                    if (!out.file.isFile() || out.file.length() == 0L) {
                        throw new IOException(ctx.getString(R.string.generic_error));
                    }
                    st.savePart = k + 1;
                    st.notifyProgress();
                    Uri doc = createOutputDocument(out.suggestedName, outputMime);
                    createdDocs.add(doc);
                    final long base = written;
                    final long all = Math.max(1L, totalOut);
                    copyFileToUri(out.file, doc, copiedNow ->
                            setFileFraction(fileIndex, SHARE_COPY + SHARE_ENCODE
                                    + (1d - SHARE_COPY - SHARE_ENCODE) * (base + copiedNow) / (double) all));
                    written += out.file.length();
                    DebugLog.i(TAG, "Saved: " + out.suggestedName + " (" + out.file.length() + " bytes)");
                }

                item.status = MediaItem.STATUS_DONE;
                successCount++;
                DebugLog.i(TAG, "File done in " + (SystemClock.elapsedRealtime() - fileStart) + " ms, "
                        + outputs.size() + " output file(s)");

            } catch (Throwable e) {
                if (st.cancelRequested) {
                    item.status = MediaItem.STATUS_STOPPED;
                    item.message = null;
                    DebugLog.i(TAG, "File stopped by user or time limit");
                } else {
                    item.status  = MediaItem.STATUS_ERROR;
                    item.message = friendlyError(e);
                    errorCount++;
                    DebugLog.e(TAG, "File failed: " + item.name, e);
                }
                for (Uri doc : createdDocs) {
                    try { DocumentsContract.deleteDocument(ctx.getContentResolver(), doc); }
                    catch (Exception ignored) {}
                }
            } finally {
                deleteQuietly(input);
                for (TempOutput out : outputs) deleteQuietly(out.file);
            }

            setFileFraction(index, 1d);
            st.notifyChanged(true);
            if (st.cancelRequested) { markRemainingStopped(items, index + 1); break; }
        }

        DebugLog.i(TAG, "Batch end: saved=" + successCount + ", failed=" + errorCount
                + ", cancelled=" + st.cancelRequested + ", time limit=" + st.stoppedByTimeLimit
                + ", duration=" + (SystemClock.elapsedRealtime() - batchStart) + " ms");
        st.markFinished(successCount, errorCount);
    }

    private String describeCut() {
        if (st.cutEndUs == Long.MAX_VALUE && st.cutStartUs == 0) return "off";
        return (st.cutStartUs / 1_000_000L) + "s-" + (st.cutEndUs / 1_000_000L) + "s";
    }

    private void computeWeights(List<MediaItem> items) {
        int n = items.size();
        weights = new long[n];
        boolean allKnown = n > 0;
        for (MediaItem item : items) if (item.size <= 0) { allKnown = false; break; }
        weightTotal = 0;
        for (int i = 0; i < n; i++) {
            weights[i] = allKnown ? items.get(i).size : 1L;
            weightTotal += weights[i];
        }
        if (weightTotal <= 0) weightTotal = 1;
    }

    /** Setzt den Gesamtfortschritt anhand des Fortschritts (0..1) der Datei index. */
    private void setFileFraction(int index, double fileFraction) {
        long before = 0;
        for (int i = 0; i < index && i < weights.length; i++) before += weights[i];
        weightBefore = before;
        double f = Math.max(0d, Math.min(1d, fileFraction));
        double overall = (weightBefore + (index < weights.length ? weights[index] : 0) * f) / (double) weightTotal;
        if (overall > st.fraction || fileFraction == 0d) st.fraction = Math.min(1d, overall);
        st.notifyProgress();
    }

    private void markRemainingStopped(List<MediaItem> items, int startIndex) {
        for (int i = startIndex; i < items.size(); i++) {
            if (items.get(i).status == MediaItem.STATUS_WAITING)
                items.get(i).status = MediaItem.STATUS_STOPPED;
        }
        st.notifyChanged(true);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Kern-Konvertierung
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Dekodiert die erste Audiospur der Eingabedatei mit MediaCodec und
     * schreibt sie als MP3 (LAME) oder AAC (MediaCodec-Encoder).
     * Unterstützt Schneiden und Aufteilen; gibt bei Aufteilen mehrere Dateien zurück.
     */
    private List<TempOutput> convert(File inFile, int index) throws Exception {
        final int bitrate = st.bitrate;
        final boolean aacOutput = st.aacOutput;
        final long cutStartUs = st.cutStartUs;
        final long cutEndUs = st.cutEndUs;
        final long chunkDurationUs = st.chunkDurationUs;
        final String displayName = st.currentName;

        List<TempOutput> results = new ArrayList<>();

        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder  = null;
        MediaCodec aacEnc   = null;
        AndroidLame lame    = null;
        BufferedOutputStream currentOut = null;
        File currentTempFile;

        int chunkIndex    = 0;
        int sampleRateIdx = 4;   // 44100 Hz; wird nach dem ersten Frame korrigiert
        int sampleRate;
        int channels;

        long nextChunkEndUs = chunkDurationUs > 0 ? cutStartUs + chunkDurationUs : Long.MAX_VALUE;

        File workDir = new File(ctx.getCacheDir(), WORK_DIR);
        if (!workDir.exists()) //noinspection ResultOfMethodCallIgnored
            workDir.mkdirs();

        MediaCodec.BufferInfo encInfo = new MediaCodec.BufferInfo();

        try {
            extractor.setDataSource(inFile.getAbsolutePath());

            // ── Audiospur suchen ────────────────────────────────────────────
            int audioTrack   = -1;
            MediaFormat inFmt = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    inFmt = f;
                    break;
                }
            }
            if (audioTrack < 0 || inFmt == null) {
                throw new IOException(ctx.getString(R.string.no_audio_track));
            }
            extractor.selectTrack(audioTrack);
            DebugLog.i(TAG, "Audio track " + audioTrack + ": " + inFmt);

            if (cutStartUs > 0) {
                extractor.seekTo(cutStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            }

            long durationUs = inFmt.containsKey(MediaFormat.KEY_DURATION)
                    ? inFmt.getLong(MediaFormat.KEY_DURATION) : -1L;
            long effectiveDurUs = durationUs > 0 ? durationUs - cutStartUs : -1L;
            if (cutEndUs < Long.MAX_VALUE) {
                effectiveDurUs = durationUs > 0
                        ? Math.min(cutEndUs, durationUs) - cutStartUs
                        : cutEndUs - cutStartUs;
            }

            sampleRate = inFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? inFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            channels = inFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? inFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;

            // ── Decoder einrichten ──────────────────────────────────────────
            String mime = inFmt.getString(MediaFormat.KEY_MIME);
            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(inFmt, null, null, 0);
            decoder.start();
            DebugLog.i(TAG, "Decoder " + decoder.getName() + " for " + mime
                    + ", duration=" + durationUs + " us, effective=" + effectiveDurUs + " us");

            // ── Erste Ausgabedatei öffnen ───────────────────────────────────
            currentTempFile = File.createTempFile("audio-", aacOutput ? ".aac" : ".mp3", workDir);
            currentOut = new BufferedOutputStream(new FileOutputStream(currentTempFile));
            results.add(new TempOutput(currentTempFile,
                    outputNameFor(displayName, chunkIndex + 1, chunkDurationUs > 0, aacOutput)));

            // ── Decode-Schleife ─────────────────────────────────────────────
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean sawInputEOS  = false;
            boolean sawOutputEOS = false;
            boolean encReady     = false;
            byte[]  mp3buf       = null;
            final long TIMEOUT_US = 10_000L;
            long lastActivity = SystemClock.elapsedRealtime();
            int lastLoggedTen = -1;

            while (!sawOutputEOS) {
                if (st.cancelRequested) throw new IOException(ctx.getString(R.string.err_stopped));

                if (!sawInputEOS) {
                    int inIdx = decoder.dequeueInputBuffer(TIMEOUT_US);
                    if (inIdx >= 0) {
                        ByteBuffer ib = decoder.getInputBuffer(inIdx);
                        int sz = ib == null ? -1 : extractor.readSampleData(ib, 0);
                        if (sz < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            sawInputEOS = true;
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sz, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }

                int outIdx = decoder.dequeueOutputBuffer(info, TIMEOUT_US);

                if (outIdx >= 0) {
                    boolean isEOS = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (isEOS) sawOutputEOS = true;

                    if (info.size > 0) {
                        long pts = info.presentationTimeUs;

                        if (pts > cutEndUs) {
                            decoder.releaseOutputBuffer(outIdx, false);
                            break;
                        }

                        ByteBuffer ob = decoder.getOutputBuffer(outIdx);
                        if (ob != null) {
                            if (!encReady) {
                                MediaFormat of = decoder.getOutputFormat();
                                if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                                    sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                                if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                                    channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                                if (channels < 1) channels = 1;
                                if (channels > 2)
                                    throw new IOException(ctx.getString(R.string.err_channels, channels));

                                sampleRateIdx = adtsSampleRateIndex(sampleRate);
                                if (aacOutput) {
                                    aacEnc = createAacEncoder(sampleRate, channels, bitrate);
                                } else {
                                    lame = buildLame(sampleRate, channels, bitrate);
                                }
                                encReady = true;
                                DebugLog.i(TAG, "Encoder ready: " + (aacOutput ? "AAC" : "LAME MP3")
                                        + ", " + sampleRate + " Hz, " + channels + " ch, " + bitrate + " kbit/s");
                            }

                            // ── Grenze eines Teilstücks: neue Ausgabedatei ─────
                            if (chunkDurationUs > 0 && pts >= nextChunkEndUs) {
                                flushEncoder(lame, aacEnc, currentOut, mp3buf, sampleRateIdx, channels, encInfo);
                                currentOut.flush();
                                currentOut.close();
                                currentOut = null;

                                if (aacOutput) {
                                    try { aacEnc.stop(); } catch (Exception ignored) {}
                                    try { aacEnc.release(); } catch (Exception ignored) {}
                                    aacEnc = createAacEncoder(sampleRate, channels, bitrate);
                                } else {
                                    try { lame.close(); } catch (Exception ignored) {}
                                    lame = buildLame(sampleRate, channels, bitrate);
                                    mp3buf = null;
                                }

                                nextChunkEndUs += chunkDurationUs;
                                chunkIndex++;
                                currentTempFile = File.createTempFile("audio-",
                                        aacOutput ? ".aac" : ".mp3", workDir);
                                currentOut = new BufferedOutputStream(new FileOutputStream(currentTempFile));
                                results.add(new TempOutput(currentTempFile,
                                        outputNameFor(displayName, chunkIndex + 1, true, aacOutput)));
                                DebugLog.i(TAG, "Started part " + (chunkIndex + 1) + " at " + pts + " us");
                            }

                            // ── PCM kodieren ────────────────────────────────────
                            ob.position(info.offset);
                            ob.limit(info.offset + info.size);

                            if (!aacOutput) {
                                int shortCount = info.size / 2;
                                short[] pcm = new short[shortCount];
                                ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
                                int perCh = shortCount / channels;
                                if (perCh > 0) {
                                    int est = (int) (perCh * 1.25) + 7200;
                                    if (mp3buf == null || mp3buf.length < est) mp3buf = new byte[est];
                                    int enc = (channels == 2)
                                            ? lame.encodeBufferInterLeaved(pcm, perCh, mp3buf)
                                            : lame.encode(pcm, pcm, perCh, mp3buf);
                                    if (enc > 0) currentOut.write(mp3buf, 0, enc);
                                }
                            } else {
                                byte[] pcmBytes = new byte[info.size];
                                ob.get(pcmBytes);
                                feedPcmToAac(aacEnc, pcmBytes, pts, currentOut, sampleRateIdx, channels, encInfo);
                            }

                            lastActivity = SystemClock.elapsedRealtime();

                            if (effectiveDurUs > 0) {
                                long elapsed = pts - cutStartUs;
                                int pct = (int) Math.max(0, Math.min(99, elapsed * 100.0 / effectiveDurUs));
                                st.encodePercent = pct;
                                setFileFraction(index, SHARE_COPY + SHARE_ENCODE * pct / 100d);
                                if (pct / 10 != lastLoggedTen) {
                                    lastLoggedTen = pct / 10;
                                    DebugLog.i(TAG, "Encoding " + pct + " %");
                                }
                            }
                        }
                    }
                    decoder.releaseOutputBuffer(outIdx, false);

                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = decoder.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                        sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    DebugLog.i(TAG, "Decoder output format: " + of);
                } else {
                    if (SystemClock.elapsedRealtime() - lastActivity > STALL_TIMEOUT_MS) {
                        throw new IOException(ctx.getString(R.string.timeout_error));
                    }
                }
            }

            // ── Letzten Encoder leeren ──────────────────────────────────────
            if (encReady) {
                flushEncoder(lame, aacEnc, currentOut, mp3buf, sampleRateIdx, channels, encInfo);
                currentOut.flush();
                currentOut.close();
                currentOut = null;
            } else {
                throw new IOException(ctx.getString(R.string.no_audio_track));
            }

        } finally {
            if (currentOut != null) { try { currentOut.close(); } catch (Exception ignored) {} }
            if (decoder != null) {
                try { decoder.stop();    } catch (Exception ignored) {}
                try { decoder.release(); } catch (Exception ignored) {}
            }
            try { extractor.release(); } catch (Exception ignored) {}
            if (lame != null)   { try { lame.close();    } catch (Exception ignored) {} }
            if (aacEnc != null) {
                try { aacEnc.stop();    } catch (Exception ignored) {}
                try { aacEnc.release(); } catch (Exception ignored) {}
            }
        }

        return results;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Encoder-Hilfsmethoden
    // ─────────────────────────────────────────────────────────────────────────

    private static AndroidLame buildLame(int sampleRate, int channels, int bitrate) {
        return new LameBuilder()
                .setInSampleRate(sampleRate)
                .setOutSampleRate(sampleRate)
                .setOutChannels(channels)
                .setOutBitrate(bitrate)
                .setQuality(5)
                .setMode(channels == 1 ? LameBuilder.Mode.MONO : LameBuilder.Mode.STEREO)
                .build();
    }

    private static MediaCodec createAacEncoder(int sampleRate, int channels, int bitrate)
            throws IOException {
        // KEY_AAC_PROFILE 2 = MediaCodecInfo.CodecProfileLevel.AACObjectLC
        MediaFormat fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, bitrate * 1000);
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, 2);
        fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        enc.start();
        return enc;
    }

    /** PCM-Bytes in den AAC-Encoder schreiben und die Ausgabe in den OutputStream leeren. */
    private static void feedPcmToAac(MediaCodec enc, byte[] pcmBytes, long pts,
                                     OutputStream out, int srIdx, int ch,
                                     MediaCodec.BufferInfo eInfo) throws IOException {
        int offset = 0;
        while (offset < pcmBytes.length) {
            int inIdx = enc.dequeueInputBuffer(5_000L);
            if (inIdx >= 0) {
                ByteBuffer inBuf = enc.getInputBuffer(inIdx);
                if (inBuf != null) {
                    inBuf.clear();
                    int toWrite = Math.min(inBuf.capacity(), pcmBytes.length - offset);
                    inBuf.put(pcmBytes, offset, toWrite);
                    enc.queueInputBuffer(inIdx, 0, toWrite, pts, 0);
                    offset += toWrite;
                }
            }
            drainAacOutput(enc, out, srIdx, ch, eInfo, false);
        }
    }

    /** Verfügbare AAC-Frames lesen und mit ADTS-Header schreiben. */
    private static void drainAacOutput(MediaCodec enc, OutputStream out,
                                       int srIdx, int ch, MediaCodec.BufferInfo eInfo,
                                       boolean drainAll) throws IOException {
        while (true) {
            int outIdx = enc.dequeueOutputBuffer(eInfo, drainAll ? 10_000L : 0L);
            if (outIdx < 0) break;
            boolean eos = (eInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            boolean cfg = (eInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG)  != 0;
            if (!cfg && eInfo.size > 0) {
                ByteBuffer encOut = enc.getOutputBuffer(outIdx);
                if (encOut != null) {
                    byte[] frame = new byte[eInfo.size];
                    encOut.position(eInfo.offset);
                    encOut.get(frame);
                    out.write(adtsHeader(srIdx, ch, frame.length));
                    out.write(frame);
                }
            }
            enc.releaseOutputBuffer(outIdx, false);
            if (eos) break;
        }
    }

    /** Aktuellen Encoder leeren (LAME-Restbytes oder AAC-Ende). */
    private static void flushEncoder(AndroidLame lame, MediaCodec aacEnc,
                                     OutputStream out, byte[] mp3buf,
                                     int srIdx, int ch,
                                     MediaCodec.BufferInfo eInfo) throws IOException {
        if (lame != null) {
            byte[] buf = (mp3buf != null && mp3buf.length >= 7200) ? mp3buf : new byte[7200];
            int flushed = lame.flush(buf);
            if (flushed > 0) out.write(buf, 0, flushed);
        } else if (aacEnc != null) {
            int inIdx = aacEnc.dequeueInputBuffer(10_000L);
            if (inIdx >= 0) {
                aacEnc.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            }
            drainAacOutput(aacEnc, out, srIdx, ch, eInfo, true);
        }
    }

    /**
     * 7-Byte-ADTS-Header für einen AAC-Frame.
     * Format: MPEG-4 AAC-LC, kein CRC, variable Bitrate (buffer_fullness=0x7FF).
     */
    static byte[] adtsHeader(int srIdx, int channels, int payloadLen) {
        int frameLen = payloadLen + 7;
        return new byte[]{
                (byte) 0xFF,
                (byte) 0xF1,
                (byte) (0x40 | ((srIdx & 0xF) << 2) | ((channels >> 2) & 1)),
                (byte) (((channels & 3) << 6) | ((frameLen >> 11) & 3)),
                (byte) ((frameLen >> 3) & 0xFF),
                (byte) (((frameLen & 7) << 5) | 0x1F),
                (byte) 0xFC
        };
    }

    static int adtsSampleRateIndex(int sampleRate) {
        for (int i = 0; i < ADTS_SAMPLE_RATES.length; i++) {
            if (ADTS_SAMPLE_RATES[i] == sampleRate) return i;
        }
        return 4; // 44100 Hz
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Dateinamen und Ausgabe-Dokumente
    // ─────────────────────────────────────────────────────────────────────────

    /** Ausgabedateiname (mit optionaler Teilnummer). */
    static String outputNameFor(String inputName, int partIndex, boolean hasSplit, boolean aacOutput) {
        String base = inputName;
        int dot = base.lastIndexOf('.');
        if (dot >= 0) base = base.substring(0, dot);
        base = base.replaceAll("[\\x00-\\x1f\\\\/:*?\"<>|]", "_").trim();
        if (base.isEmpty()) base = "Audio";
        String ext = aacOutput ? ".aac" : ".mp3";
        if (hasSplit) return String.format(Locale.ROOT, "%s_%03d%s", base, partIndex, ext);
        return base + ext;
    }

    private Uri createOutputDocument(String wantedName, String mimeType) throws IOException {
        Uri tree = st.outputTreeUri;
        if (tree == null) throw new IOException(ctx.getString(R.string.err_no_folder));
        ContentResolver resolver = ctx.getContentResolver();
        String treeId;
        Uri parent;
        try {
            treeId = DocumentsContract.getTreeDocumentId(tree);
            parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId);
        } catch (RuntimeException e) {
            throw new IOException(ctx.getString(R.string.err_folder_unsupported), e);
        }
        String availableName = findAvailableName(tree, treeId, wantedName);
        try {
            Uri result = DocumentsContract.createDocument(resolver, parent, mimeType, availableName);
            if (result == null) throw new IOException(ctx.getString(R.string.err_create_file));
            return result;
        } catch (SecurityException e) {
            throw new IOException(ctx.getString(R.string.err_write_permission), e);
        }
    }

    private String findAvailableName(Uri tree, String treeId, String wantedName) {
        Set<String> existing = new HashSet<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId);
        try (Cursor cursor = ctx.getContentResolver().query(children,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cursor != null) {
                while (cursor.moveToNext()) existing.add(cursor.getString(0).toLowerCase(Locale.ROOT));
            }
        } catch (RuntimeException ignored) {
            return wantedName;
        }
        return availableName(existing, wantedName);
    }

    static String availableName(Set<String> existingLower, String wantedName) {
        if (!existingLower.contains(wantedName.toLowerCase(Locale.ROOT))) return wantedName;
        int lastDot = wantedName.lastIndexOf('.');
        String base = lastDot > 0 ? wantedName.substring(0, lastDot) : wantedName;
        String ext  = lastDot > 0 ? wantedName.substring(lastDot)    : "";
        for (int i = 2; i < 10_000; i++) {
            String candidate = base + " (" + i + ")" + ext;
            if (!existingLower.contains(candidate.toLowerCase(Locale.ROOT))) return candidate;
        }
        return base + "-" + System.currentTimeMillis() + ext;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // I/O-Hilfsmethoden
    // ─────────────────────────────────────────────────────────────────────────

    private interface ByteProgress { void onBytes(long done); }

    private void copyUriToFile(Uri source, File destination, long expected, ByteProgress progress)
            throws IOException {
        ContentResolver resolver = ctx.getContentResolver();
        try (InputStream rawInput = resolver.openInputStream(source)) {
            if (rawInput == null) throw new IOException(ctx.getString(R.string.err_read_source));
            try (BufferedInputStream in  = new BufferedInputStream(rawInput);
                 BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(destination))) {
                copy(in, out, progress);
            }
        } catch (SecurityException e) {
            throw new IOException(ctx.getString(R.string.err_source_access), e);
        }
    }

    private void copyFileToUri(File source, Uri destination, ByteProgress progress) throws IOException {
        ContentResolver resolver = ctx.getContentResolver();
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(source));
             OutputStream rawOut  = resolver.openOutputStream(destination, "w")) {
            if (rawOut == null) throw new IOException(ctx.getString(R.string.err_write_target));
            try (BufferedOutputStream out = new BufferedOutputStream(rawOut)) {
                copy(in, out, progress);
            }
        } catch (SecurityException e) {
            throw new IOException(ctx.getString(R.string.err_write_permission), e);
        }
    }

    private void copy(InputStream in, OutputStream out, ByteProgress progress) throws IOException {
        byte[] buf = new byte[256 * 1024];
        int read;
        long done = 0;
        while ((read = in.read(buf)) != -1) {
            if (st.cancelRequested) throw new IOException(ctx.getString(R.string.err_stopped));
            out.write(buf, 0, read);
            done += read;
            if (progress != null) progress.onBytes(done);
        }
        out.flush();
    }

    private void ensureCacheCapacity(long inputSize) throws IOException {
        if (inputSize <= 0) return;
        long reserve = Math.max(64L * 1024L * 1024L, inputSize / 4L);
        long available;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            StorageManager sm = ctx.getSystemService(StorageManager.class);
            try {
                available = sm.getAllocatableBytes(sm.getUuidForPath(ctx.getCacheDir()));
            } catch (IOException | RuntimeException ignored) {
                available = ctx.getCacheDir().getUsableSpace();
            }
        } else {
            available = ctx.getCacheDir().getUsableSpace();
        }
        if (available < inputSize + reserve) {
            throw new IOException(ctx.getString(R.string.err_storage));
        }
    }

    /** Leitet die Dateiendung aus dem Dateinamen ab (inkl. Punkt, z. B. ".mkv"). */
    static String inferExt(String name) {
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            String ext = name.substring(dot).toLowerCase(Locale.ROOT);
            if (ext.matches("\\.(mp4|mkv|avi|mov|m4v|webm|ts|mp3|aac|m4a|flac|ogg|wav|opus)")) {
                return ext;
            }
        }
        return ".mp4";
    }

    private String friendlyError(Throwable e) {
        String msg = e.getMessage();
        if (msg == null || msg.trim().isEmpty()) return ctx.getString(R.string.generic_error);
        if (msg.length() > 90) return msg.substring(0, 87) + "…";
        return msg;
    }

    private static void deleteQuietly(File file) {
        if (file != null && file.exists()) //noinspection ResultOfMethodCallIgnored
            file.delete();
    }

    /** Löscht übrig gebliebene temporäre Dateien (z. B. nach einem Absturz). */
    static void cleanWorkDir(Context context) {
        File dir = new File(context.getCacheDir(), WORK_DIR);
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) deleteQuietly(f);
    }

    /** Temporäre Ausgabedatei mit zugehörigem Zieldateinamen. */
    private static final class TempOutput {
        final File   file;
        final String suggestedName;

        TempOutput(File file, String suggestedName) {
            this.file          = file;
            this.suggestedName = suggestedName;
        }
    }
}
