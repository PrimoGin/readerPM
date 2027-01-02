package com.sonhoang.pikpakreader;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.util.ArrayList;
import java.util.Locale;

/** Built-in VLC player: plays almost anything (MKV, HEVC, AVI, ASS subtitles…). */
public class VlcPlayerActivity extends AppCompatActivity {

    private static final MediaPlayer.ScaleType[] SCALES = {
            MediaPlayer.ScaleType.SURFACE_BEST_FIT, MediaPlayer.ScaleType.SURFACE_FIT_SCREEN,
            MediaPlayer.ScaleType.SURFACE_FILL, MediaPlayer.ScaleType.SURFACE_16_9,
            MediaPlayer.ScaleType.SURFACE_4_3, MediaPlayer.ScaleType.SURFACE_ORIGINAL};
    private static final String[] SCALE_NAMES = {"Vừa màn hình", "Lấp đầy (cắt viền)", "Kéo giãn",
            "16:9", "4:3", "Gốc"};
    private static final float[] SPEEDS = {1f, 1.25f, 1.5f, 2f, 0.75f}; // same ring as ExoPlayer

    private LibVLC libVLC;
    private MediaPlayer mp;
    private VLCVideoLayout videoLayout;
    private View controls, loading;
    private TextView title, pos, dur, seekHint, speedBtn;
    private ImageView playPause;
    private SeekBar seek;

