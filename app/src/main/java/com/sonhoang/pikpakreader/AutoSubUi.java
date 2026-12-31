package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Intent;

/** The "Trên máy" part of the players' AI menu, and the checks before on-device subtitles start. */
final class AutoSubUi {

    interface Set { void on(String target); }

    private AutoSubUi() { }

    /**
     * The players' AI menu (Sơn 30/12/2026, after the iPhone's): one page with what is used every day, the rest one tap
     * further. Both players show the same.
     */
    static final class Menu {
        private final Activity a;
        private final boolean pikpak;
        private final String current, filmKey;
        private final SubEngine ai;
        private final Set set;
        private final Runnable restart, look;
        private Runnable exo;
        private PopMenu m;

        /**
         * @param pikpak  the film is on PikPak: its servers can hear it
         * @param filmKey {@link AutoSub#filmKey} of the playing film
         * @param restart starts what is on again (another listener or translator was picked)
         * @param look    opens size, place, timing and names
         */
        Menu(Activity a, boolean pikpak, String current, SubEngine ai, String filmKey, Set set, Runnable restart, Runnable look) {
            this.a = a; this.pikpak = pikpak; this.current = current; this.ai = ai; this.filmKey = filmKey;
            this.set = set; this.restart = restart; this.look = look;
        }

        /** VLC's way out when it gives no sound. */
        Menu exo(Runnable r) { exo = r; return this; }

        void show(android.view.View anchor) {
            m = new PopMenu(a);
            first();
            m.show(anchor, false, false);
        }

        private void row(int icon, String title, String sub, String target) {
            m.item(icon, 0, title, sub, target.equals(current), false, () -> set.on(target));
        }

        private void first() {
            m.item(R.drawable.ic_block, 0, "Tắt phụ đề AI", null, current == null, false, () -> set.on(null));
            if (pikpak) row(R.drawable.ic_cloud, "PikPak dịch sang tiếng Việt", null, "vi");
            row(R.drawable.ic_phone, "Máy dịch sang tiếng Việt", null, AutoSub.TO_VI);
            m.divider();
            m.page(R.drawable.ic_audio, "Máy nghe bằng", earName(), this::ears);
            m.page(R.drawable.ic_translate, "Dịch bằng", mtName(), this::translators);
            m.item(R.drawable.ic_style, 0, "Chỉnh chữ", "Cỡ, vị trí, sớm muộn, tên riêng", false, false, look);
            m.page(R.drawable.ic_more_vert, "Thêm", rare(), this::more);
            m.note(ai == null ? "" : ai.statusText());
        }

        private String earName() {
            switch (AutoSub.picked(a)) {
                case "haas": return ("Haas-ja " + ModelPack.HAAS.version(a)).trim();
                case "nano": return "Cohere Nano";
                case "tiny": return "TinyASR";
                case "qwen3": return "Qwen3-ASR";
                default: return "Tự chọn";
            }
        }

        private String mtName() {
            String e = LocalMt.engine(a);
            return "groq".equals(e) ? "Groq" : "local".equals(e) ? "Hy-MT3 trên máy" : "Gemini";
        }

        /** What is on, when its row is on the last page. */
        private String rare() {
            if (current == null) return "";
            switch (current) {
                case AutoSub.ORIGINAL: return "Đang hiện tiếng gốc";
                case AutoSub.TO_EN: return "Đang dịch tiếng Anh";
                case AutoSub.VIET: return "Phim tiếng Việt";
                case AutoSub.SUB_VI: case AutoSub.SUB_EN: return "Đang dịch phụ đề";
                case AiSubtitle.DETECT: case "en": return "PikPak";
                default: return "";
            }
        }

        private void ears() {
            m.back("Máy nghe bằng", this::first);
            String on = AutoSub.picked(a);
            m.item(R.drawable.ic_audio, 0, "Tự chọn", "Nhận tiếng phim trước, rồi đổi bộ hợp nhất", on.isEmpty(), false,
                    () -> hearBy(a, "auto", current, restart));
            ear("haas", ("Haas-ja " + ModelPack.HAAS.version(a)).trim(), "Chỉ phim tiếng Nhật", ModelPack.HAAS, on);
            ear("nano", "Cohere Nano", "Nghe 14 thứ tiếng, có dấu câu", ModelPack.NANO, on);
            if (ModelPack.anyTiny(a)) m.item(R.drawable.ic_audio, 0, "TinyASR", "Rất nhẹ, dễ sót chữ ở hội thoại · " + tinyNames(a), "tiny".equals(on), false,
                    () -> hearBy(a, "tiny", current, restart));
            else if (TinyAsr.available()) m.item(R.drawable.ic_download, 0, "TinyASR", "Chưa tải · mỗi tiếng một gói, chọn trong Cài đặt", false, false,
                    () -> openSettings(a));
            ear("qwen3", "Qwen3-ASR", "Nghe 30 thứ tiếng, chậm hơn", ModelPack.QWEN3, on);
            String news = ModelNews.waiting(a);
            if (!news.isEmpty()) m.item(R.drawable.ic_refresh, 0, "Có bản mới: " + news, "Mở Cài đặt để cập nhật", false, false, () -> openSettings(a));
        }

