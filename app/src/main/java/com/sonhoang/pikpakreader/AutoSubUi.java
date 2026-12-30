package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;

/** The "Trên máy" part of the players' AI menu, and the checks before on-device subtitles start. */
final class AutoSubUi {

    interface Set { void on(String target); }

    private AutoSubUi() { }

    /** Adds the on-device choices under their own heading (no way to restart: the translator item only switches). */
    static void addItems(PopMenu m, String current, Set set) { addItems(m, current, set, null); }

    /**
     * Adds the on-device choices under their own heading, then which translator to use.
     *
     * @param restart called after the translator was switched while a translating target is on, so it starts
     *                again with the new one (may be null)
     */
    static void addItems(PopMenu m, String current, Set set, Runnable restart) { addItems(m, current, set, restart, null); }

    /**
     * As above, plus "Nghe lại bằng Parakeet" for the film when Parakeet is downloaded and the film is being heard.
     *
     * @param filmKey {@link AutoSub#filmKey} of the playing film (null: no such item)
     */
    static void addItems(PopMenu m, String current, Set set, Runnable restart, String filmKey) {
        m.section("Trên máy · không cần PikPak");
        boolean local = LocalMt.chosen(m.context());
        String cn = LocalMt.cloudName(m.context());
        String tr = local ? "Máy nghe, máy dịch (Hy-MT3)" : "Máy nghe, " + cn + " dịch";
        m.item(R.drawable.ic_subtitles, 0, "Phim tiếng Việt", "Máy nghe tiếng Việt, ra phụ đề Việt", AutoSub.VIET.equals(current), false,
                () -> set.on(AutoSub.VIET));
        m.item(R.drawable.ic_subtitles, 0, "Phụ đề tiếng gốc", "Máy tự nghe tiếng phim (Trung, Anh, Nhật, Hàn)", AutoSub.ORIGINAL.equals(current), false,
                () -> set.on(AutoSub.ORIGINAL));
        m.item(R.drawable.ic_translate, 0, "Dịch sang tiếng Việt", tr, AutoSub.TO_VI.equals(current), false,
                () -> set.on(AutoSub.TO_VI));
        m.item(R.drawable.ic_translate, 0, "Dịch sang tiếng Anh", tr, AutoSub.TO_EN.equals(current), false,
                () -> set.on(AutoSub.TO_EN));
        String own = (local ? "Hy-MT3" : cn) + " dịch file đang chọn ở nút Phụ đề (CC), hoặc phụ đề trong file phim trên máy";
        m.item(R.drawable.ic_translate, 0, "Dịch phụ đề đang xem sang tiếng Việt", own, AutoSub.SUB_VI.equals(current), false,
                () -> set.on(AutoSub.SUB_VI));
        m.item(R.drawable.ic_translate, 0, "Dịch phụ đề đang xem sang tiếng Anh", own, AutoSub.SUB_EN.equals(current), false,
                () -> set.on(AutoSub.SUB_EN));
        android.content.Context pc = m.context();
        String asian = filmKey == null ? null : AutoSub.asianFilm(pc, filmKey);
        if (asian != null && filmKey != null && AutoSub.paraFilm(pc, filmKey)) {
            // turned on before SenseVoice locked the language: say why it is off and let Sơn clear it
            m.item(R.drawable.ic_subtitles, 0, "Nghe lại bằng Parakeet",
                    "Phim này nghe ra " + AutoSub.langName(asian) + ", Parakeet không nghe được nên đang dùng SenseVoice · bấm để bỏ",
                    false, false, () -> AutoSub.setParaFilm(pc, filmKey, false));
        } else if (asian == null && filmKey != null && restart != null && AutoSub.hears(current) && ModelPack.PARAKEET.ready(pc)) {
            boolean on = AutoSub.paraFilm(pc, filmKey);
            m.item(R.drawable.ic_subtitles, 0, "Nghe lại bằng Parakeet",
                    on ? "Phim này đang nghe bằng Parakeet · bấm để quay về SenseVoice"
                            : "Cho phim tiếng Anh, châu Âu · nghe lại cả phim, lưu file phụ đề riêng, file SenseVoice giữ nguyên",
                    on, false, () -> {
                        AutoSub.setParaFilm(pc, filmKey, !on);
                        String msg = on ? "Quay về SenseVoice cho phim này"
                                : "Nghe lại cả phim bằng Parakeet. Nghe xong, mở lại phim sẽ thấy file phụ đề Parakeet trong danh sách phụ đề";
                        if (pc instanceof Activity) Toasts.show((Activity) pc, msg);
                        else android.widget.Toast.makeText(pc, msg, android.widget.Toast.LENGTH_LONG).show();
                        restart.run();
                    });
        }
        if (AutoSub.fromSubs(current) && restart != null)
            m.item(R.drawable.ic_subtitles, 0, "Chọn phụ đề khác để dịch", null, false, false, () -> {
                PICKED.clear();
                restart.run();
            });

        if (ModelPack.HAAS.ready(m.context()) || ModelPack.QWEN3.ready(m.context()) || ModelPack.NANO.ready(m.context()) || ModelPack.anyTiny(m.context())) {
            // Sơn 20/12: switch the hearing model to compare (each keeps its own lines and .srt)
            android.content.Context mc = m.context();
            String on = AutoSub.picked(mc);
            m.section("Bộ nghe");
            m.item(R.drawable.ic_subtitles, 0, "Tự chọn", "SenseVoice, rồi Parakeet / Haas-ja / Moonshine theo tiếng của phim",
                    on.isEmpty(), false, () -> hearBy(mc, "auto", current, restart));
            if (ModelPack.HAAS.ready(mc)) m.item(R.drawable.ic_subtitles, 0, ("Haas-ja " + ModelPack.HAAS.version(mc)).trim(),
                    "Chỉ cho phim tiếng Nhật, nghe luôn không cần nhận tiếng", "haas".equals(on), false, () -> hearBy(mc, "haas", current, restart));
            if (ModelPack.anyTiny(mc)) m.item(R.drawable.ic_subtitles, 0, "TinyASR", tinyNames(mc) + " · rất nhẹ, nhận bảng tên riêng",
                    "tiny".equals(on), false, () -> hearBy(mc, "tiny", current, restart));
            if (ModelPack.NANO.ready(mc)) m.item(R.drawable.ic_subtitles, 0, "Cohere Nano",
                    "Một mô hình nghe 14 thứ tiếng, có dấu câu · nhanh hơn Qwen3-ASR",
                    "nano".equals(on), false, () -> hearBy(mc, "nano", current, restart));
            if (ModelPack.QWEN3.ready(mc)) m.item(R.drawable.ic_subtitles, 0, "Qwen3-ASR", "Một mô hình nghe 30 thứ tiếng, chịu nhạc nền · chậm hơn",
                    "qwen3".equals(on), false, () -> hearBy(mc, "qwen3", current, restart));
        }
        m.section("Bộ dịch");
        android.content.Context c = m.context();
        String eng = LocalMt.engine(c);
        m.item(R.drawable.ic_translate, 0, "Gemini",
                Gemini.hasKey(c) ? "Khoá AI Studio của anh · dịch 50 câu mỗi lần" + (Groq.hasKey(c) ? " · hết lượt thì sang Groq" : "")
                        : "Chưa có khoá Gemini",
                "gemini".equals(eng), false, () -> choose(c, "gemini", current, restart));
        m.item(R.drawable.ic_translate, 0, "Groq",
                Groq.hasKey(c) ? "Khoá Groq của anh · " + Groq.model(c) + (Gemini.hasKey(c) ? " · hết lượt thì sang Gemini" : "")
                        : "Chưa có khoá Groq",
                "groq".equals(eng), false, () -> choose(c, "groq", current, restart));
        m.item(R.drawable.ic_translate, 0, "Hy-MT3 trên máy", ModelPack.HYMT.ready(c) ? "Không cần mạng · chậm hơn Gemini"
                : "Chưa tải (" + ModelPack.HYMT.downloadSize() + ")", local, false, () -> choose(c, "local", current, restart));
    }

