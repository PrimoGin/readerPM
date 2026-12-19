package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * "Đang chuẩn bị phụ đề": the glass card over a paused film while the AI subtitles get far enough ahead
 * (Sơn 20/12, minh hoạ minh-hoa-cho-phu-de.html). A spinner, a line of progress, a bar and "Xem luôn".
 */
final class WaitCard {
    private final ViewGroup parent;
    private LinearLayout card;
    private TextView title, sub;
    private ProgressBar bar;
    private Runnable skip;

    WaitCard(ViewGroup parent) { this.parent = parent; }

    private int dp(float v) { return Math.round(v * parent.getResources().getDisplayMetrics().density); }

    private void build() {
        Context c = parent.getContext();
        int accent = c.getColor(R.color.accent);
        card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xD8241E48);
        bg.setStroke(Math.max(1, dp(1)), 0x24FFFFFF);
        bg.setCornerRadius(dp(18));
        card.setBackground(bg);
        card.setElevation(dp(8));
        card.setClickable(true);   // taps on the card don't reach the player's controls
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar spin = new ProgressBar(c);
        spin.setIndeterminate(true);
        spin.setIndeterminateTintList(ColorStateList.valueOf(accent));
        row.addView(spin, new LinearLayout.LayoutParams(dp(24), dp(24)));
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, 0, 0);
        title = new TextView(c);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        sub = new TextView(c);
        sub.setTextColor(0xFFC9C0E3);
        sub.setTextSize(12.5f);
        texts.addView(title);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(row);
        bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x30FFFFFF));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(6));
        bl.setMargins(0, dp(12), 0, dp(10));
        card.addView(bar, bl);
        TextView go = new TextView(c);
        go.setText("Xem luôn");
        go.setTextColor(0xFFFFFFFF);
        go.setTextSize(14);
        go.setTypeface(null, Typeface.BOLD);
        go.setPadding(dp(16), dp(7), dp(16), dp(7));
        GradientDrawable gb = new GradientDrawable();
        gb.setColor(0x1FFFFFFF);
        gb.setCornerRadius(dp(20));
        go.setBackground(gb);
        go.setOnClickListener(v -> { if (skip != null) skip.run(); });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-2, -2);
        gl.gravity = Gravity.END;
        card.addView(go, gl);
        int w = Math.min(dp(420), Math.round(parent.getWidth() * 0.64f));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w > 0 ? w : dp(360), -2, Gravity.CENTER);
        parent.addView(card, lp);
    }

    /** Shows or updates the card; {@code progress} 0..1. */
    void show(String head, String line, float progress, Runnable onSkip) {
        if (card == null) build();
        skip = onSkip;
        title.setText(head);
        sub.setText(line);
        bar.setProgress(Math.round(Math.max(0, Math.min(1, progress)) * 1000));
        if (card.getVisibility() != View.VISIBLE || card.getAlpha() < 1) {
            card.animate().cancel();
            card.setVisibility(View.VISIBLE);
            card.setAlpha(0f);
            card.animate().alpha(1f).setDuration(180).start();
        }
    }

    void hide() {
        if (card == null || card.getVisibility() != View.VISIBLE) return;
        card.animate().cancel();
        card.animate().alpha(0f).setDuration(160).withEndAction(() -> card.setVisibility(View.GONE)).start();
    }

    /** Takes the card off the screen for good (the player is closing or the subtitles are off). */
    void remove() {
        if (card != null) parent.removeView(card);
        card = null;
    }
}
