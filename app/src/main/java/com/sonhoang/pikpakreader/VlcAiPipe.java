package com.sonhoang.pikpakreader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;

/**
 * The film's sound for the AI subtitles while VLC plays (VLC has no audio tap in Java).
 * VLC is given a stream-output chain that shows the film as usual and also writes the audio,
 * decoded to 16 kHz mono 16-bit, into a named pipe: {@link #soutOption()}.
 * One thread reads the pipe without ever blocking VLC (the bytes are kept here), another hands
 * them to the subtitle engine ({@link SubEngine}) in 200 ms pieces, at most a few seconds ahead of the picture.
 * The pipe has no timestamps: the position is counted from where VLC started or was sent to.
 */
final class VlcAiPipe {

    interface Clock { long position(); }

    private static final int RATE = 16000;
    private static final int CHUNK = RATE / 5;                // 200 ms
    private static final long LEAD_MS = 4000;                  // send at most this far ahead of the picture
    private static final int KEEP_CHUNKS = 5 * 60 * 5;         // keep at most 5 minutes waiting

    private final File fifo;
    private final Clock clock;
    private volatile SubEngine ai;
    private volatile boolean closed;
    private volatile long bytesRead;
    /** The reader is still waiting for VLC to open the pipe. */
    private volatile boolean waiting;
    private Thread reader, sender;
    private InputStream in;

    // guarded by this
    private final ArrayDeque<short[]> chunks = new ArrayDeque<>();
    private final ArrayDeque<Long> times = new ArrayDeque<>();
    private long baseMs, frames;
    private long dropUntil;
    private final short[] cur = new short[CHUNK];
    private int curLen;
    private int odd = -1;

    private VlcAiPipe(File fifo, Clock clock, long startMs) {
        this.fifo = fifo;
        this.clock = clock;
        this.baseMs = Math.max(0, startMs);
    }

    /** Makes a fresh named pipe in the cache folder and starts reading it. Null if the phone can't. */
    static VlcAiPipe open(android.content.Context c, Clock clock, long startMs) {
        File[] old = c.getCacheDir().listFiles((d, n) -> n.startsWith("ai-audio-"));
        if (old != null) for (File o : old) //noinspection ResultOfMethodCallIgnored
            o.delete();
        File f = new File(c.getCacheDir(), "ai-audio-" + System.nanoTime() + ".pcm");
        try {
            android.system.Os.mkfifo(f.getAbsolutePath(), 0600);
        } catch (Exception e) {
            return null;
        }
        VlcAiPipe p = new VlcAiPipe(f, clock, startMs);
        p.start();
        return p;
    }

    /** The media option for VLC: show the film and copy its audio into the pipe. */
    String soutOption() {
        return ":sout=#duplicate{dst=display,dst=\"transcode{acodec=s16l,channels=1,samplerate=16000}"
                + ":std{access=file,mux=dummy,dst=" + fifo.getAbsolutePath() + "}\",select=\"audio\"}";
    }

    void attach(SubEngine a) { ai = a; }

    /** True once any sound came through: VLC can copy the audio on this phone. */
    boolean gotAudio() { return bytesRead > 0; }

    /** The user moved to {@code ms}: drop what is still in the pipe and count from there. */
    synchronized void seeked(long ms) {
        chunks.clear();
        times.clear();
        curLen = 0;
        odd = -1;
        baseMs = Math.max(0, ms);
        frames = 0;
        // what VLC wrote before the jump comes out at once; the new sound comes after the reload
        dropUntil = System.currentTimeMillis() + 300;
    }

    void close() {
        if (closed) return;
        closed = true;
        ai = null;
        if (sender != null) sender.interrupt();
        try { if (in != null) in.close(); } catch (IOException ignored) { }
        if (waiting) {
            // the reader still waits for VLC to open the pipe: open the other end ourselves to let it go
            Thread t = new Thread(() -> {
                try (FileOutputStream o = new FileOutputStream(fifo)) { o.flush(); } catch (Exception ignored) { }
                //noinspection ResultOfMethodCallIgnored
                fifo.delete();
            }, "ai-pipe-close");
            t.setDaemon(true);
            t.start();
        } else {
            //noinspection ResultOfMethodCallIgnored
            fifo.delete();
        }
    }

    private void start() {
        reader = new Thread(this::readLoop, "ai-pipe-read");
        reader.setDaemon(true);
        reader.start();
        sender = new Thread(this::sendLoop, "ai-pipe-send");
        sender.setDaemon(true);
        sender.start();
    }

    private void readLoop() {
        byte[] buf = new byte[8192];
        waiting = true;
        InputStream opened;
        try {
            opened = new FileInputStream(fifo);
        } catch (IOException e) {
            waiting = false;
            return;
        }
        waiting = false;
        try (InputStream s = opened) {
            in = s;
            while (!closed) {
                int n = s.read(buf);
                if (n < 0) {
                    // VLC closed its end (stopped or reloaded): wait for it to open the pipe again
                    if (closed) break;
                    reopen();
                    return;
                }
                if (n > 0) take(buf, n);
            }
        } catch (IOException ignored) {
        }
    }

    /** VLC reopens the pipe after a reload; read the new writer on a new stream. */
    private void reopen() {
        if (closed) return;
        reader = new Thread(this::readLoop, "ai-pipe-read");
        reader.setDaemon(true);
        reader.start();
    }

    private synchronized void take(byte[] b, int n) {
        bytesRead += n;
        if (System.currentTimeMillis() < dropUntil) return;
        int i = 0;
        if (odd >= 0 && n > 0) {
            push((short) ((odd & 0xff) | (b[0] << 8)));
            odd = -1;
            i = 1;
        }
        for (; i + 1 < n; i += 2) push((short) ((b[i] & 0xff) | (b[i + 1] << 8)));
        if (i < n) odd = b[i] & 0xff;
    }

    private void push(short v) {
        cur[curLen++] = v;
        if (curLen == CHUNK) {
            chunks.add(cur.clone());
            times.add(baseMs + frames * 1000 / RATE);
            frames += CHUNK;
            curLen = 0;
            while (chunks.size() > KEEP_CHUNKS) { chunks.poll(); times.poll(); }
        }
    }

    private void sendLoop() {
        while (!closed) {
            short[] c = null;
            long t = 0;
            SubEngine a = ai;
            if (a != null) {
                synchronized (this) {
                    Long head = times.peek();
                    if (head != null && head <= clock.position() + LEAD_MS) {
                        c = chunks.poll();
                        t = times.poll();
                    }
                }
            }
            if (c != null) {
                a.feed(c, c.length, t);
                continue;
            }
            try { Thread.sleep(50); } catch (InterruptedException e) { return; }
        }
    }
}
