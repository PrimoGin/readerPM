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
        m.item(R.drawable.ic_subtitles, 0, "Phụ đề tiếng gốc", "Máy tự nghe tiếng phim", AutoSub.ORIGINAL.equals(current), false,
                () -> set.on(AutoSub.ORIGINAL));
        m.item(R.drawable.ic_translate, 0, "Dịch sang tiếng Việt", "Máy nghe, Gemini dịch", AutoSub.TO_VI.equals(current), false,
                () -> set.on(AutoSub.TO_VI));
        m.item(R.drawable.ic_translate, 0, "Dịch sang tiếng Anh", "Máy nghe, Gemini dịch", AutoSub.TO_EN.equals(current), false,
                () -> set.on(AutoSub.TO_EN));
    }

    /**
     * True when on-device subtitles can start for {@code target}. Otherwise says what is missing and offers
     * the settings page. A missing Gemini key only shows a note: the original language still works.
     */
    static boolean canStart(Activity a, String target) {
        if (!AsrModel.ready(a)) {
            new androidx.appcompat.app.AlertDialog.Builder(a)
                    .setTitle("Cần tải mô hình nhận giọng")
                    .setMessage(AsrModel.downloading() ? "Mô hình đang tải: " + AsrModel.summary(a)
                            : "Phụ đề trên máy cần mô hình nhận giọng, tải một lần " + AsrModel.DOWNLOAD_SIZE
                            + " (chiếm " + AsrModel.DISK_SIZE + "). Không dùng nữa thì xoá trong Cài đặt.")
                    .setPositiveButton(AsrModel.downloading() ? "Xem trong Cài đặt" : "Tải ngay", (d, w) -> {
                        if (!AsrModel.downloading()) AsrModel.download(a);
                        openSettings(a);
                    })
                    .setNegativeButton("Thôi", null)
                    .show();
            return false;
        }
        if (!AutoSub.ORIGINAL.equals(target) && !Gemini.hasKey(a)) {
            new androidx.appcompat.app.AlertDialog.Builder(a)
                    .setTitle("Chưa có khoá Gemini")
                    .setMessage("Để dịch cần khoá API Gemini của anh (lấy miễn phí ở Google AI Studio). "
                            + "Chưa có khoá thì phụ đề hiện tiếng gốc.")
                    .setPositiveButton("Thêm khoá", (d, w) -> openSettings(a))
                    .setNegativeButton("Thôi", null)
                    .show();
            return false;
        }
        return true;
    }

    static void openSettings(Activity a) {
        a.startActivity(new Intent(a, SettingsActivity.class).putExtra("page", "autosub"));
    }
}
