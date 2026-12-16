package com.sonhoang.pikpakreader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;

/**
 * Brightness / volume while dragging on a player: a thick frosted bar on the touched side, the
 * level filling it from the bottom, the icon inside the bar (dark where the fill covers it),
 * and the percentage above. Used by ExoPlayer and VLC.
 */
public class LevelHud extends android.view.View {
    public static final int BRIGHTNESS = 0, VOLUME = 1;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Drawable sun, vol, mute;
    private final float d;
    private boolean left;
    private int kind;
    private float level;

    public LevelHud(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        track.setColor(0x38FFFFFF);
        fill.setColor(0xF2FFFFFF);
        text.setColor(0xFFFFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(15 * d);
        text.setFakeBoldText(true);
        text.setShadowLayer(4 * d, 0, 1 * d, 0x80000000);
        sun = c.getDrawable(R.drawable.ic_brightness).mutate();
        vol = c.getDrawable(R.drawable.ic_volume).mutate();
        mute = c.getDrawable(R.drawable.ic_volume_mute).mutate();
        setAlpha(0f);
        setWillNotDraw(false);
    }

    /** Shows the bar on the left (brightness) or right (volume) with a level 0..1. */
    public void show(int kind, boolean leftSide, float value) {
        this.kind = kind;
        left = leftSide;
        level = Math.max(0, Math.min(1, value));
        removeCallbacks(fadeOut);
        animate().cancel();
        setAlpha(1f);
        invalidate();
    }

    private final Runnable fadeOut = () -> animate().alpha(0f).setDuration(300).start();

    public void hideSoon() {
        removeCallbacks(fadeOut);
        postDelayed(fadeOut, 600);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float bw = 46 * d, bh = Math.min(190 * d, getHeight() * 0.5f);
        float x = left ? 30 * d : getWidth() - 30 * d - bw, top = (getHeight() - bh) / 2;
        float rad = bw * 0.42f;
        r.set(x, top, x + bw, top + bh);
        c.drawRoundRect(r, rad, rad, track);
        float fillTop = top + bh * (1 - level);
        c.save();
        c.clipRect(x, fillTop, x + bw, top + bh);
        c.drawRoundRect(r, rad, rad, fill);
        c.restore();
        Drawable ic = kind == BRIGHTNESS ? sun : level <= 0.001f ? mute : vol;
        int s = Math.round(22 * d), icx = Math.round(x + bw / 2), icy = Math.round(top + bh - 14 * d - s / 2f);
        ic.setBounds(icx - s / 2, icy - s / 2, icx + s / 2, icy + s / 2);
        boolean covered = fillTop < icy;
        ic.setTint(covered ? 0xFF16151B : 0xFFFFFFFF);
        ic.draw(c);
        c.drawText(Math.round(level * 100) + "%", x + bw / 2, top - 12 * d, text);
    }
}
