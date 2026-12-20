package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * "Dung lượng": PikPak's quota, each NAS's disk (read over SMB), and what the app keeps on the
 * phone, as coloured meters in a glass sheet. The sheet opens at once; each part fills in when read.
 */
public final class StorageDialog {

    private StorageDialog() { }

    /** One source: icon, name, value at the right, meter, note under it. */
    private static final class Part {
        final LinearLayout box;
        final TextView value, note;
        final LinearLayout bar;

        Part(Activity a, int icon, String name, String waiting) {
            box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), Ui.dp(a, 8));
            LinearLayout head = new LinearLayout(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            ImageView iv = new ImageView(a);
            iv.setImageResource(icon);
            iv.setImageTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.accent2)));
            head.addView(iv, new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));
            TextView t = Ui.text(a, name, 15, a.getColor(R.color.text));
            t.setTypeface(null, Typeface.BOLD);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 8), 0);
            head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            value = Ui.text(a, waiting, 13, a.getColor(R.color.text2));
            value.setTypeface(null, Typeface.BOLD);
            value.setSingleLine(true);
            head.addView(value);
            box.addView(head);
            bar = new LinearLayout(a);
            box.addView(bar, new LinearLayout.LayoutParams(-1, -2));
            note = Ui.text(a, "", 12, a.getColor(R.color.text2));
            note.setLineSpacing(0, 1.2f);
            note.setVisibility(View.GONE);
            box.addView(note);
        }

        void meter(Activity a, long total, long[] parts, int[] colors) {
            bar.removeAllViews();
            View m = Ui.meter(a, Math.max(1, total), parts, colors);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 9));
            lp.setMargins(0, Ui.dp(a, 9), 0, Ui.dp(a, 4));
            m.setLayoutParams(lp);
            bar.addView(m);
        }

        void note(CharSequence s, int color) {
            note.setText(s);
            note.setTextColor(color);
            note.setVisibility(s == null || s.length() == 0 ? View.GONE : View.VISIBLE);
        }
    }

    /** Red when nearly full, amber when getting there, else the set's accent. */
    private static int fullness(Activity a, double r) {
        return r >= 0.98 ? a.getColor(R.color.danger) : r >= 0.9 ? 0xFFFFB547 : a.getColor(R.color.accent);
    }

    public static void show(Activity a) {
        Part cloud = new Part(a, R.drawable.ic_cloud, "PikPak", "đang tải…");
        List<Nas> nases = Nas.all(a);
        Part[] nasParts = new Part[nases.size()];
        for (int i = 0; i < nases.size(); i++) nasParts[i] = new Part(a, R.drawable.ic_dns, nases.get(i).name, "đang đọc…");
        Part phone = new Part(a, R.drawable.ic_phone, "Trên máy", "đang tính…");

        Ui.Sheet sh = new Ui.Sheet(a).title("Dung lượng");
        sh.view(cloud.box);
        for (Part p : nasParts) sh.view(p.box);
        sh.view(phone.box);
        LinearLayout btns = new LinearLayout(a);
        btns.setPadding(Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 18), Ui.dp(a, 4));
        TextView close = pill(a, "Đóng", a.getColor(R.color.surface2), a.getColor(R.color.text));
        TextView clean = pill(a, "Dọn bộ nhớ đệm…", a.getColor(R.color.accent), a.getColor(R.color.on_accent));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1);
        btns.addView(close, bl);
        LinearLayout.LayoutParams bl2 = new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1.4f);
        bl2.setMarginStart(Ui.dp(a, 10));
        btns.addView(clean, bl2);
        sh.view(btns);
        com.google.android.material.bottomsheet.BottomSheetDialog dlg = sh.show();
        close.setOnClickListener(v -> dlg.dismiss());
        clean.setOnClickListener(v -> { dlg.dismiss(); SettingsDialog.cacheDialog(a, null); });

        App.bg(() -> App.api(a).quota(), q -> {
            if (!dlg.isShowing()) return;
            long limit = q[0], used = q[1];
            if (limit <= 0) { cloud.value.setText("đã dùng " + App.humanSize(used)); return; }
            double r = (double) used / limit;
            int color = fullness(a, r);
            cloud.value.setText(App.humanSize(used) + " / " + App.humanSize(limit));
            cloud.value.setTextColor(a.getColor(R.color.text));
            cloud.meter(a, limit, new long[]{used}, new int[]{color});
            long free = Math.max(0, limit - used);
            cloud.note(r >= 0.9 ? "Sắp đầy, chỉ còn " + App.humanSize(free) + ". Lưu rồi phát cần chỗ trống tạm thời."
                    : "Còn trống " + App.humanSize(free), r >= 0.9 ? color : a.getColor(R.color.text2));
        }, e -> { if (dlg.isShowing()) cloud.value.setText("chưa lấy được"); });

        for (int i = 0; i < nases.size(); i++) {
            Nas n = nases.get(i);
            Part p = nasParts[i];
            App.bg(() -> {
                long[] s = NasFs.space(n);
                return new Object[]{s, n.route()};
            }, r -> {
                if (!dlg.isShowing()) return;
                long[] s = (long[]) r[0];
                String route = (String) r[1];
                if (s == null) {
                    p.value.setText("không báo dung lượng");
                    p.note(n.typeLabel() + " không cho đọc dung lượng ổ (chỉ SMB đọc được)", a.getColor(R.color.text2));
                    return;
                }
                long total = s[0], free = s[1], used = Math.max(0, total - free);
                double ratio = total > 0 ? (double) used / total : 0;
                int color = fullness(a, ratio);
                p.value.setText(App.humanSize(used) + " / " + App.humanSize(total));
                p.value.setTextColor(a.getColor(R.color.text));
                p.meter(a, total, new long[]{used}, new int[]{color});
                p.note(n.typeLabel() + (route == null || route.isEmpty() ? "" : " · " + route) + " · còn trống " + App.humanSize(free),
                        ratio >= 0.9 ? color : a.getColor(R.color.text2));
            }, e -> {
                if (!dlg.isShowing()) return;
                p.value.setText("không kết nối được");
                p.note(App.errorText(e), a.getColor(R.color.text2));
            });
        }

        App.bg(() -> {
            java.io.File base = AppDirs.base(a);
            long media = MediaCache.totalBytes(a);
            long img = SettingsDialog.size(new java.io.File(base, "img"));
            long other = SettingsDialog.size(AppDirs.metaDir(a)) + SettingsDialog.size(new java.io.File(base, "subs"));
            long web = SettingsDialog.size(a.getCacheDir()) + SettingsDialog.size(SettingsDialog.webDataDir(a));
            long ai = SettingsDialog.size(AppDirs.keep(a, "models")) + SettingsDialog.size(AppDirs.keep(a, "autosub"));
            long rest = SettingsDialog.size(AppDirs.sub(a, "torrent")) + SettingsDialog.size(AppDirs.sub(a, "torrent-files"))
                    + SettingsDialog.sizeAll(DownloadService.orphanTmp(a)) + SettingsDialog.sizeAll(SettingsDialog.tgFiles(a));
            base.mkdirs();
            return new long[]{media, img, other, web, base.getUsableSpace(), ai, rest};
        }, s -> {
            if (!dlg.isShowing()) return;
            long total = s[0] + s[1] + s[2] + s[3] + s[5] + s[6];
            phone.value.setText("app dùng " + App.humanSize(total));
            phone.value.setTextColor(a.getColor(R.color.text));
            int[] colors = {a.getColor(R.color.accent), a.getColor(R.color.green), a.getColor(R.color.blue), 0xFFFFB547,
                    0xFFB388FF, 0xFF4DD0E1};
            phone.meter(a, total, new long[]{s[0], s[1], s[2], s[3], s[5], s[6]}, colors);
            phone.note(android.text.Html.fromHtml(
                    dot(colors[0]) + " Video tạm " + App.humanSize(s[0])
                            + "   " + dot(colors[1]) + " Ảnh bìa " + App.humanSize(s[1])
                            + "<br>" + dot(colors[2]) + " Metadata, phụ đề " + App.humanSize(s[2])
                            + "   " + dot(colors[3]) + " Duyệt web " + App.humanSize(s[3])
                            + "<br>" + dot(colors[4]) + " AI (mô hình, phụ đề đã nghe) " + App.humanSize(s[5])
                            + "<br>" + dot(colors[5]) + " Torrent, tải dở, Telegram " + App.humanSize(s[6])
                            + "<br>Máy còn trống " + App.humanSize(s[4])
                            + " · giới hạn video tạm " + (Prefs.diskCacheGb(a) == 0 ? "tắt" : Prefs.diskCacheGb(a) + " GB"),
                    android.text.Html.FROM_HTML_MODE_LEGACY), a.getColor(R.color.text2));
        }, e -> { });
    }

    private static TextView pill(Activity a, String s, int bg, int fg) {
        TextView t = Ui.text(a, s, 14, fg);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(Ui.dp(a, 23));
        t.setBackground(g);
        return t;
    }

    private static String dot(int color) {
        return "<font color='#" + String.format("%06X", color & 0xFFFFFF) + "'>●</font>";
    }
}
