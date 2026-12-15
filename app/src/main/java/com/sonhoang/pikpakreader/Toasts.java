package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * #070 / #435: short messages that spring up from the bottom; a new one goes in front and the
 * earlier ones tuck behind it, smaller. A thin bar shows how long each stays; tap one to close it.
 * Ported from Lucian UX/UI Prompt #070, #435 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
 */
public final class Toasts {
    private static final long LIFE = 3400;

    private Toasts() { }

    public static void show(Activity a, String msg) {
        if (a == null || a.isFinishing() || msg == null) return;
        if (!(a.getWindow().getDecorView() instanceof ViewGroup)) return;
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        float d = a.getResources().getDisplayMetrics().density;
        FrameLayout host = decor.findViewById(R.id.toast_host);
        if (host == null) {
            host = new FrameLayout(a);
            host.setId(R.id.toast_host);
            host.setClipChildren(false);
            host.setClipToPadding(false);
            decor.addView(host, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        }
        // above the tab bar when the screen has one, else above the system bar
        View nav = a.findViewById(R.id.navBox);
        int bottom = nav != null && nav.isShown() && nav.getTranslationY() < 1 ? nav.getHeight() - (int) (10 * d) : (int) (24 * d);
        int id = a.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        if (!(nav != null && nav.isShown()) && id > 0) bottom += a.getResources().getDimensionPixelSize(id);
        host.setPadding((int) (14 * d), 0, (int) (14 * d), bottom);

        String low = msg.toLowerCase(Locale.ROOT);
        boolean bad = low.contains("lỗi") || low.contains("không ") || low.startsWith("hãy") || low.contains("thất bại");
        FrameLayout card = new FrameLayout(a);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(a.getColor(R.color.surface2));
        bg.setCornerRadius(14 * d);
        bg.setStroke(Math.max(1, (int) d), a.getColor(R.color.stroke));
        card.setBackground(bg);
        card.setElevation(10 * d);
        card.setClipToOutline(true);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) (12 * d), (int) (11 * d), (int) (14 * d), (int) (13 * d));
        TextView dot = new TextView(a);
        dot.setText(bad ? "!" : "✓");
        dot.setGravity(Gravity.CENTER);
        dot.setTextColor(0xFFFFFFFF);
        dot.setTextSize(12);
        dot.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable db = new GradientDrawable();
        db.setShape(GradientDrawable.OVAL);
        db.setColor(bad ? a.getColor(R.color.danger) : 0xFF2BB673);
        dot.setBackground(db);
        row.addView(dot, new LinearLayout.LayoutParams((int) (22 * d), (int) (22 * d)));
        TextView t = new TextView(a);
        t.setText(msg);
        t.setTextColor(a.getColor(R.color.text));
        t.setTextSize(14);
        t.setMaxLines(4);
        t.setPadding((int) (10 * d), 0, 0, 0);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(row);
        View timer = new View(a);
        timer.setBackgroundColor(a.getColor(R.color.accent));
        timer.setPivotX(0);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, Math.max(2, (int) (2 * d)), Gravity.BOTTOM);
        tl.leftMargin = tl.rightMargin = (int) (12 * d);
        tl.bottomMargin = (int) (4 * d);
        card.addView(timer, tl);

        final FrameLayout h = host;
        h.addView(card, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        card.setOnClickListener(v -> remove(h, card));
        boolean calm = Fx.reduced(a);
        card.setTranslationY(calm ? 0 : 90 * d);
        card.setAlpha(calm ? 1 : 0);
        card.animate().translationY(0).alpha(1).setDuration(450).setInterpolator(Fx.spring()).start();
        timer.animate().scaleX(0).setDuration(LIFE).setInterpolator(new android.view.animation.LinearInterpolator()).start();
        layout(h, d);
        card.postDelayed(() -> remove(h, card), LIFE);
    }

    private static void layout(FrameLayout h, float d) {
        List<View> cards = new ArrayList<>();
        for (int i = h.getChildCount() - 1; i >= 0; i--) cards.add(h.getChildAt(i));   // newest first
        for (int i = 0; i < cards.size(); i++) {
            View c = cards.get(i);
            if (i == 0) continue;
            c.animate().translationY(-10 * d * i).scaleX(1 - 0.06f * i).scaleY(1 - 0.06f * i)
                    .alpha(i > 2 ? 0 : 1).setDuration(380).setInterpolator(Fx.spring()).start();
        }
    }

    private static void remove(FrameLayout h, View card) {
        if (card.getParent() != h || card.getTag() != null) return;
        card.setTag("gone");
        float d = card.getResources().getDisplayMetrics().density;
        card.animate().alpha(0).translationY(card.getTranslationY() + 16 * d).setDuration(260)
                .withEndAction(() -> { h.removeView(card); layout(h, d); }).start();
    }
}
