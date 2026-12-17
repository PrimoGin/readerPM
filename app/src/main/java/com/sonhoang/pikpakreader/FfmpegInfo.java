package com.sonhoang.pikpakreader;

import android.app.Activity;

import androidx.appcompat.app.AlertDialog;

/** Settings → "ffmpeg": whether this APK has it, its version, and its licences (they must be shown). */
final class FfmpegInfo {
    private FfmpegInfo() { }

    static String summary(Activity a) {
        return Ffmpeg.available(a)
                ? "Có · ghép video, ghi phát trực tiếp, đổi tiếng sang MP3/Opus/FLAC"
                : "Bản app này không có · ghép video bằng MediaMuxer của Android";
    }

    static void show(Activity a) {
        if (!Ffmpeg.available(a)) {
            Toasts.show(a, "Bản app này được build không kèm ffmpeg");
            return;
        }
        App.bg(() -> Ffmpeg.version(a), v -> {
            if (a.isFinishing()) return;
            Ui.Sheet s = new Ui.Sheet(a).title("ffmpeg " + v);
            s.add(R.drawable.ic_info, "Giấy phép", "LGPL 3 · dựng theo công thức của Mister Download Manager",
                    null, false, () -> text(a, "ffmpeg", Ffmpeg.licence(a, "README.txt")));
            for (String f : Ffmpeg.licenceFiles(a)) {
                if (!f.startsWith("LICENSE")) continue;
                String name = f.replace("LICENSE-", "").replace(".txt", "");
                s.add(R.drawable.ic_book, name, f, null, false, () -> text(a, name, Ffmpeg.licence(a, f)));
            }
            s.show();
        }, e -> Toasts.show(a, "ffmpeg: " + App.errorText(e)));
    }

    private static void text(Activity a, String title, String body) {
        android.widget.TextView t = new android.widget.TextView(a);
        t.setText(body.isEmpty() ? "(không có)" : body);
        t.setTextSize(11);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        int pad = Math.round(16 * a.getResources().getDisplayMetrics().density);
        t.setPadding(pad, pad / 2, pad, 0);
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.addView(t);
        new AlertDialog.Builder(a).setTitle(title).setView(sv).setNegativeButton("Đóng", null).show();
    }
}
