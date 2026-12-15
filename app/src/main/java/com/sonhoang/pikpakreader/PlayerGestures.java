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
 * (a slim bar shows the level), and a speed ring (#463) that steps 1× → 1.25× → 1.5× → 2× → 0.75×.
 * Taps still reach the player (show or hide its controls).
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
    private float downX, downY, startLevel;
    private boolean dragging, left;

    public PlayerGestures(Activity a, PlayerRef ref) {
        super(a);
        this.a = a;
        this.ref = ref;
        audio = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
        slop = ViewConfiguration.get(a).getScaledTouchSlop() * 2;
        hud = new Hud(a);
        hud.setAlpha(0f);
        addView(hud, new LayoutParams(-1, -1));
        hud.bringToFront();
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        if (hud != null && child != hud) hud.bringToFront();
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
                if (inBand && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.6f) {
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
                float level = Math.max(0, Math.min(1, startLevel + (downY - e.getY()) / (getHeight() * 0.6f)));
                if (left) setBrightness(level); else setVolume(level);
                hud.level(left, level);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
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
        private boolean showLeft, showSpeed;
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
            ring.setColor(0xFF7C5CFF);
            ring.setPathEffect(new DashPathEffect(new float[]{9 * d, 7 * d}, 0));
            text.setColor(0xFFFFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(22 * d);
            text.setFakeBoldText(true);
            text.setTextSize(22 * d);
            dim.setColor(0x99000000);
            setWillNotDraw(false);
        }

        void level(boolean left, float v) {
            showSpeed = false;
            showLeft = left;
            level = v;
            animate().cancel();
            setAlpha(1f);
            invalidate();
        }

        void speed(String s) {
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

        void fade() { animate().alpha(0f).setStartDelay(500).setDuration(300).start(); }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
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
            c.drawText((showLeft ? "☀ " : "🔊 ") + Math.round(level * 100) + "%", showLeft ? x + 40 * d : x - 34 * d, top - 10 * d, text);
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
