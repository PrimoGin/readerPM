package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/**
 * Giao diện Fragma for the PikPak sign-in (Night Login, Fragma UI, MIT): a night sky in the set's colour behind a
 * frosted card, a small "sky" picture with a glowing planet at the top of the card, rounded fields and a solid
 * sign-in button. The form and what it does stay exactly as before.
 */
final class FragmaLogin {

    private FragmaLogin() { }

    /** @param form the LinearLayout that holds the title, the fields and the button */
    static void style(Activity a, View root, LinearLayout form) {
        float d = Fragma.dp(a);
        boolean dark = Glass.dark(a);
        int accent = Fragma.accent(a);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientCenter(0.35f, 0.8f);
        glow.setGradientRadius(a.getResources().getDisplayMetrics().heightPixels * 0.75f);
        glow.setColors(new int[]{Fragma.alpha(accent, dark ? 0.42f : 0.22f), Fragma.alpha(accent, 0f)});
        root.setBackground(new LayerDrawable(new android.graphics.drawable.Drawable[]{
                new ColorDrawable(a.getColor(R.color.bg)), glow}));
        form.setBackground(Fragma.frost(a, 24));
        int p = Math.round(20 * d);
        form.setPadding(p, p, p, Math.round(24 * d));
        ViewGroup.LayoutParams lp = form.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            int m = Math.round(16 * d);
            ((ViewGroup.MarginLayoutParams) lp).setMargins(m, Math.round(24 * d), m, Math.round(24 * d));
            form.setLayoutParams(lp);
        }
        Sky sky = new Sky(a);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, Math.round(150 * d));
        sl.bottomMargin = Math.round(18 * d);
        form.addView(sky, 0, sl);
        for (int i = 0; i < form.getChildCount(); i++) fields(a, form.getChildAt(i));
    }

    /** Rounds the text boxes and the button inside {@code v}. */
    private static void fields(Activity a, View v) {
        float d = Fragma.dp(a);
        if (v instanceof com.google.android.material.textfield.TextInputLayout) {
            com.google.android.material.textfield.TextInputLayout t = (com.google.android.material.textfield.TextInputLayout) v;
            float r = 14 * d;
            t.setBoxCornerRadii(r, r, r, r);
            t.setBoxStrokeColor(Fragma.accent(a));
        } else if (v instanceof com.google.android.material.button.MaterialButton) {
            com.google.android.material.button.MaterialButton b = (com.google.android.material.button.MaterialButton) v;
            b.setCornerRadius(Math.round(16 * d));
            b.setBackgroundTintList(ColorStateList.valueOf(Fragma.accent(a)));
            b.setTextColor(Fragma.onAccent(a));
            b.setMinHeight(Math.round(52 * d));
            Fragma.press(b);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) fields(a, g.getChildAt(i));
        }
    }

    /** The "sky" picture: a night gradient in the set's colour, a planet with a glowing rim and a thin ring. */
    static final class Sky extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Sky(Context c) {
            super(c);
            setContentDescription("readerPM");
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = Fragma.dp(getContext()), w = getWidth(), h = getHeight();
            int accent = Fragma.accent(getContext());
            r.set(0, 0, w, h);
            p.setShader(new RadialGradient(w * 0.5f, h * 0.62f, Math.max(w, h) * 0.75f,
                    new int[]{0xFFCEEAFF, blend(0xFFA16AFF, accent, 0.55f), 0xFF130E44},
                    new float[]{0f, 0.38f, 0.8f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, 16 * d, 16 * d, p);
            c.save();
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(r, 16 * d, 16 * d, android.graphics.Path.Direction.CW);
            c.clipPath(clip);
            float pr = h * 0.42f, px = w * 0.3f, py = h * 0.78f;
            // glow around the planet
            p.setShader(new RadialGradient(px, py, pr * 1.6f, new int[]{0x99FFFFFF, 0x00FFFFFF},
                    new float[]{0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(px, py, pr * 1.6f, p);
            p.setShader(new RadialGradient(px - pr * 0.1f, py + pr * 1.1f, pr * 2f,
                    new int[]{0xFF06071A, 0xFF251767, blend(0xFFFFA9FC, accent, 0.4f)},
                    new float[]{0.53f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(px, py, pr, p);
            // the ring, tilted
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * d);
            p.setColor(0xFFFFFFFF);
            c.save();
            c.rotate(-28, px, py);
            c.drawArc(new RectF(px - pr * 1.84f, py - pr * 0.24f, px + pr * 1.84f, py + pr * 0.24f), 0, 180, false, p);
            c.restore();
            p.setStyle(Paint.Style.FILL);
            c.restore();
            // names over the picture
            p.setShader(null);
            p.setColor(0xFFFFFFFF);
            p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            p.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
            c.drawText("readerPM", 16 * d, 28 * d, p);
            p.setTypeface(Typeface.MONOSPACE);
            p.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
            p.setShader(new LinearGradient(0, 0, w, 0, 0xE6FFFFFF, 0xB3FFFFFF, Shader.TileMode.CLAMP));
            c.drawText("01  /  ĐĂNG NHẬP PIKPAK", 16 * d, h - 14 * d, p);
            p.setShader(null);
        }

        private static int blend(int a, int b, float t) {
            int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
        }
    }
}
