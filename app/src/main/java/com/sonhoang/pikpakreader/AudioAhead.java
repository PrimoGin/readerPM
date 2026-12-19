package com.sonhoang.pikpakreader;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;

/**
 * Reads a film's sound by itself, ahead of the picture, for the phone's own subtitles ({@link AutoSub}):
 * Android's MediaExtractor + MediaCodec decode the audio track being played (by its language, else its place
 * among the audio tracks, else the first) from {@code startMs}, mixed down to 16 kHz mono 16-bit (5.1 sound:
 * mostly the centre channel, where films keep the talking) and handed out in 200 ms pieces with their place in the film.
 * Used for files on the phone and the app's own local server (NAS, Telegram, torrents), where reading the
 * file a second time costs no mobile data, and for PikPak films through a {@link Link} (PikPak's smallest
 * copy, asked for again when the link runs out). A web link that stops early is opened again from where it
 * stopped. Throws away nothing on its own: {@link Out#chunk} decides.
 */
final class AudioAhead {

    interface Out {
        /** A piece of sound. Returns {@link #GO}, {@link #STOP}, or a place (ms) to jump to. */
        long chunk(short[] pcm, int n, long posMs);
        /** Finished: {@code end} when the film's end was reached; {@code error} set when it could not read. */
        void done(boolean end, String error);
    }

    /** Where to read from, asked again ({@code fresh}) when the last address stopped working. */
    interface Link {
        String get(boolean fresh) throws Exception;
    }

    static final long GO = -1, STOP = -2;
    /** Tries in a row without new sound before giving up on a web link. */
    private static final int TRIES = 4;
    private static final int RATE = 16000, CHUNK = RATE / 5;

    private final Context ctx;
    private final String url;
    private final Link link;
    private final Map<String, String> headers;
    private final long startMs;
    private final Out out;
    private volatile boolean stop;
    private Thread thread;
    /** The audio track the player plays: its language (any form, "" unknown) and place among audio tracks (-1). */
    private String wantLang = "";
    private int wantIndex = -1;
    /** Film length in ms, once known (0 before). */
    volatile long durationMs;

    AudioAhead(Context c, String url, Map<String, String> headers, long startMs, Out out) {
        this(c, url, null, headers, startMs, out);
    }

    AudioAhead(Context c, Link link, Map<String, String> headers, long startMs, Out out) {
        this(c, null, link, headers, startMs, out);
    }

