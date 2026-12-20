package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * While a torrent being watched makes the player wait (Sơn 20/12): a small pill in the top right corner,
 * under the player's top buttons, with a spinner and a few characters ("62%", "2,3 MB/s"). A tap opens it
 * to the whole line ("Đang tải đầu phim 3,2/8 MB · 2,1 MB/s · 78 nguồn") and a thin progress line; it
 * closes again by itself after 4 s. It goes when nothing waits.
 */
final class TorrentHint {

    private TorrentHint() { }

    private static final long OPEN_MS = 4000;

    static void attach(Activity a) {
        ViewGroup root = a.findViewById(android.R.id.content);
        if (root == null) return;
        LinearLayout pill = new LinearLayout(a);
        pill.setOrientation(LinearLayout.VERTICAL);
        int px = Ui.dp(a, 10), py = Ui.dp(a, 5);
        pill.setPadding(px, py, px, py);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x99000000);
        bg.setCornerRadius(Ui.dp(a, 14));
        pill.setBackground(bg);

        LinearLayout line = new LinearLayout(a);
        line.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar spin = new ProgressBar(a);
        spin.setIndeterminate(true);
        spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        line.addView(spin, new LinearLayout.LayoutParams(Ui.dp(a, 12), Ui.dp(a, 12)));
        TextView t = new TextView(a);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(11.5f);
        t.setTypeface(null, Typeface.BOLD);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(Ui.dp(a, 6), 0, 0, 0);
        line.addView(t);
        pill.addView(line);

        FrameLayout bar = new FrameLayout(a);
        View track = new View(a);
        GradientDrawable tr = new GradientDrawable();
        tr.setColor(0x40FFFFFF);
        track.setBackground(tr);
        bar.addView(track, new FrameLayout.LayoutParams(-1, -1));
        View fill = new View(a);
        GradientDrawable fd = new GradientDrawable();
        fd.setColor(a.getColor(R.color.accent));
        fill.setBackground(fd);
        bar.addView(fill, new FrameLayout.LayoutParams(0, -1));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, Ui.dp(a, 2));
        bl.topMargin = Ui.dp(a, 4);
        pill.addView(bar, bl);
        bar.setVisibility(View.GONE);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        lp.topMargin = Ui.dp(a, 64);           // under the player's top row of buttons
        lp.rightMargin = Ui.dp(a, 12);
        lp.leftMargin = Ui.dp(a, 48);
        pill.setVisibility(View.GONE);
        root.addView(pill, lp);

        final long[] openUntil = {0};
        final Object[][] last = {null};
        Runnable paint = () -> {
            Object[] w = last[0];
            if (w == null) return;
            boolean open = System.currentTimeMillis() < openUntil[0];
            t.setText(open ? (String) w[0] : (String) w[2]);
            int done = (Integer) w[1];
            bar.setVisibility(open && done >= 0 ? View.VISIBLE : View.GONE);
            if (open && done >= 0) bar.post(() -> {
                ViewGroup.LayoutParams fl = fill.getLayoutParams();
                fl.width = Math.max(Ui.dp(a, 2), bar.getWidth() * done / 1000);
                fill.setLayoutParams(fl);
            });
        };
        pill.setOnClickListener(v -> {
            boolean open = System.currentTimeMillis() < openUntil[0];
            openUntil[0] = open ? 0 : System.currentTimeMillis() + OPEN_MS;
            paint.run();
        });

        Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed()) return;
                Object[] w = TorrentStream.JOBS.isEmpty() ? null : TorrentStream.waitHint();
                last[0] = w;
                if (w == null) {
                    openUntil[0] = 0;
                    if (pill.getVisibility() == View.VISIBLE) pill.animate().alpha(0f).setDuration(200)
                            .withEndAction(() -> pill.setVisibility(View.GONE)).start();
                } else {
                    paint.run();
                    if (pill.getVisibility() != View.VISIBLE) {
                        pill.setAlpha(0f);
                        pill.setVisibility(View.VISIBLE);
                        pill.animate().alpha(1f).setDuration(200).start();
                    }
                    pill.bringToFront();
                }
                h.postDelayed(this, 500);
            }
        });
    }
}
