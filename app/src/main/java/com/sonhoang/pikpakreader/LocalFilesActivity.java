package com.sonhoang.pikpakreader;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * "Thư mục trên máy": walk the phone's storage inside the app; videos and music play in the app's player.
 * With "Quản lý tất cả file" allowed it opens the whole storage like a file manager. Where the phone will not
 * allow that, folders picked once in the phone's folder picker are listed instead and walked the same way.
 */
public class LocalFilesActivity extends BaseActivity {

    private RecyclerView list;
    private TextView pathText;
    private View emptyHolder;
    private FrameLayout frame;
    private ProgressBar progress;
    private final List<DlFolder.F> rows = new ArrayList<>();

    /** Where we are: the whole storage (a File), a picked folder (tree + document ids), or the start list. */
    private File dir;
    private Uri tree;
    private final Deque<String[]> docs = new ArrayDeque<>();   // {documentId, name}
    private boolean askedSettings;
    /** Opened on one folder of the app's own (extra "dir", e.g. the models folder): stay inside it. */
    private File fixedRoot;
    /** "Hiện file ẩn": names that start with a dot. Read by the listing code on a worker thread. */
    private static volatile boolean showHidden;

    private final ActivityResultLauncher<Uri> pickTree = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri == null) return;
                try {
                    getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) { }
                Set<String> t = new LinkedHashSet<>(trees(this));
                t.add(uri.toString());
                sp(this).edit().putStringSet("trees", t).apply();
                openTree(uri);
            });

    private final ActivityResultLauncher<String> askRead = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), ok -> {
                if (ok) openDir(Environment.getExternalStorageDirectory());
                else { Ui.snack(this, "Máy chưa cho xem file, anh chọn thư mục thay thế"); showHome(); }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        showHidden = sp(this).getBoolean("hidden", false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        setSupportActionBar(bar);
        setTitle("Thư mục trên máy");
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        pathText = Ui.text(this, "", 13, getColor(R.color.text2));
        pathText.setSingleLine(true);
        pathText.setEllipsize(android.text.TextUtils.TruncateAt.START);
        pathText.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));
        root.addView(pathText, new LinearLayout.LayoutParams(-1, -2));

        frame = new FrameLayout(this);
        list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(new Adapter());
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(this, 24));
        frame.addView(list, new FrameLayout.LayoutParams(-1, -1));
        progress = new ProgressBar(this);
        progress.setVisibility(View.GONE);
        frame.addView(progress, new FrameLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36), Gravity.CENTER));
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        BackToTop.attach(list);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { if (!up()) finish(); }
        });

        String fixed = getIntent().getStringExtra("dir");
        if (fixed != null && new File(fixed).isDirectory()) {
            fixedRoot = new File(fixed);
            String t = getIntent().getStringExtra("title");
            if (t != null) setTitle(t);
            openDir(fixedRoot);
        } else if (allFiles(this)) {
            String last = sp(this).getString("last", "");
            File f = last.isEmpty() ? null : new File(last);
            openDir(f != null && f.isDirectory() ? f : Environment.getExternalStorageDirectory());
        } else {
            showHome();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // back from the phone's settings page
        if (askedSettings && fixedRoot == null) {
            askedSettings = false;
            if (allFiles(this)) openDir(Environment.getExternalStorageDirectory());
            else Ui.snack(this, "Máy chưa bật quyền. Anh bấm \"Thêm thư mục\" để chọn thư mục thay thế.");
        }
        if (list.getAdapter() != null) list.getAdapter().notifyDataSetChanged();   // watched progress
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 30, 0, "Thêm tuỳ chọn").setIcon(R.drawable.ic_more_vert).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    private void moreMenu() {
        PopMenu m = new PopMenu(this);
        m.item(showHidden ? R.drawable.ic_visibility : R.drawable.ic_visibility_off, 0, "Hiện file ẩn",
                "Tên bắt đầu bằng dấu chấm", showHidden, false, () -> {
                    showHidden = !showHidden;
                    sp(this).edit().putBoolean("hidden", showHidden).apply();
                    Ui.snack(this, showHidden ? "Đang hiện file ẩn" : "Đã ẩn file ẩn");
                    if (dir != null) openDir(dir);
                    else if (tree != null) openDoc();
                });
        if (dir != null) m.item(R.drawable.ic_link, 0, "Chép đường dẫn", dir.getAbsolutePath(), false, false, () -> {
            ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(
                    android.content.ClipData.newPlainText("path", dir.getAbsolutePath()));
            Ui.snack(this, "Đã chép đường dẫn");
        });
        View anchor = findViewById(30);
        if (anchor == null) anchor = getWindow().getDecorView();
        m.show(anchor, false, true);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == 30) { moreMenu(); return true; }
        if (item.getItemId() == android.R.id.home) { getOnBackPressedDispatcher().onBackPressed(); return true; }
        return super.onOptionsItemSelected(item);
    }

    // ---- permission ----------------------------------------------------------------------------

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("local_files", MODE_PRIVATE); }

    private static Set<String> trees(Context c) { return sp(c).getStringSet("trees", Collections.emptySet()); }

    /** The whole storage can be read: "Quản lý tất cả file" (Android 11+), or the read permission before that. */
    static boolean allFiles(Context c) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** The phone's page for "Quản lý tất cả file", from any screen. */
    static void openAllFiles(android.app.Activity a) {
        if (Build.VERSION.SDK_INT < 30) { a.requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 1); return; }
        for (Intent i : new Intent[]{
                new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + a.getPackageName())),
                new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)}) {
            try { a.startActivity(i); return; } catch (Exception ignored) { }
        }
        Ui.snack(a, "Máy không cho bật quyền này");
    }

    private void askAllFiles() {
        if (Build.VERSION.SDK_INT < 30) { askRead.launch(Manifest.permission.READ_EXTERNAL_STORAGE); return; }
        Intent[] tries = {
                new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())),
                new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)};
        for (Intent i : tries) {
            try {
                startActivity(i);
                askedSettings = true;
                return;
            } catch (Exception ignored) { }
        }
        // this phone has no page for that permission: use the folder picker instead
        Ui.snack(this, "Máy không cho bật quyền này, anh chọn thư mục thay thế");
        pickTree.launch(null);
    }

    // ---- where we are ----------------------------------------------------------------------------

    /** The start list when the whole storage can't be read: the permission, picked folders, "add a folder". */
    private void showHome() {
        asked++;
        progress.setVisibility(View.GONE);
        dir = null;
        tree = null;
        docs.clear();
        pathText.setText("Thư mục đã chọn");
        rows.clear();
        DlFolder.F perm = new DlFolder.F();
        perm.name = "Cho phép xem mọi file trên máy";
        perm.mime = "action/all";
        rows.add(perm);
        DlFolder.F add = new DlFolder.F();
        add.name = "Thêm thư mục…";
        add.mime = "action/add";
        rows.add(add);
        for (String t : trees(this)) {
            DlFolder.F f = new DlFolder.F();
            f.uri = Uri.parse(t);
            f.dir = true;
            f.name = treeName(f.uri);
            f.mime = "action/tree";
            rows.add(f);
        }
        show(null);
    }

    private static String treeName(Uri t) {
        try {
            String id = DocumentsContract.getTreeDocumentId(t);
            int c = id.lastIndexOf(':');
            String p = c >= 0 ? id.substring(c + 1) : id;
            if (p.isEmpty()) return "Bộ nhớ máy";
            int s = p.lastIndexOf('/');
            return s >= 0 ? p.substring(s + 1) : p;
        } catch (Exception e) {
            return t.getLastPathSegment();
        }
    }

    private void openDir(File d) {
        dir = d;
        tree = null;
        docs.clear();
        String rootPath = Environment.getExternalStorageDirectory().getAbsolutePath();
        String p = d.getAbsolutePath();
        pathText.setText(p.startsWith(rootPath) ? "Bộ nhớ máy" + p.substring(rootPath.length()) : p);
        if (fixedRoot == null) sp(this).edit().putString("last", p).apply();
        load(() -> listDir(d));
    }

    private void openTree(Uri t) {
        dir = null;
        tree = t;
        docs.clear();
        docs.push(new String[]{DocumentsContract.getTreeDocumentId(t), treeName(t)});
        openDoc();
    }

    private void openDoc() {
        StringBuilder p = new StringBuilder();
        List<String[]> path = new ArrayList<>(docs);
        Collections.reverse(path);
        for (String[] d : path) p.append(p.length() == 0 ? "" : "/").append(d[1]);
        pathText.setText(p);
        final Uri t = tree;
        final String id = docs.peek()[0];
        load(() -> listDoc(t, id));
    }

    /** One level up. False at the top. */
    private boolean up() {
        if (dir != null) {
            File root = fixedRoot != null ? fixedRoot : Environment.getExternalStorageDirectory();
            File parent = dir.getParentFile();
            if (dir.equals(root) || parent == null || !parent.canRead()) return false;
            openDir(parent);
            return true;
        }
        if (tree != null) {
            if (docs.size() > 1) { docs.pop(); openDoc(); return true; }
            showHome();
            return true;
        }
        return false;
    }

    /** Counts the folders asked for: a slow one that answers after another was opened is not shown. */
    private int asked;

    private void load(App.Task<List<DlFolder.F>> task) {
        int mine = ++asked;
        progress.setVisibility(View.VISIBLE);
        App.bg(task, fs -> {
            if (isFinishing() || mine != asked) return;
            progress.setVisibility(View.GONE);
            rows.clear();
            rows.addAll(fs);
            show(fs.isEmpty() ? "Thư mục trống" : null);
            list.scrollToPosition(0);
        }, e -> {
            if (isFinishing() || mine != asked) return;
            progress.setVisibility(View.GONE);
            rows.clear();
            show("Không đọc được thư mục này");
        });
    }

    private void show(String empty) {
        list.getAdapter().notifyDataSetChanged();
        if (emptyHolder != null) { frame.removeView(emptyHolder); emptyHolder = null; }
        if (empty != null) {
            emptyHolder = Ui.emptyView(this, R.drawable.ic_folder, empty, null, null, null);
            frame.addView(emptyHolder, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        }
    }

    // ---- reading folders ---------------------------------------------------------------------------

    private static List<DlFolder.F> listDir(File d) {
        List<DlFolder.F> out = new ArrayList<>();
        File[] kids = d.listFiles();
        if (kids == null) throw new IllegalStateException("unreadable");
        for (File k : kids) {
            if (!showHidden && k.getName().startsWith(".")) continue;
            DlFolder.F f = new DlFolder.F();
            f.name = k.getName();
            f.dir = k.isDirectory();
            f.uri = Uri.fromFile(k);
            f.modified = k.lastModified();
            if (!f.dir) {
                f.size = k.length();
                f.mime = mimeOf(f.name);
                if (f.playable()) f.path = k.getPath();
            }
            out.add(f);
        }
        sort(out);
        return out;
    }

    private List<DlFolder.F> listDoc(Uri t, String parentId) {
        List<DlFolder.F> out = new ArrayList<>();
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(t, parentId);
        String[] cols = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED};
        try (Cursor c = getContentResolver().query(kids, cols, null, null, null)) {
            if (c == null) throw new IllegalStateException("unreadable");
            while (c.moveToNext()) {
                String name = c.getString(1);
                if (name == null || (!showHidden && name.startsWith("."))) continue;
                DlFolder.F f = new DlFolder.F();
                f.docId = c.getString(0);
                f.name = name;
                String mime = c.getString(2);
                f.dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                f.mime = f.dir ? "" : (mime == null || mime.isEmpty() || mime.equals("application/octet-stream") ? mimeOf(name) : mime);
                f.size = c.isNull(3) ? 0 : c.getLong(3);
                f.modified = c.isNull(4) ? 0 : c.getLong(4);
                f.uri = DocumentsContract.buildDocumentUriUsingTree(t, f.docId);
                if (f.playable()) DlFolder.locate(this, f, DlFolder.realFile(this, f.uri));
                out.add(f);
            }
        }
        sort(out);
        return out;
    }

    /** Folders first, then by name with numbers in number order (Tập 2 before Tập 10). */
    private static void sort(List<DlFolder.F> out) {
        out.sort((a, b) -> {
            if (a.dir != b.dir) return a.dir ? -1 : 1;
            return natural(a.name, b.name);
        });
    }

    static int natural(String a, String b) {
        String x = a.toLowerCase(Locale.ROOT), y = b.toLowerCase(Locale.ROOT);
        int i = 0, j = 0;
        while (i < x.length() && j < y.length()) {
            char c = x.charAt(i), d = y.charAt(j);
            if (Character.isDigit(c) && Character.isDigit(d)) {
                int si = i, sj = j;
                while (i < x.length() && Character.isDigit(x.charAt(i))) i++;
                while (j < y.length() && Character.isDigit(y.charAt(j))) j++;
                String n1 = x.substring(si, i).replaceFirst("^0+(?=.)", ""), n2 = y.substring(sj, j).replaceFirst("^0+(?=.)", "");
                if (n1.length() != n2.length()) return n1.length() - n2.length();
                int k = n1.compareTo(n2);
                if (k != 0) return k;
            } else {
                if (c != d) return c - d;
                i++;
                j++;
            }
        }
        return (x.length() - i) - (y.length() - j);
    }

    static String mimeOf(String name) {
        int d = name.lastIndexOf('.');
        String ext = d < 0 ? "" : name.substring(d + 1).toLowerCase(Locale.ROOT);
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (m != null) return m;
        switch (ext) {
            case "mkv": return "video/x-matroska";
            case "ts": return "video/mp2t";
            case "flac": return "audio/flac";
            case "opus": return "audio/opus";
            case "m4a": return "audio/mp4";
            default: return Tg.guessMime(name);
        }
    }

    // ---- taps ---------------------------------------------------------------------------------

    private void tap(DlFolder.F f) {
        switch (f.mime) {
            case "action/all": askAllFiles(); return;
            case "action/add": pickTree.launch(null); return;
            case "action/tree": openTree(f.uri); return;
            default: break;
        }
        if (f.dir) {
            if (tree != null) { docs.push(new String[]{f.docId, f.name}); openDoc(); }
            else openDir(new File(f.uri.getPath()));
            return;
        }
        if (subtitle(f)) { subSheet(f); return; }
        DlFolder.open(this, f, new ArrayList<>(rows));
    }

    /** A subtitle in the app's own subtitle folder: no other app is needed to read, rename or delete it. */
    private boolean subtitle(DlFolder.F f) {
        return fixedRoot != null && !f.dir && SubDeck.readable(f.name) && "file".equals(f.uri.getScheme())
                && fixedRoot.equals(LocalSubs.dir(this));
    }

    private void subSheet(DlFolder.F f) {
        File file = new File(f.uri.getPath());
        Ui.Sheet s = new Ui.Sheet(this).header(SubDeck.label(f.name)[0], f.name, null, 0)
                .add(R.drawable.ic_subtitles, "Xem chữ", "Đọc thử trong app", null, false, () -> readSub(f));
        SubTranslate.row(this, s, file);
        s
                .add(R.drawable.ic_edit, "Đổi tên", "Có mã phim trong tên thì phim đó tự lấy", null, false, () -> renameSub(file))
                .add(R.drawable.ic_share, "Gửi", null, null, false, () -> DlFolder.share(this, f))
                .add(R.drawable.ic_link, "Mở bằng app khác", null, null, false, () -> DlFolder.openWith(this, f))
                .group()
                .add(R.drawable.ic_delete, "Xoá", null, null, true, () -> new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setMessage("Xoá phụ đề này?\n" + f.name)
                        .setPositiveButton("Xoá", (d, w) -> { LocalSubs.delete(this, file); openDir(dir); })
                        .setNegativeButton("Huỷ", null).show())
                .show();
    }

    /** A file was added to the subtitle folder while it is on the screen. */
    void subsChanged() {
        if (fixedRoot != null && dir != null && dir.equals(LocalSubs.dir(this))) openDir(dir);
    }

    private void readSub(DlFolder.F f) {
        App.bg(() -> {
            List<SubFile.Cue> cues = SubFile.load(this, new SubFile.Source("f:" + f.name, f.name, "", f.uri.toString(), -1), null);
            List<String> out = new ArrayList<>();
            for (SubFile.Cue c : cues) out.add(MovieActivity.time(c.start) + "   " + c.text);
            return out;
        }, lines -> {
            if (isFinishing()) return;
            if (lines.isEmpty()) { Ui.snack(this, "File này không có câu nào đọc được"); return; }
            android.widget.ListView lv = new android.widget.ListView(this);
            lv.setFastScrollEnabled(true);
            lv.setAdapter(new android.widget.ArrayAdapter<>(this, android.R.layout.simple_list_item_1, lines));
            new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(SubDeck.label(f.name)[0] + " · " + lines.size() + " câu")
                    .setView(lv).setPositiveButton("Đóng", null).show();
        }, e -> Ui.snack(this, "Không đọc được: " + App.errorText(e)));
    }

    private void renameSub(File file) {
        android.widget.EditText ed = new android.widget.EditText(this);
        String n = file.getName();
        ed.setText(n.substring(0, n.lastIndexOf('.')));
        FrameLayout pad = new FrameLayout(this);
        pad.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        pad.addView(ed);
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Đổi tên phụ đề").setView(pad)
                .setPositiveButton("Lưu", (d, w) -> {
                    if (ed.getText().toString().trim().isEmpty()) return;
                    if (LocalSubs.rename(this, file, ed.getText().toString()) == null) Ui.snack(this, "Không đổi được, có thể đã có file trùng tên");
                    openDir(dir);
                })
                .setNegativeButton("Huỷ", null).show();
    }

    private void hold(DlFolder.F f) {
        if (subtitle(f)) { subSheet(f); return; }
        if ("action/tree".equals(f.mime)) {
            new Ui.Sheet(this).title(f.name)
                    .add(R.drawable.ic_delete, "Bỏ khỏi danh sách", () -> {
                        Set<String> t = new LinkedHashSet<>(trees(this));
                        t.remove(f.uri.toString());
                        sp(this).edit().putStringSet("trees", t).apply();
                        try {
                            getContentResolver().releasePersistableUriPermission(f.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (Exception ignored) { }
                        showHome();
                    }).show();
            return;
        }
        if (f.dir || f.mime.startsWith("action/")) return;
        Ui.Sheet s = new Ui.Sheet(this).title(f.name);
        if (f.playable()) {
            s.add(R.drawable.ic_play_fill, "Phát trong app", () -> DlFolder.open(this, f, new ArrayList<>(rows)));
            s.add(R.drawable.ic_play_circle, "Phát bằng…", () -> DlFolder.choose(this, f, new ArrayList<>(rows)));
            WholeSub.row(this, s, f.key(), f.url(), null, Library.stripExt(f.name), "local:" + f.uri);
        }
        s.add(R.drawable.ic_link, "Mở bằng app khác", () -> DlFolder.openWith(this, f));
        s.add(R.drawable.ic_share, "Gửi", () -> DlFolder.share(this, f));
        s.show();
    }

    // ---- rows ---------------------------------------------------------------------------------

    private class Adapter extends RecyclerView.Adapter<VH> {
        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int type) { return new VH(LocalFilesActivity.this); }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            DlFolder.F f = rows.get(pos);
            h.title.setText(f.name);
            int icon;
            String sub;
            if ("action/all".equals(f.mime)) {
                icon = R.drawable.ic_key;
                sub = "Xem cả bộ nhớ máy như app quản lý file";
            } else if ("action/add".equals(f.mime)) {
                icon = R.drawable.ic_add;
                sub = "Chọn qua hộp chọn thư mục của máy";
            } else if (f.dir) {
                icon = R.drawable.ic_folder;
                sub = "action/tree".equals(f.mime) ? "Giữ để bỏ khỏi danh sách"
                        : f.modified > 0 ? android.text.format.DateFormat.format("dd/MM/yyyy", f.modified).toString() : "";
            } else {
                icon = f.video() ? R.drawable.ic_play_circle : f.audio() ? R.drawable.ic_audio : R.drawable.ic_paperclip;
                sub = App.humanSize(f.size) + (f.modified > 0 ? " · " + android.text.format.DateFormat
                        .format("dd/MM/yyyy HH:mm", f.modified) : "");
                float p = f.playable() ? Prefs.progress(LocalFilesActivity.this, f.key()) : 0;
                if (p > 0.02f) sub += " · đã xem " + Math.round(p * 100) + "%";
            }
            h.sub.setText(sub);
            h.sub.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
            h.icon.setImageResource(icon);
            h.icon.setVisibility(View.VISIBLE);
            h.thumb.setImageDrawable(null);
            if (f.video()) DlFolder.thumb(h.thumb, f);
            else h.thumb.setTag(null);
            h.itemView.setOnClickListener(v -> tap(f));
            h.itemView.setOnLongClickListener(v -> { hold(f); return true; });
        }

        @Override public int getItemCount() { return rows.size(); }
    }

    private static class VH extends RecyclerView.ViewHolder {
        final ImageView icon, thumb;
        final TextView title, sub;

        VH(LocalFilesActivity a) {
            super(new LinearLayout(a));
            LinearLayout row = (LinearLayout) itemView;
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
            android.util.TypedValue tv = new android.util.TypedValue();
            a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);
            FrameLayout box = new FrameLayout(a);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(a.getColor(R.color.surface));
            bg.setCornerRadius(Ui.dp(a, 10));
            box.setBackground(bg);
            box.setClipToOutline(true);
            icon = new ImageView(a);
            icon.setImageTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.accent)));
            box.addView(icon, new FrameLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24), Gravity.CENTER));
            thumb = new ImageView(a);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            box.addView(thumb, new FrameLayout.LayoutParams(-1, -1));
            row.addView(box, new LinearLayout.LayoutParams(Ui.dp(a, 64), Ui.dp(a, 44)));
            LinearLayout texts = new LinearLayout(a);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(a, 12), 0, 0, 0);
            title = Ui.text(a, "", 15, a.getColor(R.color.text));
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            sub = Ui.text(a, "", 12, a.getColor(R.color.text2));
            sub.setSingleLine(true);
            texts.addView(title);
            texts.addView(sub);
            row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }
}
