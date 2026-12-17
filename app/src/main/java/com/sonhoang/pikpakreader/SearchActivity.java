package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Search every movie the app has seen: code, title, actor, tag (accents ignored). Returns the chosen movie. */
public class SearchActivity extends AppCompatActivity implements BrowseAdapter.Listener {

    private EditText input;
    private TextView status;
    private BrowseAdapter adapter;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int seq;
    private LinearLayout actorBox, emptyBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 8));
        LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable fb = new GradientDrawable();
        fb.setColor(getColor(R.color.surface2));
        fb.setStroke(Ui.dp(this, 1.5f), getColor(R.color.accent));
        fb.setCornerRadius(Ui.dp(this, 22));
        field.setBackground(fb);
        field.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 6), 0);
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_search);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.text2)));
        field.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        input = new EditText(this);
        input.setHint("Mã phim, tên, diễn viên, tag…");
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setBackground(null);
        input.setTextColor(getColor(R.color.text));
        input.setHintTextColor(getColor(R.color.text2));
        input.setTextSize(15);
        input.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
        field.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(field, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1));
        TextView cancel = Ui.text(this, "Huỷ", 15, getColor(R.color.accent));
        cancel.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        cancel.setOnClickListener(v -> finish());
        bar.addView(cancel);
        root.addView(bar);

        status = Ui.text(this, "", 12, getColor(R.color.text2));
        status.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 6));
        root.addView(status);
        actorBox = new LinearLayout(this);
        actorBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(actorBox);
        emptyBox = new LinearLayout(this);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyBox.setVisibility(View.GONE);
        root.addView(emptyBox);

        RecyclerView list = new RecyclerView(this);
        list.setClipToPadding(false);
        list.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), Ui.dp(this, 24));
        adapter = new BrowseAdapter(this, this);
        adapter.setGrid(true);
        int wdp = getResources().getConfiguration().screenWidthDp;
        int cardCols = Math.max(3, wdp / 125), tileCols = Math.max(2, wdp / 190);
        GridLayoutManager lm = new GridLayoutManager(this, cardCols * tileCols);
        lm.setSpanSizeLookup(adapter.spans(cardCols, tileCols));
        list.setLayoutManager(lm);
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        // #274: the field grows out of the magnifier
        if (!Fx.reduced(this)) field.post(() -> {
            int full = field.getWidth(), small = Ui.dp(this, 46);
            if (full <= small) return;
            LinearLayout.LayoutParams fl = (LinearLayout.LayoutParams) field.getLayoutParams();
            input.setAlpha(0f);
            cancel.setAlpha(0f);
            Fx.anim(small, full, 520, Fx.spring(), a -> {
                fl.weight = 0;
                fl.width = Math.round((float) a.getAnimatedValue());
                field.setLayoutParams(fl);
            }).addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator an) {
                    fl.weight = 1;
                    fl.width = 0;
                    field.setLayoutParams(fl);
                }
            });
            input.animate().alpha(1f).setStartDelay(180).setDuration(220).start();
            cancel.animate().alpha(1f).setStartDelay(240).setDuration(220).start();
        });

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) {
                handler.removeCallbacksAndMessages(null);
                handler.postDelayed(() -> run(e.toString()), 250);
            }
        });
        input.setOnEditorActionListener((v, id, ev) -> { remember(input.getText().toString()); hideKeyboard(); return true; });
        String q = getIntent().getStringExtra("q");
        if (q != null) { input.setText(q); input.setSelection(q.length()); }
        else run("");
        input.requestFocus();
        if (q == null) input.postDelayed(() -> ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .showSoftInput(input, 0), 200);
    }

    private void hideKeyboard() {
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private List<String> recent() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(getSharedPreferences("settings", MODE_PRIVATE).getString("search_recent", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        } catch (Exception ignored) { }
        return out;
    }

    private void remember(String q) {
        q = q.trim();
        if (q.length() < 2) return;
        List<String> r = recent();
        r.remove(q);
        r.add(0, q);
        JSONArray a = new JSONArray();
        for (int i = 0; i < r.size() && i < 10; i++) a.put(r.get(i));
        getSharedPreferences("settings", MODE_PRIVATE).edit().putString("search_recent", a.toString()).apply();
    }

    private void run(String query) {
        final int my = ++seq;
        String q = query.trim();
        if (q.isEmpty()) {
            actorBox.removeAllViews();
            emptyBox.setVisibility(View.GONE);
            List<Object> top = new ArrayList<>();
            List<String> r = recent();
            if (!r.isEmpty()) {
                top.add("Tìm gần đây");
                BrowseAdapter.Chips chips = new BrowseAdapter.Chips();
                for (String s : r) chips.add(s, () -> input.setText(s));
                top.add(chips);
            }
            adapter.submit(top, new ArrayList<>(), false);
            // the index can hold 20 000 movies: read it off the UI thread (the first time it is parsed from disk)
            App.bg(() -> MovieIndex.size(this), n -> {
                if (my != seq) return;
                status.setText("Tìm trong " + n + " phim app đã thấy. Mở thêm thư mục hoặc dùng "
                        + "\"Lấy thông tin phim cả thư mục\" để app biết nhiều phim hơn.");
            }, e -> { });
            return;
        }
        App.bg(() -> MovieIndex.search(this, q, 300), hits -> {
            if (my != seq) return;
            List<Object> top = new ArrayList<>();
            LinkedHashMap<String, Integer> actors = MovieIndex.actors(hits, q);
            showActors(actors, q);
            List<Library.Entry> entries = new ArrayList<>();
            for (MovieIndex.Hit h : hits) entries.add(h.entry);
            if (!entries.isEmpty()) top.add("Phim · " + entries.size());
            adapter.submit(top, entries, false);
            status.setText("");
            if (entries.isEmpty()) loosen(q, my); else emptyBox.setVisibility(View.GONE);
        }, e -> status.setText(App.errorText(e)));
    }

    // ---- actors as rows: picture letter, name, how many movies ------------------------------------

    private void showActors(LinkedHashMap<String, Integer> actors, String q) {
        actorBox.removeAllViews();
        if (actors.isEmpty()) return;
        TextView h = Ui.text(this, "Diễn viên", 13, getColor(R.color.text2));
        h.setPadding(Ui.dp(this, 18), Ui.dp(this, 4), 0, Ui.dp(this, 2));
        actorBox.addView(h);
        int n = 0;
        for (Map.Entry<String, Integer> a : actors.entrySet()) {
            if (n++ >= 3) break;
            String name = a.getKey();
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this, 16), Ui.dp(this, 7), Ui.dp(this, 16), Ui.dp(this, 7));
            row.setBackgroundResource(android.R.drawable.list_selector_background);
            TextView av = Ui.text(this, name.substring(0, 1).toUpperCase(java.util.Locale.ROOT), 17, getColor(R.color.text));
            av.setGravity(Gravity.CENTER);
            av.setTypeface(null, android.graphics.Typeface.BOLD);
            GradientDrawable ab = new GradientDrawable();
            ab.setShape(GradientDrawable.OVAL);
            ab.setColor(getColor(R.color.surface2));
            av.setBackground(ab);
            row.addView(av, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
            LinearLayout txt = new LinearLayout(this);
            txt.setOrientation(LinearLayout.VERTICAL);
            txt.setPadding(Ui.dp(this, 12), 0, 0, 0);
            TextView nm = Ui.text(this, name, 15, getColor(R.color.text));
            nm.setTypeface(null, android.graphics.Typeface.BOLD);
            txt.addView(nm);
            txt.addView(Ui.text(this, a.getValue() + " phim app đã thấy", 12, getColor(R.color.text2)));
            row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(Ui.text(this, "›", 20, getColor(R.color.text2)));
            row.setOnClickListener(v -> {
                if (name.equalsIgnoreCase(q)) return;
                input.setText(name);
                input.setSelection(name.length());
                remember(name);
            });
            actorBox.addView(row);
        }
    }

    // ---- #092: nothing found, so offer looser searches that do find something ----------------------
    // Ported from Lucian UX/UI Prompt #092 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/

    private static List<String> looser(String q) {
        List<String> out = new ArrayList<>();
        String t = q.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^([a-z]{2,6})\\s*-?\\s*0*(\\d{2,5})$").matcher(t);
        if (m.find()) {
            out.add(m.group(1).toUpperCase(java.util.Locale.ROOT) + "-" + m.group(2));
            out.add(m.group(1).toUpperCase(java.util.Locale.ROOT));
        }
        String[] words = t.split("\\s+");
        if (words.length > 1) {
            out.add(String.join(" ", java.util.Arrays.copyOf(words, words.length - 1)));
            for (String w : words) if (w.length() >= 3) out.add(w);
        }
        if (t.length() >= 5 && words.length == 1 && out.isEmpty()) out.add(t.substring(0, t.length() - 1));
        List<String> uniq = new ArrayList<>();
        for (String s : out) if (!s.equalsIgnoreCase(t) && !uniq.contains(s)) uniq.add(s);
        return uniq;
    }

    private void loosen(String q, int my) {
        App.bg(() -> {
            LinkedHashMap<String, Integer> found = new LinkedHashMap<>();
            for (String v : looser(q)) {
                int n = MovieIndex.search(this, v, 300).size();
                if (n > 0) found.put(v, n);
                if (found.size() >= 3) break;
            }
            return found;
        }, found -> {
            if (my != seq) return;
            emptyBox.removeAllViews();
            android.widget.ImageView mag = new android.widget.ImageView(this);
            mag.setImageResource(R.drawable.ic_search);
            mag.setImageTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.accent)));
            mag.setPadding(Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22));
            GradientDrawable mb = new GradientDrawable();
            mb.setShape(GradientDrawable.OVAL);
            mb.setColor(getColor(R.color.surface));
            mag.setBackground(mb);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(Ui.dp(this, 76), Ui.dp(this, 76));
            ml.topMargin = Ui.dp(this, 26);
            emptyBox.addView(mag, ml);
            if (!Fx.reduced(this)) {
                android.animation.ObjectAnimator sw = android.animation.ObjectAnimator.ofFloat(mag, View.TRANSLATION_X, -Ui.dp(this, 10), Ui.dp(this, 10));
                sw.setDuration(1200);
                sw.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                sw.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                sw.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
                sw.start();
            }
            TextView t = Ui.text(this, "Không thấy phim nào khớp \"" + q + "\"", 16, getColor(R.color.text));
            t.setTypeface(null, android.graphics.Typeface.BOLD);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 24), Ui.dp(this, 4));
            emptyBox.addView(t);
            TextView sub = Ui.text(this, found.isEmpty()
                    ? "App chỉ tìm trong các phim đã thấy. Mở thêm thư mục hoặc dùng \"Lấy thông tin phim cả thư mục\" để app biết nhiều phim hơn."
                    : "Tìm rộng hơn sẽ có:", 13, getColor(R.color.text2));
            sub.setGravity(Gravity.CENTER);
            sub.setPadding(Ui.dp(this, 28), 0, Ui.dp(this, 28), Ui.dp(this, 12));
            emptyBox.addView(sub);
            int i = 0;
            for (Map.Entry<String, Integer> f : found.entrySet()) {
                TextView b = Ui.text(this, "Tìm \"" + f.getKey() + "\" → " + f.getValue() + " phim", 14, getColor(R.color.text));
                b.setGravity(Gravity.CENTER);
                b.setTypeface(null, android.graphics.Typeface.BOLD);
                b.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
                b.setBackgroundResource(R.drawable.bg_chip);
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
                bl.topMargin = Ui.dp(this, 8);
                b.setOnClickListener(v -> { input.setText(f.getKey()); input.setSelection(f.getKey().length()); });
                emptyBox.addView(b, bl);
                Fx.reveal(b, i++);
            }
            emptyBox.setVisibility(View.VISIBLE);
        }, e -> { });
    }

    @Override
    public void onEntry(Library.Entry e) {
        remember(input.getText().toString());
        setResult(RESULT_OK, new Intent().putExtra("entry", Library.toSaved(e, null,
                e.shareId == null || e.shareId.isEmpty() ? null : new PikPakApi.Share(e.shareId, e.sharePass)).toString()));
        finish();
    }

    @Override
    public void onEntryLong(Library.Entry e) { onEntry(e); }
}
