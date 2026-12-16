package com.sonhoang.pikpakreader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Bottom bar in the "liquid glass" style: a floating frosted capsule with every tab's icon and name.
 * The current tab sits in a small dark pill; when the tab changes (or the pill is dragged) the pill
 * swells into a clear lens, bigger than the bar, that magnifies and bends what is under it
 * (Android 13+), slides with a spring and shrinks back on the new tab.
 */
public class LiquidTabBar extends FrameLayout {

    public interface OnTab { void tab(int id); }

    private static final String LENS_SHADER =
            "uniform shader content;\n"
            + "uniform float2 c;\n"
            + "uniform float2 hs;\n"
            + "uniform float s;\n"
            + "half4 main(float2 p) {\n"
            + "  float2 d = (p - c) / hs;\n"
            + "  float r = pow(pow(abs(d.x), 4.0) + pow(abs(d.y), 4.0), 0.25);\n"
            + "  if (s < 0.01 || r >= 1.0) return content.eval(p);\n"
            + "  float mag = 1.0 - 0.24 * s * (1.0 - r * r);\n"
            + "  float edge = smoothstep(0.68, 1.0, r);\n"
            + "  half4 col = content.eval(c + (p - c) * (mag + edge * 0.18 * s));\n"
            + "  half4 red = content.eval(c + (p - c) * (mag + edge * 0.24 * s));\n"
            + "  col.r = mix(col.r, red.r, edge * s);\n"
            + "  return col;\n"
            + "}\n";

    private final float d;
    private final GlassView bar;
    private final Layer layer;
    private int[] ids = new int[0];
    private Drawable[] icons = new Drawable[0];
    /** The filled look of each icon, for the selected tab (falls back to the outline). */
    private Drawable[] filled = new Drawable[0];
    private String[] labels = new String[0];
    private OnTab onTab;
    private int current = -1;
    // one spring state: x = centre of the pill/lens, s = 0 small dark pill … 1 big clear lens
    private float x, vx, tx, s, vs, ts;
    private long holdUntil, lastFrame;
    private boolean running, dragging, downOnPill;
    private float downX, dragFrom;
    private RuntimeShader shader;

    public LiquidTabBar(Context c) { this(c, null); }

    public LiquidTabBar(Context c, AttributeSet a) {
        super(c, a);
        d = getResources().getDisplayMetrics().density;
        setClipChildren(false);
        bar = new GlassView(c);
        bar.corners(30 * d);
        LayoutParams bl = new LayoutParams(-1, (int) (60 * d), android.view.Gravity.BOTTOM);
        bl.setMargins((int) (12 * d), 0, (int) (12 * d), (int) (14 * d));
        addView(bar, bl);
        layer = new Layer(c);
        addView(layer, new LayoutParams(-1, -1));
        if (Build.VERSION.SDK_INT >= 33) {
            try { shader = new RuntimeShader(LENS_SHADER); } catch (Throwable t) { shader = null; }
        }
        setContentDescription("Thanh điều hướng");
    }

    public void setTabs(int[] ids, int[] iconRes, String[] labels) {
        this.ids = ids;
        this.labels = labels;
        icons = new Drawable[iconRes.length];
        for (int i = 0; i < iconRes.length; i++) icons[i] = getContext().getDrawable(iconRes[i]).mutate();
        layer.invalidate();
    }

    private final java.util.Set<Integer> dots = new java.util.HashSet<>();

    /** A dot on one tab's icon (by its id). */
    public void setDot(int id, boolean on) {
        if (on ? dots.add(id) : dots.remove(id)) layer.invalidate();
    }

    public void setSelectedIcons(int[] iconRes) {
        filled = new Drawable[iconRes.length];
        for (int i = 0; i < iconRes.length; i++) filled[i] = getContext().getDrawable(iconRes[i]).mutate();
        layer.invalidate();
    }

    public void setOnTab(OnTab t) { onTab = t; }

    @Override
    public void draw(Canvas c) {
        if (GlassView.capturing > 0) return;   // keep the icons and names out of the glass's copy
        super.draw(c);
    }

    private float barLeft() { return 12 * d; }

