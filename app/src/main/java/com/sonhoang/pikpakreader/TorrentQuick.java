package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import java.util.List;

/**
 * Straight from a magnet link to the player (Sơn 20/12): "Xem ngay" streams it on the phone (only the part about to
 * play is fetched, the files go when the player closes), "Xem trên TorBox" lets TorBox fetch it and plays TorBox's
 * HTTPS link. Both show a small waiting box, then ask which video when there are several.
 */
final class TorrentQuick {

    private TorrentQuick() { }

    /** A waiting box with a line of progress and "Huỷ". */
    static final class Wait {
        final AlertDialog d;
        final TextView line;
        volatile boolean cancelled;

        Wait(Activity a, String title) {
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            int p = Ui.dp(a, 22);
            box.setPadding(p, p / 2, p, 0);
            ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(true);
            box.addView(bar);
            line = Ui.text(a, "", 13, a.getColor(R.color.text2));
            line.setPadding(0, Ui.dp(a, 8), 0, 0);
            box.addView(line);
            d = new AlertDialog.Builder(a).setTitle(title).setView(box)
                    .setNegativeButton("Huỷ", (x, w) -> cancelled = true)
                    .setCancelable(false).show();
        }

        void set(String s) { line.setText(s); }
        void close() { try { d.dismiss(); } catch (Exception ignored) { } }
    }

    // ------------------------------------------------------------------ on the phone

