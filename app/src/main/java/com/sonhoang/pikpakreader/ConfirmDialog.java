package com.sonhoang.pikpakreader;

// Lucian UX/UI Prompt #436 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#436
// Ported to an Android dialog: confirming a delete opens the bin's lid, drops a page in, the bin
// squashes, then the card shrinks away; cancelling just shrinks it.

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.Keyframe;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

public final class ConfirmDialog {

    private ConfirmDialog() { }

    /**
     * @param action the button's words ("Xoá", "Đăng xuất"); a delete gets the bin animation
     */
    public static void show(Activity a, String title, String message, String action, Runnable yes) {
        if (a.isFinishing()) return;
        float d = a.getResources().getDisplayMetrics().density;
        String low = action.toLowerCase(Locale.ROOT);
        boolean delete = low.contains("xoá") || low.contains("xóa") || low.contains("dọn") || low.contains("đóng");
        int danger = 0xFFE5484D;

        Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding((int) (22 * d), (int) (22 * d), (int) (22 * d), (int) (20 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(a.getColor(R.color.surface));
        bg.setStroke((int) d, a.getColor(R.color.stroke));
        bg.setCornerRadius(20 * d);
        card.setBackground(bg);

        int tileSize = (int) (60 * d), iconSize = (int) (38 * d);
        FrameLayout tile = new FrameLayout(a);
        GradientDrawable tb = new GradientDrawable();
        tb.setColor(0x26E5484D);
        tb.setCornerRadius(18 * d);
        tile.setBackground(tb);
        int off = (tileSize - iconSize) / 2;
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(iconSize, iconSize);
        ip.leftMargin = off;
        ip.topMargin = off;
        ImageView body = new ImageView(a), lid = new ImageView(a), doc = new ImageView(a);
        FrameLayout docClip = new FrameLayout(a);
        if (delete) {
            body.setImageResource(R.drawable.ic_trash_body);
            lid.setImageResource(R.drawable.ic_trash_lid);
            doc.setImageResource(R.drawable.ic_trash_doc);
            for (ImageView v : new ImageView[]{body, lid, doc}) v.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFF7D8C));
            doc.setImageTintList(null);
            doc.setAlpha(0f);
            // the page is only visible above the bin's opening (y < 10.5 of 32)
            docClip.setClipBounds(new Rect(0, 0, tileSize, off + (int) (iconSize * 10.5f / 32f)));
            docClip.addView(doc, new FrameLayout.LayoutParams(ip));
            tile.addView(docClip, new FrameLayout.LayoutParams(tileSize, tileSize));
            tile.addView(body, new FrameLayout.LayoutParams(ip));
            tile.addView(lid, new FrameLayout.LayoutParams(ip));
            lid.setPivotX(iconSize * 6f / 32f);
            lid.setPivotY(iconSize * 9.5f / 32f);
            body.setPivotX(iconSize * 16f / 32f);
            body.setPivotY(iconSize * 27f / 32f);
        } else {
            body.setImageResource(low.contains("đăng xuất") ? R.drawable.ic_logout : R.drawable.ic_info);
            body.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFF7D8C));
            int p = (int) (7 * d);
            body.setPadding(p, p, p, p);
            tile.addView(body, new FrameLayout.LayoutParams(ip));
        }
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(tileSize, tileSize);
        tl.bottomMargin = (int) (16 * d);
        card.addView(tile, tl);

        TextView t = Ui.text(a, title, 17, a.getColor(R.color.text));
        t.setTypeface(null, Typeface.BOLD);
        card.addView(t);
        if (message != null && !message.isEmpty()) {
            TextView m = Ui.text(a, message, 13, a.getColor(R.color.text2));
            m.setLineSpacing(0, 1.3f);
            m.setPadding(0, (int) (6 * d), 0, 0);
            card.addView(m);
        }
        LinearLayout btns = new LinearLayout(a);
        btns.setPadding(0, (int) (20 * d), 0, 0);
        TextView no = Ui.text(a, "Huỷ", 14, a.getColor(R.color.text));
        TextView ok = Ui.text(a, action, 14, 0xFFFFFFFF);
        for (TextView b : new TextView[]{no, ok}) {
            b.setGravity(Gravity.CENTER);
            b.setTypeface(null, Typeface.BOLD);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(12 * d);
            if (b == ok) g.setColor(danger);
            else g.setStroke((int) d, a.getColor(R.color.stroke));
            b.setBackground(g);
            Fx.press(b);
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, (int) (42 * d), 1);
        btns.addView(no, bl);
        LinearLayout.LayoutParams bl2 = new LinearLayout.LayoutParams(0, (int) (42 * d), 1);
        bl2.setMarginStart((int) (8 * d));
        btns.addView(ok, bl2);
        card.addView(btns);

        FrameLayout host = new FrameLayout(a);
        host.addView(card, new FrameLayout.LayoutParams((int) Math.min(320 * d, a.getResources().getDisplayMetrics().widthPixels - 48 * d), -2, Gravity.CENTER));
        dlg.setContentView(host);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setLayout(-1, -2);
        }
        boolean[] busy = {false};
        Runnable close = () -> {
            if (Fx.reduced(a)) { if (dlg.isShowing()) dlg.dismiss(); return; }
            card.animate().translationY(10 * d).scaleX(.92f).scaleY(.92f).alpha(0f).setDuration(320)
                    .setInterpolator(new android.view.animation.PathInterpolator(.5f, 0f, .75f, 0f))
                    .withEndAction(() -> { if (dlg.isShowing()) dlg.dismiss(); }).start();
        };
        no.setOnClickListener(v -> { if (!busy[0]) { busy[0] = true; close.run(); } });
        dlg.setOnCancelListener(x -> { });
        ok.setOnClickListener(v -> {
            if (busy[0]) return;
            busy[0] = true;
            no.animate().alpha(.45f).setDuration(200).start();
            if (!delete || Fx.reduced(a)) {
                close.run();
                v.postDelayed(yes, 200);
                return;
            }
            long dur = 1250;
            ObjectAnimator lidA = ObjectAnimator.ofPropertyValuesHolder(lid, PropertyValuesHolder.ofKeyframe(View.ROTATION,
                    Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(.22f, -38f), Keyframe.ofFloat(.58f, -38f),
                    Keyframe.ofFloat(.74f, 7f), Keyframe.ofFloat(.86f, 0f), Keyframe.ofFloat(1f, 0f)));
            float u = iconSize / 32f, base = -13.5f;
            ObjectAnimator docY = ObjectAnimator.ofPropertyValuesHolder(doc,
                    PropertyValuesHolder.ofKeyframe(View.TRANSLATION_Y,
                            Keyframe.ofFloat(0f, (base - 14) * u), Keyframe.ofFloat(.14f, (base - 14) * u),
                            Keyframe.ofFloat(.26f, (base - 12) * u), Keyframe.ofFloat(.52f, (base + 9) * u),
                            Keyframe.ofFloat(.6f, (base + 14) * u), Keyframe.ofFloat(1f, (base + 14) * u)),
                    PropertyValuesHolder.ofKeyframe(View.ROTATION,
                            Keyframe.ofFloat(0f, -8f), Keyframe.ofFloat(.26f, -4f), Keyframe.ofFloat(.52f, 0f), Keyframe.ofFloat(1f, 0f)),
                    PropertyValuesHolder.ofKeyframe(View.ALPHA,
                            Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(.14f, 0f), Keyframe.ofFloat(.26f, 1f), Keyframe.ofFloat(1f, 1f)));
            ObjectAnimator squash = ObjectAnimator.ofPropertyValuesHolder(body,
                    PropertyValuesHolder.ofKeyframe(View.SCALE_X, Keyframe.ofFloat(0f, 1f), Keyframe.ofFloat(.72f, 1f),
                            Keyframe.ofFloat(.8f, 1.07f), Keyframe.ofFloat(.9f, .97f), Keyframe.ofFloat(1f, 1f)),
                    PropertyValuesHolder.ofKeyframe(View.SCALE_Y, Keyframe.ofFloat(0f, 1f), Keyframe.ofFloat(.72f, 1f),
                            Keyframe.ofFloat(.8f, .9f), Keyframe.ofFloat(.9f, 1.04f), Keyframe.ofFloat(1f, 1f)));
            ObjectAnimator bump = ObjectAnimator.ofPropertyValuesHolder(tile, PropertyValuesHolder.ofKeyframe(View.TRANSLATION_Y,
                    Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(.74f, 0f), Keyframe.ofFloat(.8f, 2 * d),
                    Keyframe.ofFloat(.9f, -d), Keyframe.ofFloat(1f, 0f)));
            AnimatorSet set = new AnimatorSet();
            set.playTogether(lidA, docY, squash, bump);
            set.setDuration(dur);
            set.start();
            card.postDelayed(() -> { close.run(); card.postDelayed(yes, 250); }, dur + 100);
        });
        dlg.show();
        if (!Fx.reduced(a)) {
            card.setTranslationY(14 * d);
            card.setScaleX(.9f);
            card.setScaleY(.9f);
            card.setAlpha(0f);
            card.animate().translationY(0).scaleX(1f).scaleY(1f).alpha(1f).setDuration(550)
                    .setInterpolator(new android.view.animation.PathInterpolator(.3f, 1.45f, .5f, 1f)).start();
        }
    }
}
