package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * #061: a picture grows out of its thumbnail to fill the screen; tap it (or Back) and it shrinks
 * back into the same place. The sharp copy loads while it grows. Long-press opens the full viewer.
 * Ported from Lucian UX/UI Prompt #061 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
 */
public final class Lightbox {
    public interface Loader { void into(ImageView big); }

    private Lightbox() { }

    public static void show(Activity a, ImageView from, Loader sharp, Runnable longPress) {
        if (!(a.getWindow().getDecorView() instanceof ViewGroup)) return;
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        FrameLayout box = new FrameLayout(a);
        box.setBackgroundColor(0xFF000000);
        box.setAlpha(0f);
        ImageView big = new ImageView(a);
        big.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Drawable thumb = from.getDrawable();
        if (thumb != null && thumb.getConstantState() != null) big.setImageDrawable(thumb.getConstantState().newDrawable().mutate());
        else big.setImageDrawable(thumb);
        box.addView(big, new FrameLayout.LayoutParams(-1, -1));
        decor.addView(box, new FrameLayout.LayoutParams(-1, -1));
        box.setClickable(true);

        int[] p = new int[2], q = new int[2];
        Runnable[] close = new Runnable[1];
        box.post(() -> {
            from.getLocationInWindow(p);
            decor.getLocationInWindow(q);
            float sx = from.getWidth() / (float) Math.max(1, box.getWidth()), sy = from.getHeight() / (float) Math.max(1, box.getHeight());
            float s = Math.max(sx, sy);
            float tx = p[0] - q[0] + from.getWidth() / 2f - box.getWidth() / 2f;
            float ty = p[1] - q[1] + from.getHeight() / 2f - box.getHeight() / 2f;
            boolean calm = Fx.reduced(a);
            from.setVisibility(View.INVISIBLE);
            big.setScaleX(s);
            big.setScaleY(s);
            big.setTranslationX(tx);
            big.setTranslationY(ty);
            box.animate().alpha(1f).setDuration(calm ? 0 : 300).start();
            box.setAlpha(1f);
            box.setBackgroundColor(0);
            android.animation.ValueAnimator bg = android.animation.ValueAnimator.ofInt(0, 255);
            bg.setDuration(calm ? 0 : 320);
            bg.addUpdateListener(v -> box.setBackgroundColor(((int) v.getAnimatedValue()) << 24));
            bg.start();
            big.animate().scaleX(1).scaleY(1).translationX(0).translationY(0)
                    .setDuration(calm ? 0 : 450).setInterpolator(Fx.ease()).start();
            if (sharp != null) sharp.into(big);
            close[0] = () -> {
                if (box.getTag() != null) return;
                box.setTag("closing");
                android.animation.ValueAnimator out = android.animation.ValueAnimator.ofInt(255, 0);
                out.setDuration(calm ? 0 : 300);
                out.addUpdateListener(v -> box.setBackgroundColor(((int) v.getAnimatedValue()) << 24));
                out.start();
                big.animate().scaleX(s).scaleY(s).translationX(tx).translationY(ty)
                        .setDuration(calm ? 0 : 380).setInterpolator(Fx.ease())
                        .withEndAction(() -> {
                            from.setVisibility(View.VISIBLE);
                            decor.removeView(box);
                        }).start();
            };
        });
        box.setOnClickListener(v -> { if (close[0] != null) close[0].run(); });
        if (longPress != null) box.setOnLongClickListener(v -> {
            if (close[0] != null) close[0].run();
            longPress.run();
            return true;
        });
        // Back closes the picture, not the screen
        if (a instanceof androidx.activity.ComponentActivity) {
            androidx.activity.OnBackPressedCallback cb = new androidx.activity.OnBackPressedCallback(true) {
                @Override public void handleOnBackPressed() {
                    setEnabled(false);
                    if (close[0] != null) close[0].run();
                }
            };
            ((androidx.activity.ComponentActivity) a).getOnBackPressedDispatcher().addCallback(cb);
            box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { }
                @Override public void onViewDetachedFromWindow(View v) { cb.remove(); }
            });
        }
    }
}
