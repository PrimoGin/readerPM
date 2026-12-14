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
            List<Object> top = new ArrayList<>();
            List<String> r = recent();
            if (!r.isEmpty()) {
                top.add("Tìm gần đây");
                BrowseAdapter.Chips chips = new BrowseAdapter.Chips();
                for (String s : r) chips.add(s, () -> input.setText(s));
                top.add(chips);
            }
            adapter.submit(top, new ArrayList<>(), false);
            status.setText("Tìm trong " + MovieIndex.size(this) + " phim app đã thấy. Mở thêm thư mục hoặc dùng "
                    + "\"Lấy thông tin phim cả thư mục\" để app biết nhiều phim hơn.");
            return;
        }
        App.bg(() -> MovieIndex.search(this, q, 300), hits -> {
            if (my != seq) return;
            List<Object> top = new ArrayList<>();
            LinkedHashMap<String, Integer> actors = MovieIndex.actors(hits, q);
            if (!actors.isEmpty()) {
                top.add("Diễn viên");
                BrowseAdapter.Chips chips = new BrowseAdapter.Chips();
                for (Map.Entry<String, Integer> a : actors.entrySet()) {
                    chips.add("👤  " + a.getKey() + " · " + a.getValue(), () -> { input.setText(a.getKey()); remember(a.getKey()); });
                }
                top.add(chips);
            }
            List<Library.Entry> entries = new ArrayList<>();
            for (MovieIndex.Hit h : hits) entries.add(h.entry);
            if (!entries.isEmpty()) top.add("Phim · " + entries.size());
            adapter.submit(top, entries, false);
            status.setText(entries.isEmpty() ? "Không thấy phim nào khớp \"" + q + "\"" : "");
        }, e -> status.setText(App.errorText(e)));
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
