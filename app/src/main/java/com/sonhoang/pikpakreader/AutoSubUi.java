package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;

/** The "Trên máy" part of the players' AI menu, and the checks before on-device subtitles start. */
final class AutoSubUi {

    interface Set { void on(String target); }

    private AutoSubUi() { }

    /** Adds the on-device choices under their own heading. */
    static void addItems(PopMenu m, String current, Set set) {
        m.section("Trên máy · không cần PikPak");
        String tr = LocalMt.chosen(m.context()) ? "Máy nghe, máy dịch (Hy-MT3)" : "Máy nghe, Gemini dịch";
        m.item(R.drawable.ic_subtitles, 0, "Phim tiếng Việt", "Máy nghe tiếng Việt, ra phụ đề Việt", AutoSub.VIET.equals(current), false,
                () -> set.on(AutoSub.VIET));
        m.item(R.drawable.ic_subtitles, 0, "Phụ đề tiếng gốc", "Máy tự nghe tiếng phim (Trung, Anh, Nhật, Hàn)", AutoSub.ORIGINAL.equals(current), false,
                () -> set.on(AutoSub.ORIGINAL));
        m.item(R.drawable.ic_translate, 0, "Dịch sang tiếng Việt", tr, AutoSub.TO_VI.equals(current), false,
                () -> set.on(AutoSub.TO_VI));
        m.item(R.drawable.ic_translate, 0, "Dịch sang tiếng Anh", tr, AutoSub.TO_EN.equals(current), false,
                () -> set.on(AutoSub.TO_EN));
    }

    /**
     * True when on-device subtitles can start for {@code target}. Otherwise says what is missing and offers
     * to download it or to open the settings page.
     */
    static boolean canStart(Activity a, String target) {
        ModelPack asr = AutoSub.pack(target);
        if (!asr.ready(a)) {
            askDownload(a, asr, "Cần tải mô hình nhận giọng",
                    "Phụ đề trên máy cần mô hình " + asr.title + " (" + asr.use + "), tải một lần " + asr.downloadSize
                            + ". Không dùng nữa thì xoá trong Cài đặt › Phụ đề.");
            return false;
        }
        if (AutoSub.translates(target)) {
            if (LocalMt.chosen(a)) {
                if (!ModelPack.HYMT.ready(a)) {
                    askDownload(a, ModelPack.HYMT, "Cần tải bộ dịch trên máy",
                            "Anh chọn dịch trên máy bằng Hy-MT3, cần tải một lần " + ModelPack.HYMT.downloadSize
                                    + " (nên dùng Wi-Fi). Hoặc đổi sang dịch bằng Gemini trong Cài đặt › Phụ đề.");
                    return false;
                }
            } else if (!Gemini.hasKey(a)) {
                new androidx.appcompat.app.AlertDialog.Builder(a)
                        .setTitle("Chưa có khoá Gemini")
                        .setMessage("Để dịch cần khoá API Gemini của anh (lấy miễn phí ở Google AI Studio), "
                                + "hoặc chọn dịch trên máy bằng Hy-MT3 trong Cài đặt › Phụ đề.")
                        .setPositiveButton("Mở Cài đặt", (d, w) -> openSettings(a))
                        .setNegativeButton("Thôi", null)
                        .show();
                return false;
            }
        }
        return true;
    }

    private static void askDownload(Activity a, ModelPack m, String title, String msg) {
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle(title)
                .setMessage(m.downloading() ? "Mô hình đang tải: " + m.summary(a) : msg)
                .setPositiveButton(m.downloading() ? "Xem trong Cài đặt" : "Tải ngay", (d, w) -> {
                    if (!m.downloading()) m.download(a);
                    openSettings(a);
                })
                .setNegativeButton("Thôi", null)
                .show();
    }

    static void openSettings(Activity a) {
        a.startActivity(new Intent(a, SettingsActivity.class).putExtra("page", "sub_local"));
    }

    /**
     * Where the phone's own subtitles read a PikPak film's sound ahead of the picture: PikPak's smallest
     * ready-made copy (the sound is the same, far fewer bytes), else the original. Asks PikPak again for a
     * fresh link when the last one stopped working. Runs on the reader's own thread.
     */
    static AudioAhead.Link pikpakSound(android.content.Context c, String fileId, PikPakApi.Share share) {
        final android.content.Context app = c.getApplicationContext();
        final String[] last = {null};
        return fresh -> {
            if (!fresh && last[0] != null) return last[0];
            PikPakApi api = App.api(app);
            PikPakApi.PFile f = share == null ? api.getFile(fileId) : api.shareFile(share, fileId);
            String u = f.smallLink != null && !f.smallLink.isEmpty() ? f.smallLink : f.originalLink();
            if (u == null || u.isEmpty()) throw new java.io.IOException("PikPak chưa cấp link cho phim này");
            last[0] = u;
            return u;
        };
    }
}
