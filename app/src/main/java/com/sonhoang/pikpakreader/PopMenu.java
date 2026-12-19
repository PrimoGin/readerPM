package com.sonhoang.pikpakreader;

// Lucian UX/UI Prompt #037 / #475 / #408 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
// Ported to an Android popup: the card springs open from the button that opened it, the rows rise in
// one after another, and a soft highlight glides to the row under the finger.

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class PopMenu {

    private final Activity a;
    private final float d;
    private final FrameLayout card;
    private final View hl;
    private final LinearLayout list;
    private final List<View> parts = new ArrayList<>();
    private final List<View> rows = new ArrayList<>();
    private PopupWindow win;
    private android.widget.ScrollView scroll;

    /** The screen this menu belongs to. */
    public Activity context() { return a; }

    public PopMenu(Activity a) {
        this.a = a;
        d = a.getResources().getDisplayMetrics().density;
        card = new GlassView(a).corners(20 * d);
        card.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 20 * d); }
        });
        card.setPadding((int) (6 * d), (int) (6 * d), (int) (6 * d), (int) (6 * d));
        card.setElevation(16 * d);
        hl = new View(a);
        GradientDrawable hb = new GradientDrawable();
        hb.setColor(Glass.dark(a) ? 0x24FFFFFF : 0x14000000);
        hb.setCornerRadius(14 * d);
        hl.setBackground(hb);
        hl.setAlpha(0f);
        // rows and their highlight scroll together when the menu is taller than the room on screen
        // (the AI menu in a landscape player)
        FrameLayout inner = new FrameLayout(a);
        inner.addView(hl, new FrameLayout.LayoutParams(-1, 0));
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        inner.addView(list, new FrameLayout.LayoutParams(-1, -2));
        scroll = new android.widget.ScrollView(a);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setScrollbarFadingEnabled(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.addView(inner, new FrameLayout.LayoutParams(-1, -2));
        card.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        list.setOnTouchListener((v, e) -> false);
    }

    /** Small grey heading over a group of rows. */
    public PopMenu section(String title) {
        TextView t = Ui.text(a, title, 11, a.getColor(R.color.text2));
        t.setLetterSpacing(0.06f);
        t.setPadding((int) (10 * d), (int) (6 * d), (int) (10 * d), (int) (6 * d));
        add(t);
        return this;
    }

    /** #408: who is signed in, at the top. */
    public PopMenu header(String title, String sub) {
        LinearLayout h = new LinearLayout(a);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (10 * d));
        TextView t = Ui.text(a, title, 15, a.getColor(R.color.text));
        t.setTypeface(null, Typeface.BOLD);
        h.addView(t);
        if (sub != null && !sub.isEmpty()) h.addView(Ui.text(a, sub, 12, a.getColor(R.color.text2)));
        add(h);
        return this;
    }

    public PopMenu divider() {
        View v = new View(a);
        v.setBackgroundColor(a.getColor(R.color.stroke));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, (int) d));
        lp.setMargins((int) (10 * d), (int) (5 * d), (int) (10 * d), (int) (5 * d));
        list.addView(v, lp);
        parts.add(v);
        return this;
    }

    public PopMenu item(int icon, String title, Runnable r) { return item(icon, 0, title, null, false, false, r); }

    /**
     * @param tile  0 for a plain icon, or a colour for a rounded tile behind it (#037 workspaces)
     * @param checked shows a check at the end (#037 current choice)
     */
    public PopMenu item(int icon, int tile, String title, String sub, boolean checked, boolean danger, Runnable r) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight((int) ((sub == null ? 46 : 54) * d));
        row.setPadding((int) (10 * d), (int) (4 * d), (int) (12 * d), (int) (4 * d));
        int fg = danger ? a.getColor(R.color.danger) : a.getColor(R.color.text);
        ImageView iv = new ImageView(a);
        iv.setImageResource(icon);
        int box = (int) (32 * d);
        if (tile != 0) {
            GradientDrawable tb = new GradientDrawable();
            tb.setColor(tile);
            tb.setCornerRadius(10 * d);
            iv.setBackground(tb);
            iv.setPadding((int) (7 * d), (int) (7 * d), (int) (7 * d), (int) (7 * d));
            iv.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        } else {
            iv.setPadding((int) (5 * d), (int) (5 * d), (int) (5 * d), (int) (5 * d));
            iv.setImageTintList(android.content.res.ColorStateList.valueOf(danger ? fg : a.getColor(R.color.icon2)));
        }
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(box, box);
        il.setMarginEnd((int) (12 * d));
        row.addView(iv, il);
        LinearLayout txt = new LinearLayout(a);
        txt.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(a, title, 14, fg);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        txt.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = Ui.text(a, sub, 12, a.getColor(R.color.text2));
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            txt.addView(s);
        }
        row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        if (checked) {
            ImageView ck = new ImageView(a);
            ck.setImageResource(R.drawable.ic_check);
            ck.setImageTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.accent)));
            row.addView(ck, new LinearLayout.LayoutParams((int) (20 * d), (int) (20 * d)));
        }
        row.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) glide(v);
            return false;
        });
        row.setOnClickListener(v -> {
            dismiss();
            if (r != null) v.postDelayed(r, 120);
        });
        add(row);
        rows.add(row);
        return this;
    }

    /** The last row in the accent colour, bold (the menu's main entry). */
    public PopMenu accent() {
        if (rows.isEmpty()) return this;
        LinearLayout row = (LinearLayout) rows.get(rows.size() - 1);
        int c = a.getColor(R.color.accent);
        ((ImageView) row.getChildAt(0)).setImageTintList(android.content.res.ColorStateList.valueOf(c));
        TextView t = (TextView) ((LinearLayout) row.getChildAt(1)).getChildAt(0);
        t.setTextColor(c);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        return this;
    }

    private void add(View v) {
        list.addView(v, new LinearLayout.LayoutParams(-1, -2));
        parts.add(v);
    }

    /** The highlight slides (springs) to the touched row. */
    private void glide(View row) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) hl.getLayoutParams();
        boolean first = hl.getAlpha() < 0.5f;
        lp.height = row.getHeight();
        hl.setLayoutParams(lp);
        if (first || Fx.reduced(a)) {
            hl.setTranslationY(row.getTop());
            hl.animate().alpha(1f).setDuration(150).start();
        } else {
            hl.animate().translationY(row.getTop()).setDuration(300).setInterpolator(Fx.spring()).start();
        }
    }

    /**
     * Opens next to {@code anchor}: below it, or above it when {@code above} (the #037 chip at the
     * bottom). The card grows from the anchor's side.
     */
    public void show(View anchor, boolean above, boolean alignEnd) {
        int w = (int) Math.min(300 * d, a.getResources().getDisplayMetrics().widthPixels - 24 * d);
        card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        FrameLayout host = new FrameLayout(a);
        int m = (int) (12 * d);
        host.setPadding(m, m, m, m);
        // room on screen: below (or above) the anchor; if that is too little, the whole height
        int[] at = new int[2];
        anchor.getLocationInWindow(at);
        int screenH = anchor.getRootView().getHeight();
        int room = above ? at[1] - 2 * m : screenH - (at[1] + anchor.getHeight()) - 2 * m;
        boolean whole = room < Math.min(card.getMeasuredHeight(), (int) (260 * d));
        int maxH = whole ? screenH - 2 * m : room;
        int cardH = Math.min(card.getMeasuredHeight(), Math.max((int) (120 * d), maxH));
        host.addView(card, new FrameLayout.LayoutParams(w, cardH));
        win = new PopupWindow(host, w + 2 * m, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        win.setBackgroundDrawable(new ColorDrawable(0));
        win.setOutsideTouchable(true);
        win.setClippingEnabled(true);
        int[] loc = new int[2];
        anchor.getLocationInWindow(loc);
        int sw = a.getResources().getDisplayMetrics().widthPixels;
        int x = alignEnd ? loc[0] + anchor.getWidth() - (w + 2 * m) + m : loc[0] - m;
        x = Math.max(0, Math.min(x, sw - (w + 2 * m)));
        int h = cardH + 2 * m;
        int y = above ? loc[1] - h + m / 2 : loc[1] + anchor.getHeight() - m / 2;
        // not enough room next to the anchor: keep the whole card on screen
        if (whole || y + h > screenH) y = Math.max(0, Math.min(y, screenH - h));
        card.setPivotX(alignEnd ? w - 20 * d : 30 * d);
        card.setPivotY(above ? cardH : 0);
        win.showAtLocation(anchor.getRootView(), Gravity.TOP | Gravity.START, x, Math.max(0, y));
        if (Fx.reduced(a)) return;
        card.setAlpha(0f);
        card.setScaleX(.9f);
        card.setScaleY(.9f);
        card.setTranslationY((above ? 10 : -10) * d);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0).setDuration(500).setInterpolator(Fx.spring()).start();
        for (int i = 0; i < parts.size(); i++) {
            View p = parts.get(i);
            p.setAlpha(0f);
            p.setTranslationY((above ? 8 : -6) * d);
            p.animate().alpha(1f).translationY(0).setStartDelay(70 + i * 35L).setDuration(450).setInterpolator(Fx.spring()).start();
        }
    }

    public void dismiss() {
        if (win == null || !win.isShowing()) return;
        if (Fx.reduced(a)) { win.dismiss(); return; }
        card.animate().alpha(0f).scaleX(.92f).scaleY(.92f).setDuration(200).setInterpolator(Fx.ease())
                .withEndAction(() -> { if (win.isShowing()) win.dismiss(); }).start();
    }
}
