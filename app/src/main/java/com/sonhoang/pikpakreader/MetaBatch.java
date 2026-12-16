package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.app.NotificationCompat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * "Lấy thông tin phim cả thư mục": walks a folder and its sub-folders, finds movie codes and fetches
 * their metadata + cover into the cache, one at a time (kind to the sites), with progress and stop.
 */
public final class MetaBatch {

    private MetaBatch() { }

    private static final int MAX_FOLDERS = 3000;
    private static final int NOTIF_ID = 4301;

    public static volatile boolean running, cancel;
    public static volatile String place = "", stage = "";
    public static volatile int folders, codes, done, found, had, missing, errors;

    public static void start(Activity a, PikPakApi.Share share, Nas nas, String folderId, String folderName, Runnable onClose) {
        if (running) { show(a, onClose); return; }
        Context c = a.getApplicationContext();
        running = true;
        cancel = false;
        place = folderName;
        stage = "Đang quét thư mục…";
        folders = codes = done = found = had = missing = errors = 0;
        // runs in the background service: goes on with the screen off or the app in the background,
        // with its progress in the service's notification
        DownloadService.hold(c, "metabatch", new DownloadService.Bg() {
            @Override public String title() { return "Lấy thông tin phim · " + place; }
            @Override public String text() { return codes > 0 && done > 0 ? done + "/" + codes + " phim" : stage; }
            @Override public int percent() { return codes > 0 && done > 0 ? Math.min(100, done * 100 / codes) : -1; }
            @Override public boolean active() { return running; }
        });
        new Thread(() -> {
            try { run(c, share, nas, folderId); }
            catch (Exception e) { stage = "Dừng vì lỗi: " + App.errorText(e); }
            finally {
                running = false;
                DownloadService.release("metabatch");
                notifyDone(c);
            }
        }, "meta-batch").start();
        show(a, onClose);
    }

    private static void run(Context c, PikPakApi.Share share, Nas nas, String root) throws Exception {
        PikPakApi api = App.api(c);
        Set<String> found = new LinkedHashSet<>();
        // the folder each code was found in, for the "không tìm thấy" list in Settings
        java.util.Map<String, String> folderOf = new java.util.HashMap<>(), nameOf = new java.util.HashMap<>();
        nameOf.put(root, place);
        ArrayDeque<String> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty() && !cancel && folders < MAX_FOLDERS) {
            String id = queue.poll();
            List<PikPakApi.PFile> files = nas != null ? Stream.toFiles(nas, NasFs.list(nas, Stream.pathOf(nas, id)))
                    : share == null ? api.list(id) : api.shareList(share, id);
            folders++;
            List<Library.Entry> built = Library.build(files);
            MovieIndex.add(c, built, share);
            for (Library.Entry e : built) {
                if (e.type == Library.FOLDER) { queue.add(e.file.id); nameOf.put(e.file.id, e.file.name); }
                else if (e.type == Library.MOVIE) {
                    String code = Prefs.metaCode(c, e);
                    if (code != null) { found.add(code); if (!folderOf.containsKey(code)) folderOf.put(code, id); }
                }
            }
            codes = found.size();
            stage = "Đang quét: " + folders + " thư mục, thấy " + codes + " mã phim";
            Thread.sleep(120);
        }
        List<String> list = new ArrayList<>(found);
        stage = "Đang lấy thông tin " + list.size() + " phim (4 phim cùng lúc)…";
        // 4 movies at a time: about 4x faster, still gentle on the sites
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        for (String code : list) {
            pool.execute(() -> {
                if (cancel) return;
                int r = MetaFetcher.fetchNow(c, code);
                if (r == 0) {
                    String fid = folderOf.get(code);
                    MetaMissing.add(c, code, fid, nameOf.get(fid), share, nas);
                } else if (r >= 1) MetaMissing.remove(c, code);
                synchronized (MetaBatch.class) {
                    if (r == 2) had++;
                    else if (r == 1) MetaBatch.found++;
                    else if (r == 0) missing++;
                    else errors++;
                    done++;
                }
                stage = "Đang lấy " + code;
                if (r >= 1) {
                    MovieMeta m = MetaFetcher.cached(c, code);
                    if (m != null) ImageLoader.prefetch(c, m.cover);
                }
                if (r == -1) {
                    try { Thread.sleep(1500); } catch (InterruptedException ignored) { }   // network trouble: back off
                }
            });
        }
        pool.shutdown();
        while (!pool.awaitTermination(500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            if (cancel) { pool.shutdownNow(); break; }
        }
        stage = cancel ? "Đã dừng" : "Xong";
    }

    // ------------------------------------------------------------------ progress UI

    public static String summary() {
        return "Thấy " + codes + " mã phim trong " + folders + " thư mục"
                + (done > 0 ? "\nĐã xử lý " + done + "/" + codes + ": mới lấy " + found + ", đã có sẵn " + had
                + (missing > 0 ? ", không tìm thấy " + missing : "")
                + (errors > 0 ? ", lỗi mạng " + errors : "") : "");
    }

    /** Live progress; {@code onClose} runs when the dialog closes (to redraw covers). */
    public static void show(Activity a, Runnable onClose) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 22);
        box.setPadding(pad, Ui.dp(a, 6), pad, 0);
        TextView st = Ui.text(a, "", 15, a.getColor(R.color.text));
        box.addView(st);
        ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1000);
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.accent)));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, Ui.dp(a, 8));
        pl.setMargins(0, Ui.dp(a, 12), 0, Ui.dp(a, 10));
        box.addView(pb, pl);
        TextView sum = Ui.text(a, "", 13, a.getColor(R.color.text2));
        sum.setLineSpacing(0, 1.25f);
        box.addView(sum);
        TextView note = Ui.text(a, "Chạy tiếp khi đóng hộp này, tắt màn hình hay ra ngoài app. Mỗi phim lấy một lần, lần sau mở thư mục là có ngay ảnh bìa.",
                12, a.getColor(R.color.text2));
        note.setPadding(0, Ui.dp(a, 10), 0, 0);
        box.addView(note);

        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("Lấy thông tin phim · " + place)
                .setView(box)
                .setPositiveButton("Đóng", null)
                .setNegativeButton("Dừng", (x, y) -> cancel = true)
                .create();
        Handler h = new Handler(Looper.getMainLooper());
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            st.setText(stage);
            sum.setText(summary());
            pb.setIndeterminate(running && done == 0);
            pb.setProgress(codes > 0 ? done * 1000 / codes : 0);
            if (!running && d.getButton(AlertDialog.BUTTON_NEGATIVE) != null)
                d.getButton(AlertDialog.BUTTON_NEGATIVE).setVisibility(android.view.View.GONE);
            h.postDelayed(tick[0], 500);
        };
        d.setOnShowListener(x -> tick[0].run());
        d.setOnDismissListener(x -> {
            h.removeCallbacks(tick[0]);
            if (onClose != null) onClose.run();
        });
        d.show();
    }

    private static NotificationManager channel(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("meta", "Lấy thông tin phim", NotificationManager.IMPORTANCE_LOW));
        }
        return nm;
    }

    private static void notifyDone(Context c) {
        try {
            channel(c).notify(NOTIF_ID, new NotificationCompat.Builder(c, "meta")
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Lấy thông tin phim: " + stage.toLowerCase())
                    .setContentText("Mới lấy " + found + ", đã có " + had + (missing > 0 ? ", không thấy " + missing : ""))
                    .setAutoCancel(true)
                    .build());
        } catch (Exception ignored) { }
    }
}
