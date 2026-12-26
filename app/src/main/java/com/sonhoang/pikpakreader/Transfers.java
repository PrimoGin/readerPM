package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** "Đang tải": downloads (pause / resume / cancel) and "Tải tạm" jobs, refreshed while open. */
public final class Transfers {

    private Transfers() { }

    /** Jobs that still need attention (running, queued or paused). */
    public static int activeCount() {
        int n = MediaCache.running().size();
        for (DownloadService.Job j : DownloadService.ALL) if (j.state <= 1) n++;
        return n;
    }

    private static final Map<String, long[]> LAST = new HashMap<>();   // fileId -> {bytes, time, speed}

    public static void show(Activity a) {
        BottomSheetDialog d = new BottomSheetDialog(a);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 18));
        TextView head = Ui.text(a, "", 17, a.getColor(R.color.text));
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        head.setPadding(Ui.dp(a, 18), Ui.dp(a, 6), Ui.dp(a, 18), Ui.dp(a, 10));
        root.addView(head);
        LinearLayout rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        root.addView(rows);
        TextView clear = Ui.text(a, "Xoá các mục đã xong", 13, a.getColor(R.color.accent));
        clear.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 4));
        root.addView(clear);
        TextView all = Ui.text(a, "", 13, a.getColor(R.color.accent));
        all.setPadding(Ui.dp(a, 18), Ui.dp(a, 10), Ui.dp(a, 18), Ui.dp(a, 4));
        root.addView(all, 2);
        androidx.core.widget.NestedScrollView sv = new androidx.core.widget.NestedScrollView(a);
        sv.addView(root);
        d.setContentView(sv);
        View parent = (View) sv.getParent();
        if (parent != null) parent.setBackgroundColor(a.getColor(R.color.surface));

        Handler h = new Handler(Looper.getMainLooper());
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            fill(a, rows, head, clear);
            paintAll(all);
            h.postDelayed(tick[0], 800);
        };
        clear.setOnClickListener(v -> { DownloadService.clearFinished(); fill(a, rows, head, clear); });
        all.setOnClickListener(v -> {
            int[] c = DownloadService.counts();
            if (c[0] + c[1] > 0) DownloadService.pauseAll(); else DownloadService.resumeAll();
            fill(a, rows, head, clear);
            paintAll(all);
        });
        d.setOnDismissListener(x -> h.removeCallbacks(tick[0]));
        tick[0].run();
        d.show();
    }

    private static void fill(Activity a, LinearLayout rows, TextView head, TextView clear) {
        rows.removeAllViews();
        int active = activeCount();
        head.setText(active > 0 ? "Đang tải · " + active : "Tải về");
        boolean finished = false;

        // "Tải tạm" (into the app's own storage, for offline viewing)
        List<String> temp = MediaCache.running();
        for (String id : temp) {
            String name = id;
            for (JSONObject o : Prefs.offline(a)) {
                if (id.equals(o.optString("id"))) {
                    name = o.optString("code").isEmpty() ? o.optString("name") : o.optString("code");
                    break;
                }
            }
            long[] p = MediaCache.progress(id);
            long done = p == null ? 0 : p[0], size = p == null ? 0 : p[1];
            long now = System.currentTimeMillis();
            long[] last = LAST.get(id);
            long speed = 0;
            if (last != null && now - last[1] >= 700) {
                speed = Math.max(0, (done - last[0]) * 1000 / (now - last[1]));
                LAST.put(id, new long[]{done, now, speed});
            } else if (last != null) speed = last[2];
            else LAST.put(id, new long[]{done, now, 0});
            String info = (size > 0 ? App.humanSize(done) + " / " + App.humanSize(size) : App.humanSize(done))
                    + (speed > 0 ? " · " + App.humanSize(speed) + "/s" + eta(size - done, speed) : "")
                    + " · xem offline khi đủ 100%";
            rows.addView(row(a, R.drawable.ic_cloud, name + " · Tải tạm", done, size, info, a.getColor(R.color.green),
                    0, null, R.drawable.ic_close, () -> MediaCache.cancel(id)));
        }

        for (DownloadService.Job j : DownloadService.ALL) {
            if (j.dropped && j.state >= 2) { DownloadService.remove(j); continue; }   // given up: gone once stopped
            String info;
            int act0 = 0, act1 = 0;
            Runnable r0 = null, r1 = null;
            int color = a.getColor(R.color.accent);
            switch (j.state) {
                case 0:
                case 1:
                    if (j.paused && j.expired) {
                        // the link ran out: what was saved is kept; a link caught again on the page carries on
                        info = DownloadService.jobText(j);
                        color = 0xFFE69B2E;     // orange: stopped, nothing lost
                        act1 = R.drawable.ic_play;
                        r1 = () -> DownloadService.resume(j);
                        String page = j.referer;
                        if (page != null && page.startsWith("http")) {
                            act0 = R.drawable.ic_globe;
                            r0 = () -> a.startActivity(new android.content.Intent(a, WebBrowserActivity.class).putExtra("url", page));
                        }
                    } else if (j.paused) {
                        info = "Đã tạm dừng · " + App.humanSize(j.done) + (j.size > 0 ? " / " + App.humanSize(j.size) : "");
                        act1 = R.drawable.ic_play;
                        r1 = () -> DownloadService.resume(j);
                    } else if (j.state == 0 && j.tries == 0) {
                        info = "Đang chờ";
                        act1 = R.drawable.ic_pause;
                        r1 = () -> DownloadService.pause(j);
                    } else {
                        info = DownloadService.jobText(j)
                                + (j.state == 1 && j.speed > 0 ? eta(j.size - j.done, j.speed) : "");
                        act1 = R.drawable.ic_pause;
                        r1 = () -> DownloadService.pause(j);
                    }
                    break;
                case 2: info = "Đã lưu · " + DownloadService.folderName(a); color = a.getColor(R.color.green); finished = true; break;
                case 3: info = "Lỗi: " + j.error; color = a.getColor(R.color.danger); finished = true; break;
                default: info = "Đã huỷ"; color = a.getColor(R.color.text2); finished = true;
            }
            boolean live = j.state <= 1;
            // the cancelled row's icon is no longer an X: it read as a button that did nothing (Sơn 26/12)
            int icon = live ? R.drawable.ic_download : j.state == 2 ? R.drawable.ic_check_circle
                    : j.state == 3 ? R.drawable.ic_info : R.drawable.ic_block;
            boolean logged = DownloadService.hasLog(a, j);
            if (logged && (j.state == 3 || j.paused && j.expired)) info += " · chạm để xem nhật ký";
            View r = row(a, icon, j.name(), j.done,
                    j.state == 2 ? Math.max(1, j.done) : j.size, info, color, act0, r0, act1, r1,
                    live || j.state >= 3 ? R.drawable.ic_close : 0, live ? () -> giveUp(a, j) : j.state >= 3 ? () -> {
                        DownloadService.remove(j);
                        fill(a, rows, head, clear);
                    } : null);
            if (logged) {
                // the download's log (Sơn 25/12): what the server answered, to copy and send
                android.util.TypedValue tv = new android.util.TypedValue();
                a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
                r.setBackgroundResource(tv.resourceId);
                r.setOnClickListener(v -> showLog(a, j));
            }
            rows.addView(r);
        }

        if (rows.getChildCount() == 0) {
            TextView t = Ui.text(a, "Chưa có gì đang tải.\nTải về và Tải tạm sẽ hiện ở đây kèm tốc độ và thời gian còn lại.",
                    14, a.getColor(R.color.text2));
            t.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), Ui.dp(a, 8));
            t.setLineSpacing(0, 1.2f);
            rows.addView(t);
        }
        clear.setVisibility(finished ? View.VISIBLE : View.GONE);
    }

    /** X on a running or paused row: asked first when something was saved, as the iPhone app ("Bỏ tải"). */
    private static void giveUp(Activity a, DownloadService.Job j) {
        if (j.done <= 0) { DownloadService.discard(j); return; }
        ConfirmDialog.show(a, "Bỏ tải “" + j.name() + "”?", "Phần đã tải (" + App.humanSize(j.done) + ") sẽ bị xoá.", "Bỏ tải",
                () -> DownloadService.discard(j));
    }

    /** The log of one download, newest lines at the bottom, with "Sao chép nhật ký". */
    private static void showLog(Activity a, DownloadService.Job j) {
        String all = DownloadService.logText(a, j);
        String shown = all.length() > 12000 ? "…\n" + all.substring(all.length() - 12000) : all;
        TextView t = Ui.text(a, shown, 11, a.getColor(R.color.text));
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        int p = Ui.dp(a, 16);
        t.setPadding(p, Ui.dp(a, 8), p, Ui.dp(a, 8));
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(t);
        sv.post(() -> sv.fullScroll(View.FOCUS_DOWN));
        new android.app.AlertDialog.Builder(a)
                .setTitle("Nhật ký tải")
                .setView(sv)
                .setPositiveButton("Sao chép nhật ký", (dlg, w) -> {
                    android.content.ClipboardManager cm = a.getSystemService(android.content.ClipboardManager.class);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Nhật ký tải", all));
                    Toasts.show(a, "Đã chép nhật ký tải");
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    /** "Dừng hết" while something downloads, "Tiếp tục hết" when all are paused. */
    private static void paintAll(TextView all) {
        int[] c = DownloadService.counts();
        all.setVisibility(c[0] + c[1] + c[2] > 0 ? View.VISIBLE : View.GONE);
        all.setText(c[0] + c[1] > 0 ? "Dừng hết" : "Tiếp tục hết (" + c[2] + " file)");
    }

    private static String eta(long left, long speed) {
        if (left <= 0 || speed <= 0) return "";
        long s = left / speed;
        if (s < 60) return " · còn " + s + " giây";
        if (s < 3600) return " · còn " + (s / 60) + " phút";
        return " · còn " + (s / 3600) + " giờ " + (s % 3600 / 60) + " phút";
    }

    private static View row(Activity a, int icon, String name, long done, long size, String info, int color,
                            int act1, Runnable r1, int act2, Runnable r2) {
        return row(a, icon, name, done, size, info, color, 0, null, act1, r1, act2, r2);
    }

    private static View row(Activity a, int icon, String name, long done, long size, String info, int color,
                            int act0, Runnable r0, int act1, Runnable r1, int act2, Runnable r2) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(a, 18), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));
        // outline icons in the colour of the state (emoji are drawn as coloured boxes on some phones)
        android.widget.ImageView ic = new android.widget.ImageView(a);
        ic.setImageResource(icon);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(color));
        row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24)));

        LinearLayout mid = new LinearLayout(a);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 4), 0);
        TextView n = Ui.text(a, name, 14, a.getColor(R.color.text));
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        mid.addView(n);
        ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1000);
        pb.setIndeterminate(size <= 0 && done == 0 && act2 != 0);
        pb.setProgress(size > 0 ? (int) Math.min(1000, done * 1000 / size) : 0);
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, Ui.dp(a, 6));
        pl.setMargins(0, Ui.dp(a, 5), 0, Ui.dp(a, 3));
        mid.addView(pb, pl);
        TextView in = Ui.text(a, info, 12, a.getColor(R.color.text2));
        in.setMaxLines(2);
        mid.addView(in);
        row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));

        if (act0 != 0) row.addView(button(a, act0, r0));
        if (act1 != 0) row.addView(button(a, act1, r1));
        if (act2 != 0) row.addView(button(a, act2, r2));
        return row;
    }

    private static View button(Activity a, int icon, Runnable r) {
        android.widget.ImageView b = new android.widget.ImageView(a);
        b.setImageResource(icon);
        b.setImageTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.text2)));
        b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        int pad = Ui.dp(a, 11);
        b.setPadding(pad, pad, pad, pad);
        b.setContentDescription(icon == R.drawable.ic_play ? "Tiếp tục" : icon == R.drawable.ic_pause ? "Tạm dừng"
                : icon == R.drawable.ic_globe ? "Mở lại trang" : "Bỏ tải hoặc xoá khỏi danh sách");
        android.util.TypedValue tv = new android.util.TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
        b.setBackgroundResource(tv.resourceId);
        b.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        b.setOnClickListener(v -> r.run());
        return b;
    }
}
