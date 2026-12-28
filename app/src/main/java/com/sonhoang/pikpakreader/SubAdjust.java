package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.List;

/**
 * "Chỉnh phụ đề" in both players, like the iPhone app's subtitle sheet: words earlier or later (kept for this
 * subtitle of this film), the size and height of the letters (every film), and with a translation the original
 * under it and the list of names.
 */
final class SubAdjust {

    private SubAdjust() { }

    interface Host {
        /** Which subtitle of which film the offset is kept for. */
        String offsetKey();
        void offsetChanged(long ms);
        /** Size, height, letters or "both lines" changed. */
        void lookChanged();
        /** The translating engine, or null when nothing is translated. */
        AutoSub translator();
        /** A line under the offset row about what it cannot move (or null). */
        default String offsetNote() { return null; }
        /** A line under the size rows about the film's own subtitles (or null). */
        default String lookNote() { return null; }
    }

    static void show(Activity a, Host h) {
        int dp = Math.round(a.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp * 20, dp * 8, dp * 20, dp * 8);
        Handler ui = new Handler(Looper.getMainLooper());

        // what it will look like, on something like a film's picture
        SubText look = new SubText(a);
        look.setPadding(dp * 8, dp * 3, dp * 8, dp * 3);
        LinearLayout scene = new LinearLayout(a);
        scene.setGravity(Gravity.CENTER);
        scene.setMinimumHeight(dp * 84);
        scene.setPadding(dp * 6, dp * 6, dp * 6, dp * 6);
        android.graphics.drawable.GradientDrawable pic = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFFE8D3B0, 0xFF6E8FA3, 0xFF2C3440});
        pic.setCornerRadius(dp * 12);
        scene.setBackground(pic);
        scene.addView(look, new LinearLayout.LayoutParams(-2, -2));
        Runnable show = () -> {
            look.style();
            look.setTextSize(Math.min(34, 18 * SubLook.size(a) / 100f));
            look.setText("Phụ đề sẽ hiện như thế này");
        };
        show.run();
        Runnable changed = () -> { show.run(); h.lookChanged(); };

        // words earlier or later
        box.addView(head(a, "Chữ sớm hay muộn"));
        String key = h.offsetKey();
        long[] off = {SubLook.offset(a, key)};
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView now = Ui.text(a, SubLook.words(off[0]), 15, a.getColor(R.color.text));
        top.addView(now, new LinearLayout.LayoutParams(0, -2, 1));
        Button back = flat(a, "Về gốc");
        top.addView(back);
        box.addView(top);
        Runnable apply = () -> {
            SubLook.setOffset(a, key, off[0]);
            now.setText(SubLook.words(off[0]));
            back.setVisibility(off[0] == 0 ? View.INVISIBLE : View.VISIBLE);
            h.offsetChanged(off[0]);
        };
        back.setVisibility(off[0] == 0 ? View.INVISIBLE : View.VISIBLE);
        back.setOnClickListener(v -> { off[0] = 0; apply.run(); });
        LinearLayout steps = new LinearLayout(a);
        String[] labels = {"−0,5", "−0,1", "+0,1", "+0,5"};
        String[] says = {"Sớm hơn nửa giây", "Sớm hơn một phần mười giây", "Muộn hơn một phần mười giây", "Muộn hơn nửa giây"};
        long[] by = {-500, -100, 100, 500};
        for (int i = 0; i < 4; i++) {
            long d = by[i];
            Button b = flat(a, labels[i]);
            b.setContentDescription(says[i]);
            Runnable once = () -> {
                off[0] = Math.max(-SubLook.OFFSET_MOST, Math.min(SubLook.OFFSET_MOST, off[0] + d));
                apply.run();
            };
            // held down: keeps going
            Runnable[] repeat = new Runnable[1];
            repeat[0] = () -> { once.run(); ui.postDelayed(repeat[0], 120); };
            b.setOnTouchListener((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) { once.run(); ui.postDelayed(repeat[0], 450); v.setPressed(true); }
                else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    ui.removeCallbacks(repeat[0]);
                    v.setPressed(false);
                }
                return true;
            });
            steps.addView(b, new LinearLayout.LayoutParams(0, dp * 48, 1));
        }
        box.addView(steps);
        String on = h.offsetNote();
        if (on != null) box.addView(note(a, on));

        // the letters
        LinearLayout style = new LinearLayout(a);
        style.setOrientation(LinearLayout.VERTICAL);
        box.addView(style);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            style.removeAllViews();
            style.addView(head(a, "Kiểu chữ"));
            Runnable again = () -> { changed.run(); fill[0].run(); };
            int color = SubLook.color(a), at = 0;
            for (int i = 0; i < SubLook.COLORS.length; i++) if (SubLook.COLORS[i] == color) at = i;
            style.addView(row(a, "Màu", SubLook.COLOR_NAMES, SubLook.COLORS, null, at, i -> { SubLook.setColor(a, SubLook.COLORS[i]); again.run(); }));
            style.addView(row(a, "Phông", SubLook.FONT_NAMES, null, SubLook.FONTS, java.util.Arrays.asList(SubLook.FONTS).indexOf(SubLook.font(a)),
                    i -> { SubLook.setFont(a, SubLook.FONTS[i]); again.run(); }));
            style.addView(row(a, "Nét", new String[]{"Thường", "Đậm"}, null, null, SubLook.bold(a) ? 1 : 0, i -> { SubLook.setBold(a, i == 1); again.run(); }));
            style.addView(row(a, "Viền", new String[]{"Không", "Vừa", "Dày"}, null, null, SubLook.outline(a), i -> { SubLook.setOutline(a, i); again.run(); }));
            style.addView(row(a, "Đổ bóng", new String[]{"Không", "Nhẹ", "Đậm"}, null, null, SubLook.shadow(a), i -> { SubLook.setShadow(a, i); again.run(); }));
            int[] boxes = {0, 25, 50, 75, 100};
            int bx = 0;
            for (int i = 0; i < boxes.length; i++) if (SubLook.box(a) >= boxes[i]) bx = i;
            style.addView(row(a, "Nền đen", new String[]{"Không", "25%", "50%", "75%", "Đặc"}, null, null, bx, i -> { SubLook.setBox(a, boxes[i]); again.run(); }));
            Button plain = flat(a, "Về kiểu chữ thường");
            plain.setOnClickListener(v -> { SubLook.usualLetters(a); again.run(); });
            style.addView(plain);
        };
        fill[0].run();

        // size and height
        box.addView(head(a, "Cỡ và chỗ của chữ"));
        TextView sizeT = Ui.text(a, "", 15, a.getColor(R.color.text));
        box.addView(sizeT);
        SeekBar size = new SeekBar(a);
        size.setMax((SubLook.SIZE_MAX - SubLook.SIZE_MIN) / 10);
        size.setProgress((SubLook.size(a) - SubLook.SIZE_MIN) / 10);
        size.setContentDescription("Cỡ chữ");
        box.addView(size);
        TextView liftT = Ui.text(a, "", 15, a.getColor(R.color.text));
        box.addView(liftT);
        SeekBar lift = new SeekBar(a);
        lift.setMax(SubLook.LIFT_MAX / 2);
        lift.setProgress(SubLook.lift(a) / 2);
        lift.setContentDescription("Vị trí");
        box.addView(lift);
        Runnable words = () -> {
            sizeT.setText("Cỡ chữ  " + SubLook.size(a) + "%");
            int l = SubLook.lift(a);
            liftT.setText("Vị trí  " + (l == 0 ? "Sát đáy" : "Cao hơn " + l + "%"));
        };
        words.run();
        SeekBar.OnSeekBarChangeListener change = new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (!user) return;
                if (s == size) SubLook.setSize(a, SubLook.SIZE_MIN + p * 10); else SubLook.setLift(a, p * 2);
                words.run();
                changed.run();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        };
        size.setOnSeekBarChangeListener(change);
        lift.setOnSeekBarChangeListener(change);
        Button usual = flat(a, "Về cỡ và chỗ thường");
        usual.setOnClickListener(v -> {
            SubLook.setSize(a, 100);
            SubLook.setLift(a, 0);
            size.setProgress((100 - SubLook.SIZE_MIN) / 10);
            lift.setProgress(0);
            words.run();
            changed.run();
        });
        box.addView(usual);
        String ln = h.lookNote();
        if (ln != null) box.addView(note(a, ln));

        // translation
        AutoSub tr = h.translator();
        if (tr != null && tr.translates()) {
            box.addView(head(a, "Dịch"));
            Switch both = new Switch(a);
            both.setText("Hiện cả tiếng gốc");
            both.setTextSize(15);
            both.setTextColor(a.getColor(R.color.text));
            both.setChecked(SubLook.both(a));
            both.setMinHeight(dp * 48);
            both.setOnCheckedChangeListener((v, c) -> { SubLook.setBoth(a, c); h.lookChanged(); });
            box.addView(both);
            Button names = flat(a, namesLabel(a, tr.nameKey()));
            names.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            names.setOnClickListener(v -> editNames(a, tr, () -> names.setText(namesLabel(a, tr.nameKey()))));
            box.addView(names);
        }

        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        // the sample stays in sight while the rest scrolls
        LinearLayout all = new LinearLayout(a);
        all.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(dp * 20, dp * 10, dp * 20, 0);
        all.addView(scene, sl);
        all.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        new AlertDialog.Builder(a).setTitle("Chỉnh phụ đề").setView(all).setPositiveButton("Xong", null).show();
    }

    private static String namesLabel(Activity a, String key) {
        int n = NameList.load(a, key).size();
        return n == 0 ? "Bảng tên riêng" : "Bảng tên riêng (" + n + ")";
    }

    /** One name a line, "tên gốc = tên tiếng Việt"; only the lines with names that changed are translated again. */
    static void editNames(Activity a, AutoSub tr, Runnable done) {
        int dp = Math.round(a.getResources().getDisplayMetrics().density);
        String key = tr.nameKey();
        List<NameList.Name> before = NameList.load(a, key);
        EditText ed = new EditText(a);
        ed.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ed.setMinLines(5);
        ed.setGravity(Gravity.TOP | Gravity.START);
        ed.setHint("Lý Tiêu Dao = Lý Tiêu Dao\n李逍遥 = Lý Tiêu Dao");
        ed.setText(NameList.text(before));
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp * 20, dp * 4, dp * 20, 0);
        box.addView(note(a, "Mỗi dòng một tên: tên gốc trong phụ đề = tên anh muốn trong bản dịch. Dùng chung cho cả bộ phim; "
                + "phim trên web dùng chung một bảng. Dùng cho cả Gemini, Groq và Hy-MT3 trên máy."));
        box.addView(ed);
        new AlertDialog.Builder(a).setTitle("Bảng tên riêng").setView(box)
                .setPositiveButton("Lưu", (d, w) -> {
                    List<NameList.Name> after = NameList.parse(ed.getText().toString());
                    NameList.save(a, key, after);
                    tr.namesChanged(NameList.changed(before, after));
                    if (done != null) done.run();
                })
                .setNegativeButton("Huỷ", null).show();
    }

    private interface Pick { void on(int i); }

    /** A name and its choices side by side (they slide when there are many); the one in use is filled. */
    private static View row(Activity a, String name, String[] labels, int[] dots, String[] fonts, int now, Pick pick) {
        int dp = Math.round(a.getResources().getDisplayMetrics().density);
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.text(a, name, 13, a.getColor(R.color.text2)), new LinearLayout.LayoutParams(dp * 62, -2));
        LinearLayout in = new LinearLayout(a);
        View chosen = null;
        for (int i = 0; i < labels.length; i++) {
            int k = i;
            boolean on = i == now;
            TextView c = Ui.text(a, labels[i], 14, a.getColor(on ? R.color.text : R.color.text2));
            c.setGravity(Gravity.CENTER);
            c.setMinHeight(dp * 40);
            c.setPadding(dp * 12, 0, dp * 12, 0);
            if (fonts != null) c.setTypeface(SubLook.face(a, fonts[i]));
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dp * 12);
            bg.setColor(a.getColor(R.color.surface));
            bg.setStroke(on ? dp * 2 : Math.max(1, dp / 2), a.getColor(on ? R.color.accent : R.color.text2));
            c.setBackground(bg);
            if (dots != null) {
                android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
                d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                d.setColor(dots[i]);
                d.setSize(dp * 14, dp * 14);
                c.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null);
                c.setCompoundDrawablePadding(dp * 6);
            }
            c.setContentDescription(name + ": " + labels[i] + (on ? ", đang chọn" : ""));
            c.setOnClickListener(v -> { if (k != now) pick.on(k); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp * 40);
            lp.setMargins(0, dp * 4, dp * 8, dp * 4);
            in.addView(c, lp);
            if (on) chosen = c;
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(in);
        View see = chosen;
        if (see != null) hs.post(() -> hs.scrollTo(Math.max(0, see.getLeft() - dp * 40), 0));
        r.addView(hs, new LinearLayout.LayoutParams(0, -2, 1));
        return r;
    }

    private static TextView head(Activity a, String t) {
        TextView v = Ui.text(a, t, 13, a.getColor(R.color.accent));
        v.setPadding(0, Math.round(16 * a.getResources().getDisplayMetrics().density), 0, 0);
        return v;
    }

    private static TextView note(Activity a, String t) {
        TextView v = Ui.text(a, t, 12, a.getColor(R.color.text2));
        v.setPadding(0, Math.round(4 * a.getResources().getDisplayMetrics().density), 0, 0);
        return v;
    }

    private static Button flat(Activity a, String t) {
        Button b = new Button(a, null, android.R.attr.borderlessButtonStyle);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(a.getColor(R.color.accent));
        return b;
    }
}
