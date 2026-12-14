package com.sonhoang.pikpakreader;

import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Browser for the user's drive, someone's share link (extra "share") or the saved list (extra "saved").
 */
public class MainActivity extends BaseActivity implements BrowseAdapter.Listener {

    /** Breadcrumb: ids and names; index 0 is the root (""). */
    private final ArrayList<String> ids = new ArrayList<>();
    private final ArrayList<String> names = new ArrayList<>();

    private BrowseAdapter adapter;
    private GridLayoutManager layout;
    private SwipeRefreshLayout swipe;
    private TextView message;
    private RecyclerView list;
    private LinearLayout crumbs;
    private boolean savedMode, linksMode;
    private int loadSeq = 0;
    private List<JSONObject> savedRaw = new ArrayList<>();
    /** Last listing of the current folder, to redraw shelves without a network call. */
    private List<PikPakApi.PFile> lastFiles;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!api().isLoggedIn()) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        savedMode = getIntent().getBooleanExtra("saved", false);
        linksMode = getIntent().getBooleanExtra("links", false);
        share = (PikPakApi.Share) getIntent().getSerializableExtra("share");
        if (share == null) share = shareFromIntent(getIntent());
        if (share == null && (Intent.ACTION_VIEW.equals(getIntent().getAction())
                || Intent.ACTION_SEND.equals(getIntent().getAction()))) {
            toast("Không thấy link PikPak trong nội dung được chia sẻ");
        }

        setContentView(R.layout.activity_main);
        swipe = findViewById(R.id.swipe);
        message = findViewById(R.id.message);
        list = findViewById(R.id.list);
        crumbs = findViewById(R.id.crumbs);
        swipe.setColorSchemeColors(getColor(R.color.accent));
        swipe.setProgressBackgroundColorSchemeColor(getColor(R.color.surface2));

        adapter = new BrowseAdapter(this, this);
        adapter.setGrid(Prefs.gridMode(this));
        int cols = Math.max(2, (int) (getResources().getConfiguration().screenWidthDp / 150));
        layout = new GridLayoutManager(this, cols);
        layout.setSpanSizeLookup(adapter.spans(cols));
        list.setLayoutManager(layout);
        list.setAdapter(adapter);
        swipe.setOnRefreshListener(this::load);

        if (savedInstanceState != null && savedInstanceState.getStringArrayList("ids") != null) {
            ids.addAll(savedInstanceState.getStringArrayList("ids"));
            names.addAll(savedInstanceState.getStringArrayList("names"));
            if (savedInstanceState.getSerializable("share") != null) {
                share = (PikPakApi.Share) savedInstanceState.getSerializable("share");
            }
        } else {
            ids.add("");
            names.add(savedMode ? "Danh sách của tôi" : linksMode ? "Link chia sẻ đã lưu"
                    : share == null ? "PikPak" : "Link chia sẻ");
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (ids.size() > 1) {
                    ids.remove(ids.size() - 1);
                    names.remove(names.size() - 1);
                    load();
                } else {
                    finish();
                }
            }
        });
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adapter != null) {
            if ((savedMode && savedRaw.size() != Prefs.savedList(this).size()) || linksMode) load();
            else if (lastFiles != null && share == null && ids.size() == 1) render(lastFiles, false);
            else adapter.refreshMarks();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putStringArrayList("ids", ids);
        out.putStringArrayList("names", names);
        if (share != null) out.putSerializable("share", share);
    }

    // ------------------------------------------------------------------ menu

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, 4, 0, "Mở link chia sẻ…");
        if (!savedMode) menu.add(0, 5, 1, "Danh sách của tôi");
        if (!linksMode) menu.add(0, 8, 1, "Link chia sẻ đã lưu");
        menu.add(0, 6, 2, Prefs.gridMode(this) ? "Xem dạng danh sách" : "Xem dạng lưới ảnh bìa");
        int temps = Prefs.tempCopies(this).size();
        if (temps > 0) menu.add(0, 9, 3, "Bản lưu tạm (" + temps + ")");
        menu.add(0, 7, 3, "Cài đặt");
        menu.add(0, 1, 4, "Làm mới");
        if (!savedMode) menu.add(0, 2, 5, "Về thư mục gốc");
        menu.add(0, 3, 6, "Đăng xuất");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case 1: load(); return true;
            case 2:
                while (ids.size() > 1) { ids.remove(ids.size() - 1); names.remove(names.size() - 1); }
                load();
                return true;
            case 3:
                new AlertDialog.Builder(this)
                        .setMessage("Đăng xuất khỏi " + api().username() + "?")
                        .setPositiveButton("Đăng xuất", (d, w) -> {
                            api().logout();
                            startActivity(new Intent(this, LoginActivity.class));
                            finish();
                        })
                        .setNegativeButton("Huỷ", null)
                        .show();
                return true;
            case 4: openShareDialog(); return true;
            case 5: startActivity(new Intent(this, MainActivity.class).putExtra("saved", true)); return true;
            case 8: startActivity(new Intent(this, MainActivity.class).putExtra("links", true)); return true;
            case 6:
                Prefs.setGridMode(this, !Prefs.gridMode(this));
                adapter.setGrid(Prefs.gridMode(this));
                invalidateOptionsMenu();
                return true;
            case 7: SettingsDialog.show(this, () -> adapter.refreshMarks()); return true;
            case 9: tempCopiesDialog(); return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // ------------------------------------------------------------------ listing

    private void load() {
        final String folder = ids.get(ids.size() - 1);
        final int seq = ++loadSeq;
        setTitle(names.get(names.size() - 1));
        renderCrumbs();
        message.setVisibility(View.GONE);

        if (savedMode) {
            savedRaw = Prefs.savedList(this);
            List<Library.Entry> entries = new ArrayList<>();
            for (JSONObject o : savedRaw) {
                Library.Entry e = Library.fromSaved(o);
                if (e != null) entries.add(e);
            }
            swipe.setRefreshing(false);
            adapter.submit(entries, false);
            if (entries.isEmpty()) showMessage("Chưa lưu phim nào.\nVào trang phim và bấm \"Danh sách\" để lưu.");
            return;
        }

        if (linksMode) {
            List<Library.Entry> entries = new ArrayList<>();
            for (JSONObject o : Prefs.shareLinks(this)) {
                Library.Entry e = new Library.Entry();
                e.type = Library.LINK;
                e.shareId = o.optString("id");
                e.sharePass = o.optString("pass");
                e.linkTitle = o.optString("title");
                entries.add(e);
            }
            swipe.setRefreshing(false);
            adapter.submit(entries, false);
            if (entries.isEmpty()) showMessage("Chưa có link nào.\nMenu ⋮ → \"Mở link chia sẻ…\" để thêm (dán được nhiều link một lúc).");
            return;
        }

        swipe.setRefreshing(true);
        final PikPakApi.Share sh = share;
        final boolean root = ids.size() == 1;
        App.bg(() -> sh == null ? api().list(folder) : api().shareList(sh, folder), files -> {
            if (seq != loadSeq) return;
            swipe.setRefreshing(false);
            lastFiles = files;
            if (sh != null && root) {
                // remember this link; name it after its single top folder when there is one
                String t = files.size() == 1 ? files.get(0).name : null;
                if (Prefs.addShareLink(this, sh.id, sh.passCode, t)) toast("Đã lưu link vào \"Link chia sẻ đã lưu\"");
                if (t != null) setTitle(t);
            }
            render(files, true);
        }, e -> {
            if (seq != loadSeq) return;
            swipe.setRefreshing(false);
            handleError(e, this::load);
        });
    }

    /** Draw a folder listing; the root of the user's own drive also gets shortcuts and shelves. */
    private void render(List<PikPakApi.PFile> files, boolean scrollTop) {
        List<Library.Entry> entries = Library.build(files);
        List<Object> top = new ArrayList<>();
        if (share == null && ids.size() == 1) {
            BrowseAdapter.Chips chips = new BrowseAdapter.Chips();
            int links = Prefs.shareLinks(this).size(), saved = Prefs.savedList(this).size(),
                    temps = Prefs.tempCopies(this).size();
            chips.add("＋  Mở link", this::openShareDialog);
            chips.add("🔗  Link đã lưu · " + links,
                    () -> startActivity(new Intent(this, MainActivity.class).putExtra("links", true)));
            chips.add("🔖  Danh sách · " + saved,
                    () -> startActivity(new Intent(this, MainActivity.class).putExtra("saved", true)));
            if (temps > 0) chips.add("🗂  Bản lưu tạm · " + temps, this::tempCopiesDialog);
            chips.add("🌐  Duyệt web", () -> startActivity(new Intent(this, BrowserActivity.class)));
            top.add(chips);

            List<JSONObject> bms = Prefs.bookmarks(this);
            if (!bms.isEmpty()) {
                top.add("Trang web");
                BrowseAdapter.Chips sites = new BrowseAdapter.Chips();
                for (JSONObject b : bms) {
                    String t = b.optString("title");
                    if (t.length() > 28) t = t.substring(0, 27) + "…";
                    final String u = b.optString("url");
                    sites.add("🌐  " + t, () -> startActivity(new Intent(this, BrowserActivity.class).putExtra("url", u)));
                }
                top.add(sites);
            }

            List<Library.Entry> cont = new ArrayList<>();
            for (JSONObject o : Prefs.recent(this)) {
                Library.Entry e = Library.fromSaved(o);
                if (e == null || Prefs.isWatched(this, e.key)) continue;
                cont.add(e);
                if (cont.size() >= 15) break;
            }
            if (!cont.isEmpty()) top.add(new BrowseAdapter.Shelf("Tiếp tục xem", cont));

            List<Library.Entry> mine = new ArrayList<>();
            for (JSONObject o : Prefs.savedList(this)) {
                Library.Entry e = Library.fromSaved(o);
                if (e != null) mine.add(e);
                if (mine.size() >= 15) break;
            }
            if (!mine.isEmpty()) top.add(new BrowseAdapter.Shelf("Danh sách của tôi", mine));
        }
        adapter.submit(top, entries, true);
        if (scrollTop) list.scrollToPosition(0);
        if (files.isEmpty() && top.isEmpty()) showMessage("Thư mục trống");
    }

    private void renderCrumbs() {
        crumbs.removeAllViews();
        if (names.size() <= 1) {
            findViewById(R.id.crumbScroll).setVisibility(View.GONE);
            return;
        }
        findViewById(R.id.crumbScroll).setVisibility(View.VISIBLE);
        for (int i = 0; i < names.size(); i++) {
            final int level = i;
            TextView t = new TextView(this);
            t.setText(names.get(i));
            t.setTextSize(13);
            t.setSingleLine(true);
            t.setMaxWidth(dp(180));
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setPadding(dp(10), dp(5), dp(10), dp(5));
            boolean last = i == names.size() - 1;
            t.setTextColor(getColor(last ? R.color.text : R.color.text2));
            t.setBackgroundResource(R.drawable.bg_chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginEnd(dp(6));
            if (!last) t.setOnClickListener(v -> {
                while (ids.size() > level + 1) { ids.remove(ids.size() - 1); names.remove(names.size() - 1); }
                load();
            });
            crumbs.addView(t, lp);
        }
        crumbs.post(() -> ((View) crumbs.getParent()).scrollTo(crumbs.getWidth(), 0));
    }

    @Override
    protected void showError(String msg) {
        if (adapter.getItemCount() == 0) showMessage(msg + "\n\nKéo xuống để thử lại.");
        else toast(msg);
    }

    @Override
    protected void onBusy(boolean busy) {
        if (swipe != null) swipe.setRefreshing(busy);
    }

    private void showMessage(String s) {
        message.setText(s);
        message.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------------ clicks

    @Override
    public void onEntry(Library.Entry e) {
        if (e.type == Library.LINKS) {
            startActivity(new Intent(this, MainActivity.class).putExtra("links", true));
            return;
        }
        if (e.type == Library.LINK) {
            startActivity(new Intent(this, MainActivity.class)
                    .putExtra("share", new PikPakApi.Share(e.shareId, e.sharePass)));
            return;
        }
        if (e.type == Library.FOLDER) {
            ids.add(e.file.id);
            names.add(e.file.name);
            load();
        } else if (e.type == Library.MOVIE) {
            openMovie(e);
        } else {
            PikPakApi.PFile f = e.file;
            if (f.isImage()) openImage(f);
            else if (f.isAudio()) PlayerLauncher.play(this, e, f, null, null);
            else if ((f.isText() || f.isSubtitle()) && f.size < 5L * 1024 * 1024) {
                resolve(f, file -> startActivity(new Intent(this, TextActivity.class)
                        .putExtra("url", file.originalLink()).putExtra("name", file.name)));
            } else fileMenu(f);
        }
    }

    @Override
    public void onEntryLong(Library.Entry e) {
        if (e.type == Library.FOLDER || e.type == Library.LINKS) return;
        if (e.type == Library.LINK) { linkMenu(e); return; }
        if (e.type == Library.FILE) { fileMenu(e.file); return; }
        String[] labels = {"▶  Phát ngay", "▶  Phát bằng trình phát khác…",
                Prefs.isWatched(this, e.key) ? "○  Bỏ đánh dấu đã xem" : "✓  Đánh dấu đã xem",
                "ⓘ  Xem chi tiết"};
        new AlertDialog.Builder(this)
                .setTitle(e.name())
                .setItems(labels, (d, w) -> {
                    switch (w) {
                        case 0: PlayerLauncher.play(this, e, e.videos.get(0), null, null); break;
                        case 1: PlayerLauncher.choosePlayer(this, p ->
                                PlayerLauncher.play(this, e, e.videos.get(0), p, null)); break;
                        case 2:
                            Prefs.setWatched(this, e.key, !Prefs.isWatched(this, e.key));
                            adapter.refreshMarks();
                            break;
                        default: openMovie(e);
                    }
                })
                .show();
    }

    private void openMovie(Library.Entry e) {
        PikPakApi.Share sh = share;
        if (e.shareId != null && !e.shareId.isEmpty()) sh = new PikPakApi.Share(e.shareId, e.sharePass);
        else if (savedMode || (share == null && ids.size() == 1)) sh = null;   // own drive
        startActivity(new Intent(this, MovieActivity.class)
                .putExtra("entry", e)
                .putExtra("share", sh));
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        menu.clear();
        return onCreateOptionsMenu(menu);
    }

    /** Copies made by "Lưu rồi phát" that were kept: delete them all at once. */
    private void tempCopiesDialog() {
        List<JSONObject> list = Prefs.tempCopies(this);
        if (list.isEmpty()) { toast("Không còn bản lưu tạm nào"); return; }
        long total = 0;
        StringBuilder sb = new StringBuilder();
        List<String> ids = new ArrayList<>();
        for (JSONObject o : list) {
            ids.add(o.optString("id"));
            total += o.optLong("size");
            sb.append("• ").append(o.optString("name")).append("  (")
                    .append(App.humanSize(o.optLong("size"))).append(")\n");
        }
        final long freed = total;
        new AlertDialog.Builder(this)
                .setTitle("Bản lưu tạm · " + App.humanSize(total))
                .setMessage(sb.toString().trim())
                .setPositiveButton("Xoá hết", (d, w) -> App.bg(() -> { api().deleteForever(ids); return true; },
                        ok -> {
                            Prefs.removeTempCopies(this, ids);
                            invalidateOptionsMenu();
                            toast("Đã xoá, trả lại " + App.humanSize(freed));
                        }, e -> toast("Chưa xoá được: " + App.errorText(e))))
                .setNeutralButton("Chỉ bỏ khỏi danh sách", (d, w) -> {
                    Prefs.removeTempCopies(this, ids);
                    invalidateOptionsMenu();
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void linkMenu(Library.Entry e) {
        String[] labels = {"✏  Đổi tên", "🔗  Sao chép link", "🗑  Xoá khỏi danh sách"};
        new AlertDialog.Builder(this)
                .setTitle(e.linkTitle)
                .setItems(labels, (d, w) -> {
                    if (w == 0) {
                        EditText in = new EditText(this);
                        in.setSingleLine(true);
                        in.setText(e.linkTitle);
                        LinearLayout box = new LinearLayout(this);
                        box.setPadding(dp(20), dp(10), dp(20), 0);
                        box.addView(in, new LinearLayout.LayoutParams(-1, -2));
                        new AlertDialog.Builder(this)
                                .setTitle("Tên link")
                                .setView(box)
                                .setPositiveButton("Lưu", (d2, w2) -> {
                                    Prefs.renameShareLink(this, e.shareId, in.getText().toString().trim());
                                    load();
                                })
                                .setNegativeButton("Huỷ", null)
                                .show();
                    } else if (w == 1) {
                        PikPakApi.Share s = new PikPakApi.Share(e.shareId, e.sharePass);
                        String text = s.url() + (s.passCode.isEmpty() ? "" : "  (mật khẩu: " + s.passCode + ")");
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("PikPak share", text));
                        toast("Đã chép link");
                    } else {
                        Prefs.removeShareLink(this, e.shareId);
                        load();
                    }
                })
                .show();
    }

    private void fileMenu(PikPakApi.PFile f) {
        String[] labels = {"↗  Mở bằng app khác", "⬇  Tải về máy", "🔗  Sao chép link tải"};
        new AlertDialog.Builder(this)
                .setTitle(f.name)
                .setItems(labels, (d, w) -> resolve(f, file -> {
                    if (w == 0) openWithOtherApp(file);
                    else if (w == 1) download(file);
                    else copyLink(file);
                }))
                .show();
    }

    private void openImage(PikPakApi.PFile clicked) {
        ArrayList<String> imgIds = new ArrayList<>();
        ArrayList<String> imgNames = new ArrayList<>();
        int start = 0;
        for (Library.Entry x : adapter.entries()) {
            if (x.type != Library.FILE || !x.file.isImage()) continue;
            if (x.file.id.equals(clicked.id)) start = imgIds.size();
            imgIds.add(x.file.id);
            imgNames.add(x.file.name);
        }
        startActivity(new Intent(this, ImageActivity.class)
                .putStringArrayListExtra("ids", imgIds)
                .putStringArrayListExtra("names", imgNames)
                .putExtra("start", start)
                .putExtra("share", share));
    }

    // ------------------------------------------------------------------ share links

    /** Link opened from a browser / chat app (VIEW) or shared as text (SEND). */
    private static PikPakApi.Share shareFromIntent(Intent i) {
        if (i == null) return null;
        if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) {
            return PikPakApi.Share.parse(i.getData().toString(), null);
        }
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            return PikPakApi.Share.parse(i.getStringExtra(Intent.EXTRA_TEXT), null);
        }
        return null;
    }

    private void openShareDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), 0);
        final EditText link = new EditText(this);
        link.setHint("Dán 1 hoặc nhiều link (mỗi dòng một link)");
        link.setMaxLines(4);
        final EditText pwd = new EditText(this);
        pwd.setHint("Mật khẩu (nếu có)");
        pwd.setSingleLine(true);
        box.addView(link);
        box.addView(pwd);
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (t != null && t.toString().contains("/s/")) link.setText(t);
            }
        } catch (Exception ignored) { }
        new AlertDialog.Builder(this)
                .setTitle("Mở link chia sẻ PikPak")
                .setView(box)
                .setPositiveButton("Mở", (d, w) -> {
                    String text = link.getText().toString();
                    List<PikPakApi.Share> many = PikPakApi.Share.parseAll(text);
                    if (many.size() > 1) {
                        int added = 0;
                        for (PikPakApi.Share s : many) if (Prefs.addShareLink(this, s.id, s.passCode, null)) added++;
                        toast("Đã lưu " + added + " link mới (" + many.size() + " link trong nội dung)");
                        startActivity(new Intent(this, MainActivity.class).putExtra("links", true));
                        return;
                    }
                    PikPakApi.Share s = PikPakApi.Share.parse(text, pwd.getText().toString());
                    if (s == null) { toast("Link không hợp lệ"); return; }
                    Prefs.addShareLink(this, s.id, s.passCode, null);
                    startActivity(new Intent(this, MainActivity.class).putExtra("share", s));
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }
}
