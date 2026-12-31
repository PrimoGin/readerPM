package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The subtitle files of the playing film, in both players (Sơn 28/12): the app reads and draws them itself, so each
 * has its real name (VLC called them "Track 1", "Track 2"), another one shows at once, two can be compared one over
 * the other (A white, B yellow), and style and time change without opening the film again. Subtitles inside the
 * film stay with the player and are only listed here. Main thread.
 */
final class SubDeck {

    /** A subtitle inside the film. */
    static final class Track {
        final String label;
        final boolean on;
        final Object ref;
        Track(String label, boolean on, Object ref) { this.label = label; this.on = on; this.ref = ref; }
    }

    interface Host {
        /** Where the film is, in ms; -1 when nothing plays. */
        long position();
        List<Track> tracks();
        /** The user chose this one inside the film (null: none). */
        void useTrack(Track t);
        /** A file shows now, or none any more: the film's own subtitles give way or may come back. */
        void filesOn(boolean on);
        /** The user chose something here: the AI's subtitles stop. */
        void chosen();
        /** The app's AI words show: files stay away. */
        boolean aiWords();
        void searchWeb();
        void pickFile();
        void adjust();
        /** Which film, for the kept time offsets. */
        String film();
        /** Two are compared, or not: the A / B button. */
        void compared(boolean two);
    }

    private static final class Item {
        final String url, name;
        List<SubFile.Cue> cues;
        boolean loading, failed;
        long offset;
        Item(String url, String name) { this.url = url; this.name = name; }
    }

    private final Activity act;
    private final Host host;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Item> items = new ArrayList<>();
    private final LinearLayout box;
    private final SubText viewA, viewB;
    private Item a, b;
    private boolean two, running;
    private String shownA, shownB;

