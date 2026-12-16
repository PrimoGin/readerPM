package com.sonhoang.pikpakreader;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.View;

/** The dashed speed ring the ExoPlayer screen shows, as a view of its own for the VLC player. */
final class SpeedRing extends View {
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG),
            dim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private String label = "";
    private float spin;
    private ValueAnimator anim;
    private final Runnable fade = () -> animate().alpha(0f).setDuration(260).start();

    SpeedRing(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(3 * d);
        ring.setColor(c.getColor(R.color.accent));
        ring.setPathEffect(new DashPathEffect(new float[]{9 * d, 7 * d}, 0));
        text.setColor(0xFFFFFFFF);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(22 * d);
        text.setFakeBoldText(true);
        dim.setColor(0x66000000);
        setAlpha(0f);
        setClickable(false);
        setFocusable(false);
    }

    void show(String s) {
        label = s;
        removeCallbacks(fade);
        animate().cancel();
        setAlpha(1f);
        if (anim != null) anim.cancel();
        spin = 0;
        anim = ValueAnimator.ofFloat(0, 72);
        anim.setDuration(420);
        anim.setInterpolator(Fx.spring());
        anim.addUpdateListener(x -> { spin = (float) x.getAnimatedValue(); invalidate(); });
        anim.start();
        postDelayed(fade, 900);
    }

    @Override protected void onDraw(Canvas c) {
        if (label.isEmpty()) return;
        float cx = getWidth() / 2f, cy = getHeight() / 2f, rad = 46 * d;
        c.drawCircle(cx, cy, rad, dim);
        c.save();
        c.rotate(spin, cx, cy);
        c.drawCircle(cx, cy, rad, ring);
        c.restore();
        c.drawText(label, cx, cy + 8 * d, text);
    }
}
