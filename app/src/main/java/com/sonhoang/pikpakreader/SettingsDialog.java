package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

/** Settings as a simple list dialog (no extra screens). */
public final class SettingsDialog {

    private SettingsDialog() { }

    // ------------------------------------------------------------------ cache sizes and clearing

    static long size(java.io.File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long s = 0;
        java.io.File[] fs = f.listFiles();
        if (fs != null) for (java.io.File x : fs) s += size(x);
        return s;
    }

    static void wipe(java.io.File f) {
        if (f == null || !f.exists()) return;
        java.io.File[] fs = f.listFiles();
        if (fs != null) for (java.io.File x : fs) {
            if (x.isDirectory()) wipe(x);
            //noinspection ResultOfMethodCallIgnored
            x.delete();
        }
    }

    private static void cacheDialog(Activity a, Runnable changed) {
        final java.io.File img = new java.io.File(a.getCacheDir(), "img");
        final java.io.File meta = new java.io.File(a.getFilesDir(), "meta");
        final java.io.File subs = new java.io.File(a.getFilesDir(), "subs");
        final java.io.File webCache = new java.io.File(a.getCacheDir(), "WebView");
        final java.io.File webData = new java.io.File(a.getDataDir(), "app_webview");
        App.bg(() -> new long[]{size(img), size(meta), size(subs), size(webCache) + size(webData),
                MediaCache.totalBytes(a)}, s -> {
            String[] items = {
                    "Video tạm trên máy · " + App.humanSize(s[4]),
                    "Ảnh bìa & ảnh thu nhỏ · " + App.humanSize(s[0]),
                    "Metadata phim · " + App.humanSize(s[1]),
                    "Phụ đề đã tải · " + App.humanSize(s[2]),
                    "Dữ liệu duyệt web (cache, cookie, đăng nhập) · " + App.humanSize(s[3]),
                    "Xoá tất cả ở trên",
            };
            new AlertDialog.Builder(a)
                    .setTitle("Bộ nhớ đệm")
                    .setMessage("Đệm khi xem video chỉ nằm trong RAM và tự xoá khi thoát trình phát. "
                            + "Dưới đây là dữ liệu tạm được lưu trên máy.")
                    .setItems(items, (d, w0) -> new AlertDialog.Builder(a)
                            .setMessage("Xoá \"" + items[w0].replaceAll(" · .*$", "") + "\"?"
                                    + (w0 == 3 || w0 == 5 ? "\nPhụ đề đã tải sẽ phải tìm lại." : "")
                                    + (w0 == 4 || w0 == 5 ? "\nCác trang web sẽ bị đăng xuất." : ""))
                            .setPositiveButton("Xoá", (d2, w2) -> {
                                int w = w0 - 1;   // index into the old list; -1 = video cache
                                if (w0 == 0 || w0 == 5) MediaCache.clearAll(a);
                                if (w == 0 || w == 4) wipe(img);
                                if (w == 1 || w == 4) MetaFetcher.clearCache(a);
                                if (w == 2 || w == 4) wipe(subs);
                                if (w == 3 || w == 4) {
                                    new android.webkit.WebView(a).clearCache(true);
                                    android.webkit.CookieManager.getInstance().removeAllCookies(null);
                                    android.webkit.WebStorage.getInstance().deleteAllData();
                                }
                                Toast.makeText(a, "Đã xoá", Toast.LENGTH_SHORT).show();
                                if (changed != null) changed.run();
                                cacheDialog(a, changed);
                            })
                            .setNegativeButton("Huỷ", null)
                            .show())
                    .setPositiveButton("Đóng", null)
                    .show();
        }, e -> Toast.makeText(a, App.errorText(e), Toast.LENGTH_SHORT).show());
    }