    /** "Lưu phụ đề hiện có", while the phone's own subtitles are on: also for a film that is not done yet. */
    static void addSave(PopMenu m, Activity a, SubEngine ai) {
        if (!(ai instanceof AutoSub)) return;
        AutoSub on = (AutoSub) ai;
        m.item(R.drawable.ic_download, 0, "Lưu phụ đề hiện có", "Ra file .srt phần đã nghe và đã dịch, kể cả đang dở", false, false,
                () -> App.bg(on::saveNow, t -> Toasts.show(a, t), e -> Toasts.show(a, "Không lưu được phụ đề: " + App.errorText(e))));
    }

    /** "Nghe tiếng Nhật, Việt": the languages TinyASR is downloaded for. */
    static String tinyNames(android.content.Context c) {
        StringBuilder b = new StringBuilder();
        for (ModelPack m : ModelPack.TINY) if (m.ready(c))
            b.append(b.length() == 0 ? "Nghe tiếng " : ", ").append(m.title.substring("TinyASR ".length()));
        return b.toString();
    }

    /** Switches the model that hears films; one that is hearing now starts again with it. */
    private static void hearBy(android.content.Context c, String asr, String current, Runnable restart) {
        String now = AutoSub.picked(c);
        Prefs.setAiAsr(c, asr);
        if (!AutoSub.picked(c).equals(now) && restart != null && AutoSub.hears(current)) restart.run();
    }