    private AudioAhead(Context c, String url, Link link, Map<String, String> headers, long startMs, Out out) {
        this.ctx = c.getApplicationContext();
        this.url = url;
        this.link = link;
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

    /**
     * A web film in HLS (.m3u8) whose sound may be read ahead too (Sơn 19/12): through the app's ffmpeg, from the
     * lightest quality (or the sound-only playlist), when "Nghe trước phim web" is on. Costs extra mobile data.
     */
    static boolean webAhead(Context c, String url) {
        if (url == null || c == null) return false;
        String u = url.toLowerCase(java.util.Locale.ROOT);
        if (!(u.startsWith("http://") || u.startsWith("https://")) || !Prefs.aiWebAhead(c)) return false;
        // HLS needs ffmpeg; a plain video file (or a playlist whose address does not say .m3u8: checked when
        // reading) is read like a PikPak film
        return !isHls(u) || Ffmpeg.available(c);
    }

    /** Some sites serve HLS playlists from addresses without ".m3u8": look at the first bytes. */
    private boolean sniffHls(String u) {
        java.net.HttpURLConnection c = null;
        try {
            c = net().open(u, 0, 64);
            if (c.getResponseCode() >= 400) return false;
            String ct = c.getContentType();
            if (ct != null && ct.toLowerCase(java.util.Locale.ROOT).contains("mpegurl")) return true;
            byte[] b = new byte[7];
            java.io.InputStream in = c.getInputStream();
            int got = 0, k;
            while (got < b.length && (k = in.read(b, got, b.length - got)) > 0) got += k;
            return got == 7 && new String(b, java.nio.charset.StandardCharsets.US_ASCII).equals("#EXTM3U");
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** null until the first read decides it. */
    private Boolean hls;

    private static boolean isHls(String url) {
        String u = url.toLowerCase(java.util.Locale.ROOT);
        int q = u.indexOf('?');
        String path = q < 0 ? u : u.substring(0, q);
        return path.endsWith(".m3u8") || u.contains(".m3u8");
    }

    /** Opens a web address with the film's own headers (referer, cookie, user agent). */
    private HlsGrab.Net net() {
        return (addr, from, len) -> {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(addr).openConnection();
            c.setConnectTimeout(15_000);
            c.setReadTimeout(30_000);
            c.setInstanceFollowRedirects(true);
            if (headers != null) for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
            if (from >= 0) c.setRequestProperty("Range", "bytes=" + from + "-" + (len > 0 ? from + len - 1 : ""));
            return c;
        };
    }

    /**
     * One go at reading an HLS film from {@code fromMs}: picks the lightest quality (or its sound-only playlist),
     * then ffmpeg turns it into 16 kHz mono PCM (WAV on a pipe). ffmpeg handles AES-128, byte ranges and fMP4.
     * True when the end was reached.
     */
    private boolean readHls(String u, long fromMs) throws Exception {
        HlsGrab.Net net = net();
        String body = HlsGrab.text(net, u);
        String src = u;
        if (body.contains("#EXT-X-STREAM-INF")) {
            java.util.List<HlsGrab.Variant> vs = HlsGrab.variantsOf(body, u);
            if (vs.isEmpty()) throw new IllegalStateException("danh sách chất lượng rỗng");
            HlsGrab.Variant low = vs.get(0);
            for (HlsGrab.Variant v : vs) {
                long a = v.bandwidth > 0 ? v.bandwidth : v.height, b = low.bandwidth > 0 ? low.bandwidth : low.height;
                if (a > 0 && (b <= 0 || a < b)) low = v;
            }
            src = low.audioUrl != null && !low.audioUrl.isEmpty() ? low.audioUrl : low.url;
        }
        HlsGrab.Media m = HlsGrab.media(net, src);
        if (m.live) throw new IllegalStateException("luồng phát trực tiếp");
        if (m.sampleAes) throw new IllegalStateException("luồng mã hoá SAMPLE-AES");
        if (m.segs.isEmpty()) throw new IllegalStateException("danh sách mảnh rỗng");
        if (m.seconds > 0) durationMs = (long) (m.seconds * 1000);
        long from = Math.max(0, fromMs);
        while (!stop) {
            if (durationMs > 0 && from >= durationMs - 500) return true;
            long jump = pipeFrom(m, from);
            if (jump == STOP) return false;
            if (jump == GO) return true;   // ffmpeg reached the end
            from = jump;
        }
        return false;
    }

    /**
     * ffmpeg from the piece that holds {@code fromMs} to the end: GO at the end, STOP when told to stop, else a place
     * to jump to. The app fetches the pieces itself (decrypts AES-128, drops a fake picture header some sites put in
     * front of each piece) and feeds them to ffmpeg's input, one after the other as ffmpeg asks for more: ffmpeg's own
     * HLS reader refused such sites ("Invalid data found when processing input", Sơn 19/12), and its -ss does not seek
     * in HLS. Time is counted by the app from that piece's start.
     */
    private long pipeFrom(HlsGrab.Media m, long fromMs) throws Exception {
        int k0 = 0;
        long segStart = 0;
        for (; k0 < m.segs.size() - 1; k0++) {
            long len = Math.round(m.segs.get(k0).dur * 1000);
            if (len <= 0 || segStart + len > fromMs) break;
            segStart += len;
        }
        final int k = k0;
        java.util.List<String> a = new java.util.ArrayList<>(java.util.Arrays.asList("-hide_banner", "-loglevel", "error",
                "-i", "pipe:0", "-vn", "-sn", "-dn", "-map", "0:a:0?",
                "-ac", "1", "-ar", String.valueOf(RATE), "-c:a", "pcm_s16le", "-f", "wav", "pipe:1"));
        Process p = Ffmpeg.pipe(ctx, a);
        StringBuilder errTail = new StringBuilder();
        Thread drain = new Thread(() -> {
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getErrorStream()))) {
                String l;
                while ((l = r.readLine()) != null) synchronized (errTail) {
                    errTail.append(l).append('\n');
                    if (errTail.length() > 1200) errTail.delete(0, errTail.length() - 1200);
                }
            } catch (Exception ignored) { }
        }, "autosub-ffmpeg-err");
        drain.setDaemon(true);
        drain.start();
        final String[] feedErr = {null};
        HlsGrab.Net net = net();
        Thread feed = new Thread(() -> {
            Map<String, byte[]> keys = new java.util.HashMap<>();
            try (java.io.OutputStream o = new java.io.BufferedOutputStream(p.getOutputStream(), 256 * 1024)) {
                if (m.initUrl != null) {
                    HlsGrab.Seg init = new HlsGrab.Seg();
                    init.url = m.initUrl;
                    init.rangeStart = m.initLen > 0 ? Math.max(0, m.initStart) : -1;
                    init.rangeLen = m.initLen;
                    o.write(HlsGrab.bytes(net, init, keys));
                }
                for (int i = k; i < m.segs.size() && !stop; i++) {
                    byte[] d = HlsGrab.bytes(net, m.segs.get(i), keys);
                    int off = m.initUrl == null ? HlsGrab.tsStart(d) : 0;
                    o.write(d, off, d.length - off);
                    o.flush();
                }
            } catch (java.io.IOException e) {
                // ffmpeg closed its input (stopped, or done): nothing to report
            } catch (Exception e) {
                if (!stop) feedErr[0] = msg(e);
            }
        }, "autosub-hls-feed");
        feed.setDaemon(true);
        feed.start();
        long pos = segStart;
        try (java.io.InputStream in = new java.io.BufferedInputStream(p.getInputStream(), 64 * 1024)) {
            if (!wavData(in)) {
                if (stop) return STOP;
                try { p.waitFor(); drain.join(1000); feed.join(1000); } catch (InterruptedException e) { return STOP; }
                throw new java.io.IOException(feedErr[0] != null ? "không tải được mảnh phim: " + feedErr[0]
                        : "ffmpeg không đọc được tiếng: " + tail(errTail));
            }
            byte[] raw = new byte[CHUNK * 2];
            while (!stop) {
                int got = 0, n0;
                while (got < raw.length && (n0 = in.read(raw, got, raw.length - got)) > 0) got += n0;
                int n = got / 2;
                if (n <= 0) break;
                short[] pcm = new short[n];
                for (int i = 0; i < n; i++) pcm[i] = (short) ((raw[2 * i] & 0xFF) | (raw[2 * i + 1] << 8));
                long r = out.chunk(pcm, n, pos);
                lastMs = r >= 0 ? r : pos;
                if (r == STOP) return STOP;
                if (r >= 0) return r;
                pos += (long) n * 1000 / RATE;
                if (got < raw.length) break;
            }
        } finally {
            p.destroy();
            feed.interrupt();
        }
        if (stop) return STOP;
        int code;
        try { code = p.waitFor(); drain.join(1000); } catch (InterruptedException e) { return STOP; }
        // stopped well before the end: let run() open it again from here
        if (durationMs > 0 && pos < durationMs - 15_000)
            throw new java.io.IOException("dừng ở " + pos / 1000 + " s: " + (feedErr[0] != null ? "không tải được mảnh phim: " + feedErr[0]
                    : code != 0 ? tail(errTail) : "hết dữ liệu"));
        return GO;
    }

