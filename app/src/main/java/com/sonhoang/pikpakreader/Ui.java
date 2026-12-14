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

    // ------------------------------------------------------------------ rows (sheets and settings)

    /** Emoji at the start of an older label -> outline icon. */
    static int iconFor(String emoji) {
        switch (emoji) {
            case "▶": return R.drawable.ic_play;
            case "⏸": return R.drawable.ic_pause;
            case "⏹": return R.drawable.ic_stop;
            case "💾": case "⬇": return R.drawable.ic_download;
            case "📂": case "🗂": case "📁": return R.drawable.ic_folder;
            case "🗑": return R.drawable.ic_delete;
            case "↗": case "⇱": return R.drawable.ic_open_in_new;
            case "🔗": return R.drawable.ic_link;
            case "✏": return R.drawable.ic_edit;
            case "📋": return R.drawable.ic_copy;
            case "🖼": return R.drawable.ic_image;
            case "☁": return R.drawable.ic_cloud;
            case "🔖": return R.drawable.ic_bookmark_border;
            case "○": return R.drawable.ic_check_circle_outline;
            case "✓": return R.drawable.ic_check_circle;
            case "ⓘ": return R.drawable.ic_info;
            case "＋": return R.drawable.ic_add;
            case "📊": return R.drawable.ic_pie;
            case "🧩": return R.drawable.ic_extension;
            case "⚙": return R.drawable.ic_settings;
            case "🛡": return R.drawable.ic_shield;
            case "🏠": return R.drawable.ic_home;
            case "↻": return R.drawable.ic_refresh;
            default: return 0;
        }
    }

    /** A rounded card that holds rows separated by hairlines. */
    public static LinearLayout group(Activity a) {
        LinearLayout g = new LinearLayout(a);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setBackgroundResource(R.drawable.bg_group);
        g.setClipToOutline(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(a, 12), 0, dp(a, 12), dp(a, 10));
        g.setLayoutParams(lp);
        return g;
    }

    /** Adds a row to a group, with a hairline above it unless it is the first. */
    public static void addRow(Activity a, LinearLayout group, View row) {
        if (group.getChildCount() > 0) {
            View line = new View(a);
            line.setBackgroundColor(a.getColor(R.color.stroke));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(a, 0.5f)));
            lp.setMarginStart(dp(a, 52));
            group.addView(line, lp);
        }
        group.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /**
     * Icon, title, optional subtitle and trailing text/view.
     * @param trailing text at the right ("3", "›"), or null
     */
    public static LinearLayout row(Activity a, int icon, String title, String sub, String trailing,
                                   boolean danger, Runnable click) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(a, 52));
        row.setPadding(dp(a, 16), dp(a, 10), dp(a, 14), dp(a, 10));
        int color = danger ? 0xFFFF6B6B : a.getColor(R.color.text);
        if (icon != 0) {
            ImageView iv = new ImageView(a);
            iv.setImageResource(icon);
            iv.setImageTintList(android.content.res.ColorStateList.valueOf(danger ? color : 0xFFC9C9D1));
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22));
            il.setMarginEnd(dp(a, 14));
            row.addView(iv, il);
        }
        LinearLayout txt = new LinearLayout(a);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(a, title, 15, color);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        txt.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s2 = text(a, sub, 12, a.getColor(R.color.text2));
            s2.setMaxLines(2);
            s2.setEllipsize(TextUtils.TruncateAt.END);
            s2.setPadding(0, dp(a, 1), 0, 0);
            txt.addView(s2);
        }
        row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        if (trailing != null && !trailing.isEmpty()) {
            TextView tr = text(a, trailing, 13, a.getColor(R.color.text2));
            tr.setPadding(dp(a, 10), dp(a, 3), dp(a, 10), dp(a, 3));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(a.getColor(R.color.stroke));
            bg.setCornerRadius(dp(a, 12));
            tr.setBackground(bg);
            row.addView(tr);
        }
        if (click != null) {
            android.util.TypedValue tv = new android.util.TypedValue();
            a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);
            row.setOnClickListener(v -> click.run());
        }
        return row;
    }

    public interface OnToggle { void set(boolean on); }

    /** Row with a switch at the right; tapping anywhere flips it. */
    public static LinearLayout switchRow(Activity a, int icon, String title, String sub, boolean on, OnToggle t) {
        LinearLayout row = row(a, icon, title, sub, null, false, null);
        com.google.android.material.materialswitch.MaterialSwitch sw =
                new com.google.android.material.materialswitch.MaterialSwitch(a);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, v) -> t.set(v));
        row.addView(sw);
        android.util.TypedValue tv = new android.util.TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    // ------------------------------------------------------------------ bottom sheet menu

    public static class Sheet {
        final Activity a;
        String title, sub, image;
        int imageMode = ImageLoader.FULL;
        /** Built in order: a group (List of row specs), tiles, or the top action row. */
        private final List<Object> parts = new ArrayList<>();
        private List<View> current;
        private BottomSheetDialog dialog;

        public Sheet(Activity a) { this.a = a; }

        public Sheet header(String title, String sub, String image, int mode) {
            this.title = title;
            this.sub = sub;
            this.image = image;
            this.imageMode = mode;
            return this;
        }

        public Sheet title(String t) { this.title = t; return this; }

        /** Starts a new rounded group of rows. */
        public Sheet group() { current = null; return this; }

        private List<View> rows() {
            if (current == null) { current = new ArrayList<>(); parts.add(current); }
            return current;
        }

        private Runnable closing(Runnable r) {
            return () -> { if (dialog != null) dialog.dismiss(); if (r != null) r.run(); };
        }

        /** Label may start with an emoji (turned into an icon); one starting with 🗑 is red. */
        public Sheet add(String label, Runnable r) {
            int icon = 0;
            String text = label;
            int sp = label.indexOf("  ");
            if (sp > 0 && sp <= 3) {
                icon = iconFor(label.substring(0, sp).trim());
                if (icon != 0) text = label.substring(sp).trim();
            }
            return add(icon, text, null, null, label.startsWith("🗑"), r);
        }

        public Sheet add(int icon, String label, Runnable r) { return add(icon, label, null, null, false, r); }

        public Sheet add(int icon, String label, String sub, String trailing, boolean danger, Runnable r) {
            rows().add(row(a, icon, label, sub, trailing, danger, closing(r)));
            return this;
        }

        /** A switch row; the sheet stays open. */
        public Sheet toggle(int icon, String label, String sub, boolean on, OnToggle t) {
            rows().add(switchRow(a, icon, label, sub, on, t));
            return this;
        }

        public static class Item {
            final int icon; final String label; final boolean enabled; final Runnable r;
            public Item(int icon, String label, boolean enabled, Runnable r) {
                this.icon = icon; this.label = label; this.enabled = enabled; this.r = r;
            }
        }

        /** Row of icon buttons at the top (back, forward, share…). */
        public Sheet actions(Item... items) { parts.add(new Object[]{"actions", items}); current = null; return this; }

        /** 4-across tiles. */
        public Sheet tiles(Item... items) { parts.add(new Object[]{"tiles", items}); current = null; return this; }

        private View buttons(Item[] items, boolean tiles) {
            LinearLayout line = new LinearLayout(a);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
            ll.setMargins(dp(a, tiles ? 12 : 4), 0, dp(a, tiles ? 12 : 4), dp(a, 10));
            line.setLayoutParams(ll);
            for (int i = 0; i < items.length; i++) {
                Item it = items[i];
                LinearLayout b = new LinearLayout(a);
                b.setOrientation(LinearLayout.VERTICAL);
                b.setGravity(Gravity.CENTER);
                b.setPadding(0, dp(a, 10), 0, dp(a, 10));
                if (tiles) b.setBackgroundResource(R.drawable.bg_group);
                ImageView iv = new ImageView(a);
                iv.setImageResource(it.icon);
                int c = it.enabled ? a.getColor(R.color.text) : 0xFF5A5A64;
                iv.setImageTintList(android.content.res.ColorStateList.valueOf(c));
                b.addView(iv, new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22)));
                TextView t = text(a, it.label, 12, it.enabled ? a.getColor(R.color.text) : 0xFF5A5A64);
                t.setGravity(Gravity.CENTER);
                t.setMaxLines(1);
                t.setPadding(0, dp(a, 5), 0, 0);
                b.addView(t);
                if (it.enabled && it.r != null) {
                    android.util.TypedValue tv = new android.util.TypedValue();
                    a.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
                    b.setForeground(a.getDrawable(tv.resourceId));
                    Runnable r = closing(it.r);
                    b.setOnClickListener(v -> r.run());
                }
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, -2, 1);
                if (tiles && i > 0) bl.setMarginStart(dp(a, 6));
                line.addView(b, bl);
            }
            return line;
        }

        public BottomSheetDialog show() {
            BottomSheetDialog d = new BottomSheetDialog(a);
            dialog = d;
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, dp(a, 4), 0, dp(a, 14));

            View handle = new View(a);
            GradientDrawable hb = new GradientDrawable();
            hb.setColor(a.getColor(R.color.stroke));
            hb.setCornerRadius(dp(a, 2));
            handle.setBackground(hb);
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(a, 36), dp(a, 4));
            hl.gravity = Gravity.CENTER_HORIZONTAL;
            hl.setMargins(0, dp(a, 6), 0, dp(a, 12));
            box.addView(handle, hl);

            if (title != null) {
                LinearLayout head = new LinearLayout(a);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.setPadding(dp(a, 18), 0, dp(a, 18), dp(a, 12));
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
                TextView t = text(a, title, 17, a.getColor(R.color.text));
                t.setTypeface(null, android.graphics.Typeface.BOLD);
                t.setMaxLines(2);
                t.setEllipsize(TextUtils.TruncateAt.END);
                txt.addView(t);
                if (sub != null && !sub.isEmpty()) {
                    TextView s = text(a, sub, 12, a.getColor(R.color.text2));
                    s.setMaxLines(2);
                    s.setEllipsize(TextUtils.TruncateAt.END);
                    txt.addView(s);
                }
                head.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
                box.addView(head);
            }

            for (Object part : parts) {
                if (part instanceof Object[]) {
                    Object[] p = (Object[]) part;
                    box.addView(buttons((Item[]) p[1], "tiles".equals(p[0])));
                } else {
                    @SuppressWarnings("unchecked") List<View> rows = (List<View>) part;
                    LinearLayout g = Ui.group(a);
                    for (View r : rows) addRow(a, g, r);
                    box.addView(g);
                }
            }
            androidx.core.widget.NestedScrollView sv = new androidx.core.widget.NestedScrollView(a);
            sv.addView(box);
            d.setContentView(sv);
            View parent = (View) sv.getParent();
            if (parent != null) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(a.getColor(R.color.surface));
                float r = dp(a, 22);
                bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
                parent.setBackground(bg);
            }
            d.getBehavior().setSkipCollapsed(true);
            d.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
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
