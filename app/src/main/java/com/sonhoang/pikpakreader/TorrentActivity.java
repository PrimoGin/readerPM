package com.sonhoang.pikpakreader;

import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.ArrayList;
import java.util.List;

/** "Torrent": paste a magnet, choose where it downloads (NAS qBittorrent, PikPak, this phone), watch the lists. */
public class TorrentActivity extends BaseActivity {

    private static final String T_NAS = "nas", T_PIKPAK = "pikpak", T_PHONE = "phone", T_TORBOX = "torbox";
    private String[] TARGETS = {T_NAS, T_PIKPAK, T_TORBOX, T_PHONE};

    private EditText magnet;
    private MorphButton add;
    private String target;
    private PillTabs seg;
    private TextView targetHint;
    private LinearLayout nasBox, pikpakBox, phoneBox, torboxBox;
    private List<TorBox.Item> tbList;
    private String tbError;
    private boolean busyTb;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private List<QBit.Torrent> nasList;
    private List<PikPakApi.OfflineTask> cloudList;
    private String nasError, cloudError;
    private boolean busyNas, busyCloud;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        setSupportActionBar(bar);
        setTitle("Torrent & ed2k");
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 0, 0, Ui.dp(this, 32));
        NestedScrollView sv = new NestedScrollView(this);
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        magnet = new EditText(this);
        magnet.setHint("Dán link magnet:?xt=… hoặc ed2k://|file|…");
        magnet.setTextSize(14);
        magnet.setMaxLines(4);
        magnet.setTextColor(getColor(R.color.text));
        magnet.setHintTextColor(getColor(R.color.hint));
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(getColor(R.color.surface));
        ib.setStroke(Ui.dp(this, 1), getColor(R.color.stroke));
        ib.setCornerRadius(Ui.dp(this, 14));
        magnet.setBackground(ib);
        magnet.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.setMargins(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 12));
        box.addView(magnet, ml);

        boolean tb = Prefs.torboxOn(this);
        if (!tb) TARGETS = new String[]{T_NAS, T_PIKPAK, T_PHONE};
        seg = new PillTabs(this, tb ? new String[]{"NAS", "PikPak", "TorBox", "Trên máy"}
                : new String[]{"NAS qBittorrent", "PikPak", "Trên máy"}, getColor(R.color.accent));
        seg.setOnPick(i -> setTarget(TARGETS[i]));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 6));
        box.addView(seg, sl);
        targetHint = Ui.text(this, "", 12, getColor(R.color.text2));
        targetHint.setPadding(Ui.dp(this, 22), Ui.dp(this, 2), Ui.dp(this, 22), Ui.dp(this, 10));
        targetHint.setLineSpacing(0, 1.2f);
        box.addView(targetHint);

        add = new MorphButton(this, "Thêm torrent", getColor(R.color.accent));
        add.setOnClickListener(v -> addTorrent());
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, Ui.dp(this, 50));
        al.setMargins(Ui.dp(this, 14), Ui.dp(this, 2), Ui.dp(this, 14), Ui.dp(this, 6));
        box.addView(add, al);
        TextView openFile = Ui.text(this, "Hoặc mở file .torrent (tải trên máy)", 14, getColor(R.color.accent));
        openFile.setGravity(Gravity.CENTER);
        openFile.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
        openFile.setOnClickListener(v -> pickTorrent.launch(new String[]{"application/x-bittorrent", "application/octet-stream"}));
        box.addView(openFile);

        phoneBox = section(box);
        torboxBox = section(box);
        nasBox = section(box);
        pikpakBox = section(box);

        String m = getIntent().getStringExtra("magnet");
        if (m == null) m = MainActivity.magnetFrom(getIntent());
        if (m == null) m = clipboardMagnet();
        if (m != null) magnet.setText(m);
        if (Intent.ACTION_VIEW.equals(getIntent().getAction()) && getIntent().getData() != null
                && !"magnet".equals(getIntent().getData().getScheme()) && !"ed2k".equals(getIntent().getData().getScheme())) {
            openTorrentFile(getIntent().getData());
        }
        String asked = getIntent().getStringExtra("target");
        setTarget(m != null && m.startsWith("ed2k://") ? T_PIKPAK : asked != null ? asked : Nas.withQb(this) != null ? T_NAS
                : getSharedPreferences("settings", MODE_PRIVATE).getString("torrent_target", T_PIKPAK));

    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String m = intent.getStringExtra("magnet");
        if (m == null) m = MainActivity.magnetFrom(intent);
        if (m != null) magnet.setText(m);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 2500);
        }
    };

    private LinearLayout section(LinearLayout parent) {
        LinearLayout s = new LinearLayout(this);
        s.setOrientation(LinearLayout.VERTICAL);
        parent.addView(s);
        return s;
    }

    private String clipboardMagnet() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (t != null && (t.toString().trim().startsWith("magnet:?") || t.toString().trim().startsWith("ed2k://")))
                    return t.toString().trim();
            }
        } catch (Exception ignored) { }
        return null;
    }

    private void setTarget(String t) {
        if (!java.util.Arrays.asList(TARGETS).contains(t)) t = T_PHONE;
        target = t;
        getSharedPreferences("settings", MODE_PRIVATE).edit().putString("torrent_target", t).apply();
        int at = java.util.Arrays.asList(TARGETS).indexOf(t);
        seg.select(at < 0 ? TARGETS.length - 1 : at, false);
        Nas q = Nas.withQb(this);
        switch (t) {
            case T_NAS:
                targetHint.setText(q == null ? "Chưa có NAS nào bật qBittorrent. Vào Thư viện → chạm tên nguồn → Thêm NAS, bật mục qBittorrent."
                        : "NAS " + q.name + " tải (tải tuần tự để xem được khi đang tải dở). Xem qua wifi nhà hoặc Tailscale.");
                break;
            case T_PIKPAK:
                targetHint.setText("PikPak tải lên mây (Tải ngoại tuyến). Cần còn chỗ trống trong tài khoản PikPak.");
                break;
            case T_TORBOX:
                targetHint.setText(TorBox.hasKey(this)
                        ? "TorBox tải trên máy chủ của họ rồi phát qua HTTPS, máy không tải torrent. Gói miễn phí: 10 lượt/tháng, "
                        + "mỗi torrent tối đa 10 GB, file không mở trong 30 ngày thì bị xoá."
                        : "Gói free của TorBox không có API: bấm Thêm torrent để chép magnet và mở trang TorBox, dán vào đó. "
                        + "Có gói trả phí thì dán khoá API ở dòng \"Khoá TorBox\" bên dưới để xem ngay trong app.");
                break;
            default:
                targetHint.setText("Tải ngay trên điện thoại và xem trong lúc tải. Trong lúc xem, máy chia sẻ lại cho người khác "
                        + "(giới hạn 300 KB/s) bằng IP mạng của bạn. Xem xong bấm Dừng để xoá file."
                        + (Prefs.torrentWifiOnly(this) ? " Chỉ chạy khi có wifi." : ""));
        }
    }

    private void addTorrent() {
        String m = magnet.getText().toString().trim();
        boolean ed2k = m.startsWith("ed2k://");
        if ((!m.startsWith("magnet:?") && !ed2k) || m.length() < 20) {
            Fx.shake(magnet);
            toast("Dán link bắt đầu bằng magnet:? hoặc ed2k://");
            return;
        }
        if (ed2k && !T_PIKPAK.equals(target)) {
            setTarget(T_PIKPAK);
            toast("Link ed2k chỉ tải được qua PikPak (qBittorrent và tải trên máy không hỗ trợ ed2k). Bấm Thêm lần nữa để gửi.");
            return;
        }
        switch (target) {
            case T_NAS: {
                Nas q = Nas.withQb(this);
                if (q == null) { startActivity(new Intent(this, NasEditActivity.class)); return; }
                withFiles(m, picked -> {
                    add.busy();
                    App.bg(() -> {
                        if (picked == null) QBit.add(q, m);
                        else QBit.addPicked(q, picked.data, picked.hash, picked.skip);
                        return true;
                    }, ok -> add.ok(() -> {
                        add.idle();
                        toast("Đã gửi về qBittorrent trên " + q.name
                                + (picked != null && !picked.skip.isEmpty() ? " (" + picked.want.size() + " file đã chọn)" : ""));
                        magnet.setText("");
                        refresh();
                    }), e -> { add.idle(); Fx.shake(magnet); toast("Chưa gửi được: " + App.errorText(e)); });
                });
                break;
            }
            case T_TORBOX:
                if (!TorBox.hasKey(this)) { TorrentQuick.web(this, m); return; }
                add.busy();
                App.bg(() -> TorBox.add(this, m), id -> add.ok(() -> {
                    add.idle();
                    toast("TorBox đã nhận, xong thì bấm Xem");
                    magnet.setText("");
                    refresh();
                }), e -> { add.idle(); Fx.shake(magnet); toast(App.errorText(e)); });
                break;
            case T_PIKPAK:
                if (!api().isLoggedIn()) { toast("Đăng nhập PikPak trước (tab Thư viện)"); return; }
                add.busy();
                App.bg(() -> { api().addOffline(m); return true; }, ok -> add.ok(() -> {
                    add.idle();
                    toast("PikPak đã nhận, đang tải lên mây");
                    magnet.setText("");
                    refresh();
                }), e -> { add.idle(); Fx.shake(magnet); toast("PikPak chưa nhận: " + App.errorText(e)); });
                break;
            default:
                if (Prefs.torrentWifiOnly(this) && !TorrentStream.onWifi(this)) {
                    toast("Đang dùng 4G: bật wifi, hoặc tắt \"Chỉ khi có wifi\" ở cuối trang");
                    return;
                }
                withFiles(m, picked -> {
                    if (picked == null) TorrentStream.start(this, m);
                    else {
                        try {
                            java.io.File f = new java.io.File(AppDirs.sub(this, "torrent-files"), picked.hash + ".torrent");
                            java.nio.file.Files.write(f.toPath(), picked.data);
                            TorrentStream.startFile(this, f, picked.name, picked.want);
                        } catch (java.io.IOException e) {
                            TorrentStream.start(this, m);
                        }
                    }
                    magnet.setText("");
                    refresh();
                });
        }
    }

    /** What was ticked in the file list; null when the list could not be fetched (then the whole torrent goes). */
    private static final class Picked {
        byte[] data;
        String hash, name;
        java.util.Set<Integer> want, skip;
    }

    private interface OnPicked { void go(Picked p); }

    /**
     * Fetches the torrent's file list on the phone (a few seconds, up to a minute) and shows it to tick
     * what to download (Sơn 20/12). When nobody answers, the whole torrent goes as before.
     */
    private void withFiles(String m, OnPicked go) {
        if (m.startsWith("ed2k://")) { go.go(null); return; }
        add.busy();
        toast("Đang lấy danh sách file trong torrent…");
        App.bg(() -> TorrentStream.meta(this, m), data -> {
            add.idle();
            if (isFinishing()) return;
            TorrentPick.show(this, m, data, (want, skip, hash, name) -> {
                Picked p = new Picked();
                p.data = data;
                p.hash = hash;
                p.name = name;
                p.want = want;
                p.skip = skip;
                go.go(p);
            });
        }, e -> {
            add.idle();
            toast(App.errorText(e) + " · gửi cả torrent");
            go.go(null);
        });
    }

    // ------------------------------------------------------------------ lists

    private void refresh() {
        Nas q = Nas.withQb(this);
        if (q != null && !busyNas) {
            busyNas = true;
            App.bg(() -> QBit.list(q), l -> { busyNas = false; nasList = l; nasError = null; renderNas(q); },
                    e -> { busyNas = false; nasError = App.errorText(e); renderNas(q); });
        } else if (q == null) {
            nasBox.removeAllViews();
        }
        if (api().isLoggedIn() && !busyCloud) {
            busyCloud = true;
            App.bg(() -> api().offlineTasks(), l -> { busyCloud = false; cloudList = l; cloudError = null; renderCloud(); },
                    e -> { busyCloud = false; cloudError = App.errorText(e); renderCloud(); });
        }
        if (TorBox.hasKey(this) && !busyTb) {
            busyTb = true;
            App.bg(() -> TorBox.list(this), l -> { busyTb = false; tbList = l; tbError = null; renderTorbox(); },
                    e -> { busyTb = false; tbError = App.errorText(e); renderTorbox(); });
        } else if (!TorBox.hasKey(this)) renderTorbox();
        renderPhone();
    }

    // ---- TorBox (Sơn 20/12) ---------------------------------------------------------------------

    private void renderTorbox() {
        torboxBox.removeAllViews();
        if (!Prefs.torboxOn(this)) return;
        boolean key = TorBox.hasKey(this);
        if (!T_TORBOX.equals(target) && (!key || tbList == null || tbList.isEmpty())) return;
        String plan = TorBox.plan(this);
        header(torboxBox, "Trên TorBox" + (plan.isEmpty() ? "" : " · gói " + plan) + (tbList != null ? " · " + tbList.size() : ""));
        LinearLayout g = Ui.group(this);
        torboxBox.addView(g);
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_key, "Khoá TorBox",
                key ? "Đã lưu " + TorBox.keyHint(this) : "Chưa có · lấy ở torbox.app → Settings → API Key", null, false, this::torboxKeyDialog));
        if (!key) return;
        if (tbError != null) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_info, "Chưa đọc được danh sách TorBox", tbError, null, false, null));
            return;
        }
        if (tbList == null) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_refresh, "Đang tải danh sách…", null, null, false, null));
            return;
        }
        if (tbList.isEmpty()) {
            g.addView(Ui.emptyView(this, R.drawable.ic_cloud, "Chưa có torrent nào", "Dán magnet rồi bấm Thêm torrent, hoặc \"Xem trên TorBox\" trong trình duyệt", null, null));
            return;
        }
        for (TorBox.Item it : tbList) {
            Ui.addRow(this, g, item(it.ready ? R.drawable.ic_check_circle : R.drawable.ic_cloud, it.name, it.ready ? 1f : it.progress,
                    TorBox.info(it), getColor(it.ready ? R.color.green : R.color.blue),
                    it.ready ? "Xem" : null, () -> { if (it.ready) TorrentQuick.pick(this, it); else TorrentQuick.follow(this, null, it.id); },
                    () -> torboxMenu(it)));
        }
    }

    private void torboxMenu(TorBox.Item it) {
        Ui.Sheet sh = new Ui.Sheet(this).header(it.name, TorBox.info(it), null, 0);
        if (it.ready) {
            sh.add(R.drawable.ic_play, "Xem", () -> TorrentQuick.pick(this, it));
            sh.add(R.drawable.ic_download, "Tải về máy", "Tải file video từ TorBox bằng trình tải của app", null, false, () -> {
                List<TorBox.File> vs = it.videos();
                if (vs.isEmpty()) { toast("Không có file video"); return; }
                TorBox.File f = vs.get(0);
                App.bg(() -> TorBox.link(this, it.id, f.id), url -> {
                    DownloadService.enqueueUrl(this, url, f.name, f.size);
                    toast("Đang tải " + f.name);
                }, e -> toast(App.errorText(e)));
            });
        } else {
            sh.add(R.drawable.ic_play, "Chờ xong rồi xem", () -> TorrentQuick.follow(this, null, it.id));
        }
        sh.add(R.drawable.ic_delete, "Xoá khỏi TorBox", null, null, true,
                () -> App.bg(() -> { TorBox.delete(this, it.id); return true; }, ok -> refresh(), e -> toast(App.errorText(e))));
        sh.show();
    }

    private void torboxKeyDialog() {
        TorrentQuick.keyDialog(this, () -> {
            tbList = null;
            tbError = null;
            setTarget(target);
            refresh();
            renderTorbox();
        });
    }

    private void header(LinearLayout box, String text) {
        TextView t = Ui.text(this, text, 13, getColor(R.color.accent));
        t.setPadding(Ui.dp(this, 28), Ui.dp(this, 18), 0, Ui.dp(this, 8));
        box.addView(t);
    }

    private View item(int icon, String name, float progress, String info, int color,
                      String action, Runnable act, Runnable longPress) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        android.widget.ImageView ic = new android.widget.ImageView(this);
        ic.setImageResource(icon);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(color));
        row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        TextView n = Ui.text(this, name, 14, getColor(R.color.text));
        n.setMaxLines(2);
        n.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(n);
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1000);
        pb.setProgress(Math.round(progress * 1000));
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 5));
        pl.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
        mid.addView(pb, pl);
        TextView in = Ui.text(this, info, 12, getColor(R.color.text2));
        in.setMaxLines(2);
        mid.addView(in);
        row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        if (action != null) {
            TextView b = Ui.text(this, action, 13, getColor(R.color.text));
            b.setTypeface(null, android.graphics.Typeface.BOLD);
            b.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(getColor(R.color.stroke));
            bg.setCornerRadius(Ui.dp(this, 16));
            b.setBackground(bg);
            b.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
            b.setOnClickListener(v -> act.run());
            row.addView(b);
        }
        if (longPress != null) {
            android.util.TypedValue tv = new android.util.TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);
            row.setOnClickListener(v -> longPress.run());
            row.setOnLongClickListener(v -> { longPress.run(); return true; });
        }
        return row;
    }

    private static String eta(long s) {
        if (s <= 0 || s >= 8640000) return "";
        if (s < 60) return " · còn " + s + " giây";
        if (s < 3600) return " · còn " + (s / 60) + " phút";
        return " · còn " + (s / 3600) + " giờ " + (s % 3600 / 60) + " phút";
    }

    private void renderNas(Nas q) {
        nasBox.removeAllViews();
        header(nasBox, "Trên NAS · " + q.name + (nasList != null ? " · " + nasList.size() + " torrent" : ""));
        LinearLayout g = Ui.group(this);
        nasBox.addView(g);
        if (nasError != null) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_info, "Chưa vào được qBittorrent", nasError, null, false, null));
            return;
        }
        if (nasList == null) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_refresh, "Đang tải danh sách…", null, null, false, null));
            return;
        }
        if (nasList.isEmpty()) {
            g.addView(Ui.emptyView(this, R.drawable.ic_download, "Chưa có torrent nào", "Dán magnet ở trên rồi bấm Thêm torrent", null, null));
            return;
        }
        int shown = 0;
        for (QBit.Torrent t : nasList) {
            if (shown++ >= 30) break;
            boolean done = t.done();
            String info = done ? "Xong · " + App.humanSize(t.size) + (t.state.contains("UP") ? " · đang chia sẻ" : "")
                    : Math.round(t.progress * 100) + "% · " + App.humanSize(t.dlspeed) + "/s" + eta(t.eta)
                    + (t.seq ? "" : " · chưa tải tuần tự");
            boolean playable = done || t.progress >= 0.02;
            Ui.addRow(this, g, item(done ? R.drawable.ic_check_circle : R.drawable.ic_download, t.name, (float) t.progress, info,
                    getColor(done ? R.color.green : R.color.accent), playable ? "Xem" : null,
                    () -> watchNas(q, t), () -> nasMenu(q, t)));
        }
    }

    private void watchNas(Nas q, QBit.Torrent t) {
        toast("Đang mở " + t.name + "…");
        App.bg(() -> {
            QBit.Video v = QBit.mainVideo(q, t);
            String share = QBit.toShare(q, v.nasPath);
            return QBit.source(q, t, v, share);
        }, src -> Stream.play(this, src, t.name, "qb:" + t.hash, null), e -> toast(App.errorText(e)));
    }

    private void nasMenu(Nas q, QBit.Torrent t) {
        new Ui.Sheet(this).header(t.name, Math.round(t.progress * 100) + "% · " + App.humanSize(t.size), null, 0)
                .add(R.drawable.ic_play, "Xem", () -> watchNas(q, t))
                .add(R.drawable.ic_speed, t.seq ? "Tắt tải tuần tự" : "Bật tải tuần tự (để xem khi đang tải)",
                        () -> App.bg(() -> { QBit.sequential(q, t.hash); return true; }, ok -> refresh(), e -> toast(App.errorText(e))))
                .group()
                .add(R.drawable.ic_delete, "Xoá torrent, giữ file trên NAS", null, null, true,
                        () -> App.bg(() -> { QBit.delete(q, t.hash, false); return true; }, ok -> refresh(), e -> toast(App.errorText(e))))
                .hold(R.drawable.ic_delete, "xoá cả file trên NAS",
                        () -> App.bg(() -> { QBit.delete(q, t.hash, true); return true; }, ok -> refresh(), e -> toast(App.errorText(e))))
                .show();
    }

    private void renderCloud() {
        pikpakBox.removeAllViews();
        if (!api().isLoggedIn()) return;
        if (cloudList != null && cloudList.isEmpty() && !T_PIKPAK.equals(target)) return;
        header(pikpakBox, "Trên PikPak" + (cloudList != null ? " · " + cloudList.size() + " nhiệm vụ" : ""));
        LinearLayout g = Ui.group(this);
        pikpakBox.addView(g);
        if (cloudError != null) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_info, "Chưa đọc được nhiệm vụ PikPak", cloudError, null, false, null));
            return;
        }
        if (cloudList == null) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_refresh, "Đang tải danh sách…", null, null, false, null));
            return;
        }
        if (cloudList.isEmpty()) {
            g.addView(Ui.emptyView(this, R.drawable.ic_cloud, "Chưa có nhiệm vụ nào", "Torrent gửi lên PikPak sẽ hiện ở đây", null, null));
            return;
        }
        for (PikPakApi.OfflineTask t : cloudList) {
            String info = t.done() ? "Xong · " + App.humanSize(t.size) + " · trong thư mục My Pack"
                    : t.failed() ? "Lỗi: " + (t.message.isEmpty() ? "PikPak không tải được" : t.message)
                    : t.progress + "% · PikPak đang tải";
            Ui.addRow(this, g, item(t.done() ? R.drawable.ic_check_circle : t.failed() ? R.drawable.ic_info : R.drawable.ic_cloud, t.name, t.progress / 100f, info,
                    getColor(t.done() ? R.color.green : t.failed() ? R.color.red : R.color.blue),
                    t.done() && !t.fileId.isEmpty() ? "Mở" : null, () -> openCloud(t), () -> cloudMenu(t)));
        }
    }

    private void openCloud(PikPakApi.OfflineTask t) {
        App.bg(() -> api().getFile(t.fileId), f -> {
            if (f.isFolder()) {
                startActivity(new Intent(this, MainActivity.class).putExtra("openFolder", f.id).putExtra("openFolderName", f.name));
            } else if (f.isVideo()) {
                List<PikPakApi.PFile> one = new ArrayList<>();
                one.add(f);
                List<Library.Entry> es = Library.build(one);
                if (!es.isEmpty()) PlayerLauncher.play(this, es.get(0), f, null, null);
            } else {
                resolve(f, this::openWithOtherApp);
            }
        }, e -> toast(App.errorText(e)));
    }

    private void cloudMenu(PikPakApi.OfflineTask t) {
        Ui.Sheet sh = new Ui.Sheet(this).header(t.name, t.progress + "%", null, 0);
        if (t.done() && !t.fileId.isEmpty()) sh.add(R.drawable.ic_play, "Mở", () -> openCloud(t));
        sh.add(R.drawable.ic_delete, "Xoá nhiệm vụ (file đã tải vẫn giữ)", null, null, true,
                () -> App.bg(() -> { api().deleteOfflineTask(t.id); return true; }, ok -> refresh(), e -> toast(App.errorText(e))));
        sh.show();
    }

    private void renderPhone() {
        phoneBox.removeAllViews();
        boolean any = !TorrentStream.JOBS.isEmpty();
        if (!any && !T_PHONE.equals(target)) return;
        header(phoneBox, "Trên máy" + (any ? " · " + TorrentStream.JOBS.size() : ""));
        LinearLayout g = Ui.group(this);
        phoneBox.addView(g);
        for (TorrentStream.Job j : TorrentStream.JOBS) {
            boolean ready = j.ready() && !j.failed;
            Ui.addRow(this, g, item(j.failed ? R.drawable.ic_info : R.drawable.ic_download, j.ready() ? j.fileName() : j.name, j.progress(), j.info(),
                    getColor(j.failed ? R.color.red : R.color.accent), ready ? "Xem" : j.failed ? "Bỏ" : null,
                    () -> {
                        if (j.failed) { TorrentStream.stop(j); renderPhone(); return; }
                        Stream.play(this, TorrentStream.source(j), j.fileName(), null, null);
                    }, () -> new Ui.Sheet(this).header(j.name, j.info(), null, 0)
                            .add(R.drawable.ic_play, "Xem", () -> { if (j.ready()) Stream.play(this, TorrentStream.source(j), j.fileName(), null, null); })
                            .add(R.drawable.ic_view_list, "Chọn video khác" + (j.videos.size() > 1 ? " (" + j.videos.size() + " video)" : ""),
                                    j.videos.size() > 1 ? "Đang tải: " + j.fileName() : "Torrent này chỉ có một video", null, false,
                                    () -> { if (j.videos.size() > 1) chooseVideo(j); })
                            .add(R.drawable.ic_download, j.saved ? "Đã lưu vào " + DownloadService.folderName(this)
                                            : j.keep ? "Sẽ lưu vào " + DownloadService.folderName(this) + " khi tải xong"
                                            : j.complete() ? "Lưu vào " + DownloadService.folderName(this) : "Tải hết rồi lưu vào máy",
                                    "File giữ lại sau khi xoá torrent", null, false, () -> {
                                        if (j.saved || j.keep) return;
                                        TorrentStream.keep(this, j);
                                        toast(j.complete() ? "Đang lưu ra " + DownloadService.folderName(this)
                                                : "Tải xong sẽ tự lưu ra " + DownloadService.folderName(this));
                                        renderPhone();
                                    })
                            .add(j.paused ? R.drawable.ic_play : R.drawable.ic_pause, j.paused ? "Tải tiếp" : "Tạm dừng",
                                    j.paused ? null : "Giữ phần đã tải, bấm Tải tiếp khi muốn", null, false,
                                    () -> { TorrentStream.pause(j, !j.paused); renderPhone(); })
                            .add(R.drawable.ic_stop, "Dừng và xoá file trên máy", null, null, true, () -> { TorrentStream.stop(j); renderPhone(); })
                            .show()));
        }
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_lock, "Chỉ khi có wifi",
                "Không tải torrent trên máy bằng 4G", Prefs.torrentWifiOnly(this), v -> {
                    Prefs.setTorrentWifiOnly(this, v);
                    setTarget(target);
                }));
    }

    // ---- .torrent files: downloaded on the phone ----------------------------------------------

    private final androidx.activity.result.ActivityResultLauncher<String[]> pickTorrent = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.OpenDocument(), u -> { if (u != null) openTorrentFile(u); });

    private void openTorrentFile(android.net.Uri u) {
        if (Prefs.torrentWifiOnly(this) && !TorrentStream.onWifi(this)) {
            toast("Đang dùng 4G: bật wifi, hoặc tắt \"Chỉ khi có wifi\" ở cuối trang");
            return;
        }
        App.bg(() -> {
            java.io.File dir = AppDirs.sub(this, "torrent-files");
            String name = "file";
            try (android.database.Cursor c = getContentResolver().query(u, null, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    int k = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if (k >= 0 && c.getString(k) != null) name = c.getString(k);
                }
            } catch (Exception ignored) { }
            java.io.File f = new java.io.File(dir, System.currentTimeMillis() + ".torrent");
            try (java.io.InputStream in = getContentResolver().openInputStream(u);
                 java.io.OutputStream out = new java.io.FileOutputStream(f)) {
                byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
            }
            return new Object[]{f, java.nio.file.Files.readAllBytes(f.toPath())};
        }, r -> TorrentPick.show(this, (byte[]) r[1], (want, skip, hash, name) -> {
            TorrentStream.startFile(this, (java.io.File) r[0], name, want);
            setTarget(T_PHONE);
            toast("Đang tải " + name + " trên máy");
            refresh();
        }), e -> toast("Không mở được file torrent: " + App.errorText(e)));
    }

    /** A torrent with several videos: pick which one to download and watch. */
    private void chooseVideo(TorrentStream.Job j) {
        Ui.Sheet sh = new Ui.Sheet(this).title("Chọn video trong torrent");
        for (int idx : j.videos) {
            sh.add(idx == j.file ? R.drawable.ic_check : R.drawable.ic_play, j.videoName(idx), App.humanSize(j.videoSize(idx)), null, false, () -> {
                TorrentStream.choose(j, idx);
                toast("Đã chuyển sang " + j.videoName(idx));
                renderPhone();
            });
        }
        sh.show();
    }
}
