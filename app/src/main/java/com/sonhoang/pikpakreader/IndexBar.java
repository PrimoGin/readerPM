package com.sonhoang.pikpakreader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Column of first letters on the right edge; slide a finger along it to jump through a long folder. */
public class IndexBar extends View {

    public interface Listener {
        /** @param letter the letter under the finger, or null when the finger lifts */
        void onLetter(String letter, float y);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint on = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<String> letters = new ArrayList<>();
    private Listener listener;
    private int current = -1;

    public IndexBar(Context c, AttributeSet a) {
        super(c, a);
        float d = c.getResources().getDisplayMetrics().scaledDensity;
        paint.setColor(c.getColor(R.color.text2));
        paint.setTextSize(11 * d);
        paint.setTextAlign(Paint.Align.CENTER);
        on.set(paint);
        on.setColor(c.getColor(R.color.accent));
        on.setFakeBoldText(true);
    }

    public void setLetters(List<String> l) {
        letters.clear();
        letters.addAll(l);
        current = -1;
        invalidate();
    }

    public void setListener(Listener l) { listener = l; }

    private float slot() {
        int h = getHeight() - getPaddingTop() - getPaddingBottom();
        return letters.isEmpty() ? 0 : Math.min((float) h / letters.size(), paint.getTextSize() * 1.9f);
    }

    private float top() {
        int h = getHeight() - getPaddingTop() - getPaddingBottom();
        return getPaddingTop() + (h - slot() * letters.size()) / 2f;
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = slot(), t = top(), x = getWidth() / 2f;
        for (int i = 0; i < letters.size(); i++) {
            float y = t + s * i + s / 2f - (paint.descent() + paint.ascent()) / 2f;
            c.drawText(letters.get(i), x, y, i == current ? on : paint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (letters.isEmpty()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE: {
                getParent().requestDisallowInterceptTouchEvent(true);
                int i = (int) ((e.getY() - top()) / Math.max(1, slot()));
                i = Math.max(0, Math.min(letters.size() - 1, i));
                if (i != current) {
                    current = i;
                    invalidate();
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    if (listener != null) listener.onLetter(letters.get(i), top() + slot() * i);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                current = -1;
                invalidate();
                if (listener != null) listener.onLetter(null, 0);
                return true;
        }
        return super.onTouchEvent(e);
    }

    /** Letter a name is filed under: A–Z, or # for digits and everything else. */
    public static String sectionOf(String name) {
        if (name == null || name.isEmpty()) return "#";
        char ch = Character.toUpperCase(name.charAt(0));
        String n = java.text.Normalizer.normalize(String.valueOf(ch), java.text.Normalizer.Form.NFD);
        ch = n.isEmpty() ? ch : n.charAt(0);
        if (ch == 'Đ') ch = 'D';
        return ch >= 'A' && ch <= 'Z' ? String.valueOf(ch) : "#";
    }
}
