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

/** "Ngoại tuyến": videos kept on the phone by "Tải tạm"; plays without signal, no login needed. */
public class OfflineActivity extends AppCompatActivity {

    private final List<JSONObject> items = new ArrayList<>();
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
        if (getIntent().getBooleanExtra("transfers", false)) list.post(() -> Transfers.show(this));
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(new Adapter());
        ListFx.pull(list, s -> { reload(); s.setRefreshing(false); });
        ListFx.swipeToDelete(list, p -> p < items.size(), p -> delete(items.get(p)));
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
        list.getAdapter().notifyDataSetChanged();
        if (items.isEmpty()) {
            Ui.empty(this, R.drawable.ic_cloud, "Xem phim khi không có sóng",
                    "Mở một phim trong Thư viện, bấm Tải tạm ở bản muốn xem. Phim tải xong nằm ở đây, xem không cần mạng, xem xong xoá được.",
                    "Mở thư viện", () -> NavBar.go(this, R.id.nav_library));
        } else {
            Ui.empty(this, 0, null, null, null, null);
        }
        summary.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        summary.setText(items.isEmpty() ? "" : items.size() + " video · " + App.humanSize(total) + " trên máy");
        updateTransfersChip();
    }

    private void open(JSONObject o) {
        String id = o.optString("id");
        long size = o.optLong("size");
        long have = MediaCache.cachedBytes(this, id, size);
        boolean full = size > 0 && have >= size;
        String title = o.optString("code");
        if (title.isEmpty()) title = Library.stripExt(o.optString("name"));
        final String t = title;
        if (full) {
            PlayerLauncher.playOffline(this, id, o.optString("name"), t, o.optString("key"), null);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(t)
                .setMessage("Mới tải được " + (size > 0 ? have * 100 / size : 0) + "% ("
                        + App.humanSize(have) + "). Xem bây giờ thì phần chưa tải cần có mạng.\n"
                        + "Muốn tải tiếp: mở phim trong Thư viện và bấm nút Tải tạm.")
                .setPositiveButton("Xem phần đã có", (d, w) ->
                        PlayerLauncher.playOffline(this, id, o.optString("name"), t, o.optString("key"), null))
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
        if (full) sheet.add("💾  Lưu ra thư mục " + DownloadService.folderName(this), () -> {
            DownloadService.enqueueCached(this, id, o.optString("name"), size);
            Ui.snack(this, "Đang lưu ra " + DownloadService.folderName(this), "Xem tiến độ", () -> Transfers.show(this));
        });
        if (MediaCache.isRunning(id)) sheet.add("⏹  Dừng tải tạm", () -> { MediaCache.cancel(id); reload(); });
        sheet.add("📂  Mở thư mục tải về", () -> FolderPickActivity.openFolder(this));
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
        m.item(R.drawable.ic_folder, "Mở thư mục tải về", () -> FolderPickActivity.openFolder(this));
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
        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup p, int t) {
            return new VH(LayoutInflater.from(p.getContext()).inflate(R.layout.item_movie_row, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int i) {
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

        @Override public int getItemCount() { return items.size(); }
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView code, title, sub, badge, placeholder;
        final ImageView poster, watched;
        final ProgressBar progress;
        VH(View v) {
            super(v);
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
