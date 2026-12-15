package com.sonhoang.pikpakreader;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

/**
 * List gestures shared by the screens:
 * #085 pull down to refresh, #071 swipe a row left to delete (the trash grows as you pull).
 * Ported from Lucian UX/UI Prompt #085, #071 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
 */
public final class ListFx {
    public interface OnRefresh { void refresh(SwipeRefreshLayout s); }
    public interface OnSwipe { void swiped(int position); }
    public interface CanSwipe { boolean can(int position); }

    private ListFx() { }

    /** Wraps {@code list} (in place) so pulling it down refreshes; call s.setRefreshing(false) when done. */
    public static SwipeRefreshLayout pull(RecyclerView list, OnRefresh r) {
        ViewGroup parent = (ViewGroup) list.getParent();
        if (parent instanceof SwipeRefreshLayout) return (SwipeRefreshLayout) parent;
        int at = parent.indexOfChild(list);
        ViewGroup.LayoutParams lp = list.getLayoutParams();
        parent.removeView(list);
        SwipeRefreshLayout s = new SwipeRefreshLayout(list.getContext());
        s.addView(list, new ViewGroup.LayoutParams(-1, -1));
        parent.addView(s, at, lp);
        style(s);
        s.setOnRefreshListener(() -> r.refresh(s));
        return s;
    }

    public static void style(SwipeRefreshLayout s) {
        s.setColorSchemeColors(s.getContext().getColor(R.color.accent));
        s.setProgressBackgroundColorSchemeColor(s.getContext().getColor(R.color.surface2));
        s.setSlingshotDistance(Math.round(110 * s.getResources().getDisplayMetrics().density));
    }

    /** Swipe left to delete; the row's own undo (a snackbar) is the caller's. */
    public static void swipeToDelete(RecyclerView list, CanSwipe can, OnSwipe done) {
        float d = list.getResources().getDisplayMetrics().density;
        Paint red = new Paint(Paint.ANTI_ALIAS_FLAG);
        red.setColor(list.getContext().getColor(R.color.danger));
        Drawable trash = list.getContext().getDrawable(R.drawable.ic_delete);
        if (trash != null) trash = trash.mutate();
        final Drawable icon = trash;
        if (icon != null) icon.setTint(0xFFFFFFFF);
        RectF r = new RectF();
        new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            @Override public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder a, @NonNull RecyclerView.ViewHolder b) { return false; }

            @Override public int getSwipeDirs(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder h) {
                int p = h.getBindingAdapterPosition();
                return p >= 0 && can.can(p) ? ItemTouchHelper.LEFT : 0;
            }

            @Override public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder h) { return 0.4f; }

            @Override public void onSwiped(@NonNull RecyclerView.ViewHolder h, int dir) {
                int p = h.getBindingAdapterPosition();
                if (p >= 0) done.swiped(p);
            }

            @Override
            public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder h,
                                    float dx, float dy, int state, boolean active) {
                View v = h.itemView;
                if (dx < 0) {
                    r.set(v.getRight() + dx, v.getTop() + 2 * d, v.getRight(), v.getBottom() - 2 * d);
                    c.drawRoundRect(r, 14 * d, 14 * d, red);
                    if (icon != null) {
                        // the bin grows as the row is pulled further
                        float k = Math.min(1.6f, 1f + (-dx) / (v.getWidth() * 0.6f));
                        int s = Math.round(22 * d * k), cx = Math.round(v.getRight() - 34 * d), cy = (v.getTop() + v.getBottom()) / 2;
                        icon.setBounds(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
                        icon.setAlpha((int) Math.min(255, -dx * 2));
                        icon.draw(c);
                    }
                }
                super.onChildDraw(c, rv, h, dx, dy, state, active);
            }
        }).attachToRecyclerView(list);
    }
}
