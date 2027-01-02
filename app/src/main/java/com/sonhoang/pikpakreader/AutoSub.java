package com.sonhoang.pikpakreader;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;

import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult;
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig;
import com.k2fsa.sherpa.onnx.SileroVadModelConfig;
import com.k2fsa.sherpa.onnx.SpeechSegment;
import com.k2fsa.sherpa.onnx.Vad;
import com.k2fsa.sherpa.onnx.VadModelConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Subtitles made on the phone, without PikPak: the Silero voice detector cuts the film's sound into
 * sentences, SenseVoice or the Vietnamese Zipformer (sherpa-onnx, {@link ModelPack}) writes them down, and when
 * asked Gemini ({@link Gemini}, the user's own key) or Hy-MT3 on the phone ({@link LocalMt}) translates them.
 *
 * Two ways to get the sound:
 * - ahead ({@link AudioAhead}): files on the phone and the app's local server are read again by themselves,
 *   minutes ahead of the picture, so lines are ready (and translated in big batches) before they are needed;
 *   a whole film read this way is saved as an .srt;
 * - live: the sound the player is playing (ExoPlayer's tap, VLC's pipe), for streams from the internet,
 *   where reading the file twice would cost data twice. Lines then come a moment after they are spoken.
 *
 * What was heard (and translated) is kept per film in Android/data/…/files/autosub, so watching again
 * costs no work and no Gemini calls.
 */
@OptIn(markerClass = UnstableApi.class)
final class AutoSub implements SubEngine {

    /** Targets as kept by the players: the "local:" prefix tells them from PikPak's. */
    static final String ORIGINAL = "local:orig", TO_VI = "local:vi", TO_EN = "local:en", VIET = "local:viet";
    /** Translating the film's own subtitles (a subtitle file, or one inside the video file): nothing is heard. */
    static final String SUB_VI = "local:subvi", SUB_EN = "local:suben";

    static boolean isLocal(String target) { return target != null && target.startsWith("local:"); }

    /** The speech model a target needs: the Vietnamese Zipformer for Vietnamese films, else SenseVoice. */
    static ModelPack pack(String target) { return VIET.equals(target) ? ModelPack.VIET : ModelPack.SENSEVOICE; }

    /**
     * What Sơn chose to hear films with, when it is downloaded: "qwen3" or "nano" for every film, "haas" for every
     * film as Japanese, "tiny" (TinyASR, one small model a language; films of a language it has no model for go the automatic way); "" for the automatic choice.
     */
    static String picked(Context c) {
        String a = Prefs.aiAsr(c);
        return "qwen3".equals(a) && ModelPack.QWEN3.ready(c) || "nano".equals(a) && ModelPack.NANO.ready(c)
                || "haas".equals(a) && ModelPack.HAAS.ready(c) || "tiny".equals(a) && ModelPack.anyTiny(c) ? a : "";
    }

    /** The model a film will need: the one Sơn chose for every film when it is there, else {@link #pack}. */
    static ModelPack pack(Context c, String target) {
        String p = picked(c);
        // TinyASR needs no other model: a small detector that comes with it finds out the film's language
        if ("tiny".equals(p) && (!VIET.equals(target) || ModelPack.TINY_VI.ready(c)))
            return VIET.equals(target) ? ModelPack.TINY_VI : ModelPack.someTiny(c);
        return "qwen3".equals(p) ? ModelPack.QWEN3 : "nano".equals(p) ? ModelPack.NANO
                : "haas".equals(p) && !VIET.equals(target) ? ModelPack.HAAS : pack(target);
    }

    /**
     * The audio track is labelled Vietnamese and the Vietnamese Zipformer is downloaded: "spoken language" and
     * "translate to Vietnamese" both mean hearing it with the Zipformer (a Vietnamese line needs no translating).
     */
    static String byTrack(Context c, String target, String trackLang) {
        if ("vi".equals(iso2(trackLang)) && (ORIGINAL.equals(target) || TO_VI.equals(target))
                && (ModelPack.VIET.ready(c) || "tiny".equals(picked(c)) && ModelPack.TINY_VI.ready(c))) {
            android.widget.Toast.makeText(c, "Bản âm thanh ghi tiếng Việt: nghe bằng mô hình tiếng Việt",
                    android.widget.Toast.LENGTH_LONG).show();
            return VIET;
        }
        return target;
    }

    static boolean translates(String target) {
        return TO_VI.equals(target) || TO_EN.equals(target) || fromSubs(target);
    }

    /** True for the targets that translate the film's own subtitles instead of hearing it. */
    static boolean fromSubs(String target) { return SUB_VI.equals(target) || SUB_EN.equals(target); }

    private static final int RATE = 16000, CHUNK = RATE / 5;
    /** How far ahead of the picture the ahead reader may go on the local server (files: no limit). */
    private static final long SERVER_LEAD_MS = 20 * 60_000L;   // Sơn 19/12: 20 phút (was 10)
    /** Lines per translation call: Gemini takes 50 at once; the phone's own model works best on a few. */
    private static final int BATCH = 50, LOCAL_BATCH = 8;
    /** Hy-MT3 translates at most this far ahead of the picture, so the phone does not work (and warm up) for lines
     *  that may never be watched. Gemini has no such limit: it takes 50 lines in one call. */
    private static final long LOCAL_AHEAD_MS = 10 * 60_000L;
    /** Hy-MT3 is behind the picture this long without a break: the rest goes to Gemini, when there is a key. */
    private static final long LAG_SWITCH_MS = 30_000L;

    // ---- the whole film with nobody watching ({@link #whole})
    /** How it ended: still working, the .srt is saved, no speech, a part was not read (the rest is saved), the phone did not take the file. */
    static final int WORKING = 0, SAVED = 1, SILENT = 2, HOLES = 3, NOT_WRITTEN = 4;
    private final boolean whole;
    private volatile int over = WORKING;
    /** The file {@link #over} speaks of. */
    private volatile File savedFile;
    /** Listening stops for a while (the phone is hot). */
    volatile boolean rest;
    /** Players listening now: only one film is heard at a time. */
    private static final java.util.concurrent.atomic.AtomicInteger HEARING = new java.util.concurrent.atomic.AtomicInteger();

    static boolean playerHears() { return HEARING.get() > 0; }

    int over() { return over; }

    File savedFile() { return savedFile; }

    /** Why it cannot go on (no model, the film cannot be read), or null. */
    String broken() { return loadError != null ? loadError : !ahead ? liveWhy != null ? liveWhy : "không đọc được tiếng phim" : null; }

    /** {ms heard, the film's length (0 not known yet), lines}. */
    long[] heard() {
        AudioAhead r = reader;
        long ms = 0;
        synchronized (this) {
            for (long[] d : done) ms += d[1] - d[0];
            if (curRange != null) ms += curRange[1] - curRange[0];
            return new long[]{ms, r == null ? 0 : r.durationMs, lines.size()};
        }
    }

    String engine() { return savedBy(); }

    /** All the sound read was heard: the parts left out first, then the .srt. Recognition thread. */
    private void wholeEnd() {
        if (closed || !ahead || !readerEnded) return;
        AudioAhead r = reader;
        long hole = firstHole(r == null ? 0 : r.durationMs);
        if (hole >= 0 && hole != lastHole) {
            lastHole = hole;
            startReader(hole);
            return;
        }
        heardAll = true;
        boolean none, full;
        synchronized (this) { none = lines.isEmpty(); full = noHole(); }
        if (none) { save(); over = SILENT; return; }
        if (full) maybeSrt(); else saveNow();
        over = savedFile == null ? NOT_WRITTEN : full ? SAVED : HOLES;
    }

    /** What was heard of a film under {@code from} is kept under {@code to} from now on (the same file, known by another address before). */
    static void adopt(Context c, String from, String to) {
        if (from == null || from.equals(to)) return;
        File dir = AppDirs.keep(c, "autosub");
        for (String p : new String[]{"", "parakeet:", "vi-zipformer:", "tiny2:", "tiny-vi:", "qwen3:", "nano:", "haas" + ModelPack.HAAS.version(c) + ":"}) {
            File was = new File(dir, sha1(p + from) + ".json"), now = new File(dir, sha1(p + to) + ".json");
            //noinspection ResultOfMethodCallIgnored
            if (was.isFile() && !now.exists()) was.renameTo(now);
        }
        if (paraFilm(c, from)) { setParaFilm(c, from, false); setParaFilm(c, to, true); }
    }

    private final Context ctx;
    private final AiSubtitle.View ui;
    private final String lang;              // "" = keep the spoken language, else "vi" / "en"
    /** Vietnamese film: the Vietnamese Zipformer hears it, no translation. */
    private final boolean viet;
    /** Translating with Hy-MT3 on the phone instead of Gemini (until it falls behind the picture: see {@link #checkLag}). */
    private volatile boolean localTr;
    private volatile int batchSize;
    /** Fewer lines a call while the translator refuses a stretch, so only the lines it will not take stay as spoken. */
    private volatile int most = Integer.MAX_VALUE;
    private static final int FEW = 10, MISSES = 3;
    /** Translating the film's own subtitle lines: no sound is heard. */
    private final boolean cues;
    /** Since when Hy-MT3 has been behind the picture without a break (0: it isn't). */
    private long lagSince;
    private long lastLagCheck;
    private final String url, movieKey, title, nameKey;
    /** Words later (positive) or earlier than the sound, in ms (Sơn sets it in "Chỉnh phụ đề"). */
    private volatile long offsetMs;
    private final Map<String, String> headers;
    private final AudioAhead.Link link;
    private final File cacheFile;
    /** Translating a subtitle: which one, for the name of the .srt ({@link SubFile#tag}). */
    private final String subsTag;
    private final Handler main = new Handler(Looper.getMainLooper());

    /** Reading the file ahead of the picture (else: live from the player). */
    private volatile boolean ahead;
    private volatile boolean closed;
    private volatile long posMs;
    /** Called on the main thread when reading ahead failed and the sound must now come from the player. */
    private Runnable onLive;

    // ---- the whole film's sound, ahead
    private AudioAhead reader;
    private volatile long readerStart, readerAt;
    private volatile boolean readerEnded;
    private final long lead;

    // ---- recognition (its own thread)
    private static final class Chunk {
        final short[] pcm; final int n; final long pos; final boolean eos;
        Chunk(short[] pcm, int n, long pos, boolean eos) { this.pcm = pcm; this.n = n; this.pos = pos; this.eos = eos; }
    }
    private static final Chunk EOS = new Chunk(null, 0, 0, true);
    private final LinkedBlockingQueue<Chunk> queue = new LinkedBlockingQueue<>(150);
    private Thread asrThread, trThread;
    private OfflineRecognizer rec;
    private Vad vad;
    private volatile String loadError;
    private long vadBase = -1, expectMs = -1;
    private final float[] win = new float[512];
    private int winLen;
    /** The last 40 s fed to the voice detector, so a line can be cut with a little sound before and after it. */
    private final float[] ring = new float[RATE * 40];
    private long fed;
    /** Sound kept before and after what the detector calls speech: first and last sounds of a line aren't lost. */
    private static final int PAD = RATE / 5;
    /** Lines waiting for Gemini, in order (guarded by this). */
    private volatile boolean trOn;
    private volatile String trNote = "";
    /** Calls to the translator that failed in a row: from {@link #TR_STUCK} on the film no longer waits for it. */
    private volatile int trFails;
    private static final int TR_STUCK = 3;

    // ---- lines and the parts of the film already heard (guarded by this)
    private static final class Line {
        long start, end, shownAt = -1;
        String text, spoken = "", vi, en;
        long added;
        /** Times a translator left this line out. */
        int misses;
        String tr(String l) { return "vi".equals(l) ? vi : "en".equals(l) ? en : null; }
        void setTr(String l, String t) { if ("vi".equals(l)) vi = t; else if ("en".equals(l)) en = t; }
    }
    private final List<Line> lines = new ArrayList<>();
    private final List<long[]> done = new ArrayList<>();   // [start, end] ms, sorted, merged
    private long[] curRange;
    /** Up to here every line said was written down; after it the voice detector may still hold a sentence. */
    private volatile long sureMs = -1;
    private boolean dirty, srtSaved;
    /** All the sound read was also heard (the reader is done long before). */
    private volatile boolean heardAll;
    /** The .srt could not be written: how often, and when to try again. */
    private int srtFails;
    private long srtNext;
    private long savedAt;

    // ---- ExoPlayer tap (playback thread)
    private int inRate, inCh, enc = C.ENCODING_INVALID, mid = -1;
    private boolean needBase = true;
    private long baseMs, inFrames;
    private double step, acc;
    private long accSum;
    private int accN;
    private short[] tapChunk = new short[CHUNK];
    private int tapLen;
    private long tapPos;

    /**
     * @param target   {@link #ORIGINAL}, {@link #TO_VI} or {@link #TO_EN}
     * @param url      what the player plays (read again when it is a file or the local server)
     * @param key      what the film is known by (PikPak file id, else the address), for the saved lines
     * @param movieKey the library movie, to put the finished .srt with its subtitles (may be null)
     */
    AutoSub(Context c, AiSubtitle.View ui, String target, String url, Map<String, String> headers,
            String key, String movieKey, String title, long startMs, boolean allowAhead) {
        this(c, ui, target, url, null, headers, key, movieKey, title, startMs, allowAhead);
    }

    /**
     * @param link where to read the sound ahead when it is not {@code url} itself (a PikPak film: its smallest
     *             copy, asked for again when the link runs out); null to read {@code url} when that suits
     */
    AutoSub(Context c, AiSubtitle.View ui, String target, String url, AudioAhead.Link link, Map<String, String> headers,
            String key, String movieKey, String title, long startMs, boolean allowAhead) {
        this(c, ui, target, url, link, headers, key, movieKey, title, startMs, allowAhead, null, false);
    }

    /**
     * "Tạo phụ đề cả phim" ({@link WholeSub}): hears a film on the phone from end to end with nobody watching, as
     * spoken or with the Vietnamese model. Its lines are the ones the players show for this film.
     */
    static AutoSub whole(Context c, AiSubtitle.View ui, String target, String url, String key, String movieKey, String title) {
        return new AutoSub(c, ui, target, url, null, null, key, movieKey, title, 0, true, null, true);
    }

    /**
     * Translates the film's own subtitle lines ({@code subs}: from a subtitle file, or taken out of the video file):
     * nothing is heard, the lines are all there from the start, so they go in full batches.
     *
     * @param target {@link #SUB_VI} or {@link #SUB_EN}
     * @param url    the video (only to put the finished .srt beside a file on the phone)
     * @param key    the film and which of its subtitles, for the saved translations
     */
    AutoSub(Context c, AiSubtitle.View ui, String target, List<SubFile.Cue> subs, String url, String key,
            String movieKey, String title, long startMs) {
        this(c, ui, target, url, null, null, key, movieKey, title, startMs, false, subs, false);
    }

    private AutoSub(Context c, AiSubtitle.View ui, String target, String url, AudioAhead.Link link,
                    Map<String, String> headers, String key, String movieKey, String title, long startMs,
                    boolean allowAhead, List<SubFile.Cue> subs, boolean whole) {
        this.ctx = c.getApplicationContext();
        this.cues = subs != null;
        this.whole = whole;
        if (!whole && !cues) HEARING.incrementAndGet();
        this.link = link;
        this.ui = ui;
        this.lang = TO_VI.equals(target) || SUB_VI.equals(target) ? "vi"
                : TO_EN.equals(target) || SUB_EN.equals(target) ? "en" : "";
        this.viet = VIET.equals(target);
        this.localTr = !lang.isEmpty() && LocalMt.chosen(c);
        this.batchSize = localTr ? LOCAL_BATCH : BATCH;
        this.url = url;
        this.headers = headers;
        this.movieKey = movieKey;
        this.nameKey = NameList.key(movieKey, url);
        this.title = title;
        this.subsTag = subs == null ? "" : SubFile.tag(subs);
        this.posMs = Math.max(0, startMs);
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        this.lead = whole ? Long.MAX_VALUE : link != null || u.startsWith("http") ? SERVER_LEAD_MS : Long.MAX_VALUE;
        String k = filmKey(url, key);
        // Sơn asked for this film to be heard again by Parakeet ("Nghe lại bằng Parakeet"): its own lines and .srt,
        // so what SenseVoice heard (and its .srt) stays to compare with
        // never for a film SenseVoice heard as Chinese, Japanese or Korean: Parakeet would get it all wrong
        // Sơn chose one model to hear every film (Cài đặt › Phụ đề AI): Qwen3-ASR or Cohere Nano, kept apart
        String pk = cues ? "" : picked(ctx);
        this.pick = viet && "haas".equals(pk) ? "" : pk;      // it hears Japanese only
        this.tinyPick = "tiny".equals(pick);
        this.one = !pick.isEmpty() && !tinyPick;
        this.forcedPara = !cues && !viet && !one && !tinyPick && paraFilm(ctx, k) && ModelPack.PARAKEET.ready(ctx) && asianFilm(ctx, k) == null;
        // what each speech model heard is kept apart (SenseVoice keeps the old name, so its saved lines stay; "tiny2":
        // what TinyASR heard before it listened in pieces, 30/12/2026, had holes and is heard again)
        this.cacheFile = new File(AppDirs.keep(ctx, "autosub"),
                sha1(cues ? "subs:" + k : one ? pick + ("haas".equals(pick) ? ModelPack.HAAS.version(ctx) : "") + ":" + k : tinyPick ? (viet ? "tiny-vi:" : "tiny2:") + k : viet ? "vi-zipformer:" + k : forcedPara ? "parakeet:" + k : k) + ".json");
        this.ahead = cues || allowAhead && (link != null || AudioAhead.suits(url) || AudioAhead.webAhead(ctx, url));
        if (!ahead && !cues && u.startsWith("http")) {
            // say why a web film is only heard while it plays (shown in the AI menu's status)
            liveWhy = !Prefs.aiWebAhead(ctx) ? "đã tắt Nghe trước phim web"
                    : !allowAhead ? "đọc trước đã hỏng lần trước"
                    : u.contains(".m3u8") && !Ffmpeg.available(ctx) ? "bản này thiếu ffmpeg" : "link này không đọc trước được";
        }
        load();
        if (whole) srtSaved = false;        // asked for: written again also when the file was made before (and maybe deleted)
        if ("haas".equals(pick)) heardLang = "ja";
        long from = posMs;
        if (forcedPara) {
            // the language SenseVoice settled on for this film, if Parakeet hears it; else English
            if (!PK_LANGS.contains(heardLang)) {
                String hl = svHeardLang(new File(AppDirs.keep(ctx, "autosub"), sha1(k) + ".json"));
                heardLang = PK_LANGS.contains(hl) ? hl : "en";
            }
            cacheAsr = "parakeet";
            // nothing heard by Parakeet yet: from the start of the film, so the whole film gets its own .srt
            synchronized (this) { if (lines.isEmpty() && done.isEmpty()) from = 0; dirty = true; }
        }
        final long readFrom = from;
        if (cues) takeCues(subs);
        if (localTr) {
            trOn = ModelPack.HYMT.ready(ctx);
            if (!trOn) trNote = "chưa tải Hy-MT3, hiện tiếng gốc";
        } else {
            trOn = !lang.isEmpty() && cloudReady(ctx);
            if (!lang.isEmpty() && !Gemini.hasKey(ctx) && !Groq.hasKey(ctx)) trNote = "chưa có khoá Gemini hay Groq, hiện tiếng gốc";
            else if (!lang.isEmpty() && !trOn) trNote = "hết lượt Gemini" + (Groq.hasKey(ctx) ? " và Groq" : "") + " hôm nay, hiện tiếng gốc";
        }
        if (!cues) {
            asrThread = new Thread(this::asrLoop, "autosub-asr");
            asrThread.start();
        }
        if (trOn) {
            trThread = new Thread(this::trLoop, "autosub-translate");
            trThread.start();
        }
        // started a moment later, so the player can say first which audio track it plays (preferAudio)
        if (ahead && !cues) main.post(() -> { if (!closed && ahead && reader == null) startReader(readFrom); });
        main.post(tick);
    }

    /**
     * The film's own subtitle lines become this film's lines. Translations kept from last time stay when the
     * lines are the same (same times and text); the whole film counts as heard.
     */
    private synchronized void takeCues(List<SubFile.Cue> subs) {
        java.util.HashMap<String, Line> kept = new java.util.HashMap<>();
        for (Line l : lines) kept.put(l.start + "|" + l.text, l);
        lines.clear();
        done.clear();
        long last = 0;
        for (SubFile.Cue q : subs) {
            String t = q.text.trim();
            if (t.isEmpty()) continue;
            Line old = kept.get(q.start + "|" + t);
            Line l = old != null ? old : new Line();
            l.start = q.start;
            l.end = Math.max(q.end, q.start + 300);
            l.text = t;
            l.added = 0;
            l.shownAt = -1;
            lines.add(l);
            last = Math.max(last, l.end);
        }
        lines.sort((a, b) -> Long.compare(a.start, b.start));
        done.add(new long[]{0, last});
        readerEnded = true;
        heardAll = true;
        dirty = true;
    }

    private volatile String audioLang = "";
    private volatile int audioIndex = -1;

    /**
     * The audio track the player plays (its language, and its place among the film's audio tracks, -1 unknown),
     * so reading ahead hears the same one and not just the first. Call right after making this.
     */
    void preferAudio(String language, int index) {
        audioLang = language == null ? "" : language;
        audioIndex = index;
    }

    /** What to do when reading ahead fails (VLC must reopen the film with its sound copy). */
    void setOnLive(Runnable r) { onLive = r; }

    boolean isAhead() { return ahead; }

    /** Turns on reading the sound from the player only, for streams (the caller asked). */
    static boolean readsAhead(Context c, String url) { return AudioAhead.suits(url) || AudioAhead.webAhead(c, url); }

    // ------------------------------------------------------------------ SubEngine

    @Override public TeeAudioProcessor.AudioBufferSink audioSink() { return sink; }

    @Override public void feed(short[] pcm, int n, long positionMs) {
        if (closed || ahead) return;
        if (isDone(positionMs)) return;
        queue.offer(new Chunk(pcm.clone(), n, positionMs, false));
    }

    @Override public void setPosition(long ms) { posMs = ms; }

    @Override public void pause() { }

    @Override public void resume() { }

    @Override public void seeked(long ms) {
        posMs = ms;
        waitArmed = true;   // a jump into a part not heard yet: wait for its lines again
        if (waiting) waitAt = ms;   // the player moved while held (resume point, a jump): not Sơn pressing play
        synchronized (this) { needBase = true; lagSince = 0; }
        if (!ahead || closed || cues) return;
        // the reader goes on if it is already reading the right part
        boolean covered = isDone(ms) && readerAt >= ms;
        boolean readingIt = ms >= readerStart && ms <= readerAt + 5000;
        if (!covered && !readingIt) startReader(ms);
    }

    @Override public void close() {
        if (closed) return;
        releaseWait(false);
        if (card != null) card.remove();
        closed = true;
        if (!whole && !cues) HEARING.decrementAndGet();
        main.removeCallbacksAndMessages(null);
        if (reader != null) reader.stop();
        queue.clear();
        queue.offer(EOS);
        if (asrThread != null) asrThread.interrupt();
        if (trThread != null) trThread.interrupt();
        if (localTr) LocalMt.stop();
        new Thread(this::save, "autosub-save").start();
        ui.show("");
    }

    @Override public String statusText() {
        StringBuilder sb = new StringBuilder();
        int n, tr = 0;
        long heard = 0;
        synchronized (this) {
            n = lines.size();
            for (Line l : lines) if (!lang.isEmpty() && l.tr(lang) != null) tr++;
            for (long[] r : done) heard += r[1] - r[0];
            if (curRange != null) heard += curRange[1] - curRange[0];
        }
        if (loadError != null) return "Lỗi: " + loadError;
        if (waiting) sb.append("Đang chờ phụ đề · có sẵn ").append(readyNow / 1000).append(" giây / cần ")
                .append(needNow / 1000).append(" giây\n");
        if (cues) sb.append("Dịch phụ đề có sẵn · ").append(n).append(" câu");
        else sb.append(viet ? "Tiếng Việt" + (alt != null ? " bằng " + engineName() : "") + " · " : "auto".equals(heardLang) ? "" : "Nghe " + langName(heardLang)
                        + (para || alt != null ? " bằng " + engineName() : "") + " · ")
                .append(ahead ? "Đọc trước" : liveWhy != null ? "Nghe khi phát (" + liveWhy + ")" : "Nghe khi phát").append(" · đã nghe ")
                .append(clock(heard)).append(" · ").append(n).append(" câu");
        if (!lang.isEmpty()) {
            sb.append(" · dịch ").append(tr).append("/").append(n);
            if (!trNote.isEmpty()) sb.append(" (").append(trNote).append(")");
            if (localTr) sb.append("\nDịch trên máy bằng Hy-MT3 · ").append(LocalMt.speedText())
                    .append(" · dịch trước tối đa ").append(LOCAL_AHEAD_MS / 60_000).append(" phút");
            else {
                if (onGroq) sb.append("\nĐang dịch bằng Groq · ").append(Groq.model(ctx))
                        .append(LocalMt.groqChosen(ctx) ? "" : " (Gemini hết lượt hoặc không dùng được)");
                if (Gemini.hasKey(ctx)) sb.append("\nGemini hôm nay: ").append(Gemini.usedToday(ctx)).append("/").append(Gemini.perDayTotal(ctx)).append(" lần · ").append(Gemini.model(ctx));
                if (Groq.hasKey(ctx)) sb.append(Gemini.hasKey(ctx) ? " · " : "\n").append("Groq hôm nay: ").append(Groq.usedToday(ctx)).append(" lần")
                        .append(Groq.outToday(ctx) ? " (hết lượt)" : "");
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ reading ahead

    private synchronized void startReader(long fromMs) {
        if (reader != null) reader.stop();
        queue.clear();
        readerStart = fromMs;
        readerAt = fromMs;
        readerEnded = false;
        heardAll = false;
        AudioAhead.Out out = new AudioAhead.Out() {
            @Override public long chunk(short[] pcm, int n, long pos) {
                if (closed) return AudioAhead.STOP;
                readerAt = pos;
                long skip = doneEnd(pos);
                if (skip > pos + 1000) return skip;
                // don't run too far ahead on the local server
                // (files: no limit; posMs + Long.MAX_VALUE would overflow and stop the reader for good)
                while (!closed && lead != Long.MAX_VALUE && pos - posMs > lead) {
                    try { Thread.sleep(300); } catch (InterruptedException e) { return AudioAhead.STOP; }
                }
                try {
                    while (!closed && !queue.offer(new Chunk(pcm, n, pos, false), 300, TimeUnit.MILLISECONDS)) { }
                } catch (InterruptedException e) {
                    return AudioAhead.STOP;
                }
                return closed ? AudioAhead.STOP : AudioAhead.GO;
            }

            @Override public void done(boolean end, String error) {
                if (closed) return;
                if (error != null) {
                    main.post(() -> goLive(error));
                    return;
                }
                if (end) {
                    readerEnded = true;
                    // the queue is often full here (reading is faster than hearing): wait for room, or the end is never told
                    try {
                        while (!closed && !queue.offer(EOS, 300, TimeUnit.MILLISECONDS)) { }
                    } catch (InterruptedException ignored) { }   // another reader took over
                }
            }
        };
        AudioAhead a = link != null ? new AudioAhead(ctx, link, headers, fromMs, out)
                : new AudioAhead(ctx, url, headers, fromMs, out);
        a.prefer(audioLang, audioIndex);
        reader = a;
        a.start();
    }

    /** Why this film is heard while it plays instead of ahead (status line), null when there is no reason to give. */
    private volatile String liveWhy;

    /** Reading ahead failed: take the sound from the player from now on. */
    private void goLive(String why) {
        if (closed || !ahead) return;
        ahead = false;
        liveWhy = "không đọc trước được: " + why;
        releaseWait(true);
        if (reader != null) reader.stop();
        queue.clear();
        ui.note("Không đọc trước được tiếng phim (" + why + "), chuyển sang nghe khi phát");
        if (onLive != null) onLive.run();
    }

    // ------------------------------------------------------------------ recognition thread

    private void asrLoop() {
        long lastSave = System.currentTimeMillis();
        try {
            while (!closed) {
                Chunk c = queue.poll(500, TimeUnit.MILLISECONDS);
                if (c == null) continue;
                if (c.eos) {
                    if (closed) break;
                    endOfSound();
                    continue;
                }
                if (!ensureModel()) {
                    queue.clear();
                    continue;
                }
                while (rest && !closed) Thread.sleep(500);
                take(c);
                if (System.currentTimeMillis() - lastSave > 30_000) {
                    lastSave = System.currentTimeMillis();
                    save();
                }
            }
        } catch (InterruptedException ignored) {
        } finally {
            try { if (vad != null) vad.release(); } catch (Throwable ignored) { }
            try { if (rec != null) rec.release(); } catch (Throwable ignored) { }
            try { if (tiny != null) tiny.release(); } catch (Throwable ignored) { }
            try { if (ear != null) ear.release(); } catch (Throwable ignored) { }
            tiny = null;
            ear = null;
            try { if (denoiser != null) denoiser.release(); } catch (Throwable ignored) { }
            vad = null;
            rec = null;
            denoiser = null;
        }
    }

    private boolean ensureModel() {
        if (rec != null || tiny != null || ear != null) return true;
        if (loadError != null) return false;
        CrashLog.mark(ctx, "mở mô hình nghe (" + ("nano".equals(pick) ? "Cohere Nano" : "haas".equals(pick) ? "Haas-ja " + ModelPack.HAAS.version(ctx) : one ? "Qwen3-ASR" : tinyPick ? "TinyASR" : viet ? "Zipformer" : "SenseVoice và mô hình theo tiếng phim") + ")");
        try {
            // TinyASR: the language is known (kept from last time), or its own detector finds it out
            boolean asks = tinyPick && !viet && "auto".equals(heardLang);
            ModelPack m = useTiny(viet ? "vi" : heardLang) ? ModelPack.tinyFor(viet ? "vi" : heardLang)
                    : tinyPick && !viet ? ModelPack.someTiny(ctx) : viet ? ModelPack.VIET : ModelPack.SENSEVOICE;
            ModelPack vadPack = m;
            if (one) {
                if ("haas".equals(pick)) {
                    vadPack = ModelPack.HAAS.file(ctx, "silero_vad.onnx").isFile() ? ModelPack.HAAS : ModelPack.SENSEVOICE;
                    if (!vadPack.file(ctx, "silero_vad.onnx").isFile()) throw new IllegalStateException("cần cập nhật Haas-ja trong Cài đặt › Phụ đề");
                    String tl = iso2(audioLang);
                    if (!tl.isEmpty() && !"ja".equals(tl)) main.post(() -> ui.note("Bản âm thanh ghi " + langName(tl)
                            + ", mà Haas-ja chỉ nghe được tiếng Nhật. Chữ sai thì đổi ở Máy nghe bằng, trong menu AI"));
                } else vadPack = "nano".equals(pick) ? ModelPack.NANO : ModelPack.QWEN3;
                rec = makeAlt(pick, "haas".equals(pick) ? "ja" : null);
                alt = pick;
                if ("nano".equals(pick) && !viet && "auto".equals(heardLang)) {
                    // the audio track says the language: Nano is surer when told, most of all on short lines
                    String tl = iso2(audioLang);
                    if (NANO_LANGS.contains(tl)) {
                        heardLang = tl;
                        synchronized (this) { dirty = true; }
                    }
                }
            } else if (m == null || !m.ready(ctx)) throw new IllegalStateException("chưa tải mô hình nhận giọng " + (m == null ? "TinyASR" : m.title));
            if (!viet && !one) {
                // the audio track says a European language SenseVoice doesn't know (French, German…): that is the
                // film's language, and Parakeet hears it when it is there
                String tl = iso2(audioLang);
                if ("auto".equals(heardLang) && PK_LANGS.contains(tl) && !SV_LANGS.contains(tl)
                        && (ModelPack.PARAKEET.ready(ctx) || useTiny(tl))) {
                    heardLang = tl;
                    asks = false;
                    synchronized (this) { dirty = true; }
                }
            }
            if (one) {
                // the chosen model is already there
            } else if (asks) {
                ear = new TinyAsr.Ear(m.file(ctx, "lid.bin").getAbsolutePath());
                votes = new FilmLang();
            } else if (useTiny(viet ? "vi" : heardLang)) {
                tiny = makeTiny(viet ? "vi" : heardLang);
                alt = "tiny";
                if (!viet && !"tiny".equals(cacheAsr)) redoAhead("tiny");
            } else if (viet && !ahead && ModelPack.MOON_VI.ready(ctx)) {
                rec = makeAlt("moonshine", "vi");
                alt = "moonshine";
            } else if (!viet && usePara(heardLang)) {
                rec = makeRec(ModelPack.PARAKEET, heardLang);
                para = true;
                // this film was heard ahead by SenseVoice last time: hear what is still to come again
                if (!"parakeet".equals(cacheAsr)) redoAhead("parakeet");
            } else if (useHaas(heardLang)) {
                rec = makeAlt("haas", "ja");
                alt = "haas";
                if (!"haas".equals(cacheAsr)) redoAhead("haas");
            } else if (useMoon(heardLang)) {
                rec = makeAlt("moonshine", heardLang);
                alt = "moonshine";
            } else if (tinyPick && !viet) {
                openFor(heardLang);         // a language TinyASR has no model for: whichever other one is there
            } else {
                rec = makeRec(m, SV_LANGS.contains(heardLang) ? heardLang : "auto");
            }

            if (Prefs.aiDenoise(ctx) && ModelPack.DENOISE.ready(ctx)) {
                try {
                    com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserDpdfNetModelConfig dc =
                            new com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserDpdfNetModelConfig();
                    dc.setModel(ModelPack.DENOISE.file(ctx, "dpdfnet2.onnx").getAbsolutePath());
                    com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserModelConfig dm =
                            new com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserModelConfig();
                    dm.setDpdfnet(dc);
                    dm.setNumThreads(1);
                    dm.setProvider("cpu");
                    com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserConfig dcfg = new com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserConfig();
                    dcfg.setModel(dm);
                    denoiser = new com.k2fsa.sherpa.onnx.OfflineSpeechDenoiser(null, dcfg);
                } catch (Throwable e) {
                    denoiser = null;   // hear the lines as they are
                }
            }

            vadPath = vadPack.file(ctx, "silero_vad.onnx").getAbsolutePath();
            vad = makeVad(shortLines());
            return true;
        } catch (Throwable e) {
            loadError = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            final String m = loadError;
            main.post(() -> ui.note("Không mở được mô hình nhận giọng: " + m));
            return false;
        } finally {
            CrashLog.done(ctx);
        }
    }

    /**
     * The speech model: the Vietnamese Zipformer, Parakeet (NVIDIA's TDT transducer, {@code nemo_transducer}),
     * or SenseVoice, which listens for {@code language} ("auto": guesses each line).
     */
    private OfflineRecognizer makeRec(ModelPack m, String language) {
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        OfflineModelConfig mc = new OfflineModelConfig();
        if (m == ModelPack.VIET) {
            OfflineTransducerModelConfig tc = new OfflineTransducerModelConfig();
            tc.setEncoder(m.file(ctx, "encoder.int8.onnx").getAbsolutePath());
            tc.setDecoder(m.file(ctx, "decoder.onnx").getAbsolutePath());
            tc.setJoiner(m.file(ctx, "joiner.int8.onnx").getAbsolutePath());
            mc.setTransducer(tc);
            mc.setModelType("transducer");
        } else if (m == ModelPack.PARAKEET) {
            OfflineTransducerModelConfig tc = new OfflineTransducerModelConfig();
            tc.setEncoder(m.file(ctx, "encoder.int8.onnx").getAbsolutePath());
            tc.setDecoder(m.file(ctx, "decoder.int8.onnx").getAbsolutePath());
            tc.setJoiner(m.file(ctx, "joiner.int8.onnx").getAbsolutePath());
            mc.setTransducer(tc);
            mc.setModelType("nemo_transducer");
        } else {
            OfflineSenseVoiceModelConfig sv = new OfflineSenseVoiceModelConfig();
            sv.setModel(m.file(ctx, "model.int8.onnx").getAbsolutePath());
            sv.setLanguage(language);
            sv.setUseInverseTextNormalization(true);
            mc.setSenseVoice(sv);
        }
        mc.setTokens(m.file(ctx, "tokens.txt").getAbsolutePath());
        mc.setNumThreads(threads);
        mc.setDebug(false);
        mc.setProvider("cpu");
        OfflineRecognizerConfig rc = new OfflineRecognizerConfig();
        rc.setModelConfig(mc);
        rc.setDecodingMethod("greedy_search");
        return new OfflineRecognizer(null, rc);
    }

    // ------------------------------------------------------------------ the film's language

    /** Languages SenseVoice can be held to. */
    private static final java.util.Set<String> SV_LANGS = new java.util.HashSet<>(
            java.util.Arrays.asList("zh", "en", "ja", "ko", "yue"));
    /**
     * Languages Parakeet (Ultra, built on NVIDIA's v3) hears (NVIDIA's list): English and 24 other European languages. It cannot tell which
     * one it hears, so the language comes from SenseVoice's vote (English) or from the audio track's label.
     */
    static final java.util.Set<String> PK_LANGS = new java.util.HashSet<>(java.util.Arrays.asList(
            "bg", "hr", "cs", "da", "nl", "en", "et", "fi", "fr", "de", "el", "hu", "it", "lv", "lt", "mt", "pl",
            "pt", "ro", "sk", "sl", "es", "sv", "ru", "uk"));
    /** The film's language: "auto" until the first lines agree (or the audio track says), then kept (and saved). */
    private volatile String heardLang = "auto";
    /** Parakeet hears this film now (instead of SenseVoice). */
    private volatile boolean para;
    /** Which model heard the kept lines ahead last time ("parakeet", or "" for SenseVoice). */
    private String cacheAsr = "";
    /** Sơn chose "Nghe lại bằng Parakeet" for this film: Parakeet only, kept apart from what SenseVoice heard. */
    private final boolean forcedPara;
    /** The model Sơn chose to hear every film ("qwen3", "nano"), "" for the automatic choice; {@link #one}: there is one. */
    private final String pick;
    private final boolean one;
    /** Languages Cohere Nano hears. */
    private static final java.util.Set<String> NANO_LANGS = new java.util.HashSet<>(java.util.Arrays.asList(
            "ar", "de", "el", "en", "es", "fr", "it", "ja", "ko", "nl", "pl", "pt", "vi", "zh"));
    /**
     * A model added 20/12/2026 hears the film now: "qwen3", "nano", "haas" (Japanese, once the film is known to be Japanese)
     * or "moonshine" (Japanese, Korean, Chinese, Vietnamese while playing); null: SenseVoice, Parakeet or Zipformer.
     */
    private volatile String alt;
    /** DPDFNet, when downloaded and on: cleans each line (noise, music) before it is heard. */
    private com.k2fsa.sherpa.onnx.OfflineSpeechDenoiser denoiser;

    /** Sơn chose TinyASR: it hears the languages it has a downloaded model for. */
    private final boolean tinyPick;
    /** TinyASR hearing now (then {@link #rec} is null). */
    private TinyAsr tiny;

    /** Finds out the film's language for TinyASR; until it is known the lines wait in {@link #held}. */
    private TinyAsr.Ear ear;
    private FilmLang votes;
    private static final class Held {
        final float[] pcm; final long start, end; final int said;
        Held(float[] pcm, long start, long end, int said) { this.pcm = pcm; this.start = start; this.end = end; this.said = said; }
    }
    private final List<Held> held = new ArrayList<>();
    /** Lines wait for the language: what counts as heard has no words yet, so nothing is kept now. */
    private volatile boolean undecided;

    /** One more line, or no more to come ({@code now}): once the language is known, the lines that waited are heard. */
    private void settle(boolean now) {
        if (ear == null) return;
        String l = votes.known(now);
        if (l.isEmpty()) {
            if (now || votes.full()) { held.clear(); undecided = false; votes = new FilmLang(); }     // no talk in it at all
            return;
        }
        ear.release();
        ear = null;
        heardLang = l;
        synchronized (this) { dirty = true; }
        try {
            openFor(l);
        } catch (Throwable e) {
            loadError = "Phim nói " + langName(l) + ", " + (e.getMessage() == null ? "chưa mở được bộ nghe" : e.getMessage());
            main.post(() -> { if (!closed) ui.note(loadError); });
        }
        for (Held x : held) {
            if (closed) break;
            hearLine(x.pcm, x.start, x.end, x.said);
        }
        held.clear();
        undecided = false;
    }

    /** The model for a language that is known: TinyASR's, else any other that hears it. */
    private void openFor(String l) {
        if (useTiny(l)) {
            tiny = makeTiny(l);
            alt = cacheAsr = "tiny";
        } else if (usePara(l)) {
            rec = makeRec(ModelPack.PARAKEET, l);
            para = true;
            cacheAsr = "parakeet";
        } else if (useHaas(l)) {
            rec = makeAlt("haas", "ja");
            alt = cacheAsr = "haas";
        } else if (useMoon(l)) {
            rec = makeAlt("moonshine", l);
            alt = "moonshine";
        } else if (SV_LANGS.contains(l) && ModelPack.SENSEVOICE.ready(ctx)) {
            rec = makeRec(ModelPack.SENSEVOICE, l);
        } else {
            ModelPack t = ModelPack.tinyFor(l);
            throw new IllegalStateException(t != null ? "cần tải gói " + t.title + " trong Cài đặt › Phụ đề"
                    : "TinyASR trong app chưa có tiếng này, anh chọn bộ nghe khác");
        }
    }

    private boolean useTiny(String l) {
        ModelPack m = tinyPick ? ModelPack.tinyFor(l) : null;
        return m != null && m.ready(ctx) && TinyAsr.available();
    }

    private TinyAsr makeTiny(String l) {
        ModelPack m = ModelPack.tinyFor(l);
        // the names Sơn fixed for this film, so they are written that way from the start
        StringBuilder names = new StringBuilder();
        for (NameList.Name n : NameList.load(ctx, nameKey)) {
            if (names.length() > 1500) break;
            names.append(n.original).append('\n');
        }
        return new TinyAsr(m.file(ctx, "asr.tzf").getAbsolutePath(), m.file(ctx, "tiny_vad.onnx").getAbsolutePath(), l,
                names.toString(), 2);
    }

    /** Haas-ja is downloaded and the film is Japanese. */
    private boolean useHaas(String l) {
        return !viet && !one && !useTiny(l) && "ja".equals(l) && ModelPack.HAAS.ready(ctx);
    }

    /** A Moonshine model of the film's language is there, and the film is heard while it plays (no time to spare). */
    private boolean useMoon(String l) {
        ModelPack m = ModelPack.moonFor(l);
        return !one && !useTiny(l) && !ahead && !cues && m != null && m.ready(ctx) && !useHaas(l);
    }

    /** The name of the model hearing now, for the status line and the .srt file. */
    private String engineName() {
        return "qwen3".equals(alt) ? "Qwen3-ASR" : "nano".equals(alt) ? "Cohere Nano" : "haas".equals(alt) ? "Haas-ja" : "moonshine".equals(alt) ? "Moonshine"
                : "tiny".equals(alt) ? "TinyASR"
                : para ? "Parakeet" : viet ? "Zipformer" : "SenseVoice";
    }

    /** Qwen3-ASR, Cohere Nano, Haas-ja or a Moonshine model (for {@code language}). */
    private OfflineRecognizer makeAlt(String kind, String language) {
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        OfflineModelConfig mc = new OfflineModelConfig();
        if ("qwen3".equals(kind)) {
            ModelPack m = ModelPack.QWEN3;
            com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig q = new com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig();
            q.setConvFrontend(m.file(ctx, "conv_frontend.onnx").getAbsolutePath());
            q.setEncoder(m.file(ctx, "encoder.int8.onnx").getAbsolutePath());
            q.setDecoder(m.file(ctx, "decoder.int8.onnx").getAbsolutePath());
            q.setTokenizer(m.file(ctx, "tokenizer").getAbsolutePath());
            mc.setQwen3Asr(q);
            mc.setTokens("");
        } else if ("nano".equals(kind)) {
            ModelPack m = ModelPack.NANO;
            com.k2fsa.sherpa.onnx.OfflineCohereTranscribeModelConfig q = new com.k2fsa.sherpa.onnx.OfflineCohereTranscribeModelConfig();
            q.setEncoder(m.file(ctx, "encoder.int8.onnx").getAbsolutePath());
            q.setDecoder(m.file(ctx, "decoder.int8.onnx").getAbsolutePath());
            q.setLanguage("en");      // the real language is set on each line, see hearNano
            mc.setCohereTranscribe(q);
            mc.setTokens(m.file(ctx, "tokens.txt").getAbsolutePath());
        } else if ("haas".equals(kind)) {
            haasLong = haasNew();
            ModelPack m = ModelPack.HAAS;
            OfflineTransducerModelConfig tc = new OfflineTransducerModelConfig();
            tc.setEncoder(m.file(ctx, haasNew() ? "encoder.int4.onnx" : "encoder.int8.onnx").getAbsolutePath());
            tc.setDecoder(m.file(ctx, "decoder.int8.onnx").getAbsolutePath());
            tc.setJoiner(m.file(ctx, "joiner.int8.onnx").getAbsolutePath());
            mc.setTransducer(tc);
            mc.setModelType("nemo_transducer");
            mc.setTokens(m.file(ctx, "tokens.txt").getAbsolutePath());
        } else {
            ModelPack m = ModelPack.moonFor(language);
            if (m == null) throw new IllegalStateException("không có Moonshine cho " + language);
            com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig mo = new com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig();
            mo.setEncoder(m.file(ctx, "encoder_model.ort").getAbsolutePath());
            mo.setMergedDecoder(m.file(ctx, "decoder_model_merged.ort").getAbsolutePath());
            mc.setMoonshine(mo);
            mc.setTokens(m.file(ctx, "tokens.txt").getAbsolutePath());
        }
        mc.setNumThreads(threads);
        mc.setDebug(false);
        mc.setProvider("cpu");
        OfflineRecognizerConfig rc = new OfflineRecognizerConfig();
        rc.setModelConfig(mc);
        rc.setDecodingMethod("greedy_search");
        return new OfflineRecognizer(null, rc);
    }

    /** Haas-ja or Moonshine takes over once the film's language is known (as Parakeet does for English). */
    private void toAlt(String kind, String l) {
        OfflineRecognizer held = makeAlt(kind, l);
        OfflineRecognizer old = rec;
        rec = held;
        alt = kind;
        para = false;
        try { if (old != null) old.release(); } catch (Throwable ignored) { }
        if ("haas".equals(kind)) redoAhead("haas");
    }

    /** Haas-ja v1.5 or later is there: a 4-bit encoder, and as good with long lines as with short ones. */
    private boolean haasNew() { return ModelPack.HAAS.file(ctx, "encoder.int4.onnx").isFile(); }

    private String vadPath;
    /** The voice detector in use cuts for Japanese. */
    private boolean vadShort;
    /** {@link #haasNew} for the Haas-ja that hears now. */
    private boolean haasLong;

    /**
     * Japanese talk runs on without a pause: past 4 s the detector takes a much shorter one, so a line ends where
     * the speaker does. Measured 28/12 on 5 recordings: longest line 12.1 -> 6.8 s, Haas-ja just as right; 3 s hurt.
     * Not for TinyASR and Cohere Nano, which hear better with more around the words (30/12, talk without pauses, wrong
     * characters at 4 s -> 15 s: TinyASR 9.1 -> 6.1 %, Nano 8.7 -> 7.2 %; Haas-ja v1.0 the other way, 5.3 -> 8.2 %,
     * v1.5 the same at both and better in talk between people). Heard while it plays, a line that long would come too late: short for every model then.
     */
    private boolean shortLines() {
        return !viet && "ja".equals(heardLang) && !(ahead && (tiny != null || "nano".equals(alt) || "haas".equals(alt) && haasLong));
    }

    private Vad makeVad(boolean ja) {
        SileroVadModelConfig sc = new SileroVadModelConfig();
        sc.setModel(vadPath);
        // films: talk over music is quieter to the detector, and a short "Yes." or a long sentence is still a line
        sc.setThreshold(0.4f);
        sc.setMinSilenceDuration(0.5f);
        sc.setMinSpeechDuration(0.2f);
        sc.setWindowSize(512);
        sc.setMaxSpeechDuration(ja ? 4f : 15f);
        VadModelConfig vc = new VadModelConfig();
        vc.setSileroVadModelConfig(sc);
        vc.setSampleRate(RATE);
        vc.setNumThreads(1);
        vc.setProvider("cpu");
        Vad v = new Vad(null, vc);
        vadShort = ja;
        return v;
    }

    /** The film's language came to be known: the detector for it, taken up between two lines. */
    private void fitVad() {
        if (vad == null || shortLines() == vadShort || vadBase >= 0 && vad.isSpeechDetected()) return;
        if (vadBase >= 0) {
            finishSegments(true);
            endRange();
        }
        if (shortLines() == vadShort) return;
        Vad old = vad;
        vad = makeVad(shortLines());
        try { old.release(); } catch (Throwable ignored) { }
    }

    /** A line through DPDFNet; the line as it was when that fails. */
    private float[] clean(float[] x) {
        try {
            com.k2fsa.sherpa.onnx.DenoisedAudio d = denoiser.run(x, RATE);
            float[] y = d.getSamples();
            return y != null && y.length > 0 && d.getSampleRate() == RATE ? y : x;
        } catch (Throwable e) {
            return x;
        }
    }

    /** Parakeet is downloaded and the film's language is one it hears. */
    private boolean usePara(String l) {
        return !viet && !useTiny(l) && PK_LANGS.contains(l) && ModelPack.PARAKEET.ready(ctx);
    }

    /**
     * A two-letter language code (en, fr, vi…) from a track's label: a code ("fre", "fra", "fr-FR") or a name
     * ("French", "Tiếng Pháp", "Track 2 - [English]"). "" when it says none of the languages the models know.
     */
    static String iso2(String tag) {
        if (tag == null) return "";
        String t = tag.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        if (t.isEmpty() || t.equals("und")) return "";
        java.util.Set<String> all = new java.util.LinkedHashSet<>(PK_LANGS);
        all.addAll(SV_LANGS);
        all.add("vi");
        if (t.matches("[a-z]{2,3}(-.*)?")) {
            String b = t.contains("-") ? t.substring(0, t.indexOf('-')) : t;
            switch (b) {   // the "bibliographic" codes some files use
                case "fre": b = "fra"; break;
                case "ger": b = "deu"; break;
                case "dut": b = "nld"; break;
                case "gre": b = "ell"; break;
                case "cze": b = "ces"; break;
                case "rum": b = "ron"; break;
                case "slo": b = "slk"; break;
                case "chi": b = "zho"; break;
                case "vie": b = "vie"; break;
                default: break;
            }
            if (b.length() == 2) return all.contains(b) ? b : "";
            for (String c : all) {
                try {
                    if (Locale.forLanguageTag(c).getISO3Language().equals(b)) return c;
                } catch (Exception ignored) { }
            }
            if (b.equals("cmn")) return "zh";
            return "";
        }
        // a name: English or Vietnamese
        for (String c : all) {
            Locale l = Locale.forLanguageTag(c);
            String en = l.getDisplayLanguage(Locale.ENGLISH).toLowerCase(Locale.ROOT);
            String vi = l.getDisplayLanguage(Locale.forLanguageTag("vi")).toLowerCase(Locale.ROOT);
            if (!en.isEmpty() && java.util.regex.Pattern.compile("\\b" + java.util.regex.Pattern.quote(en) + "\\b")
                    .matcher(t).find()) return c;
            if (!vi.isEmpty() && !vi.equals(c) && t.contains(vi)) return c;
        }
        return "";
    }

    /** Parakeet takes over: the model is swapped, and lines SenseVoice heard ahead of the picture are heard again. */
    private void toPara(String l) {
        OfflineRecognizer held = makeRec(ModelPack.PARAKEET, l);
        OfflineRecognizer old = rec;
        rec = held;
        para = true;
        alt = null;
        try { if (old != null) old.release(); } catch (Throwable ignored) { }
        redoAhead("parakeet");
    }

    /**
     * When reading ahead: drops what SenseVoice heard from the picture on, and reads again from there, so
     * Parakeet hears it. Lines already shown stay as they are.
     */
    private void redoAhead(String asr) {
        cacheAsr = asr;
        // the .srt saved before was SenseVoice's: Parakeet's gets its own when the film is heard through again
        synchronized (this) { srtSaved = false; }
        if (!ahead || cues) { synchronized (this) { dirty = true; } return; }
        final long from = posMs;
        synchronized (this) {
            lines.removeIf(l -> l.start >= from);
            List<long[]> keep = new ArrayList<>();
            for (long[] d : done) {
                if (d[0] >= from) continue;
                keep.add(new long[]{d[0], Math.min(d[1], from)});
            }
            done.clear();
            done.addAll(keep);
            curRange = null;
            dirty = true;
        }
        main.post(() -> { if (!closed && ahead) startReader(from); });
    }
    private final java.util.HashMap<String, Integer> langVotes = new java.util.HashMap<>();
    private int langVoteN;
    /** Lines it takes to settle the language, and the share one language needs. */
    private static final int LANG_VOTES = 12, LANG_GIVE_UP = 40;

    /**
     * Guessing the language line by line, short lines are often taken for another (English heard as Japanese:
     * nonsense). Once the first longer lines mostly agree, SenseVoice is held to that language for the film.
     */
    private void voteLang(String spoken, int samples, String text) {
        if (viet || one || alt != null || !"auto".equals(heardLang) || langVoteN >= LANG_GIVE_UP) return;
        if (samples < RATE || text == null || text.trim().length() < 2) return;
        String l = spoken == null ? "" : spoken.replaceAll("[<|>]", "").trim();
        if (!SV_LANGS.contains(l) || !HeardText.sure(text, l)) return;
        langVotes.merge(l, 1, Integer::sum);
        langVoteN++;
        if (langVoteN < LANG_VOTES) return;
        String top = null;
        int best = 0;
        for (java.util.Map.Entry<String, Integer> e : langVotes.entrySet())
            if (e.getValue() > best) { best = e.getValue(); top = e.getKey(); }
        if (top != null && best * 4 >= langVoteN * 3) {
            // words made of music before the language was known: gone now that it is
            final String is = top;
            synchronized (this) { if (lines.removeIf(x -> HeardText.noise(x.text, is))) dirty = true; }
        }
        if (top == null || best * 4 < langVoteN * 3) return;    // under 3 in 4: keep guessing (or give up at 40)
        if (useHaas(top) || useMoon(top)) {
            try {
                heardLang = top;
                toAlt(useHaas(top) ? "haas" : "moonshine", top);
                synchronized (this) { dirty = true; }
                return;
            } catch (Throwable e) {
                alt = null;   // couldn't open it: SenseVoice is held to the language below
            }
        }
        if (usePara(top)) {
            try {
                heardLang = top;
                toPara(top);
                synchronized (this) { dirty = true; }
                return;
            } catch (Throwable e) {
                para = false;   // couldn't open Parakeet: SenseVoice is held to the language below
            }
        }
        try {
            OfflineRecognizer held = makeRec(ModelPack.SENSEVOICE, top);
            OfflineRecognizer old = rec;
            rec = held;
            heardLang = top;
            synchronized (this) { dirty = true; }
            try { if (old != null) old.release(); } catch (Throwable ignored) { }
        } catch (Throwable ignored) {
            langVoteN = LANG_GIVE_UP;   // couldn't open it again: keep guessing
        }
    }

    static String langName(String l) {
        if (l == null) l = "";
        switch (l) {
            case "zh": return "tiếng Trung";
            case "en": return "tiếng Anh";
            case "ja": return "tiếng Nhật";
            case "ko": return "tiếng Hàn";
            case "yue": return "tiếng Quảng Đông";
            default:
                String n = Locale.forLanguageTag(l).getDisplayLanguage(Locale.forLanguageTag("vi"));
                return n == null || n.isEmpty() || n.equals(l) ? l : n.startsWith("Tiếng ") ? "t" + n.substring(1) : n;
        }
    }

    private void take(Chunk c) {
        fitVad();
        if (expectMs >= 0 && Math.abs(c.pos - expectMs) > 400) {
            // a jump: finish what was heard before it and start counting again here
            finishSegments(true);
            endRange();
        }
        if (vadBase < 0) {
            vadBase = c.pos;
            winLen = 0;
            fed = 0;
            sureMs = c.pos;
            synchronized (this) { curRange = new long[]{c.pos, c.pos}; }
        }
        for (int i = 0; i < c.n; i++) {
            win[winLen++] = c.pcm[i] / 32768f;
            if (winLen == win.length) {
                for (float v : win) ring[(int) (fed++ % ring.length)] = v;
                vad.acceptWaveform(win.clone());
                winLen = 0;
                drain();
            }
        }
        expectMs = c.pos + c.n * 1000L / RATE;
        synchronized (this) { if (curRange != null) curRange[1] = expectMs; }
        // the detector tells of a voice a moment (under 0.3 s) after it began, and of its end after 0.5 s of silence
        if (!closed && !vad.isSpeechDetected()) sureMs = Math.max(sureMs, vadBase + fed * 1000L / RATE - 400);
    }

    private void endOfSound() {
        if (rec == null && tiny == null && ear == null) {
            // nothing was left to hear: the .srt may still be missing
            if (whole) { if (loadError == null) wholeEnd(); return; }
            if (loadError == null && readerEnded) { heardAll = true; maybeSrt(); }
            return;
        }
        finishSegments(true);
        settle(true);
        endRange();
        if (whole) { wholeEnd(); return; }
        heardAll = readerEnded;
        maybeSrt();
        // reading started part-way into a file: go back and hear the part before, so the whole film gets done
        if (ahead && readerEnded && !closed && lead == Long.MAX_VALUE) {
            long hole = firstHole(reader == null ? 0 : reader.durationMs);
            if (hole >= 0 && hole != lastHole) {
                lastHole = hole;
                startReader(hole);
            }
        }
    }

    private long lastHole = -1;

    /** Start of the first part of the film not heard yet, or -1. */
    private synchronized long firstHole(long duration) {
        long at = 0;
        for (long[] d : done) {
            if (d[0] > at + 2000) return at;
            at = Math.max(at, d[1]);
        }
        return duration > 0 && at < duration - 3000 ? at : -1;
    }

    /** Flushes the voice detector (at a jump or the end) and writes down what it still holds. */
    private void finishSegments(boolean flush) {
        if (vad == null) return;
        if (flush) {
            vad.flush();
            drain();
            vad.reset();
        }
        vadBase = -1;
        expectMs = -1;
        winLen = 0;
        fed = 0;
    }

    private synchronized void endRange() {
        if (curRange != null && curRange[1] - curRange[0] > 1000) addDone(curRange);
        curRange = null;
        dirty = true;
    }

    private void drain() {
        while (!vad.empty()) {
            SpeechSegment s = vad.front();
            vad.pop();
            float[] smp = s.getSamples();
            if (smp == null || smp.length < RATE / 5) continue;
            long st = vadBase + s.getStart() * 1000L / RATE;
            long en = st + smp.length * 1000L / RATE;
            float[] heard = padded(s.getStart(), smp);
            if (denoiser != null) heard = clean(heard);
            if (ear != null) {
                // the language is not known yet: the line waits, and helps to tell when it is long enough
                undecided = true;
                held.add(new Held(heard, st, en, smp.length));
                if (smp.length >= RATE * 3 / 2 || held.size() > 8) ear.hear(heard, votes);     // a film of short lines: those too
                settle(held.size() >= 30);
                continue;
            }
            hearLine(heard, st, en, smp.length);
            if (!closed) sureMs = Math.max(sureMs, en);
        }
    }

    /** Where the voice is in the line heard now: tells when each part of it is said. */
    private LineCut.Voice voice;

    /** One line of sound becomes words. {@code said}: its length without the sound around it. */
    private void hearLine(float[] heard, long st, long en, int said) {
        if (para || "haas".equals(alt)) heard = louder(heard);
        voice = LineCut.voice(heard, Math.min(PAD, Math.max(0, heard.length - said)), said);
        if (tiny != null) {
            if (viet || !"ja".equals(heardLang)) addLines(tiny.hear(heard), viet ? "vi" : heardLang, st, en);
            else hearTalk(heard, st, en, said);
            return;
        }
        if (rec == null) return;
        if ("nano".equals(alt)) {
            String t = hearNano(heard);
            String g = viet ? "vi" : scriptLang(t);
            voteNano(g, said);
            addLines(t, !g.isEmpty() ? g : "auto".equals(heardLang) ? "" : heardLang, st, en);
            return;
        }
        OfflineStream os = rec.createStream();
        try {
            os.acceptWaveform(heard, RATE);
            rec.decode(os);
            OfflineRecognizerResult r = rec.getResult(os);
            if ("qwen3".equals(alt)) {
                String l = iso2(r.getLang() == null ? "" : r.getLang().replaceAll("[<|>]", ""));
                if (l.isEmpty()) l = viet ? "vi" : "auto".equals(heardLang) ? "" : heardLang;
                if (!l.isEmpty() && !viet && "auto".equals(heardLang)) heardLang = l;
                addLines(r.getText(), l, st, en);
            } else if (alt != null) addLines(r.getText(), viet ? "vi" : heardLang, st, en);
            else if (viet) addLines(vietCase(r.getText()), "vi", st, en);
            else if (para) addLines(r.getText(), heardLang, st, en);
            else {
                addLines(r.getText(), r.getLang(), st, en);
                voteLang(r.getLang(), said, r.getText());
            }
        } finally {
            os.release();
        }
    }

    /** A Japanese line by TinyASR: whole, and in short pieces when it drops words ({@link TalkCut}). */
    private void hearTalk(float[] heard, long st, long en, int said) {
        String whole = tiny.hear(heard);
        int[] at = TalkCut.cuts(heard);
        if (at.length > 2 && !closed) {
            List<TalkCut.Part> parts = new ArrayList<>();
            for (int i = 0; i + 1 < at.length; i++) {
                String t = tiny.hear(java.util.Arrays.copyOfRange(heard, at[i], at[i + 1]));
                if (t != null && !t.isEmpty()) parts.add(new TalkCut.Part(at[i], at[i + 1], t));
            }
            if (TalkCut.better(whole == null ? "" : whole, parts)) {
                voice = null;       // each piece has its own time
                long zero = st - Math.min(PAD, Math.max(0, heard.length - said)) * 1000L / RATE;    // the sound around the line
                for (TalkCut.Part p : TalkCut.lines(parts)) {
                    long a = Math.max(st, zero + p.from * 1000L / RATE), b = Math.min(en, zero + p.to * 1000L / RATE);
                    if (b > a) addLines(p.text, heardLang, a, b);
                }
                return;
            }
        }
        addLines(whole, heardLang, st, en);
    }

    /**
     * A line heard by Cohere Nano. sherpa-onnx 2.0.4 stops it after 6 tokens a second, which cuts fast talk short
     * (seen in Japanese and Korean): a line that reached the limit is heard once more with silence behind it.
     */
    private String hearNano(float[] x) {
        String[] out = new String[1];
        int n = nanoPass(x, out);
        String t = out[0];
        if (n > 0 && n >= (int) (x.length * 6L / RATE) - 1) {
            nanoPass(java.util.Arrays.copyOf(x, x.length * 2 + 3 * RATE), out);
            if (out[0].length() > t.length()) t = out[0];
        }
        return t;
    }

    /** One pass; the text goes to {@code out[0]}, returns how many tokens it took. */
    private int nanoPass(float[] x, String[] out) {
        OfflineStream os = rec.createStream();
        try {
            String l = viet ? "vi" : heardLang;
            boolean known = NANO_LANGS.contains(l);
            // in the wrapped decoder "use_itn" = 0 means: find the language yourself (tools/wrap_cohere_nano.py)
            os.setOption("language", known ? l : "en");
            os.setOption("use_itn", known ? "1" : "0");
            os.acceptWaveform(x, RATE);
            rec.decode(os);
            OfflineRecognizerResult r = rec.getResult(os);
            out[0] = r.getText() == null ? "" : r.getText();
            return r.getTokens() == null ? 0 : r.getTokens().length;
        } finally {
            os.release();
        }
    }

    /** Nano does not say which language it heard: the writing tells for ja, ko, zh and vi, "" for the others. */
    static String scriptLang(String t) {
        if (t == null) return "";
        int kana = 0, han = 0, hangul = 0, viet = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= 0x3040 && c <= 0x30FF && c != 0x30FB && c != 0x30FC) kana++;
            else if (c >= 0x3400 && c <= 0x9FFF) han++;
            else if (c >= 0xAC00 && c <= 0xD7A3) hangul++;
            else if (c >= 0x1EA0 && c <= 0x1EF9 || "ăđơưĂĐƠƯ".indexOf(c) >= 0) viet++;
        }
        if (hangul > 0 && hangul >= kana + han) return "ko";
        if (kana > 0) return "ja";
        if (han > 0) return "zh";
        return viet > 0 ? "vi" : "";
    }

    /** Once 12 longer lines agree (3 in 4) on ja, ko, zh or vi, Nano is held to that language for the film. */
    private void voteNano(String l, int samples) {
        if (viet || !"auto".equals(heardLang) || samples < RATE || langVoteN >= LANG_GIVE_UP) return;
        langVoteN++;
        if (!l.isEmpty()) langVotes.merge(l, 1, Integer::sum);
        if (langVoteN < LANG_VOTES) return;
        for (java.util.Map.Entry<String, Integer> e : langVotes.entrySet()) {
            if (e.getValue() * 4 >= langVoteN * 3) {
                heardLang = e.getKey();
                synchronized (this) { dirty = true; }
                return;
            }
        }
    }

    /**
     * Quiet speech brought up (Parakeet mishears very quiet input: sherpa-onnx issue 4024). At most 8 times,
     * so the loudest point reaches about half of full scale; loud lines are left as they are.
     */
    private static float[] louder(float[] x) {
        float peak = 0;
        for (float v : x) peak = Math.max(peak, Math.abs(v));
        if (peak < 1e-4f || peak >= 0.25f) return x;
        float g = Math.min(8f, 0.5f / peak);
        float[] out = new float[x.length];
        for (int i = 0; i < x.length; i++) out[i] = x[i] * g;
        return out;
    }

    /** The line with up to {@link #PAD} of the sound around it, when that sound is still in {@link #ring}. */
    private float[] padded(long start, float[] smp) {
        long from = Math.max(0, start - PAD), to = Math.min(fed, start + smp.length + PAD);
        if (from < fed - ring.length || to - from <= smp.length || to - from > ring.length) return smp;
        float[] out = new float[(int) (to - from)];
        for (int i = 0; i < out.length; i++) out[i] = ring[(int) ((from + i) % ring.length)];
        return out;
    }

    /** Chinese and Japanese are written without spaces; the speech models put one between words. Korean keeps its spaces. */
    private static final java.util.regex.Pattern CJK_GAP = java.util.regex.Pattern.compile(
            "(?<=[\\u3000-\\u303F\\u3040-\\u30FF\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uF900-\\uFAFF\\uFF01-\\uFF60\\uFF66-\\uFF9F\\u2026])\\s+(?=[\\u3000-\\u303F\\u3040-\\u30FF\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uF900-\\uFAFF\\uFF01-\\uFF60\\uFF66-\\uFF9F\\u2026])");

    static String cjkJoin(String t) {
        return t == null || t.isEmpty() ? t : CJK_GAP.matcher(t).replaceAll("");
    }

    private void addLines(String text, String spoken, long s, long e) {
        if (text == null) return;
        String t = cjkJoin(text.trim());
        boolean any = false;
        for (int i = 0; i < t.length() && !any; i++) any = Character.isLetterOrDigit(t.charAt(i));
        // words a listener made out of music ("The."), whichever listener heard them
        if (!any || HeardText.noise(t, viet ? "vi" : heardLang)) return;
        String sp = spoken == null ? "" : spoken.replaceAll("[<|>]", "");
        if (HeardText.sounds(t) && Prefs.aiSkipSounds(ctx)) return;
        t = HeardText.tidy(t);
        List<String> parts = LineCut.split(t, voice == null ? e - s : voice.ms());
        long[][] when = LineCut.times(parts, s, e, voice);
        long now = posMs;
        synchronized (this) {
            for (int i = 0; i < parts.size(); i++) {
                String p = parts.get(i);
                Line l = new Line();
                l.start = when[i][0];
                l.end = when[i][1];
                l.text = p;
                l.spoken = sp;
                if (!lang.isEmpty() && lang.equals(sp)) l.setTr(lang, "");      // spoken in it already: shown as it is
                l.added = System.currentTimeMillis();
                l.shownAt = ahead ? -1 : now;
                insert(l);
            }
            dirty = true;
            notifyAll();
        }
    }

    /**
     * The Vietnamese model writes in capitals with no punctuation ("XIN CHÀO CÁC BẠN"): lower case with the
     * first letter up reads like a subtitle ("Xin chào các bạn").
     */
    static String vietCase(String t) {
        if (t == null) return null;
        String s = t.trim().replaceAll("\\s+", " ").toLowerCase(new Locale("vi"));
        if (s.isEmpty()) return s;
        int cp = s.codePointAt(0);
        return new String(Character.toChars(Character.toUpperCase(cp))) + s.substring(Character.charCount(cp));
    }

    // ------------------------------------------------------------------ lines and heard parts (synchronized)

    private void insert(Line l) {
        int i = lines.size();
        while (i > 0 && lines.get(i - 1).start > l.start) i--;
        // a line heard again over an old one (rare): keep the new one
        if (i > 0 && overlap(lines.get(i - 1), l)) lines.remove(--i);
        if (i < lines.size() && overlap(lines.get(i), l)) lines.remove(i);
        lines.add(i, l);
    }

    private static boolean overlap(Line a, Line b) {
        long o = Math.min(a.end, b.end) - Math.max(a.start, b.start);
        return o > 0 && o > (Math.min(a.end - a.start, b.end - b.start)) / 2;
    }

    private void addDone(long[] r) {
        long[] n = {r[0], r[1]};
        List<long[]> out = new ArrayList<>();
        for (long[] d : done) {
            if (d[1] < n[0] - 500 || d[0] > n[1] + 500) out.add(d);
            else { n[0] = Math.min(n[0], d[0]); n[1] = Math.max(n[1], d[1]); }
        }
        out.add(n);
        out.sort((a, b) -> Long.compare(a[0], b[0]));
        done.clear();
        done.addAll(out);
    }

    /** True when the sound at {@code ms} was already heard (not counting the part being heard now). */
    private synchronized boolean isDone(long ms) {
        for (long[] d : done) if (d[0] <= ms && ms + 200 <= d[1]) return true;
        return false;
    }

    /** End of the heard part that holds {@code ms}, or -1. */
    private synchronized long doneEnd(long ms) {
        for (long[] d : done) if (d[0] <= ms && ms < d[1]) return d[1];
        return -1;
    }

    // ------------------------------------------------------------------ translating (its own thread)

    /** The last online translation came from Groq (Gemini out of calls or refused). */
    private volatile boolean onGroq;

    /** Gemini or Groq can translate now. */
    static boolean cloudReady(Context c) {
        return Gemini.hasKey(c) && !Gemini.outToday(c) || Groq.ready(c);
    }

    /**
     * Online translation with the translator Sơn chose (Gemini or Groq). The other one, when it has a key, only
     * takes over when the chosen one has no calls left today or refuses its key.
     */
    /** The translator call with the viewer's names for these lines in the instructions. */
    private String[] named(List<Gemini.Item> context, List<String> texts) throws java.io.IOException {
        Gemini.NAMES.set(NameList.needed(NameList.load(ctx, nameKey), texts));
        try { return cloud(context, texts); } finally { Gemini.NAMES.remove(); }
    }

    /** The list of names this film's translations use. */
    String nameKey() { return nameKey; }

    /** Names were added or written otherwise: only the lines with them are translated again. */
    void namesChanged(List<String> originals) {
        if (originals.isEmpty() || lang.isEmpty()) return;
        synchronized (this) {
            for (Line l : lines) {
                String t = l.text == null ? "" : l.text.toLowerCase(Locale.ROOT);
                for (String o : originals) if (!o.isEmpty() && t.contains(o)) { l.setTr(lang, null); l.misses = 0; dirty = true; break; }
            }
            if (dirty) srtSaved = false;
        }
    }

    /** Words later (positive) or earlier, in ms. Main thread. */
    @Override public void setOffset(long ms) { offsetMs = ms; }

    /** Whether lines are being translated (a translation to show beside the original). */
    boolean translates() { return !lang.isEmpty(); }

    private String[] cloud(List<Gemini.Item> context, List<String> texts) throws java.io.IOException {
        String src = "auto".equals(heardLang) || heardLang == null ? "" : heardLang;
        if (LocalMt.groqChosen(ctx) && Groq.ready(ctx)) {
            try {
                String[] r = Groq.translate(ctx, context, texts, lang, src);
                onGroq = true;
                return r;
            } catch (Gemini.Refused e) {
                if (!(e.daily || e.badKey) || !Gemini.hasKey(ctx) || Gemini.outToday(ctx)) throw e;
            }
        }
        if (Gemini.hasKey(ctx) && !Gemini.outToday(ctx)) {
            try {
                String[] r = Gemini.translate(ctx, context, texts, lang, src);
                onGroq = false;
                return r;
            } catch (Gemini.Refused e) {
                if (!(e.daily || e.badKey) || !Groq.ready(ctx)) throw e;
            }
        }
        if (Groq.hasKey(ctx)) {
            String[] r = Groq.translate(ctx, context, texts, lang, src);
            onGroq = true;
            return r;
        }
        throw new Gemini.Refused(Gemini.hasKey(ctx) ? "Đã hết lượt gọi Gemini hôm nay" : "Chưa có khoá Gemini", Gemini.hasKey(ctx), !Gemini.hasKey(ctx), 0);
    }

    private void trLoop() {
        int fails = 0;
        while (!closed && trOn) {
            List<Line> batch = new ArrayList<>();
            List<Gemini.Item> context = new ArrayList<>();
            synchronized (this) {
                pick(batch, context);
                if (batch.isEmpty()) try { wait(700); } catch (InterruptedException e) { return; }
            }
            if (batch.isEmpty()) { maybeSrt(); continue; }
            List<String> texts = new ArrayList<>(), spoken = new ArrayList<>();
            for (Line l : batch) { texts.add(l.text); spoken.add(l.spoken); }
            try {
                boolean local = localTr;
                String[] out = local ? LocalMt.translate(ctx, context, texts, spoken, lang,
                                NameList.load(ctx, nameKey), () -> closed || !localTr)
                        : named(context, texts);
                synchronized (this) {
                    for (int i = 0; i < batch.size(); i++) {
                        if (out[i] != null || local) batch.get(i).setTr(lang, out[i]);
                        else missed(batch.get(i));      // left out: asked again with the next lines
                    }
                    dirty = true;
                }
                if (most < BATCH) most = Math.min(BATCH, most * 2);
                fails = 0;
                trFails = 0;
                trNote = "";
                maybeSrt();
            } catch (LocalMt.Fatal e) {
                if (closed) return;
                trOn = false;
                trNote = e.getMessage() + ", hiện tiếng gốc";
                final String m = e.getMessage();
                main.post(() -> ui.note("Không dịch trên máy được: " + m + " · phụ đề hiện tiếng gốc"));
                return;
            } catch (Gemini.NoAnswer e) {
                if (closed) return;
                // do not stand at one stretch for ever: fewer lines, and what is still refused stays as spoken
                if (batch.size() > FEW) most = FEW;
                else synchronized (this) {
                    for (Line l : batch) if (e.blocked) l.setTr(lang, ""); else missed(l);
                    dirty = true;
                }
                maybeSrt();
                sleep(1000);
            } catch (Gemini.Refused e) {
                if (closed) return;
                if (e.daily || e.badKey) {
                    trOn = false;
                    trNote = e.daily ? "hết lượt Gemini" + (Groq.hasKey(ctx) ? " và Groq" : "") + " hôm nay, hiện tiếng gốc" : e.getMessage();
                    final String m = e.getMessage();
                    main.post(() -> ui.note(m + " · phụ đề hiện tiếng gốc"));
                    return;
                }
                trFails++;
                trNote = e.getMessage();
                sleep(Math.max(5000, e.retryMs));
            } catch (Exception e) {
                if (closed) return;
                if (!localTr && e instanceof java.io.IOException && "Đã dừng".equals(e.getMessage())) {
                    fails = 0;              // moved to Gemini in the middle of a Hy-MT3 call: go on with Gemini
                    continue;
                }
                fails++;
                trFails++;
                trNote = e.getMessage() != null ? e.getMessage() : "lỗi mạng";
                if (fails == 3) {
                    final String m = trNote;
                    main.post(() -> ui.note("Chưa dịch được: " + m));
                }
                sleep(Math.min(60_000, 5000L * fails));
            }
        }
    }

    /** A line that came back without a translation; after a few times it stays as spoken. Holds the lock. */
    private void missed(Line l) {
        if (++l.misses >= MISSES) l.setTr(lang, "");
    }

    /** Chooses the next lines to translate; empty when it is better to wait. Holds the lock. */
    private void pick(List<Line> batch, List<Gemini.Item> context) {
        long p = posMs, now = System.currentTimeMillis();
        // Hy-MT3 stops 10 minutes ahead of the picture (the rest waits until the film gets there)
        long limit = localTr ? p + LOCAL_AHEAD_MS : Long.MAX_VALUE;
        int first = -1;
        // lines from where the film is now come first; the rest after
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            if (l.start > limit) break;
            if (l.tr(lang) == null && l.end >= p - 3000) { first = i; break; }
        }
        if (first < 0) for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            if (l.start > limit) break;
            if (l.tr(lang) == null) { first = i; break; }
        }
        if (first < 0) return;
        int waiting = 0, size = Math.min(batchSize, most);
        boolean capped = false;
        for (int i = first; i < lines.size() && waiting < size; i++) {
            Line l = lines.get(i);
            if (l.start > limit) { capped = true; break; }
            if (l.tr(lang) == null) waiting++;
        }
        Line f = lines.get(first);
        boolean go;
        if (ahead) {
            // read ahead: send full batches, or sooner when the picture gets close to the lines
            boolean soundDone = readerEnded && queue.isEmpty();
            go = waiting >= size || f.start < p + 90_000 || soundDone || capped;
        } else {
            // live: gather what was said in the last moment, then send at once
            go = now - f.added >= 800;
        }
        if (!go) return;
        for (int i = first; i < lines.size() && batch.size() < size; i++) {
            Line l = lines.get(i);
            if (l.start > limit) break;
            if (l.tr(lang) == null) batch.add(l);
        }
        for (int i = first - 1; i >= 0 && context.size() < 6; i--) {
            Line l = lines.get(i);
            if (l.tr(lang) != null && !l.tr(lang).isEmpty()) context.add(0, new Gemini.Item(l.text, l.tr(lang)));
        }
    }

    /**
     * Hy-MT3 is slower than the film: a line the picture has already passed is still not translated, again and
     * again for {@link #LAG_SWITCH_MS}. Then the rest of the film goes to Gemini, when there is a key with calls
     * left today; the user is told once. Main thread, about once a second.
     */
    private void checkLag(long p) {
        long now = System.currentTimeMillis();
        if (!localTr || !trOn || now - lastLagCheck < 1000) return;
        lastLagCheck = now;
        boolean behind = false;
        synchronized (this) {
            for (int i = lines.size() - 1; i >= 0; i--) {
                Line l = lines.get(i);
                if (l.end > p - 1000) continue;
                if (l.end < p - 20_000) break;
                // the model had time for it (a live line is heard a moment after it is said)
                if (l.tr(lang) == null && now - l.added > 8000) { behind = true; break; }
            }
            if (!behind) { lagSince = 0; return; }
            if (lagSince == 0) { lagSince = now; return; }
            if (now - lagSince < LAG_SWITCH_MS) return;
            lagSince = 0;
        }
        if (!cloudReady(ctx)) return;
        localTr = false;
        batchSize = BATCH;
        LocalMt.stop();
        trNote = "";
        ui.note("Hy-MT3 dịch chậm hơn phim, phần còn lại chuyển sang " + (Gemini.hasKey(ctx) && !Gemini.outToday(ctx) ? "Gemini" : "Groq"));
        synchronized (this) { notifyAll(); }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }

    // ------------------------------------------------------------------ showing (main thread)

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (closed) return;
            posMs = ui.position();
            String[] now = linesAt(posMs - offsetMs);
            ui.show(now[0], now[1]);
            checkLag(posMs);
            waitCheck(posMs);
            main.postDelayed(this, 150);
        }
    };

    // ------------------------------------------------------------------ "Chờ phụ đề" (Sơn 20/12)

    /** Ready lines wanted ahead of the picture before the film plays on. */
    private static final long WAIT_FOR_MS = 60_000L;
    /** Check after the start or a jump (main thread). */
    private boolean waitArmed = true;
    private boolean waiting;
    private long waitAt, lastCardAt, readyNow, needNow;
    private WaitCard card;

    /** How far ahead of {@code p} the lines are ready: heard, and translated when translating. */
    private synchronized long readyAhead(long p) {
        long heardEnd = -1;
        for (long[] r : done) if (r[0] <= p + 1000 && r[1] > p) heardEnd = Math.max(heardEnd, r[1]);
        if (curRange != null && curRange[0] <= Math.max(p, heardEnd) + 1000 && curRange[1] > p)
            heardEnd = Math.max(heardEnd, curRange[1]);
        if (cues) heardEnd = Long.MAX_VALUE;
        if (heardEnd <= p) return 0;
        long until = heardEnd;
        if (waitsTr()) for (Line l : lines)
            if (l.end > p && l.start < until && l.tr(lang) == null) until = Math.max(p, l.start);
        return until == Long.MAX_VALUE ? Long.MAX_VALUE : Math.max(0, until - p);
    }

    /** Translations are still coming: with the translator off or stuck the spoken lines are all there will be. */
    private boolean waitsTr() { return !lang.isEmpty() && trOn && trFails < TR_STUCK; }

    private synchronized int readyLines(long p, long upTo) {
        int n = 0;
        for (Line l : lines) if (l.start >= p && l.start < upTo && (!waitsTr() || l.tr(lang) != null)) n++;
        return n;
    }

    /** Pauses the film until about a minute of lines is ready, after the start or a jump (only when reading ahead). */
    private void waitCheck(long p) {
        if (!waitArmed && !waiting) return;
        // no model to hear with: no line will ever come
        if (closed || !ahead || loadError != null || !Prefs.aiWait(ctx)) { releaseWait(true); return; }
        long dur = reader == null ? 0 : reader.durationMs;
        long need = dur > 0 ? Math.min(WAIT_FOR_MS, Math.max(0, dur - p - 2000)) : WAIT_FOR_MS;
        long ready = readyAhead(p);
        if (ready >= need) { releaseWait(true); return; }
        long now = android.os.SystemClock.uptimeMillis();
        if (!waiting) {
            waiting = true;
            waitAt = p;
            ui.hold(true);
        } else if (p > waitAt + 1500) {
            // Sơn pressed play himself: stop waiting for this part
            releaseWait(false);
            return;
        }
        readyNow = ready;
        needNow = need;
        if (now - lastCardAt < 400) return;
        lastCardAt = now;
        android.view.ViewGroup layer = ui.overlay();
        if (layer == null) return;
        if (card == null) card = new WaitCard(layer);
        int lines = readyLines(p, p + ready);
        card.show("Chuẩn bị phụ đề",
                ready / 1000 + "/" + need / 1000 + " giây" + (lines > 0 ? " · " + lines + " câu" : ""),
                need <= 0 ? 1f : (float) ready / need,
                () -> releaseWait(true));
    }

    /** Stops waiting; plays the film again when it was held here. */
    private void releaseWait(boolean play) {
        waitArmed = false;
        if (card != null) card.hide();
        if (waiting) {
            waiting = false;
            if (play && !closed) ui.hold(false);
        }
    }

    /** {what to show, the original under it or null}: the original only with a translation, when Sơn wants both. */
    private synchronized String[] linesAt(long p) {
        StringBuilder shown = new StringBuilder(), said = new StringBuilder();
        java.util.Set<String> seen = new java.util.HashSet<>();
        boolean any = false;
        for (Line l : at(p)) {
            String tr = lang.isEmpty() ? null : l.tr(lang);
            boolean has = tr != null && !tr.isEmpty();
            if (!seen.add(has ? tr : l.text)) continue;
            any |= has;
            shown.append(shown.length() == 0 ? "" : "\n").append(has ? tr : l.text);
            said.append(said.length() == 0 ? "" : "\n").append(l.text);
        }
        return new String[]{shown.toString(), any && SubLook.both(ctx) ? said.toString() : null};
    }

    /** The lines to show at {@code p}, in order. A film heard has one at a time; a subtitle file may have two people talk at once. */
    private synchronized List<Line> at(long p) {
        List<Line> out = new ArrayList<>();
        int i = lines.size() - 1;
        while (i >= 0 && lines.get(i).start > p + 150) i--;
        if (i < 0) return out;
        Line l = lines.get(i);
        // (not one that ends just as the next begins: the two would flash together)
        if (cues) for (int k = Math.max(0, i - 30); k < i; k++) if (lines.get(k).end > Math.max(p, l.start + 200)) out.add(lines.get(k));
        long until = Math.max(l.end + 800, l.shownAt >= 0 ? l.shownAt + 2500 : 0);
        if (i + 1 < lines.size()) until = Math.min(until, Math.max(l.end, lines.get(i + 1).start));
        if (p <= until) out.add(l);
        return out;
    }

    // ------------------------------------------------------------------ ExoPlayer tap

    private final TeeAudioProcessor.AudioBufferSink sink = new TeeAudioProcessor.AudioBufferSink() {
        @Override public void flush(int sampleRateHz, int channelCount, int encoding) {
            synchronized (AutoSub.this) {
                inRate = sampleRateHz;
                inCh = Math.max(1, channelCount);
                mid = AudioAhead.centre(inCh, 0);
                enc = encoding;
                step = inRate > 0 ? (double) inRate / RATE : 1;
                needBase = true;
                acc = 0;
                accSum = 0;
                accN = 0;
                tapLen = 0;
            }
        }

        @Override public void handleBuffer(ByteBuffer buffer) {
            if (closed || ahead || enc != C.ENCODING_PCM_16BIT || inRate <= 0) return;
            List<Chunk> ready = null;
            synchronized (AutoSub.this) {
                if (needBase) {
                    needBase = false;
                    baseMs = posMs;
                    inFrames = 0;
                    tapLen = 0;
                }
                ByteBuffer b = buffer.duplicate().order(ByteOrder.nativeOrder());
                int frames = b.remaining() / (2 * inCh);
                for (int f = 0; f < frames; f++) {
                    int sum = 0, l = 0, r = 0, m = 0;
                    for (int c = 0; c < inCh; c++) {
                        short v = b.getShort();
                        if (c == 0) l = v;
                        else if (c == 1) r = v;
                        if (c == mid) m = v;
                        sum += v;
                    }
                    // 5.1: mostly the centre channel, where the talking is (see AudioAhead.mono)
                    accSum += Math.round(AudioAhead.mono(inCh, mid, l, r, m, (double) sum / inCh));
                    accN++;
                    inFrames++;
                    acc += 1;
                    if (acc >= step) {
                        acc -= step;
                        if (tapLen == 0) tapPos = baseMs + inFrames * 1000L / inRate;
                        int v = (int) (accSum / Math.max(1, accN));
                        tapChunk[tapLen++] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
                        accSum = 0;
                        accN = 0;
                        if (tapLen == CHUNK) {
                            if (ready == null) ready = new ArrayList<>();
                            ready.add(new Chunk(tapChunk, CHUNK, tapPos, false));
                            tapChunk = new short[CHUNK];
                            tapLen = 0;
                        }
                    }
                }
            }
            if (ready != null) for (Chunk c : ready) if (!isDone(c.pos)) queue.offer(c);
        }
    };

    // ------------------------------------------------------------------ keeping and the .srt

    private void load() {
        try {
            if (!cacheFile.isFile()) return;
            byte[] data = java.nio.file.Files.readAllBytes(cacheFile.toPath());
            JSONObject j = new JSONObject(new String(data, StandardCharsets.UTF_8));
            JSONArray rs = j.optJSONArray("done");
            JSONArray ls = j.optJSONArray("lines");
            // before v2 a line the translator left out was kept as an empty translation: those are asked again
            boolean old = j.optInt("v", 1) < 2, again = false;
            synchronized (this) {
                for (int i = 0; rs != null && i < rs.length(); i++) {
                    JSONArray r = rs.optJSONArray(i);
                    if (r != null && r.length() == 2) addDone(new long[]{r.optLong(0), r.optLong(1)});
                }
                for (int i = 0; ls != null && i < ls.length(); i++) {
                    JSONObject o = ls.optJSONObject(i);
                    if (o == null) continue;
                    Line l = new Line();
                    l.start = o.optLong("s");
                    l.end = o.optLong("e");
                    l.text = o.optString("t", "");
                    l.spoken = o.optString("l", "");
                    // a kept translation that is plainly wrong (still Chinese, or the line copied back) is dropped,
                    // so it is translated again
                    if (o.has("vi") && keep(l.text, o.optString("vi"))) l.vi = o.optString("vi");
                    if (o.has("en") && keep(l.text, o.optString("en"))) l.en = o.optString("en");
                    if (old && "".equals(l.vi)) { l.vi = null; again |= "vi".equals(lang); }
                    if (old && "".equals(l.en)) { l.en = null; again |= "en".equals(lang); }
                    if (!l.text.isEmpty()) lines.add(l);
                }
                srtSaved = !again && j.optBoolean("srt_" + (lang.isEmpty() ? "orig" : lang), false);
                String hl = j.optString("heard_lang", "");
                if (!viet && (SV_LANGS.contains(hl) || PK_LANGS.contains(hl) || tinyPick && ModelPack.tinyFor(hl) != null || "nano".equals(pick) && NANO_LANGS.contains(hl))) heardLang = hl;
                cacheAsr = j.optString("asr", "");
            }
        } catch (Exception ignored) {
        }
    }

    /** An empty translation means "show the spoken line"; any other must not be plainly wrong. */
    private static boolean keep(String text, String tr) { return tr.isEmpty() || !LocalMt.bad(text, tr); }

    private void save() {
        if (undecided) return;
        JSONObject j = new JSONObject();
        try {
            synchronized (this) {
                if (!dirty && cacheFile.isFile()) return;
                JSONArray rs = new JSONArray();
                for (long[] d : done) rs.put(new JSONArray().put(d[0]).put(d[1]));
                // a sentence cut off by closing is heard again next time, not left out for good
                long sure = curRange == null ? 0 : Math.min(curRange[1], sureMs);
                if (curRange != null && sure - curRange[0] > 1000)
                    rs.put(new JSONArray().put(curRange[0]).put(sure));
                JSONArray ls = new JSONArray();
                for (Line l : lines) {
                    JSONObject o = new JSONObject().put("s", l.start).put("e", l.end).put("t", l.text).put("l", l.spoken);
                    if (l.vi != null) o.put("vi", l.vi);
                    if (l.en != null) o.put("en", l.en);
                    ls.put(o);
                }
                j.put("v", 2).put("url", noQuery(url)).put("done", rs).put("lines", ls);
                if (srtSaved) j.put("srt_" + (lang.isEmpty() ? "orig" : lang), true);
                if (!"auto".equals(heardLang)) j.put("heard_lang", heardLang);
                if (!cacheAsr.isEmpty()) j.put("asr", cacheAsr);
                dirty = false;
                savedAt = System.currentTimeMillis();
            }
            AppDirs.writeAtomic(cacheFile, j.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    /** The whole film was heard (and translated): save it as an .srt the player and the library can use. */
    private void maybeSrt() {
        String srt;
        String name;
        synchronized (this) {
            if (closed || srtSaved || !heardAll || lines.isEmpty()) return;
            if (srtFails >= 5 || srtFails > 0 && android.os.SystemClock.elapsedRealtime() < srtNext) return;
            if (!noHole()) return;
            if (!lang.isEmpty()) for (Line l : lines) if (l.tr(lang) == null) return;
            srt = srtOf(lang);
            srtSaved = true;
            dirty = true;
            name = srtName(lang, false);
        }
        String where = writeSrt(name, srt.getBytes(StandardCharsets.UTF_8));
        boolean told;
        synchronized (this) {
            told = srtFails > 0;
            if (where != null) srtFails = 0;
            else {
                // not kept as saved: tried again in half a minute, and when the film is opened another day
                srtSaved = false;
                dirty = true;
                srtFails++;
                srtNext = android.os.SystemClock.elapsedRealtime() + 30_000;
            }
        }
        save();
        if (where != null) { main.post(() -> ui.note("Đã lưu phụ đề cả phim: " + where)); return; }
        if (closed) return;
        if (!told) main.post(() -> ui.note("Chưa ghi được file phụ đề cả phim vào máy (có thể máy hết chỗ), app sẽ tự thử lại"));
        main.postDelayed(() -> new Thread(this::maybeSrt, "autosub-srt").start(), 31_000);
    }

    /** Heard from the start to the end, in one or more parts with no big hole. Holds the lock. */
    private boolean noHole() {
        long last = 0;
        for (long[] d : done) { if (d[0] > last + 2000) return false; last = d[1]; }
        return !done.isEmpty() && done.get(0)[0] <= 2000;
    }

    /** The lines as an .srt: as spoken ({@code to} empty), or translated (lines not translated yet are left out). Holds the lock. */
    private String srtOf(String to) {
        StringBuilder sb = new StringBuilder();
        int k = 1;
        for (Line l : lines) {
            String t = to.isEmpty() ? l.text : l.tr(to);
            if (t == null) continue;
            if (t.isEmpty()) t = l.text;
            sb.append(k++).append('\n').append(srtTime(l.start)).append(" --> ").append(srtTime(l.end)).append('\n')
                    .append(t.replace("\n", " ")).append("\n\n");
        }
        return sb.toString();
    }

    /**
     * The model is in the name, so the subtitle list tells SenseVoice's file from Parakeet's and Zipformer's (files
     * from before 19/12/2026 have no model in the name: their label names no model). A translated subtitle has the one it
     * came from there, so translating another one does not write over it. {@code part}: a film not done yet.
     */
    private String srtName(String to, boolean part) {
        return LocalSubs.base(title).replaceAll("[\\\\/:*?\"<>|]", "_") + (part ? LocalSubs.PART : cues ? ".dich." : ".ai.")
                + (cues ? subsTag : savedBy().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "")) + "."
                + (viet ? "vi" : to.isEmpty() ? "goc" : to) + ".srt";
    }

    /** {@link #engineName}, right also before the model is open (a film whose lines were kept from another day). */
    private String savedBy() {
        if (alt != null || para) return engineName();
        if ("nano".equals(pick)) return "Cohere Nano";
        if ("haas".equals(pick)) return "Haas-ja";
        if ("qwen3".equals(pick)) return "Qwen3-ASR";
        if (viet) return tinyPick ? "TinyASR" : engineName();
        return "tiny".equals(cacheAsr) ? "TinyASR" : "haas".equals(cacheAsr) ? "Haas-ja" : "parakeet".equals(cacheAsr) ? "Parakeet" : engineName();
    }

    /**
     * "Lưu phụ đề hiện có" (Sơn 30/12/2026): what is heard and translated up to now, as files: the spoken lines and the
     * translation. A film not done yet gets a name of its own ({@link LocalSubs#PART}), which players do not open by
     * themselves. Off the main thread. Returns what to tell Sơn.
     */
    String saveNow() {
        String said = null, tr = null, saidName = null, trName = null;
        int n = 0, m = 0;
        long to = 0;
        boolean part;
        synchronized (this) {
            if (lines.isEmpty()) return "Chưa nghe được câu nào để lưu";
            n = lines.size();
            for (Line l : lines) {
                to = Math.max(to, l.end);
                if (!lang.isEmpty() && l.tr(lang) != null) m++;
            }
            boolean heard = cues || srtSaved || readerEnded && noHole();
            part = !heard || !lang.isEmpty() && m < n;
            if (!cues) {
                said = srtOf("");
                saidName = srtName("", !heard);
            }
            if (m > 0) {
                tr = srtOf(lang);
                trName = srtName(lang, part);
            }
        }
        if (said == null && tr == null) return "Chưa dịch được câu nào để lưu";
        String a = said == null ? null : writeSrt(saidName, said.getBytes(StandardCharsets.UTF_8));
        String b = tr == null ? null : writeSrt(trName, tr.getBytes(StandardCharsets.UTF_8));
        if (said != null && a == null || tr != null && b == null) return "Không ghi được file phụ đề vào máy";
        return "Đã lưu " + (said != null ? n + " câu " + (viet ? "tiếng Việt" : "tiếng gốc") : "") + (said != null && tr != null ? ", " : "")
                + (tr != null ? m + " câu đã dịch" : "") + (part ? " (tới phút " + clock(to) + ")" : "")
                + (LocalSubs.inDownload(ctx) ? " vào " + LocalSubs.SHOWN : " trong bộ nhớ riêng của app");
    }

    private String writeSrt(String name, byte[] data) {
        try {
            String as = LocalSubs.save(ctx, movieKey, title, name, data).name;
            savedFile = new File(LocalSubs.dir(ctx), as);
            return (LocalSubs.inDownload(ctx) ? LocalSubs.SHOWN + "/" : "") + as;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ small helpers

    private static String srtTime(long ms) {
        ms = Math.max(0, ms);
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000);
    }

    private static String clock(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** The key a film's heard lines are kept under: the player's key, else the address without its query. */
    static String filmKey(String url, String key) { return key == null || key.isEmpty() ? noQuery(url) : key; }

    private static final String PK_PREFS = "autosub", PK_FILMS = "pk_films";

    /** True when Sơn chose "Nghe lại bằng Parakeet" for this film. */
    static boolean paraFilm(Context c, String filmKey) {
        java.util.Set<String> s = c.getSharedPreferences(PK_PREFS, Context.MODE_PRIVATE)
                .getStringSet(PK_FILMS, null);
        return s != null && s.contains(sha1(filmKey));
    }

    /** Turns "Nghe lại bằng Parakeet" on or off for one film (kept across openings). */
    static void setParaFilm(Context c, String filmKey, boolean on) {
        android.content.SharedPreferences p = c.getSharedPreferences(PK_PREFS, Context.MODE_PRIVATE);
        java.util.Set<String> s = new java.util.HashSet<>(p.getStringSet(PK_FILMS, new java.util.HashSet<>()));
        if (on) s.add(sha1(filmKey)); else s.remove(sha1(filmKey));
        p.edit().putStringSet(PK_FILMS, s).apply();
    }

    /** True for the targets that hear the film (not the Vietnamese model, not the film's own subtitles). */
    static boolean hears(String target) {
        return ORIGINAL.equals(target) || TO_VI.equals(target) || TO_EN.equals(target);
    }

    /** Languages SenseVoice can lock on that Parakeet cannot hear at all. */
    private static final java.util.Set<String> ASIAN = new java.util.HashSet<>(java.util.Arrays.asList("zh", "yue", "ja", "ko"));

    /**
     * The language SenseVoice locked on for a film when Parakeet cannot hear it (Chinese, Cantonese, Japanese,
     * Korean), else null. Used to hide "Nghe lại bằng Parakeet" and to ignore it for such films.
     */
    static String asianFilm(Context c, String filmKey) {
        String hl = svHeardLang(new File(AppDirs.keep(c, "autosub"), sha1(filmKey) + ".json"));
        return ASIAN.contains(hl) ? hl : null;
    }

    /** The language SenseVoice settled on, from a film's kept lines ("" when none). */
    private static String svHeardLang(File f) {
        try {
            if (!f.isFile()) return "";
            JSONObject j = new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            return j.optString("heard_lang", "");
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * A clearer name for a subtitle file the app made: which model heard it and in what language.
     * Other names come back as they are.
     */
    static String subLabel(String name) {
        if (name == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)^(.*)\\.(ai|dich|dang-do)\\.(?:(sensevoice|parakeet|zipformer|qwen3asr|coherenano|haasja|moonshine|tinyasr|tu(?:ja|ko|zh|vi|en|xx)[a-p]{4})\\.)?(vi|en|goc)( \\(\\d+\\))?\\.srt$").matcher(name);
        if (!m.find()) return name;
        if (m.group(5) != null) return subLabel(name.substring(0, m.start(5)) + ".srt") + m.group(5);
        String l = m.group(4).toLowerCase(Locale.ROOT);
        String lang = l.equals("vi") ? "tiếng Việt" : l.equals("en") ? "tiếng Anh" : "tiếng gốc";
        String g = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT);
        if (g.matches("tu[a-z]{6}")) {
            String from = g.substring(2, 4);
            return (m.group(2).equalsIgnoreCase("dang-do") ? "Đang dở · " : "")
                    + ("xx".equals(from) ? "Dịch phụ đề có sẵn" : "vi".equals(from) ? "Dịch từ phụ đề tiếng Việt" : "Dịch từ phụ đề " + langName(from))
                    + " · " + lang + " · bản " + g.substring(4);
        }
        if (m.group(2).equalsIgnoreCase("dich")) return "Dịch phụ đề có sẵn · " + lang;
        // an old file (no model in its name) may be SenseVoice's or Zipformer's: name neither
        if (m.group(3) == null) return "Phụ đề AI · " + lang;
        String model = g.equals("sensevoice") ? "SenseVoice" : g.equals("parakeet") ? "Parakeet" : g.equals("qwen3asr") ? "Qwen3-ASR" : g.equals("coherenano") ? "Cohere Nano"
                : g.equals("haasja") ? "Haas-ja" : g.equals("moonshine") ? "Moonshine" : g.equals("tinyasr") ? "TinyASR" : "Zipformer";
        return (m.group(2).equalsIgnoreCase("dang-do") ? "Đang dở · " : "Phụ đề AI · ") + model + " · " + lang;
    }

    private static String noQuery(String u) {
        if (u == null) return "";
        int q = u.indexOf('?');
        return q < 0 ? u : u.substring(0, q);
    }

    private static String sha1(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest(s.getBytes(StandardCharsets.UTF_8))) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}
