package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Movie codes whose information was not found (by "Lấy thông tin phim" on a folder, or when a movie
 * was saved to the phone), with the folder each one is in. Shown in Settings → Thông tin phim; a code
 * leaves the list as soon as its information is found.
 */
final class MetaMissing {

    private MetaMissing() { }

    private static final String KEY = "list";
    static volatile boolean retrying;
    static volatile int retryDone, retryTotal, retryFound;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("meta_missing", Context.MODE_PRIVATE);
    }

    private static JSONObject load(Context c) {
        try { return new JSONObject(sp(c).getString(KEY, "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    private static void store(Context c, JSONObject o) { sp(c).edit().putString(KEY, o.toString()).apply(); }

    /** Remembers a code that was not found; {@code folderId} may be null when the folder is unknown. */
    static synchronized void add(Context c, String code, String folderId, String folderName,
                                 PikPakApi.Share share, Nas nas) {
        if (code == null || code.isEmpty()) return;
        try {
            JSONObject all = load(c);
            JSONObject old = all.optJSONObject(code);
            // keep a known folder rather than replace it with an unknown one
            if (old != null && folderId == null && old.optBoolean("known")) return;
            JSONObject o = new JSONObject();
            o.put("folder", folderId == null ? "" : folderId);
            o.put("known", folderId != null);   // "" with known = the top of PikPak, a link or a NAS
            o.put("name", folderName == null || folderName.isEmpty() ? "Không rõ thư mục" : folderName);
            if (share != null) { o.put("share", share.id); o.put("pass", share.passCode); }
            if (nas != null) o.put("nas", nas.id);
            o.put("time", System.currentTimeMillis());
            all.put(code, o);
            store(c, all);
        } catch (Exception ignored) { }
    }

    /** Takes a code off the list (its information was found). */
    static synchronized void remove(Context c, String code) {
        if (code == null) return;
        JSONObject all = load(c);
        if (all.has(code)) { all.remove(code); store(c, all); }
    }

    static synchronized int count(Context c) { return load(c).length(); }

    /** For a movie saved to the phone: the folder the app last saw it in, if any. */
    static void addFromIndex(Context c, String code) {
        Library.Entry e = MovieIndex.find(c, code);
        if (e != null && !e.videos.isEmpty()) {
            PikPakApi.Share share = e.shareId != null && !e.shareId.isEmpty() ? new PikPakApi.Share(e.shareId, e.sharePass) : null;
            add(c, code, e.videos.get(0).parentId, "Phim đã tải về", share, null);
        } else {
            add(c, code, null, "Phim đã tải về", null, null);
        }
    }

    // ------------------------------------------------------------------ list

    /** The list, grouped by folder: folder key → codes. */
    private static synchronized LinkedHashMap<String, List<String>> grouped(Context c, Map<String, JSONObject> info) {
        JSONObject all = load(c);
        List<String> codes = new ArrayList<>();
        for (Iterator<String> it = all.keys(); it.hasNext(); ) codes.add(it.next());
        java.util.Collections.sort(codes);
        LinkedHashMap<String, List<String>> out = new LinkedHashMap<>();
        for (String code : codes) {
            JSONObject o = all.optJSONObject(code);
            if (o == null) continue;
            String k = o.optString("nas") + "|" + o.optString("share") + "|" + o.optString("folder") + "|" + o.optString("name");
            info.put(k, o);
            List<String> l = out.get(k);
            if (l == null) { l = new ArrayList<>(); out.put(k, l); }
            l.add(code);
        }
        return out;
    }

    static void show(Activity a, Runnable changed) {
        Map<String, JSONObject> info = new LinkedHashMap<>();
        LinkedHashMap<String, List<String>> g = grouped(a, info);
        int n = 0;
        for (List<String> l : g.values()) n += l.size();
        if (n == 0) { Toasts.show(a, "Không còn phim nào thiếu thông tin"); return; }
        Ui.Sheet sh = new Ui.Sheet(a).title("Không tìm thấy thông tin · " + n + " phim");
        sh.add(R.drawable.ic_refresh, retrying ? "Đang thử lại " + retryDone + "/" + retryTotal : "Thử lại " + n + " mã",
                "Chạy nền, tắt màn hình vẫn chạy", null, false, () -> retry(a, changed));
        for (Map.Entry<String, List<String>> e : g.entrySet()) {
            JSONObject o = info.get(e.getKey());
            sh.group();
            sh.add(R.drawable.ic_folder, o.optString("name"), e.getValue().size() + " mã"
                    + (!o.optString("nas").isEmpty() ? " · NAS" : !o.optString("share").isEmpty() ? " · link chia sẻ" : ""),
                    null, false, () -> open(a, o));
            for (String code : e.getValue()) sh.add(R.drawable.ic_search, code, null, null, false, () -> open(a, o));
        }
        sh.show();
    }

    private static void open(Activity a, JSONObject o) {
        String folder = o.optString("folder");
        String nas = o.optString("nas");
        if (!o.optBoolean("known") && nas.isEmpty()) { Toasts.show(a, "Không biết phim này nằm ở thư mục nào"); return; }
        Intent i = new Intent(a, MainActivity.class);
        if (!nas.isEmpty()) {
            // a NAS opens at its top; the folder name is shown so it can be found
            i.putExtra("nas", nas);
            Toasts.show(a, "Mở NAS, phim nằm trong \"" + o.optString("name") + "\"");
        } else {
            if (!o.optString("share").isEmpty()) i.putExtra("share", new PikPakApi.Share(o.optString("share"), o.optString("pass")));
            if (!folder.isEmpty()) i.putExtra("openFolder", folder).putExtra("openFolderName", o.optString("name"));
        }
        a.startActivity(i);
    }

    // ------------------------------------------------------------------ retry

    /** Tries every code on the list again, in the background service. */
    static void retry(Activity a, Runnable changed) {
        if (retrying) { Toasts.show(a, "Đang thử lại " + retryDone + "/" + retryTotal); return; }
        Context c = a.getApplicationContext();
        List<String> codes;
        synchronized (MetaMissing.class) {
            codes = new ArrayList<>();
            for (Iterator<String> it = load(c).keys(); it.hasNext(); ) codes.add(it.next());
        }
        if (codes.isEmpty()) return;
        retrying = true;
        retryDone = retryFound = 0;
        retryTotal = codes.size();
        DownloadService.hold(c, "meta-retry", new DownloadService.Bg() {
            @Override public String title() { return "Thử lại thông tin phim"; }
            @Override public String text() { return retryDone + "/" + retryTotal + " mã"; }
            @Override public int percent() { return retryTotal > 0 ? retryDone * 100 / retryTotal : -1; }
            @Override public boolean active() { return retrying; }
        });
        Toasts.show(a, "Đang thử lại " + codes.size() + " mã… cứ dùng app bình thường");
        new Thread(() -> {
            try {
                for (String code : codes) {
                    MetaFetcher.forgetNotFound(c, code);
                    int r = MetaFetcher.fetchNow(c, code);
                    if (r >= 1) {
                        retryFound++;
                        MovieMeta m = MetaFetcher.cached(c, code);
                        if (m != null) ImageLoader.prefetch(c, m.cover);
                    }
                    retryDone++;
                    if (r == -1) Thread.sleep(1500);   // network trouble: back off
                }
            } catch (Exception ignored) {
            } finally {
                retrying = false;
                DownloadService.release("meta-retry");
                new Handler(Looper.getMainLooper()).post(() -> {
                    Island.show("Thử lại xong: tìm được " + retryFound + "/" + retryTotal + " phim", retryFound > 0);
                    if (changed != null) changed.run();
                });
            }
        }, "meta-retry").start();
    }
}
