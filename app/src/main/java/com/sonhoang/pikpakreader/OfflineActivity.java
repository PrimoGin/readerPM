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
    private TextView summary, empty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_offline);
        setTitle("Ngoại tuyến");
        list = findViewById(R.id.list);
        summary = findViewById(R.id.summary);
        empty = findViewById(R.id.empty);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(new Adapter());
    }

    @Override
    protected void onResume() {
        super.onResume();
        NavBar.attach(this, R.id.nav_offline, true);
        reload();
        handler.postDelayed(tick, 1500);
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
            handler.postDelayed(this, 1500);
        }
    };

    private void reload() {
        items.clear();
        long total = 0;
        for (JSONObject o : Prefs.offline(this)) {
            String id = o.optString("id");
            long have = MediaCache.cachedBytes(this, id, o.optLong("size"));
            if (have == 0 && !MediaCache.isRunning(id)) { Prefs.removeOffline(this, id); continue; }
            total += have;
            items.add(o);
        }
        list.getAdapter().notifyDataSetChanged();
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        summary.setText(items.isEmpty() ? "" : items.size() + " video · " + App.humanSize(total) + " trên máy");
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

    /** Long press: save as a normal file in the download folder, or delete. */
    private void itemMenu(JSONObject o) {
        String id = o.optString("id");
        long size = o.optLong("size");
        boolean full = size > 0 && MediaCache.cachedBytes(this, id, size) >= size;
        List<String> items = new ArrayList<>();
        if (full) items.add("💾  Lưu ra thư mục " + DownloadService.folderName(this));
        items.add("📂  Mở thư mục tải về");
        items.add("🗑  Xoá khỏi máy");
        new AlertDialog.Builder(this)
                .setTitle(o.optString("name"))
                .setItems(items.toArray(new String[0]), (d, w) -> {
                    String it = items.get(w);
                    if (it.startsWith("💾")) {
                        DownloadService.enqueueCached(this, id, o.optString("name"), size);
                        Toast.makeText(this, "Đang lưu ra " + DownloadService.folderName(this)
                                + " (không cần mạng, xem tiến độ ở thanh thông báo)", Toast.LENGTH_LONG).show();
                    } else if (it.startsWith("📂")) {
                        FolderPickActivity.openFolder(this);
                    } else delete(o);
                })
                .show();
    }

    private void delete(JSONObject o) {
        new AlertDialog.Builder(this)
                .setMessage("Xoá \"" + o.optString("name") + "\" khỏi máy?")
                .setPositiveButton("Xoá", (d, w) -> {
                    MediaCache.remove(this, o.optString("id"));
                    Prefs.removeOffline(this, o.optString("id"));
                    handler.postDelayed(this::reload, 400);
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 3, 0, "Mở thư mục tải về");
        menu.add(0, 1, 0, "Xoá tất cả video trên máy");
        menu.add(0, 2, 1, "Cài đặt");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == 1) {
            new AlertDialog.Builder(this)
                    .setMessage("Xoá tất cả video tạm trên máy?")
                    .setPositiveButton("Xoá hết", (d, w) -> {
                        MediaCache.clearAll(this);
                        Prefs.clearOffline(this);
                        Toast.makeText(this, "Đã xoá", Toast.LENGTH_SHORT).show();
                        reload();
                    })
                    .setNegativeButton("Huỷ", null)
                    .show();
            return true;
        }
        if (item.getItemId() == 2) { SettingsDialog.show(this, this::reload); return true; }
        if (item.getItemId() == 3) { FolderPickActivity.openFolder(this); return true; }
        return super.onOptionsItemSelected(item);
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
