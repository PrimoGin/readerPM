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

    /** A short message: the stacking toasts (#070). Snackbars stay for messages with an action. */
    public static void snack(Activity a, String msg) { Toasts.show(a, msg); }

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
            case "➕": return R.drawable.ic_add;
            case "🚫": return R.drawable.ic_block;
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

    /** A group's card inside a glass sheet: a faint layer instead of a solid surface. */
    static android.graphics.drawable.Drawable glassGroup(android.content.Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Glass.dark(c) ? 0x1AFFFFFF : 0x8CFFFFFF);
        g.setCornerRadius(dp(c, 16));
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
        int color = danger ? a.getColor(R.color.danger) : a.getColor(R.color.text);
        if (icon != 0) {
            ImageView iv = new ImageView(a);
            iv.setImageResource(icon);
            iv.setImageTintList(android.content.res.ColorStateList.valueOf(danger ? color : a.getColor(R.color.icon2)));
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
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
            tl.setMarginStart(dp(a, 10));
            row.addView(tr, tl);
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
        StretchSwitch sw = new StretchSwitch(a);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, v) -> t.set(v));
        LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(-2, -2);
        swl.setMarginStart(dp(a, 8));
        row.addView(sw, swl);
        android.util.TypedValue tv = new android.util.TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);
        row.setOnClickListener(v -> sw.toggle());
        return row;
    }

    // ------------------------------------------------------------------ bottom sheet menu

    /** Text with an icon just before it, centred with the text (unlike a compound drawable, which
     *  sits at the view's edge when the text is centred). Replaces "▶" and other emoji, which some
     *  phones (Huawei) draw as coloured boxes. */
    public static void lead(TextView t, int icon, int color, int sizeDp, String text) {
        android.graphics.drawable.Drawable d = t.getContext().getDrawable(icon).mutate();
        d.setTint(color);
        int s = dp(t.getContext(), sizeDp);
        d.setBounds(0, 0, s, s);
        android.text.SpannableString sp = new android.text.SpannableString(text == null || text.isEmpty() ? "\u00A0" : "\u00A0  " + text);
        int align = android.os.Build.VERSION.SDK_INT >= 29
                ? android.text.style.DynamicDrawableSpan.ALIGN_CENTER : android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM;
        sp.setSpan(new android.text.style.ImageSpan(d, align), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(sp);
    }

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
            return () -> {
                if (dialog != null && dialog.isShowing()) dialog.dismiss();
                if (r != null) r.run();
            };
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

        /** Red row that only fires after a finger is held on it for about a second (#003). */
        public Sheet hold(int icon, String label, Runnable r) {
            LinearLayout row = row(a, icon, "Giữ để " + label, null, null, true, null);
            android.graphics.drawable.ClipDrawable fill = new android.graphics.drawable.ClipDrawable(
                    new android.graphics.drawable.ColorDrawable(0x55E50914), Gravity.START,
                    android.graphics.drawable.ClipDrawable.HORIZONTAL);
            row.setBackground(fill);
            android.animation.ValueAnimator[] an = new android.animation.ValueAnimator[1];
            boolean[] fired = {false};
            Runnable done = closing(r);
            row.setOnTouchListener((v, ev) -> {
                switch (ev.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN: {
                        if (an[0] != null) an[0].cancel();
                        an[0] = android.animation.ValueAnimator.ofInt(fill.getLevel(), 10000);
                        an[0].setDuration((10000 - fill.getLevel()) / 10);
                        an[0].addUpdateListener(x -> fill.setLevel((int) x.getAnimatedValue()));
                        an[0].addListener(new android.animation.AnimatorListenerAdapter() {
                            boolean cancelled;
                            @Override public void onAnimationCancel(android.animation.Animator x) { cancelled = true; }
                            @Override public void onAnimationEnd(android.animation.Animator x) {
                                if (!cancelled && !fired[0]) {
                                    fired[0] = true;
                                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                                    v.post(done);
                                }
                            }
                        });
                        an[0].start();
                        return true;
                    }
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL: {
                        if (an[0] != null) an[0].cancel();
                        an[0] = android.animation.ValueAnimator.ofInt(fill.getLevel(), 0);
                        an[0].setDuration(200);
                        an[0].addUpdateListener(x -> fill.setLevel((int) x.getAnimatedValue()));
                        an[0].start();
                        return true;
                    }
                }
                return true;
            });
            rows().add(row);
            return this;
        }

        /** Any view of the caller's, as it is (a meter, a note…). */
        public Sheet view(View v) { parts.add(v); current = null; return this; }

        /** A row with a #014 check at the end; the sheet stays open. */
        public Sheet check(int icon, String label, String sub, boolean on, OnToggle t) {
            LinearLayout row = row(a, icon, label, sub, null, false, null);
            CheckMark m = new CheckMark(a);
            m.setChecked(on, false);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-2, -2);
            ml.setMarginStart(dp(a, 8));
            row.addView(m, ml);
            android.util.TypedValue tv = new android.util.TypedValue();
            a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);
            row.setOnClickListener(v -> { boolean now = !m.isChecked(); m.setChecked(now, true); t.set(now); });
            rows().add(row);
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
                int c = it.enabled ? a.getColor(R.color.text) : a.getColor(R.color.hint);
                iv.setImageTintList(android.content.res.ColorStateList.valueOf(c));
                b.addView(iv, new LinearLayout.LayoutParams(dp(a, 22), dp(a, 22)));
                TextView t = text(a, it.label, 12, it.enabled ? a.getColor(R.color.text) : a.getColor(R.color.hint));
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
                if (part instanceof View) {
                    box.addView((View) part);
                } else if (part instanceof Object[]) {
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
            // frosted glass: the screen behind shows through, blurred
            float r = dp(a, 22);
            GlassView glass = new GlassView(a).corners(r, r, 0, 0);
            glass.addView(sv, new android.widget.FrameLayout.LayoutParams(-1, -2));
            for (int i = 0; i < box.getChildCount(); i++) {
                View g = box.getChildAt(i);
                if (g instanceof LinearLayout && g.getBackground() != null && g.getClipToOutline()) g.setBackground(glassGroup(a));
            }
            d.setContentView(glass);
            View parent = (View) glass.getParent();
            if (parent != null) parent.setBackgroundColor(0);
            if (d.getWindow() != null) d.getWindow().setDimAmount(0.3f);
            d.getBehavior().setSkipCollapsed(true);
            d.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
            d.show();
            // #336: a long sheet rests at half the screen and snaps to three heights (low, half, full)
            // Ported from Lucian UX/UI Prompt #336 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
            glass.post(() -> {
                int screen = a.getResources().getDisplayMetrics().heightPixels;
                if (glass.getHeight() < screen * 0.72f) return;
                com.google.android.material.bottomsheet.BottomSheetBehavior<?> b = d.getBehavior();
                b.setFitToContents(false);
                b.setSkipCollapsed(false);
                b.setHalfExpandedRatio(0.55f);
                b.setPeekHeight((int) (screen * 0.3f), false);
                b.setExpandedOffset(dp(a, 40));
                b.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_HALF_EXPANDED);
            });
            return d;
        }
    }

    // ------------------------------------------------------------------ slide to confirm (#462)

    /** For big irreversible actions: drag the round knob to the end to confirm. */
    public static void slideConfirm(Activity a, String title, String message, String label, Runnable yes) {
        String act = label == null ? "Đồng ý" : label.replaceFirst("(?i)^trượt để\\s*", "").trim();
        if (act.isEmpty()) act = "Đồng ý";
        act = act.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + act.substring(1);
        ConfirmDialog.show(a, title, message, act, yes);
    }

    /** The old drag-to-confirm sheet (#462), kept for reference; replaced by {@link ConfirmDialog}. */
    @SuppressWarnings("unused")
    static void slideConfirmOld(Activity a, String title, String message, String label, Runnable yes) {
        BottomSheetDialog d = new BottomSheetDialog(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 20), dp(a, 18), dp(a, 20), dp(a, 26));
        TextView t = text(a, title, 18, a.getColor(R.color.text));
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(t);
        if (message != null) {
            TextView m = text(a, message, 14, a.getColor(R.color.text2));
            m.setPadding(0, dp(a, 6), 0, 0);
            m.setLineSpacing(0, 1.2f);
            box.addView(m);
        }
        android.widget.FrameLayout track = new android.widget.FrameLayout(a);
        GradientDrawable tb = new GradientDrawable();
        tb.setColor(a.getColor(R.color.surface2));
        tb.setCornerRadius(dp(a, 28));
        track.setBackground(tb);
        TextView hint = text(a, label + "  ›››", 14, a.getColor(R.color.text2));
        hint.setGravity(Gravity.CENTER);
        track.addView(hint, new android.widget.FrameLayout.LayoutParams(-1, -1));
        TextView knob = text(a, "›", 22, 0xFFFFFFFF);
        knob.setGravity(Gravity.CENTER);
        GradientDrawable kb = new GradientDrawable();
        kb.setShape(GradientDrawable.OVAL);
        kb.setColor(a.getColor(R.color.red));
        knob.setBackground(kb);
        android.widget.FrameLayout.LayoutParams kl = new android.widget.FrameLayout.LayoutParams(dp(a, 48), dp(a, 48));
        kl.gravity = Gravity.CENTER_VERTICAL;
        kl.leftMargin = dp(a, 4);
        track.addView(knob, kl);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, dp(a, 56));
        tl.topMargin = dp(a, 20);
        box.addView(track, tl);
        TextView cancel = text(a, "Huỷ", 15, a.getColor(R.color.accent));
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, dp(a, 16), 0, 0);
        cancel.setOnClickListener(v -> d.dismiss());
        box.addView(cancel, new LinearLayout.LayoutParams(-1, -2));
        float[] start = new float[1];
        boolean[] fired = {false};
        knob.setOnTouchListener((v, ev) -> {
            if (fired[0]) return true;          // already confirmed: ignore the cancel that follows the dismiss
            float max = track.getWidth() - knob.getWidth() - dp(a, 8);
            switch (ev.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    start[0] = ev.getRawX() - knob.getTranslationX();
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float x = Math.max(0, Math.min(max, ev.getRawX() - start[0]));
                    knob.setTranslationX(x);
                    hint.setAlpha(1f - x / Math.max(1, max));
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (ev.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            && knob.getTranslationX() >= max * 0.92f) {
                        fired[0] = true;
                        knob.setTranslationX(max);
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        // close after this touch is fully handled, then act
                        v.post(() -> {
                            if (d.isShowing()) d.dismiss();
                            yes.run();
                        });
                    } else {
                        knob.animate().translationX(0).setDuration(220).start();
                        hint.animate().alpha(1f).setDuration(220).start();
                    }
                    return true;
            }
            return false;
        });
        d.setContentView(box);
        View parent = (View) box.getParent();
        if (parent != null) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(a.getColor(R.color.surface));
            float r = dp(a, 22);
            bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            parent.setBackground(bg);
        }
        d.getBehavior().setDraggable(false);
        d.show();
    }

    // ------------------------------------------------------------------ empty state

    /**
     * Fill the screen's empty-state block (layout view_empty, id emptyBox) and show it;
     * pass title null to hide it.
     */
    public static void empty(Activity a, int icon, String title, String body, String button, Runnable action) {
        View box = a.findViewById(R.id.emptyBox);
        if (box == null) return;
        if (title == null) { box.setVisibility(View.GONE); return; }
        fillEmpty(box, icon, title, body, button, action);
        box.setVisibility(View.VISIBLE);
    }

    /**
     * The same empty state as {@link #empty}, as a view of its own for screens that have no
     * emptyBox in their layout (Telegram, topics, search, torrent): one look for every "nothing here".
     */
    public static View emptyView(Activity a, int icon, String title, String body, String button, Runnable action) {
        View box = a.getLayoutInflater().inflate(R.layout.view_empty, null, false);
        box.setId(View.NO_ID);
        box.setPadding(box.getPaddingLeft(), dp(a, 28), box.getPaddingRight(), dp(a, 28));
        fillEmpty(box, icon, title, body, button, action);
        box.setVisibility(View.VISIBLE);
        return box;
    }

    private static void fillEmpty(View box, int icon, String title, String body, String button, Runnable action) {
        android.widget.ImageView iv = box.findViewById(R.id.emptyIcon);
        if (icon != 0) iv.setImageResource(icon);
        iv.setVisibility(icon == 0 ? View.GONE : View.VISIBLE);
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
