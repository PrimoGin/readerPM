package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Dịch bằng…" (Sơn 2/1/2027): a subtitle file of the app's folder into Vietnamese with Gemini or Groq, the whole file
 * at once, in the background. A new file beside it; the one it came from stays as it is. Lines neither would take go
 * to Google, and their number is told.
 */
final class SubTranslate {

    private SubTranslate() { }

    private static final class Job implements DownloadService.Bg {
        final String name, by;
        volatile boolean stop, ended;
        volatile int done, total;
        Job(String name, String by) { this.name = name; this.by = by; }
        @Override public String title() { return "Dịch bằng " + by + ": " + name; }
        @Override public String text() { return total == 0 ? "Đang đọc file" : done + "/" + total + " câu"; }
        @Override public int percent() { return total == 0 ? -1 : done * 100 / total; }
        @Override public boolean active() { return !ended; }
    }

    /** By the file's path. */
    private static final Map<String, Job> JOBS = new ConcurrentHashMap<>();

    static boolean busy() { return !JOBS.isEmpty(); }

    static void stopAll() { for (Job j : JOBS.values()) j.stop = true; }

    /** The row in a subtitle's menu: which translator, or how far it is and how to stop it. */
    static void row(Activity a, Ui.Sheet s, File f) {
        Job j = JOBS.get(f.getPath());
        if (j != null) {
            s.add(R.drawable.ic_stop, "Dừng dịch", "Đang dịch bằng " + j.by + " · " + j.text(), null, false, () -> j.stop = true);
            return;
        }
        s.add(R.drawable.ic_translate, "Dịch bằng…", "Sang tiếng Việt, thành một file mới", null, false, () -> new Ui.Sheet(a)
                .header("Dịch sang tiếng Việt", f.getName(), null, 0)
                .add(R.drawable.ic_translate, "Gemini", about(Gemini.hasKey(a), Gemini.hasKey(a) && Gemini.outToday(a)), null, false, () -> ask(a, f, false))
                .add(R.drawable.ic_translate, "Groq", about(Groq.hasKey(a), Groq.hasKey(a) && Groq.outToday(a)), null, false, () -> ask(a, f, true))
                .show());
    }

    private static String about(boolean key, boolean out) {
        return !key ? "Chưa có khoá, bấm để mở Cài đặt" : out ? "Hôm nay đã hết lượt" : "Dịch cả file, chạy nền";
    }

    private static void ask(Activity a, File f, boolean groq) {
        if (!(groq ? Groq.hasKey(a) : Gemini.hasKey(a))) { AutoSubUi.noKey(a, groq ? "Groq" : "Gemini"); return; }
        start(a, f, groq);
    }

    static void start(Context ctx, File f, boolean groq) {
        Context c = ctx.getApplicationContext();
        String by = groq ? "Groq" : "Gemini", label = SubDeck.label(f.getName())[0];
        Job j = new Job(base(f.getName()), by);
        if (JOBS.putIfAbsent(f.getPath(), j) != null) { Island.show("File này đang được dịch", true); return; }
        WholeSub.forget(c, f);          // its notification has done its work
        DownloadService.hold(c, "dich:" + f.getPath(), j);
        Island.show("Đang dịch bằng " + by + ": " + label, true);
        new Thread(() -> {
            String say;
            File made = null;
            try {
                List<SubFile.Cue> cues = SubFile.parse(SubFile.decode(java.nio.file.Files.readAllBytes(f.toPath())));
                if (cues.isEmpty()) throw new Exception("file này không có câu nào đọc được");
                String tag = SubFile.tag(cues), src = tag.substring(2, 4);
                if ("vi".equals(src)) throw new Exception("phụ đề này đã là tiếng Việt");
                String from = "xx".equals(src) ? "" : src;
                String film = LocalSubs.filmOf(c, f), names = NameList.key(film, null);
                String[] text = new String[cues.size()];
                for (int i = 0; i < text.length; i++) text[i] = cues.get(i).text.replace('\n', ' ').trim();
                j.total = text.length;
                int google = SubCat.online((context, lines) -> SubCat.cloud(c, groq, names, from, context, lines), text,
                        () -> j.stop, (done, total) -> { j.done = done; j.total = total; });
                made = LocalSubs.saveLike(c, f, nameFor(f.getName(), tag), srt(cues, text).getBytes(StandardCharsets.UTF_8));
                say = "Đã dịch xong " + text.length + " câu" + (google > 0 ? ", trong đó " + google + " câu phải dùng Google" : "");
            } catch (Throwable e) {
                say = j.stop ? "Đã dừng dịch, chưa lưu gì" : "Chưa dịch được: " + (e instanceof Exception ? App.errorText((Exception) e) : "máy thiếu bộ nhớ");
            }
            String told = say;
            File file = made;
            JOBS.remove(f.getPath(), j);
            j.ended = true;
            App.MAIN.post(() -> {
                Island.show(told, file != null);
                if (!j.stop || file != null) WholeSub.tell(c, f.getPath(), j.name, told, file == null ? f : file, file == null);
                Activity top = Island.front();
                if (top instanceof LocalFilesActivity) ((LocalFilesActivity) top).subsChanged();
            });
        }, "sub-translate").start();
    }

    /** The film's name in a subtitle's: what the app puts behind it is left out. */
    static String base(String name) {
        return name.replaceAll("\\.[A-Za-z0-9]{2,4}$", "")
                .replaceAll("(?i)\\.(?:ai|dich|dang-do)\\.(?:[a-z0-9]+\\.)?(?:vi|en|goc)( \\(\\d+\\))?$", "$1");
    }

    /** "Phim.ai.sensevoice.goc.srt" → "Phim.dich.tujaabcd.vi.srt", as the players name a subtitle they translated. */
    static String nameFor(String name, String tag) { return base(name) + ".dich." + tag + ".vi.srt"; }

    static String srt(List<SubFile.Cue> cues, String[] text) {
        StringBuilder b = new StringBuilder();
        int n = 1;
        for (int i = 0; i < text.length; i++) {
            if (text[i].isEmpty()) continue;
            b.append(n++).append('\n').append(time(cues.get(i).start)).append(" --> ").append(time(cues.get(i).end)).append('\n')
                    .append(text[i]).append("\n\n");
        }
        return b.toString();
    }

    private static String time(long ms) {
        ms = Math.max(0, ms);
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000);
    }
}