    static void watchNow(Activity a, String magnet) {
        if (Prefs.torrentWifiOnly(a) && !TorrentStream.onWifi(a)) {
            Ui.snack(a, "Đang dùng 4G: bật wifi, hoặc tắt \"Chỉ khi có wifi\" trong mục Torrent");
            return;
        }
        TorrentStream.Job j = TorrentStream.watch(a, magnet);
        Wait w = new Wait(a, "Xem ngay");
        Handler h = new Handler(Looper.getMainLooper());
        // seeders and leechers from the trackers, so a dead torrent shows at once (Sơn 20/12)
        final String[] swarm = {"Đang hỏi tracker số seed…"};
        java.util.List<String> trs = TrackerScrape.trackers(magnet, null);
        if (trs.isEmpty()) swarm[0] = TrackerScrape.text(new TrackerScrape.Count(), false);
        else App.bg(() -> TrackerScrape.ask(TorrentStream.btih(magnet), trs), c -> swarm[0] = TrackerScrape.text(c, true),
                e -> swarm[0] = "");
        h.post(new Runnable() {
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (w.cancelled) { TorrentStream.stop(j); return; }
                if (j.failed) { w.close(); Ui.snack(a, j.state); return; }
                if (!j.ready()) {
                    w.set(j.state + (j.name.isEmpty() ? "" : "\n" + j.name) + (swarm[0].isEmpty() ? "" : "\n" + swarm[0]));
                    h.postDelayed(this, 500);
                    return;
                }
                w.close();
                if (j.videos.size() > 1) {
                    Ui.Sheet sh = new Ui.Sheet(a).title("Chọn video trong torrent");
                    if (!swarm[0].isEmpty()) sh.view(swarmLine(a, swarm[0]));
                    for (int idx : j.videos)
                        sh.add(R.drawable.ic_play, j.videoName(idx), App.humanSize(j.videoSize(idx)), null, false, () -> {
                            if (idx != j.file) TorrentStream.choose(j, idx);
                            play(a, j);
                        });
                    sh.show();
                } else play(a, j);
            }
        });
    }

    /** A line under a sheet's title with the torrent's seed and leech counts. */
    static android.widget.TextView swarmLine(Activity a, String text) {
        android.widget.TextView t = Ui.text(a, text, 13, a.getColor(R.color.text2));
        t.setPadding(Ui.dp(a, 22), 0, Ui.dp(a, 22), Ui.dp(a, 8));
        return t;
    }

    /** Fills {@code t} with the counts, asked in the background. */
    static void swarmInto(android.widget.TextView t, String magnet, byte[] torrent, String hash) {
        java.util.List<String> trs = TrackerScrape.trackers(magnet, torrent);
        if (trs.isEmpty()) { t.setText(TrackerScrape.text(new TrackerScrape.Count(), false)); return; }
        t.setText("Đang hỏi tracker số seed…");
        String h = hash != null ? hash : TorrentStream.btih(magnet);
        App.bg(() -> TrackerScrape.ask(h, trs), c -> {
            t.setText(TrackerScrape.text(c, true));
            if (c.known() && c.seeders < 5) t.setTextColor(0xFFFFB547);
        }, e -> t.setText(""));
    }

    private static void play(Activity a, TorrentStream.Job j) {
        Toasts.show(a, "Vừa tải vừa xem · thoát trình phát là tự xoá file tạm (muốn giữ: mục Torrent → Lưu vào máy)");
        Stream.play(a, TorrentStream.source(j), j.fileName(), null, null);
    }

    // ------------------------------------------------------------------ TorBox

    static void torbox(Activity a, String magnet) {
        if (!TorBox.hasKey(a)) { web(a, magnet); return; }
        Wait w = new Wait(a, "Xem trên TorBox");
        w.set("Đang gửi lên TorBox…");
        App.bg(() -> TorBox.add(a, magnet), id -> follow(a, w, id), e -> { w.close(); Ui.snack(a, App.errorText(e)); });
    }

    static final String WEB = "https://torbox.app/dashboard";

    /**
     * Without an API key (the free plan has none): the magnet goes on the clipboard and TorBox's own
     * site opens in the app's browser, where Sơn pastes it; signed in once, the browser keeps him in.
     */
    static void web(Activity a, String magnet) {
        if (magnet != null && !magnet.isEmpty()) {
            if (a instanceof WebBrowserActivity) ((WebBrowserActivity) a).copyQuiet(magnet);
            else {
                android.content.ClipboardManager cm = a.getSystemService(android.content.ClipboardManager.class);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("magnet", magnet));
            }
            Ui.snack(a, "Đã chép magnet: dán vào ô thêm torrent trên trang TorBox");
        }
        if (a instanceof WebBrowserActivity) ((WebBrowserActivity) a).openTab(WEB);
        else a.startActivity(new Intent(a, WebBrowserActivity.class).putExtra("url", WEB));
    }

    /** Waits for TorBox to have the torrent, then plays it. */
    static void follow(Activity a, Wait w0, int id) {
        Wait w = w0 != null ? w0 : new Wait(a, "Xem trên TorBox");
        Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            int fails;
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (w.cancelled) { Ui.snack(a, "TorBox vẫn tải tiếp, xem sau ở Thư viện → nguồn TorBox"); return; }
                App.bg(() -> TorBox.get(a, id), it -> {
                    if (w.cancelled) return;
                    if (!it.ready) {
                        w.set(TorBox.info(it) + (it.name.isEmpty() ? "" : "\n" + it.name));
                        h.postDelayed(this, 3000);
                        return;
                    }
                    w.close();
                    pick(a, it);
                }, e -> {
                    if (++fails >= 4) { w.close(); Ui.snack(a, App.errorText(e)); return; }
                    h.postDelayed(this, 4000);
                });
            }
        });
    }

    /** One video plays at once; several: a list to choose from. */
    static void pick(Activity a, TorBox.Item it) {
        List<TorBox.File> vs = it.videos();
        if (vs.isEmpty()) { Ui.snack(a, "Torrent này không có file video"); return; }
        if (vs.size() == 1) { playTorbox(a, it, vs.get(0)); return; }
        Ui.Sheet sh = new Ui.Sheet(a).title("Chọn video");
        for (TorBox.File f : vs) sh.add(R.drawable.ic_play, f.name, App.humanSize(f.size), null, false, () -> playTorbox(a, it, f));
        sh.show();
    }

    static void playTorbox(Activity a, TorBox.Item it, TorBox.File f) {
        App.bg(() -> TorBox.link(a, it.id, f.id),
                url -> Stream.playUrl(a, url, f.name, "torbox:" + it.id + ":" + f.id, null),
                e -> Ui.snack(a, App.errorText(e)));
    }

    /** Paste the TorBox API key (encrypted on the phone); empty removes it. {@code after} runs once saved. */
    static void keyDialog(Activity a, Runnable after) {
        android.widget.EditText e = new android.widget.EditText(a);
        e.setSingleLine(true);
        e.setHint("Khoá API TorBox");
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        android.widget.FrameLayout fl = new android.widget.FrameLayout(a);
        int pad = Ui.dp(a, 20);
        fl.setPadding(pad, pad / 2, pad, 0);
        fl.addView(e);
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("Khoá TorBox")
                .setMessage("Vào torbox.app → Settings → API Key, sao chép rồi dán vào đây. Khoá được mã hoá, chỉ lưu trên máy này. "
                        + "Để trống rồi Lưu để xoá khoá.")
                .setView(fl)
                .setPositiveButton("Lưu", (d, w) -> {
                    TorBox.setKey(a, e.getText().toString());
                    if (!TorBox.hasKey(a)) { after.run(); return; }
                    App.bg(() -> TorBox.checkPlan(a),
                            p -> { Ui.snack(a, "Đã lưu khoá TorBox" + (p.isEmpty() ? "" : " · gói " + p)); after.run(); },
                            err -> { Ui.snack(a, "Khoá chưa dùng được: " + App.errorText(err)); after.run(); });
                })
                .setNegativeButton("Thôi", null)
                .show();
    }
}
