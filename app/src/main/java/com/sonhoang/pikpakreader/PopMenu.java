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
        // rows fade at an edge with more behind it: in a low window nothing else says that the menu goes on
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength((int) (36 * d));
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

    /** A few words in small letters, as many lines as they need. */
    public PopMenu note(String text) {
        if (text == null || text.isEmpty()) return this;
        TextView t = Ui.text(a, text, 12, a.getColor(R.color.text2));
        t.setPadding((int) (12 * d), (int) (6 * d), (int) (12 * d), (int) (8 * d));
        add(t);
        return this;
    }

    /** A row that opens a page of this menu ({@code fill} puts its rows in); {@code value}: what is chosen there now. */
    public PopMenu page(int icon, String title, String value, Runnable fill) {
        item(icon, 0, title, null, false, false, null);
        LinearLayout row = (LinearLayout) rows.get(rows.size() - 1);
        // the value takes the room the title leaves, and is cut when there is too little
        row.getChildAt(1).setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        TextView v = Ui.text(a, value == null ? "" : value, 12, a.getColor(R.color.text2));
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.END);
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(0, -2, 1);
        vl.setMarginStart((int) (10 * d));
        row.addView(v, vl);
        ImageView go = new ImageView(a);
        go.setImageResource(R.drawable.ic_chevron_right);
        go.setImageTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.text2)));
        row.addView(go, new LinearLayout.LayoutParams((int) (18 * d), (int) (18 * d)));
        row.setOnClickListener(x -> turn(fill));
        return this;
    }

    /** The first row of a page: back to the one before. */
    public PopMenu back(String title, Runnable fill) {
        item(R.drawable.ic_arrow_back, 0, title, null, false, false, null);
        LinearLayout row = (LinearLayout) rows.get(rows.size() - 1);
        ((TextView) ((LinearLayout) row.getChildAt(1)).getChildAt(0)).setTypeface(null, Typeface.BOLD);
        row.setContentDescription("Quay lại, " + title);
        row.setOnClickListener(x -> turn(fill));
        return divider();
    }

    private void turn(Runnable fill) {
        if (win == null || !win.isShowing()) return;
        list.removeAllViews();
        parts.clear();
        rows.clear();
        hl.animate().cancel();
        hl.setAlpha(0f);
        fill.run();
        scroll.scrollTo(0, 0);
        int[] p = place();
        ViewGroup.LayoutParams lp = card.getLayoutParams();
        lp.height = p[2];
        card.setLayoutParams(lp);
        win.update(p[0], p[1], -1, -1);
        if (Fx.reduced(a)) return;
        list.setAlpha(0f);
        list.animate().alpha(1f).setDuration(180).start();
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

    private View anchor;
    private boolean above, alignEnd;

    private int width() { return (int) Math.min(300 * d, a.getResources().getDisplayMetrics().widthPixels - 24 * d); }

    /** Lower rows, so more of them fit; gives the card's new height. */
    private int tighter(int w) {
        for (View r : rows) {
            r.setMinimumHeight((int) (38 * d));
            r.setPadding(r.getPaddingLeft(), (int) (2 * d), r.getPaddingRight(), (int) (2 * d));
        }
        card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return card.getMeasuredHeight();
    }

    /** Where the window goes and how tall the card is for the rows it has now: x, y, height. */
    private int[] place() {
        int w = width(), m = (int) (12 * d);
        card.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int want = card.getMeasuredHeight();
        // room on screen: below (or above) the anchor; if that is too little, the whole height
        int[] loc = new int[2];
        anchor.getLocationInWindow(loc);
        int screenH = anchor.getRootView().getHeight();
        int room = above ? loc[1] - 2 * m : screenH - (loc[1] + anchor.getHeight()) - 2 * m;
        if (want > room) want = tighter(w);     // a phone lying down
        boolean whole = room < Math.min(want, (int) (260 * d)) || want > room && want <= screenH - 2 * m;
        int maxH = whole ? screenH - 2 * m : room;
        int cardH = Math.min(want, Math.max((int) (120 * d), maxH));
        int sw = a.getResources().getDisplayMetrics().widthPixels;
        int x = alignEnd ? loc[0] + anchor.getWidth() - (w + 2 * m) + m : loc[0] - m;
        x = Math.max(0, Math.min(x, sw - (w + 2 * m)));
        int h = cardH + 2 * m;
        int y = above ? loc[1] - h + m / 2 : loc[1] + anchor.getHeight() - m / 2;
        // not enough room next to the anchor: keep the whole card on screen
        if (whole || y + h > screenH) y = Math.max(0, Math.min(y, screenH - h));
        return new int[]{x, Math.max(0, y), cardH};
    }

    /**
     * Opens next to {@code anchor}: below it, or above it when {@code above} (the #037 chip at the
     * bottom). The card grows from the anchor's side.
     */
    public void show(View anchor, boolean above, boolean alignEnd) {
        this.anchor = anchor;
        this.above = above;
        this.alignEnd = alignEnd;
        int w = width(), m = (int) (12 * d);
        int[] p = place();
        FrameLayout host = new FrameLayout(a);
        host.setPadding(m, m, m, m);
        host.addView(card, new FrameLayout.LayoutParams(w, p[2]));
        win = new PopupWindow(host, w + 2 * m, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        win.setBackgroundDrawable(new ColorDrawable(0));
        win.setOutsideTouchable(true);
        win.setClippingEnabled(true);
        card.setPivotX(alignEnd ? w - 20 * d : 30 * d);
        card.setPivotY(above ? p[2] : 0);
        win.showAtLocation(anchor.getRootView(), Gravity.TOP | Gravity.START, p[0], p[1]);
        if (Fx.reduced(a)) return;
        card.setAlpha(0f);
        card.setScaleX(.9f);
        card.setScaleY(.9f);
        card.setTranslationY((above ? 10 : -10) * d);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0).setDuration(500).setInterpolator(Fx.spring()).start();
        for (int i = 0; i < parts.size(); i++) {
            View part = parts.get(i);
            part.setAlpha(0f);
            part.setTranslationY((above ? 8 : -6) * d);
            part.animate().alpha(1f).translationY(0).setStartDelay(70 + i * 35L).setDuration(450).setInterpolator(Fx.spring()).start();
        }
    }

    public void dismiss() {
        if (win == null || !win.isShowing()) return;
        if (Fx.reduced(a)) { win.dismiss(); return; }
        card.animate().alpha(0f).scaleX(.92f).scaleY(.92f).setDuration(200).setInterpolator(Fx.ease())
                .withEndAction(() -> { if (win.isShowing()) win.dismiss(); }).start();
    }
}
