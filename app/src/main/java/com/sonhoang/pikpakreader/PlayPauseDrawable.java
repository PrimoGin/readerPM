// Lucian UX/UI Prompt #474 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#474
package com.sonhoang.pikpakreader;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;

/**
 * #474 play / pause morph, as a drawable for any ImageView: the triangle splits into two bars
 * (and back). Two four-cornered shapes, each corner sliding between the two poses.
 */
public class PlayPauseDrawable extends Drawable {
    // corners as % of a box 0.88 × as wide as it is tall: left half, then right half
    private static final float[][] PLAY = {{0, 0, 53, 26.5f, 53, 73.5f, 0, 100}, {50, 25, 100, 50, 100, 50, 50, 75}};
    private static final float[][] PAUSE = {{4, 0, 36, 0, 36, 100, 4, 100}, {64, 0, 96, 0, 96, 100, 64, 100}};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float density;
    private float t;               // 0 = play shape (paused), 1 = pause shape (playing)
    private boolean playing;
    private ValueAnimator anim;

    public PlayPauseDrawable(android.content.Context c, int color) {
        density = c.getResources().getDisplayMetrics().density;
        paint.setColor(color);
    }

    public boolean isPlaying() { return playing; }

    public void setPlaying(boolean on, boolean animate) {
        if (on == playing) return;
        playing = on;
        if (anim != null) anim.cancel();
        if (!animate) { t = on ? 1 : 0; invalidateSelf(); return; }
        anim = ValueAnimator.ofFloat(t, on ? 1 : 0);
        anim.setDuration(380);
        anim.setInterpolator(new PathInterpolator(.5f, 0f, .2f, 1.2f));
        anim.addUpdateListener(a -> { t = (float) a.getAnimatedValue(); invalidateSelf(); });
        anim.start();
    }

    @Override
    public void draw(@NonNull Canvas c) {
        Rect b = getBounds();
        float h = Math.min(b.height(), b.width() / 0.88f) * 0.46f, w = h * 0.88f;
        float nudge = (1 - t) * 1.5f * density;   // the triangle sits a little right so it looks centred
        float left = b.left + (b.width() - w) / 2 + nudge, top = b.top + (b.height() - h) / 2;
        path.reset();
        for (int k = 0; k < 2; k++) {
            for (int i = 0; i < 4; i++) {
                float px = PLAY[k][i * 2] + (PAUSE[k][i * 2] - PLAY[k][i * 2]) * t;
                float py = PLAY[k][i * 2 + 1] + (PAUSE[k][i * 2 + 1] - PLAY[k][i * 2 + 1]) * t;
                float x = left + w * px / 100f, y = top + h * py / 100f;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
        }
        c.drawPath(path, paint);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); invalidateSelf(); }
    @Override public void setTint(int color) { paint.setColor(color); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return Math.round(24 * density); }
    @Override public int getIntrinsicHeight() { return Math.round(24 * density); }
}
