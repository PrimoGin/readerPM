package com.sonhoang.pikpakreader;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.provider.Settings;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * Motion shared by the screens: the curves and timings of the Lucian UX/UI elements the app's
 * widgets are ported from (MIT License (c) 2026 Seokwoooo, https://lucianlabs.dev/uxui-prompt/).
 */
public final class Fx {
    /** Blurs (or, before Android 12, darkens) a picture for privacy; off again with on=false. */
    static void privacy(android.widget.ImageView v, boolean on) {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            float r = v.getResources().getDisplayMetrics().density * 16;
            v.setRenderEffect(on ? android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP) : null);
        } else {
            v.setColorFilter(on ? 0xE6202028 : 0, android.graphics.PorterDuff.Mode.SRC_ATOP);
            if (!on) v.clearColorFilter();
        }
    }


    private Fx() { }

    /** #022: a ring of little dots bursting out of a button (the heart). */
    public static void burst(View from) {
        if (reduced(from.getContext()) || !(from.getRootView() instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup root = (android.view.ViewGroup) from.getRootView();
        int[] p = new int[2], q = new int[2];
        from.getLocationInWindow(p);
        root.getLocationInWindow(q);
        float cx = p[0] - q[0] + from.getWidth() / 2f, cy = p[1] - q[1] + from.getHeight() / 2f;
        float d = from.getResources().getDisplayMetrics().density;
        int[] colors = {from.getContext().getColor(R.color.accent), 0xFFFFB54D, from.getContext().getColor(R.color.accent2)};
        android.graphics.drawable.GradientDrawable[] dots = new android.graphics.drawable.GradientDrawable[10];
        for (int i = 0; i < dots.length; i++) {
            dots[i] = new android.graphics.drawable.GradientDrawable();
            dots[i].setShape(android.graphics.drawable.GradientDrawable.OVAL);
            dots[i].setColor(colors[i % 3]);
            root.getOverlay().add(dots[i]);
        }
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setDuration(600);
        a.setInterpolator(ease());
        a.addUpdateListener(v -> {
            float t = (float) v.getAnimatedValue(), r = (from.getWidth() / 2f + 4 * d) + 26 * d * t, s = 4 * d * (1 - 0.7f * t);
            for (int i = 0; i < dots.length; i++) {
                double ang = Math.PI * 2 * i / dots.length;
                float x = cx + (float) Math.cos(ang) * r, y = cy + (float) Math.sin(ang) * r;
                dots[i].setBounds((int) (x - s), (int) (y - s), (int) (x + s), (int) (y + s));
                dots[i].setAlpha((int) (255 * (1 - t)));
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                for (android.graphics.drawable.Drawable x : dots) root.getOverlay().remove(x);
            }
        });
        a.start();
    }

    /** --ux-ease: cubic-bezier(.2,.8,.2,1) */
    public static Interpolator ease() { return new PathInterpolator(.2f, .8f, .2f, 1f); }

    /** --ux-spring: cubic-bezier(.34,1.45,.64,1) — settles with a small overshoot */
    public static Interpolator spring() { return new PathInterpolator(.34f, 1.45f, .64f, 1f); }

    /** a livelier spring, cubic-bezier(.34,1.7,.5,1), used for pops and icons */
    public static Interpolator pop() { return new PathInterpolator(.34f, 1.7f, .5f, 1f); }

    /** cubic-bezier(.65,0,.35,1): the button shrinking into a circle */
    public static Interpolator inOut() { return new PathInterpolator(.65f, 0f, .35f, 1f); }

    /** True when the user turned animations off in Android settings (prefers-reduced-motion). */
    public static boolean reduced(Context c) {
        try {
            return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception e) {
            return false;
        }
    }

    /** #403 / #026: the field shakes when what was typed is wrong. */
    public static void shake(View v) {
        if (reduced(v.getContext())) return;
        float d = v.getResources().getDisplayMetrics().density;
        ObjectAnimator a = ObjectAnimator.ofFloat(v, View.TRANSLATION_X, 0, -7 * d, 6 * d, -4 * d, 2 * d, 0);
        a.setDuration(450);
        a.start();
    }

    /** #438: a short scale pop (1 → 1.12 → 1). */
    public static void popScale(View v) {
        if (reduced(v.getContext())) return;
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(v,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.12f, 1f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.12f, 1f));
        a.setDuration(500);
        a.setInterpolator(pop());
        a.start();
    }

    /** #251: items rise and fade in, one after another (only the first screenful). */
    public static void reveal(View v, int index) {
        if (reduced(v.getContext()) || index > 14) return;
        float d = v.getResources().getDisplayMetrics().density;
        v.setAlpha(0f);
        v.setTranslationY(26 * d);
        v.setScaleX(.97f);
        v.setScaleY(.97f);
        v.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f)
                .setStartDelay((index % 2) * 90L + (index / 2) * 40L)
                .setDuration(600).setInterpolator(ease()).start();
    }

    /**
     * #251 for lists: rows rise and fade in one after another, run by the list itself (a layout
     * animation), so RecyclerView never sees a half-animated row.
     */
    public static void revealList(androidx.recyclerview.widget.RecyclerView rv) {
        if (reduced(rv.getContext())) return;
        float d = rv.getResources().getDisplayMetrics().density;
        android.view.animation.AnimationSet set = new android.view.animation.AnimationSet(true);
        android.view.animation.AlphaAnimation fade = new android.view.animation.AlphaAnimation(0f, 1f);
        fade.setDuration(500);
        android.view.animation.TranslateAnimation rise = new android.view.animation.TranslateAnimation(0, 0, 26 * d, 0);
        rise.setDuration(600);
        set.addAnimation(fade);
        set.addAnimation(rise);
        set.setInterpolator(ease());
        android.view.animation.LayoutAnimationController c = new android.view.animation.LayoutAnimationController(set, 0.08f);
        rv.setLayoutAnimation(c);
        rv.scheduleLayoutAnimation();
    }

    /** A press that sinks a little and springs back. */
    public static void press(View v) {
        v.setOnTouchListener((x, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    x.animate().scaleX(.94f).scaleY(.94f).setDuration(100).setInterpolator(ease()).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    x.animate().scaleX(1f).scaleY(1f).setDuration(450).setInterpolator(pop()).start();
                    break;
            }
            return false;
        });
    }

    public static ValueAnimator anim(float from, float to, long ms, Interpolator i, ValueAnimator.AnimatorUpdateListener l) {
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(ms);
        a.setInterpolator(i);
        a.addUpdateListener(l);
        a.start();
        return a;
    }

    /**
     * #403: an outlined field whose label floats up on focus, with an eye button for passwords.
     * The EditText is {@code field.getEditText()}.
     */
    public static com.google.android.material.textfield.TextInputLayout field(android.app.Activity a,
            android.widget.LinearLayout parent, String label, int inputType) {
        float d = a.getResources().getDisplayMetrics().density;
        com.google.android.material.textfield.TextInputLayout til = new com.google.android.material.textfield.TextInputLayout(a);
        til.setBoxBackgroundMode(com.google.android.material.textfield.TextInputLayout.BOX_BACKGROUND_OUTLINE);
        til.setBoxCornerRadii(12 * d, 12 * d, 12 * d, 12 * d);
        til.setBoxBackgroundColor(a.getColor(R.color.surface));
        int accent = a.getColor(R.color.accent);
        til.setBoxStrokeColorStateList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}}, new int[]{accent, a.getColor(R.color.stroke)}));
        til.setHintTextColor(android.content.res.ColorStateList.valueOf(accent));
        til.setDefaultHintTextColor(android.content.res.ColorStateList.valueOf(a.getColor(R.color.text2)));
        til.setHint(label);
        com.google.android.material.textfield.TextInputEditText e = new com.google.android.material.textfield.TextInputEditText(til.getContext());
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setTextColor(a.getColor(R.color.text));
        e.setTextSize(15);
        til.addView(e, new android.widget.LinearLayout.LayoutParams(-1, -2));
        boolean pw = (inputType & android.text.InputType.TYPE_MASK_VARIATION) == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                || (inputType & android.text.InputType.TYPE_MASK_VARIATION) == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        if (pw) {
            til.setEndIconMode(com.google.android.material.textfield.TextInputLayout.END_ICON_PASSWORD_TOGGLE);
            til.setEndIconTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.text2)));
        }
        e.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(android.text.Editable s) { if (til.getError() != null) til.setError(null); }
        });
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, (int) (10 * d));
        if (parent != null) parent.addView(til, lp);
        return til;
    }

    /** #403: a red message under the field, and the field shakes. */
    public static void fieldError(com.google.android.material.textfield.TextInputLayout f, String msg) {
        f.setError(msg);
        shake(f);
    }

    public static String text(com.google.android.material.textfield.TextInputLayout f) {
        return f.getEditText() == null ? "" : f.getEditText().getText().toString();
    }
}
