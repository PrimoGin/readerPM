package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

/**
 * Frosted glass: shows what lies behind it on the screen, small and blurred, under a light tint, a
 * hairline and a top highlight. It copies the screen's content view into a small bitmap before each
 * frame (glass views hide themselves during the copy), blurs it and draws it scaled up. Content
 * that cannot be copied (the web page, a video surface) just shows the tint.
 */
public class GlassView extends FrameLayout {

    static int capturing;
    private static final int SCALE = 8;

    private View source;
    private Bitmap bmp;
    private Canvas bc;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF r = new RectF();
    private final int[] me = new int[2], src = new int[2];
    private float[] radii = new float[8];
    private boolean live = true, hooked;
    private int[] px = new int[0];
    private int extraTint;
    private int lastHash;
    private boolean blurred;
    private final ViewTreeObserver.OnPreDrawListener pre = () -> { capture(); return true; };
    private final Rect seen = new Rect();
    private long lastCapture;
    private boolean lateCapture;
    private final Runnable late = () -> { lateCapture = false; capture(); };

    public GlassView(Context c) {
        super(c);
        setWillNotDraw(false);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(getResources().getDisplayMetrics().density);
    }

    /** Corner radius in px for all corners. */
    public GlassView corners(float px) { java.util.Arrays.fill(radii, px); invalidate(); return this; }

    /** Corner radii in px: top-left, top-right, bottom-right, bottom-left. */
    public GlassView corners(float tl, float tr, float br, float bl) {
        radii = new float[]{tl, tl, tr, tr, br, br, bl, bl};
        invalidate();
        return this;
    }

    /** What to show through the glass (default: the activity's content). */
    public GlassView source(View v) { source = v; return this; }

    /** Extra colour laid over the tint (e.g. the accent for a button). */
    public GlassView tint(int argb) { extraTint = argb; invalidate(); return this; }

    /** Turns copying off (static frosted surface): for glass over a web page or a video. */
    public GlassView still() { live = false; return this; }

