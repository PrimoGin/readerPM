package com.sonhoang.pikpakreader;

// Lucian UX/UI Prompt #039 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#039
// Ported to an Android view: a segmented control whose filled pill springs to the chosen tab.

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class PillTabs extends FrameLayout {

    public interface OnPick { void pick(int index); }

    private final View pill;
    private final LinearLayout row;
    private final List<TextView> tabs = new ArrayList<>();
    private int current = -1;
    private OnPick onPick;
    private final int on, off;

    public PillTabs(Context c, String[] labels, int accent) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        on = 0xFFFFFFFF;
        off = c.getColor(R.color.text2);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(c.getColor(R.color.surface));
        bg.setCornerRadius(999);
        setBackground(bg);
        int p = (int) (3 * d);
        setPadding(p, p, p, p);
        pill = new View(c);
        GradientDrawable pb = new GradientDrawable();
        pb.setColor(accent);
        pb.setCornerRadius(999);
        pill.setBackground(pb);
        // a fixed height: a plain View asked to match a wrap-content parent would take all the room
        addView(pill, new LayoutParams(0, (int) (34 * d)));
        row = new LinearLayout(c);
        addView(row, new LayoutParams(-1, (int) (34 * d)));
        for (int i = 0; i < labels.length; i++) {
            TextView t = new TextView(c);
            t.setText(labels[i]);
            t.setTextSize(13);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setTextColor(off);
            final int k = i;
            t.setOnClickListener(v -> select(k, true));
            row.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
            tabs.add(t);
        }
        addOnLayoutChangeListener((v, l, tp, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol && current >= 0) place(false);
        });
    }

    public void setOnPick(OnPick p) { onPick = p; }

    public int current() { return current; }

    public void select(int i, boolean user) {
        if (i == current) return;
        boolean animate = current >= 0;
        current = i;
        for (int k = 0; k < tabs.size(); k++) {
            TextView t = tabs.get(k);
            t.animate().cancel();
            t.setTextColor(k == i ? on : off);
            t.setTypeface(null, k == i ? Typeface.BOLD : Typeface.NORMAL);
        }
        if (getWidth() > 0) place(animate);
        else post(() -> place(false));
        if (user && onPick != null) onPick.pick(i);
    }

    private void place(boolean animate) {
        if (current < 0 || current >= tabs.size()) return;
        TextView t = tabs.get(current);
        if (t.getWidth() == 0) { post(() -> place(false)); return; }
        float x = t.getLeft();
        int w = t.getWidth();
        LayoutParams lp = (LayoutParams) pill.getLayoutParams();
        if (!animate || Fx.reduced(getContext())) {
            lp.width = w;
            pill.setLayoutParams(lp);
            pill.setTranslationX(x);
            return;
        }
        // #416: the leading edge runs ahead, the trailing edge catches up, so the pill stretches
        // then settles. Lucian UX/UI Prompt #416 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#416
        float fromL = pill.getTranslationX(), fromR = fromL + lp.width;
        float toL = x, toR = x + w;
        boolean right = toL > fromL;
        if (leftAnim != null) leftAnim.cancel();
        if (rightAnim != null) rightAnim.cancel();
        android.view.animation.PathInterpolator jelly = new android.view.animation.PathInterpolator(.3f, 1.25f, .45f, 1f);
        edgeL = fromL;
        edgeR = fromR;
        leftAnim = Fx.anim(fromL, toL, right ? 620 : 380, jelly, a -> { edgeL = (float) a.getAnimatedValue(); applyEdges(); });
        rightAnim = Fx.anim(fromR, toR, right ? 380 : 620, jelly, a -> { edgeR = (float) a.getAnimatedValue(); applyEdges(); });
    }

    private android.animation.ValueAnimator leftAnim, rightAnim;
    private float edgeL, edgeR;

    private void applyEdges() {
        LayoutParams l2 = (LayoutParams) pill.getLayoutParams();
        l2.width = Math.max(1, (int) (edgeR - edgeL));
        pill.setLayoutParams(l2);
        pill.setTranslationX(edgeL);
    }
}
