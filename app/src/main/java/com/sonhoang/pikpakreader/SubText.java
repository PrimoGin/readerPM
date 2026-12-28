package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.text.TextPaint;
import android.view.Gravity;
import android.widget.TextView;

/**
 * The words of a subtitle in the style chosen in "Chỉnh phụ đề" ({@link SubLook}): colour, black outline, shadow,
 * box behind, letters. Android's own TextView has no outline, so it is drawn here under the letters.
 */
@SuppressLint("AppCompatCustomView")
final class SubText extends TextView {

    /** Outline and shadow as parts of the letters' size. */
    private float outline, shadow;
    private int shadowColor;

    SubText(Context c) {
        super(c);
        setGravity(Gravity.CENTER);
        style();
    }

    /** Takes the chosen style again (size and place come from {@link SubLook#place}). */
    void style() {
        Context c = getContext();
        int o = SubLook.outline(c), s = SubLook.shadow(c);
        outline = o == 0 ? 0 : o == 1 ? 0.10f : 0.18f;
        shadow = s == 0 ? 0 : s == 1 ? 0.05f : 0.09f;
        shadowColor = s == 1 ? 0xA0000000 : 0xFF000000;
        setTextColor(SubLook.color(c));
        setTypeface(SubLook.face(c), SubLook.bold(c) ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        setBackgroundColor(Math.round(255 * SubLook.box(c) / 100f) << 24);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Layout l = getLayout();
        TextPaint p = getPaint();
        float size = getTextSize();
        if (l != null && (outline > 0 || shadow > 0)) {
            int color = p.getColor();
            canvas.save();
            canvas.translate(getCompoundPaddingLeft(), getExtendedPaddingTop());
            if (shadow > 0) p.setShadowLayer(size * shadow, size * shadow, size * shadow, shadowColor);
            if (outline > 0) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeWidth(size * outline);
                p.setColor(0xFF000000);
            } else p.setColor(getCurrentTextColor());
            l.draw(canvas);
            p.clearShadowLayer();
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(0);
            p.setColor(color);
            canvas.restore();
        }
        super.onDraw(canvas);
    }
}
