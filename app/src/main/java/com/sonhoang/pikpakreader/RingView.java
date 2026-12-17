package com.sonhoang.pikpakreader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/**
 * File-type tile ("EPUB" on blue…). While the file downloads, a ring fills around the label;
 * once it is on the phone a small green check sits on the corner.
 */
public class RingView extends View {

    private final Paint tile = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private String text = "";
    private float progress = -1f, shown = -1f;

    public RingView(Context c) {
        super(c);
        label.setColor(0xFFFFFFFF);
        label.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        label.setTextAlign(Paint.Align.CENTER);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        ring.setColor(0xFFFFFFFF);
        dot.setColor(0xFF2EBD6B);
    }

    /** @param p -1 not downloaded, 0..1 downloading, 1 done */
    public void set(String ext, int color, float p) {
        text = ext.length() > 4 ? ext.substring(0, 4) : ext;
        tile.setColor(color);
        float from = shown;
        progress = p;
        if (from >= 0 && p > from && p < 1 && !Fx.reduced(getContext())) {
            Fx.anim(from, p, 300, Fx.ease(), a -> { shown = (float) a.getAnimatedValue(); invalidate(); });
        } else {
            shown = p;
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
        r.set(0, 0, w, h);
        c.drawRoundRect(r, 11 * d, 11 * d, tile);
        label.setTextSize((text.length() > 3 ? 9.5f : 11f) * d);
        if (progress >= 0 && progress < 1) {
            Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);
            dim.setColor(0x66000000);
            c.drawRoundRect(r, 11 * d, 11 * d, dim);
            float s = 2.6f * d, pad = 6 * d;
            ring.setStrokeWidth(s);
            ring.setAlpha(70);
            c.drawCircle(w / 2, h / 2, w / 2 - pad, ring);
            ring.setAlpha(255);
            c.drawArc(pad, pad, w - pad, h - pad, -90, 360 * Math.max(0.03f, shown), false, ring);
            label.setTextSize(9 * d);
            c.drawText(Math.round(progress * 100) + "%", w / 2, h / 2 - (label.descent() + label.ascent()) / 2, label);
            return;
        }
        if ("▶".equals(text)) {
            // drawn as a shape: Huawei turns the ▶ character into a coloured emoji box
            float t = Math.min(w, h) * 0.2f, cx = w / 2 + t * 0.15f, cy = h / 2;
            android.graphics.Path tri = new android.graphics.Path();
            tri.moveTo(cx - t * 0.8f, cy - t);
            tri.lineTo(cx + t, cy);
            tri.lineTo(cx - t * 0.8f, cy + t);
            tri.close();
            c.drawPath(tri, label);
        } else {
            c.drawText(text, w / 2, h / 2 - (label.descent() + label.ascent()) / 2, label);
        }
        if (progress >= 1) {
            float rr = 7 * d;
            Paint ringBg = new Paint(Paint.ANTI_ALIAS_FLAG);
            ringBg.setColor(getContext().getColor(R.color.bg));
            c.drawCircle(w - rr + 2 * d, h - rr + 2 * d, rr + 1.5f * d, ringBg);
            c.drawCircle(w - rr + 2 * d, h - rr + 2 * d, rr, dot);
            Paint ck = new Paint(Paint.ANTI_ALIAS_FLAG);
            ck.setColor(0xFFFFFFFF);
            ck.setStyle(Paint.Style.STROKE);
            ck.setStrokeWidth(1.8f * d);
            ck.setStrokeCap(Paint.Cap.ROUND);
            float cx = w - rr + 2 * d, cy = h - rr + 2 * d;
            c.drawLine(cx - 3.5f * d, cy, cx - d, cy + 2.5f * d, ck);
            c.drawLine(cx - d, cy + 2.5f * d, cx + 3.5f * d, cy - 2.5f * d, ck);
        }
    }
}
