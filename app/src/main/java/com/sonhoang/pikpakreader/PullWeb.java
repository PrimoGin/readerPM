package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.MotionEvent;
import android.webkit.WebView;

/**
 * A page that can be pulled down to load it again. Only a pull the page itself has no use for counts: WebView says so by
 * scrolling past its top ({@link #onOverScrolled}). A list, a map or a player inside the page keeps its own drags.
 */
class PullWeb extends WebView {

    private boolean touching, past;

    PullWeb(Context c) { super(c); }

    /** What the pull asks: is there still something above? Before the finger is down: is the page away from its top? */
    boolean above() { return touching ? !past : getScrollY() > 0; }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: touching = true; past = false; break;
            case MotionEvent.ACTION_POINTER_DOWN: past = false; break;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: touching = false; break;
            default: break;
        }
        if (e.getPointerCount() > 1) past = false;
        return super.onTouchEvent(e);
    }

    @Override protected void onOverScrolled(int x, int y, boolean clampedX, boolean clampedY) {
        super.onOverScrolled(x, y, clampedX, clampedY);
        if (touching && clampedY && y <= 0 && getScrollY() <= 0) past = true;
    }
}
