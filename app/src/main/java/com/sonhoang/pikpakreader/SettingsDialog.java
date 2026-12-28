package com.sonhoang.pikpakreader;

import java.util.ArrayList;
import java.util.List;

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
        final java.io.File meta = AppDirs.metaDir(a);
        final java.io.File subs = LocalSubs.dir(a);
        final java.io.File webCache = a.getCacheDir();
        final java.io.File webData = webDataDir(a);
        App.bg(() -> new long[]{MediaCache.totalBytes(a), size(img), size(meta), size(subs),
                size(webCache), size(webCache) + size(webData),
                size(AppDirs.keep(a, "autosub")), sizeAll(TorrentStream.leftovers(a)), sizeAll(DownloadService.orphanTmp(a)),
                sizeAll(tgFiles(a)), size(new java.io.File(webCache, "updates"))}, s -> {
            String[] names = {"Video tạm (Ngoại tuyến)", "Ảnh bìa và ảnh thu nhỏ", "Metadata phim",
                    "Phụ đề (" + LocalSubs.SHOWN + ")", "Cache duyệt web (giữ đăng nhập các trang)",
                    "Toàn bộ dữ liệu duyệt web (cache, cookie, đăng nhập)",
                    "Phụ đề AI đã nghe", "Torrent còn sót (không thuộc torrent đang chạy)",
                    "File tải dở bị bỏ lại (không còn trong danh sách tải)",
                    "Video, ảnh, file Telegram đã tải", "Bản cập nhật app đã tải (APK)"};
            long total = s[0] + s[1] + s[2] + s[3] + s[5] + s[6] + s[7] + s[8] + s[9];
            int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
            android.widget.LinearLayout box = new android.widget.LinearLayout(a);
            box.setOrientation(android.widget.LinearLayout.VERTICAL);
            box.setPadding(pad, pad / 2, pad, 0);
            android.widget.TextView path = new android.widget.TextView(a);
            path.setText("Thư mục: " + AppDirs.display(a) + "\nTổng: " + App.humanSize(total)
                    + "\n\nĐệm lúc xem video chỉ nằm trong RAM, thoát trình phát là mất. "
                    + "Mô hình AI (nghe, dịch) xoá riêng ở Cài đặt → Phụ đề → Phụ đề AI trên máy.");
            path.setTextColor(a.getColor(R.color.text2));
            path.setTextSize(13);
            path.setTextIsSelectable(true);
            box.addView(path);
            // tick what to clear; nothing is ticked at first, so movie metadata is never cleared by accident
            final CheckMark.Row[] rows = new CheckMark.Row[names.length];
            for (int i = 0; i < names.length; i++) {
                CheckMark.Row row = new CheckMark.Row(a, names[i] + "\n" + App.humanSize(s[i]), false);
                row.label.setTextSize(15);
                row.setPadding(0, pad / 2, 0, pad / 2);
                rows[i] = row;
                box.addView(row);
            }
            // "all browsing data" already covers the browsing cache
            rows[5].setOnToggle(on -> { if (on && rows[4].isChecked()) rows[4].setChecked(false); });
            rows[4].setOnToggle(on -> { if (on && rows[5].isChecked()) rows[5].setChecked(false); });
            android.widget.ScrollView sv = new android.widget.ScrollView(a);
            sv.addView(box);
            AlertDialog dlg = new AlertDialog.Builder(a)
                    .setTitle("Bộ nhớ đệm")
                    .setView(sv)
                    .setPositiveButton("Xoá mục đã chọn", null)
                    .setNegativeButton("Đóng", null)
                    .show();
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                List<Integer> pick = new ArrayList<>();
                StringBuilder what = new StringBuilder();
                for (int i = 0; i < rows.length; i++) if (rows[i].isChecked()) {
                    pick.add(i);
                    what.append("\n• ").append(names[i]);
                }
                if (pick.isEmpty()) { Toast.makeText(a, "Anh chọn mục cần xoá trước", Toast.LENGTH_SHORT).show(); return; }
                StringBuilder warn = new StringBuilder();
                if (pick.contains(2)) warn.append("\n\nThông tin phim sẽ phải tải lại từ web, phim không còn tìm thấy sẽ mất thông tin.");
                if (pick.contains(3)) warn.append("\n\nMọi file trong thư mục phụ đề sẽ mất: đã tải, đã dịch, và file anh tự chép vào.");
                if (pick.contains(6)) warn.append("\n\nPhim đã nghe sẽ phải nghe lại từ đầu khi bật phụ đề AI.");
                if (pick.contains(9)) warn.append("\n\nTelegram vẫn đăng nhập; video, ảnh sẽ tải lại khi mở.");
                if (pick.contains(5)) warn.append("\n\nCác trang web sẽ bị đăng xuất.");
                else if (pick.contains(4)) warn.append("\n\nCác trang vẫn giữ đăng nhập, chỉ tải lại chậm hơn lần đầu.");
                confirm(a, "các mục sau", what + warn.toString(), () -> {
                    for (int k : pick) clear(a, k, img, meta, subs);
                    dlg.dismiss();
                    if (changed != null) changed.run();
                    cacheDialog(a, changed);
                });
            });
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
            case 3: LocalSubs.clear(a); break;
            case 6: wipe(AppDirs.keep(a, "autosub")); break;
            case 7: for (java.io.File f : TorrentStream.leftovers(a)) { wipe(f); f.delete(); } break;
            case 8: for (java.io.File f : DownloadService.orphanTmp(a)) { wipe(f); f.delete(); } break;
            case 9: for (java.io.File f : tgFiles(a)) { wipe(f); f.delete(); } break;
            case 10: wipe(new java.io.File(a.getCacheDir(), "updates")); break;
            case 4:
                clearWebCache(a);
                wipe(a.getCacheDir());
                break;
            default:
                clearWebCache(a);
                android.webkit.CookieManager.getInstance().removeAllCookies(null);
                android.webkit.CookieManager.getInstance().flush();
                android.webkit.WebStorage.getInstance().deleteAllData();
                try {
                    android.webkit.WebViewDatabase.getInstance(a).clearHttpAuthUsernamePassword();
                    android.webkit.WebViewDatabase.getInstance(a).clearFormData();
                } catch (Throwable ignored) { }
                wipe(new java.io.File(a.getCacheDir(), "WebView"));
        }
    }

    static long sizeAll(List<java.io.File> fs) {
        long n = 0;
        for (java.io.File f : fs) n += size(f);
        return n;
    }

    /**
     * What Telegram downloaded (videos, photos, documents, thumbnails…): TDLib keeps them in folders
     * beside its database files, which stay, so the account stays signed in.
     */
    static List<java.io.File> tgFiles(android.content.Context c) {
        List<java.io.File> out = new ArrayList<>();
        java.io.File[] fs = new java.io.File(c.getFilesDir(), "tdlib").listFiles();
        if (fs != null) for (java.io.File f : fs) if (f.isDirectory()) out.add(f);
        return out;
    }

    /** The WebView's own data folder (cookies, site storage, its disk cache index). */
    static java.io.File webDataDir(android.content.Context c) {
        return new java.io.File(c.getApplicationInfo().dataDir, "app_webview");
    }

    /** Clears the WebView's HTTP cache (shared by every WebView in the app); must run on the UI thread. */
    private static void clearWebCache(Activity a) {
        try {
            android.webkit.WebView w = new android.webkit.WebView(a);
            w.clearCache(true);
            w.destroy();
        } catch (Throwable ignored) { }
    }

    /** Opens the settings screen ({@code changed} is kept for callers; screens refresh in onResume). */
    public static void show(Activity a, Runnable changed) {
        a.startActivity(new android.content.Intent(a, SettingsActivity.class));
    }

    // ------------------------------------------------------------------ pickers used by the settings screen

    static void pickPlayer(Activity a, Runnable done) {
        java.util.List<PlayerLauncher.Choice> list = PlayerLauncher.choices(a);
        String[] labels = new String[list.size() + 1];
        labels[0] = "Hỏi mỗi lần phát";
        int cur = Prefs.PLAYER_ASK.equals(Prefs.player(a)) ? 0 : -1;
        for (int i = 0; i < list.size(); i++) {
            labels[i + 1] = list.get(i).label;
            if (list.get(i).id.equals(Prefs.player(a))) cur = i + 1;
        }
        new AlertDialog.Builder(a)
                .setTitle("Trình phát mặc định")
                .setSingleChoiceItems(labels, cur, (d, w) -> {
                    Prefs.setPlayer(a, w == 0 ? Prefs.PLAYER_ASK : list.get(w - 1).id);
                    d.dismiss();
                    done.run();
                })
                .show();
    }

    static void pickBuffer(Activity a, Runnable done) {
        new AlertDialog.Builder(a)
                .setTitle("Bộ đệm khi xem")
                .setSingleChoiceItems(Prefs.BUFFER_NAMES, Prefs.bufferLevel(a), (d, w) -> {
                    Prefs.setBufferLevel(a, w);
                    d.dismiss();
                    done.run();
                })
                .show();
    }

    static void pickFolder(Activity a, Runnable done) {
        new AlertDialog.Builder(a)
                .setTitle("Thư mục tải về: " + DownloadService.folderName(a))
                .setItems(new String[]{"Mở thư mục", "Chọn thư mục khác…", "Dùng mặc định (Download/PikPak)"}, (d, w) -> {
                    if (w == 0) FolderPickActivity.openFolder(a);
                    else if (w == 1) a.startActivity(new android.content.Intent(a, FolderPickActivity.class));
                    else {
                        Prefs.setDownloadTree(a, "");
                        done.run();
                    }
                })
                .show();
    }

    static void pickConnections(Activity a, Runnable done) {
        int[] ch = Prefs.DL_CONN_CHOICES;
        String[] names = new String[ch.length];
        int cur = 0;
        for (int i = 0; i < ch.length; i++) {
            names[i] = ch[i] == 1 ? "1 luồng (như trình duyệt)" : ch[i] + " luồng" + (ch[i] == 8 ? " (mặc định)" : "");
            if (ch[i] == Prefs.dlConnections(a)) cur = i;
        }
        new AlertDialog.Builder(a)
                .setTitle("Số luồng cho mỗi file")
                .setSingleChoiceItems(names, cur, (d, w) -> {
                    Prefs.setDlConnections(a, ch[w]);
                    d.dismiss();
                    done.run();
                })
                .show();
    }

    static void pickParallel(Activity a, Runnable done) {
        int[] ch = Prefs.DL_PARALLEL_CHOICES;
        String[] names = new String[ch.length];
        int cur = 0;
        for (int i = 0; i < ch.length; i++) {
            names[i] = ch[i] + " file" + (ch[i] == 2 ? " (mặc định)" : "");
            if (ch[i] == Prefs.dlParallel(a)) cur = i;
        }
        new AlertDialog.Builder(a)
                .setTitle("Tải cùng lúc")
                .setSingleChoiceItems(names, cur, (d, w) -> {
                    Prefs.setDlParallel(a, ch[w]);
                    d.dismiss();
                    done.run();
                })
                .show();
    }

    static void pickDiskCache(Activity a, Runnable done) {
        int[] ch = Prefs.DISK_CACHE_CHOICES;
        String[] names = new String[ch.length];
        int cur = 0;
        java.io.File d0 = MediaCache.dir(a);
        //noinspection ResultOfMethodCallIgnored
        d0.mkdirs();
        long free = d0.getUsableSpace();
        for (int i = 0; i < ch.length; i++) {
            names[i] = ch[i] == 0 ? "Tắt" : ch[i] + " GB";
            if (ch[i] == Prefs.diskCacheGb(a)) cur = i;
        }
        new AlertDialog.Builder(a)
                .setTitle("Bộ nhớ tạm cho video (máy còn trống " + App.humanSize(free) + ")")
                .setSingleChoiceItems(names, cur, (d, w) -> {
                    Prefs.setDiskCacheGb(a, ch[w]);
                    d.dismiss();
                    Toast.makeText(a, "Áp dụng sau khi tắt hẳn và mở lại app", Toast.LENGTH_LONG).show();
                    done.run();
                })
                .show();
    }

    static void editJavbus(Activity a, Runnable done) {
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
                .setPositiveButton("Lưu", (d, w) -> {
                    Prefs.setJavbusHost(a, host.getText().toString());
                    done.run();
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    static void lastCrash(Activity a) {
        String log = a.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
                .getString("last_crash", null);
        if (log == null) Toast.makeText(a, "Chưa có lỗi nào được ghi lại", Toast.LENGTH_SHORT).show();
        else CrashLog.show(a, log, false);
    }
}
