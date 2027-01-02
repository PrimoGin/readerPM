package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * "Tạo phụ đề cả phim" (Sơn 2/1/2027): a film on the phone is heard from end to end in the background and written as an
 * .srt, without opening it. One film at a time; it only hears (Sơn wants no translating beside it, the phone gets hot):
 * when it is done a notification offers Gemini and Groq. Lines heard are kept as they come, so a film stopped half way
 * goes on from there, and a player shows the same lines. Steps aside while a player listens itself, and rests while
 * the phone is hot. Everything here runs on the main thread, but what the service reads for its notification.
 */
final class WholeSub {

    private WholeSub() { }

    private static final String CHANNEL = "subs";

    private static final class Job implements DownloadService.Bg, AiSubtitle.View {
        String key, url, movieKey, title, target, trouble;
        AutoSub ai;
        boolean opening;
        /** Its own server address ("Tải tạm"). */
        String served;
        /** What was heard before, and when it began: for the time left. */
        long from = -1, began, worked;
        long hotUntil;
        volatile boolean stop, ended;
        volatile int pct = -1;
        volatile String text = "Đang chờ tới lượt";

        @Override public String title() { return "Phụ đề: " + title; }
        @Override public String text() { return text; }
        @Override public int percent() { return pct; }
        @Override public boolean active() { return !ended; }

        // nobody watches
        @Override public void show(String t) { }
        @Override public void note(String msg) { }
        @Override public long position() { return 0; }
    }

    private static final List<Job> JOBS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static Context app;
    private static long quietSince;

    static boolean busy() { return !JOBS.isEmpty(); }

    static void stopAll() { for (Job j : JOBS) j.stop = true; }

    private static Job find(String key) {
        for (Job j : JOBS) if (j.key.equals(key)) return j;
        return null;
    }

    // ------------------------------------------------------------------ menu

    /**
     * The row in a film's menu: start, or how far it is and stop.
     *
     * @param key      what the players know the film by
     * @param movieKey the library's entry, or null
     * @param oldKey   what this film was known by before, or null
     */
    static void row(Activity a, Ui.Sheet s, String key, String url, String movieKey, String title, String oldKey) {
        Job j = find(key);
        if (j != null) s.add(R.drawable.ic_stop, "Dừng tạo phụ đề", j.text, null, false, () -> j.stop = true);
        else s.add(R.drawable.ic_cc, "Tạo phụ đề cả phim", "Nghe trên máy, chạy nền, xong có file .srt", null, false,
                () -> ears(a, key, url, movieKey != null && movieKey.isEmpty() ? null : movieKey, title, oldKey));
    }

    private static void ears(Activity a, String key, String url, String movieKey, String title, String oldKey) {
        String on = AutoSub.picked(a);
        Ui.Sheet s = new Ui.Sheet(a).header("Nghe bằng máy nào?", title, null, 0);
        Object[][] all = {
                {"auto", "Tự chọn", "Nhận tiếng phim trước, rồi đổi bộ hợp nhất", null},
                {"haas", "Haas-ja", "Chỉ phim tiếng Nhật", ModelPack.HAAS},
                {"nano", "Cohere Nano", "Nghe 14 thứ tiếng, có dấu câu", ModelPack.NANO},
                {"qwen3", "Qwen3-ASR", "Nghe 30 thứ tiếng, chậm nhất", ModelPack.QWEN3}};
        for (Object[] e : all) {
            ModelPack m = (ModelPack) e[3];
            if (m != null && !m.ready(a)) continue;
            String id = (String) e[0];
            boolean now = id.equals(on) || on.isEmpty() && "auto".equals(id);
            s.add(R.drawable.ic_audio, (String) e[1], (String) e[2], now ? "Đang dùng" : null, false, () -> {
                if (!now) Prefs.setAiAsr(a, id);        // the same choice as in the players' AI menu
                add(a, key, url, movieKey, title, oldKey, AutoSub.ORIGINAL);
            });
        }
        if (ModelPack.anyTiny(a)) s.add(R.drawable.ic_audio, "TinyASR", "Rất nhẹ, dễ sót chữ ở hội thoại", "tiny".equals(on) ? "Đang dùng" : null, false, () -> {
            Prefs.setAiAsr(a, "tiny");
            add(a, key, url, movieKey, title, oldKey, AutoSub.ORIGINAL);
        });
        s.group().add(R.drawable.ic_subtitles, "Phim nói tiếng Việt", "Nghe bằng mô hình tiếng Việt", null, false,
                () -> add(a, key, url, movieKey, title, oldKey, AutoSub.VIET));
        s.show();
    }

