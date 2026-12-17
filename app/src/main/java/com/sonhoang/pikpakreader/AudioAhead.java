package com.sonhoang.pikpakreader;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;

/**
 * Reads a film's sound by itself, ahead of the picture, for the phone's own subtitles ({@link AutoSub}):
 * Android's MediaExtractor + MediaCodec decode the first audio track from {@code startMs}, mixed down to
 * 16 kHz mono 16-bit and handed out in 200 ms pieces with their place in the film.
 * Used for files on the phone and the app's own local server (NAS, Telegram, torrents), where reading the
 * file a second time costs no mobile data. Throws away nothing on its own: {@link Out#chunk} decides.
 */
final class AudioAhead {

    interface Out {
        /** A piece of sound. Returns {@link #GO}, {@link #STOP}, or a place (ms) to jump to. */
        long chunk(short[] pcm, int n, long posMs);
        /** Finished: {@code end} when the film's end was reached; {@code error} set when it could not read. */
        void done(boolean end, String error);
    }

    static final long GO = -1, STOP = -2;
    private static final int RATE = 16000, CHUNK = RATE / 5;

    private final Context ctx;
    private final String url;
    private final Map<String, String> headers;
    private final long startMs;
    private final Out out;
    private volatile boolean stop;
    private Thread thread;
    /** Film length in ms, once known (0 before). */
    volatile long durationMs;

    AudioAhead(Context c, String url, Map<String, String> headers, long startMs, Out out) {
        this.ctx = c.getApplicationContext();
        this.url = url;
        this.headers = headers;
        this.startMs = Math.max(0, startMs);
        this.out = out;
    }

    /** Files on the phone and the app's own local server: reading them again costs no mobile data. */
    static boolean suits(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(java.util.Locale.ROOT);
        if (u.contains(".m3u8") || u.contains(".mpd")) return false;
        if (u.startsWith("file:") || u.startsWith("content:") || u.startsWith("/")) return true;
        try {
            String h = Uri.parse(url).getHost();
            return h != null && (h.equals("127.0.0.1") || h.equals("localhost"));
        } catch (Exception e) {
            return false;
        }
    }

    void start() {
        thread = new Thread(this::run, "autosub-audio");
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    void stop() {
        stop = true;
        if (thread != null) thread.interrupt();
    }

    private void run() {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        boolean end = false;
        String err = null;
        try {
            if (url.startsWith("/")) ex.setDataSource(url);
            else ex.setDataSource(ctx, Uri.parse(url), headers);
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) { track = i; fmt = f; break; }
            }
            if (track < 0) throw new IllegalStateException("Phim không có tiếng đọc được");
            if (fmt.containsKey(MediaFormat.KEY_DURATION)) durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000;
            ex.selectTrack(track);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            try {
                dec = MediaCodec.createDecoderByType(mime);
                dec.configure(fmt, null, null, 0);
            } catch (Exception e) {
                throw new IllegalStateException("Máy không giải mã được tiếng " + mime.substring(6).toUpperCase(java.util.Locale.ROOT));
            }
            dec.start();
            if (startMs > 0) ex.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            end = pump(ex, dec);
        } catch (InterruptedException e) {
            // stopped
        } catch (Exception e) {
            if (!stop) err = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        } finally {
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Exception ignored) { }
            try { ex.release(); } catch (Exception ignored) { }
        }
        if (!stop) out.done(end, err);
    }

    // mixing down (box average, like the ExoPlayer tap)
    private int inRate = 44100, inCh = 2, enc = AudioFormat.ENCODING_PCM_16BIT;
    private double step = 44100.0 / RATE, acc;
    private double accSum;
    private int accN;
    private final short[] chunk = new short[CHUNK];
    private int chunkLen;
    private long chunkPos, nextOutMs = -1;

    private boolean pump(MediaExtractor ex, MediaCodec dec) throws InterruptedException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean inputDone = false;
        while (!stop) {
            if (!inputDone) {
                int ii = dec.dequeueInputBuffer(10_000);
                if (ii >= 0) {
                    ByteBuffer ib = dec.getInputBuffer(ii);
                    int n = ib == null ? -1 : ex.readSampleData(ib, 0);
                    if (n < 0) {
                        dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputDone = true;
                    } else {
                        dec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                        ex.advance();
                    }
                }
            }
            int oi = dec.dequeueOutputBuffer(info, 10_000);
            if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                format(dec.getOutputFormat());
            } else if (oi >= 0) {
                ByteBuffer ob = dec.getOutputBuffer(oi);
                long jump = GO;
                if (ob != null && info.size > 0) {
                    ob.position(info.offset).limit(info.offset + info.size);
                    jump = take(ob.order(ByteOrder.nativeOrder()), info.presentationTimeUs / 1000);
                }
                dec.releaseOutputBuffer(oi, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return true;
                if (jump == STOP) return false;
                if (jump >= 0) {
                    // the next part is already done: skip to where it ends
                    ex.seekTo(jump * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                    dec.flush();
                    inputDone = false;
                    chunkLen = 0;
                    nextOutMs = -1;
                    accN = 0;
                    accSum = 0;
                    acc = 0;
                }
            }
        }
        return false;
    }

    private void format(MediaFormat f) {
        if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) inRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) inCh = Math.max(1, f.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
        enc = f.containsKey(MediaFormat.KEY_PCM_ENCODING) ? f.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
        step = inRate > 0 ? (double) inRate / RATE : 1;
    }

    /** One decoded buffer starting at {@code ptsMs}. */
    private long take(ByteBuffer b, long ptsMs) {
        boolean fl = enc == AudioFormat.ENCODING_PCM_FLOAT;
        int bytes = fl ? 4 : 2;
        int frames = b.remaining() / (bytes * inCh);
        if (frames <= 0) return GO;
        if (nextOutMs < 0 || Math.abs(ptsMs - nextOutMs) > 300) {
            // first buffer, or a gap: start a fresh piece here
            chunkLen = 0;
            nextOutMs = ptsMs;
        }
        long t0 = ptsMs;
        for (int f = 0; f < frames; f++) {
            double sum = 0;
            for (int c = 0; c < inCh; c++) sum += fl ? b.getFloat() * 32767.0 : b.getShort();
            accSum += sum / inCh;
            accN++;
            acc += 1;
            if (acc >= step) {
                acc -= step;
                if (chunkLen == 0) chunkPos = t0 + (long) f * 1000 / inRate;
                double v = accSum / Math.max(1, accN);
                chunk[chunkLen++] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v)));
                accSum = 0;
                accN = 0;
                if (chunkLen == CHUNK) {
                    long r = out.chunk(chunk.clone(), CHUNK, chunkPos);
                    chunkLen = 0;
                    if (r != GO) return r;
                }
            }
        }
        nextOutMs = t0 + (long) frames * 1000 / inRate;
        return GO;
    }
}