    private static String tail(StringBuilder b) {
        synchronized (b) {
            String s = b.toString().trim();
            int nl = s.lastIndexOf('\n');
            if (s.isEmpty()) return "không rõ lý do";
            int nl2 = nl > 0 ? s.lastIndexOf('\n', nl - 1) : -1;
            return (nl2 >= 0 ? s.substring(nl2 + 1) : s).replace('\n', ' · ');
        }
    }

    /** Skips a WAV header up to the start of its "data" chunk; false when the stream ended first. */
    private static boolean wavData(java.io.InputStream in) throws java.io.IOException {
        byte[] h = new byte[12];
        if (!fill(in, h)) return false;
        if (h[0] != 'R' || h[1] != 'I' || h[2] != 'F' || h[3] != 'F') return false;
        byte[] c = new byte[8];
        for (int guard = 0; guard < 32; guard++) {
            if (!fill(in, c)) return false;
            long size = (c[4] & 0xFFL) | (c[5] & 0xFFL) << 8 | (c[6] & 0xFFL) << 16 | (c[7] & 0xFFL) << 24;
            if (c[0] == 'd' && c[1] == 'a' && c[2] == 't' && c[3] == 'a') return true;
            long left = size + (size & 1);
            while (left > 0) {
                long s = in.skip(left);
                if (s <= 0) { if (in.read() < 0) return false; s = 1; }
                left -= s;
            }
        }
        return false;
    }

