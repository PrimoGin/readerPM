package com.sonhoang.pikpakreader;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * "Tải xuống": videos kept on the phone by "Tải tạm" (play without signal, no login needed), then the
 * files saved to the download folder ("Đã tải về máy": Tải về, browser downloads), read inside the app.
 */
public class OfflineActivity extends AppCompatActivity {

    private final List<JSONObject> items = new ArrayList<>();
    /** Files in the download folder, shown under a header after the "Tải tạm" videos. */
    private final List<DlFolder.F> files = new ArrayList<>();
    private final java.util.Map<String, DlFolder.F> pendingFileDelete = new java.util.HashMap<>();
    private boolean scrollToFiles;
    private int lastActive;
    private RecyclerView list;
    private TextView summary, transfersChip;
    /** Videos hidden while their "Hoàn tác" snackbar is showing; deleted when it goes away. */
    private final java.util.Set<String> pendingDelete = new java.util.HashSet<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_offline);
        setSupportActionBar(findViewById(R.id.toolbar));
        setTitle("Tải xuống");
        list = findViewById(R.id.list);
        summary = findViewById(R.id.summary);
        transfersChip = findViewById(R.id.transfersChip);
        transfersChip.setOnClickListener(v -> Transfers.show(this));
        TextView folderChip = findViewById(R.id.folderChip);
        Ui.lead(folderChip, R.drawable.ic_folder, getColor(R.color.accent), 16, "Thư mục trên máy  ›");
        folderChip.setOnClickListener(v -> startActivity(new android.content.Intent(this, LocalFilesActivity.class)));
        if (getIntent().getBooleanExtra("transfers", false)) list.post(() -> Transfers.show(this));
        scrollToFiles = getIntent().getBooleanExtra("folder", false);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(new Adapter());
        ListFx.pull(list, s -> { reload(); s.setRefreshing(false); });
        ListFx.swipeToDelete(list, p -> p < items.size(), p -> delete(items.get(p)));   // folder files: long press
        BackToTop.attach(list);
    }

    @Override
    protected void onResume() {
        super.onResume();
        NavBar.attach(this, R.id.nav_offline, true);
        reload();
        handler.postDelayed(tick, 1500);
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra("transfers", false)) Transfers.show(this);
        if (intent.getBooleanExtra("folder", false)) { scrollToFiles = true; reload(); }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Refresh progress while something is downloading. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            boolean any = false;
            for (JSONObject o : items) if (MediaCache.isRunning(o.optString("id"))) any = true;
            if (any) list.getAdapter().notifyDataSetChanged();
            int active = Transfers.activeCount();
            if (active < lastActive) reload();   // a "Tải về" just finished: its file joins the list
            lastActive = active;
            updateTransfersChip();
            handler.postDelayed(this, 1500);
        }
    };

    private void reload() {
        items.clear();
        long total = 0;
        for (JSONObject o : Prefs.offline(this)) {
            String id = o.optString("id");
            if (pendingDelete.contains(id)) continue;
            long have = MediaCache.cachedBytes(this, id, o.optLong("size"));
            if (have == 0 && !MediaCache.isRunning(id)) { Prefs.removeOffline(this, id); continue; }
            total += have;
            items.add(o);
        }
        final long cached = total;
        App.bg(() -> DlFolder.list(this), fs -> {
            if (isFinishing()) return;
            files.clear();
            for (DlFolder.F f : fs) if (!pendingFileDelete.containsKey(f.uri.toString())) files.add(f);
            showList(cached);
        }, e -> showList(cached));
        showList(cached);
    }

    private void showList(long cached) {
        list.getAdapter().notifyDataSetChanged();
        if (items.isEmpty() && files.isEmpty()) {
            Ui.empty(this, R.drawable.ic_download, "Chưa có gì tải về",
                    "Phim bấm Tải tạm trong Thư viện, và file tải về từ Thư viện hay trình duyệt, đều hiện ở đây khi tải xong.",
                    "Mở thư viện", () -> NavBar.go(this, R.id.nav_library));
        } else {
            Ui.empty(this, 0, null, null, null, null);
        }
        long saved = 0;
        for (DlFolder.F f : files) saved += f.size;
        List<String> parts = new ArrayList<>();
        if (!items.isEmpty()) parts.add(items.size() + " video tạm · " + App.humanSize(cached));
        if (!files.isEmpty()) parts.add(files.size() + " file đã tải · " + App.humanSize(saved));
        summary.setVisibility(parts.isEmpty() ? View.GONE : View.VISIBLE);
        summary.setText(android.text.TextUtils.join("   ·   ", parts));
        updateTransfersChip();
        if (scrollToFiles && !files.isEmpty()) {
            scrollToFiles = false;
            list.post(() -> ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(items.size(), 0));
        } else if (scrollToFiles && items.isEmpty()) {
            scrollToFiles = false;
        }
    }

    /** Tap and hold on a file of the download folder. */
    private void fileMenu(DlFolder.F f) {
        Ui.Sheet sheet = new Ui.Sheet(this).header(f.name, App.humanSize(f.size) + " · " + DownloadService.folderName(this), null, 0);
        if (f.playable()) {
            sheet.add(R.drawable.ic_play_fill, "Phát trong app", () -> DlFolder.open(this, f, new java.util.ArrayList<>(files)));
            sheet.add(R.drawable.ic_play_circle, "Phát bằng…", () -> DlFolder.choose(this, f, new java.util.ArrayList<>(files)));
            WholeSub.row(this, sheet, f.key(), f.url(), null, Library.stripExt(f.name), "local:" + f.uri);
        }
        sheet.add(R.drawable.ic_link, "Mở bằng app khác", () -> DlFolder.openWith(this, f));
        sheet.add(R.drawable.ic_share, "Gửi", () -> DlFolder.share(this, f));
        sheet.group().hold(R.drawable.ic_delete, "xoá khỏi máy", () -> deleteFile(f));
        sheet.show();
    }

    private void deleteFile(DlFolder.F f) {
        String key = f.uri.toString();
        pendingFileDelete.put(key, f);
        reload();
        Ui.undoable(this, "Đã xoá " + f.name,
                () -> { pendingFileDelete.remove(key); reload(); },
                () -> {
                    if (pendingFileDelete.remove(key) == null) return;   // already done on leaving the screen
                    if (!DlFolder.delete(this, f)) Ui.snack(this, "Không xoá được " + f.name);
                });
    }

    private void open(JSONObject o) { open(o, false); }

    /** @param ask "Phát bằng…": which player, for this once */
    private void open(JSONObject o, boolean ask) {
        if (ask) PlayerLauncher.choosePlayer(this, p -> open(o, p));
        else open(o, null);
    }

    private void open(JSONObject o, String player) {
        String id = o.optString("id");
        long size = o.optLong("size");
        long have = MediaCache.cachedBytes(this, id, size);
        boolean full = size > 0 && have >= size;
        String title = o.optString("code");
        if (title.isEmpty()) title = Library.stripExt(o.optString("name"));
        final String t = title;
        if (full) {
            PlayerLauncher.playOffline(this, id, o.optString("name"), t, o.optString("key"), null, player);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(t)
                .setMessage("Mới tải được " + (size > 0 ? have * 100 / size : 0) + "% ("
                        + App.humanSize(have) + "). Xem bây giờ thì phần chưa tải cần có mạng.\n"
                        + "Muốn tải tiếp: mở phim trong Thư viện và bấm nút Tải tạm.")
                .setPositiveButton("Xem phần đã có", (d, w) ->
                        PlayerLauncher.playOffline(this, id, o.optString("name"), t, o.optString("key"), null, player))
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void updateTransfersChip() {
        int n = Transfers.activeCount();
        transfersChip.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        Ui.lead(transfersChip, R.drawable.ic_download, getColor(R.color.accent), 16, "Đang tải · " + n + "  ›");
    }

    /** Long press: save as a normal file in the download folder, or delete. */
    private void itemMenu(JSONObject o) {
        String id = o.optString("id");
        long size = o.optLong("size");
        boolean full = size > 0 && MediaCache.cachedBytes(this, id, size) >= size;
        String code = o.optString("code");
        String cover = o.optString("cover");
        Ui.Sheet sheet = new Ui.Sheet(this).header(code.isEmpty() ? Library.stripExt(o.optString("name")) : code,
                App.humanSize(size) + (full ? " · xem được offline" : ""),
                cover.isEmpty() ? o.optString("thumb") : cover, cover.isEmpty() ? ImageLoader.FULL : ImageLoader.POSTER);
        sheet.add(R.drawable.ic_play_fill, "Phát", () -> open(o));
        sheet.add(R.drawable.ic_play_circle, "Phát bằng…", () -> open(o, true));
        if (full) WholeSub.row(this, sheet, id, MediaCache.offlineUrl(id, o.optString("name")), o.optString("key"),
                code.isEmpty() ? Library.stripExt(o.optString("name")) : code, null);
        if (full) sheet.add("💾  Lưu ra thư mục " + DownloadService.folderName(this), () -> {
            DownloadService.enqueueCached(this, id, o.optString("name"), size);
            Ui.snack(this, "Đang lưu ra " + DownloadService.folderName(this), "Xem tiến độ", () -> Transfers.show(this));
        });
        if (MediaCache.isRunning(id)) sheet.add("⏹  Dừng tải tạm", () -> { MediaCache.cancel(id); reload(); });
        sheet.group().hold(R.drawable.ic_delete, "xoá khỏi máy", () -> delete(o));
        sheet.show();
    }

    /** Hides the video at once; it is really deleted when the "Hoàn tác" snackbar goes away. */
    private void delete(JSONObject o) {
        String id = o.optString("id");
        pendingDelete.add(id);
        MediaCache.cancel(id);
        reload();
        Ui.undoable(this, "Đã xoá " + (o.optString("code").isEmpty() ? o.optString("name") : o.optString("code")),
                () -> { pendingDelete.remove(id); reload(); },
                () -> {
                    pendingDelete.remove(id);
                    MediaCache.remove(this, id);
                    Prefs.removeOffline(this, id);
                });
    }

    @Override
    protected void onStop() {
        super.onStop();
        // leaving the screen before the snackbar timed out: finish those deletions now
        for (String id : new ArrayList<>(pendingDelete)) {
            MediaCache.remove(this, id);
            Prefs.removeOffline(this, id);
        }
        pendingDelete.clear();
        for (DlFolder.F f : new ArrayList<>(pendingFileDelete.values())) DlFolder.delete(this, f);
        pendingFileDelete.clear();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // the glass menu (PopMenu) like the library screen, not Android's plain grey overflow list
        menu.add(0, 30, 0, "Thêm tuỳ chọn").setIcon(R.drawable.ic_more_vert).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 30) { moreMenu(); return true; }
        return super.onOptionsItemSelected(item);
    }

    private void moreMenu() {
        int active = Transfers.activeCount();
        PopMenu m = new PopMenu(this);
        m.item(R.drawable.ic_download, active > 0 ? "Đang tải (" + active + ")" : "Tải về & tiến độ", () -> Transfers.show(this));
        m.item(R.drawable.ic_pie, "Dung lượng", () -> StorageDialog.show(this));
        m.item(R.drawable.ic_folder, "Thư mục trên máy", () -> startActivity(new android.content.Intent(this, LocalFilesActivity.class)));
        m.item(R.drawable.ic_download, "Đến file đã tải về máy", () -> {
            if (files.isEmpty()) Ui.snack(this, "Chưa có file nào trong " + DownloadService.folderName(this));
            else ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(items.size(), 0);
        });
        m.divider();
        m.item(R.drawable.ic_settings, "Cài đặt", () -> SettingsDialog.show(this, this::reload));
        m.divider();
        m.item(R.drawable.ic_delete, 0, "Xoá tất cả video trên máy", null, false, true, () ->
                Ui.slideConfirm(this, "Xoá tất cả video trên máy?", items.size() + " video tạm sẽ bị xoá khỏi máy.",
                        "Trượt để xoá tất cả", () -> {
                            MediaCache.clearAll(this);
                            Prefs.clearOffline(this);
                            Ui.snack(this, "Đã xoá tất cả video tạm");
                            reload();
                        }));
        View anchor = findViewById(30);
        if (anchor == null) anchor = getWindow().getDecorView();
        m.show(anchor, false, true);
    }

    class Adapter extends RecyclerView.Adapter<VH> {
        @Override
        public int getItemViewType(int i) {
            return i < items.size() ? 0 : i == items.size() ? 1 : 2;
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup p, int t) {
            if (t == 1) {
                TextView head = Ui.text(OfflineActivity.this, "", 13, getColor(R.color.accent));
                head.setPadding(Ui.dp(OfflineActivity.this, 16), Ui.dp(OfflineActivity.this, 18),
                        Ui.dp(OfflineActivity.this, 16), Ui.dp(OfflineActivity.this, 6));
                head.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
                return new VH(head);
            }
            return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_movie_row, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int i) {
            if (i == items.size()) {
                ((TextView) h.itemView).setText("Đã tải về máy · " + DownloadService.folderName(OfflineActivity.this));
                return;
            }
            if (i > items.size()) { bindFile(h, files.get(i - items.size() - 1)); return; }
            JSONObject o = items.get(i);
            String id = o.optString("id");
            long size = o.optLong("size");
            long have = MediaCache.cachedBytes(OfflineActivity.this, id, size);
            int pct = size > 0 ? (int) Math.min(100, have * 100 / size) : 0;
            String code = o.optString("code");
            h.code.setText(code.isEmpty() ? Library.stripExt(o.optString("name")) : code);
            h.title.setText(o.optString("title").isEmpty() ? o.optString("name") : o.optString("title"));
            boolean running = MediaCache.isRunning(id);
            h.sub.setText(running ? "Đang tải " + pct + "% · " + App.humanSize(have) + " / " + App.humanSize(size)
                    : pct >= 100 ? "Xem được offline · " + App.humanSize(size)
                    : "Đã tải " + pct + "% · " + App.humanSize(have) + " / " + App.humanSize(size));
            h.badge.setText(pct >= 100 ? "OFFLINE" : pct + "%");
            h.badge.setVisibility(View.VISIBLE);
            h.watched.setVisibility(Prefs.isWatched(OfflineActivity.this, o.optString("key")) ? View.VISIBLE : View.GONE);
            float p = Prefs.progress(OfflineActivity.this, id);
            h.progress.setVisibility(p > 0 ? View.VISIBLE : View.GONE);
            h.progress.setProgress(Math.round(p * 1000));
            h.placeholder.setText(h.code.getText());
            String cover = o.optString("cover");
            if (!cover.isEmpty()) ImageLoader.load(h.poster, cover, ImageLoader.POSTER, 400);
            else ImageLoader.load(h.poster, o.optString("thumb"), ImageLoader.FULL, 300);
            h.itemView.setOnClickListener(v -> open(o));
            h.itemView.setOnLongClickListener(v -> { itemMenu(o); return true; });
        }

        private void bindFile(VH h, DlFolder.F f) {
            String ext = f.ext();
            h.code.setText(Library.stripExt(f.name));
            h.title.setText(f.name);
            h.sub.setText(App.humanSize(f.size) + (f.modified > 0 ? " · " + android.text.format.DateFormat
                    .format("dd/MM HH:mm", f.modified) : ""));
            h.badge.setText(ext.isEmpty() ? "FILE" : ext);
            h.badge.setVisibility(View.VISIBLE);
            String key = f.key();
            h.watched.setVisibility(View.GONE);
            float p = Prefs.progress(OfflineActivity.this, key);
            h.progress.setVisibility(p > 0 ? View.VISIBLE : View.GONE);
            h.progress.setProgress(Math.round(p * 1000));
            h.placeholder.setText(ext.isEmpty() ? "FILE" : ext);
            DlFolder.thumb(h.poster, f);
            h.itemView.setOnClickListener(v -> DlFolder.open(OfflineActivity.this, f, new java.util.ArrayList<>(files)));
            h.itemView.setOnLongClickListener(v -> { fileMenu(f); return true; });
        }

        @Override public int getItemCount() { return items.size() + (files.isEmpty() ? 0 : 1 + files.size()); }
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView code, title, sub, badge, placeholder;
        final ImageView poster, watched;
        final ProgressBar progress;
        VH(View v) {
            super(v);
            if (v instanceof TextView) {   // section header
                code = title = sub = badge = placeholder = null;
                poster = watched = null;
                progress = null;
                return;
            }
            code = v.findViewById(R.id.code);
            title = v.findViewById(R.id.title);
            sub = v.findViewById(R.id.sub);
            badge = v.findViewById(R.id.badge);
            placeholder = v.findViewById(R.id.placeholder);
            poster = v.findViewById(R.id.poster);
            watched = v.findViewById(R.id.watched);
            progress = v.findViewById(R.id.progress);
        }
    }
}