        /** One listener; not downloaded yet: a tap asks to download it. */
        private void ear(String asr, String name, String use, ModelPack p, String on) {
            if (p.ready(a)) m.item(R.drawable.ic_audio, 0, name, use, asr.equals(on), false, () -> hearBy(a, asr, current, restart));
            else m.item(R.drawable.ic_download, 0, name, (p.downloading() ? "Đang tải" : "Chưa tải · " + p.downloadSize()) + " · " + use, false, false,
                    () -> askDownload(a, p, "Tải " + p.shortTitle() + "?", p.use + ". Tải một lần " + p.downloadSize() + ", nên dùng Wi-Fi. Tải xong thì chọn lại ở đây."));
        }

        private void translators() {
            m.back("Dịch bằng", this::first);
            String on = LocalMt.engine(a);
            m.item(R.drawable.ic_translate, 0, "Gemini", Gemini.hasKey(a) ? "Khoá của anh" + (Groq.hasKey(a) ? " · hết lượt thì sang Groq" : "") : "Chưa có khoá Gemini",
                    "gemini".equals(on), false, () -> choose(a, "gemini", current, restart));
            m.item(R.drawable.ic_translate, 0, "Groq", Groq.hasKey(a) ? "Khoá của anh" + (Gemini.hasKey(a) ? " · hết lượt thì sang Gemini" : "") : "Chưa có khoá Groq",
                    "groq".equals(on), false, () -> choose(a, "groq", current, restart));
            m.item(R.drawable.ic_translate, 0, "Hy-MT3 trên máy", ModelPack.HYMT.ready(a) ? "Không cần mạng, chậm hơn" : "Chưa tải · " + ModelPack.HYMT.downloadSize(),
                    "local".equals(on), false, () -> choose(a, "local", current, restart));
        }

        private void more() {
            m.back("Thêm", this::first);
            row(R.drawable.ic_subtitles, "Chỉ hiện tiếng gốc", null, AutoSub.ORIGINAL);
            row(R.drawable.ic_translate, "Máy dịch sang tiếng Anh", null, AutoSub.TO_EN);
            row(R.drawable.ic_subtitles, "Phim nói tiếng Việt", "Hiện lời nói thành chữ", AutoSub.VIET);
            row(R.drawable.ic_cc, "Dịch phụ đề đang xem", "Sang tiếng Việt · file ở nút CC, hoặc trong phim", AutoSub.SUB_VI);
            row(R.drawable.ic_cc, "Dịch phụ đề đang xem", "Sang tiếng Anh", AutoSub.SUB_EN);
            if (AutoSub.fromSubs(current)) m.item(R.drawable.ic_cc, 0, "Chọn phụ đề khác để dịch", null, false, false, () -> {
                PICKED.clear();
                restart.run();
            });
            parakeet();
            if (pikpak) {
                m.divider();
                row(R.drawable.ic_cloud, "PikPak nghe, giữ tiếng gốc", null, AiSubtitle.DETECT);
                row(R.drawable.ic_cloud, "PikPak dịch sang tiếng Anh", null, "en");
            }
            m.divider();
            if (ai instanceof AutoSub) {
                AutoSub on = (AutoSub) ai;
                m.item(R.drawable.ic_download, 0, "Lưu phụ đề hiện có", "Ra file .srt, đang dở cũng lưu được", false, false,
                        () -> App.bg(on::saveNow, t -> Toasts.show(a, t), e -> Toasts.show(a, "Không lưu được phụ đề: " + App.errorText(e))));
            }
            m.item(R.drawable.ic_settings, 0, "Cài đặt và mô hình", null, false, false, () -> openSettings(a));
            if (exo != null) m.item(R.drawable.ic_open_in_new, 0, "Xem tiếp bằng ExoPlayer", "Dùng khi VLC không lấy được tiếng phim", false, false, exo);
        }

        /** "Nghe lại bằng Parakeet": for a film Parakeet can hear, when it is downloaded. */
        private void parakeet() {
            String asian = AutoSub.asianFilm(a, filmKey);
            boolean on = AutoSub.paraFilm(a, filmKey);
            if (asian != null) {
                // turned on before SenseVoice locked the language: say why it is off and let Sơn clear it
                if (on) m.item(R.drawable.ic_audio, 0, "Nghe lại bằng Parakeet",
                        "Không nghe được " + AutoSub.langName(asian) + " · bấm để bỏ", false, false, () -> AutoSub.setParaFilm(a, filmKey, false));
                return;
            }
            if (!AutoSub.hears(current) || !ModelPack.PARAKEET.ready(a)) return;
            m.item(R.drawable.ic_audio, 0, "Nghe lại bằng Parakeet", on ? "Đang dùng cho phim này · bấm để bỏ" : "Cho phim tiếng Anh, châu Âu", on, false, () -> {
                AutoSub.setParaFilm(a, filmKey, !on);
                Toasts.show(a, on ? "Quay về SenseVoice cho phim này"
                        : "Nghe lại cả phim bằng Parakeet. Nghe xong, mở lại phim sẽ thấy file phụ đề Parakeet trong danh sách phụ đề");
                restart.run();
            });
        }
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
                                    + " (nên dùng Wi-Fi). Hoặc chọn Gemini ở Dịch bằng.");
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
