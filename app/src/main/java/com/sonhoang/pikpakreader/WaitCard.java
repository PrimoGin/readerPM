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
        // a small pill near the top, not a card over the picture (Sơn 20/12: "khung chuẩn bị phụ đề hơi to")
        Context c = parent.getContext();
        int accent = c.getColor(R.color.accent);
        card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xB3151228);
        bg.setStroke(Math.max(1, dp(1)), 0x1FFFFFFF);
        bg.setCornerRadius(dp(18));
        card.setBackground(bg);
        card.setClipToOutline(true);
        card.setClickable(true);   // taps on the pill don't reach the player's controls
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(6), dp(6), dp(5));
        ProgressBar spin = new ProgressBar(c);
        spin.setIndeterminate(true);
        spin.setIndeterminateTintList(ColorStateList.valueOf(accent));
        row.addView(spin, new LinearLayout.LayoutParams(dp(15), dp(15)));
        title = new TextView(c);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(13);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(dp(8), 0, 0, 0);
        title.setSingleLine(true);
        row.addView(title);
        sub = new TextView(c);
        sub.setTextColor(0xFFC9C0E3);
        sub.setTextSize(12.5f);
        sub.setPadding(dp(6), 0, dp(4), 0);
        sub.setSingleLine(true);
        row.addView(sub);
        TextView go = new TextView(c);
        go.setText("Xem luôn");
        go.setTextColor(accent);
        go.setTextSize(13);
        go.setTypeface(null, Typeface.BOLD);
        go.setPadding(dp(10), dp(5), dp(10), dp(5));
        go.setOnClickListener(v -> { if (skip != null) skip.run(); });
        row.addView(go);
        card.addView(row);
        bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x22FFFFFF));
        card.addView(bar, new LinearLayout.LayoutParams(-1, dp(2)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(64);   // under the player's top bar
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