    private float barRight() { return getWidth() - 12 * d; }

    private float barCenterY() { return getHeight() - 14 * d - 30 * d; }

    private float center(int i) {
        float pad = 6 * d, w = (barRight() - barLeft() - 2 * pad) / Math.max(1, ids.length);
        return barLeft() + pad + w * i + w / 2;
    }

    private int index(int id) {
        for (int i = 0; i < ids.length; i++) if (ids[i] == id) return i;
        return 0;
    }

    private int nearest(float px) {
        int b = 0;
        float bd = Float.MAX_VALUE;
        for (int i = 0; i < ids.length; i++) {
            float dd = Math.abs(center(i) - px);
            if (dd < bd) { bd = dd; b = i; }
        }
        return b;
    }

    /** Marks {@code id} current; when coming from another tab the lens travels over from it. */
    public void select(int id, int fromId) {
        if (getWidth() == 0) { post(() -> select(id, fromId)); return; }
        int i = index(id), from = fromId == 0 ? i : index(fromId);
        current = i;
        if (from != i && !Fx.reduced(getContext())) {
            x = center(from);
            vx = 0;
            go(i);
        } else {
            x = tx = center(i);
            s = ts = 0;
            layer.invalidate();
        }
    }

    private void go(int i) {
        current = i;
        tx = center(i);
        ts = 1;
        holdUntil = System.currentTimeMillis() + 260;
        run();
    }

    private void run() {
        if (running) return;
        running = true;
        lastFrame = 0;
        Choreographer.getInstance().postFrameCallback(this::frame);
    }

    private void frame(long nanos) {
        float dt = lastFrame == 0 ? 1 / 60f : Math.min(0.033f, (nanos - lastFrame) / 1e9f);
        lastFrame = nanos;
        if (!dragging) {
            vx += (220 * (tx - x) - 24 * vx) * dt;
            x += vx * dt;
            if (System.currentTimeMillis() > holdUntil) ts = 0;
        }
        vs += (260 * (ts - s) - 26 * vs) * dt;
        s += vs * dt;
        s = Math.max(-0.05f, Math.min(1.08f, s));
        boolean moving = dragging || Math.abs(tx - x) > 0.3f || Math.abs(vx) > 0.5f || Math.abs(ts - s) > 0.003f
                || Math.abs(vs) > 0.01f || System.currentTimeMillis() < holdUntil;
        if (!moving) { x = tx; s = ts; running = false; }
        bendUnderLens();
        layer.invalidate();
        if (running && isAttachedToWindow()) Choreographer.getInstance().postFrameCallback(this::frame);
        else running = false;
    }

