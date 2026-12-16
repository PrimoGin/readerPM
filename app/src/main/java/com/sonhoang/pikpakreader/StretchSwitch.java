// Lucian UX/UI Prompt #013 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#013
package com.sonhoang.pikpakreader;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;

/**
 * #013 Stretchy switch: the knob stretches like rubber while it travels and while a finger holds
 * it, then springs into place; inside the knob a ✕ is redrawn as a ✓. Tap it or drag the knob.
 */
public class StretchSwitch extends android.view.View {
    public interface OnChange { void changed(StretchSwitch s, boolean on); }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), knob = new Paint(Paint.ANTI_ALIAS_FLAG),
            shadow = new Paint(Paint.ANTI_ALIAS_FLAG), mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path x = new Path(), v = new Path(), seg = new Path();
    private final float d;
    private boolean on, pressed, dragged;
    private float pos;        // 0 = off .. 1 = on (the knob's place)
    private float stretch;    // 0..1 (extra knob width)
    private float checkT;     // 0 = ✕ .. 1 = ✓
    private int trackColor;
    private float downX, downPos;
    private OnChange listener;
    private ValueAnimator posAnim, stretchAnim, colorAnim, checkAnim;

    public StretchSwitch(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        knob.setColor(0xFFFFFFFF);
        shadow.setColor(0x33000000);
        mark.setStyle(Paint.Style.STROKE);
        mark.setStrokeWidth(2.4f * d);
        mark.setStrokeCap(Paint.Cap.ROUND);
        mark.setStrokeJoin(Paint.Join.ROUND);
        trackColor = c.getColor(R.color.stroke);
        setClickable(true);
        setFocusable(true);
        setMinimumWidth(Math.round(58 * d));
        setMinimumHeight(Math.round(34 * d));
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(Math.round(58 * d), w), resolveSize(Math.round(34 * d), h));
    }

    public boolean isChecked() { return on; }

    public void setOnCheckedChangeListener(OnChange l) { listener = l; }

    public void setChecked(boolean value) { setChecked(value, false); }

    public void setChecked(boolean value, boolean animate) {
        boolean changed = value != on;
        on = value;
        int to = getContext().getColor(on ? R.color.switch_on : R.color.stroke);
        if (!animate || Fx.reduced(getContext())) {
            pos = on ? 1 : 0;
            checkT = on ? 1 : 0;
            trackColor = to;
            invalidate();
        } else {
            posAnim = restart(posAnim, pos, on ? 1 : 0, 500, Fx.spring(), a -> pos = (float) a.getAnimatedValue());
            checkAnim = restart(checkAnim, checkT, on ? 1 : 0, 420, Fx.ease(), a -> checkT = (float) a.getAnimatedValue());
            if (colorAnim != null) colorAnim.cancel();
            colorAnim = ValueAnimator.ofObject(new ArgbEvaluator(), trackColor, to);
            colorAnim.setDuration(400);
            colorAnim.setInterpolator(Fx.ease());
            colorAnim.addUpdateListener(a -> { trackColor = (int) a.getAnimatedValue(); invalidate(); });
            colorAnim.start();
            // a quick stretch as it sets off, even for a tap
            stretchAnim = restart(stretchAnim, stretch, 1, 170, Fx.ease(), a -> stretch = (float) a.getAnimatedValue());
            postDelayed(() -> { if (!pressed) stretchAnim = restart(stretchAnim, stretch, 0, 250, Fx.ease(), a -> stretch = (float) a.getAnimatedValue()); }, 170);
        }
        if (changed) sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED);
        if (changed && listener != null) listener.changed(this, on);
    }

    public void toggle() { setChecked(!on, true); }

    @Override
    public boolean performClick() {
        super.performClick();
        toggle();
        return true;
    }

    private ValueAnimator restart(ValueAnimator old, float from, float to, long ms, android.animation.TimeInterpolator i,
                                  ValueAnimator.AnimatorUpdateListener u) {
        if (old != null) old.cancel();
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(ms);
        a.setInterpolator(i);
        a.addUpdateListener(x -> { u.onAnimationUpdate(x); invalidate(); });
        a.start();
        return a;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                pressed = true;
                dragged = false;
                downX = e.getX();
                downPos = pos;
                if (posAnim != null) posAnim.cancel();
                stretchAnim = restart(stretchAnim, stretch, 1, 250, Fx.ease(), a -> stretch = (float) a.getAnimatedValue());
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX;
                if (Math.abs(dx) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) dragged = true;
                if (dragged) {
                    pos = Math.max(0, Math.min(1, downPos + dx / (24 * d)));
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                pressed = false;
                stretchAnim = restart(stretchAnim, stretch, 0, 250, Fx.ease(), a -> stretch = (float) a.getAnimatedValue());
                if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) { setChecked(on, true); return true; }
                if (dragged) {
                    boolean want = pos > 0.5f;
                    if (want == on) setChecked(on, true); else setChecked(want, true);
                    playSoundEffect(android.view.SoundEffectConstants.CLICK);
                } else {
                    performClick();
                }
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight();
        float th = 34 * d, tw = 58 * d, left = (w - tw) / 2, top = (h - th) / 2;
        track.setColor(isEnabled() ? trackColor : (trackColor & 0x00FFFFFF) | 0x66000000);
        r.set(left, top, left + tw, top + th);
        c.drawRoundRect(r, th / 2, th / 2, track);
        float ks = 26 * d, kw = ks + 7 * d * stretch, inset = 4 * d;
        // the knob's left edge: slides from inset to (tw - inset - ks); a stretched "on" knob grows inwards
        float travel = tw - 2 * inset - ks;
        float kx = left + inset + travel * pos - (kw - ks) * pos;
        float ky = top + inset;
        r.set(kx, ky + 1.2f * d, kx + kw, ky + ks + 1.2f * d);
        c.drawRoundRect(r, ks / 2, ks / 2, shadow);
        r.set(kx, ky, kx + kw, ky + ks);
        c.drawRoundRect(r, ks / 2, ks / 2, knob);
        // ✕ → ✓ inside the knob
        float cx = kx + kw / 2, cy = ky + ks / 2, s = ks / 24f;
        x.reset();
        x.moveTo(cx - 4.5f * s, cy - 4.5f * s); x.lineTo(cx + 4.5f * s, cy + 4.5f * s);
        x.moveTo(cx + 4.5f * s, cy - 4.5f * s); x.lineTo(cx - 4.5f * s, cy + 4.5f * s);
        v.reset();
        v.moveTo(cx - 6.5f * s, cy + 0.5f * s); v.lineTo(cx - 2f * s, cy + 5f * s); v.lineTo(cx + 6.5f * s, cy - 4f * s);
        float xt = Math.max(0, 1 - checkT * 1.6f), vt = Math.max(0, (checkT - 0.35f) / 0.65f);
        mark.setColor(0xFFA3A0AA);
        drawPart(c, x, xt);
        mark.setColor(getContext().getColor(R.color.switch_on));
        drawPart(c, v, vt);
    }

    private void drawPart(Canvas c, Path p, float t) {
        if (t <= 0.01f) return;
        PathMeasure pm = new PathMeasure(p, false);
        do {
            seg.reset();
            pm.getSegment(0, pm.getLength() * Math.min(1, t), seg, true);
            c.drawPath(seg, mark);
        } while (pm.nextContour());
    }

    @Override
    public CharSequence getAccessibilityClassName() { return android.widget.Switch.class.getName(); }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setCheckable(true);
        info.setChecked(on);
    }
}