    SubDeck(Activity act, FrameLayout root, int index, Host host) {
        this.act = act;
        this.host = host;
        int dp = Math.round(act.getResources().getDisplayMetrics().density);
        box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        viewA = new SubText(act);
        viewB = new SubText(act);
        for (SubText v : new SubText[]{viewA, viewB}) {
            v.setPadding(dp * 8, dp * 2, dp * 8, dp * 2);
            v.setMaxLines(5);
            v.setVisibility(View.GONE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = dp * 2;
            box.addView(v, lp);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.leftMargin = lp.rightMargin = dp * 24;
        root.addView(box, index, lp);
        box.post(this::look);
        // turned, split or in the small window: the letters follow the picture's size
        root.addOnLayoutChangeListener((v, l, t, r, bo, ol, ot, or, ob) -> { if (bo - t != ob - ot || r - l != or - ol) box.post(this::look); });
    }

    // ------------------------------------------------------------------ what there is

    /** Files the app can read and draw; others (pictures: .sub, .sup) are the player's. */
    static boolean readable(String name) {
        return name != null && name.toLowerCase(Locale.ROOT).matches(".*\\.(srt|ass|ssa|vtt)");
    }

    /** A film opens: its files, the first one shown (none of them when there is none). */
    void set(List<String> urls, List<String> names) { set(urls, names, true); }

    /** @param show false: they are only offered (a page's subtitles, none of them Vietnamese) */
    void set(List<String> urls, List<String> names, boolean show) {
        items.clear();
        a = b = null;
        two = false;
        if (urls != null) for (int i = 0; i < urls.size(); i++) {
            String n = names != null && i < names.size() ? names.get(i) : null;
            if (readable(n)) items.add(new Item(urls.get(i), n));
        }
        if (show && !items.isEmpty()) a = items.get(0);
        changed();
    }

    /** One more file (just found or picked), shown at once; beside the other one while two are compared. */
    void add(String url, String name) {
        Item it = null;
        for (Item x : items) if (x.url.equals(url)) it = x;
        if (it == null) items.add(0, it = new Item(url, name));
        else { it.cues = null; it.failed = false; }        // the same file written again
        if (two && a != null && a != it) b = it; else a = it;
        changed();
    }

    boolean on() { return a != null; }

    boolean compares() { return two; }

    /** The file being read by the viewer (A), or null. */
    String name() { return a == null ? null : a.name; }

    private void changed() {
        if (two && (a == null || b == null)) two = a != null && b != null;
        for (Item x : new Item[]{a, two ? b : null}) if (x != null) load(x);
        shownA = shownB = null;
        host.compared(two);
        host.filesOn(a != null);
        look();
        tick();
    }

    private void load(Item it) {
        if (it.cues != null || it.loading || it.failed) return;
        it.loading = true;
        it.offset = SubLook.offset(act, key(it));
        App.bg(() -> SubFile.load(act, new SubFile.Source("f:" + it.name, it.name, "", it.url, -1), null), cues -> {
            it.loading = false;
            it.cues = cues;
            if (cues.isEmpty()) { it.failed = true; say(it, "không có câu nào đọc được"); }
        }, e -> {
            it.loading = false;
            it.failed = true;
            say(it, App.errorText(e));
        });
    }

    private void say(Item it, String why) {
        if (!act.isFinishing() && (it == a || it == b)) Toasts.show(act, "Không đọc được phụ đề " + label(it.name)[0] + ": " + why);
    }

    // ------------------------------------------------------------------ showing

    void start() { if (!running) { running = true; tick(); } }

    void stop() { running = false; ui.removeCallbacks(tick); }

    private final Runnable tick = this::tick;

    private void tick() {
        ui.removeCallbacks(tick);
        if (!running) return;
        long p = host.position();
        boolean show = p >= 0 && !host.aiWords();
        shownA = put(viewA, show ? at(a, p) : "", shownA, two ? "A  " : "");
        shownB = put(viewB, show && two ? at(b, p) : "", shownB, "B  ");
        if (a != null) ui.postDelayed(tick, 80);
    }

    private static String put(SubText v, String t, String was, String mark) {
        if (t.equals(was)) return was;
        v.setText(t.isEmpty() ? "" : mark + t);
        v.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
        return t;
    }

    private static String at(Item it, long p) { return it == null || it.cues == null ? "" : words(it.cues, p - it.offset); }

    /** The lines said at {@code p}; {@code cues} are in order of their start. */
    static String words(List<SubFile.Cue> cues, long p) {
        int lo = 0, hi = cues.size();
        while (lo < hi) { int m = (lo + hi) >>> 1; if (cues.get(m).start <= p) lo = m + 1; else hi = m; }
        StringBuilder s = new StringBuilder();
        for (int i = Math.max(0, lo - 8); i < lo; i++) {
            SubFile.Cue c = cues.get(i);
            if (p >= c.end) continue;
            s.append(s.length() == 0 ? "" : "\n").append(c.text);
        }
        return s.toString();
    }

    /** Style, size and height as chosen; two at a time a little smaller. */
    void look() {
        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        View root = (View) box.getParent();
        int h = root != null && root.getHeight() > 0 ? root.getHeight() : dm.heightPixels;
        float px = Math.min(h, dm.widthPixels) * 0.0533f * SubLook.size(act) / 100f * (two ? 0.85f : 1f);
        for (SubText v : new SubText[]{viewA, viewB}) {
            v.style();
            v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px);
        }
        if (two) viewB.setTextColor(SubLook.color(act) == 0xFFFFE45C ? 0xFFFFFFFF : 0xFFFFE45C);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) box.getLayoutParams();
        lp.bottomMargin = SubLook.foot(h) + h * SubLook.lift(act) / 100;
        box.setLayoutParams(lp);
        SubLook.raise(box, bar);
    }

    private int bar;

    /** The player's buttons show and take {@code px} at the bottom; 0: they are away. */
    void bar(int px) {
        bar = px;
        SubLook.raise(box, bar);
    }

    void swap() {
        if (!two) return;
        Item x = a;
        a = b;
        b = x;
        changed();
    }

    private String key(Item it) { return SubLook.key(host.film(), "file:" + it.name); }

    /** What "Chỉnh phụ đề" keeps the time offset under, for A. */
    String offsetKey() { return a == null ? null : key(a); }

    void setOffset(long ms) { if (a != null) a.offset = ms; }

    // ------------------------------------------------------------------ the panel

