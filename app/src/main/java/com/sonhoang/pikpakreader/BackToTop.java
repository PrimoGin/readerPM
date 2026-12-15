package com.sonhoang.pikpakreader;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/**
 * #343: once a long list has been scrolled well down, a round button floats up at the bottom
 * right; its ring fills as you go further. Tap it to fly back to the top.
 * Ported from Lucian UX/UI Prompt #343 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
 */
@SuppressLint("ViewConstructor")
public final class BackToTop extends View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
            arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Path path = new Path();
    private float progress;
    private boolean shown;

    private BackToTop(Context c) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        fill.setColor(c.getColor(R.color.surface2));
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2.5f * d);
        ring.setStrokeCap(Paint.Cap.ROUND);
        ring.setColor(c.getColor(R.color.accent));
        arrow.setStyle(Paint.Style.STROKE);
        arrow.setStrokeWidth(2.4f * d);
        arrow.setStrokeCap(Paint.Cap.ROUND);
        arrow.setStrokeJoin(Paint.Join.ROUND);
        arrow.setColor(c.getColor(R.color.text));
        setElevation(8 * d);
        setContentDescription("Lên đầu danh sách");
        setScaleX(0);
        setScaleY(0);
    }

    /** Puts the button over {@code list}, in the frame that holds it. */
    public static void attach(RecyclerView list) {
        if (!(list.getParent() instanceof ViewGroup)) return;
        ViewGroup host = (ViewGroup) list.getParent();
        // a SwipeRefreshLayout takes one child only: go one level up
        if (!(host instanceof FrameLayout) && host.getParent() instanceof FrameLayout) host = (ViewGroup) host.getParent();
        if (!(host instanceof FrameLayout) || host.findViewById(R.id.back_top) != null) return;
        float d = list.getResources().getDisplayMetrics().density;
        BackToTop b = new BackToTop(list.getContext());
        b.setId(R.id.back_top);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams((int) (46 * d), (int) (46 * d), Gravity.BOTTOM | Gravity.END);
        lp.rightMargin = (int) (16 * d);
        lp.bottomMargin = (int) (16 * d);
        host.addView(b, lp);
        b.setOnClickListener(v -> {
            RecyclerView.LayoutManager lm = list.getLayoutManager();
            if (list.computeVerticalScrollOffset() > list.getHeight() * 4 && lm != null) lm.scrollToPosition(8);
            list.smoothScrollToPosition(0);
        });
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView r, int dx, int dy) {
                int off = r.computeVerticalScrollOffset(), range = r.computeVerticalScrollRange() - r.computeVerticalScrollExtent();
                b.progress = range > 0 ? Math.min(1f, off / (float) range) : 0;
                b.invalidate();
                // sits above the floating tab bar's padding at the end of the list
                int pad = r.getPaddingBottom();
                ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) b.getLayoutParams();
                int want = Math.max((int) (16 * d), pad - (int) (8 * d));
                if (m.bottomMargin != want) { m.bottomMargin = want; b.setLayoutParams(m); }
                b.show(off > r.getHeight() * 1.5f);
            }
        });
    }

    private void show(boolean on) {
        if (on == shown) return;
        shown = on;
        setClickable(on);
        animate().scaleX(on ? 1 : 0).scaleY(on ? 1 : 0).setDuration(on ? 420 : 220)
                .setInterpolator(on ? Fx.spring() : Fx.inOut()).start();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
        c.drawCircle(w / 2, h / 2, w / 2, fill);
        float in = 2 * d;
        oval.set(in, in, w - in, h - in);
        c.drawArc(oval, -90, 360 * progress, false, ring);
        path.reset();
        path.moveTo(w / 2, h * 0.66f);
        path.lineTo(w / 2, h * 0.34f);
        path.moveTo(w / 2 - 6 * d, h * 0.34f + 6 * d);
        path.lineTo(w / 2, h * 0.34f);
        path.lineTo(w / 2 + 6 * d, h * 0.34f + 6 * d);
        c.drawPath(path, arrow);
    }
}
