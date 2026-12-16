package com.sonhoang.pikpakreader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;

/**
 * A wide round button that is also its own progress bar (as in readestPM's update card):
 * the accent fill grows from the left with the percentage on it, a label sits on the right.
 */
public class ProgressPill extends android.view.View {
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            left = new Paint(Paint.ANTI_ALIAS_FLAG), right = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float d;
    private float progress = 1, shown = 1;
    private String leftText = "", rightText = "";

    public ProgressPill(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        bg.setColor(c.getColor(R.color.surface2));
        fill.setColor(c.getColor(R.color.accent));
        left.setColor(c.getColor(R.color.on_accent));
        left.setTextSize(17 * d);
        left.setFakeBoldText(true);
        right.setTextSize(14.5f * d);
        right.setFakeBoldText(true);
        right.setTextAlign(Paint.Align.RIGHT);
        setClickable(true);
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(getDefaultSize(0, w), resolveSize(Math.round(56 * d), h));
    }

    /** progress 0..1 (1 = a full accent button), and the two labels. */
    public void set(float p, String l, String rgt) {
        progress = Math.max(0, Math.min(1, p));
        leftText = l == null ? "" : l;
        rightText = rgt == null ? "" : rgt;
        setContentDescription(leftText + " " + rightText);
        // the fill glides to the new value
        animate().cancel();
        float from = shown;
        Fx.anim(from, progress, progress < from ? 0 : 220, Fx.ease(), a -> { shown = (float) a.getAnimatedValue(); invalidate(); });
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight(), rad = h / 2;
        r.set(0, 0, w, h);
        c.drawRoundRect(r, rad, rad, bg);
        // the fill starts just wide enough for the percentage and grows from there with every step,
        // with a rounded end (it used to stay at its minimum width until about a third)
        float minW = Math.min(w, left.measureText(leftText.isEmpty() ? "100%" : leftText) + 44 * d);
        float fw = shown >= 0.999f ? w : minW + (w - minW) * shown;
        r.set(0, 0, fw, h);
        c.drawRoundRect(r, rad, rad, fill);
        r.set(0, 0, w, h);
        float base = h / 2 - (left.descent() + left.ascent()) / 2;
        c.drawText(leftText, 22 * d, base, left);
        // the right label sits on the fill when the bar is full, else on the track
        right.setColor(getContext().getColor(fw >= w - 1 ? R.color.on_accent : R.color.text));
        float rb = h / 2 - (right.descent() + right.ascent()) / 2;
        c.drawText(rightText, w - 22 * d, rb, right);
    }
}