    private static void add(Activity a, String key, String url, String movieKey, String title, String oldKey, String target) {
        if (find(key) != null || !AutoSubUi.canStart(a, target)) return;
        if (oldKey != null) AutoSub.adopt(a, oldKey, key);
        if (a instanceof BaseActivity) ((BaseActivity) a).askNotificationsOnce();
        app = a.getApplicationContext();
        Job j = new Job();
        j.key = key;
        j.url = url;
        j.movieKey = movieKey;
        j.title = title;
        j.target = target;
        JOBS.add(j);
        DownloadService.hold(app, "phude:" + key, j);
        Ui.snack(a, JOBS.size() > 1 ? "Đã xếp hàng, tới lượt sẽ nghe" : "Đang nghe cả phim trong nền. Tiến độ ở thông báo, hoặc giữ vào phim này");
        App.MAIN.removeCallbacks(STEP);
        App.MAIN.post(STEP);
    }

    // ------------------------------------------------------------------ work

    private static final Runnable STEP = new Runnable() {
        @Override public void run() {
            for (Job j : JOBS) if (j.stop) end(j, null);
            if (JOBS.isEmpty()) return;
            try { step(JOBS.get(0)); } catch (RuntimeException e) { JOBS.get(0).trouble = App.errorText(e); end(JOBS.get(0), null); }
            if (!JOBS.isEmpty()) App.MAIN.postDelayed(this, 1000);
        }
    };

    private static void step(Job j) {
        long now = SystemClock.elapsedRealtime();
        if (AutoSub.playerHears()) {
            quietSince = 0;
            if (j.ai != null) { j.ai.close(); j.ai = null; j.from = -1; }
            j.text = "Chờ trình phát nghe xong phim đang xem";
            return;
        }
        if (quietSince == 0) quietSince = now;
        if (j.ai == null) {
            // the player's lines are written a moment after it closes: this goes on from them
            if (j.opening || now - quietSince < 4000 && !j.text.startsWith("Đang chờ tới")) return;
            j.text = "Đang mở phim";
            if (!MediaCache.offline(j.url)) { open(j, j.url); return; }
            j.opening = true;
            App.bg(() -> MediaCache.serve(app, j.url), u -> {
                j.opening = false;
                if (j.ended) { LocalServer.drop(u); return; }
                LocalServer.drop(j.served);
                j.served = u;
                open(j, u);
            }, e -> {
                j.opening = false;
                j.trouble = App.errorText(e);
                end(j, null);
            });
            return;
        }
        int over = j.ai.over();
        long[] h = j.ai.heard();
        if (over != AutoSub.WORKING) { end(j, h); return; }
        String broken = j.ai.broken();
        if (broken != null) { j.trouble = broken; end(j, null); return; }

        int heat = heat();
        if (heat >= 3) j.hotUntil = now + 60_000;
        boolean hot = heat >= 3 || heat == 2 && j.ai.rest || now < j.hotUntil;
        if (!hot && !j.ai.rest && j.from >= 0) j.worked += 1000;
        j.ai.rest = hot;
        if (h[1] <= 0) { j.text = "Đang mở phim và mô hình nghe"; return; }
        if (h[0] > 0 && (j.from < 0 || h[0] < j.from))        // (fewer: a better model begins the film again)
            { j.from = h[0]; j.began = now; j.worked = 0; }
        j.pct = (int) Math.min(99, h[0] * 100 / h[1]);
        String left = "";
        // (parts heard before are jumped over at once: the speed is of this run only)
        if (j.worked >= 30_000 && h[0] > j.from) {
            long ms = Math.max(0, h[1] - h[0]) * j.worked / (h[0] - j.from);
            left = " · còn khoảng " + Math.max(1, Math.round(ms / 60_000f)) + " phút";
        }
        j.text = j.pct + "% · " + MovieActivity.time(h[0]) + "/" + MovieActivity.time(h[1]) + (hot ? " · máy nóng, đang nghỉ" : left);
    }

    private static void open(Job j, String url) {
        if (AutoSub.playerHears()) return;          // a film was opened in the meantime: asked again next second
        j.pct = -1;
        j.ai = AutoSub.whole(app, j, j.target, url, j.key, j.movieKey, j.title);
    }

