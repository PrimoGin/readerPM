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
import android.widget.TextView;

/**
 * A small pill under the middle of the player while a torrent being watched makes it wait (Sơn 20/12):
 * "Đang tải đầu phim 3,2/8 MB · 2,1 MB/s · 78 nguồn", with a thin line of progress. It takes no room
 * when nothing waits, and goes by itself; it never covers the controls.
 */
final class TorrentHint {

    private TorrentHint() { }

    static void attach(Activity a) {
        ViewGroup root = a.findViewById(android.R.id.content);
        if (root == null) return;
        LinearLayout pill = new LinearLayout(a);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        int px = Ui.dp(a, 14), py = Ui.dp(a, 7);
        pill.setPadding(px, py, px, py);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xB3000000);
        bg.setCornerRadius(Ui.dp(a, 16));
        pill.setBackground(bg);
        TextView t = new TextView(a);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(12.5f);
        t.setTypeface(null, Typeface.BOLD);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        pill.addView(t);
        View track = new View(a);
        GradientDrawable tr = new GradientDrawable();
        tr.setColor(0x40FFFFFF);
        tr.setCornerRadius(Ui.dp(a, 1));
        track.setBackground(tr);
        FrameLayout bar = new FrameLayout(a);
        bar.addView(track, new FrameLayout.LayoutParams(-1, -1));
        View fill = new View(a);
        GradientDrawable fd = new GradientDrawable();
        fd.setColor(a.getColor(R.color.accent));
        fd.setCornerRadius(Ui.dp(a, 1));
        fill.setBackground(fd);
        bar.addView(fill, new FrameLayout.LayoutParams(0, -1));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, Ui.dp(a, 2));
        bl.topMargin = Ui.dp(a, 5);
        pill.addView(bar, bl);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        lp.leftMargin = lp.rightMargin = Ui.dp(a, 24);
        pill.setTranslationY(Ui.dp(a, 64));     // just under the play button / spinner
        pill.setVisibility(View.GONE);
        pill.setClickable(false);
        pill.setFocusable(false);
        root.addView(pill, lp);

        Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed()) return;
                Object[] w = TorrentStream.JOBS.isEmpty() ? null : TorrentStream.waitHint();
                if (w == null) {
                    if (pill.getVisibility() == View.VISIBLE) pill.animate().alpha(0f).setDuration(200)
                            .withEndAction(() -> pill.setVisibility(View.GONE)).start();
                } else {
                    t.setText((String) w[0]);
                    int done = (Integer) w[1];
                    bar.setVisibility(done < 0 ? View.GONE : View.VISIBLE);
                    if (done >= 0) {
                        bar.post(() -> {
                            ViewGroup.LayoutParams fl = fill.getLayoutParams();
                            fl.width = Math.max(Ui.dp(a, 2), bar.getWidth() * done / 1000);
                            fill.setLayoutParams(fl);
                        });
                    }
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
