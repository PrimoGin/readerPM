package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;

/** Shared pieces of the 3.6 look: snackbars with undo, bottom sheets, empty states, meters, skeleton pulse. */
public final class Ui {

    private Ui() { }

    static int dp(android.content.Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------ snackbar

    public static void snack(Activity a, String msg) { snack(a, msg, null, null); }

    /** Short message at the bottom (above the tab bar); swipe sideways to dismiss where the screen allows. */
    public static Snackbar snack(Activity a, String msg, String action, Runnable onAction) {
        View host = a.findViewById(R.id.snackHost);
        if (host == null) host = a.findViewById(android.R.id.content);
        Snackbar s = Snackbar.make(host, msg, action == null ? Snackbar.LENGTH_SHORT : Snackbar.LENGTH_LONG);
        View nav = a.findViewById(R.id.navBox);
        if (nav != null && nav.getVisibility() == View.VISIBLE && host.getId() != R.id.snackHost) s.setAnchorView(nav);
        s.setBackgroundTint(a.getColor(R.color.surface2));
        s.setTextColor(a.getColor(R.color.text));
        s.setActionTextColor(a.getColor(R.color.accent));
        TextView t = s.getView().findViewById(com.google.android.material.R.id.snackbar_text);
        if (t != null) t.setMaxLines(4);
        if (action != null) s.setAction(action, v -> onAction.run());
        s.show();
        return s;
    }

    /**
     * Snackbar with "Hoàn tác": {@code commit} runs when it goes away without the user tapping undo,
     * {@code undo} when they tap it.
     */
    public static void undoable(Activity a, String msg, Runnable undo, Runnable commit) {
        Snackbar s = snack(a, msg, "Hoàn tác", undo);
        s.addCallback(new Snackbar.Callback() {
            @Override public void onDismissed(Snackbar sb, int event) {
                if (event != DISMISS_EVENT_ACTION && commit != null) commit.run();
            }
        });
    }

    // ------------------------------------------------------------------ bottom sheet menu

    public static class Sheet {
        final Activity a;
        String title, sub, image;
        int imageMode = ImageLoader.FULL;
        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();

        public Sheet(Activity a) { this.a = a; }

        public Sheet header(String title, String sub, String image, int mode) {
            this.title = title;
            this.sub = sub;
            this.image = image;
            this.imageMode = mode;
            return this;
        }

        public Sheet title(String t) { this.title = t; return this; }

        /** Label may start with an emoji; one starting with 🗑 is drawn red. */
        public Sheet add(String label, Runnable r) {
            labels.add(label);
            actions.add(r);
            return this;
        }

        public BottomSheetDialog show() {
            BottomSheetDialog d = new BottomSheetDialog(a);
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, dp(a, 4), 0, dp(a, 16));

            View handle = new View(a);
            GradientDrawable hb = new GradientDrawable();
            hb.setColor(a.getColor(R.color.stroke));
            hb.setCornerRadius(dp(a, 2));
            handle.setBackground(hb);
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(a, 36), dp(a, 4));
            hl.gravity = Gravity.CENTER_HORIZONTAL;
            hl.setMargins(0, dp(a, 6), 0, dp(a, 6));
            box.addView(handle, hl);

            if (title != null) {
                LinearLayout head = new LinearLayout(a);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.setPadding(dp(a, 18), dp(a, 6), dp(a, 18), dp(a, 12));
                if (image != null && !image.isEmpty()) {
                    ImageView iv = new ImageView(a);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    iv.setBackgroundResource(R.drawable.bg_chip);
                    iv.setClipToOutline(true);
                    boolean poster = imageMode == ImageLoader.POSTER;
                    LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(a, poster ? 46 : 72), dp(a, poster ? 64 : 42));
                    il.setMarginEnd(dp(a, 14));
                    head.addView(iv, il);
                    ImageLoader.load(iv, image, imageMode, 300);
                }
                LinearLayout txt = new LinearLayout(a);
                txt.setOrientation(LinearLayout.VERTICAL);
                TextView t = new TextView(a);
                t.setText(title);
                t.setTextColor(a.getColor(R.color.text));
                t.setTextSize(16);
                t.setTypeface(null, android.graphics.Typeface.BOLD);
                t.setMaxLines(2);
                t.setEllipsize(TextUtils.TruncateAt.END);
                txt.addView(t);
                if (sub != null && !sub.isEmpty()) {
                    TextView s = new TextView(a);
                    s.setText(sub);
                    s.setTextColor(a.getColor(R.color.text2));
                    s.setTextSize(12);
                    s.setMaxLines(2);
                    s.setEllipsize(TextUtils.TruncateAt.END);
                    txt.addView(s);
                }
                head.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
                box.addView(head);
                View line = new View(a);
                line.setBackgroundColor(a.getColor(R.color.stroke));
                box.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(a, 0.5f))));
            }

            for (int i = 0; i < labels.size(); i++) {
                final Runnable r = actions.get(i);
                TextView row = new TextView(a);
                String label = labels.get(i);
                row.setText(label);
                row.setTextSize(15);
                row.setTextColor(label.startsWith("🗑") ? 0xFFFF6B6B : a.getColor(R.color.text));
                row.setPadding(dp(a, 20), dp(a, 13), dp(a, 20), dp(a, 13));
                row.setMinHeight(dp(a, 48));
                row.setGravity(Gravity.CENTER_VERTICAL);
                android.util.TypedValue tv = new android.util.TypedValue();
                a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
                row.setBackgroundResource(tv.resourceId);
                row.setOnClickListener(v -> { d.dismiss(); if (r != null) r.run(); });
                box.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            androidx.core.widget.NestedScrollView sv = new androidx.core.widget.NestedScrollView(a);
            sv.addView(box);
            d.setContentView(sv);
            View parent = (View) sv.getParent();
            if (parent != null) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(a.getColor(R.color.surface));
                float r = dp(a, 18);
                bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
                parent.setBackground(bg);
            }
            d.show();
            return d;
        }
    }

    // ------------------------------------------------------------------ empty state

    /**
     * Fill the screen's empty-state block (layout view_empty, id emptyBox) and show it;
     * pass title null to hide it.
     */
    public static void empty(Activity a, String icon, String title, String body, String button, Runnable action) {
        View box = a.findViewById(R.id.emptyBox);
        if (box == null) return;
        if (title == null) { box.setVisibility(View.GONE); return; }
        ((TextView) box.findViewById(R.id.emptyIcon)).setText(icon);
        ((TextView) box.findViewById(R.id.emptyTitle)).setText(title);
        TextView b = box.findViewById(R.id.emptyBody);
        b.setText(body == null ? "" : body);
        b.setVisibility(body == null || body.isEmpty() ? View.GONE : View.VISIBLE);
        TextView btn = box.findViewById(R.id.emptyButton);
        btn.setVisibility(button == null ? View.GONE : View.VISIBLE);
        if (button != null) {
            btn.setText(button);
            btn.setOnClickListener(v -> action.run());
        }
        box.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------ skeleton pulse

    public static void pulse(View v) {
        if (v.getAnimation() != null) return;
        AlphaAnimation an = new AlphaAnimation(0.35f, 0.9f);
        an.setDuration(750);
        an.setRepeatMode(Animation.REVERSE);
        an.setRepeatCount(Animation.INFINITE);
        v.startAnimation(an);
    }

    // ------------------------------------------------------------------ meter

    /** A rounded bar split into coloured parts (values in any unit, track = rest up to {@code total}). */
    public static View meter(Activity a, long total, long[] parts, int[] colors) {
        LinearLayout bar = new LinearLayout(a);
        GradientDrawable track = new GradientDrawable();
        track.setColor(a.getColor(R.color.stroke));
        track.setCornerRadius(dp(a, 4));
        bar.setBackground(track);
        bar.setClipToOutline(true);
        long used = 0;
        for (int i = 0; i < parts.length; i++) {
            if (parts[i] <= 0) continue;
            used += parts[i];
            View seg = new View(a);
            seg.setBackgroundColor(colors[i]);
            bar.addView(seg, new LinearLayout.LayoutParams(0, -1, parts[i]));
        }
        long rest = Math.max(0, total - used);
        if (rest > 0) bar.addView(new View(a), new LinearLayout.LayoutParams(0, -1, rest));
        bar.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(a, 8)));
        return bar;
    }

    static TextView text(Activity a, String s, int sp, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static ViewGroup.LayoutParams wrap() { return new LinearLayout.LayoutParams(-1, -2); }
}
