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
    private int scaleIndex = 0, speedIndex = 0;
    private SpeedRing speedRing;
    private long length = 0;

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

        url = getIntent().getStringExtra("url");
        fallback = getIntent().getStringExtra("fallback");
        fileId = getIntent().getStringExtra("fileId");
        movieKey = getIntent().getStringExtra("movieKey");
        name = getIntent().getStringExtra("name");
        subUrls = getIntent().getStringArrayListExtra("subUrls");
        resumeAt = getIntent().getLongExtra("resume", 0);
        if (savedInstanceState != null) {
            resumeAt = savedInstanceState.getLong("pos", resumeAt);
            url = savedInstanceState.getString("url", url);
            triedFallback = savedInstanceState.getBoolean("fb", false);
            scaleIndex = savedInstanceState.getInt("scale", 0);
        }
        title.setText(name == null ? "" : name);
        pipReceiver = Pip.listen(this, this::togglePlay);

        findViewById(R.id.back).setOnClickListener(v -> finish());
        playPause.setOnClickListener(v -> togglePlay());
        findViewById(R.id.rew).setOnClickListener(v -> seekBy(-10_000));
        findViewById(R.id.fwd).setOnClickListener(v -> seekBy(10_000));
        findViewById(R.id.btnSub).setOnClickListener(v -> chooseSpu());
        View linkBtn = findViewById(R.id.btnLink);
        if (getIntent().getBooleanExtra("web", false)) {
            linkBtn.setVisibility(View.VISIBLE);
            linkBtn.setOnClickListener(v -> {
                if (mp != null && mp.isPlaying()) mp.pause();
                PlayerLauncher.linkMenu(this, url, name, getIntent().getStringExtra("referer"),
                        getIntent().getStringExtra("ua"), getIntent().getStringExtra("cookie"));
            });
        }
        findViewById(R.id.btnAudio).setOnClickListener(v -> chooseAudio());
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
                if (mp != null && length > 0) mp.setTime(length * s.getProgress() / 1000);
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
            MiniPlayer.start(this, new android.content.Intent(getIntent()).putExtra("url", url), pos);
            finish();
            overridePendingTransition(0, 0);
        });
        TextView sleepBtn = findViewById(R.id.btnSleep);
        sleepBtn.setOnClickListener(v -> {
            sleepIndex = (sleepIndex + 1) % SLEEP_MIN.length;
            handler.removeCallbacks(sleepStop);
            int m = SLEEP_MIN[sleepIndex];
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
    private final Runnable sleepStop = () -> {
        if (mp != null && mp.isPlaying()) mp.pause();
        sleepIndex = 0;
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
        start();
    }

    @Override
    protected void onStop() {
        super.onStop();
        release();
        if (Pip.active(this)) finish();   // the small window was closed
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
        handler.removeCallbacks(sleepStop);
        Pip.stop(this, pipReceiver);
        super.onDestroy();
    }

    private void start() {
        if (mp != null || url == null) return;
        ArrayList<String> opts = new ArrayList<>();
        opts.add("--http-reconnect");
        opts.add("--network-caching=" + vlcCaching());
        opts.add("--audio-time-stretch");
        opts.add("--subsdec-encoding=UTF-8");
        libVLC = new LibVLC(this, opts);
        mp = new MediaPlayer(libVLC);
        mp.attachViews(videoLayout, null, true, false);

        Media media = new Media(libVLC, Uri.parse(url));
        media.setHWDecoderEnabled(true, false);
        String ua = getIntent().getStringExtra("ua");
        media.addOption(":http-user-agent=" + (ua != null && !ua.isEmpty() ? ua : PikPakApi.USER_AGENT));
        String ref = getIntent().getStringExtra("referer");
        if (ref != null && !ref.isEmpty()) media.addOption(":http-referrer=" + ref);
        media.addOption(":network-caching=" + vlcCaching());
        int lvl = Prefs.bufferLevel(this);
        if (lvl > 0) {
            // read ahead in a native buffer (KiB): keeps going through short signal drops
            media.addOption(":prefetch-buffer-size=" + (lvl == 1 ? 153600 : 307200));
            media.addOption(":prefetch-read-size=1048576");
        }
        mp.setMedia(media);
        media.release();
        if (subUrls != null) {
            for (int i = 0; i < subUrls.size(); i++) {
                mp.addSlave(IMedia.Slave.Type.Subtitle, Uri.parse(subUrls.get(i)), i == 0);
            }
        }
        seekedToResume = resumeAt <= 0;
        mp.setEventListener(this::onEvent);
        mp.setVideoScale(SCALES[scaleIndex]);
        mp.play();
        loading.setVisibility(View.VISIBLE);
        scheduleHide();
    }

    /** Milliseconds VLC waits/buffers before starting and after a stall (VLC allows up to 60 s). */
    private int vlcCaching() {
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
                if (!seekedToResume) {
                    seekedToResume = true;
                    mp.setTime(resumeAt);
                    flash("Tiếp tục từ " + MovieActivity.time(resumeAt));
                }
                if (SPEEDS[speedIndex] != 1f) mp.setRate(SPEEDS[speedIndex]);
                scheduleHide();
                break;
            case MediaPlayer.Event.Paused:
                morph(R.drawable.ic_play);
                if (!Pip.active(this)) controls.setVisibility(View.VISIBLE);
                { int[] s = videoSize(); Pip.update(this, false, s[0], s[1]); }
                break;
            case MediaPlayer.Event.Buffering:
                loading.setVisibility(ev.getBuffering() < 100f ? View.VISIBLE : View.GONE);
                break;
            case MediaPlayer.Event.LengthChanged:
                length = ev.getLengthChanged();
                dur.setText(MovieActivity.time(length));
                break;
            case MediaPlayer.Event.TimeChanged:
                long t = ev.getTimeChanged();
                if (length <= 0) {
                    length = mp.getLength();
                    if (length > 0) dur.setText(MovieActivity.time(length));
                }
                if (!dragging) {
                    pos.setText(MovieActivity.time(t));
                    if (length > 0) seek.setProgress((int) (t * 1000 / length));
                }
                loading.setVisibility(View.GONE);
                break;
            case MediaPlayer.Event.EndReached:
                if (fileId != null) Prefs.saveResume(this, fileId, movieKey, length, length);
                resumeAt = 0;
                finish();
                break;
            case MediaPlayer.Event.EncounteredError:
                if (!triedFallback && fallback != null && !fallback.isEmpty() && !fallback.equals(url)) {
                    triedFallback = true;
                    resumeAt = mp.getTime();
                    url = fallback;
                    handler.post(() -> { release(); start(); });
                } else {
                    loading.setVisibility(View.GONE);
                    Toast.makeText(this, "VLC không phát được link này. Thử ExoPlayer hoặc app khác.",
                            Toast.LENGTH_LONG).show();
                }
                break;
            default:
                break;
        }
    }

    private void release() {
        handler.removeCallbacksAndMessages(null);
        if (mp != null) {
            long t = mp.getTime();
            if (t > 0) resumeAt = t;
            if (fileId != null && t > 0) Prefs.saveResume(this, fileId, movieKey, t, mp.getLength());
            mp.setEventListener((MediaPlayer.EventListener) null);
            mp.stop();
            mp.detachViews();
            mp.release();
            mp = null;
        }
        if (libVLC != null) {
            libVLC.release();
            libVLC = null;
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong("pos", mp != null ? mp.getTime() : resumeAt);
        out.putString("url", url);
        out.putBoolean("fb", triedFallback);
        out.putInt("scale", scaleIndex);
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
            playIcon = new PlayPauseDrawable(this, 0xFFFFFFFF);
            playPause.setImageTintList(null);
            playPause.setImageDrawable(playIcon);
        }
        playIcon.setPlaying(icon == R.drawable.ic_pause, !Fx.reduced(this));
    }

    private void togglePlay() {
        if (mp == null) return;
        if (mp.isPlaying()) mp.pause();
        else mp.play();
        scheduleHide();
    }

    private boolean holding2x;
    private long lastSeekAt, seekSum;

    private void seekBy(long d) {
        if (mp == null) return;
        long now = System.currentTimeMillis();
        if (now - lastSeekAt > 1000 || Long.signum(seekSum) != Long.signum(d)) seekSum = 0;
        seekSum += d;
        lastSeekAt = now;
        long t = Math.max(0, mp.getTime() + d);
        if (length > 0) t = Math.min(t, length - 1000);
        mp.setTime(t);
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

    private void chooseSpu() {
        if (mp == null) return;
        MediaPlayer.TrackDescription[] tracks = mp.getSpuTracks();
        if (tracks == null || tracks.length == 0) {
            Toast.makeText(this, "Video này không có phụ đề", Toast.LENGTH_SHORT).show();
            return;
        }
        pickTrack("Phụ đề", tracks, mp.getSpuTrack(), id -> mp.setSpuTrack(id));
    }

    private void chooseAudio() {
        if (mp == null) return;
        MediaPlayer.TrackDescription[] tracks = mp.getAudioTracks();
        if (tracks == null || tracks.length == 0) return;
        pickTrack("Âm thanh", tracks, mp.getAudioTrack(), id -> mp.setAudioTrack(id));
    }

    private interface TrackSet { void set(int id); }

    private void pickTrack(String t, MediaPlayer.TrackDescription[] tracks, int current, TrackSet set) {
        String[] names = new String[tracks.length];
        int checked = -1;
        for (int i = 0; i < tracks.length; i++) {
            names[i] = tracks[i].id == -1 ? "Tắt" : tracks[i].name;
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

    private void hideBars() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.hide(WindowInsetsCompat.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }
}
