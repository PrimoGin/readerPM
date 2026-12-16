package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Long press on a poster: a large preview card with the main actions; tap outside to close. */
final class Preview {

    private Preview() { }

    static void show(Activity a, Library.Entry e, MovieMeta m, Runnable play, Runnable details, Runnable more) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);

        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        int screenH = a.getResources().getDisplayMetrics().heightPixels;
        int w = Math.min(screenW - Ui.dp(a, 56), Ui.dp(a, 340));
        boolean poster = m != null && !m.cover.isEmpty();
        int imgH = Math.min(poster ? Math.round(w * 1.42f) : Math.round(w * 0.5625f), (int) (screenH * 0.55));

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(a.getColor(R.color.surface));
        bg.setCornerRadius(Ui.dp(a, 16));
        card.setBackground(bg);
        card.setClipToOutline(true);

        FrameLayout imgBox = new FrameLayout(a);
        imgBox.setBackgroundColor(a.getColor(R.color.surface2));
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        imgBox.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        PikPakApi.PFile f = e.videos.get(0);
        float p = Prefs.progress(a, f.id);
        if (p > 0) {
            View track = new View(a);
            track.setBackgroundColor(0x66000000);
            imgBox.addView(track, new FrameLayout.LayoutParams(-1, Ui.dp(a, 3), Gravity.BOTTOM));
            View bar = new View(a);
            bar.setBackgroundColor(a.getColor(R.color.accent));
            imgBox.addView(bar, new FrameLayout.LayoutParams(Math.round(w * p), Ui.dp(a, 3), Gravity.BOTTOM | Gravity.START));
        }
        card.addView(imgBox, new LinearLayout.LayoutParams(-1, imgH));
        if (poster) ImageLoader.load(iv, m.cover, ImageLoader.POSTER, 900);
        else ImageLoader.load(iv, e.thumbnail(), ImageLoader.FULL, 800);

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 14));
        TextView title = Ui.text(a, e.name(), 16, a.getColor(R.color.text));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(title);
        if (m != null && !m.displayTitle().isEmpty()) {
            TextView t2 = Ui.text(a, m.displayTitle(), 13, a.getColor(R.color.text));
            t2.setMaxLines(2);
            t2.setEllipsize(TextUtils.TruncateAt.END);
            t2.setPadding(0, Ui.dp(a, 2), 0, 0);
            body.addView(t2);
        }
        StringBuilder info = new StringBuilder();
        if (m != null && m.releaseDate.length() >= 4) info.append(m.releaseDate, 0, 4).append(" · ");
        if (m != null && m.runtimeMin > 0) info.append(m.runtimeMin / 60 > 0 ? m.runtimeMin / 60 + " giờ " : "")
                .append(m.runtimeMin % 60).append(" phút · ");
        info.append(App.humanSize(e.totalSize()));
        if (e.videos.size() > 1) info.append(" · ").append(e.videos.size()).append(" bản");
        if (Prefs.isWatched(a, e.key)) info.append(" · đã xem");
        else if (p > 0) info.append(" · đã xem ").append(Math.round(p * 100)).append("%");
        if (m != null && !m.actorNames().isEmpty()) info.append("\n").append(m.actorNames());
        body.addView(Where.badge(a, e, null));
        TextView t3 = Ui.text(a, info.toString(), 12, a.getColor(R.color.text2));
        t3.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 12));
        t3.setMaxLines(3);
        t3.setEllipsize(TextUtils.TruncateAt.END);
        body.addView(t3);

        LinearLayout buttons = new LinearLayout(a);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        TextView pb = button(a, "", true, () -> { d.dismiss(); play.run(); });
        Ui.lead(pb, R.drawable.ic_play_fill, 0xFFFFFFFF, 16, p > 0 && !Prefs.isWatched(a, e.key) ? "Xem tiếp" : "Phát");
        buttons.addView(pb, new LinearLayout.LayoutParams(0, Ui.dp(a, 42), 1));
        LinearLayout.LayoutParams mid = new LinearLayout.LayoutParams(0, Ui.dp(a, 42), 1);
        mid.setMargins(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0);
        buttons.addView(button(a, "Chi tiết", false, () -> { d.dismiss(); details.run(); }), mid);
        buttons.addView(button(a, "⋯", false, () -> { d.dismiss(); more.run(); }),
                new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 42)));
        body.addView(buttons);
        card.addView(body);

        d.setContentView(card, new android.view.ViewGroup.LayoutParams(w, -2));
        Window win = d.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            win.setDimAmount(0.8f);
            win.setLayout(w, -2);
        }
        card.setScaleX(0.88f);
        card.setScaleY(0.88f);
        card.setAlpha(0f);
        d.setOnShowListener(x -> card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(170).start());
        card.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        d.show();
    }

    private static TextView button(Activity a, String label, boolean primary, Runnable r) {
        TextView b = Ui.text(a, label, 14, primary ? 0xFFFFFFFF : a.getColor(R.color.text));
        b.setGravity(Gravity.CENTER);
        b.setTypeface(null, android.graphics.Typeface.BOLD);
        b.setBackgroundResource(primary ? R.drawable.bg_pill_on : R.drawable.bg_pill);
        b.setOnClickListener(v -> r.run());
        return b;
    }
}