    /** Switches the translator; a translating target that is on starts again with it. */
    private static void choose(android.content.Context c, String engine, String current, Runnable restart) {
        Activity a = c instanceof Activity ? (Activity) c : null;
        boolean local = "local".equals(engine);
        if (engine.equals(LocalMt.engine(c))) return;
        if (local && !ModelPack.HYMT.ready(c)) {
            if (a != null) askDownload(a, ModelPack.HYMT, "Cần tải Hy-MT3",
                    "Dịch trên máy cần tải Hy-MT3 một lần " + ModelPack.HYMT.downloadSize()
                            + " (nên dùng Wi-Fi). Tải xong thì chọn lại Hy-MT3 ở đây.");
            return;
        }
        if ("gemini".equals(engine) && !Gemini.hasKey(c) || "groq".equals(engine) && !Groq.hasKey(c)) {
            if (a != null) noKey(a, "groq".equals(engine) ? "Groq" : "Gemini");
            return;
        }
        LocalMt.setEngine(c, engine);
        String msg = local ? "Đã chọn dịch trên máy bằng Hy-MT3" : "Đã chọn dịch bằng " + LocalMt.cloudName(c);
        if (a != null) Toasts.show(a, msg);
        else android.widget.Toast.makeText(c, msg, android.widget.Toast.LENGTH_SHORT).show();
        if (restart != null && AutoSub.translates(current)) restart.run();
    }

    private static void noKey(Activity a) { noKey(a, "Gemini"); }

    private static void noKey(Activity a, String which) {
        new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle("Chưa có khoá " + which)
                .setMessage("Groq".equals(which)
                        ? "Để dịch bằng Groq cần dán khoá Groq của anh ở Cài đặt › Phụ đề › Dịch phụ đề."
                        : "Để dịch cần khoá API Gemini của anh (lấy miễn phí ở Google AI Studio), "
                        + "hoặc chọn Groq hay dịch trên máy bằng Hy-MT3.")
                .setPositiveButton("Mở Cài đặt", (d, w) -> openSettings(a))
                .setNegativeButton("Thôi", null)
                .show();
    }

