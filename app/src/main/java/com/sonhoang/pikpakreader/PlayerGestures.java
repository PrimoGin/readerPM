package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;

/**
 * Player gestures: drag up or down on the left half for brightness, on the right half for volume
 * (a slim bar shows the level); double-tap the right half to jump 10 s ahead, the left half 10 s
 * back (taps in a row add up); hold the screen to play at 2× until you let go; and a speed ring
 * (#463) that steps 1× → 1.25× → 1.5× → 2× → 0.75×. A single tap shows or hides the controls.
 * Ported from Lucian UX/UI Prompt #463 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
 */
@SuppressLint("ViewConstructor")
public final class PlayerGestures extends FrameLayout {
    public interface PlayerRef { Player get(); }

    private static final float[] SPEEDS = {1f, 1.25f, 1.5f, 2f, 0.75f};
    private final Activity a;
    private final PlayerRef ref;
    private final AudioManager audio;
    private final int slop;
    private final Hud hud;
    private final LevelHud levels;
    private final androidx.media3.ui.PlayerView pv;
    private final android.view.GestureDetector taps;
    private float downX, downY, startLevel;
    private boolean dragging, left, holding, owned;
    private float heldSpeed = 1f;
    private boolean locked, seeking;
    private long seekFrom, seekTo;
    private Runnable onLockedTouch;
    private long lastSeekAt;
    private int seekSide, seekSum;

    public PlayerGestures(Activity a, PlayerRef ref, androidx.media3.ui.PlayerView pv) {
        super(a);
        this.a = a;
        this.ref = ref;
        this.pv = pv;
        taps = new android.view.GestureDetector(a, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) { return true; }

            @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                if (!owned) return false;
                // taps in a row right after a jump keep jumping
                if (System.currentTimeMillis() - lastSeekAt < 900 && side(e) == seekSide) { seek(seekSide); return true; }
                if (pv.isControllerFullyVisible()) pv.hideController(); else pv.showController();
                return true;
            }

            @Override public boolean onDoubleTap(@NonNull MotionEvent e) {
                seek(side(e));
                return true;
            }

