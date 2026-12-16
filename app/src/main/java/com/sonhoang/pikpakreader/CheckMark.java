// Lucian UX/UI Prompt #014 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#014
package com.sonhoang.pikpakreader;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

/**
 * #014 check: a ring that fills with the accent colour, then a ✓ drawn stroke by stroke.
 * {@link Row} puts it beside a label; the whole row toggles it.
 */
public class CheckMark extends android.view.View {
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), seg = new Path();
    private final float d;
    private boolean on;
    private float grow, draw;   // fill scale, ✓ length
    private ValueAnimator ga, da;

    public CheckMark(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2 * d);
        ring.setColor(c.getColor(R.color.hint));
        fill.setColor(c.getColor(R.color.accent));
        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeWidth(2.8f * d * 26 / 26f);
        tick.setStrokeCap(Paint.Cap.ROUND);
        tick.setStrokeJoin(Paint.Join.ROUND);
        tick.setColor(c.getColor(R.color.on_accent));
    }

    @Override
    protected void onMeasure(int w, int h) {
        int s = Math.round(26 * d);
        setMeasuredDimension(resolveSize(s, w), resolveSize(s, h));
    }

    public boolean isChecked() { return on; }

    public void setChecked(boolean v, boolean animate) {
        on = v;
        if (ga != null) ga.cancel();
        if (da != null) da.cancel();
        if (!animate || Fx.reduced(getContext())) { grow = draw = v ? 1 : 0; invalidate(); return; }
        ga = ValueAnimator.ofFloat(grow, v ? 1 : 0);
        ga.setDuration(450);
        ga.setInterpolator(v ? Fx.spring() : Fx.ease());
        ga.addUpdateListener(a -> { grow = (float) a.getAnimatedValue(); invalidate(); });
        ga.start();
        da = ValueAnimator.ofFloat(draw, v ? 1 : 0);
        da.setDuration(v ? 350 : 150);
        da.setStartDelay(v ? 120 : 0);
        da.setInterpolator(Fx.ease());
        da.addUpdateListener(a -> { draw = (float) a.getAnimatedValue(); invalidate(); });
        da.start();
        animate().scaleX(.86f).scaleY(.86f).setDuration(90).withEndAction(() ->
                animate().scaleX(1).scaleY(1).setDuration(300).setInterpolator(Fx.spring()).start()).start();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float s = Math.min(getWidth(), getHeight()), cx = getWidth() / 2f, cy = getHeight() / 2f, k = s / 26f;
        if (grow < 1) c.drawCircle(cx, cy, s / 2 - d, ring);
        if (grow > 0) c.drawCircle(cx, cy, s / 2 * Math.max(0, grow), fill);
        if (draw > 0.01f) {
            float ox = cx - 13 * k, oy = cy - 13 * k;
            path.reset();
            path.moveTo(ox + 7.5f * k, oy + 13.5f * k);
            path.lineTo(ox + 11.3f * k, oy + 17.3f * k);
            path.lineTo(ox + 18.7f * k, oy + 9.3f * k);
            PathMeasure pm = new PathMeasure(path, false);
            seg.reset();
            pm.getSegment(0, pm.getLength() * Math.min(1, draw), seg, true);
            c.drawPath(seg, tick);
        }
    }

    /** A label with the check at its start; tapping the row toggles it. */
    public static class Row extends LinearLayout {
        public final CheckMark mark;
        public final TextView label;
        private Ui.OnToggle listener;

        public Row(Context c, String text, boolean checked) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
            mark = new CheckMark(c);
            mark.setChecked(checked, false);
            addView(mark);
            label = new TextView(c);
            label.setText(text);
            label.setTextColor(c.getColor(R.color.text));
            label.setTextSize(14);
            label.setPadding(Ui.dp(c, 12), 0, 0, 0);
            addView(label, new LayoutParams(0, -2, 1));
            setClickable(true);
            setOnClickListener(v -> setChecked(!isChecked()));
        }

        public boolean isChecked() { return mark.isChecked(); }

        public void setChecked(boolean v) {
            mark.setChecked(v, true);
            if (listener != null) listener.set(v);
        }

        public void setOnToggle(Ui.OnToggle l) { listener = l; }

        @Override
        public CharSequence getAccessibilityClassName() { return android.widget.CheckBox.class.getName(); }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setCheckable(true);
            info.setChecked(isChecked());
        }
    }
}
