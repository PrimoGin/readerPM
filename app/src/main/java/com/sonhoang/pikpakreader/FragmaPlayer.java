package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * "Giao diện Fragma" in the players. Mist Player (Fragma UI, MIT): round controls on frosted glass with one solid
 * play button that gives when pressed. Chapter Track: the film's own chapters as a strip of named blocks over the
 * seek bar, the current one lit; a tap jumps to it. Only the look is taken; the players work as before.
 */
final class FragmaPlayer {

    private FragmaPlayer() { }

    /** Restyles the transport buttons and the seek bar (any of them may be null). */
    static void style(Activity a, View rew, ImageView play, View fwd, SeekBar seek) {
        int accent = Fragma.accent(a), on = Fragma.onAccent(a);
        for (View b : new View[]{rew, fwd}) {
            if (b == null) continue;
            b.setBackground(Fragma.round(a, 0x33FFFFFF, 0x55FFFFFF));
            if (b instanceof ImageView) ((ImageView) b).setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
            Fragma.press(b);
        }
        if (play != null) {
            GradientDrawable g = Fragma.round(a, accent, 0x66FFFFFF);
            play.setBackground(g);
            play.setImageTintList(ColorStateList.valueOf(on));
            play.setElevation(6 * Fragma.dp(a));
            Fragma.press(play);
        }
        if (seek != null) {
            seek.setProgressTintList(ColorStateList.valueOf(accent));
            seek.setThumbTintList(ColorStateList.valueOf(accent));
            seek.setProgressBackgroundTintList(ColorStateList.valueOf(0x55FFFFFF));
        }
    }

    /** A frosted rounded strip behind a row of controls. */
    static void glassRow(Activity a, View row) {
        if (row == null) return;
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x40FFFFFF, 0x1AFFFFFF});
        g.setCornerRadius(40 * Fragma.dp(a));
        g.setStroke(Math.max(1, Math.round(Fragma.dp(a))), 0x40FFFFFF);
        row.setBackground(g);
        int p = Math.round(8 * Fragma.dp(a));
        row.setPadding(p * 2, p, p * 2, p);
    }

    /** The chapters strip (Chapter Track): name of the chapter being watched, then one block per chapter. */
    static final class ChapterTrack extends LinearLayout {

        interface Jump { void to(long ms); }

        private final TextView label;
        private final LinearLayout blocks;
        private long[] starts = new long[0];
        private String[] names = new String[0];
        private int lit = -1;

        ChapterTrack(Activity a) {
            super(a);
            setOrientation(VERTICAL);
            float d = Fragma.dp(a);
            int p = Math.round(10 * d);
            setPadding(p, Math.round(6 * d), p, p);
            label = new TextView(a);
            label.setTextColor(0xFFFFFFFF);
            label.setTextSize(17);
            label.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
            label.setShadowLayer(4f, 0f, 1f, 0xAA000000);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            addView(label, new LayoutParams(-1, -2));
            blocks = new LinearLayout(a);
            LayoutParams bl = new LayoutParams(-1, Math.round(30 * d));
            bl.topMargin = Math.round(6 * d);
            addView(blocks, bl);
        }

        /** @param length the film's length; chapters past it are dropped */
        void set(long[] chapterStarts, String[] chapterNames, long length, Jump jump) {
            starts = chapterStarts;
            names = chapterNames;
            lit = -1;
            blocks.removeAllViews();
            float d = Fragma.dp(getContext());
            for (int i = 0; i < starts.length; i++) {
                long end = i + 1 < starts.length ? starts[i + 1] : length;
                TextView b = new TextView(getContext());
                b.setText(names[i]);
                b.setTextSize(11);
                b.setGravity(Gravity.CENTER);
                b.setSingleLine(true);
                b.setEllipsize(TextUtils.TruncateAt.END);
                b.setPadding(Math.round(3 * d), 0, Math.round(3 * d), 0);
                LayoutParams lp = new LayoutParams(0, -1, Math.max(1f, end - starts[i]));
                lp.setMarginEnd(Math.round(3 * d));
                blocks.addView(b, lp);
                final long at = starts[i];
                b.setOnClickListener(v -> jump.to(at));
                b.setContentDescription("Chương " + (i + 1) + ": " + names[i]);
            }
            paint();
        }

        /** Lights the chapter that holds {@code t}. */
        void update(long t) {
            int k = -1;
            for (int i = 0; i < starts.length; i++) if (t >= starts[i]) k = i;
            if (k != lit) { lit = k; paint(); }
        }

        private void paint() {
            float d = Fragma.dp(getContext());
            int accent = Fragma.accent(getContext()), on = Fragma.onAccent(getContext());
            for (int i = 0; i < blocks.getChildCount(); i++) {
                TextView b = (TextView) blocks.getChildAt(i);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(7 * d);
                g.setColor(i == lit ? accent : 0x4D34343A);
                if (i != lit) g.setStroke(Math.max(1, Math.round(d)), 0x33FFFFFF);
                b.setBackground(g);
                b.setTextColor(i == lit ? on : 0xE6FFFFFF);
            }
            label.setText(lit >= 0 && lit < names.length
                    ? String.format(java.util.Locale.ROOT, "%02d / %02d  ·  %s", lit + 1, names.length, names[lit]) : "");
        }
    }
}
