package com.sonhoang.pikpakreader;

// Lucian UX/UI Prompt #438 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#438
// Ported to an Android view: the button shrinks into a spinning circle while it works, turns green
// with a drawn check when it is done, then grows back.

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

public class MorphButton extends View {

    public static final int IDLE = 0, BUSY = 1, OK = 2;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path check = new Path();
    private final Path part = new Path();
    private String text = "";
    private int color, okColor = 0xFF2EBD6B;
    private int state = IDLE;
    private float shrink;        // 0 = full width, 1 = circle
    private float labelAlpha = 1f;
    private float spin, spinAlpha, checkDraw, green;
    private ValueAnimator widthAnim, spinner;
    private OnClickListener click;

    public MorphButton(Context c, String text, int color) {
        super(c);
        this.text = text;
        this.color = color;
        float d = getResources().getDisplayMetrics().density;
        label.setColor(0xFFFFFFFF);
        label.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
        label.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        label.setTextAlign(Paint.Align.CENTER);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(0xFFFFFFFF);
        stroke.setStrokeWidth(2.6f * d);
        setClickable(true);
        setFocusable(true);
        setContentDescription(text);
    }

    public void setText(String t) { text = t; setContentDescription(t); invalidate(); }

    public void setColor(int c) { color = c; invalidate(); }

    public int state() { return state; }

    @Override public void setOnClickListener(OnClickListener l) { click = l; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (state == IDLE) animate().scaleX(.93f).scaleY(.93f).setDuration(120).setInterpolator(Fx.ease()).start();
                return true;
            case MotionEvent.ACTION_UP:
                animate().scaleX(1f).scaleY(1f).setDuration(500).setInterpolator(Fx.pop()).start();
                if (state == IDLE && e.getX() >= 0 && e.getX() <= getWidth() && e.getY() >= 0 && e.getY() <= getHeight()) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if (click != null) click.onClick(this);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                animate().scaleX(1f).scaleY(1f).setDuration(300).start();
                return true;
        }
        return super.onTouchEvent(e);
    }

    @Override public boolean performClick() { if (state == IDLE && click != null) click.onClick(this); return super.performClick(); }

    /** Shrinks into the spinner. */
    public void busy() {
        if (state == BUSY) return;
        state = BUSY;
        morph(1f, 460, Fx.inOut());
        Fx.anim(labelAlpha, 0f, 220, Fx.ease(), a -> { labelAlpha = (float) a.getAnimatedValue(); invalidate(); });
        Fx.anim(0f, 1f, 200, Fx.ease(), a -> { spinAlpha = (float) a.getAnimatedValue(); invalidate(); }).setStartDelay(220);
        if (spinner != null) spinner.cancel();
        spinner = ValueAnimator.ofFloat(0, 360);
        spinner.setDuration(750);
        spinner.setRepeatCount(ValueAnimator.INFINITE);
        spinner.setInterpolator(null);
        spinner.addUpdateListener(a -> { spin = (float) a.getAnimatedValue(); invalidate(); });
        spinner.start();
    }

    /** Turns green with a check, then (after a second) grows back and runs {@code after}. */
    public void ok(Runnable after) {
        if (state != BUSY) busy();
        state = OK;
        if (spinner != null) spinner.cancel();
        spinAlpha = 0f;
        Fx.anim(0f, 1f, 350, Fx.ease(), a -> { green = (float) a.getAnimatedValue(); invalidate(); });
        Fx.anim(0f, 1f, 380, Fx.ease(), a -> { checkDraw = (float) a.getAnimatedValue(); invalidate(); }).setStartDelay(120);
        Fx.popScale(this);
        performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        postDelayed(() -> {
            if (after != null) after.run();
        }, Fx.reduced(getContext()) ? 600 : 1000);
    }

    /** Back to the full button (after an error, the caller shakes the field). */
    public void idle() {
        state = IDLE;
        if (spinner != null) spinner.cancel();
        spinAlpha = 0f;
        checkDraw = 0f;
        Fx.anim(green, 0f, 300, Fx.ease(), a -> { green = (float) a.getAnimatedValue(); invalidate(); });
        morph(0f, 620, new android.view.animation.PathInterpolator(.34f, 1.32f, .5f, 1f));
        Fx.anim(labelAlpha, 1f, 220, Fx.ease(), a -> { labelAlpha = (float) a.getAnimatedValue(); invalidate(); }).setStartDelay(160);
    }

    private void morph(float to, long ms, android.view.animation.Interpolator i) {
        if (widthAnim != null) widthAnim.cancel();
        widthAnim = Fx.anim(shrink, to, Fx.reduced(getContext()) ? 0 : ms, i, a -> { shrink = (float) a.getAnimatedValue(); invalidate(); });
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xff, ag = (a >> 8) & 0xff, ab = a & 0xff;
        int br = (b >> 16) & 0xff, bgc = (b >> 8) & 0xff, bb = b & 0xff;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bgc - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float bw = w - (w - h) * Math.max(0f, Math.min(1.05f, shrink));
        rect.set((w - bw) / 2f, 0, (w + bw) / 2f, h);
        bg.setColor(mix(color, okColor, green));
        c.drawRoundRect(rect, h / 2f, h / 2f, bg);
        if (labelAlpha > 0.01f) {
            label.setAlpha((int) (255 * labelAlpha));
            c.drawText(text, w / 2f, h / 2f - (label.descent() + label.ascent()) / 2f, label);
        }
        float r = h * 0.23f;
        if (spinAlpha > 0.01f) {
            stroke.setAlpha((int) (70 * spinAlpha));
            c.drawCircle(w / 2f, h / 2f, r, stroke);
            stroke.setAlpha((int) (255 * spinAlpha));
            c.drawArc(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r, spin - 90, 90, false, stroke);
        }
        if (checkDraw > 0.01f) {
            check.reset();
            check.moveTo(w / 2f - r * 1.0f, h / 2f + r * 0.05f);
            check.lineTo(w / 2f - r * 0.25f, h / 2f + r * 0.8f);
            check.lineTo(w / 2f + r * 1.1f, h / 2f - r * 0.7f);
            PathMeasure pm = new PathMeasure(check, false);
            float len = pm.getLength();
            if (pm.nextContour()) len += pm.getLength();
            pm = new PathMeasure(check, false);
            part.reset();
            float want = len * checkDraw, done = 0;
            do {
                float l = pm.getLength();
                pm.getSegment(0, Math.min(l, want - done), part, true);
                done += l;
            } while (done < want && pm.nextContour());
            stroke.setAlpha(255);
            c.drawPath(part, stroke);
        }
    }
}
