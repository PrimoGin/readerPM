package com.sonhoang.pikpakreader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.TextView;

/** "A–B": plays one stretch of the film again and again (Sơn 30/12/2026, as on the iPhone). One button, three taps. */
final class AbLoop {

    interface Host {
        /** Where the film is, in ms (-1: not open). */
        long at();
        void seek(long ms);
        /** A short word on the screen. */
        void say(String text);
    }

    static final long LEAST = 1000;

    private final Host host;
    final TextView button;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long a = -1, b = -1, jumped;

    AbLoop(Context c, Host host) {
        this.host = host;
        float d = c.getResources().getDisplayMetrics().density;
        button = new TextView(c);
        button.setTextColor(0xFFFFFFFF);
        button.setTextSize(13);
        button.setTypeface(null, android.graphics.Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(Math.round(44 * d));
        button.setMinHeight(Math.round(40 * d));
        button.setPadding(Math.round(10 * d), 0, Math.round(10 * d), 0);
        button.setBackgroundResource(R.drawable.bg_badge_dark);
        button.setContentDescription("Lặp một đoạn phim");
        button.setOnClickListener(v -> tap());
        paint();
    }

    void tap() {
        long now = host.at();
        if (now < 0) return;
        if (a < 0) {
            a = now;
            host.say("Đầu đoạn " + MovieActivity.time(a) + " · tới cuối đoạn thì bấm lần nữa");
        } else if (b < 0) {
            if (now - a < LEAST) {          // gone back, or tapped twice: the start is here instead
                a = now;
                host.say("Đầu đoạn " + MovieActivity.time(a));
            } else {
                b = now;
                host.say("Lặp " + MovieActivity.time(a) + " – " + MovieActivity.time(b) + " · bấm lần nữa để thôi");
                main.removeCallbacks(tick);
                jump();
                main.postDelayed(tick, 100);
            }
        } else {
            clear();
            host.say("Thôi lặp");
        }
        paint();
    }

    /** Another film, or the player closed. */
    void clear() {
        a = b = -1;
        main.removeCallbacks(tick);
        paint();
    }

    boolean on() { return b >= 0; }

    /** The stretch, to put back after the film was opened again ({@link #back}). */
    long[] keep() { return new long[]{a, b}; }

    void back(long[] ab) {
        a = ab[0];
        b = ab[1];
        jumped = SystemClock.elapsedRealtime();
        main.removeCallbacks(tick);
        main.postDelayed(tick, 100);
        paint();
    }

    /** The end of the film came before the end of the stretch: back to its start. */
    boolean ended() {
        if (!on()) return false;
        jump();
        return true;
    }

    private void jump() {
        jumped = SystemClock.elapsedRealtime();
        host.seek(a);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!on()) return;
            // the player tells the old place for a moment after a jump
            if (SystemClock.elapsedRealtime() - jumped > 700 && host.at() >= b) jump();
            main.postDelayed(this, 100);
        }
    };

    private void paint() {
        button.setText(b >= 0 ? MovieActivity.time(a) + " ⇄ " + MovieActivity.time(b) : a >= 0 ? "A " + MovieActivity.time(a) + " – ?" : "A–B");
        button.setAlpha(a >= 0 ? 1f : 0.85f);
        button.setTextColor(a >= 0 ? 0xFFFFD54A : 0xFFFFFFFF);
    }
}
