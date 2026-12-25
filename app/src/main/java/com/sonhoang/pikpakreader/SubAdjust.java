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
        /** Size, height or "both lines" changed. */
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
                h.lookChanged();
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
            h.lookChanged();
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
        new AlertDialog.Builder(a).setTitle("Chỉnh phụ đề").setView(sv).setPositiveButton("Xong", null).show();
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
                + "phim trên web dùng chung một bảng. Gửi kèm cho Gemini và Groq (Hy-MT3 trên máy chưa dùng bảng này)."));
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
