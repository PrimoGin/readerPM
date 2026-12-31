package com.sonhoang.pikpakreader;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * PikPak's "AI Subtitle" (a Premium feature of the official app) for the built-in ExoPlayer.
 *
 * Same protocol as PikPak 2.7.1 (SonioxTranscriptionClient): ask PikPak for a node
 * (GET /subsrelay/v1/node?gcid=…), open its websocket with the account's Bearer token, send a "start"
 * message, then stream the audio that is playing as 16-bit PCM frames, each frame = 2-byte big-endian
 * header length + JSON header {"position_ms": …} + PCM bytes. The server answers "tokens" (text, with
 * start_ms / end_ms on the video's timeline and is_final), "quota" and "error" messages.
 * Here the audio is mixed down to mono 16 kHz first, to keep mobile data low (about 115 MB an hour).
 *
 * The audio comes from a {@link TeeAudioProcessor} in the player's audio sink: {@link #audioSink()}.
 */
@OptIn(markerClass = UnstableApi.class)
final class AiSubtitle implements SubEngine {

    /** Keep the spoken language ("Tự nhận ngôn ngữ"); any other code = translate to it. */
    static final String DETECT = "audio_default";
    private static final int OUT_RATE = 16000;
    private static final int CHUNK = OUT_RATE / 5;          // 200 ms of mono samples per frame

    interface View {
        /** Text to show now ("" hides it). Main thread. */
        void show(String text);
        /** A translation with the original under it ({@code original} null: one line). Main thread. */
        default void show(String text, String original) { show(text); }
        /** A short note for the user (errors, quota). Main thread. */
        void note(String msg);
        /** Where the video is now, in ms. Main thread. */
        long position();
        /** Pause (true) or play again (false) while the AI subtitles get ready ("Chờ phụ đề"). Main thread. */
        default void hold(boolean pause) { }
        /** Where the "Chờ phụ đề" card goes (the layer the subtitles are drawn in), or null for none. */
        default android.view.ViewGroup overlay() { return null; }
    }

    private final PikPakApi api;
    private final View ui;
    private final String fileId, gcid, mediaId;
    private final String target;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build();

    private volatile WebSocket ws;
    private volatile boolean open, started, paused, closed;
    /** Main thread: losses in a row without a word from the server; the film is stopped; reconnect when it plays on. */
    private int retries;
    private boolean held, lost;
    private volatile long openedAt;
    private long lastSendAt;
    /** Last known video position, kept by the main thread for the audio thread. */
    private volatile long posMs;

    // ---- audio (playback thread)
    private int inRate, inCh, enc = C.ENCODING_INVALID;
    private boolean needBase = true;
    private long baseMs, inFrames;
    private double step, acc;
    private long accSum;
    private int accN;
    private final short[] chunk = new short[CHUNK];
    private int chunkLen;
    private long chunkPos;

    // ---- captions (main thread)
    private static final class Line { long start, end; final StringBuilder text = new StringBuilder(); }
    private final List<Line> lines = new ArrayList<>();
    private String pending = "";
    private long pendingStart = -1;
    /** True when the server's times don't match the video: show each text as it arrives. */
    private boolean liveMode;
    private long liveUntil;

    // ---- quota from the server
    int quotaUsage, quotaLimit;
    String quotaReset = "";

    AiSubtitle(PikPakApi api, View ui, String fileId, String gcid, String mediaId, String target) {
        this.api = api;
        this.ui = ui;
        this.fileId = fileId;
        this.gcid = gcid;
        this.mediaId = mediaId == null || mediaId.isEmpty() ? gcid : mediaId;
        this.target = target == null || target.isEmpty() ? DETECT : target;
        main.post(tick);
    }

    /** The node answer (from {@link PikPakApi#aiSubtitleNode}): reads the quota and opens the websocket. Any thread. */
    void connect(JSONObject node, String token) {
        readQuota(node.optJSONObject("quota"));
        String url = node.optString("url", "");
        if (url.isEmpty()) { note("PikPak không trả địa chỉ Phụ đề AI"); return; }
        Request req = new Request.Builder().url(url).header("Authorization", "Bearer " + token).build();
        ws = http.newWebSocket(req, listener);
    }

    /** The sink that copies the playing audio to the server; put it in the player's audio sink. */
    @Override public TeeAudioProcessor.AudioBufferSink audioSink() { return sink; }

    /** 16 kHz mono 16-bit sound that someone else decoded (VLC), with where it starts in the video. Any thread. */
    @Override public void feed(short[] pcm, int n, long positionMs) { sendAudio(pcm, n, positionMs); }

    /** Main thread, every tick and on seeks. */
    @Override public void setPosition(long ms) { posMs = ms; }

    private long offsetMs;

    /** Earlier only as far as the words have come from PikPak; nothing to move while its times are not the film's ({@link #liveMode}). */
    @Override public void setOffset(long ms) { offsetMs = ms; render(); }

    @Override public void pause() {
        held = true;
        if (started && !paused && open) { sendType("pause"); paused = true; }
    }

    @Override public void resume() {
        held = false;
        if (paused && open) sendType("resume");
        paused = false;         // also when the connection went away meanwhile: the new one starts afresh
        if (lost) { lost = false; reconnect(); }
    }

    /** After a seek: drop what was shown and tell the server. */
    @Override public void seeked(long ms) {
        posMs = ms;
        if (started && open) sendType("seek");
        synchronized (this) { needBase = true; }
        lines.clear();
        pending = "";
        ui.show("");
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacksAndMessages(null);
        WebSocket w = ws;
        ws = null;
        if (w != null) {
            if (started) w.send("{\"type\":\"stop\"}");
            w.close(1000, "Normal closure");
        }
        http.dispatcher().executorService().shutdown();
        ui.show("");
    }

    // ------------------------------------------------------------------ websocket

    private final WebSocketListener listener = new WebSocketListener() {
        @Override public void onOpen(@NonNull WebSocket w, @NonNull Response r) {
            openedAt = System.currentTimeMillis();
            open = true;
        }

        @Override public void onMessage(@NonNull WebSocket w, @NonNull String text) {
            try {
                JSONObject j = new JSONObject(text);
                main.post(() -> handle(j));
            } catch (Exception ignored) { }
        }

        @Override public void onClosing(@NonNull WebSocket w, int code, @NonNull String reason) {
            w.close(1000, null);
            main.post(() -> dropped(w, "máy chủ đóng kết nối"));
        }

        @Override public void onFailure(@NonNull WebSocket w, @NonNull Throwable t, Response r) {
            int status = r != null ? r.code() : 0;
            String why = t.getMessage();
            main.post(() -> {
                if ((status == 401 || status == 403) && w == ws && !closed) {
                    forget();
                    note("PikPak từ chối Phụ đề AI (" + status + ")");
                } else dropped(w, why);
            });
        }
    };

    private void forget() {
        ws = null;
        open = false;
        started = false;
        paused = false;
    }

    /** The connection is gone, broken or closed by the server: a new one, a few times in a row. Main thread. */
    private void dropped(WebSocket w, String why) {
        if (closed || w != ws) return;      // told already, or an older one
        if (open && System.currentTimeMillis() - openedAt > 60_000) retries = 0;
        forget();
        again(why);
    }

    private void again(String why) {
        if (closed) return;
        if (held) { lost = true; return; }      // nothing to hear while the film stands
        if (retries++ < 5) main.postDelayed(this::reconnect, 1500L * retries);
        else note("Mất kết nối Phụ đề AI: " + why + ". Tắt rồi bật lại Phụ đề AI để thử tiếp");
    }

    private void reconnect() {
        if (closed) return;
        if (held) { lost = true; return; }
        App.bg(() -> new Object[]{api.aiSubtitleNode(gcid), api.accessToken()},
                r -> { if (!closed) connect((JSONObject) r[0], (String) r[1]); },
                e -> {
                    // PikPak said no (no Premium, no minutes left): asking again changes nothing
                    if (e instanceof PikPakApi.ApiException) { if (!closed) note("Không nối lại được Phụ đề AI: " + App.errorText(e)); }
                    else again(App.errorText(e));
                });
    }

    private void sendType(String type) {
        WebSocket w = ws;
        if (w != null) w.send("{\"type\":\"" + type + "\"}");
    }

    private void sendStart() {
        WebSocket w = ws;
        if (w == null) return;
        try {
            JSONObject j = new JSONObject();
            j.put("type", "start");
            j.put("gcid", gcid);
            j.put("media_id", mediaId);
            j.put("file_id", fileId);
            j.put("audio_format", "pcm_s16le");
            j.put("sample_rate", OUT_RATE);
            j.put("num_channels", 1);
            j.put("enable_endpoint_detection", false);
            j.put("enable_language_identification", true);
            if (!DETECT.equals(target)) j.put("target_language", target);
            w.send(j.toString());
            started = true;
            paused = false;
        } catch (Exception ignored) { }
    }

    /** Playback thread: one frame of PCM with its place on the video's timeline. */
    private void sendAudio(short[] pcm, int n, long positionMs) {
        WebSocket w = ws;
        if (w == null || !open || paused) return;
        if (!started) sendStart();
        // don't pile up audio when the network is slow (more than ~10 s waiting)
        if (w.queueSize() > OUT_RATE * 2L * 10) return;
        byte[] head = ("{\"position_ms\":" + Math.max(0, positionMs) + "}").getBytes(StandardCharsets.UTF_8);
        ByteBuffer b = ByteBuffer.allocate(2 + head.length + n * 2);
        b.order(ByteOrder.BIG_ENDIAN).putShort((short) head.length).put(head);
        b.order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < n; i++) b.putShort(pcm[i]);
        w.send(ByteString.of(b.array()));
        lastSendAt = System.currentTimeMillis();
    }

    // ------------------------------------------------------------------ audio capture

    private final TeeAudioProcessor.AudioBufferSink sink = new TeeAudioProcessor.AudioBufferSink() {
        @Override public void flush(int sampleRateHz, int channelCount, int encoding) {
            synchronized (AiSubtitle.this) {
                inRate = sampleRateHz;
                inCh = Math.max(1, channelCount);
                enc = encoding;
                step = inRate > 0 ? (double) inRate / OUT_RATE : 1;
                needBase = true;
                acc = 0;
                accSum = 0;
                accN = 0;
                chunkLen = 0;
            }
        }

        @Override public void handleBuffer(ByteBuffer buffer) {
            if (closed || ws == null || enc != C.ENCODING_PCM_16BIT || inRate <= 0) return;
            synchronized (AiSubtitle.this) {
                if (needBase) {
                    needBase = false;
                    baseMs = posMs;
                    inFrames = 0;
                    chunkLen = 0;
                }
                ByteBuffer b = buffer.duplicate().order(ByteOrder.nativeOrder());
                int frames = b.remaining() / (2 * inCh);
                for (int f = 0; f < frames; f++) {
                    int sum = 0;
                    for (int c = 0; c < inCh; c++) sum += b.getShort();
                    accSum += sum / inCh;
                    accN++;
                    inFrames++;
                    acc += 1;
                    if (acc >= step) {
                        acc -= step;
                        if (chunkLen == 0) chunkPos = baseMs + inFrames * 1000L / inRate;
                        int v = (int) (accSum / Math.max(1, accN));
                        chunk[chunkLen++] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
                        accSum = 0;
                        accN = 0;
                        if (chunkLen == CHUNK) {
                            sendAudio(chunk, chunkLen, chunkPos);
                            chunkLen = 0;
                        }
                    }
                }
            }
        }
    };

    // ------------------------------------------------------------------ server messages (main thread)

    private void handle(JSONObject j) {
        if (closed) return;
        String type = j.optString("type", "");
        if ("quota".equals(type)) { readQuota(j.optJSONObject("quota")); return; }
        if ("error".equals(type) || (j.has("error") && !"tokens".equals(type))) {
            String key = j.optString("error", ""), desc = j.optString("error_description", "");
            note(errorText(key, desc));
            retries = Math.max(retries, 4);      // if it closes now: one more try, not the same message five times
            if ("quota_exceeded".equals(key) || key.startsWith("vip")) close();
            return;
        }
        if ("stop".equals(type)) {
            WebSocket w = ws;
            if (w != null) { dropped(w, "máy chủ dừng"); w.close(1000, null); }
            return;
        }
        if (!"tokens".equals(type)) return;
        JSONArray toks = j.optJSONArray("tokens");
        if (toks == null || toks.length() == 0) return;
        retries = 0;
        boolean translate = !DETECT.equals(target);
        StringBuilder fin = new StringBuilder(), non = new StringBuilder();
        long fs = Long.MAX_VALUE, fe = -1, ns = Long.MAX_VALUE;
        for (int i = 0; i < toks.length(); i++) {
            JSONObject t = toks.optJSONObject(i);
            if (t == null) continue;
            String text = t.optString("text", "");
            if (text.isEmpty() || "<fin>".equals(text) || "<end>".equals(text)) continue;
            String st = t.optString("translation_status", "");
            if (translate && "original".equals(st)) continue;
            if (!translate && "translation".equals(st)) continue;
            long s = t.optLong("start_ms", -1), e = t.optLong("end_ms", -1);
            if (t.optBoolean("is_final", false)) {
                fin.append(text);
                if (s >= 0) fs = Math.min(fs, s);
                if (e >= 0) fe = Math.max(fe, e);
            } else {
                non.append(text);
                if (s >= 0) ns = Math.min(ns, s);
            }
        }
        long now = posMs;
        if (fin.length() > 0) {
            if (fs == Long.MAX_VALUE) fs = lastEnd() >= 0 ? lastEnd() : now;
            if (fe < fs) fe = fs + 1500;
            // times far from where the video is: the server counts its own clock, so show texts as they come
            if (!liveMode && Math.abs(fs - now) > 60_000) liveMode = true;
            addFinal(fin.toString(), fs, fe);
            liveUntil = System.currentTimeMillis() + 4000;
        }
        pending = non.toString();
        pendingStart = ns == Long.MAX_VALUE ? (lastEnd() >= 0 ? lastEnd() : now) : ns;
        if (liveMode && !pending.isEmpty()) liveUntil = System.currentTimeMillis() + 4000;
        render();
    }

    private long lastEnd() { return lines.isEmpty() ? -1 : lines.get(lines.size() - 1).end; }

    private String lastLineText() { return lines.isEmpty() ? "" : lines.get(lines.size() - 1).text.toString().trim(); }

    private void addFinal(String text, long s, long e) {
        Line last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
        if (last != null && s - last.end < 1200 && last.text.length() < 60 && !endsSentence(last.text)) {
            last.text.append(gap(last.text, text)).append(text);
            last.end = Math.max(last.end, e);
        } else {
            Line l = new Line();
            l.start = s;
            l.end = e;
            l.text.append(text.replaceAll("^\\s+", ""));
            lines.add(l);
            if (lines.size() > 400) lines.remove(0);
        }
    }

    /** Two messages in one line: PikPak sends no space between them ("này,người"). None for Chinese, Japanese and Thai. */
    static String gap(CharSequence before, String after) {
        if (before.length() == 0 || after.isEmpty()) return "";
        int a = Character.codePointBefore(before, before.length()), b = after.codePointAt(0);
        if (Character.isWhitespace(a) || Character.isWhitespace(b) || unspaced(a) || unspaced(b)) return "";
        // a mark that belongs to the word before it stays with it
        return ",.;:!?…)]}\"'’”%".indexOf(b) >= 0 || "([{“‘".indexOf(a) >= 0 ? "" : " ";
    }

    private static boolean unspaced(int c) {
        Character.UnicodeScript s = Character.UnicodeScript.of(c);
        return s == Character.UnicodeScript.HAN || s == Character.UnicodeScript.HIRAGANA || s == Character.UnicodeScript.KATAKANA
                || s == Character.UnicodeScript.THAI || c >= 0x3000 && c <= 0x303F || c >= 0xFF00 && c <= 0xFFEF;
    }

    private static boolean endsSentence(CharSequence t) {
        String s = t.toString().trim();
        if (s.isEmpty()) return false;
        char c = s.charAt(s.length() - 1);
        return c == '.' || c == '?' || c == '!' || c == '。' || c == '？' || c == '！' || c == '…';
    }

    /** Shows the caption for where the video is now. */
    private void render() {
        if (closed) return;
        if (liveMode) {
            String t = System.currentTimeMillis() < liveUntil ? (lastLineText() + (pending.isEmpty() ? "" : " " + pending.trim())).trim() : "";
            ui.show(t);
            return;
        }
        long p = posMs - offsetMs;
        Line cur = null;
        for (int i = lines.size() - 1; i >= 0; i--) {
            Line l = lines.get(i);
            if (l.start <= p + 300 && p <= l.end + 1500) { cur = l; break; }
            if (l.end < p - 5000) break;
        }
        String t = cur == null ? "" : cur.text.toString().trim();
        boolean curIsLast = cur != null && cur == lines.get(lines.size() - 1);
        if (!pending.isEmpty() && pendingStart <= p + 500 && (cur == null || curIsLast))
            t = (t + (t.isEmpty() ? "" : " ") + pending.trim()).trim();
        ui.show(t);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (closed) return;
            posMs = ui.position();
            render();
            // keep the connection alive while paused or buffering
            if (open && System.currentTimeMillis() - lastSendAt > 5000) {
                sendType("keepalive");
                lastSendAt = System.currentTimeMillis();
            }
            main.postDelayed(this, 150);
        }
    };

    // ------------------------------------------------------------------ quota and errors

    private void readQuota(JSONObject q) {
        if (q == null) return;
        quotaUsage = q.optInt("usage", quotaUsage);
        quotaLimit = q.optInt("limit", quotaLimit);
        quotaReset = q.optString("next_reset_time", quotaReset);
        if (q.optBoolean("exceeded", false)) note(errorText("quota_exceeded", ""));
    }

    /** "Còn 80% hạn mức · làm mới 2026-12-20", or "" before the server told. */
    @Override public String statusText() { return quotaText(); }

    String quotaText() {
        if (quotaLimit <= 0) return "";
        int left = Math.max(0, 100 - (int) Math.round(quotaUsage * 100.0 / quotaLimit));
        return "Còn " + left + "% hạn mức (" + minutes(quotaLimit - quotaUsage) + " / " + minutes(quotaLimit) + ")"
                + (quotaReset.isEmpty() ? "" : " · làm mới " + shortTime(quotaReset));
    }

    private static String minutes(int sec) { return Math.max(0, sec) / 60 + " phút"; }

    private static String shortTime(String iso) {
        // 2026-12-20T00:00:00+08:00 → 20/12 00:00 (as the server wrote it)
        try {
            String d = iso.substring(0, 10), t = iso.length() >= 16 ? iso.substring(11, 16) : "";
            String[] p = d.split("-");
            return p[2] + "/" + p[1] + (t.isEmpty() ? "" : " " + t);
        } catch (Exception e) { return iso; }
    }

    static String errorText(String key, String desc) {
        String k = key == null ? "" : key.toLowerCase(Locale.ROOT);
        if (k.contains("vip_required")) return "Phụ đề AI chỉ dành cho tài khoản PikPak Premium";
        if (k.contains("vip_service_unavailable")) return "Phụ đề AI của PikPak đang tạm ngừng, thử lại sau";
        if (k.contains("quota_exceeded")) return "Đã dùng hết hạn mức Phụ đề AI của PikPak";
        return "Phụ đề AI: " + (desc == null || desc.isEmpty() ? key : desc);
    }

    private void note(String msg) {
        if (Looper.myLooper() == Looper.getMainLooper()) ui.note(msg);
        else main.post(() -> ui.note(msg));
    }
}
