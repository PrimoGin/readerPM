package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

/** Settings as a simple list dialog (no extra screens). */
public final class SettingsDialog {

    private SettingsDialog() { }

    public static void show(Activity a, Runnable changed) {
        String[] items = {
                "Trình phát mặc định: " + PlayerLauncher.label(a, Prefs.player(a)),
                "Bộ đệm khi xem: " + Prefs.BUFFER_NAMES[Prefs.bufferLevel(a)],
                "Lấy metadata (ảnh bìa, diễn viên…): " + (Prefs.metadataOn(a) ? "Bật" : "Tắt"),
                "Dịch tiêu đề & tag sang tiếng Việt: " + (Prefs.translateOn(a) ? "Bật" : "Tắt"),
                "Tên miền JavBus (nguồn dự phòng): " + Prefs.javbusHost(a),
                "Xoá cache metadata & ảnh",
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
                            Prefs.setMetadataOn(a, !Prefs.metadataOn(a));
                            break;
                        case 3:
                            Prefs.setTranslateOn(a, !Prefs.translateOn(a));
                            Toast.makeText(a, "Áp dụng cho phim lấy metadata mới (hoặc xoá cache)",
                                    Toast.LENGTH_LONG).show();
                            break;
                        case 4: {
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
                            MetaFetcher.clearCache(a);
                            java.io.File img = new java.io.File(a.getCacheDir(), "img");
                            java.io.File[] fs = img.listFiles();
                            if (fs != null) for (java.io.File f : fs) //noinspection ResultOfMethodCallIgnored
                                f.delete();
                            Toast.makeText(a, "Đã xoá. Kéo xuống để tải lại.", Toast.LENGTH_SHORT).show();
                    }
                    if (changed != null) changed.run();
                    show(a, changed);
                })
                .setPositiveButton("Đóng", null)
                .show();
    }
}
