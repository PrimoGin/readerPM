package com.sonhoang.pikpakreader;

import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

/**
 * Giao diện Fragma for the library's poster rows (Reel Deck, Fragma UI, MIT): the posters overlap like prints on a
 * reel; the one in the middle faces you and sits on top, the others turn away, shrink and darken. A swipe snaps
 * to the next poster and the row's title counts "02 / 07". Only the look changes: taps open the film as before.
 */
final class ReelDeck {

    private ReelDeck() { }

    private static final int TAG = R.id.navTabs;   // any id of the app, used as a view tag key

    private static final class State {
        final PagerSnapHelper snap = new PagerSnapHelper();
        RecyclerView.ItemDecoration overlap;
        RecyclerView.OnScrollListener scroll;
        boolean on;
    }

    /** Turns the reel look on or off for one row (called on every bind; cheap when nothing changes). */
    static void apply(RecyclerView rv, boolean on, int cardW, TextView title, String titleText, int count) {
        State st = (State) rv.getTag(TAG);
        if (st == null) { st = new State(); rv.setTag(TAG, st); }
        if (!on) {
            if (st.on) {
                st.on = false;
                st.snap.attachToRecyclerView(null);
                if (st.overlap != null) rv.removeItemDecoration(st.overlap);
                if (st.scroll != null) rv.removeOnScrollListener(st.scroll);
                rv.setChildDrawingOrderCallback(null);
                rv.setPadding(0, rv.getPaddingTop(), 0, rv.getPaddingBottom());
                for (int i = 0; i < rv.getChildCount(); i++) reset(rv.getChildAt(i));
            }
            return;
        }
        final State s = st;
        if (!s.on) {
            s.on = true;
            rv.setClipToPadding(false);
            rv.setClipChildren(false);
            s.overlap = new RecyclerView.ItemDecoration() {
                @Override
                public void getItemOffsets(@NonNull Rect out, @NonNull View v, @NonNull RecyclerView p, @NonNull RecyclerView.State x) {
                    // the next print slides a fifth of a card under this one
                    out.set(p.getChildAdapterPosition(v) == 0 ? 0 : -Math.round(cardW * 0.2f), 0, 0, 0);
                }
            };
            rv.addItemDecoration(s.overlap);
            s.snap.attachToRecyclerView(rv);
            rv.setChildDrawingOrderCallback((n, i) -> order(rv, n, i));
            s.scroll = new RecyclerView.OnScrollListener() {
                @Override public void onScrolled(@NonNull RecyclerView r, int dx, int dy) { lay(r, cardW, title, titleText, count); }
            };
            rv.addOnScrollListener(s.scroll);
        }
        rv.post(() -> {
            int side = Math.max(0, (rv.getWidth() - cardW) / 2);
            if (rv.getPaddingLeft() != side) rv.setPadding(side, rv.getPaddingTop(), side, rv.getPaddingBottom());
            lay(rv, cardW, title, titleText, count);
        });
    }

    /** The middle poster is drawn last, so it sits over its neighbours. */
    private static int order(RecyclerView rv, int n, int i) {
        Integer[] idx = new Integer[n];
        for (int k = 0; k < n; k++) idx[k] = k;
        float mid = rv.getWidth() / 2f;
        java.util.Arrays.sort(idx, (a, b) -> Float.compare(dist(rv.getChildAt(b), mid), dist(rv.getChildAt(a), mid)));
        return idx[i];
    }

    private static float dist(View v, float mid) {
        return v == null ? 0 : Math.abs(v.getLeft() + v.getWidth() / 2f - mid);
    }

    private static void lay(RecyclerView rv, int cardW, TextView title, String titleText, int count) {
        float mid = rv.getWidth() / 2f, step = Math.max(1, cardW * 0.8f);
        boolean still = Fx.reduced(rv.getContext());
        float best = Float.MAX_VALUE;
        int bestPos = 0;
        for (int i = 0; i < rv.getChildCount(); i++) {
            View v = rv.getChildAt(i);
            float n = (v.getLeft() + v.getWidth() / 2f - mid) / step;
            float a = Math.min(2f, Math.abs(n));
            v.setCameraDistance(8000 * v.getResources().getDisplayMetrics().density);
            v.setRotationY(still ? 0 : -Math.signum(n) * Math.min(40f, a * 34f));
            v.setScaleX(1f - 0.12f * a);
            v.setScaleY(1f - 0.12f * a);
            ColorDrawable dim = new ColorDrawable(0xFF000000);
            dim.setAlpha(Math.round(Math.min(0.5f, 0.34f * a) * 255));
            v.setForeground(dim);
            if (Math.abs(n) < best) {
                best = Math.abs(n);
                bestPos = rv.getChildAdapterPosition(v);
            }
        }
        rv.invalidate();
        if (title != null && count > 1 && bestPos >= 0)
            title.setText(String.format(java.util.Locale.ROOT, "%s  ·  %02d / %02d", titleText, bestPos + 1, count));
    }

    private static void reset(View v) {
        v.setRotationY(0);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setForeground(null);
    }

    /** Width of one print for the reel look. */
    static int cardWidth(RecyclerView rv) { return Math.round(150 * rv.getResources().getDisplayMetrics().density); }
}
