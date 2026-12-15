package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/**
 * #459: a black pill at the top of the screen that swells to tell something finished (a download
 * on the phone, on PikPak or on the NAS), then shrinks back. Shows over whichever screen of the
 * app is open; when the app is in the background the notification does the job alone.
 * Ported from Lucian UX/UI Prompt #459 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/
 */
public final class Island {
    private static WeakReference<Activity> top = new WeakReference<>(null);
    private static WeakReference<View> showing = new WeakReference<>(null);

    private Island() { }

    /** Remembers the screen in front (called once from App). */
    public static void install(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) { top = new WeakReference<>(a); }
            @Override public void onActivityPaused(Activity a) { if (top.get() == a) top = new WeakReference<>(null); }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    /** The screen in front, or null when the app is in the background. */
    public static Activity front() { return top.get(); }

    /** From any thread. */
    public static void show(String text, boolean ok) {
        App.MAIN.post(() -> {
            Activity a = top.get();
            if (a == null || a.isFinishing() || !(a.getWindow().getDecorView() instanceof ViewGroup)) return;
            View old = showing.get();
            if (old != null && old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
            pill(a, text, ok);
        });
    }

    private static void pill(Activity a, String text, boolean ok) {
        float d = a.getResources().getDisplayMetrics().density;
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        LinearLayout p = new LinearLayout(a);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setPadding((int) (14 * d), 0, (int) (18 * d), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF000000);
        bg.setCornerRadius(22 * d);
        p.setBackground(bg);
        p.setElevation(12 * d);
        TextView icon = new TextView(a);
        icon.setText(ok ? "✓" : "!");
        icon.setTextColor(ok ? 0xFF35D07F : 0xFFFF6B6B);
        icon.setTextSize(15);
        icon.setTypeface(null, android.graphics.Typeface.BOLD);
        p.addView(icon);
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(13);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        t.setPadding((int) (8 * d), 0, 0, 0);
        p.addView(t);
        int barTop = 0;
        int id = a.getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (id > 0) barTop = a.getResources().getDimensionPixelSize(id);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (44 * d),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = barTop + (int) (6 * d);
        lp.leftMargin = lp.rightMargin = (int) (24 * d);
        decor.addView(p, lp);
        showing = new WeakReference<>(p);
        p.setOnClickListener(v -> hide(p));
        if (Fx.reduced(a)) {
            p.postDelayed(() -> hide(p), 3000);
            return;
        }
        // grows out of a small pill: wider first, then the words fade in
        p.setScaleX(0.3f);
        p.setScaleY(0.65f);
        t.setAlpha(0f);
        icon.setAlpha(0f);
        p.animate().scaleX(1f).scaleY(1f).setDuration(550).setInterpolator(Fx.spring()).start();
        t.animate().alpha(1f).setStartDelay(220).setDuration(200).start();
        icon.animate().alpha(1f).setStartDelay(160).setDuration(200).start();
        p.postDelayed(() -> hide(p), 3200);
    }

    private static void hide(View p) {
        if (!(p.getParent() instanceof ViewGroup)) return;
        p.animate().scaleX(0.3f).scaleY(0.6f).alpha(0f).setDuration(320).setInterpolator(Fx.inOut())
                .withEndAction(() -> { if (p.getParent() instanceof ViewGroup) ((ViewGroup) p.getParent()).removeView(p); })
                .start();
    }
}