            @Override public void onLongPress(@NonNull MotionEvent e) {
                if (dragging) return;
                Player p = ref.get();
                if (p == null || !p.isPlaying()) return;
                holding = true;
                heldSpeed = p.getPlaybackParameters().speed;
                p.setPlaybackParameters(new PlaybackParameters(2f));
                pv.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                hud.fast(true);
            }
        });
        audio = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        slop = ViewConfiguration.get(a).getScaledTouchSlop() * 2;
        hud = new Hud(a);
        hud.setAlpha(0f);
        addView(hud, new LayoutParams(-1, -1));
        levels = new LevelHud(a);
        addView(levels, new LayoutParams(-1, -1));
        hud.bringToFront();
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        if (hud != null && child != hud && child != levels) { hud.bringToFront(); if (levels != null) levels.bringToFront(); }
    }

    private int side(MotionEvent e) { return e.getX() < getWidth() / 2f ? -1 : 1; }

    private void seek(int dir) {
        Player p = ref.get();
        if (p == null) return;
        long now = System.currentTimeMillis();
        if (now - lastSeekAt > 900 || dir != seekSide) seekSum = 0;
        seekSide = dir;
        seekSum += 10;
        lastSeekAt = now;
        long to = Math.max(0, p.getCurrentPosition() + dir * 10_000L);
        long dur = p.getDuration();
        if (dur > 0) to = Math.min(to, dur - 500);
        p.seekTo(to);
        hud.seek(dir, (dir > 0 ? "+" : "−") + seekSum + " giây");
    }

    public boolean isLocked() { return locked; }

    /** Locked: every touch is swallowed (the lock button lives outside this view). */
    public void setLocked(boolean on) { locked = on; }

    public void setOnLockedTouch(Runnable r) { onLockedTouch = r; }

    /** A short line in the middle of the picture (fit mode, sleep timer…). */
    public void flash(String text) {
        hud.seekPreview(text, "");
        hud.removeCallbacks(hud.fadeLater);
        hud.postDelayed(hud.fadeLater, 900);
    }

    private static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (locked) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && onLockedTouch != null) onLockedTouch.run();
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            // while the controls are hidden every touch is ours (a tap brings them back);
            // while they show, their buttons get the touch and only drags, double taps and holds are ours
            owned = !pv.isControllerFullyVisible();
        }
        taps.onTouchEvent(e);
        int act = e.getActionMasked();
        if ((act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) && holding) {
            holding = false;
            Player p = ref.get();
            if (p != null) p.setPlaybackParameters(new PlaybackParameters(heldSpeed));
            hud.fast(false);
        }
        if (owned && !dragging) {
            onInterceptTouchEvent(e);
            if (dragging) return onTouchEvent(e) || true;
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                dragging = false;
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                // the middle band only: the top and bottom hold the controls and the seek bar
                boolean inBand = downY > getHeight() * 0.15f && downY < getHeight() * 0.8f;
                // sideways: drag to seek, the time shows while dragging
                Player pl = ref.get();
                if (!holding && inBand && pl != null && pl.getDuration() > 0 && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                    dragging = true;
                    seeking = true;
                    seekFrom = pl.getCurrentPosition();
                    downX = e.getX();
                    return true;
                }
                if (!holding && inBand && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.6f) {
                    dragging = true;
                    left = downX < getWidth() / 2f;
                    startLevel = left ? brightness() : volume();
                    downY = e.getY();
                    return true;
                }
                return false;
            }
            default:
                return false;
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!dragging) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                if (seeking) {
                    Player p = ref.get();
                    long dur = p == null ? 0 : p.getDuration();
                    // a full screen width is 3 minutes (or the whole video if shorter)
                    long span = Math.min(dur, 180_000L);
                    seekTo = Math.max(0, Math.min(dur - 500, seekFrom + (long) ((e.getX() - downX) / getWidth() * span)));
                    long diff = seekTo - seekFrom;
                    hud.seekPreview(clock(seekTo) + " / " + clock(dur), (diff >= 0 ? "+" : "−") + clock(Math.abs(diff)));
                    return true;
                }
                float level = Math.max(0, Math.min(1, startLevel + (downY - e.getY()) / (getHeight() * 0.6f)));
                if (left) setBrightness(level); else setVolume(level);
                levels.show(left ? LevelHud.BRIGHTNESS : LevelHud.VOLUME, left, level);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                levels.hideSoon();
                if (seeking) {
                    seeking = false;
                    Player p = ref.get();
                    if (p != null && e.getActionMasked() == MotionEvent.ACTION_UP) p.seekTo(seekTo);
                }
                hud.fade();
                return true;
        }
        return true;
    }

    private float brightness() {
        float b = a.getWindow().getAttributes().screenBrightness;
        if (b >= 0) return b;
        try {
            return android.provider.Settings.System.getInt(a.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f;
        } catch (Exception e) {
            return 0.5f;
        }
    }

    private void setBrightness(float v) {
        WindowManager.LayoutParams lp = a.getWindow().getAttributes();
        lp.screenBrightness = Math.max(0.01f, v);
        a.getWindow().setAttributes(lp);
    }

    private float volume() {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max == 0 ? 0 : audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max;
    }

    private void setVolume(float v) {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(v * max), 0); } catch (Exception ignored) { }
    }

    /** The speed chosen, also while a finger holds the film at 2x. */
    float speed() {
        Player p = ref.get();
        return holding || p == null ? heldSpeed : p.getPlaybackParameters().speed;
    }

    /** The next speed on the ring; returns its label. */
    public String nextSpeed() {
        Player p = ref.get();
        if (p == null) return "1x";
        float now = p.getPlaybackParameters().speed;
        int i = 0;
        for (int k = 0; k < SPEEDS.length; k++) if (Math.abs(SPEEDS[k] - now) < 0.01f) i = k;
        float next = SPEEDS[(i + 1) % SPEEDS.length];
        p.setPlaybackParameters(new PlaybackParameters(next));
        String label = label(next);
        hud.speed(label);
        return label;
    }

    static String label(float s) {
        return (s == Math.round(s) ? String.valueOf(Math.round(s)) : String.valueOf(s)) + "x";
    }

    /** Draws the level bar on the touched side, or the dashed speed ring in the middle. */
    private final class Hud extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
                ring = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), dim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private boolean showLeft, showSpeed, showSeek, showFast, showPreview;
        private String previewBig = "", previewSmall = "";
        private int seekDir;
        private String seekText = "";
        private float level;
        private String speedText = "";
        private float spin;

        Hud(Context c) {
            super(c);
            float d = getResources().getDisplayMetrics().density;
            track.setColor(0x40FFFFFF);
            fill.setColor(0xFFFFFFFF);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(3 * d);
            ring.setColor(c.getColor(R.color.accent));
            ring.setPathEffect(new DashPathEffect(new float[]{9 * d, 7 * d}, 0));
            text.setColor(0xFFFFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(22 * d);
            text.setFakeBoldText(true);
            text.setTextSize(22 * d);
            dim.setColor(0x66000000);
            setWillNotDraw(false);
        }

        void seek(int dir, String t) {
            showPreview = false;
            showSpeed = false;
            showSeek = true;
            seekDir = dir;
            seekText = t;
            animate().cancel();
            setAlpha(1f);
            invalidate();
            removeCallbacks(fadeSeek);
            postDelayed(fadeSeek, 700);
        }

        private final Runnable fadeSeek = () -> animate().alpha(0f).setDuration(260).withEndAction(() -> showSeek = false).start();

        void fast(boolean on) {
            showPreview = false;
            showFast = on;
            showSeek = false;
            showSpeed = false;
            animate().cancel();
            if (on) setAlpha(1f); else animate().alpha(0f).setDuration(200).withEndAction(() -> showFast = false).start();
            invalidate();
        }

        void level(boolean left, float v) {
            showPreview = false;
            showSeek = false;
            showFast = false;
            showSpeed = false;
            showLeft = left;
            level = v;
            animate().cancel();
            setAlpha(1f);
            invalidate();
        }

        void speed(String s) {
            showPreview = false;
            showSpeed = true;
            speedText = s;
            animate().cancel();
            setAlpha(1f);
            spin = 0;
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0, 72);
            va.setDuration(420);
            va.setInterpolator(Fx.spring());
            va.addUpdateListener(x -> { spin = (float) x.getAnimatedValue(); invalidate(); });
            va.start();
            postDelayed(this::fade, 900);
        }

        final Runnable fadeLater = this::fade;

        void seekPreview(String big, String small) {
            showSpeed = false;
            showSeek = false;
            showFast = false;
            showPreview = true;
            previewBig = big;
            previewSmall = small;
            animate().cancel();
            setAlpha(1f);
            invalidate();
        }

        void fade() { animate().alpha(0f).setStartDelay(500).setDuration(300).start(); }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
            if (showPreview) {
                text.setTextSize((previewSmall.isEmpty() ? 18 : 24) * d);
                float half = Math.max(110 * d, text.measureText(previewBig) / 2 + 20 * d);
                r.set(w / 2 - half, h / 2 - (previewSmall.isEmpty() ? 30 : 44) * d, w / 2 + half, h / 2 + (previewSmall.isEmpty() ? 20 : 40) * d);
                c.drawRoundRect(r, 18 * d, 18 * d, dim);
                c.drawText(previewBig, w / 2, h / 2 + 2 * d, text);
                text.setTextSize(14 * d);
                c.drawText(previewSmall, w / 2, h / 2 + 26 * d, text);
                text.setTextSize(22 * d);
                return;
            }
            if (showFast) {
                // a pill at the top: "2× ▸▸" while the screen is held
                text.setTextSize(15 * d);
                r.set(w / 2 - 52 * d, 28 * d, w / 2 + 52 * d, 64 * d);
                c.drawRoundRect(r, 18 * d, 18 * d, dim);
                c.drawText("2×  ▸▸", w / 2, 52 * d, text);
                text.setTextSize(22 * d);
                return;
            }
            if (showSeek) {
                // a soft half-disc on the tapped side with the jump so far
                float cx = seekDir > 0 ? w : 0;
                c.drawCircle(cx, h / 2, h * 0.62f, dim);
                text.setTextSize(17 * d);
                c.drawText((seekDir > 0 ? "▸▸  " : "◂◂  ") + seekText, seekDir > 0 ? w * 0.8f : w * 0.2f, h / 2 + 6 * d, text);
                text.setTextSize(22 * d);
                return;
            }
            if (showSpeed) {
                float cx = w / 2, cy = h / 2, rad = 46 * d;
                c.drawCircle(cx, cy, rad, dim);
                c.save();
                c.rotate(spin, cx, cy);
                c.drawCircle(cx, cy, rad, ring);
                c.restore();
                c.drawText(speedText, cx, cy + 8 * d, text);
                return;
            }
            float bw = 6 * d, bh = Math.min(170 * d, h * 0.45f), x = showLeft ? 28 * d : w - 28 * d - bw, top = (h - bh) / 2;
            r.set(x, top, x + bw, top + bh);
            c.drawRoundRect(r, bw / 2, bw / 2, track);
            r.set(x, top + bh * (1 - level), x + bw, top + bh);
            c.drawRoundRect(r, bw / 2, bw / 2, fill);
            text.setTextSize(13 * d);
            c.drawText(Math.round(level * 100) + "%", showLeft ? x + 40 * d : x - 34 * d, top - 10 * d, text);
            text.setTextSize(22 * d);
        }
    }

    /** A small round "1x" button for the player's top bar. */
    public View speedButton() {
        float d = getResources().getDisplayMetrics().density;
        android.widget.TextView b = new android.widget.TextView(a);
        Player p = ref.get();
        b.setText(p == null ? "1x" : label(p.getPlaybackParameters().speed));
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(13);
        b.setTypeface(null, android.graphics.Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setBackgroundResource(R.drawable.bg_badge_dark);
        b.setContentDescription("Tốc độ phát");
        b.setMinWidth(Math.round(40 * d));
        b.setOnClickListener(v -> b.setText(nextSpeed()));
        return b;
    }
}
