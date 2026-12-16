package com.sonhoang.pikpakreader;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import org.drinkless.tdlib.TdApi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * "Kho file": files sent in every chat, searched by name and filtered by kind (ebooks, archives,
 * subtitles, APKs). Download in the app with a progress ring, then open with an app on the phone.
 */
public class TgFilesActivity extends BaseActivity implements Tg.Listener {

    private static final String[][] KINDS = {
            {"Ebook", "epub", "pdf", "mobi", "azw3", "azw", "fb2", "djvu"},
            {"Nén", "zip", "rar", "7z"},
            {"Phụ đề", "srt", "ass", "vtt"},
            {"APK", "apk"},
            {"Tất cả"},
            {"Đã tải"},
    };
    private static final int HISTORY_KIND = 5;

    private EditText search;
    private RecyclerView list;
    private PillTabs pills;
    private int kind = 0;
    private String query = "";
    private final List<Tg.Media> items = new ArrayList<>();
    private Adapter adapter;
    private TextView emptyText;
    private LinearLayout skeleton;
    private String nextOffset = "";
    private boolean loading, ended;
    private int generation;
    private final Runnable debounce = this::reload;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Tg.start(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        setSupportActionBar(bar);
        setTitle("Kho file Telegram");
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        search = new EditText(this);
        search.setHint("Tìm tên file trong mọi chat");
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextSize(15);
        search.setTextColor(getColor(R.color.text));
        search.setHintTextColor(getColor(R.color.hint));
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        search.setCompoundDrawablePadding(Ui.dp(this, 8));
        if (search.getCompoundDrawablesRelative()[0] != null) search.getCompoundDrawablesRelative()[0].setTint(0xFF8A8A94);
        search.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        paintSearch(false);
        search.setOnFocusChangeListener((v, f) -> paintSearch(f));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString().trim();
                search.removeCallbacks(debounce);
                search.postDelayed(debounce, 450);
            }
        });
        search.setOnEditorActionListener((v, id, e) -> { search.removeCallbacks(debounce); reload(); return true; });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 8));
        root.addView(search, sl);

        String[] names = new String[KINDS.length];
        for (int i = 0; i < KINDS.length; i++) names[i] = KINDS[i][0];
        pills = new PillTabs(this, names, getColor(R.color.accent));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, -2);
        pl.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 6));
        root.addView(pills, pl);
        pills.setOnPick(i -> { kind = i; reload(); });

        FrameLayout frame = new FrameLayout(this);
        list = new RecyclerView(this);
        LinearLayoutManager lm = new LinearLayoutManager(this);
        list.setLayoutManager(lm);
        list.setPadding(0, 0, 0, Ui.dp(this, 24));
        list.setClipToPadding(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView r, int dx, int dy) {
                if (dy > 0 && lm.findLastVisibleItemPosition() > items.size() - 8) loadMore();
            }
        });
        frame.addView(list, new FrameLayout.LayoutParams(-1, -1));
        BackToTop.attach(list);
        skeleton = skeletonRows();
        frame.addView(skeleton, new FrameLayout.LayoutParams(-1, -2));
        emptyText = Ui.text(this, "", 14, getColor(R.color.text2));
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(Ui.dp(this, 30), 0, Ui.dp(this, 30), 0);
        frame.addView(emptyText, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        pills.select(0, false);
        reload();
    }

    private void paintSearch(boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(getColor(R.color.surface));
        g.setCornerRadius(Ui.dp(this, 14));
        g.setStroke(Ui.dp(this, focused ? 1.5f : 1f), focused ? getColor(R.color.accent) : getColor(R.color.stroke));
        search.setBackground(g);
    }

    @Override protected void onResume() { super.onResume(); Tg.listenFiles(this); adapter.notifyDataSetChanged(); }

    @Override protected void onPause() { super.onPause(); Tg.unlistenFiles(this); }

    @Override public void changed() { adapter.notifyItemRangeChanged(0, items.size(), "progress"); }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    /** #439: grey placeholder rows that breathe while results load. */
    private LinearLayout skeletonRows() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 7; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            View tile = bone(Ui.dp(this, 11));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44));
            tl.setMarginEnd(Ui.dp(this, 12));
            row.addView(tile, tl);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(bone(Ui.dp(this, 7)), new LinearLayout.LayoutParams(-1, Ui.dp(this, 14)));
            LinearLayout.LayoutParams s = new LinearLayout.LayoutParams(Ui.dp(this, 120 + (i % 3) * 30), Ui.dp(this, 11));
            s.topMargin = Ui.dp(this, 8);
            col.addView(bone(Ui.dp(this, 6)), s);
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(row);
            Ui.pulse(tile);
            Ui.pulse(col);
        }
        return box;
    }

    private View bone(int radius) {
        View v = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(getColor(R.color.surface2));
        g.setCornerRadius(radius);
        v.setBackground(g);
        return v;
    }

    // ---- searching -------------------------------------------------------------------------------

    private void reload() {
        generation++;
        int before = items.size();
        items.clear();
        adapter.notifyItemRangeRemoved(0, before);
        nextOffset = "";
        ended = false;
        loading = false;
        emptyText.setVisibility(View.GONE);
        skeleton.setVisibility(View.VISIBLE);
        if (!Tg.ready()) {
            skeleton.setVisibility(View.GONE);
            emptyText.setText("Hãy đăng nhập Telegram trước");
            emptyText.setVisibility(View.VISIBLE);
            return;
        }
        if (kind == HISTORY_KIND) {
            loadHistory();
        } else if (query.isEmpty() && KINDS[kind].length > 1) {
            byExtensions();
        } else if (query.isEmpty()) {
            skeleton.setVisibility(View.GONE);
            emptyText.setText("Gõ tên file để tìm trong mọi chat, hoặc chọn một loại ở trên");
            emptyText.setVisibility(View.VISIBLE);
        } else {
            loadMore();
        }
    }

    /** No words typed: search each extension of the kind ("epub", "pdf"…) and merge, newest first. */
    private void byExtensions() {
        final int gen = generation;
        String[] exts = KINDS[kind];
        List<Tg.Media> found = Collections.synchronizedList(new ArrayList<>());
        int[] left = {exts.length - 1};
        for (int i = 1; i < exts.length; i++) {
            String ext = exts[i];
            Tg.searchAll(ext, new TdApi.SearchMessagesFilterDocument(), "", r -> {
                for (TdApi.Message m : r.messages) {
                    Tg.Media x = Tg.media(m);
                    if (x != null && x.file != null && x.name.toLowerCase(Locale.ROOT).endsWith("." + ext)) found.add(x);
                }
                if (--left[0] == 0 && gen == generation) show(found, true);
            }, e -> { if (--left[0] == 0 && gen == generation) show(found, true); });
        }
    }

    /** Files downloaded before (from Kho file or a chat), newest first; still filtered by what is typed. */
    private void loadHistory() {
        final int gen = generation;
        List<long[]> h = Tg.history(this);
        if (h.isEmpty()) { show(new ArrayList<>(), true); return; }
        Tg.Media[] got = new Tg.Media[h.size()];
        int[] left = {h.size()};
        String q = query.toLowerCase(Locale.ROOT);
        for (int i = 0; i < h.size(); i++) {
            final int at = i;
            Tg.send(new TdApi.GetMessage(h.get(i)[0], h.get(i)[1]), r -> {
                Tg.Media x = Tg.media((TdApi.Message) r);
                if (x != null && x.file != null && (q.isEmpty() || x.name.toLowerCase(Locale.ROOT).contains(q))) got[at] = x;
                if (--left[0] == 0 && gen == generation) finishHistory(got);
            }, e -> { if (--left[0] == 0 && gen == generation) finishHistory(got); });
        }
    }

    private void finishHistory(Tg.Media[] got) {
        List<Tg.Media> list = new ArrayList<>();
        for (Tg.Media m : got) if (m != null) list.add(m);
        ended = true;
        show(list, false);
    }

    private void loadMore() {
        if (kind == HISTORY_KIND) return;
        if (loading || ended || query.isEmpty()) return;
        loading = true;
        final int gen = generation;
        Tg.searchAll(query, new TdApi.SearchMessagesFilterDocument(), nextOffset, r -> {
            if (gen != generation) return;
            loading = false;
            nextOffset = r.nextOffset;
            if (nextOffset == null || nextOffset.isEmpty()) ended = true;
            List<Tg.Media> got = new ArrayList<>();
            for (TdApi.Message m : r.messages) {
                Tg.Media x = Tg.media(m);
                if (x != null && x.file != null && matchesKind(x)) got.add(x);
            }
            show(got, false);
            if (!ended && got.size() < 8) loadMore();
        }, e -> {
            if (gen != generation) return;
            loading = false;
            skeleton.setVisibility(View.GONE);
            if (items.isEmpty()) { emptyText.setText(App.errorText(e)); emptyText.setVisibility(View.VISIBLE); }
        });
    }

    private boolean matchesKind(Tg.Media x) {
        if (KINDS[kind].length == 1) return true;
        String n = x.name.toLowerCase(Locale.ROOT);
        for (int i = 1; i < KINDS[kind].length; i++) if (n.endsWith("." + KINDS[kind][i])) return true;
        return false;
    }

    private void show(List<Tg.Media> got, boolean sortAll) {
        skeleton.setVisibility(View.GONE);
        Set<String> seen = new HashSet<>();
        for (Tg.Media m : items) seen.add(m.chatId + ":" + m.messageId);
        List<Tg.Media> add = new ArrayList<>();
        for (Tg.Media m : got) if (seen.add(m.chatId + ":" + m.messageId)) add.add(m);
        if (sortAll) {
            add.sort((a, b) -> Integer.compare(b.date, a.date));
            ended = true;
        }
        int before = items.size();
        items.addAll(add);
        adapter.notifyItemRangeInserted(before, add.size());
        if (before == 0 && !add.isEmpty()) Fx.revealList(list);
        if (items.isEmpty() && ended) {
            emptyText.setText(kind == HISTORY_KIND ? "Chưa tải file nào từ Telegram" : query.isEmpty() ? "Chưa thấy file " + KINDS[kind][0].toLowerCase(Locale.ROOT) + " nào trong các chat"
                    : "Không có file nào khớp \"" + query + "\"");
            emptyText.setVisibility(View.VISIBLE);
        }
    }

    // ---- actions ---------------------------------------------------------------------------------

    private void tap(Tg.Media m) {
        if (Tg.downloaded(m.file)) { Tg.openWith(this, m.file, m.fileName(), m.mime); return; }
        float p = Tg.progress(m.file);
        if (p >= 0 && p < 1) { Tg.cancel(m.file); Ui.snack(this, "Đã dừng tải"); return; }
        Tg.download(m.file, m.fileName(), f -> {
            Tg.remember(this, m);
            if (isFinishing()) return;
            // an ebook opens straight in the reading app
            if (Tg.isEbook(m) && Island.front() == this) { Tg.openWith(this, f, m.fileName(), m.mime); return; }
            Ui.snack(this, "Đã tải " + m.fileName(), "Mở", () -> Tg.openWith(this, f, m.fileName(), m.mime));
        });
        changed();
    }

    private void sheet(Tg.Media m) {
        boolean done = Tg.downloaded(m.file);
        TdApi.Chat ch = Tg.CHATS.get(m.chatId);
        Ui.Sheet sh = new Ui.Sheet(this).header(m.name.isEmpty() ? m.title() : m.name,
                App.humanSize(m.size()) + (ch == null ? "" : " · " + Tg.title(ch)), null, 0);
        sh.add(done ? R.drawable.ic_open_in_new : R.drawable.ic_download, done ? "Mở bằng app" : "Tải trong app", () -> tap(m));
        sh.add(R.drawable.ic_download, "Lưu vào thư mục Tải về", () -> App.bg(() -> LocalServer.url(Tg.source(m)), url -> {
            DownloadService.enqueueUrl(this, url, m.fileName(), m.size());
            Ui.snack(this, "Đang tải về " + DownloadService.folderName(this), "Xem", () -> Transfers.show(this));
        }, e -> Ui.snack(this, App.errorText(e))));
        if (ch != null) sh.add(R.drawable.ic_reply, "Mở chat chứa file", Tg.title(ch), null, false, () ->
                startActivity(new Intent(this, TgChatActivity.class).putExtra("chat", m.chatId)));
        if (done) sh.group().add(R.drawable.ic_delete, "Xoá bản đã tải trong app", null, null, true, () ->
                Tg.send(new TdApi.DeleteFile(Tg.latest(m.file).id), r -> { Ui.snack(this, "Đã xoá"); adapter.notifyDataSetChanged(); },
                        e -> Ui.snack(this, App.errorText(e))));
        sh.show();
    }

    /** #429: the part of the name that matches the search is bold and bright. */
    private CharSequence highlight(String name) {
        if (query.isEmpty()) return name;
        String fold = Library.fold(name), q = Library.fold(query);
        int i = fold.indexOf(q);
        if (i < 0 || fold.length() != name.length()) return name;
        SpannableString s = new SpannableString(name);
        s.setSpan(new StyleSpan(Typeface.BOLD), i, i + q.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(getColor(R.color.accent)), i, i + q.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.Holder> {

        class Holder extends RecyclerView.ViewHolder {
            RingView ring;
            TextView title, sub, action;
            Holder(View v) { super(v); }
        }

        @NonNull @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            BaseActivity a = TgFilesActivity.this;
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
            android.util.TypedValue tv = new android.util.TypedValue();
            a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            Holder h = new Holder(row);
            h.ring = new RingView(a);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44));
            il.setMarginEnd(Ui.dp(a, 12));
            row.addView(h.ring, il);
            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            h.title = Ui.text(a, "", 14, getColor(R.color.text));
            h.title.setMaxLines(2);
            h.title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            mid.addView(h.title);
            h.sub = Ui.text(a, "", 12, getColor(R.color.text2));
            h.sub.setSingleLine(true);
            h.sub.setEllipsize(TextUtils.TruncateAt.END);
            h.sub.setPadding(0, Ui.dp(a, 2), 0, 0);
            mid.addView(h.sub);
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            h.action = Ui.text(a, "", 12, 0xFFFFFFFF);
            h.action.setGravity(Gravity.CENTER);
            h.action.setMinWidth(Ui.dp(a, 52));
            h.action.setPadding(Ui.dp(a, 10), Ui.dp(a, 5), Ui.dp(a, 10), Ui.dp(a, 5));
            row.addView(h.action);
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position, @NonNull List<Object> payloads) {
            if (!payloads.isEmpty() && payloads.contains("progress")) { state(h, items.get(position)); return; }
            super.onBindViewHolder(h, position, payloads);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            Tg.Media m = items.get(position);
            h.title.setText(highlight(m.name.isEmpty() ? m.fileName() : m.name));
            TdApi.Chat ch = Tg.CHATS.get(m.chatId);
            h.sub.setText(App.humanSize(m.size()) + (ch == null ? "" : " · " + Tg.title(ch)) + " · " + TelegramActivity.when(m.date));
            state(h, m);
            h.itemView.setOnClickListener(v -> tap(m));
            h.action.setOnClickListener(v -> tap(m));
            h.itemView.setOnLongClickListener(v -> { sheet(m); return true; });
        }

        private void state(Holder h, Tg.Media m) {
            float p = Tg.progress(m.file);
            h.ring.set(m.ext().isEmpty() ? "FILE" : m.ext(), Tg.extColor(m.ext()), p);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dp(TgFilesActivity.this, 12));
            if (p >= 1) { g.setColor(0xFF2EBD6B); h.action.setText("Mở"); }
            else if (p >= 0) { g.setColor(getColor(R.color.surface2)); h.action.setText("Dừng"); }
            else { g.setColor(getColor(R.color.surface2)); h.action.setText("Tải"); }
            h.action.setBackground(g);
        }

        @Override public int getItemCount() { return items.size(); }
    }
}