    private static boolean fill(java.io.InputStream in, byte[] b) throws java.io.IOException {
        int got = 0, k;
        while (got < b.length && (k = in.read(b, got, b.length - got)) > 0) got += k;
        return got == b.length;
    }

    /** Hear the track the player plays, not just the first: call before {@link #start}. */
    void prefer(String lang, int index) {
        wantLang = lang == null ? "" : lang;
        wantIndex = link != null ? -1 : index;   // a PikPak copy has its own tracks: only the language counts
    }

    /** ISO 639-2 form of a language tag ("en", "eng", "en-US" all give "eng"), "" when unknown. */
    static String iso3(String l) {
        if (l == null || l.isEmpty() || l.equalsIgnoreCase("und")) return "";
        try {
            return java.util.Locale.forLanguageTag(l.replace('_', '-')).getISO3Language();
        } catch (Exception e) {
            return l.toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * Where the centre channel (the talking, in a film's 5.1 or 7.1) is in a frame, or -1: from the channel
     * mask when known, else Android's usual order (front left, front right, centre, ...).
     */
    static int centre(int ch, int mask) {
        final int fc = 0x10;   // AudioFormat.CHANNEL_OUT_FRONT_CENTER
        if (mask > 0) return (mask & fc) != 0 ? Integer.bitCount(mask & (fc - 1)) : -1;
        return ch == 3 || ch >= 5 ? 2 : -1;
    }

    /**
     * One frame down to mono. Surround sound: the centre channel with a little of the front pair (music and
     * effects sit in the others, and drown the voices when all are averaged); else left and right averaged.
     */
    static double mono(int ch, int centre, double left, double right, double mid, double sum) {
        if (centre >= 0 && ch >= 3) return 0.7 * mid + 0.15 * (left + right);
        if (ch >= 2) return (left + right) / 2;
        return sum;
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
        long from = startMs;
        int tries = 0;
        boolean fresh = false;
        String err = null;
        boolean end = false;
        while (!stop) {
            String u;
            try {
                u = link != null ? link.get(fresh) : url;
                if (u == null || u.isEmpty()) throw new IllegalStateException("Chưa có link phim");
            } catch (Exception e) {
                err = msg(e);
                if (stop || ++tries >= TRIES) break;
                if (!nap(3000)) break;
                fresh = true;
                continue;
            }
            long before = lastMs;
            err = null;
            try {
                if (hls == null) hls = isHls(u) || link == null && u.toLowerCase(java.util.Locale.ROOT).startsWith("http") && sniffHls(u);
                if (hls && !Ffmpeg.available(ctx)) throw new IllegalStateException("bản này thiếu ffmpeg để đọc HLS");
                end = hls ? readHls(u, from) : readFrom(u, from);
            } catch (InterruptedException e) {
                break;
            } catch (Exception e) {
                err = msg(e);
            }
            if (stop) break;
            boolean web = link != null || u.toLowerCase(java.util.Locale.ROOT).startsWith("http");
            // a web link that ended early or broke (expired, dropped): open it again where it stopped
            boolean early = end && durationMs > 0 && lastMs >= 0 && lastMs < durationMs - 15_000;
            if (!web || !(err != null || early)) break;
            if (lastMs > before + 1000) tries = 0;
            if (++tries >= TRIES) {
                if (err == null) err = "link phim ngắt giữa chừng";
                end = false;
                break;
            }
            if (!nap(2000)) break;
            if (lastMs >= 0) from = lastMs;
            fresh = true;
            end = false;
        }
        if (!stop) out.done(end && err == null, err);
    }

    /** The last place handed out, -1 before any. */
    private volatile long lastMs = -1;

    private static String msg(Exception e) {
        return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
    }

    private boolean nap(long ms) {
        try { Thread.sleep(ms); return !stop; } catch (InterruptedException e) { return false; }
    }

    /** One go at reading from {@code fromMs}; true when the film's end was reached. */
    private boolean readFrom(String u, long fromMs) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            if (u.startsWith("/")) ex.setDataSource(u);
            else ex.setDataSource(ctx, Uri.parse(u), headers);
            int track = pick(ex);
            if (track < 0) throw new IllegalStateException("Phim không có tiếng đọc được");
            MediaFormat fmt = ex.getTrackFormat(track);
            if (fmt.containsKey(MediaFormat.KEY_DURATION)) durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000;
            ex.selectTrack(track);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            // keep 5.1 as 6 channels (newer Android mixes it down to 2 itself), so the centre can be taken
            if (android.os.Build.VERSION.SDK_INT >= 31) fmt.setInteger(MediaFormat.KEY_MAX_OUTPUT_CHANNEL_COUNT, 8);
            try {
                dec = MediaCodec.createDecoderByType(mime);
                dec.configure(fmt, null, null, 0);
            } catch (Exception e) {
                throw new IllegalStateException("Máy không giải mã được tiếng " + mime.substring(6).toUpperCase(java.util.Locale.ROOT));
            }
            dec.start();
            if (fromMs > 0) ex.seekTo(fromMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            chunkLen = 0;
            nextOutMs = -1;
            accN = 0;
            accSum = 0;
            acc = 0;
            return pump(ex, dec);
        } finally {
            try { if (dec != null) { dec.stop(); dec.release(); } } catch (Exception ignored) { }
            try { ex.release(); } catch (Exception ignored) { }
        }
    }

    /** The audio track to read: the player's language when one track has it, else its place, else the first. */
    private int pick(MediaExtractor ex) {
        java.util.List<Integer> audio = new java.util.ArrayList<>();
        java.util.List<Integer> sameLang = new java.util.ArrayList<>();
        String want = iso3(wantLang);
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat f = ex.getTrackFormat(i);
            String m = f.getString(MediaFormat.KEY_MIME);
            if (m == null || !m.startsWith("audio/")) continue;
            audio.add(i);
            String l = f.containsKey(MediaFormat.KEY_LANGUAGE) ? iso3(f.getString(MediaFormat.KEY_LANGUAGE)) : "";
            if (!want.isEmpty() && want.equals(l)) sameLang.add(i);
        }
        if (audio.isEmpty()) return -1;
        if (sameLang.size() == 1) return sameLang.get(0);
        if (wantIndex >= 0 && wantIndex < audio.size() && (sameLang.isEmpty() || sameLang.contains(audio.get(wantIndex))))
            return audio.get(wantIndex);
        return sameLang.isEmpty() ? audio.get(0) : sameLang.get(0);
    }

    // mixing down (box average, like the ExoPlayer tap)
    private int inRate = 44100, inCh = 2, enc = AudioFormat.ENCODING_PCM_16BIT, mid = -1;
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
        int mask = f.containsKey(MediaFormat.KEY_CHANNEL_MASK) ? f.getInteger(MediaFormat.KEY_CHANNEL_MASK) : 0;
        mid = centre(inCh, mask);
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
            double sum = 0, lf = 0, rf = 0, mc = 0;
            for (int c = 0; c < inCh; c++) {
                double s = fl ? b.getFloat() * 32767.0 : b.getShort();
                if (c == 0) lf = s;
                else if (c == 1) rf = s;
                if (c == mid) mc = s;
                sum += s;
            }
            accSum += mono(inCh, mid, lf, rf, mc, sum / inCh);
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
                    lastMs = r >= 0 ? r : chunkPos;
                    chunkLen = 0;
                    if (r != GO) return r;
                }
            }
        }
        nextOutMs = t0 + (long) frames * 1000 / inRate;
        return GO;
    }
}