    private String url, fallback, fileId, movieKey, name;
    private ArrayList<String> subUrls;
    private long resumeAt;
    private boolean triedFallback, dragging, seekedToResume;
    /** Sơn 20/12: a web link VLC cannot read is tried once through {@link HlsProxy}, then handed to ExoPlayer. */
    private boolean triedProxy;
    /** A page's list being set up through HlsProxy: start() waits for it. */
    private boolean wrapping;
    private String webUrl;
    /** What VLC really opens for a film it cannot read by itself (content://…, "Tải tạm"): the app's own server. */
    private String served, servedOf;
    /** Files of the same phone folder, as in {@link PlayerActivity}. */
    private ArrayList<String> qUrls, qNames;
    private int qIdx = -1;
    private View prevBtn, nextBtn;
    /** The screen is shown: a film opens only then (an answer may come after Sơn left). */
    private boolean started;
    /** Kept over a film opened again (back from another app, a new size of the words): playing or paused, the sound chosen. */
    private boolean wantPlay = true;
    private int audioPicked = -2, spuPicked = -2;
    /** Opened again while paused: VLC only shows a picture once it plays, so it plays silently up to the first one. */
    private boolean pauseSoon;
    /** The film waits for its AI subtitles ("Chờ phụ đề"), not because Sơn paused it. */
    private boolean aiHeld;
    /** Where the film last ended too early (a stream cut off), so it is opened again only once there. */
    private long cutAt = -1;
    /** The small window goes on with the film: what serves it stays. */
    private boolean toMini;
    private int scaleIndex = 0, speedIndex = 0;
    private SpeedRing speedRing;
    private long length = 0;
    /** Giao diện Fragma for the player: Mist-style controls and, for films with chapters, the chapter strip. */
    private boolean fragma;
    private FragmaPlayer.ChapterTrack chapters;
    private boolean chaptersRead;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideControls = () -> {
        if (mp != null && mp.isPlaying() && !dragging) controls.setVisibility(View.GONE);
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // players and the picture viewer stay dark in the light theme too
        getDelegate().setLocalNightMode(androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        rotate = new PlayerRotate(this);
        setContentView(R.layout.activity_vlc);
        TorrentHint.attach(this);   // torrent being watched: what the player waits for
        videoLayout = findViewById(R.id.video);
        controls = findViewById(R.id.controls);
        loading = findViewById(R.id.loading);
        title = findViewById(R.id.title);
        pos = findViewById(R.id.pos);
        dur = findViewById(R.id.dur);
        seek = findViewById(R.id.seek);
        seekHint = findViewById(R.id.seekHint);
        playPause = findViewById(R.id.playPause);
        speedBtn = findViewById(R.id.btnSpeed);
        speedRing = new SpeedRing(this);
        ((android.widget.FrameLayout) findViewById(R.id.root)).addView(speedRing,
                new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT));

        int dp = Math.round(getResources().getDisplayMetrics().density);
        aiText = new SubText(this);
        aiText.setTextSize(18);
        aiText.setGravity(android.view.Gravity.CENTER);
        aiText.setPadding(dp * 10, dp * 4, dp * 10, dp * 4);
        aiText.setMaxLines(3);
        aiText.setVisibility(View.GONE);
        android.widget.FrameLayout.LayoutParams al = new android.widget.FrameLayout.LayoutParams(-2, -2,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
        al.bottomMargin = dp * 12;
        al.leftMargin = al.rightMargin = dp * 24;
        ((android.widget.FrameLayout) findViewById(R.id.root)).addView(aiText, 1, al);
        aiText.post(this::place);
        View root = findViewById(R.id.root);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (b - t != ob - ot || r - l != or - ol) aiText.post(this::place); });
        // the buttons come and go in many places here: showing or hiding them always lays the screen out again
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            int now = controls.getVisibility() == View.VISIBLE ? dp * 72 : 0;
            if (now == bar) return;
            bar = now;
            SubLook.raise(aiText, bar);
            deck.bar(bar);
        });
        deck = new SubDeck(this, findViewById(R.id.root), 1, deckHost);
        swapBtn = new TextView(this);
        swapBtn.setText("Đổi A / B");
        swapBtn.setTextColor(0xFFFFFFFF);
        swapBtn.setTextSize(14);
        swapBtn.setGravity(android.view.Gravity.CENTER);
        swapBtn.setBackgroundResource(R.drawable.bg_badge_dark);
        swapBtn.setPadding(dp * 14, 0, dp * 14, 0);
        swapBtn.setVisibility(View.GONE);
        swapBtn.setOnClickListener(v -> { deck.swap(); scheduleHide(); });
        android.widget.FrameLayout.LayoutParams wl = new android.widget.FrameLayout.LayoutParams(-2, dp * 44,
                android.view.Gravity.TOP | android.view.Gravity.END);
        wl.topMargin = dp * 72;
        wl.rightMargin = dp * 24;
        ((android.view.ViewGroup) controls).addView(swapBtn, wl);

        if (savedInstanceState != null)        // the file on the screen may not be the one this was opened with
            for (String k : new String[]{"url", "fileId", "name"})
                if (savedInstanceState.containsKey(k)) getIntent().putExtra(k, savedInstanceState.getString(k));
        url = getIntent().getStringExtra("url");
        fallback = getIntent().getStringExtra("fallback");
        fileId = getIntent().getStringExtra("fileId");
        movieKey = getIntent().getStringExtra("movieKey");
        name = getIntent().getStringExtra("name");
        LocalSubs.forPlayer(this, getIntent(), movieKey, name);
        subUrls = getIntent().getStringArrayListExtra("subUrls");
        deck.set(subUrls, getIntent().getStringArrayListExtra("subNames"),
                !getIntent().getBooleanExtra("subsQuiet", false));
        resumeAt = getIntent().getLongExtra("resume", 0);
        if (savedInstanceState != null) {
            resumeAt = savedInstanceState.getLong("pos", resumeAt);
            url = savedInstanceState.getString("url", url);
            triedFallback = savedInstanceState.getBoolean("fb", false);
            scaleIndex = savedInstanceState.getInt("scale", 0);
            speedIndex = Math.floorMod(savedInstanceState.getInt("speed", 0), SPEEDS.length);
            wantPlay = savedInstanceState.getBoolean("play", true);
        } else {
            // the next episode carries on as the one before (playNext)
            aiTarget = getIntent().getStringExtra("ai");
            scaleIndex = Math.floorMod(getIntent().getIntExtra("scale", 0), SCALES.length);
            speedIndex = Math.floorMod(getIntent().getIntExtra("speed", 0), SPEEDS.length);
            sleepAt = getIntent().getLongExtra("sleepAt", 0);
            float rate = getIntent().getFloatExtra("rate", 0);          // from ExoPlayer or the small window
            for (int k = 0; k < SPEEDS.length; k++) if (Math.abs(SPEEDS[k] - rate) < 0.01f) speedIndex = k;
        }
        if (speedIndex != 0) speedBtn.setText(PlayerGestures.label(SPEEDS[speedIndex]));
        if (sleepAt > System.currentTimeMillis())
            ((TextView) findViewById(R.id.btnSleep)).setText((sleepAt - System.currentTimeMillis() + 59_999) / 60_000 + "'");
        qUrls = getIntent().getStringArrayListExtra("queueUrls");
        qNames = getIntent().getStringArrayListExtra("queueNames");
        qIdx = savedInstanceState != null ? savedInstanceState.getInt("qIdx", -1) : getIntent().getIntExtra("queueIndex", -1);
        if (qUrls == null || qUrls.size() < 2 || qIdx < 0 || qIdx >= qUrls.size()) { qUrls = null; qIdx = -1; }
        title.setText(name == null ? "" : name);
        loop = new AbLoop(this, new AbLoop.Host() {
            @Override public long at() { return deckHost.position(); }
            @Override public void seek(long ms) { if (mp != null) jumpTo(ms); }
            @Override public void say(String t) { flash(t); scheduleHide(); }
        });
        android.widget.LinearLayout.LayoutParams ll = new android.widget.LinearLayout.LayoutParams(-2, dp * 40);
        ll.leftMargin = dp * 10;
        ((android.view.ViewGroup) dur.getParent()).addView(loop.button, ll);
        pipReceiver = Pip.listen(this, this::togglePlay);

        findViewById(R.id.back).setOnClickListener(v -> finish());
        playPause.setOnClickListener(v -> togglePlay());
        findViewById(R.id.rew).setOnClickListener(v -> seekBy(-10_000));
        findViewById(R.id.fwd).setOnClickListener(v -> seekBy(10_000));
        prevBtn = findViewById(R.id.prevFile);
        nextBtn = findViewById(R.id.nextFile);
        prevBtn.setOnClickListener(v -> playQueue(qIdx - 1));
        nextBtn.setOnClickListener(v -> playQueue(qIdx + 1));
        queueButtons();
        fragma = Fragma.part(this, Fragma.PLAYER);
        if (fragma) {
            FragmaPlayer.style(this, findViewById(R.id.rew), playPause, findViewById(R.id.fwd), seek);
            FragmaPlayer.style(this, prevBtn, null, nextBtn, null);
            FragmaPlayer.glassRow(this, (View) playPause.getParent());
        }
        findViewById(R.id.btnSub).setOnClickListener(v -> { deck.show(); scheduleHide(); });
        View linkBtn = findViewById(R.id.btnLink);
        if (getIntent().getBooleanExtra("web", false)) {
            linkBtn.setVisibility(View.VISIBLE);
            linkBtn.setOnClickListener(v -> {
                if (mp != null && mp.isPlaying()) mp.pause();
                PlayerLauncher.linkMenu(this, webUrl != null ? webUrl : url, name, getIntent().getStringExtra("referer"),
                        getIntent().getStringExtra("ua"), getIntent().getStringExtra("cookie"));
            });
        }
        findViewById(R.id.btnAudio).setOnClickListener(v -> chooseAudio());
        aiBtn = findViewById(R.id.btnAi);
        aiBtn.setOnClickListener(v -> { aiMenu(v); scheduleHide(); });
        findViewById(R.id.btnRotate).setOnClickListener(v -> { flash(rotate.flip()); scheduleHide(); });
        findViewById(R.id.btnAspect).setOnClickListener(v -> {
            scaleIndex = (scaleIndex + 1) % SCALES.length;
            if (mp != null) mp.setVideoScale(SCALES[scaleIndex]);
            flash(SCALE_NAMES[scaleIndex]);
        });
        speedBtn.setOnClickListener(v -> {
            speedIndex = (speedIndex + 1) % SPEEDS.length;
            if (mp != null) mp.setRate(SPEEDS[speedIndex]);
            String s = PlayerGestures.label(SPEEDS[speedIndex]);
            speedBtn.setText(s);
            speedRing.show(s);
            scheduleHide();
        });

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (fromUser && length > 0) pos.setText(MovieActivity.time(length * p / 1000));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                if (mp != null && length > 0) jumpTo(length * s.getProgress() / 1000);
                scheduleHide();
            }
        });

        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                if (controls.getVisibility() == View.VISIBLE) controls.setVisibility(View.GONE);
                else { controls.setVisibility(View.VISIBLE); scheduleHide(); }
                return true;
            }
            @Override public boolean onDoubleTap(@NonNull MotionEvent e) {
                // right half: 10 s ahead, left half: 10 s back (double taps in a row add up)
                float x = e.getX(), w = findViewById(R.id.root).getWidth();
                seekBy(x < w / 2 ? -10_000 : 10_000);
                return true;
            }
            @Override public void onLongPress(@NonNull MotionEvent e) {
                // hold the screen: 2x until the finger lifts
                if (mp == null || !mp.isPlaying() || swipeMode > 0) return;
                holding2x = true;
                mp.setRate(2f);
                findViewById(R.id.root).performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                seekHint.setText("2×  ▸▸");
                seekHint.setVisibility(View.VISIBLE);
                handler.removeCallbacks(hideHint);
            }
        });
        View touch = findViewById(R.id.root);
        touch.setOnTouchListener((v, ev) -> {
            int act = ev.getActionMasked();
            if (holding2x && (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL)) {
                holding2x = false;
                if (mp != null) mp.setRate(SPEEDS[speedIndex]);
                flash(SPEEDS[speedIndex] == 1f ? "1×" : SPEEDS[speedIndex] + "×");
            }
            if (!holding2x && swipe(v, ev)) return true;
            gd.onTouchEvent(ev);
            return true;
        });
        findViewById(R.id.btnMini).setOnClickListener(v -> {
            long pos = mp != null ? mp.getTime() : resumeAt;
            if (url == null) return;
            MiniPlayer.start(this, new android.content.Intent(getIntent()).putExtra("url", webUrl != null ? webUrl : url)
                    .putExtra("queueIndex", qIdx), webUrl != null && !webUrl.equals(url) ? url : null, pos, SPEEDS[speedIndex]);
            toMini = true;
            finish();
            overridePendingTransition(0, 0);
        });
        TextView sleepBtn = findViewById(R.id.btnSleep);
        sleepBtn.setOnClickListener(v -> {
            sleepIndex = (sleepIndex + 1) % SLEEP_MIN.length;
            handler.removeCallbacks(sleepStop);
            int m = SLEEP_MIN[sleepIndex];
            sleepAt = m > 0 ? System.currentTimeMillis() + m * 60_000L : 0;
            if (m > 0) {
                handler.postDelayed(sleepStop, m * 60_000L);
                sleepBtn.setText(m + "'");
                hint("Tự dừng sau " + m + " phút");
            } else {
                sleepBtn.setText("");
                hint("Tắt hẹn giờ");
            }
            scheduleHide();
        });
        controls.setOnTouchListener((v, ev) -> {
            gd.onTouchEvent(ev);
            return true;
        });
        hideBars();
    }

    // ------------------------------------------------------------------ sleep timer and swipe gestures

    private static final int[] SLEEP_MIN = {0, 15, 30, 45, 60, 90};
    private int sleepIndex = 0;
    /** When the sleep timer pauses (0: off): kept over a reopened film and into the next episode. */
    private long sleepAt;
    /** The card "Bản tiếp theo…" while it counts down. */
    private TextView nextCard;
    private final Runnable sleepStop = () -> {
        if (mp != null && mp.isPlaying()) mp.pause();
        wantPlay = false;
        sleepIndex = 0;
        sleepAt = 0;
        if (nextCard != null) { finish(); return; }
        ((TextView) findViewById(R.id.btnSleep)).setText("");
        hint("Đã tạm dừng theo hẹn giờ");
    };

    private void hint(String text) { flash(text); }

    private float downX, downY, startValue;
    private int swipeMode;            // 0 none, 1 brightness (left), 2 volume (right), -1 not a swipe
    private android.media.AudioManager audio;

    /** Vertical swipe: left half brightness, right half volume. Returns true while it owns the touch. */
    private LevelHud levelHud;

    /** The brightness / volume bar, made on first use over the video. */
    private LevelHud levels() {
        if (levelHud == null) {
            levelHud = new LevelHud(this);
            android.view.ViewGroup root = findViewById(R.id.root);
            root.addView(levelHud, new android.view.ViewGroup.LayoutParams(-1, -1));
        }
        return levelHud;
    }

    private boolean swipe(View v, MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                swipeMode = 0;
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dx = ev.getX() - downX, dy = ev.getY() - downY;
                float slop = 24 * getResources().getDisplayMetrics().density;
                if (swipeMode == 0) {
                    if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                        swipeMode = downX < v.getWidth() / 2f ? 1 : 2;
                        if (audio == null) audio = getSystemService(android.media.AudioManager.class);
                        if (swipeMode == 1) {
                            float b = getWindow().getAttributes().screenBrightness;
                            if (b < 0) {
                                try {
                                    b = android.provider.Settings.System.getInt(getContentResolver(),
                                            android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
                                } catch (Exception e) { b = 0.5f; }
                            }
                            startValue = b;
                        } else {
                            startValue = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
                        }
                    } else if (Math.abs(dx) > slop) {
                        swipeMode = -1;
                    }
                }
                if (swipeMode == 1) {
                    float b = Math.max(0.01f, Math.min(1f, startValue - dy / (v.getHeight() * 0.8f)));
                    android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = b;
                    getWindow().setAttributes(lp);
                    levels().show(LevelHud.BRIGHTNESS, true, b);
                    return true;
                }
                if (swipeMode == 2) {
                    int max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
                    int vol = Math.max(0, Math.min(max, Math.round(startValue - dy / (v.getHeight() * 0.8f) * max)));
                    audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, vol, 0);
                    levels().show(LevelHud.VOLUME, false, vol / (float) max);
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean mine = swipeMode > 0;
                if (mine) levels().hideSoon();
                swipeMode = 0;
                return mine;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        start();
        deck.start();
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        deck.stop();
        keepState();
        stopAi();
        release();
        if (keys != null) { keys.close(); keys = null; }        // the headphones' buttons are another app's now
        if (nextCard != null || Pip.active(this)) finish();   // left during the countdown, or the small window was closed
    }

    private android.content.BroadcastReceiver pipReceiver;

    private PlayerRotate rotate;

    /** The picture's size turned by the file's stored rotation, for choosing upright or sideways. */
    private void checkShape() {
        try {
            org.videolan.libvlc.interfaces.IMedia.VideoTrack t = mp == null ? null : mp.getCurrentVideoTrack();
            if (t == null) return;
            int[] s = videoSize();
            int w = s[0], h = s[1];
            if (t.orientation >= org.videolan.libvlc.interfaces.IMedia.VideoTrack.Orientation.LeftTop) { int x = w; w = h; h = x; }
            rotate.video(w, h);
        } catch (Throwable ignored) { }
    }

    private int[] videoSize() {
        try {
            org.videolan.libvlc.interfaces.IMedia.VideoTrack t = mp == null ? null : mp.getCurrentVideoTrack();
            if (t != null) {
                int w = t.width, h = t.height;
                if (t.sarNum > 0 && t.sarDen > 0) w = w * t.sarNum / t.sarDen;
                return new int[]{w, h};
            }
        } catch (Throwable ignored) { }
        return new int[]{0, 0};
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (mp != null && mp.isPlaying() && android.os.Build.VERSION.SDK_INT < 31) {
            int[] s = videoSize();
            Pip.enter(this, true, s[0], s[1]);
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPip, @NonNull android.content.res.Configuration cfg) {
        super.onPictureInPictureModeChanged(inPip, cfg);
        if (inPip) {
            handler.removeCallbacks(hideControls);
            controls.setVisibility(View.GONE);
            seekHint.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onDestroy() {
        if (keys != null) { keys.close(); keys = null; }
        handler.removeCallbacks(sleepStop);
        if (webUrl != null && !toMini) HlsProxy.stop(url);   // the film went through HlsProxy: no more pieces fetched ahead
        LocalServer.drop(served);
        Pip.stop(this, pipReceiver);
        super.onDestroy();
    }

    /** The film's state for opening it again. Before {@link #stopAi}, which plays a film that waits for its words. */
    private void keepState() {
        if (mp == null) return;
        // (nothing but a pause counts: a film still opening, cut off or at its end was meant to play)
        wantPlay = mp.getPlayerState() != PAUSED && !pauseSoon || aiHeld || keys != null && keys.goesOn();
    }

    /** libvlc_Paused */
    private static final int PAUSED = 4;

    /** File {@code i} of the folder, in this same player. */
    private void playQueue(int i) {
        if (qUrls == null || i < 0 || i >= qUrls.size()) return;
        stopAi();
        release();
        qIdx = i;
        url = qUrls.get(i);
        name = qNames != null && i < qNames.size() ? qNames.get(i) : null;
        fileId = "local:" + url;
        fallback = null;
        webUrl = null;
        triedFallback = triedProxy = false;
        wantPlay = true;
        audioPicked = spuPicked = spuWanted = -2;
        spuNone = false;
        aiLive = false;
        cutAt = -1;
        length = 0;
        catSub = null;
        chaptersRead = false;
        if (chapters != null) { ((android.view.ViewGroup) controls).removeView(chapters); chapters = null; }
        resumeAt = Prefs.resumeMs(this, fileId);
        getIntent().putExtra("url", url).putExtra("fileId", fileId).putExtra("name", name).putExtra("queueIndex", i);
        for (String k : new String[]{"fallback", "subUrls", "subNames", PlayerActivity.FROM_EXO}) getIntent().removeExtra(k);
        LocalSubs.forPlayer(this, getIntent(), movieKey, name);
        subUrls = getIntent().getStringArrayListExtra("subUrls");
        deck.set(subUrls, getIntent().getStringArrayListExtra("subNames"));
        title.setText(name == null ? "" : name);
        pos.setText(MovieActivity.time(0));
        dur.setText(MovieActivity.time(0));
        seek.setProgress(0);
        queueButtons();
        start();
    }

    private void queueButtons() {
        for (View b : new View[]{prevBtn, nextBtn}) {
            boolean on = qUrls != null && (b == prevBtn ? qIdx > 0 : qIdx + 1 < qUrls.size());
            b.setVisibility(qUrls == null ? View.GONE : View.VISIBLE);
            b.setEnabled(on);
            b.setAlpha(on ? 1f : 0.35f);
        }
    }

    /** VLC reads neither Android's addresses nor the app's cache: those come through the app's own server. */
    private boolean needsServer() {
        return (url.startsWith("content:") || MediaCache.offline(url)) && !url.equals(servedOf);
    }

    private void start() {
        if (mp != null || url == null || wrapping || !started) return;
        if (needsServer()) {
            wrapping = true;
            loading.setVisibility(View.VISIBLE);
            LocalServer.drop(served);
            served = null;
            String of = url, file = name == null || name.isEmpty() ? "video" : name;
            App.bg(() -> MediaCache.offline(of) ? MediaCache.serve(this, of) : LocalServer.content(this, Uri.parse(of), file), u -> {
                wrapping = false;
                served = u;
                servedOf = of;
                if (isFinishing() || isDestroyed()) { LocalServer.drop(u); return; }
                start();
            }, e -> {
                wrapping = false;
                if (isFinishing() || isDestroyed()) return;
                loading.setVisibility(View.GONE);
                if (!of.equals(url)) { start(); return; }
                Toast.makeText(this, "Không mở được phim: " + App.errorText(e), Toast.LENGTH_LONG).show();
            });
            return;
        }
        String open = url.equals(servedOf) && served != null ? served : url;
        played = false;
        spuHidden = -2;
        timeAt = resumeAt;
        timeWhen = android.os.SystemClock.elapsedRealtime();
        if (sleepAt > 0) {   // release() clears the handler: the sleep timer goes on
            handler.removeCallbacks(sleepStop);
            handler.postDelayed(sleepStop, Math.max(0, sleepAt - System.currentTimeMillis()));
        }
        // a list taken from the page (kept on the phone): its pieces often sit behind a picture's header, which VLC
        // cannot read, so it goes through HlsProxy from the start, as every HLS film does on the iPhone (Sơn 26/12)
        if (!triedProxy && WebBrowserActivity.pageList(url)) {
            triedProxy = true;
            webUrl = url;
            long at = resumeAt;
            String ref = getIntent().getStringExtra("referer"), ua = getIntent().getStringExtra("ua"),
                    ck = getIntent().getStringExtra("cookie");
            loading.setVisibility(View.VISIBLE);
            wrapping = true;
            App.bg(() -> HlsProxy.wrap(this, webUrl, ref, ua, ck), local -> {
                wrapping = false;
                if (isFinishing() || isDestroyed()) return;
                if (!started) { triedProxy = false; url = webUrl; webUrl = null; resumeAt = at; return; }     // again when Sơn is back
                if (local == null) { toExo(at); return; }
                url = local;
                start();
            }, e -> {
                wrapping = false;
                if (!started) { triedProxy = false; url = webUrl; webUrl = null; resumeAt = at; return; }
                toExo(at);
            });
            return;
        }
        ArrayList<String> opts = new ArrayList<>();
        opts.add("--http-reconnect");
        opts.add("--network-caching=" + vlcCaching());
        opts.add("--audio-time-stretch");
        opts.add("--subsdec-encoding=UTF-8");
        // the film's own subtitles: size and height from "Chỉnh phụ đề" (VLC 3 takes them only when it opens)
        if (SubLook.size(this) != 100) opts.add("--sub-text-scale=" + SubLook.size(this));
        if (SubLook.lift(this) > 0) opts.add("--sub-margin=" + getResources().getDisplayMetrics().heightPixels * SubLook.lift(this) / 100);
        SubLook.vlc(this, opts);
        libVLC = new LibVLC(this, opts);
        mp = new MediaPlayer(libVLC);
        mp.attachViews(videoLayout, null, true, false);

        Media media = new Media(libVLC, Uri.parse(open));
        media.setHWDecoderEnabled(true, false);
        String ua = getIntent().getStringExtra("ua");
        media.addOption(":http-user-agent=" + (ua != null && !ua.isEmpty() ? ua : PikPakApi.USER_AGENT));
        String ref = getIntent().getStringExtra("referer");
        if (ref != null && !ref.isEmpty()) media.addOption(":http-referrer=" + ref);
        media.addOption(":network-caching=" + vlcCaching());
        int lvl = Prefs.bufferLevel(this);
        if (lvl > 0 && webUrl == null) {   // through HlsProxy the pieces are fetched ahead there
            // read ahead in a native buffer (KiB): keeps going through short signal drops
            media.addOption(":prefetch-buffer-size=" + (lvl == 1 ? 153600 : 307200));
            media.addOption(":prefetch-read-size=1048576");
        }
        aiPos = resumeAt;
        aiWatchPosted = false;
        if (needsPipe() && !aiNoSout) {
            pipe = VlcAiPipe.open(this, () -> aiPos, resumeAt);
            if (pipe != null) {
                // show the film and copy its sound for the AI subtitles; start exactly here so the count matches
                media.addOption(pipe.soutOption());
                if (resumeAt > 0) {
                    media.addOption(String.format(Locale.ROOT, ":start-time=%.3f", resumeAt / 1000.0));
                    seekedToResume = true;
                }
            }
        }
        mp.setMedia(media);
        media.release();
        if (subUrls != null) {
            for (int i = 0; i < subUrls.size(); i++) {
                // files the app reads are drawn by it (SubDeck); VLC gets only what it alone can show
                ArrayList<String> sn = getIntent().getStringArrayListExtra("subNames");
                if (sn != null && i < sn.size() && SubDeck.readable(sn.get(i))) continue;
                mp.addSlave(IMedia.Slave.Type.Subtitle, Uri.parse(subUrls.get(i)), i == 0 && !deck.on());
            }
        }
        if (pipe == null) seekedToResume = resumeAt <= 0;
        if (keys == null) keys = new MediaKeys(this, keysHost);
        mp.setEventListener(this::onEvent);
        mp.setVideoScale(SCALES[scaleIndex]);
        aiHeld = false;
        pauseSoon = !wantPlay;
        mp.setVolume(pauseSoon ? 0 : 100);
        mp.play();
        loading.setVisibility(View.VISIBLE);
        scheduleHide();
        if (aiTarget != null) {
            if (ai == null) startAi();
            else if (pipe != null) pipe.attach(ai);
        }
    }

    /** Milliseconds VLC waits/buffers before starting and after a stall (VLC allows up to 60 s). */
    private int vlcCaching() {
        // a film through HlsProxy: VLC waits for this much film before it starts, and on a server that gives each
        // connection a trickle 20 s took over a minute (Sơn 26/12, ExoPlayer starts after ~2.5 s); HlsProxy fetches
        // the next pieces ahead by itself, so VLC starts like ExoPlayer
        if (webUrl != null) return 3000;
        return new int[]{3000, 20000, 60000}[Prefs.bufferLevel(this)];
    }

    private void onEvent(MediaPlayer.Event ev) {
        switch (ev.type) {
            case MediaPlayer.Event.Vout:
                checkShape();
                break;
            case MediaPlayer.Event.Playing:
                loading.setVisibility(View.GONE);
                checkShape();
                { int[] s = videoSize(); Pip.update(this, true, s[0], s[1]); }
                morph(R.drawable.ic_pause);
                if (spuWanted != -2 && mp != null) {
                    // opened again for a new size: the same subtitle as before
                    mp.setSpuTrack(spuWanted);
                    spuWanted = -2;
                }
                keepTracks();
                handler.postDelayed(this::keepTracks, 600);       // VLC picks the film's own a moment later
                handler.postDelayed(this::keepTracks, 2000);
                if (pauseSoon) mp.setVolume(0);         // (not kept from before the sound was opened)
                if (ai != null) ai.resume();
                if (pipe != null && !aiWatchPosted) { aiWatchPosted = true; handler.postDelayed(aiWatch, 12_000); }
                if (!seekedToResume) {
                    seekedToResume = true;
                    jumpTo(resumeAt);
                    flash("Tiếp tục từ " + MovieActivity.time(resumeAt));
                }
                if (SPEEDS[speedIndex] != 1f) mp.setRate(SPEEDS[speedIndex]);
                scheduleHide();
                keysChanged();
                break;
            case MediaPlayer.Event.Paused:
                morph(R.drawable.ic_play);
                keysChanged();
                if (ai != null) ai.pause();
                if (!Pip.active(this)) controls.setVisibility(View.VISIBLE);
                { int[] s = videoSize(); Pip.update(this, false, s[0], s[1]); }
                break;
            case MediaPlayer.Event.Buffering:
                loading.setVisibility(ev.getBuffering() < 100f ? View.VISIBLE : View.GONE);
                break;
            case MediaPlayer.Event.LengthChanged:
                length = ev.getLengthChanged();
                dur.setText(MovieActivity.time(length));
                keysChanged();
                break;
            case MediaPlayer.Event.TimeChanged:
                long t = ev.getTimeChanged();
                aiPos = t;
                timeAt = t;
                timeWhen = android.os.SystemClock.elapsedRealtime();
                if (t > 0) played = true;
                if (pauseSoon && t > 0 && seekedToResume && mp != null) {
                    pauseSoon = false;
                    mp.pause();
                    mp.setVolume(100);
                }
                if (length <= 0 && mp != null) {
                    length = mp.getLength();
                    if (length > 0) dur.setText(MovieActivity.time(length));
                }
                if (fragma && !chaptersRead && length > 0) { chaptersRead = true; showChapters(); }
                if (chapters != null) chapters.update(t);
                if (!dragging) {
                    pos.setText(MovieActivity.time(t));
                    if (length > 0) seek.setProgress((int) (t * 1000 / length));
                }
                loading.setVisibility(View.GONE);
                break;
            case MediaPlayer.Event.EndReached:
                if (!played && getIntent().getBooleanExtra("web", false)) {
                    // a web film VLC gives up at once ends with no error at all: the same way out as an error
                    failed();
                    break;
                }
                if (loop.on()) {        // the stretch ran to the very end: VLC must open the film again to go back
                    long[] ab = loop.keep();
                    handler.post(() -> {
                        release();              // (it notes the place where VLC stopped)
                        resumeAt = ab[0];
                        start();
                        loop.back(ab);
                    });
                    break;
                }
                // a stream cut off (network, a link that ran out) ends in VLC without an error, like a film watched through
                if (length > 0 && timeAt < length - Math.max(30_000, length / 50)) {
                    long at = timeAt;
                    boolean again = cutAt < 0 || Math.abs(at - cutAt) > 10_000;
                    cutAt = at;
                    boolean file = url != null && (url.startsWith("file:") || url.startsWith("content:"));
                    if (fileId != null) Prefs.saveResume(this, fileId, movieKey, at, length);
                    if (again) {
                        handler.post(() -> { release(); resumeAt = at; start(); });
                        break;
                    }
                    if (!file) {
                        App.bg(() -> { PlayLog.add(getApplicationContext(), "VLC: phim ngắt ở phút " + MovieActivity.time(at) + " / "
                                + MovieActivity.time(length) + " · " + PlayLog.from(webUrl != null ? webUrl : url)); return null; }, x -> { }, x -> { });
                        resumeAt = at;
                        Toast.makeText(this, "Phim bị ngắt ở phút " + MovieActivity.time(at) + ". Xem lại mạng rồi mở lại, app đã nhớ chỗ này.", Toast.LENGTH_LONG).show();
                        fileId = null;          // the place is kept above
                        finish();
                        break;
                    }
                    // a file on the phone shorter than it says: this is its real end
                }
                if (fileId != null) Prefs.saveResume(this, fileId, movieKey, length, length);
                resumeAt = 0;
                if (qUrls != null && qIdx + 1 < qUrls.size()) { handler.post(() -> playQueue(qIdx + 1)); break; }
                if (!offerNext()) finish();
                break;
            case MediaPlayer.Event.EncounteredError:
                failed();
                break;
            default:
                break;
        }
    }

    /** Headphones and calls; made with the first film. */
    private MediaKeys keys;
    private AbLoop loop;

    private final MediaKeys.Host keysHost = new MediaKeys.Host() {
        @Override public boolean playing() { return mp != null && mp.isPlaying(); }
        @Override public void play() { if (mp != null && !mp.isPlaying()) { aiHeld = false; mp.play(); } }
        @Override public void pause() { if (mp != null && mp.isPlaying()) mp.pause(); }
        @Override public void seek(long ms) { if (mp != null) { jumpTo(ms); keysChanged(); } }
        @Override public long at() { return mp == null ? resumeAt : Math.max(0, deckHost.position()); }
        @Override public long length() { return length; }
        @Override public float speed() { return mp == null ? 1f : mp.getRate(); }
        @Override public String title() { return name; }
    };

    private void keysChanged() { if (keys != null) keys.changed(); }

    /** VLC showed some of the film since it was opened. */
    private boolean played;

    /** VLC cannot read the film: the other link, then HlsProxy, then ExoPlayer. */
    private void failed() {
        if (mp == null) return;
        if (pipe != null) { aiFailed(); return; }
        if (!triedFallback && fallback != null && !fallback.isEmpty() && !fallback.equals(url)) {
            triedFallback = true;
            resumeAt = mp.getTime();
            url = fallback;
            handler.post(() -> { release(); start(); });
        } else if (!triedProxy && url != null && url.startsWith("http") && (!url.startsWith("http://127.0.0.1") || WebBrowserActivity.pageList(url))) {
            // an HLS film with pieces VLC cannot read (a picture's header in front, AES…): clean it on the way
            triedProxy = true;
            webUrl = url;
            long at = mp.getTime() > 0 ? mp.getTime() : resumeAt;
            String ref = getIntent().getStringExtra("referer"), ua = getIntent().getStringExtra("ua"),
                    ck = getIntent().getStringExtra("cookie");
            App.bg(() -> HlsProxy.wrap(this, webUrl, ref, ua, ck), local -> {
                if (isFinishing() || isDestroyed()) return;
                if (!started) { triedProxy = false; url = webUrl; webUrl = null; resumeAt = at; return; }     // again when Sơn is back
                if (local == null) { toExo(at); return; }
                url = local;
                resumeAt = at;
                release();
                resumeAt = at;
                start();
            }, e -> {
                if (!started) { triedProxy = false; url = webUrl; webUrl = null; resumeAt = at; return; }
                toExo(at);
            });
        } else {
            toExo(mp.getTime() > 0 ? mp.getTime() : resumeAt);
        }
    }

    /** The film's next episode, when this one ends: a card with a 5-second countdown, as in ExoPlayer. False: nothing follows. */
    private boolean offerNext() {
        ArrayList<String> ids = getIntent().getStringArrayListExtra("nextIds"), names = getIntent().getStringArrayListExtra("nextNames");
        if (ids == null || ids.isEmpty() || nextCard != null || Pip.active(this)) return false;
        String label = names != null && !names.isEmpty() ? names.get(0) : "";
        float d = getResources().getDisplayMetrics().density;
        TextView card = new TextView(this);
        nextCard = card;
        card.setTextColor(0xFFFFFFFF);
        card.setTextSize(14);
        card.setTypeface(null, android.graphics.Typeface.BOLD);
        card.setBackgroundResource(R.drawable.bg_badge_dark);
        card.setPadding((int) (16 * d), (int) (12 * d), (int) (16 * d), (int) (12 * d));
        card.setMaxWidth((int) (320 * d));
        card.setMaxLines(4);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-2, -2,
                android.view.Gravity.BOTTOM | android.view.Gravity.END);
        lp.setMargins(0, 0, (int) (24 * d), (int) (90 * d));
        ((android.widget.FrameLayout) findViewById(R.id.root)).addView(card, lp);
        loading.setVisibility(View.GONE);
        int[] left = {5};
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (nextCard != card || isFinishing()) return;
            if (left[0] <= 0) { card.setOnTouchListener(null); card.setOnClickListener(null); playNext(ids, names); return; }
            Ui.lead(card, R.drawable.ic_play_fill, 0xFFFFFFFF, 16, "Bản tiếp theo sau " + left[0] + " giây\n" + label
                    + "\nChạm để phát ngay · vuốt đi để đóng");
            left[0]--;
            handler.postDelayed(tick[0], 1000);
        };
        card.setOnClickListener(v -> { left[0] = 0; handler.removeCallbacks(tick[0]); tick[0].run(); });
        card.setOnTouchListener(new View.OnTouchListener() {
            float x0;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) x0 = e.getRawX();
                if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(e.getRawX() - x0) > 60 * d) { finish(); return true; }
                return false;
            }
        });
        tick[0].run();
        return true;
    }

    /** Opens the next episode in a new player, so nothing of this film (subtitles, chapters, sound copy) is left in it. */
    private void playNext(ArrayList<String> ids, ArrayList<String> names) {
        nextCard.setText("Đang mở bản tiếp theo…");
        PikPakApi.Share sh = (PikPakApi.Share) getIntent().getSerializableExtra("share");
        String id = ids.get(0);
        App.bg(() -> sh == null ? App.api(this).getFile(id) : App.api(this).shareFile(sh, id), f -> {
            if (isFinishing() || isDestroyed()) return;
            String link = f.bestLink(false);
            if (link == null || link.isEmpty()) {
                Toast.makeText(this, "PikPak chưa cấp link cho bản tiếp theo", Toast.LENGTH_LONG).show();
                finish();
                return;
            }
            android.content.Intent i = new android.content.Intent(getIntent())
                    .putExtra("url", link)
                    .putExtra("fallback", f.bestLink(true))
                    .putExtra("fileId", f.id)
                    .putExtra("orig", f.originalLink())
                    .putExtra("name", Library.stripExt(f.name))
                    .putExtra("resume", Prefs.resumeMs(this, f.id))
                    .putStringArrayListExtra("nextIds", new ArrayList<>(ids.subList(1, ids.size())))
                    .putStringArrayListExtra("nextNames", names == null || names.isEmpty() ? new ArrayList<>()
                            : new ArrayList<>(names.subList(1, names.size())))
                    .putExtra("scale", scaleIndex)
                    .putExtra("speed", speedIndex)
                    .putExtra("sleepAt", sleepAt);
            if (aiTarget != null) i.putExtra("ai", aiTarget);
            else i.removeExtra("ai");
            startActivity(i);
            finish();
            overridePendingTransition(0, 0);
        }, e -> {
            if (isFinishing() || isDestroyed()) return;
            Toast.makeText(this, "Không mở được bản tiếp theo: " + App.errorText(e), Toast.LENGTH_LONG).show();
            finish();
        });
    }

    /** VLC could not play this web film: ExoPlayer takes it over at the same place (Sơn 20/12). */
    private void toExo(long at) {
        String u = webUrl != null ? webUrl : url;
        if (isFinishing() || isDestroyed()) return;
        // ExoPlayer could not play it either: it came from there
        boolean exoToo = getIntent().getBooleanExtra(PlayerActivity.FROM_EXO, false);
        boolean stay = exoToo || u == null || !u.startsWith("http") || MediaCache.offline(u) || u.startsWith("http://127.0.0.1") && !WebBrowserActivity.pageList(u);
        android.content.Context app = getApplicationContext();
        App.bg(() -> { PlayLog.add(app, "VLC: không mở được · phút " + MovieActivity.time(Math.max(0, at)) + " · " + PlayLog.from(u)
                + (stay ? " → dừng" : " → chuyển sang ExoPlayer")); return null; }, x -> { }, x -> { });
        if (stay) {
            loading.setVisibility(View.GONE);
            Toast.makeText(this, exoToo ? "Cả ExoPlayer và VLC đều không phát được phim này. Lý do nằm ở Cài đặt › Nhật ký lỗi phát."
                    : "VLC không phát được phim này. Thử ExoPlayer hoặc app khác.", Toast.LENGTH_LONG).show();
            return;
        }
        android.content.Intent i = new android.content.Intent(getIntent());
        i.setClass(this, PlayerActivity.class);
        i.putExtra("url", u);
        i.putExtra("resume", at);
        i.putExtra("rate", SPEEDS[speedIndex]);
        i.putExtra(PlayerActivity.FROM_VLC, true);
        Toast.makeText(this, "VLC không đọc được, chuyển sang ExoPlayer", Toast.LENGTH_SHORT).show();
        startActivity(i);
        finish();
    }

    private void release() {
        if (loop != null) loop.clear();
        if (started) keepState();       // (leaving the screen: kept already, before the AI was stopped)
        pauseSoon = false;
        handler.removeCallbacksAndMessages(null);
        if (pipe != null) { pipe.close(); pipe = null; }
        if (mp != null) {
            long t = mp.getTime();
            if (t > 0) resumeAt = t;
            if (fileId != null && t > 0) Prefs.saveResume(this, fileId, movieKey, t, mp.getLength());
            mp.setEventListener((MediaPlayer.EventListener) null);
            mp.detachViews();
        }
        // VLC's stop waits for its reading thread, which can sit for a long time on a slow piece (a web film through
        // HlsProxy): stopped on a thread of its own, never on the main one (Sơn 26/12: the app froze and was closed)
        MediaPlayer old = mp;
        LibVLC oldLib = libVLC;
        mp = null;
        libVLC = null;
        if (old != null || oldLib != null) STOPPER.execute(() -> {
            try {
                if (old != null) { old.stop(); old.release(); }
                if (oldLib != null) oldLib.release();
            } catch (RuntimeException ignored) { }
        });
    }

    /** One VLC at a time is stopped and let go here, in order. */
    private static final java.util.concurrent.ExecutorService STOPPER = java.util.concurrent.Executors.newSingleThreadExecutor();

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("pos", mp != null ? mp.getTime() : resumeAt);
        out.putString("url", webUrl != null ? webUrl : url);
        out.putString("fileId", fileId);
        out.putString("name", name);
        out.putBoolean("fb", triedFallback);
        out.putInt("scale", scaleIndex);
        out.putInt("speed", speedIndex);
        out.putInt("qIdx", qIdx);
        if (mp != null) keepState();
        out.putBoolean("play", wantPlay);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }

    // ------------------------------------------------------------------ controls

    /** Play / pause: the triangle splits into two bars and back (#474). */
    private PlayPauseDrawable playIcon;

    private void morph(int icon) {
        if (playIcon == null) {
            playIcon = new PlayPauseDrawable(this, fragma ? Fragma.onAccent(this) : 0xFFFFFFFF);
            playPause.setImageTintList(null);
            playPause.setImageDrawable(playIcon);
        }
        playIcon.setPlaying(icon == R.drawable.ic_pause, !Fx.reduced(this));
    }

    private void togglePlay() {
        if (mp == null) return;
        if (pauseSoon) { pauseSoon = false; mp.setVolume(100); scheduleHide(); return; }
        if (mp.isPlaying()) mp.pause();
        else { aiHeld = false; mp.play(); }
        scheduleHide();
    }

    private boolean holding2x;
    private long lastSeekAt, seekSum;

    /** Chapter Track (Giao diện Fragma): the film's own chapters, if it has two or more, over the seek bar. */
    private void showChapters() {
        try {
            MediaPlayer.Chapter[] ch = mp.getChapters(-1);
            if (ch == null || ch.length < 2) return;
            long[] starts = new long[ch.length];
            String[] names = new String[ch.length];
            for (int i = 0; i < ch.length; i++) {
                starts[i] = ch[i].timeOffset;
                names[i] = ch[i].name == null || ch[i].name.trim().isEmpty() ? "Chương " + (i + 1) : ch[i].name.trim();
            }
            chapters = new FragmaPlayer.ChapterTrack(this);
            chapters.set(starts, names, length, this::jumpTo);
            float d = getResources().getDisplayMetrics().density;
            android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-1, -2,
                    android.view.Gravity.BOTTOM);
            lp.bottomMargin = Math.round(58 * d);
            lp.leftMargin = lp.rightMargin = Math.round(10 * d);
            ((android.view.ViewGroup) controls).addView(chapters, lp);
        } catch (Throwable ignored) {
            // no chapter list from this file or this libVLC: the player stays as it is
        }
    }

    private void seekBy(long d) {
        if (mp == null) return;
        long now = System.currentTimeMillis();
        if (now - lastSeekAt > 1000 || Long.signum(seekSum) != Long.signum(d)) seekSum = 0;
        seekSum += d;
        lastSeekAt = now;
        long t = Math.max(0, mp.getTime() + d);
        if (length > 0) t = Math.min(t, length - 1000);
        jumpTo(t);
        flash((d > 0 ? "▸▸  +" : "◂◂  −") + Math.abs(seekSum / 1000) + " giây  ·  " + MovieActivity.time(t));
    }

    private void flash(String s) {
        seekHint.setText(s);
        seekHint.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideHint);
        handler.postDelayed(hideHint, 1200);
    }

    private final Runnable hideHint = () -> seekHint.setVisibility(View.GONE);

    private void scheduleHide() {
        handler.removeCallbacks(hideControls);
        handler.postDelayed(hideControls, 4000);
    }

    /** The subtitle files, drawn by the app. */
    private SubDeck deck;
    /** VLC tells the time four times a second: in between it is counted. */
    private long timeAt, timeWhen;

    /** The film's own subtitle gives way to a file or to the AI's words, and comes back after them. */
    private void syncSpu() {
        if (mp == null) return;
        int cur = mp.getSpuTrack();
        if (spuNone) {
            if (cur != -1) mp.setSpuTrack(-1);
        } else if (deck.on() || aiWords) {
            if (cur != -1) { spuHidden = cur; mp.setSpuTrack(-1); }
        } else if (spuHidden >= 0) {
            if (cur == -1) mp.setSpuTrack(spuHidden);
            spuHidden = -2;
        }
        spuTime();
    }

    /** The sound and the subtitle Sơn chose in this film, also after VLC opened it again; then {@link #syncSpu}. */
    private void keepTracks() {
        if (mp == null) return;
        if (audioPicked != -2 && mp.getAudioTrack() != audioPicked) mp.setAudioTrack(audioPicked);
        if (spuPicked != -2 && !spuNone && !deck.on() && !aiWords && mp.getSpuTrack() != spuPicked) mp.setSpuTrack(spuPicked);
        syncSpu();
    }

    /** "Không hiện phụ đề": the film's own stays away too, also when VLC opens the film again and picks one. */
    private boolean spuNone;

    /** The kept offset of the film's own subtitle, once VLC has picked one (at "Playing" it often has not yet). */
    private void spuTime() {
        if (mp == null || mp.getSpuTrack() == -1) return;
        long us = SubLook.offset(this, spuKey()) * 1000;
        if (mp.getSpuDelay() != us) mp.setSpuDelay(us);
    }

    private final SubDeck.Host deckHost = new SubDeck.Host() {
        @Override public long position() {
            if (mp == null) return -1;
            if (!mp.isPlaying()) return timeAt;
            return timeAt + Math.round(Math.min(1000, android.os.SystemClock.elapsedRealtime() - timeWhen) * mp.getRate());
        }

        @Override public java.util.List<SubDeck.Track> tracks() {
            java.util.List<SubDeck.Track> out = new ArrayList<>();
            MediaPlayer.TrackDescription[] ts = mp == null ? null : mp.getSpuTracks();
            int cur = mp == null ? -1 : mp.getSpuTrack();
            if (ts != null) for (MediaPlayer.TrackDescription t : ts)
                if (t.id != -1) out.add(new SubDeck.Track(SubDeck.trackLabel(t.name, langIn(t.name), out.size() + 1), t.id == cur, t.id));
            return out;
        }

        /** "Track 2 - [Vietnamese]": what is in the brackets. */
        private String langIn(String name) {
            int i = name == null ? -1 : name.lastIndexOf('['), j = name == null ? -1 : name.lastIndexOf(']');
            return i >= 0 && j > i ? name.substring(i + 1, j) : "";
        }

        @Override public void useTrack(SubDeck.Track t) {
            spuHidden = -2;
            spuNone = t == null;
            spuWanted = -2;
            if (mp == null) return;
            int id = t == null ? -1 : (Integer) t.ref;
            spuPicked = t == null ? -2 : id;
            mp.setSpuTrack(id);
            if (t != null && !mp.isPlaying()) spuWanted = id;       // the film is being opened again (the AI just stopped)
            spuTime();
        }

        @Override public void filesOn(boolean on) { syncSpu(); }

        @Override public boolean aiWords() { return aiWords; }

        @Override public void chosen() { if (aiTarget != null) setAi(null); }

        @Override public void searchWeb() { findSub(); }

        @Override public void pickFile() {
            try { subPick.launch(new String[]{"*/*"}); }
            catch (Exception e) { Toast.makeText(VlcPlayerActivity.this, "Máy không có trình chọn file", Toast.LENGTH_SHORT).show(); }
        }

        @Override public void adjust() { SubAdjust.show(VlcPlayerActivity.this, adjust); }

        @Override public String film() { return AutoSub.filmKey(url, fileId != null && !fileId.isEmpty() ? fileId : url); }

        @Override public void compared(boolean two) { if (swapBtn != null) swapBtn.setVisibility(two ? View.VISIBLE : View.GONE); }
    };

    private final androidx.activity.result.ActivityResultLauncher<String[]> subPick = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
            u -> { if (deck != null) deck.bring(u, movieKey, getIntent().getStringExtra("name")); });

    /** "A / B" while two subtitles are compared. */
    private TextView swapBtn;

    /** A file from SubtitleCat being translated as the film plays: not shown by itself. */
    private PikPakApi.PFile catSub;
    private boolean catNow;

    /** Looks for a subtitle on SubtitleCat without leaving the film (Sơn 28/12). */
    private void findSub() {
        SubCat.ask(this, getIntent().getStringExtra("name"), movieKey, NameList.key(movieKey, url), this::addSub);
    }

    private void addSub(PikPakApi.PFile f, boolean translate) {
        if (isFinishing() || isDestroyed()) return;
        if (!translate) { deck.picked(f); return; }
        catSub = f;
        catNow = true;
        AutoSubUi.pickSub(fileId != null && !fileId.isEmpty() ? fileId : url, f.name);
        if (AutoSub.SUB_VI.equals(aiTarget)) restartAi();
        else setAi(AutoSub.SUB_VI);
        catNow = false;
    }

    /** Place of the playing sound track among the film's sound tracks ("off" not counted), -1 unknown. */
    private int vlcAudioIndex() {
        if (mp == null) return -1;
        try {
            MediaPlayer.TrackDescription[] tracks = mp.getAudioTracks();
            int cur = mp.getAudioTrack(), k = 0;
            if (tracks == null || cur < 0) return -1;
            for (MediaPlayer.TrackDescription t : tracks) {
                if (t.id == -1) continue;
                if (t.id == cur) return k;
                k++;
            }
        } catch (Throwable ignored) { }
        return -1;
    }

    /** The name VLC gives the audio track being played ("Track 2 - [English]"), or "". */
    private String vlcAudioName() {
        if (mp == null) return "";
        try {
            MediaPlayer.TrackDescription[] tracks = mp.getAudioTracks();
            int cur = mp.getAudioTrack();
            if (tracks != null) for (MediaPlayer.TrackDescription t : tracks)
                if (t.id == cur && t.id != -1) return t.name == null ? "" : t.name;
        } catch (Throwable ignored) { }
        return "";
    }

    private void chooseAudio() {
        if (mp == null) return;
        MediaPlayer.TrackDescription[] tracks = mp.getAudioTracks();
        if (tracks == null || tracks.length == 0) return;
        pickTrack("Âm thanh", tracks, mp.getAudioTrack(), id -> { audioPicked = id; if (mp != null) mp.setAudioTrack(id); });
    }

    private interface TrackSet { void set(int id); }

    private void pickTrack(String t, MediaPlayer.TrackDescription[] tracks, int current, TrackSet set) {
        String[] names = new String[tracks.length];
        int checked = -1;
        for (int i = 0; i < tracks.length; i++) {
            names[i] = tracks[i].id == -1 ? "Tắt" : AutoSub.subLabel(tracks[i].name);
            if (tracks[i].id == current) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(t)
                .setSingleChoiceItems(names, checked, (d, w) -> {
                    set.set(tracks[w].id);
                    d.dismiss();
                })
                .show();
    }

    /** Every jump in the video goes through here, so the AI subtitles count from the right place. */
    private void jumpTo(long t) {
        if (mp == null) return;
        mp.setTime(t);
        aiPos = t;
        timeAt = t;
        timeWhen = android.os.SystemClock.elapsedRealtime();
        if (pipe != null) pipe.seeked(t);
        if (ai != null) ai.seeked(t);
    }

    // ------------------------------------------------------------------ AI subtitles (PikPak Premium, or on the phone)

    private SubEngine ai;
    /** null = off; else {@link AiSubtitle#DETECT} or a language for PikPak's, or an {@link AutoSub} target ("local:…"). */
    private String aiTarget;
    private TextView aiText, aiBtn;
    /** VLC's copy of the sound, while the AI subtitles are on. */
    private VlcAiPipe pipe;
    /** Where the picture is, for the pipe's thread. */
    private volatile long aiPos;
    /** VLC on this phone couldn't copy the sound: don't try again in this window. */
    private boolean aiNoSout, aiWatchPosted;

    /** No sound came through VLC's copy: offer ExoPlayer instead. */
    private final Runnable aiWatch = () -> {
        if (pipe != null && !pipe.gotAudio() && mp != null && mp.isPlaying()) aiFailed();
    };

    private static boolean isPikPakId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{12,64}");
    }

    /** The phone's own subtitles couldn't read the file ahead: take VLC's copy of the sound instead. */
    private boolean aiLive;

    /** Whether the subtitles need VLC's copy of the sound (the phone's own read files here by themselves). */
    private boolean needsPipe() {
        if (aiTarget == null) return false;
        if (AutoSub.fromSubs(aiTarget)) return false;          // the lines come from a subtitle, not the sound
        if (AutoSub.isLocal(aiTarget)) return aiLive || !(AutoSub.readsAhead(this, url) || isPikPakId(fileId));
        return isPikPakId(fileId);
    }

    private void aiMenu(View anchor) {
        new AutoSubUi.Menu(this, isPikPakId(fileId), aiTarget, ai, AutoSub.filmKey(url, fileId != null && !fileId.isEmpty() ? fileId : url),
                this::setAi, this::restartAi, () -> SubAdjust.show(this, adjust)).exo(this::openInExo).show(anchor);
    }

    private void setAi(String target) {
        if (java.util.Objects.equals(target, aiTarget) && (target == null || ai != null)) return;
        // "phụ đề đang xem": the file on the screen, without asking which
        if (AutoSub.fromSubs(target) && !catNow && deck != null && deck.name() != null)
            AutoSubUi.pickSub(fileId != null && !fileId.isEmpty() ? fileId : url, deck.name());
        stopAi();
        boolean copying = pipe != null;
        aiTarget = target;
        aiLive = false;
        if (target == null) {
            Toast.makeText(this, "Đã tắt Phụ đề AI", Toast.LENGTH_SHORT).show();
            if (copying) { release(); start(); }      // stop VLC's sound copy
            return;
        }
        if (AutoSub.isLocal(target) && !AutoSubUi.canStart(this, target)) {
            aiTarget = null;
            if (copying) { release(); start(); }
            return;
        }
        boolean want = needsPipe();
        if (want && aiNoSout) { offerExo(); return; }
        if (want != copying) {
            // VLC takes its sound copy only when it opens the film: reopen at the same place
            if (want) Toast.makeText(this, "Đang bật Phụ đề AI…", Toast.LENGTH_SHORT).show();
            release();
            start();                                   // start() also opens the subtitle session
        } else {
            startAi();
        }
    }

    private void stopAi() {
        aiWords = false;
        syncSpu();
        SubEngine a = ai;
        ai = null;
        aiSubLoading = null;
        if (pipe != null) pipe.attach(null);
        if (a != null) a.close();
        if (aiText != null) aiText.setVisibility(View.GONE);
    }

    private void startAi() {
        if (ai != null || aiTarget == null || mp == null) return;
        if (AutoSub.isLocal(aiTarget)) { startAutoSub(); return; }
        if (!isPikPakId(fileId)) return;
        final String id = fileId, target = aiTarget, playing = url;
        PikPakApi api = App.api(this);
        App.bg(() -> {
            PikPakApi.PFile f = api.getFile(id);
            if (f.hash == null || f.hash.isEmpty()) throw new java.io.IOException("PikPak không cho mã nội dung của phim này");
            return new Object[]{f.hash, api.aiSubtitleNode(f.hash), api.accessToken()};
        }, r -> {
            if (isFinishing() || mp == null || ai != null || !target.equals(aiTarget) || !id.equals(fileId)) return;
            String gcid = (String) r[0];
            String media = null;
            try { media = Uri.parse(playing).getQueryParameter("g"); } catch (Exception ignored) { }
            AiSubtitle a = new AiSubtitle(api, aiView, id, gcid,
                    media != null && media.matches("[0-9A-Fa-f]{40}") ? media.toUpperCase(Locale.ROOT) : gcid, target);
            a.setPosition(aiPos);
            ai = a;
            a.setOffset(SubLook.offset(this, aiKey()));
            if (pipe != null) pipe.attach(a);
            a.connect((org.json.JSONObject) r[1], (String) r[2]);
            String q = a.quotaText();
            Toast.makeText(this, "Đã bật Phụ đề AI" + (q.isEmpty() ? "" : "\n" + q), Toast.LENGTH_LONG).show();
        }, e -> {
            if (!target.equals(aiTarget)) return;
            aiTarget = null;
            if (pipe != null) { release(); start(); }
            String reason = e instanceof PikPakApi.ApiException ? ((PikPakApi.ApiException) e).reason : "";
            Toast.makeText(this, reason != null && !reason.isEmpty() ? AiSubtitle.errorText(reason, e.getMessage())
                    : "Không bật được Phụ đề AI: " + App.errorText(e), Toast.LENGTH_LONG).show();
        });
    }

    /** Restarts the subtitles that are on (another translator was picked, or another subtitle to translate). */
    private void restartAi() {
        String t = aiTarget;
        if (t == null) return;
        stopAi();
        aiSubLoading = null;
        aiTarget = t;
        startAi();
    }

    /** The subtitle being found and read for {@link AutoSub#SUB_VI}/{@link AutoSub#SUB_EN}, while it loads. */
    private Object aiSubLoading;

    /** Translating the film's own subtitles: pick one, read its lines, then translate them as the film plays. */
    private void startSubTranslate() {
        if (aiSubLoading != null) return;
        final String target = aiTarget;
        final Object token = new Object();
        aiSubLoading = token;
        final String key = fileId != null && !fileId.isEmpty() ? fileId : url;
        ArrayList<String> names = getIntent().getStringArrayListExtra("subNames");
        AutoSubUi.startFromSubs(this, url, AutoSubUi.with(subUrls, catSub == null ? null : catSub.webContentLink),
                AutoSubUi.with(names, catSub == null ? null : catSub.name), key, movieKey,
                () -> !isFinishing() && aiSubLoading == token && ai == null && target.equals(aiTarget),
                (src, cues) -> {
                    aiSubLoading = null;
                    AutoSub a = new AutoSub(this, aiView, target, cues, url, key + "#" + src.id, movieKey,
                            name, aiPos);
                    ai = a;
                    a.setOffset(SubLook.offset(this, aiKey()));
                    Toast.makeText(this, "Đang dịch phụ đề \"" + src.name + "\" (" + cues.size()
                            + " câu)", Toast.LENGTH_LONG).show();
                },
                () -> {
                    if (aiSubLoading != token) return;
                    aiSubLoading = null;
                    if (target.equals(aiTarget) && ai == null) aiTarget = null;
                });
    }

    /** The phone's own subtitles: hears the film ahead when it is a file here, else VLC's copy of the sound. */
    private void startAutoSub() {
        if (AutoSub.fromSubs(aiTarget)) { startSubTranslate(); return; }
        String alang = AutoSub.iso2(vlcAudioName());
        aiTarget = AutoSub.byTrack(this, aiTarget, alang);
        if (!AutoSub.pack(this, aiTarget).ready(this)) { aiTarget = null; return; }
        java.util.Map<String, String> hdr = new java.util.HashMap<>();
        String ua = getIntent().getStringExtra("ua");
        if (ua != null && !ua.isEmpty()) hdr.put("User-Agent", ua);
        String ref = getIntent().getStringExtra("referer");
        if (ref != null && !ref.isEmpty()) hdr.put("Referer", ref);
        String ck = getIntent().getStringExtra("cookie");
        if (ck != null && !ck.isEmpty()) hdr.put("Cookie", ck);
        String key = fileId != null && !fileId.isEmpty() ? fileId : url;
        // a PikPak film: read the sound ahead from PikPak's smallest copy, so lines go to Gemini 50 at a time
        AudioAhead.Link link = isPikPakId(fileId) ? AutoSubUi.pikpakSound(this, fileId,
                (PikPakApi.Share) getIntent().getSerializableExtra("share")) : null;
        // the whole film is on the phone ("Tải tạm"): heard from there, no network needed
        String heard = MediaCache.offline(url) && served != null && url.equals(servedOf) && MediaCache.whole(this, url) ? served : null;
        if (heard != null) link = null;
        AutoSub a = new AutoSub(this, aiView, aiTarget, heard != null ? heard : url, link, hdr, key, movieKey, name, aiPos, !aiLive);
        // a film with two sound tracks (dubbed and original): read ahead the one being played
        a.preferAudio(alang, vlcAudioIndex());
        a.setOnLive(() -> {
            // reading the file ahead failed: reopen VLC with its copy of the sound, same subtitles
            if (ai != a || aiLive) return;
            aiLive = true;
            if (aiNoSout) { offerExo(); return; }
            release();
            start();
        });
        ai = a;
        a.setOffset(SubLook.offset(this, aiKey()));
        if (pipe != null) pipe.attach(a);
        Toast.makeText(this, a.isAhead() ? "Đã bật phụ đề trên máy · đọc trước tiếng phim"
                : "Đã bật phụ đề trên máy · câu hiện sau lời nói một chút", Toast.LENGTH_LONG).show();
    }

    /** The film's key for what is kept about its subtitles. */
    private String film() { return AutoSub.filmKey(url, fileId != null && !fileId.isEmpty() ? fileId : url); }

    /** The app's own subtitles (AI, a translated file). */
    private String aiKey() { return SubLook.key(film(), "ai:" + aiTarget); }

    /** The subtitle VLC shows from the film or a file. */
    private String spuKey() { return SubLook.key(film(), "spu:" + (mp != null ? mp.getSpuTrack() : -1)); }

    /** The AI has shown words since it was turned on. */
    private boolean aiWords;
    /** The film's subtitle track put away while a file or the AI's words show (-2: none was). */
    private int spuHidden = -2;
    /** What the buttons take at the bottom now; -1 before the first look. */
    private int bar = -1;

    private void place() {
        SubLook.place(aiText, 18);
        SubLook.raise(aiText, Math.max(0, bar));
    }

    /** The subtitle track to choose again once the film opened again (-2: none). */
    private int spuWanted = -2;
    private final Runnable restyle = () -> {
        if (mp == null || isFinishing()) return;
        spuWanted = mp.getSpuTrack();
        release();
        start();
    };

    private final SubAdjust.Host adjust = new SubAdjust.Host() {
        /** What the open sheet moves: 0 the AI's words, 1 a file, 2 the subtitle inside the film. */
        private int moves;

        @Override public String offsetKey() {
            boolean words = ai instanceof AutoSub || ai != null && (aiWords || !deck.on() && (mp == null || mp.getSpuTrack() == -1));
            moves = words ? 0 : deck.on() ? 1 : 2;
            return moves == 0 ? aiKey() : moves == 1 ? deck.offsetKey() : spuKey();
        }

        @Override public void offsetChanged(long ms) {
            if (moves == 0) { if (ai != null) ai.setOffset(ms); }
            else if (moves == 1) deck.setOffset(ms);
            else if (mp != null) mp.setSpuDelay(ms * 1000);
        }

        @Override public void lookChanged() {
            place();
            deck.look();
            // the film's own subtitles: VLC takes a new size only when it opens, so it opens again at the same place
            handler.removeCallbacks(restyle);
            if (!(ai instanceof AutoSub) && mp != null && mp.getSpuTrack() != -1) handler.postDelayed(restyle, 1500);
        }

        @Override public AutoSub translator() { return ai instanceof AutoSub ? (AutoSub) ai : null; }

        @Override public String offsetNote() {
            return moves == 0 ? ai instanceof AiSubtitle ? "Áp cho phụ đề AI của PikPak. Sớm hơn thì chỉ được tới chỗ PikPak đã gửi chữ về." : "Áp cho phụ đề AI đang hiện." : deck.compares() ? "Áp cho bản A đang so sánh." : "Áp cho phụ đề đang bật.";
        }

        @Override public String lookNote() {
            return "File phụ đề và phụ đề AI đổi ngay. Phụ đề có sẵn trong phim: chỉnh xong phim tự mở lại đúng chỗ để nhận kiểu mới; phông chữ thì VLC chỉ dùng của máy. "
                    + "Phụ đề dạng ảnh không đổi được.";
        }
    };

    private final AiSubtitle.View aiView = new AiSubtitle.View() {
        @Override public void show(String text) { show(text, null); }

        @Override public void show(String text, String original) {
            // the AI's words are here: the subtitle under them goes, or the two lie over each other
            if (!aiWords && text != null && !text.isEmpty()) { aiWords = true; syncSpu(); }
            SubLook.show(aiText, text, original);
        }

        @Override public void note(String msg) { Toast.makeText(VlcPlayerActivity.this, msg, Toast.LENGTH_LONG).show(); }

        @Override public void hold(boolean pause) {
            if (mp == null) return;
            if (pause) {
                // (a film still opening is not paused by this; it is not Sơn's pause either)
                aiHeld = !pauseSoon && mp.getPlayerState() != PAUSED;
                if (mp.isPlaying() && aiHeld) mp.pause();
            } else if (aiHeld) {
                aiHeld = false;
                if (!mp.isPlaying()) mp.play();
            }
        }

        @Override public android.view.ViewGroup overlay() {
            return aiText != null && aiText.getParent() instanceof android.view.ViewGroup ? (android.view.ViewGroup) aiText.getParent() : null;
        }

        @Override public long position() { return aiPos; }
    };

    /** VLC couldn't copy the sound here (error, or nothing came): play on without it and offer ExoPlayer. */
    private void aiFailed() {
        if (aiNoSout) return;
        aiNoSout = true;
        handler.post(() -> {
            String keep = aiTarget;
            stopAi();
            aiTarget = null;                      // reopen without the copy and without a session
            release();
            start();
            aiTarget = keep;
            offerExo();
        });
    }

    private void offerExo() {
        if (isFinishing()) return;
        new AlertDialog.Builder(this)
                .setTitle("Phụ đề AI")
                .setMessage("VLC trên máy này không lấy được tiếng phim cho Phụ đề AI. Xem tiếp bằng ExoPlayer ở đúng chỗ này để dùng Phụ đề AI?")
                .setPositiveButton("Xem bằng ExoPlayer", (d, w) -> openInExo())
                .setNegativeButton("Thôi", (d, w) -> aiTarget = null)
                .setOnCancelListener(d -> aiTarget = null)
                .show();
    }

    /** Carries on in ExoPlayer from the same place, with the same AI subtitle choice. */
    private void openInExo() {
        if (url == null) return;
        long t = mp != null ? mp.getTime() : resumeAt;
        android.content.Intent i = new android.content.Intent(getIntent()).setClass(this, PlayerActivity.class);
        // VLC got PikPak's original file first; ExoPlayer prefers PikPak's ready-to-play stream
        if (fallback != null && !fallback.isEmpty()) i.putExtra("url", fallback).putExtra("fallback", url);
        else i.putExtra("url", url);
        i.putExtra("resume", Math.max(0, t)).putExtra("rate", SPEEDS[speedIndex]);
        if (webUrl != null && !webUrl.equals(url)) i.putExtra("url", webUrl);       // ExoPlayer sets its own HlsProxy up
        i.removeExtra(PlayerActivity.FROM_EXO);
        i.removeExtra(PlayerActivity.FROM_VLC);
        if (aiTarget != null) i.putExtra("ai", aiTarget);
        else i.removeExtra("ai");
        stopAi();
        aiTarget = null;
        startActivity(i);
        finish();
    }

    private void hideBars() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.hide(WindowInsetsCompat.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }
}
