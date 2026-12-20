package com.sonhoang.pikpakreader;

import android.content.ClipboardManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MenuItem;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.List;

/**
 * TorBox as a source of the library (Sơn 20/12), beside PikPak, the NAS and Telegram: what is in
 * Sơn's TorBox account, each torrent opening on its files (videos play, other files download),
 * and a box to send a magnet. Only his own account; there is no search for films here.
 */
public class TorBoxActivity extends AppCompatActivity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private TextView sub;
    private EditText magnet;
    private MorphButton add;
    private List<TorBox.Item> items;
    private String error;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        setSupportActionBar(bar);
        setTitle("TorBox");
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 0, 0, Ui.dp(this, 32));
        NestedScrollView sv = new NestedScrollView(this);
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        sub = Ui.text(this, "", 13, getColor(R.color.text2));
        sub.setPadding(Ui.dp(this, 22), 0, Ui.dp(this, 22), Ui.dp(this, 10));
        sub.setLineSpacing(0, 1.2f);
        box.addView(sub);

        magnet = new EditText(this);
        magnet.setHint("Dán link magnet:?xt=… để gửi lên TorBox");
        magnet.setTextSize(14);
        magnet.setMaxLines(3);
        magnet.setTextColor(getColor(R.color.text));
        magnet.setHintTextColor(getColor(R.color.hint));
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(getColor(R.color.surface));
        ib.setStroke(Ui.dp(this, 1), getColor(R.color.stroke));
        ib.setCornerRadius(Ui.dp(this, 14));
        magnet.setBackground(ib);
        magnet.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.setMargins(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 10));
        box.addView(magnet, ml);
        add = new MorphButton(this, "Gửi lên TorBox", getColor(R.color.accent));
        add.setOnClickListener(v -> send());
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, Ui.dp(this, 50));
        al.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 8));
        box.addView(add, al);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        box.addView(list);

        String m = getIntent().getStringExtra("magnet");
        if (m == null) m = clipboardMagnet();
        if (m != null) magnet.setText(m);
        if (!TorBox.hasKey(this)) TorrentQuick.keyDialog(this, this::reload);
        render();
    }

    @Override protected void onResume() { super.onResume(); handler.post(tick); }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    /** Every 4 s while something is still downloading on TorBox, else every 30 s. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            load();
            boolean going = false;
            if (items != null) for (TorBox.Item it : items) if (!it.ready) { going = true; break; }
            handler.postDelayed(this, going ? 4000 : 30_000);
        }
    };

    private void reload() {
        items = null;
        error = null;
        render();
        load();
    }

    private void load() {
        if (busy || !TorBox.hasKey(this)) return;
        busy = true;
        App.bg(() -> TorBox.list(this), l -> { busy = false; items = l; error = null; render(); },
                e -> { busy = false; error = App.errorText(e); render(); });
    }

    private String clipboardMagnet() {
        try {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) return null;
            CharSequence t = cm.getPrimaryClip().getItemAt(0).getText();
            if (t == null) return null;
            String s = t.toString().trim();
            return s.startsWith("magnet:?") ? s : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void send() {
        String m = magnet.getText().toString().trim();
        if (!m.startsWith("magnet:?") || m.length() < 20) {
            Fx.shake(magnet);
            Ui.snack(this, "Dán link bắt đầu bằng magnet:?");
            return;
        }
        if (!TorBox.hasKey(this)) { TorrentQuick.keyDialog(this, this::reload); return; }
        add.busy();
        App.bg(() -> TorBox.add(this, m), id -> add.ok(() -> {
            add.idle();
            magnet.setText("");
            Ui.snack(this, "TorBox đã nhận, xong thì bấm vào để xem");
            reload();
        }), e -> { add.idle(); Fx.shake(magnet); Ui.snack(this, App.errorText(e)); });
    }

    private void render() {
        list.removeAllViews();
        boolean key = TorBox.hasKey(this);
        String plan = TorBox.plan(this);
        sub.setText(!key ? "Chưa có khoá TorBox. Bấm \"Khoá TorBox\" bên dưới."
                : "Tài khoản TorBox của anh" + (plan.isEmpty() ? "" : " · gói " + plan)
                + (items != null ? " · " + items.size() + " torrent" : "")
                + ". TorBox tải trên máy chủ của họ, máy chỉ phát qua HTTPS.");
        LinearLayout g = Ui.group(this);
        list.addView(g);
        if (!key) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_key, "Khoá TorBox", "Chưa có · lấy ở torbox.app → Settings → API Key",
                    null, false, () -> TorrentQuick.keyDialog(this, this::reload)));
            return;
        }
        if (error != null) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_info, "Chưa đọc được TorBox", error, null, false, this::reload));
        } else if (items == null) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_refresh, "Đang tải danh sách…", null, null, false, null));
        } else if (items.isEmpty()) {
            g.addView(Ui.emptyView(this, R.drawable.ic_cloud, "TorBox chưa có gì",
                    "Dán magnet ở trên, hoặc bấm \"Xem trên TorBox\" khi gặp link magnet trong trình duyệt", null, null));
        } else {
            for (TorBox.Item it : items) {
                int vids = it.videos().size();
                String info = TorBox.info(it) + (it.ready && !it.files.isEmpty()
                        ? " · " + it.files.size() + " file" + (vids > 0 ? ", " + vids + " video" : "") : "");
                Ui.addRow(this, g, Ui.row(this, it.ready ? R.drawable.ic_folder : R.drawable.ic_cloud, it.name.isEmpty() ? "Torrent " + it.id : it.name,
                        info, it.ready ? null : Math.round(it.progress * 100) + "%", false, () -> open(it)));
            }
        }
        LinearLayout g2 = Ui.group(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 12);
        list.addView(g2, lp);
        Ui.addRow(this, g2, Ui.row(this, R.drawable.ic_key, "Khoá TorBox", "Đã lưu " + TorBox.keyHint(this),
                null, false, () -> TorrentQuick.keyDialog(this, this::reload)));
    }

    /** A torrent opens like a folder: its files, videos first. */
    private void open(TorBox.Item it) {
        if (!it.ready) { TorrentQuick.follow(this, null, it.id); return; }
        Ui.Sheet sh = new Ui.Sheet(this).header(it.name, TorBox.info(it), null, 0);
        List<TorBox.File> vids = it.videos();
        for (TorBox.File f : vids) {
            sh.add(R.drawable.ic_play, f.name, App.humanSize(f.size) + " · bấm để xem", null, false,
                    () -> TorrentQuick.playTorbox(this, it, f));
        }
        sh.group();
        for (TorBox.File f : it.files) {
            boolean v = f.video();
            sh.add(R.drawable.ic_download, (v ? "Tải về máy: " : "") + f.name, App.humanSize(f.size),
                    null, false, () -> download(it, f));
        }
        sh.group();
        sh.add(R.drawable.ic_delete, "Xoá khỏi TorBox", "Trả lại chỗ, không xoá gì trên máy", null, true, () ->
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setMessage("Xoá \"" + it.name + "\" khỏi TorBox?")
                        .setPositiveButton("Xoá", (d, w) -> App.bg(() -> { TorBox.delete(this, it.id); return true; },
                                ok -> { Ui.snack(this, "Đã xoá khỏi TorBox"); reload(); }, e -> Ui.snack(this, App.errorText(e))))
                        .setNegativeButton("Huỷ", null)
                        .show());
        sh.show();
    }

    private void download(TorBox.Item it, TorBox.File f) {
        App.bg(() -> TorBox.link(this, it.id, f.id), url -> {
            DownloadService.enqueueUrl(this, url, f.name, f.size);
            Ui.snack(this, "Đang tải " + f.name + " về " + DownloadService.folderName(this));
        }, e -> Ui.snack(this, App.errorText(e)));
    }
}