    /** How hot the phone is, 0 to 6 (3: Android calls it severe); 0 when it does not say. */
    private static int heat() {
        if (Build.VERSION.SDK_INT < 29) return 0;
        try {
            PowerManager pm = app.getSystemService(PowerManager.class);
            return pm == null ? 0 : pm.getCurrentThermalStatus();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Done, stopped or failed: the engine is closed (what was heard stays), Sơn is told, the next film begins. */
    private static void end(Job j, long[] h) {
        if (j.ended) return;
        j.ended = true;
        JOBS.remove(j);
        AutoSub ai = j.ai;
        int over = ai == null ? AutoSub.WORKING : ai.over();
        File file = ai == null ? null : ai.savedFile();
        String by = ai == null ? "" : ai.engine();
        if (h == null && ai != null) h = ai.heard();
        if (ai != null) ai.close();
        j.ai = null;
        LocalServer.drop(j.served);
        quietSince = 0;
        String say;
        boolean good = false;
        if (over == AutoSub.SAVED || over == AutoSub.HOLES) {
            good = true;
            long took = SystemClock.elapsedRealtime() - j.began;
            say = h[2] + " câu, nghe bằng " + by
                    // the speed, so Sơn knows what a film takes
                    + (j.from >= 0 && h[0] - j.from > 60_000 ? " · " + MovieActivity.time(h[0] - j.from) + " phim hết " + MovieActivity.time(took) : "")
                    + (over == AutoSub.HOLES ? " · có đoạn không đọc được tiếng" : "");
        } else if (over == AutoSub.SILENT) say = "Không nghe thấy lời nói nào trong phim này";
        else if (over == AutoSub.NOT_WRITTEN) say = "Nghe xong nhưng không ghi được file, máy có thể hết chỗ. Làm lại sẽ không phải nghe lại";
        else if (j.trouble != null) say = "Không tạo được phụ đề: " + j.trouble;
        else {
            Island.show("Đã dừng tạo phụ đề. Phần đã nghe được giữ lại, lần sau nghe tiếp", true);
            return;
        }
        Island.show((good ? "Đã có phụ đề: " : "") + (good ? j.title : say), good);
        tell(app, j.key, (good ? "Đã có phụ đề: " : "Phụ đề: ") + j.title, say, good ? file : null, false);
        Activity top = Island.front();
        if (good && top instanceof LocalFilesActivity) ((LocalFilesActivity) top).subsChanged();
    }

    // ------------------------------------------------------------------ notification

    /**
     * @param file the subtitle (a tap opens the subtitle folder; one not in Vietnamese can be translated from here), or null
     * @param failed translating {@code file} failed: offer it again
     */
    static void tell(Context c, String id, String title, String text, File file, boolean failed) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Phụ đề", NotificationManager.IMPORTANCE_DEFAULT));
        int n = id.hashCode();
        Intent open = new Intent(c, LocalFilesActivity.class).putExtra("dir", LocalSubs.dir(c).getAbsolutePath()).putExtra("title", "Thư mục phụ đề")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title).setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true);
        if (file != null) {
            b.setContentIntent(PendingIntent.getActivity(c, n, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            if (failed || !file.getName().matches("(?i).*\\.vi( \\(\\d+\\))?\\.srt")) for (boolean groq : new boolean[]{false, true}) {
                if (!(groq ? Groq.hasKey(c) : Gemini.hasKey(c))) continue;
                Intent t = new Intent(c, DownloadService.class).setAction(DownloadService.ACTION_TRANSLATE)
                        .putExtra("sub", file.getPath()).putExtra("groq", groq).putExtra("note", n);
                b.addAction(0, "Dịch bằng " + (groq ? "Groq" : "Gemini"), DownloadService.command(c, n + (groq ? 2 : 1), t));
            }
        }
        if (file != null) SHOWN.put(file.getPath(), n);
        try { nm.notify(n, b.build()); } catch (SecurityException ignored) { }
    }

    /** Notifications that offer to translate, by file. */
    private static final java.util.Map<String, Integer> SHOWN = new java.util.concurrent.ConcurrentHashMap<>();

    /** The notification that offers to translate {@code f} goes away: it is being translated. */
    static void forget(Context c, File f) {
        Integer n = SHOWN.remove(f.getPath());
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (n != null && nm != null) nm.cancel(n);
    }
}