    public static void show(Activity a, Runnable changed) {
        String[] items = {
                "Trình phát mặc định: " + PlayerLauncher.label(a, Prefs.player(a)),
                "Bộ đệm khi xem: " + Prefs.BUFFER_NAMES[Prefs.bufferLevel(a)],
                "Bộ nhớ tạm trên máy cho video: " + (Prefs.diskCacheGb(a) == 0 ? "Tắt" : Prefs.diskCacheGb(a) + " GB"),
                "Lấy metadata (ảnh bìa, diễn viên…): " + (Prefs.metadataOn(a) ? "Bật" : "Tắt"),
                "Dịch tiêu đề & tag sang tiếng Việt: " + (Prefs.translateOn(a) ? "Bật" : "Tắt"),
                "Tên miền JavBus (nguồn dự phòng): " + Prefs.javbusHost(a),
                "Bộ nhớ đệm & dữ liệu tạm…",
        };
        new AlertDialog.Builder(a)
                .setTitle("Cài đặt")
                .setItems(items, (d, w) -> {
                    switch (w) {
                        case 0: {
                            java.util.List<PlayerLauncher.Choice> list = PlayerLauncher.choices(a);
                            String[] labels = new String[list.size() + 1];
                            labels[0] = "Hỏi mỗi lần phát";
                            for (int i = 0; i < list.size(); i++) labels[i + 1] = list.get(i).label;
                            new AlertDialog.Builder(a)
                                    .setTitle("Trình phát mặc định")
                                    .setItems(labels, (d2, w2) -> {
                                        Prefs.setPlayer(a, w2 == 0 ? Prefs.PLAYER_ASK : list.get(w2 - 1).id);
                                        show(a, changed);
                                    })
                                    .show();
                            return;
                        }
                        case 1:
                            new AlertDialog.Builder(a)
                                    .setTitle("Bộ đệm khi xem")
                                    .setSingleChoiceItems(Prefs.BUFFER_NAMES, Prefs.bufferLevel(a), (d2, w2) -> {
                                        Prefs.setBufferLevel(a, w2);
                                        d2.dismiss();
                                        show(a, changed);
                                    })
                                    .show();
                            return;
                        case 2: {
                            int[] ch = Prefs.DISK_CACHE_CHOICES;
                            String[] names = new String[ch.length];
                            int cur = 0;
                            java.io.File d0 = MediaCache.dir(a);
                            d0.mkdirs();
                            long free = d0.getUsableSpace();
                            for (int i = 0; i < ch.length; i++) {
                                names[i] = ch[i] == 0 ? "Tắt" : ch[i] + " GB";
                                if (ch[i] == Prefs.diskCacheGb(a)) cur = i;
                            }
                            new AlertDialog.Builder(a)
                                    .setTitle("Bộ nhớ tạm trên máy (máy còn trống " + App.humanSize(free) + ")")
                                    .setSingleChoiceItems(names, cur, (d2, w2) -> {
                                        Prefs.setDiskCacheGb(a, ch[w2]);
                                        d2.dismiss();
                                        Toast.makeText(a, "Áp dụng sau khi tắt hẳn và mở lại app", Toast.LENGTH_LONG).show();
                                        show(a, changed);
                                    })
                                    .show();
                            return;
                        }
                        case 3:
                            Prefs.setMetadataOn(a, !Prefs.metadataOn(a));
                            break;
                        case 4:
                            Prefs.setTranslateOn(a, !Prefs.translateOn(a));
                            Toast.makeText(a, "Áp dụng cho phim lấy metadata mới (hoặc xoá cache)",
                                    Toast.LENGTH_LONG).show();
                            break;
                        case 5: {
                            EditText host = new EditText(a);
                            host.setSingleLine(true);
                            host.setText(Prefs.javbusHost(a));
                            FrameLayout box = new FrameLayout(a);
                            int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
                            box.setPadding(pad, pad / 2, pad, 0);
                            box.addView(host);
                            new AlertDialog.Builder(a)
                                    .setTitle("Tên miền JavBus")
                                    .setMessage("Đổi sang tên miền phụ nếu trang chính bị chặn.")
                                    .setView(box)
                                    .setPositiveButton("Lưu", (d2, w2) -> {
                                        Prefs.setJavbusHost(a, host.getText().toString());
                                        show(a, changed);
                                    })
                                    .setNegativeButton("Huỷ", null)
                                    .show();
                            return;
                        }
                        default:
                            cacheDialog(a, changed);
                            return;
                    }
                    if (changed != null) changed.run();
                    show(a, changed);
                })
                .setPositiveButton("Đóng", null)
                .show();
    }
}
