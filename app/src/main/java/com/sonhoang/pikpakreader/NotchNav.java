package com.sonhoang.pikpakreader;

// Lucian UX/UI Prompt #041 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#041
// Ported to an Android view: a bottom bar with a round notch; the coloured bubble sits in the notch
// over the current tab and springs across when another tab is chosen. Only the current tab shows
// its name; its icon rises into the bubble.

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

public class NotchNav extends View {

    public interface OnTab { void tab(int id); }

    private int[] ids = new int[0];
    private Drawable[] icons = new Drawable[0];
    private String[] labels = new String[0];
    private int current = -1;
    private float x, v, target;          // bubble centre (px), velocity
    private float[] lift = new float[0];  // 0..1 per tab: icon up in the bubble
    private boolean running;
    private OnTab onTab;
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubble = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();
    private int pressed = -1;
    private final float d;

    public NotchNav(Context c) { this(c, null); }

    public NotchNav(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        bar.setColor(c.getColor(R.color.surface));
        bubble.setColor(c.getColor(R.color.accent));
        text.setColor(c.getColor(R.color.text));
        text.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
        text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        text.setTextAlign(Paint.Align.CENTER);
    }

    public void setTabs(int[] ids, int[] iconRes, String[] labels) {
        this.ids = ids;
        this.labels = labels;
        icons = new Drawable[iconRes.length];
        for (int i = 0; i < iconRes.length; i++) icons[i] = getContext().getDrawable(iconRes[i]).mutate();
        lift = new float[ids.length];
        StringBuilder sb = new StringBuilder();
        for (String l : labels) sb.append(l).append(", ");
        setContentDescription("Thanh điều hướng: " + sb);
    }

    public void setOnTab(OnTab t) { onTab = t; }

    private float center(int i) {
        float pad = 14 * d + 12 * d;
        float w = (getWidth() - 2 * pad) / Math.max(1, ids.length);
        return pad + w * i + w / 2;
    }

    private int index(int id) {
        for (int i = 0; i < ids.length; i++) if (ids[i] == id) return i;
        return 0;
    }

    /** Shows {@code id} as current; the bubble starts at {@code fromId}'s place and springs over. */
    public void select(int id, int fromId) {
        int i = index(id), from = fromId == 0 ? i : index(fromId);
        current = i;
        if (getWidth() == 0) {
            post(() -> select(id, fromId));
            return;
        }
        target = center(i);
        if (from != i && !Fx.reduced(getContext())) {
            x = center(from);
            v = 0;
            for (int k = 0; k < lift.length; k++) lift[k] = k == from ? 1f : 0f;
            run();
        } else {
            x = target;
            for (int k = 0; k < lift.length; k++) lift[k] = k == i ? 1f : 0f;
            invalidate();
        }
    }

    private void run() {
        if (running) return;
        running = true;
        postOnAnimation(this::step);
    }

    private void step() {
        // the element's spring: a = (target - x) * .16 - v * .42 per frame
        float a = (target - x) * 0.16f - v * 0.42f;
        v += a;
        x += v;
        boolean moving = Math.abs(target - x) > 0.3f || Math.abs(v) > 0.3f;
        for (int k = 0; k < lift.length; k++) {
            float want = k == current ? 1f : 0f;
            lift[k] += (want - lift[k]) * 0.22f;
            if (Math.abs(want - lift[k]) > 0.01f) moving = true; else lift[k] = want;
        }
        if (!moving) { x = target; v = 0; running = false; invalidate(); return; }
        invalidate();
        postOnAnimation(this::step);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (current >= 0) { target = center(current); x = target; }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (ids.length == 0) return;
        float w = getWidth(), h = getHeight();
        float barH = 64 * d, m = 12 * d, top = h - barH - 8 * d;
        r.set(m, top, w - m, h - 8 * d);
        float notchR = 36 * d, bubbleR = 27 * d;
        // bar with a round bite out of the top edge under the bubble
        path.reset();
        path.addRoundRect(r, 26 * d, 26 * d, Path.Direction.CW);
        Path hole = new Path();
        hole.addCircle(x, top - 4 * d, notchR, Path.Direction.CW);
        path.op(hole, Path.Op.DIFFERENCE);
        c.drawPath(path, bar);
        // bubble
        float by = top - 4 * d;
        c.drawCircle(x, by, bubbleR, bubble);
        int text2 = getContext().getColor(R.color.text2);
        for (int i = 0; i < ids.length; i++) {
            float cx = center(i), li = lift[i];
            int size = (int) (24 * d);
            float iy = top + 14 * d - li * (top + 14 * d + size / 2f - by);
            Drawable ic = icons[i];
            ic.setTint(li > 0.5f ? 0xFFFFFFFF : text2);
            float s = i == pressed ? .85f : 1f;
            int half = (int) (size * s / 2);
            ic.setBounds((int) (cx - half), (int) (iy + size / 2f - half), (int) (cx + half), (int) (iy + size / 2f + half));
            ic.draw(c);
            if (li > 0.02f) {
                text.setAlpha((int) (255 * li));
                c.drawText(labels[i], cx, h - 8 * d - 12 * d + (1 - li) * 6 * d, text);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (ids.length == 0) return false;
        int hit = -1;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < ids.length; i++) {
            float dist = Math.abs(e.getX() - center(i));
            if (dist < best) { best = dist; hit = i; }
        }
        float top = getHeight() - 64 * d - 8 * d;
        if (e.getY() < top - 34 * d && Math.abs(e.getX() - x) > 30 * d) hit = -1;   // empty space above the bar
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (hit < 0) return false;
                pressed = hit;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                int p = pressed;
                pressed = -1;
                invalidate();
                if (p >= 0 && p == hit) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    if (p != current) {
                        int from = current;
                        current = p;
                        target = center(p);
                        if (Fx.reduced(getContext())) { x = target; invalidate(); } else run();
                        int id = ids[p];
                        postDelayed(() -> { if (onTab != null) onTab.tab(id); }, Fx.reduced(getContext()) ? 0 : 160);
                        NavBar.lastTab = ids[from];
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
        }
        return true;
    }

    @Override
    public boolean performClick() { return super.performClick(); }
}