    /**
     * True when on-device subtitles can start for {@code target}. Otherwise says what is missing and offers
     * to download it or to open the settings page.
     */
    static boolean canStart(Activity a, String target) {
        ModelPack asr = AutoSub.pack(a, target);
        if (!AutoSub.fromSubs(target) && !asr.ready(a)) {
            askDownload(a, asr, "Cần tải mô hình nhận giọng",
                    "Phụ đề trên máy cần mô hình " + asr.title + " (" + asr.use + "), tải một lần " + asr.downloadSize()
                            + ". Không dùng nữa thì xoá trong Cài đặt › Phụ đề.");
            return false;
        }
        if (AutoSub.translates(target)) {
            if (LocalMt.chosen(a)) {
                if (!ModelPack.HYMT.ready(a)) {
                    askDownload(a, ModelPack.HYMT, "Cần tải bộ dịch trên máy",
                            "Anh chọn dịch trên máy bằng Hy-MT3, cần tải một lần " + ModelPack.HYMT.downloadSize()
                                    + " (nên dùng Wi-Fi). Hoặc chọn Gemini ở mục Bộ dịch trong menu này.");
                    return false;
                }
            } else if (!Gemini.hasKey(a) && !Groq.hasKey(a)) {
                noKey(a);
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

    interface Ready { void on(SubFile.Source source, java.util.List<SubFile.Cue> cues); }

    /**
     * Translating the film's own subtitles: finds them, asks which one when there are several (the choice is kept
     * per film while the app runs), reads its lines and hands them to {@code ready}. {@code still} is asked before each step, so
     * nothing happens after the user turned it off or left. {@code failed} runs when there is nothing to start.
     */
    static void startFromSubs(Activity a, String videoUrl, java.util.List<String> subUrls, java.util.List<String> subNames,
                              String key, String movieKey, java.util.function.BooleanSupplier still, Ready ready,
                              Runnable failed) {
        if (SubFile.canLookInside(videoUrl) && Ffmpeg.available(a))
            Toasts.show(a, "Đang tìm phụ đề của phim…");
        App.bg(() -> SubFile.sources(a, videoUrl, subUrls, subNames, movieKey), list -> {
            if (!still.getAsBoolean()) return;
            if (list.isEmpty()) {
                new androidx.appcompat.app.AlertDialog.Builder(a)
                        .setTitle("Phim chưa có phụ đề để dịch")
                        .setMessage(SubFile.canLookInside(videoUrl)
                                ? "Không thấy file phụ đề nào, và trong file phim không có phụ đề dạng chữ (phụ đề dạng hình như PGS thì chưa đọc được)."
                                : "Không thấy file phụ đề nào mở cùng phim. Phụ đề nằm trong file phim chỉ lấy được khi phim ở trên máy "
                                    + "(phim trên mạng phải tải cả phim mới lấy được). Có thể tìm phụ đề trong mục Phụ đề của phim, "
                                    + "hoặc dùng \"Dịch sang tiếng Việt\" để máy nghe tiếng phim.")
                        .setPositiveButton("Đóng", null)
                        .show();
                failed.run();
                return;
            }
            String kept = PICKED.get(key);
            for (SubFile.Source s : list) if (s.id.equals(kept)) { loadSubs(a, s, videoUrl, still, ready, failed); return; }
            if (list.size() == 1) { loadSubs(a, list.get(0), videoUrl, still, ready, failed); return; }
            String[] names = new String[list.size()];
            for (int i = 0; i < names.length; i++) names[i] = list.get(i).name + "\n" + list.get(i).detail;
            new androidx.appcompat.app.AlertDialog.Builder(a)
                    .setTitle("Dịch phụ đề nào?")
                    .setItems(names, (d, w) -> {
                        SubFile.Source s = list.get(w);
                        PICKED.put(key, s.id);
                        loadSubs(a, s, videoUrl, still, ready, failed);
                    })
                    .setOnCancelListener(d -> failed.run())
                    .show();
        }, e -> {
            if (!still.getAsBoolean()) return;
            Toasts.show(a, "Không tìm được phụ đề: " + App.errorText(e));
            failed.run();
        });
    }

    private static void loadSubs(Activity a, SubFile.Source s, String videoUrl, java.util.function.BooleanSupplier still,
                                 Ready ready, Runnable failed) {
        if (s.url == null) Toasts.show(a, "Đang lấy phụ đề trong file phim…");
        App.bg(() -> SubFile.load(a, s, videoUrl), cues -> {
            if (!still.getAsBoolean()) return;
            if (cues.isEmpty()) {
                Toasts.show(a, "Phụ đề " + s.name + " không có câu nào đọc được");
                failed.run();
                return;
            }
            ready.on(s, cues);
        }, e -> {
            if (!still.getAsBoolean()) return;
            Toasts.show(a, "Không đọc được phụ đề " + s.name + ": " + App.errorText(e));
            failed.run();
        });
    }

    /** The file just found on SubtitleCat is the one to translate: no question which. */
    static void pickSub(String key, String fileName) { PICKED.put(key, "f:" + fileName); }

    /** {@code list} with {@code extra} behind it (either may be null). */
    static java.util.ArrayList<String> with(java.util.List<String> list, String extra) {
        java.util.ArrayList<String> out = list == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(list);
        if (extra != null) out.add(extra);
        return out;
    }

    /** Which subtitle was picked per film while the app runs, so a restart (another translator) doesn't ask again. */
    private static final java.util.Map<String, String> PICKED = new java.util.concurrent.ConcurrentHashMap<>();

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
