package com.sonhoang.pikpakreader;

// Lucian UX/UI Prompt #026 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#026
// Ported to an Android view: one box per digit over a hidden input; the digits pop in, the current box
// blinks a caret, a full code submits itself, a wrong one shakes red and clears, a right one turns green.

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class OtpView extends FrameLayout {

    public interface OnFull { void code(String code); }

    private final int n;
    private final EditText input;
    private final LinearLayout row;
    private final List<TextView> cells = new ArrayList<>();
    private final int accent;
    /** Giao diện Fragma, sign-in part: the Fusion OTP look. */
    private final boolean fusion;
    private OnFull onFull;
    private String prev = "";
    private boolean blinkOn = true;
    private final Runnable blink = new Runnable() {
        @Override public void run() {
            blinkOn = !blinkOn;
            paint();
            postDelayed(this, 500);
        }
    };

    public OtpView(Context c, int digits, int accent) {
        super(c);
        this.n = digits;
        this.accent = accent;
        this.fusion = Fragma.part(c, Fragma.LOGIN);
        float d = getResources().getDisplayMetrics().density;
        row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        for (int i = 0; i < n; i++) {
            TextView t = new TextView(c);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(24);
            t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            t.setTextColor(0xFFFFFFFF);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (46 * d), (int) (58 * d));
            lp.setMargins((int) (4 * d), 0, (int) (4 * d), 0);
            row.addView(t, lp);
            cells.add(t);
        }
        addView(row, new LayoutParams(-1, -2, Gravity.CENTER));
        input = new EditText(c);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(n)});
        input.setCursorVisible(false);
        input.setTextColor(0x00000000);
        input.setBackground(null);
        input.setAlpha(0.01f);
        if (android.os.Build.VERSION.SDK_INT >= 26) input.setAutofillHints("smsOTPCode");
        addView(input, new LayoutParams(-1, -1));
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int x) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int x) { }
            @Override public void afterTextChanged(Editable s) {
                String v = s.toString().replaceAll("\\D", "");
                if (!v.equals(s.toString())) { s.replace(0, s.length(), v); return; }
                setState(0);
                paint();
                if (v.length() == n && onFull != null) wave(() -> onFull.code(v));
            }
        });
        input.setOnFocusChangeListener((v, f) -> paint());
        setOnClickListener(v -> focus());
        paint();
    }

    public void setOnFull(OnFull f) { onFull = f; }

    public void focus() {
        input.requestFocus();
        ((InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(input, 0);
    }

    private int st;   // 0 normal, 1 ok, 2 bad

    private void setState(int s) { st = s; paint(); }

    /** The code was right: every box turns green, one after another. */
    public void ok() {
        setState(1);
        for (int i = 0; i < n; i++) {
            View c = cells.get(i);
            c.animate().scaleX(1.06f).scaleY(1.06f).setStartDelay(i * 50L).setDuration(160)
                    .withEndAction(() -> c.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(Fx.pop()).start()).start();
        }
    }

    /** The code was wrong: shake, red, then clear and type again. */
    public void bad() {
        setState(2);
        Fx.shake(row);
        postDelayed(() -> { input.setText(""); setState(0); focus(); }, Fx.reduced(getContext()) ? 600 : 900);
    }

    private void wave(Runnable then) {
        if (Fx.reduced(getContext())) { then.run(); return; }
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < n; i++) {
            View c = cells.get(i);
            c.animate().translationY(-8 * d).setStartDelay(i * 60L).setDuration(200).setInterpolator(Fx.ease())
                    .withEndAction(() -> c.animate().translationY(0).setStartDelay(0).setDuration(300).start()).start();
        }
        postDelayed(then, 640);
    }

    private void paint() {
        String v = input.getText().toString();
        boolean focused = input.hasFocus();
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < n; i++) {
            TextView t = cells.get(i);
            String ch = i < v.length() ? String.valueOf(v.charAt(i)) : "";
            boolean cur = focused && i == Math.min(v.length(), n - 1) && st == 0;
            if (!ch.equals(i < prev.length() ? String.valueOf(prev.charAt(i)) : "") && !ch.isEmpty() && !Fx.reduced(getContext())) {
                t.setTranslationY(20 * d);
                t.setAlpha(0f);
                t.animate().translationY(0).alpha(1f).setDuration(400).setInterpolator(Fx.spring()).start();
            }
            t.setText(ch.isEmpty() && cur && blinkOn ? "│" : ch);
            t.setTextColor(st == 1 ? 0xFF2EBD6B : st == 2 ? getContext().getColor(R.color.danger) : ch.isEmpty() ? accent : getContext().getColor(R.color.text));
            int stroke = st == 1 ? 0xFF2EBD6B : st == 2 ? getContext().getColor(R.color.danger) : cur ? accent : getContext().getColor(R.color.stroke);
            if (fusion) {
                // Giao diện Fragma (Fusion OTP): glassy cells, a glow around the filled ones
                GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                        Fragma.alpha(0xFFFFFF, 0.14f), Fragma.alpha(accent, 0.05f), Fragma.alpha(accent, 0.15f)});
                g.setCornerRadius(16 * d);
                boolean filled = !ch.isEmpty();
                g.setStroke((int) ((cur || st != 0 || filled ? 2f : 1f) * d),
                        st != 0 || cur ? stroke : filled ? Fragma.alpha(accent, 0.85f) : Fragma.alpha(0xFFFFFF, 0.33f));
                t.setBackground(g);
                t.setShadowLayer(filled && st == 0 ? 10 * d : 0, 0, 0, accent);
            } else {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(14 * d);
                g.setColor(st == 1 ? 0x242EBD6B : getContext().getColor(R.color.surface));
                g.setStroke((int) ((cur || st != 0 ? 2f : 1.5f) * d), stroke);
                t.setBackground(g);
            }
        }
        prev = v;
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(blink); }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(blink); }
}
