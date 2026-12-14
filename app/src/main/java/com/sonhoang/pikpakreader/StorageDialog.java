package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

/** "Dung lượng": PikPak quota and what the app keeps on the phone, as coloured meters. */
public final class StorageDialog {

    private StorageDialog() { }

    public static void show(Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(a, 22);
        box.setPadding(pad, Ui.dp(a, 8), pad, 0);

        TextView cloudHead = Ui.text(a, "☁  PikPak · đang tải…", 15, a.getColor(R.color.text));
        box.addView(cloudHead);
        LinearLayout cloudBar = new LinearLayout(a);
        box.addView(cloudBar, new LinearLayout.LayoutParams(-1, -2));
        TextView cloudNote = Ui.text(a, "", 12, a.getColor(R.color.text2));
        box.addView(cloudNote);

        TextView phoneHead = Ui.text(a, "📱  Trên máy · đang tính…", 15, a.getColor(R.color.text));
        LinearLayout.LayoutParams ph = new LinearLayout.LayoutParams(-1, -2);
        ph.setMargins(0, Ui.dp(a, 22), 0, 0);
        box.addView(phoneHead, ph);
        LinearLayout phoneBar = new LinearLayout(a);
        box.addView(phoneBar, new LinearLayout.LayoutParams(-1, -2));
        TextView phoneNote = Ui.text(a, "", 12, a.getColor(R.color.text2));
        phoneNote.setLineSpacing(0, 1.25f);
        box.addView(phoneNote);

        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("Dung lượng")
                .setView(box)
                .setPositiveButton("Dọn bộ nhớ đệm…", (d, w) -> SettingsDialog.cacheDialog(a, null))
                .setNegativeButton("Đóng", null)
                .show();

        App.bg(() -> App.api(a).quota(), q -> {
            if (!dlg.isShowing()) return;
            long limit = q[0], used = q[1];
            if (limit <= 0) { cloudHead.setText("☁  PikPak · đã dùng " + App.humanSize(used)); return; }
            double r = (double) used / limit;
            int color = r >= 0.98 ? 0xFFFF6B6B : r >= 0.9 ? 0xFFFFB547 : a.getColor(R.color.accent);
            cloudHead.setText("☁  PikPak · " + App.humanSize(used) + " / " + App.humanSize(limit));
            cloudBar.removeAllViews();
            cloudBar.addView(spaced(a, Ui.meter(a, limit, new long[]{used}, new int[]{color})));
            long free = Math.max(0, limit - used);
            cloudNote.setText(r >= 0.9 ? "Sắp đầy, chỉ còn " + App.humanSize(free) + ". Lưu rồi phát cần chỗ trống tạm thời."
                    : "Còn trống " + App.humanSize(free));
            cloudNote.setTextColor(r >= 0.9 ? color : a.getColor(R.color.text2));
        }, e -> { if (dlg.isShowing()) cloudHead.setText("☁  PikPak · chưa lấy được (" + App.errorText(e) + ")"); });

        App.bg(() -> {
            java.io.File base = AppDirs.base(a);
            long media = MediaCache.totalBytes(a);
            long img = SettingsDialog.size(new java.io.File(base, "img"));
            long other = SettingsDialog.size(new java.io.File(base, "meta")) + SettingsDialog.size(new java.io.File(base, "subs"));
            long web = SettingsDialog.size(a.getCacheDir()) + SettingsDialog.size(new java.io.File(a.getFilesDir(), "mozilla"));
            base.mkdirs();
            return new long[]{media, img, other, web, base.getUsableSpace()};
        }, s -> {
            if (!dlg.isShowing()) return;
            long total = s[0] + s[1] + s[2] + s[3];
            phoneHead.setText("📱  Trên máy · app dùng " + App.humanSize(total));
            int[] colors = {a.getColor(R.color.accent), a.getColor(R.color.green), a.getColor(R.color.blue), 0xFFFFB547};
            phoneBar.removeAllViews();
            phoneBar.addView(spaced(a, Ui.meter(a, Math.max(1, total), new long[]{s[0], s[1], s[2], s[3]}, colors)));
            phoneNote.setText(android.text.Html.fromHtml(
                    dot(colors[0]) + " Video tạm / đệm " + App.humanSize(s[0])
                            + "   " + dot(colors[1]) + " Ảnh bìa " + App.humanSize(s[1])
                            + "<br>" + dot(colors[2]) + " Metadata, phụ đề " + App.humanSize(s[2])
                            + "   " + dot(colors[3]) + " Duyệt web " + App.humanSize(s[3])
                            + "<br><br>Máy còn trống " + App.humanSize(s[4])
                            + "<br>Giới hạn video tạm: " + (Prefs.diskCacheGb(a) == 0 ? "tắt" : Prefs.diskCacheGb(a) + " GB")
                            + " (đổi trong Cài đặt)", android.text.Html.FROM_HTML_MODE_LEGACY));
        }, e -> { });
    }

    private static String dot(int color) {
        return "<font color='#" + String.format("%06X", color & 0xFFFFFF) + "'>●</font>";
    }

    private static android.view.View spaced(Activity a, android.view.View bar) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 8));
        lp.setMargins(0, Ui.dp(a, 8), 0, Ui.dp(a, 6));
        bar.setLayoutParams(lp);
        return bar;
    }
}