    private View sourceView() {
        if (source != null) return source;
        Context c = getContext();
        while (c instanceof ContextWrapper && !(c instanceof Activity)) c = ((ContextWrapper) c).getBaseContext();
        return c instanceof Activity ? ((Activity) c).findViewById(android.R.id.content) : null;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!live || !Glass.enabled(getContext())) return;
        View s = sourceView();
        if (s == null) return;
        s.getViewTreeObserver().addOnPreDrawListener(pre);
        hooked = true;
        // in a dialog or pop-up (another window) the screen behind rarely changes: copy it once laid out
        if (s.getRootView() != getRootView()) post(this::capture);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (hooked && ow > 0) post(this::capture);      // a menu that turned to a longer or shorter page
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(late);
        lateCapture = false;
        if (hooked) {
            View s = sourceView();
            if (s != null) s.getViewTreeObserver().removeOnPreDrawListener(pre);
            hooked = false;
        }
    }

    private void capture() {
        if (capturing > 0 || getWidth() == 0 || getHeight() == 0 || !isShown()) return;
        if (!getGlobalVisibleRect(seen)) return;   // slid away (bar hidden while scrolling)
        View s = sourceView();
        if (s == null || s.getWidth() == 0) return;
        // a web page redraws every frame while it scrolls and copying it is costly: copy it at most
        // about 8 times a second, and once more after it settles
        long gap = getContext() instanceof WebBrowserActivity ? 120 : 0;
        long now = android.os.SystemClock.uptimeMillis();
        if (gap > 0 && now - lastCapture < gap) {
            if (!lateCapture) { lateCapture = true; postDelayed(late, gap - (now - lastCapture)); }
            return;
        }
        lastCapture = now;
        int w = Math.max(1, getWidth() / SCALE), h = Math.max(1, getHeight() / SCALE);
        if (bmp == null || bmp.getWidth() != w || bmp.getHeight() != h) {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            bc = new Canvas(bmp);
            px = new int[w * h];
        }
        getLocationOnScreen(me);
        s.getLocationOnScreen(src);
        bmp.eraseColor(getContext().getColor(R.color.bg));
        bc.save();
        bc.scale(1f / SCALE, 1f / SCALE);
        bc.translate(src[0] - me[0], src[1] - me[1]);
        capturing++;
        try {
            s.draw(bc);
        } catch (Throwable ignored) {
            // some views refuse a software canvas; the glass then just shows the tint
        } finally {
            capturing--;
        }
        bc.restore();
        // only redraw when what is behind changed: redrawing would ask for another frame, forever
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        int hash = java.util.Arrays.hashCode(px);
        if (hash == lastHash && blurred) return;
        lastHash = hash;
        blur(bmp, px, 5);
        blurred = true;
        invalidate();
    }

    @Override
    public void draw(Canvas c) {
        if (capturing > 0) return;   // do not show up inside our own (or another glass's) copy
        super.draw(c);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
        r.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(r, radii, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        if (bmp != null && live && Glass.enabled(getContext())) c.drawBitmap(bmp, null, r, bitmapPaint);
        else c.drawColor(getContext().getColor(R.color.bg));
        tint.setColor(Glass.tint(getContext()));
        c.drawRect(r, tint);
        if (extraTint != 0) {
            tint.setColor(extraTint);
            c.drawRect(r, tint);
        }
        // light from above
        shine.setShader(new LinearGradient(0, 0, 0, Math.min(h, 40 * d), Glass.shine(getContext()), 0, Shader.TileMode.CLAMP));
        c.drawRect(r, shine);
        c.restore();
        line.setColor(Glass.line(getContext()));
        r.inset(line.getStrokeWidth() / 2, line.getStrokeWidth() / 2);
        clip.reset();
        clip.addRoundRect(r, radii, Path.Direction.CW);
        c.drawPath(clip, line);
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        c.save();
        c.clipPath(clip);
        super.dispatchDraw(c);
        c.restore();
    }

    /** Fast three-pass box blur of a small bitmap, in place. */
    static void blur(Bitmap b, int[] p, int radius) {
        int w = b.getWidth(), h = b.getHeight();
        if (w < 3 || h < 3) return;
        int[] tmp = new int[p.length];
        for (int pass = 0; pass < 3; pass++) {
            boxH(p, tmp, w, h, radius);
            boxV(tmp, p, w, h, radius);
        }
        b.setPixels(p, 0, w, 0, 0, w, h);
    }

    private static void boxH(int[] in, int[] out, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w, a = 0, rr = 0, g = 0, bb = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[row + Math.min(w - 1, Math.max(0, i))];
                a += c >>> 24; rr += (c >> 16) & 255; g += (c >> 8) & 255; bb += c & 255;
            }
            for (int x = 0; x < w; x++) {
                out[row + x] = ((a / div) << 24) | ((rr / div) << 16) | ((g / div) << 8) | (bb / div);
                int add = in[row + Math.min(w - 1, x + r + 1)], sub = in[row + Math.max(0, x - r)];
                a += (add >>> 24) - (sub >>> 24);
                rr += ((add >> 16) & 255) - ((sub >> 16) & 255);
                g += ((add >> 8) & 255) - ((sub >> 8) & 255);
                bb += (add & 255) - (sub & 255);
            }
        }
    }

    private static void boxV(int[] in, int[] out, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int x = 0; x < w; x++) {
            int a = 0, rr = 0, g = 0, bb = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[Math.min(h - 1, Math.max(0, i)) * w + x];
                a += c >>> 24; rr += (c >> 16) & 255; g += (c >> 8) & 255; bb += c & 255;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = ((a / div) << 24) | ((rr / div) << 16) | ((g / div) << 8) | (bb / div);
                int add = in[Math.min(h - 1, y + r + 1) * w + x], sub = in[Math.max(0, y - r) * w + x];
                a += (add >>> 24) - (sub >>> 24);
                rr += ((add >> 16) & 255) - ((sub >> 16) & 255);
                g += ((add >> 8) & 255) - ((sub >> 8) & 255);
                bb += (add & 255) - (sub & 255);
            }
        }
    }

    /** Unused helper kept for clarity of the clip region in subclasses. */
    protected Rect bounds() { return new Rect(0, 0, getWidth(), getHeight()); }
}