    /** Title and detail of a file: "HMN-637 · SubtitleCat 889 · Tiếng Việt.srt" is "Tiếng Việt", "SubtitleCat 889". */
    static String[] label(String name) {
        String ai = AutoSub.subLabel(name);
        if (ai != null && !ai.equals(name)) return new String[]{ai, ""};
        String n = name.replaceAll("(?i)\\.(srt|ass|ssa|vtt)$", "");
        String[] p = n.split(" · ");
        if (p.length < 3) return new String[]{name, ""};
        return new String[]{p[p.length - 1], String.join(" · ", java.util.Arrays.copyOfRange(p, 1, p.length - 1))};
    }

    void show() {
        if (act.isFinishing()) return;
        List<Track> inside = host.tracks();
        Ui.Sheet sh = new Ui.Sheet(act).header("Phụ đề", two ? "Đang so sánh: A chữ thường, B chữ vàng · bấm một bản để đổi bản B"
                : items.isEmpty() ? "Phim này chưa có file phụ đề nào" : items.size() + " file của phim này", null, 0);
        if (items.size() > 1) sh.add(R.drawable.ic_subtitles, two ? "Thôi so sánh, xem một bản" : "So sánh hai bản",
                two ? "Giữ lại bản A" : "Hiện hai phụ đề cùng lúc để chọn bản hay hơn", null, false, this::compare);
        if (two) sh.add(R.drawable.ic_refresh, "Đổi chỗ A và B", null, null, false, this::swap);
        sh.group();
        for (Item it : items) {
            String[] l = label(it.name);
            String mark = it == a ? (two ? "A" : "✓") : two && it == b ? "B" : null;
            sh.add(R.drawable.ic_cc, l[0], it.failed ? "Không đọc được" : l[1].isEmpty() ? null : l[1], mark, false, () -> tap(it));
        }
        sh.group();
        boolean any = a != null || host.aiWords();
        for (Track t : inside) {
            any |= t.on;
            sh.add(R.drawable.ic_subtitles, t.label, "Có sẵn trong phim", t.on && a == null ? "✓" : null, false, () -> {
                a = b = null;
                host.chosen();
                changed();
                host.useTrack(t);
            });
        }
        sh.add(R.drawable.ic_block, "Không hiện phụ đề", null, any ? null : "✓", false, () -> {
            a = b = null;
            host.chosen();
            changed();
            host.useTrack(null);
        });
        sh.group()
                .add(R.drawable.ic_folder, "Mở thư mục phụ đề", LocalSubs.inDownload(act) ? LocalSubs.SHOWN : "Trong bộ nhớ của app", null, false, this::browse)
                .add(R.drawable.ic_search, "Tìm trên SubtitleCat", "Tải về là hiện ngay trong danh sách này", null, false, host::searchWeb)
                .add(R.drawable.ic_settings, "Chỉnh phụ đề", "Kiểu chữ, cỡ, vị trí, sớm muộn", null, false, host::adjust);
        sh.show();
    }

    private void compare() {
        two = !two;
        if (two) {
            if (a == null) a = items.get(0);
            if (b == null || b == a) for (Item x : items) if (x != a) { b = x; break; }
            host.chosen();
        }
        changed();
        if (two) ui.post(this::show);     // which two: the list again, with A and B on it
    }

    private void tap(Item it) {
        if (!two) {
            a = it;
            it.failed = false;
        } else if (it == a) { swap(); return; }
        else { b = it; it.failed = false; }
        host.chosen();
        changed();
    }

