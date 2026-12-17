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
        final java.io.File webData = webDataDir(a);
        App.bg(() -> new long[]{MediaCache.totalBytes(a), size(img), size(meta), size(subs),
                size(webCache), size(webCache) + size(webData)}, s -> {
            String[] names = {"Video tạm (Ngoại tuyến)", "Ảnh bìa và ảnh thu nhỏ", "Metadata phim",
                    "Phụ đề đã tải", "Cache duyệt web (giữ đăng nhập các trang)",
                    "Toàn bộ dữ liệu duyệt web (cache, cookie, đăng nhập)"};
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
                row.setText(names[i] + "\n" + App.humanSize(s[i]));
                row.setTextColor(a.getColor(R.color.text));
                row.setTextSize(15);
                row.setPadding(0, pad * 3 / 4, 0, pad * 3 / 4);
                row.setBackgroundResource(android.R.drawable.list_selector_background);
                row.setOnClickListener(v -> confirm(a, names[k], k == 5 ? "\nCác trang web sẽ bị đăng xuất."
                        : k == 4 ? "\nCác trang vẫn giữ đăng nhập, chỉ tải lại chậm hơn lần đầu."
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
