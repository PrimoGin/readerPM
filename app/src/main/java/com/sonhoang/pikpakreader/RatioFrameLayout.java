package com.sonhoang.pikpakreader;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** FrameLayout whose height = width × ratio (default 1.42 = movie poster). */
public class RatioFrameLayout extends FrameLayout {

    private float ratio = 1.42f;

    public RatioFrameLayout(Context c) { super(c); }

    public RatioFrameLayout(Context c, AttributeSet a) {
        super(c, a);
        if (a != null) {
            android.content.res.TypedArray t = c.obtainStyledAttributes(a, R.styleable.RatioFrameLayout);
            ratio = t.getFloat(R.styleable.RatioFrameLayout_ratio, ratio);
            t.recycle();
        }
    }

    public void setRatio(float r) {
        ratio = r;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = Math.round(w * ratio);
        super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
    }
}