    /** Every file in the folder, also other films': one tapped goes with this film. */
    private void browse() {
        App.bg(() -> LocalSubs.all(act), all -> {
            if (act.isFinishing()) return;
            int dp = Math.round(act.getResources().getDisplayMetrics().density);
            LinearLayout col = new LinearLayout(act);
            col.setOrientation(LinearLayout.VERTICAL);
            android.widget.EditText find = new android.widget.EditText(act);
            find.setSingleLine(true);
            find.setHint("Lọc theo tên (" + all.size() + " file)");
            LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
            fl.setMargins(dp * 20, dp * 8, dp * 20, 0);
            col.addView(find, fl);
            android.widget.ListView list = new android.widget.ListView(act);
            List<PikPakApi.PFile> now = new ArrayList<>(all);
            android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<>(act, android.R.layout.simple_list_item_1, new ArrayList<>());
            Runnable fill = () -> {
                String q = LocalSubs.words(find.getText().toString());
                now.clear();
                ad.setNotifyOnChange(false);
                ad.clear();
                for (PikPakApi.PFile f : all) if (LocalSubs.words(f.name).contains(q)) { now.add(f); ad.add(f.name); }
                ad.notifyDataSetChanged();
            };
            fill.run();
            list.setAdapter(ad);
            col.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
            find.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int i, int c, int n) { }
                @Override public void onTextChanged(CharSequence s, int i, int c, int n) { }
                @Override public void afterTextChanged(android.text.Editable s) { fill.run(); }
            });
            AlertDialog d = new AlertDialog.Builder(act).setTitle("Thư mục phụ đề").setView(col)
                    .setPositiveButton("File ở nơi khác…", (x, w) -> host.pickFile())
                    .setNegativeButton("Đóng", null).create();
            list.setOnItemClickListener((p, v, i, id) -> {
                d.dismiss();
                picked(now.get(i));
            });
            d.show();
        }, e -> Toasts.show(act, "Không mở được thư mục phụ đề: " + App.errorText(e)));
    }

    /** From the folder, SubtitleCat or elsewhere on the phone. */
    void picked(PikPakApi.PFile f) {
        host.chosen();
        add(f.webContentLink, f.name);
        LocalSubs.tie(act, f.name, act.getIntent().getStringExtra("movieKey"), act.getIntent().getStringExtra("name"));
        // a player opened again for this film (mini player, ExoPlayer instead of VLC) has it too
        ArrayList<String> urls = new ArrayList<>(), names = new ArrayList<>();
        Intent i = act.getIntent();
        ArrayList<String> u = i.getStringArrayListExtra("subUrls"), n = i.getStringArrayListExtra("subNames");
        urls.add(f.webContentLink);
        names.add(f.name);
        if (u != null) for (int k = 0; k < u.size(); k++) if (!f.webContentLink.equals(u.get(k))) {
            urls.add(u.get(k));
            names.add(n != null && k < n.size() ? n.get(k) : "Phụ đề " + (k + 1));
        }
        i.putStringArrayListExtra("subUrls", urls).putStringArrayListExtra("subNames", names);
        i.removeExtra("subsQuiet");
    }

    /** A file the phone's own picker gave: copied into the folder for this film. */
    void bring(Uri u, String movieKey, String title) {
        if (u == null) return;
        App.bg(() -> {
            String name = null;
            try (android.database.Cursor c = act.getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) name = c.getString(0);
            }
            if (!readable(name)) throw new Exception("chỉ nhận file .srt, .ass, .ssa, .vtt");
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = act.getContentResolver().openInputStream(u)) {
                byte[] buf = new byte[16384];
                for (int n; in != null && (n = in.read(buf)) > 0; ) {
                    o.write(buf, 0, n);
                    if (o.size() > 8 << 20) throw new Exception("file quá lớn, không phải phụ đề");
                }
            }
            return LocalSubs.save(act, movieKey, title, name, o.toByteArray());
        }, f -> { if (!act.isFinishing()) picked(f); }, e -> { if (!act.isFinishing()) Toasts.show(act, "Không dùng được file này: " + App.errorText(e)); });
    }

    /** "Track 2 - [Vietnamese]", "vie", "English (SDH)" → "Tiếng Việt"…; the player's own words when no language is in them. */
    static String trackLabel(String name, String lang, int number) {
        String iso = AutoSub.iso2(lang == null || lang.isEmpty() ? name : lang);
        String l = "";
        if (iso != null && !iso.isEmpty()) {
            l = iso.equals("vi") ? "tiếng Việt" : AutoSub.langName(iso);
            l = l.isEmpty() ? "" : l.substring(0, 1).toUpperCase(new Locale("vi")) + l.substring(1);
        }
        String own = name == null ? "" : name.replaceAll("(?i)^track \\d+( - )?", "").replaceAll("^\\[([^\\]]*)\\]$", "$1").trim();
        if (l.isEmpty()) return own.isEmpty() ? "Phụ đề số " + number : own;
        return own.isEmpty() || LocalSubs.words(own).equals(LocalSubs.words(lang)) || AutoSub.iso2(own).equals(iso) && !own.contains(" ") ? l : l + " · " + own;
    }
}
