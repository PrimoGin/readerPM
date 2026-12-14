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

    static void cacheDialog(Activity a, Runnable changed) {
        final java.io.File img = new java.io.File(AppDirs.base(a), "img");
        final java.io.File meta = new java.io.File(AppDirs.base(a), "meta");
        final java.io.File subs = new java.io.File(AppDirs.base(a), "subs");
        final java.io.File webCache = a.getCacheDir();
        final java.io.File webData = new java.io.File(a.getFilesDir(), "mozilla");
        App.bg(() -> new long[]{MediaCache.totalBytes(a), size(img), size(meta), size(subs),
                size(webCache) + size(webData)}, s -> {
            String[] names = {"Video tạm (Ngoại tuyến)", "Ảnh bìa & ảnh thu nhỏ", "Metadata phim",
                    "Phụ đề đã tải", "Dữ liệu duyệt web (cache, cookie, đăng nhập trang; tiện ích giữ nguyên)"};
            long total = s[0] + s[1] + s[2] + s[3];
            int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
            android.widget.LinearLayout box = new android.widget.LinearLayout(a);
            box.setOrientation(android.widget.LinearLayout.VERTICAL);
            box.setPadding(pad, pad / 2, pad, 0);
            android.widget.TextView path = new android.widget.TextView(a);
            path.setText("Thư mục: " + AppDirs.display(a) + "\nTổng: " + App.humanSize(total)
                    + "\n\nĐệm lúc xem video chỉ nằm trong RAM, thoát trình phát là mất.");
            path.setTextColor(a.getColor(R.color.text2));
            path.setTextSize(13);
            path.setTextIsSelectable(true);
            box.addView(path);
            final AlertDialog[] dlg = new AlertDialog[1];
            for (int i = 0; i < names.length; i++) {
                final int k = i;
                android.widget.TextView row = new android.widget.TextView(a);
                row.setText(names[i] + "  ·  " + App.humanSize(s[i]) + "   🗑");
                row.setTextColor(a.getColor(R.color.text));
                row.setTextSize(15);
                row.setPadding(0, pad * 3 / 4, 0, pad * 3 / 4);
                row.setBackgroundResource(android.R.drawable.list_selector_background);
                row.setOnClickListener(v -> confirm(a, names[k], k == 4 ? "\nCác trang web sẽ bị đăng xuất."
                        : k == 3 ? "\nPhụ đề đã tải sẽ phải tìm lại." : "", () -> {
                    clear(a, k, img, meta, subs);
                    if (dlg[0] != null) dlg[0].dismiss();
                    if (changed != null) changed.run();
                    cacheDialog(a, changed);
                }));
                box.addView(row);
            }
            android.widget.ScrollView sv = new android.widget.ScrollView(a);
            sv.addView(box);
            dlg[0] = new AlertDialog.Builder(a)
                    .setTitle("Bộ nhớ đệm")
                    .setView(sv)
                    .setPositiveButton("Xoá tất cả bộ nhớ đệm", (d, w) -> confirm(a, "tất cả bộ nhớ đệm",
                            "\nGồm video tạm, ảnh bìa, metadata, phụ đề đã tải. Dữ liệu duyệt web giữ nguyên.", () -> {
                                for (int k = 0; k < 4; k++) clear(a, k, img, meta, subs);
                                if (changed != null) changed.run();
                                cacheDialog(a, changed);
                            }))
                    .setNegativeButton("Đóng", null)
                    .show();
        }, e -> Toast.makeText(a, App.errorText(e), Toast.LENGTH_SHORT).show());
    }

    private static void confirm(Activity a, String what, String extra, Runnable yes) {
        new AlertDialog.Builder(a)
                .setMessage("Xoá " + what + "?" + extra)
                .setPositiveButton("Xoá", (d, w) -> { yes.run(); Toast.makeText(a, "Đã xoá", Toast.LENGTH_SHORT).show(); })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    private static void clear(Activity a, int k, java.io.File img, java.io.File meta, java.io.File subs) {
        switch (k) {
            case 0: MediaCache.clearAll(a); Prefs.clearOffline(a); break;
            case 1: wipe(img); break;
            case 2: MetaFetcher.clearCache(a); break;
            case 3: wipe(subs); break;
            default:
                Gecko.runtime(a).getStorageController().clearData(
                        org.mozilla.geckoview.StorageController.ClearFlags.COOKIES
                                | org.mozilla.geckoview.StorageController.ClearFlags.DOM_STORAGES
                                | org.mozilla.geckoview.StorageController.ClearFlags.ALL_CACHES
                                | org.mozilla.geckoview.StorageController.ClearFlags.AUTH_SESSIONS);
                wipe(new java.io.File(a.getCacheDir(), "WebView"));
        }
    }

    public static void show(Activity a, Runnable changed) {
        String[] items = {
                "Trình phát mặc định: " + PlayerLauncher.label(a, Prefs.player(a)),
                "Bộ đệm khi xem: " + Prefs.BUFFER_NAMES[Prefs.bufferLevel(a)],
                "Thư mục tải về: " + DownloadService.folderName(a),
                "Bộ nhớ tạm trên máy cho video: " + (Prefs.diskCacheGb(a) == 0 ? "Tắt" : Prefs.diskCacheGb(a) + " GB"),
                "Lấy metadata (ảnh bìa, diễn viên…): " + (Prefs.metadataOn(a) ? "Bật" : "Tắt"),
                "Dịch tiêu đề & tag sang tiếng Việt: " + (Prefs.translateOn(a) ? "Bật" : "Tắt"),
                "Tên miền JavBus (nguồn dự phòng): " + Prefs.javbusHost(a),
                "Dung lượng & bộ nhớ đệm…",
                "Thu nhỏ video khi thoát ra (hình trong hình): " + (Prefs.pipOn(a) ? "Bật" : "Tắt"),
                "Kiểm tra bản mới (đang dùng " + CrashLog.version(a) + ")",
                "Log lỗi gần nhất",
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
                        case 2:
                            new AlertDialog.Builder(a)
                                    .setTitle("Thư mục tải về: " + DownloadService.folderName(a))
                                    .setItems(new String[]{"📂  Mở thư mục", "📁  Chọn thư mục khác…",
                                            "↺  Dùng mặc định (Download/PikPak)"}, (d2, w2) -> {
                                        if (w2 == 0) FolderPickActivity.openFolder(a);
                                        else if (w2 == 1) a.startActivity(new android.content.Intent(a, FolderPickActivity.class));
                                        else {
                                            Prefs.setDownloadTree(a, "");
                                            show(a, changed);
                                        }
                                    })
                                    .show();
                            return;
                        case 3: {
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
                        case 4:
                            Prefs.setMetadataOn(a, !Prefs.metadataOn(a));
                            break;
                        case 5:
                            Prefs.setTranslateOn(a, !Prefs.translateOn(a));
                            Toast.makeText(a, "Áp dụng cho phim lấy metadata mới (hoặc xoá cache)",
                                    Toast.LENGTH_LONG).show();
                            break;
                        case 6: {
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
                        case 7:
                            StorageDialog.show(a);
                            return;
                        case 8:
                            Prefs.setPipOn(a, !Prefs.pipOn(a));
                            break;
                        case 9:
                            Updater.manualCheck(a);
                            return;
                        default: {
                            String log = a.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
                                    .getString("last_crash", null);
                            if (log == null) Toast.makeText(a, "Chưa có lỗi nào được ghi lại", Toast.LENGTH_SHORT).show();
                            else CrashLog.show(a, log, false);
                            return;
                        }
                    }
                    if (changed != null) changed.run();
                    show(a, changed);
                })
                .setPositiveButton("Đóng", null)
                .show();
    }
}