    /** Android 13+: the lens magnifies and bends the icons under it (a shader on the icon layer). */
    private void bendUnderLens() {
        if (Build.VERSION.SDK_INT < 33 || shader == null) return;
        float ss = Math.max(0f, Math.min(1f, s));
        if (ss > 0.01f) {
            float w = 62 * d + (86 * d - 62 * d) * ss, h = 50 * d + (74 * d - 50 * d) * ss;
            shader.setFloatUniform("c", x, barCenterY());
            shader.setFloatUniform("hs", w / 2, h / 2);
            shader.setFloatUniform("s", ss);
            layer.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"));
        } else {
            layer.setRenderEffect(null);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (current >= 0 && !running) { x = tx = center(current); layer.invalidate(); }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (ids.length == 0) return false;
        float top = barCenterY() - 40 * d;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (e.getY() < top) return false;
                downX = e.getX();
                downOnPill = current >= 0 && Math.abs(e.getX() - center(current)) < 36 * d;
                dragFrom = x;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (downOnPill && (dragging || Math.abs(e.getX() - downX) > 8 * d)) {
                    if (!dragging) {
                        dragging = true;
                        ts = 1;
                        getParent().requestDisallowInterceptTouchEvent(true);
                        run();
                    }
                    x = Math.max(center(0), Math.min(center(ids.length - 1), dragFrom + e.getX() - downX));
                    vx = 0;
                }
                return true;
            case MotionEvent.ACTION_UP: {
                int target = dragging ? nearest(x) : nearest(e.getX());
                dragging = false;
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                int was = current;
                go(target);
                if (target != was) {
                    NavBar.lastTab = ids[was];
                    if (onTab != null) onTab.tab(ids[target]);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                if (dragging) { dragging = false; go(current); }
                return true;
        }
        return true;
    }

    @Override
    public boolean performClick() { return super.performClick(); }

    /** Draws the pill / lens, the icons and names; on Android 13+ the lens bends what is under it. */
    private final class Layer extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Layer(Context c) {
            super(c);
            rim.setStyle(Paint.Style.STROKE);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(10.5f * getResources().getDisplayMetrics().scaledDensity);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        }

        @Override
        protected void onDraw(Canvas c) {
            if (ids.length == 0) return;
            boolean dark = Glass.dark(getContext());
            float cy = barCenterY();
            float ss = Math.max(0f, Math.min(1f, s));
            float w = mix(62 * d, 86 * d, ss), h = mix(50 * d, 74 * d, ss);
            r.set(x - w / 2, cy - h / 2, x + w / 2, cy + h / 2);
            // the resting pill fades as the lens grows
            fill.setShader(null);
            // the resting pill: a soft wash of the set's accent
            fill.setColor(argb((dark ? 0.24f : 0.13f) * (1 - ss), getContext().getColor(R.color.accent)));
            c.drawRoundRect(r, h / 2, h / 2, fill);
            // the lens: a little brighter, a bright inner edge and a rainbow rim
            if (ss > 0.01f) {
                fill.setColor(argb(0.08f * ss, 0xFFFFFF));
                c.drawRoundRect(r, h / 2, h / 2, fill);
                rim.setShader(null);
                rim.setStrokeWidth(1.4f * d);
                rim.setColor(argb(0.45f * ss, 0xFFFFFF));
                c.drawRoundRect(r, h / 2, h / 2, rim);
                rim.setStrokeWidth(1.6f * d);
                rim.setShader(new SweepGradient(x, cy, new int[]{0xFF7DF9FF, 0xFFFF7DE9, 0xFFFFE07D, 0xFF7DFFB0, 0xFF7DF9FF}, null));
                rim.setAlpha((int) (200 * ss));
                RectF o = new RectF(r);
                o.inset(-0.8f * d, -0.8f * d);
                c.drawRoundRect(o, o.height() / 2, o.height() / 2, rim);
            }
            int sel = nearest(x);
            int accent = getContext().getColor(R.color.accent);
            int plain = getContext().getColor(R.color.icon2);
            boolean bend = shader != null && ss > 0.01f;
            for (int i = 0; i < ids.length; i++) {
                float cx = center(i);
                // without the shader, icons under the lens are simply magnified
                float m = bend ? 1f : 1f + 0.28f * ss * Math.max(0f, 1f - Math.abs(cx - x) / (44 * d));
                int size = (int) (24 * d * m);
                float iy = cy - 9 * d * m;
                Drawable ic = i == sel && i < filled.length ? filled[i] : icons[i];
                ic.setTint(i == sel ? accent : plain);
                ic.setBounds((int) (cx - size / 2f), (int) (iy - size / 2f), (int) (cx + size / 2f), (int) (iy + size / 2f));
                ic.draw(c);
                if (dots.contains(ids[i])) {
                    // a small dot on the icon (a newer build waits in Settings)
                    android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    p.setColor(getContext().getColor(R.color.bg));
                    c.drawCircle(cx + size * 0.42f, iy - size * 0.38f, 5.2f * d, p);
                    p.setColor(getContext().getColor(R.color.danger));
                    c.drawCircle(cx + size * 0.42f, iy - size * 0.38f, 3.8f * d, p);
                }
                text.setColor(i == sel ? accent : plain);
                text.setTextSize(10.5f * getResources().getDisplayMetrics().scaledDensity * m);
                c.drawText(labels[i], cx, cy + 17 * d * m, text);
            }
        }

        private float mix(float a, float b, float t) { return a + (b - a) * t; }

        private int argb(float alpha, int rgb) { return ((int) (Math.max(0, Math.min(1, alpha)) * 255) << 24) | (rgb & 0xFFFFFF); }
    }
}
