// Lucian UX/UI Prompt #277 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#277
package com.sonhoang.pikpakreader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;

import androidx.annotation.NonNull;

/**
 * #277 speed gauge: a 240° arc whose scale is spread evenly by step (0, 5, 10, 25 … 500 Mbps),
 * a needle that chases the measured value, and the arc filling with colour behind it.
 */
public class SpeedGauge extends android.view.View implements Choreographer.FrameCallback {
    private static final float[] VALS = {0, 5, 10, 25, 50, 100, 250, 500};
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), arc = new Paint(Paint.ANTI_ALIAS_FLAG),
            tick = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG),
            needle = new Paint(Paint.ANTI_ALIAS_FLAG), hub = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Path tri = new Path();
    private final float d;
    private float value, shown;   // Mbps target, needle position 0..1
    private boolean needleOn, running;
    private long last;

    public SpeedGauge(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(14 * d);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setColor(0x17FFFFFF);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(14 * d);
        arc.setStrokeCap(Paint.Cap.ROUND);
        tick.setStrokeWidth(1.5f * d);
        tick.setColor(0x4DFFFFFF);
        label.setColor(0xFF7C82B8);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTextSize(10 * d);
        label.setFakeBoldText(true);
        needle.setColor(0xFFFFFFFF);
        hub.setColor(0xFF1E2450);
    }

    public void setNeedle(boolean on) { needleOn = on; invalidate(); }

    /** The measured speed in Mbps; the needle catches up smoothly. */
    public void setValue(float mbps) {
        value = Math.max(0, mbps);
        if (!running) { running = true; last = 0; Choreographer.getInstance().postFrameCallback(this); }
    }

    static float frac(float v) {
        for (int i = 0; i < VALS.length - 1; i++) {
            if (v < VALS[i + 1]) return (i + Math.max(0, v - VALS[i]) / (VALS[i + 1] - VALS[i])) / (VALS.length - 1);
        }
        return 1;
    }

    @Override
    public void doFrame(long now) {
        float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1e9f);
        last = now;
        float target = frac(value);
        shown += (target - shown) * Math.min(1, dt * 12);
        invalidate();
        if (Math.abs(target - shown) > 0.0005f || value > 0) Choreographer.getInstance().postFrameCallback(this);
        else running = false;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        Choreographer.getInstance().removeFrameCallback(this);
        running = false;
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), cx = w / 2, R = Math.min(w * 0.38f, getHeight() * 0.48f), cy = R + 18 * d;
        oval.set(cx - R, cy - R, cx + R, cy + R);
        // 240° from lower left (150° in Android's clock) round to lower right
        c.drawArc(oval, 150, 240, false, track);
        if (shown > 0.004f) {
            arc.setShader(new LinearGradient(cx - R, 0, cx + R, 0, 0xFF22D3EE, 0xFF6366F1, Shader.TileMode.CLAMP));
            c.drawArc(oval, 150, 240 * shown, false, arc);
        }
        for (int i = 0; i < VALS.length; i++) {
            double a = Math.toRadians(150 + 240.0 * i / (VALS.length - 1));
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            c.drawLine(cx + cos * (R - 12 * d), cy + sin * (R - 12 * d), cx + cos * (R - 7 * d), cy + sin * (R - 7 * d), tick);
            c.drawText(String.valueOf((int) VALS[i]), cx + cos * (R - 26 * d), cy + sin * (R - 26 * d) + 3.5f * d, label);
        }
        if (!needleOn) return;
        c.save();
        c.rotate(-120 + 240 * shown, cx, cy);
        tri.reset();
        tri.moveTo(cx - 3.4f * d, cy);
        tri.lineTo(cx, cy - (R - 12 * d));
        tri.lineTo(cx + 3.4f * d, cy);
        tri.close();
        c.drawPath(tri, needle);
        c.restore();
        c.drawCircle(cx, cy, 9 * d, needle);
        c.drawCircle(cx, cy, 4 * d, hub);
    }
}
