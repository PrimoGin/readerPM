package com.sonhoang.pikpakreader;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.io.FileDescriptor;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Joins a picture-only file and a sound-only file into one video, or turns an HLS recording
 * (MPEG-TS pieces) into an MP4, with Android's own MediaExtractor and MediaMuxer: no ffmpeg, so it
 * adds nothing to the app's size. The samples are copied as they are (nothing is encoded again).
 * <ul>
 * <li>MP4: H.264 / H.265 picture with AAC sound (YouTube's "avc1" + "m4a", most HLS sites).</li>
 * <li>WebM: VP8 / VP9 picture with Opus / Vorbis sound.</li>
 * </ul>
 * What it cannot do without ffmpeg: change the sound to MP3, join picture and sound of different
 * families (VP9 with AAC), or write AV1 on older phones.
 */
final class Mux {

    private Mux() { }

    interface Progress { void at(long usDone, long usTotal) throws Exception; }

    /** Whether picture/sound of these kinds go in a WebM file rather than an MP4. */
    static boolean webm(String videoMime, String audioMime) {
        String v = videoMime == null ? "" : videoMime, a = audioMime == null ? "" : audioMime;
        return v.contains("vp8") || v.contains("vp9") || a.contains("opus") || a.contains("vorbis");
    }

    /**
     * Copies the picture and sound tracks of {@code inputs} (first picture track and first sound
     * track found, in that order) into {@code out}.
     */
    static void join(List<File> inputs, FileDescriptor out, Progress pr) throws Exception {
        List<MediaExtractor> ex = new ArrayList<>();
        List<Integer> outTrack = new ArrayList<>();
        MediaMuxer mux = null;
        try {
            String vMime = null, aMime = null;
            List<Object[]> picks = new ArrayList<>();   // {extractor, srcTrack, format}
            long total = 0;
            for (File f : inputs) {
                MediaExtractor e = new MediaExtractor();
                e.setDataSource(f.getAbsolutePath());
                ex.add(e);
                for (int t = 0; t < e.getTrackCount(); t++) {
                    MediaFormat fm = e.getTrackFormat(t);
                    String mime = fm.getString(MediaFormat.KEY_MIME);
                    if (mime == null) continue;
                    if (mime.startsWith("video/") && vMime == null) vMime = mime;
                    else if (mime.startsWith("audio/") && aMime == null) aMime = mime;
                    else continue;
                    picks.add(new Object[]{e, t, fm});
                    if (fm.containsKey(MediaFormat.KEY_DURATION)) total = Math.max(total, fm.getLong(MediaFormat.KEY_DURATION));
                }
            }
            if (picks.isEmpty()) throw new Exception("Không đọc được hình hay tiếng trong file đã tải");
            int fmt = webm(vMime, aMime) ? MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM : MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4;
            mux = new MediaMuxer(out, fmt);
            int maxIn = 1024 * 1024;
            for (Object[] p : picks) {
                MediaExtractor e = (MediaExtractor) p[0];
                int t = (Integer) p[1];
                MediaFormat fm = (MediaFormat) p[2];
                e.selectTrack(t);
                if (fm.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) maxIn = Math.max(maxIn, fm.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
                try {
                    outTrack.add(mux.addTrack(fm));
                } catch (Exception err) {
                    throw new Exception("Không ghép được dạng " + fm.getString(MediaFormat.KEY_MIME) + " (cần ffmpeg)");
                }
            }
            mux.start();
            ByteBuffer buf = ByteBuffer.allocateDirect(Math.max(maxIn, 4 * 1024 * 1024));
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long[] last = new long[picks.size()];
            java.util.Arrays.fill(last, Long.MIN_VALUE);
            boolean[] ended = new boolean[picks.size()];
            long lastReport = 0;
            // interleave: always the track whose next sample comes first
            while (true) {
                int pick = -1;
                long best = Long.MAX_VALUE;
                for (int i = 0; i < picks.size(); i++) {
                    if (ended[i]) continue;
                    MediaExtractor e = (MediaExtractor) picks.get(i)[0];
                    int want = (Integer) picks.get(i)[1];
                    // one extractor may hold both tracks (an HLS recording): its own order decides
                    if (e.getSampleTrackIndex() < 0) { ended[i] = true; continue; }
                    if (e.getSampleTrackIndex() != want) continue;
                    long ts = e.getSampleTime();
                    if (ts < best) { best = ts; pick = i; }
                }
                if (pick < 0) {
                    boolean all = true;
                    for (boolean b : ended) all &= b;
                    if (all) break;
                    // a shared extractor stands on a track we do not copy: skip that sample
                    for (int i = 0; i < picks.size(); i++) {
                        if (ended[i]) continue;
                        MediaExtractor e = (MediaExtractor) picks.get(i)[0];
                        int ti = e.getSampleTrackIndex();
                        boolean ours = false;
                        for (Object[] q : picks) if (q[0] == e && (Integer) q[1] == ti) ours = true;
                        if (!ours && !e.advance()) ended[i] = true;
                    }
                    continue;
                }
                MediaExtractor e = (MediaExtractor) picks.get(pick)[0];
                buf.clear();
                int n = e.readSampleData(buf, 0);
                if (n < 0) { ended[pick] = true; continue; }
                long ts = e.getSampleTime();
                if (ts >= last[pick]) {    // muxers refuse time going backwards: drop such a sample
                    info.offset = 0;
                    info.size = n;
                    info.presentationTimeUs = ts;
                    int fl = e.getSampleFlags();
                    info.flags = (fl & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    mux.writeSampleData(outTrack.get(pick), buf, info);
                    last[pick] = ts;
                }
                e.advance();
                if (pr != null && ts - lastReport > 2_000_000) { lastReport = ts; pr.at(ts, total); }
            }
            mux.stop();
        } finally {
            if (mux != null) try { mux.release(); } catch (Exception ignored) { }
            for (MediaExtractor e : ex) try { e.release(); } catch (Exception ignored) { }
        }
    }
}
