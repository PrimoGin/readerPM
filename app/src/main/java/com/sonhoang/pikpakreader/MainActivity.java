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
    private RecyclerView list;
    private IndexBar indexBar;
    private TextView indexBubble;
    private com.google.android.material.appbar.AppBarLayout appBar;
    /** 0 all, 1 đang xem dở, 2 phim, 3 ảnh, 4 đã lưu */
    private int filter = 0;
    private static final String[] FILTERS = {"Tất cả", "Đang xem dở", "Phim", "Ảnh", "Đã lưu"};
    private LinearLayout crumbs;
    private boolean savedMode, linksMode;
    /** Browsing a NAS instead of PikPak (extra "nas" = its id). */
    private Nas nas;
    private boolean routeShown;
    private int loadSeq = 0;
    private List<JSONObject> savedRaw = new ArrayList<>();
    /** Last listing of the current folder, to redraw shelves without a network call. */
    private List<PikPakApi.PFile> lastFiles;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // downloads left unfinished when the app was last closed carry on from where they stopped
        DownloadService.resumeSaved(this);
        Updater.cleanInstalled(this);
        String nasId = getIntent().getStringExtra("nas");
        if (nasId != null) nas = Nas.get(this, nasId);
        if (nas == null && magnetFrom(getIntent()) != null) {
            startActivity(new Intent(this, TorrentActivity.class).putExtra("magnet", magnetFrom(getIntent())));
            finish();
            return;
        }
        if (nas == null && !api().isLoggedIn()) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        savedMode = getIntent().getBooleanExtra("saved", false);
        linksMode = getIntent().getBooleanExtra("links", false);
        share = (PikPakApi.Share) getIntent().getSerializableExtra("share");
        if (share == null && nas == null) share = shareFromIntent(getIntent());
        if (share == null && nas == null && (Intent.ACTION_VIEW.equals(getIntent().getAction())
                || Intent.ACTION_SEND.equals(getIntent().getAction()))) {
            toast("Không thấy link PikPak trong nội dung được chia sẻ");
        }

        setContentView(R.layout.activity_main);
        setSupportActionBar(findViewById(R.id.toolbar));
        askNotificationsOnce();
        appBar = findViewById(R.id.appBar);
        View coll = findViewById(R.id.collapsing);
        coll.setOnClickListener(v -> { if (ids.size() == 1 && !savedMode && !linksMode && share == null) sourceSheet(); });
        findViewById(R.id.toolbar).setOnClickListener(v -> { if (ids.size() == 1 && !savedMode && !linksMode && share == null) sourceSheet(); });
        swipe = findViewById(R.id.swipe);
        list = findViewById(R.id.list);
        BackToTop.attach(list);
        indexBar = findViewById(R.id.indexBar);
        indexBubble = findViewById(R.id.indexBubble);
        indexBar.setListener((letter, y) -> {
            if (letter == null) { indexBubble.setVisibility(View.GONE); return; }
            int pos = adapter.positionOf(letter);
            if (pos >= 0) layout.scrollToPositionWithOffset(pos, 0);
            appBar.setExpanded(false, true);
            indexBubble.setText(letter);
            indexBubble.setTranslationY(Math.max(0, y + indexBar.getTop() - dp(30)));
            indexBubble.setVisibility(View.VISIBLE);
        });
        crumbs = findViewById(R.id.crumbs);
        ListFx.style(swipe);

        adapter = new BrowseAdapter(this, this);
        adapter.setGrid(Prefs.gridMode(this));
        int wdp = getResources().getConfiguration().screenWidthDp;
        int cardCols = Math.max(3, wdp / 125), tileCols = Math.max(2, wdp / 190);
        layout = new GridLayoutManager(this, cardCols * tileCols);
        layout.setSpanSizeLookup(adapter.spans(cardCols, tileCols));
        list.setLayoutManager(layout);
        list.setAdapter(adapter);
        swipe.setOnRefreshListener(() -> load(true));

        if (savedInstanceState != null && savedInstanceState.getStringArrayList("ids") != null) {
            ids.addAll(savedInstanceState.getStringArrayList("ids"));
            names.addAll(savedInstanceState.getStringArrayList("names"));
            if (savedInstanceState.getSerializable("share") != null) {
                share = (PikPakApi.Share) savedInstanceState.getSerializable("share");
            }
        } else {
            ids.add("");
            names.add(nas != null ? nas.name : savedMode ? "Danh sách của tôi" : linksMode ? "Link chia sẻ đã lưu"
                    : share == null ? "PikPak" : "Link chia sẻ");
            String open = getIntent().getStringExtra("openFolder");
            if (open != null && nas == null) {
                ids.add(open);
                names.add(getIntent().getStringExtra("openFolderName") == null ? "Thư mục" : getIntent().getStringExtra("openFolderName"));
            }
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (filter != 0) {
                    filter = 0;
                    if (lastFiles != null) render(lastFiles, true); else load();
                } else if (ids.size() > 1) {
                    ids.remove(ids.size() - 1);
                    names.remove(names.size() - 1);
                    filter = 0;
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
        if (adapter != null) updateNav();
        if (adapter != null) updateResumeBar();
        if (adapter != null) {
            if ((savedMode && savedRaw.size() != Prefs.savedList(this).size()) || linksMode) load();
            else if (lastFiles != null && share == null && ids.size() == 1) render(lastFiles, false);
            else adapter.refreshMarks();
        }
    }

    @Override
    protected void onTitleChanged(CharSequence title, int color) {
        super.onTitleChanged(title, color);
        com.google.android.material.appbar.CollapsingToolbarLayout c = findViewById(R.id.collapsing);
        if (c != null) c.setTitle(title);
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
        boolean priv = Prefs.privacyMode(this);
        menu.add(0, 22, 0, priv ? "Tắt chế độ kín đáo" : "Chế độ kín đáo")
                .setIcon(priv ? R.drawable.ic_visibility_off : R.drawable.ic_visibility)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        menu.add(0, 21, 0, "Tìm kiếm").setIcon(R.drawable.ic_search).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        menu.add(0, 20, 0, "Thêm").setIcon(R.drawable.ic_add).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        menu.add(0, 6, 0, Prefs.gridMode(this) ? "Xem dạng danh sách" : "Xem dạng lưới ảnh bìa")
                .setIcon(Prefs.gridMode(this) ? R.drawable.ic_view_list : R.drawable.ic_view_grid)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        // the rest opens in a glass menu (moreMenu) instead of Android's plain overflow list
        menu.add(0, 30, 9, "Thêm tuỳ chọn").setIcon(R.drawable.ic_more_vert).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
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
                Ui.snack(this, Prefs.gridMode(this) ? "Xem dạng lưới ảnh bìa" : "Xem dạng danh sách");
                return true;
            case 7: SettingsDialog.show(this, () -> adapter.refreshMarks()); return true;
            case 9: tempCopiesDialog(); return true;
            case 10: FolderPickActivity.openFolder(this); return true;
            case 11: Transfers.show(this); return true;
            case 12: StorageDialog.show(this); return true;
            case 13: metaBatch(); return true;
            case 14: startActivity(new Intent(this, NasEditActivity.class).putExtra("nas", nas.id)); return true;
            case 20: addSheet(); return true;
            case 30: moreMenu(); return true;
            case 22: {
                boolean on = !Prefs.privacyMode(this);
                Prefs.setPrivacyMode(this, on);
                BrowseAdapter.hideAgain();
                adapter.notifyDataSetChanged();
                updateResumeBar();
                invalidateOptionsMenu();
                Ui.snack(this, on ? "Chế độ kín đáo: ảnh bìa mờ, chạm một ảnh để xem riêng ảnh đó" : "Đã tắt chế độ kín đáo");
                return true;
            }
            case 23: pickDeck(); return true;
            case 21: search.launch(new Intent(this, SearchActivity.class)); return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // ------------------------------------------------------------------ listing

    private void load() { load(false); }

    /** @param pull true when the user pulled to refresh: keep what is on screen until the new list arrives */
    private void load(boolean pull) {
        final String folder = ids.get(ids.size() - 1);
        final int seq = ++loadSeq;
        boolean pickable = ids.size() == 1 && !savedMode && !linksMode && share == null;
        setTitle(names.get(names.size() - 1) + (pickable ? " ▾" : ""));
        renderCrumbs();
        updateNav();
        updateResumeBar();
        Ui.empty(this, 0, null, null, null, null);
        indexBar.setVisibility(View.GONE);

        if (savedMode) {
            savedRaw = Prefs.savedList(this);
            List<Library.Entry> entries = new ArrayList<>();
            for (JSONObject o : savedRaw) {
                Library.Entry e = Library.fromSaved(o);
                if (e != null) entries.add(e);
            }
            swipe.setRefreshing(false);
            adapter.submit(entries, false);
            if (entries.isEmpty()) Ui.empty(this, R.drawable.ic_bookmark_border, "Danh sách của bạn đang trống",
                    "Mở một phim và bấm nút Danh sách để lưu lại xem sau.", "Về thư viện", this::finish);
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
            if (entries.isEmpty()) Ui.empty(this, R.drawable.ic_link, "Chưa có link chia sẻ nào",
                    "Dán link PikPak người khác gửi, dán nhiều link một lúc cũng được. App nhớ link để lần sau mở lại.",
                    "Mở link chia sẻ", this::openShareDialog);
            return;
        }

        if (pull || adapter.getItemCount() > 0 && !adapter.isSkeleton() && lastFolder.equals(folder)) {
            swipe.setRefreshing(true);
        } else {
            adapter.showSkeleton(Prefs.gridMode(this) ? 8 : 6);
        }
        lastFolder = folder;
        final PikPakApi.Share sh = share;
        final boolean root = ids.size() == 1;
        final Nas n = nas;
        App.bg(() -> n != null ? Stream.toFiles(n, NasFs.list(n, Stream.pathOf(n, folder)))
                : sh == null ? api().list(folder) : api().shareList(sh, folder), files -> {
            if (n != null && !routeShown && seq == loadSeq) {
                routeShown = true;
                toast(n.name + " · " + n.route());
            }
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
            if (adapter.isSkeleton()) adapter.submit(new ArrayList<>(), false);
            if (nas != null) {
                Ui.empty(this, R.drawable.ic_desktop, "Chưa vào được " + nas.name, App.errorText(e), "Thử lại", this::load);
                return;
            }
            handleError(e, this::load);
        });
    }

    /** Draw a folder listing; the root of the user's own drive also gets shortcuts and shelves. */
    private void render(List<PikPakApi.PFile> files, boolean scrollTop) {
        List<Library.Entry> all = Library.build(files);
        shown = all;
        final PikPakApi.Share idxShare = share;
        if (!savedMode && !linksMode) App.bg(() -> { MovieIndex.add(this, all, idxShare); return true; }, x -> { }, x -> { });
        int[] counts = new int[FILTERS.length];
        for (Library.Entry e : all) for (int f = 1; f < FILTERS.length; f++) if (matches(e, f)) counts[f]++;
        if (filter != 0 && counts[filter] == 0) filter = 0;
        List<Library.Entry> entries = new ArrayList<>();
        for (Library.Entry e : all) if (filter == 0 || matches(e, filter)) entries.add(e);

        List<Object> top = new ArrayList<>();
        int kinds = 0;
        for (int f = 2; f < FILTERS.length; f++) if (counts[f] > 0) kinds++;
        if (all.size() >= 4 && (kinds > 0 || counts[1] > 0)) {
            BrowseAdapter.Chips chips = new BrowseAdapter.Chips();
            for (int f = 0; f < FILTERS.length; f++) {
                if (f != 0 && counts[f] == 0) continue;
                final int which = f;
                if (f == filter) chips.selected = chips.labels.size();
                chips.add(f == 0 ? FILTERS[0] : FILTERS[f] + " · " + counts[f], () -> {
                    filter = which;
                    render(files, true);
                });
            }
            top.add(chips);
        }
        if (share == null && nas == null && ids.size() == 1 && filter == 0 && !Prefs.privateHome(this)) {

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
        if (files.isEmpty() && top.isEmpty()) {
            Ui.empty(this, R.drawable.ic_folder, "Thư mục này trống",
                    share == null ? "Thêm file vào PikPak, hoặc mở link chia sẻ của người khác." : "Link chia sẻ này không có file nào.",
                    share == null && ids.size() == 1 ? "Mở link chia sẻ" : null, this::openShareDialog);
        } else {
            Ui.empty(this, 0, null, null, null, null);
        }
        // letters on the right edge for long folders
        List<String> letters = adapter.letters();
        boolean showIndex = entries.size() >= 50 && letters.size() >= 3;
        indexBar.setLetters(letters);
        indexBar.setVisibility(showIndex ? View.VISIBLE : View.GONE);
        list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), showIndex ? dp(26) : dp(6), list.getPaddingBottom());
    }

    private boolean matches(Library.Entry e, int f) {
        switch (f) {
            case 1:
                return e.type == Library.MOVIE && !Prefs.isWatched(this, e.key)
                        && Prefs.progress(this, e.videos.get(0).id) > 0;
            case 2: return e.type == Library.MOVIE;
            case 3: return e.type == Library.FILE && e.file.isImage();
            case 4: return e.type == Library.MOVIE && Prefs.isSaved(this, e.key);
            default: return true;
        }
    }

    private String lastFolder = "";
    /** What the folder holds now (for "Xem gì hôm nay?"). */
    private List<Library.Entry> shown = new ArrayList<>();

    /** The ⋮ menu: glass, icons, three groups; "Xem gì hôm nay?" first, sign-out in red. */
    private void moreMenu() {
        int active = Transfers.activeCount();
        PopMenu m = new PopMenu(this);
        m.item(R.drawable.ic_play_fill, 0, "Xem gì hôm nay?", null, false, false, () -> onPick(23)).accent();
        m.divider();
        m.item(R.drawable.ic_download, active > 0 ? "Đang tải (" + active + ")" : "Tải về & tiến độ", () -> onPick(11));
        m.item(R.drawable.ic_folder, "Mở thư mục tải về", () -> onPick(10));
        m.item(R.drawable.ic_pie, "Dung lượng", () -> onPick(12));
        m.divider();
        if (!savedMode && !linksMode) m.item(R.drawable.ic_info, "Lấy thông tin phim cả thư mục", () -> onPick(13));
        m.item(R.drawable.ic_refresh, "Làm mới", () -> onPick(1));
        if (!savedMode) m.item(R.drawable.ic_home, "Về thư mục gốc", () -> onPick(2));
        m.divider();
        if (nas == null) m.item(R.drawable.ic_logout, 0, "Đăng xuất", null, false, true, () -> onPick(3));
        else m.item(R.drawable.ic_edit, "Sửa " + nas.name, () -> onPick(14));
        View anchor = findViewById(30);
        if (anchor == null) anchor = findViewById(R.id.toolbar);
        m.show(anchor, false, true);
    }

    /** Runs a menu entry by its id (shared by the toolbar and the glass menu). */
    private void onPick(int id) {
        switch (id) {
            case 1: load(); break;
            case 2:
                while (ids.size() > 1) { ids.remove(ids.size() - 1); names.remove(names.size() - 1); }
                load();
                break;
            case 3:
                ConfirmDialog.show(this, "Đăng xuất?", "Đăng xuất khỏi " + api().username() + ". Lần sau phải đăng nhập lại.",
                        "Đăng xuất", () -> {
                            api().logout();
                            startActivity(new Intent(this, LoginActivity.class));
                            finish();
                        });
                break;
            case 10: FolderPickActivity.openFolder(this); break;
            case 11: Transfers.show(this); break;
            case 12: StorageDialog.show(this); break;
            case 13: metaBatch(); break;
            case 14: startActivity(new Intent(this, NasEditActivity.class).putExtra("nas", nas.id)); break;
            case 23: pickDeck(); break;
        }
    }

    /** #053: a deck of every movie not watched yet, from all folders, in random order. */
    private void pickDeck() {
        boolean scanned = getSharedPreferences("settings", MODE_PRIVATE).getLong("drive_scanned", 0) > 0;
        if (!scanned && nas == null && api().isLoggedIn()) {
            new Ui.Sheet(this).title("Xem gì hôm nay?")
                    .add(R.drawable.ic_search, "Quét cả PikPak một lần",
                            "Đọc mọi thư mục để lấy đủ phim (lần đầu mất vài phút, những lần sau không cần)", null, false, this::scanThenDeck)
                    .add(R.drawable.ic_play, "Dùng các phim app đã biết", MovieIndex.size(this) + " phim từ các thư mục đã mở", null, false, this::openDeck)
                    .show();
            return;
        }
        openDeck();
    }

    private void scanThenDeck() {
        Ui.snack(this, "Đang quét PikPak… có thể dùng app bình thường trong lúc chờ");
        int[] last = {0};
        App.bg(() -> MovieIndex.scanDrive(this, api(), n -> {
            if (n - last[0] >= 50) { last[0] = n; Island.show("Đã quét " + n + " thư mục", true); }
        }), n -> {
            Island.show("Quét xong " + n + " thư mục · " + MovieIndex.size(this) + " phim", true);
            if (!isFinishing()) openDeck();
        }, e -> Ui.snack(this, "Quét chưa xong: " + App.errorText(e)));
    }

    private void openDeck() {
        java.util.LinkedHashMap<String, Library.Entry> pool = new java.util.LinkedHashMap<>();
        for (Library.Entry e : MovieIndex.all(this)) pool.put(e.key, e);
        for (Library.Entry e : shown) if (e.type == Library.MOVIE) pool.put(e.key, e);
        for (JSONObject o : Prefs.savedList(this)) {
            Library.Entry e = Library.fromSaved(o);
            if (e != null && e.type == Library.MOVIE) pool.put(e.key, e);
        }
        List<Library.Entry> left = new ArrayList<>();
        for (Library.Entry e : pool.values()) if (!e.videos.isEmpty() && !Prefs.isWatched(this, e.key)) left.add(e);
        if (left.isEmpty() && !Tg.ready()) { Ui.snack(this, "Không còn phim chưa xem"); return; }
        java.util.Collections.shuffle(left);
        PickDeck.show(this, left, this::playNow, this::openMovie);
    }

    // ------------------------------------------------------------------ "Đang xem dở" bar

    private void updateResumeBar() {
        View bar = findViewById(R.id.resumeBar);
        boolean top = ids.size() == 1 && !savedMode && !linksMode && share == null && nas == null && !Prefs.privateHome(this);
        Library.Entry found = null;
        if (top) {
            String hidden = Prefs.resumeBarHidden(this);
            for (JSONObject o : Prefs.recent(this)) {
                Library.Entry e = Library.fromSaved(o);
                if (e == null || e.videos.isEmpty() || Prefs.isWatched(this, e.key)) continue;
                if (Prefs.progress(this, e.videos.get(0).id) <= 0) continue;
                if (!e.key.equals(hidden)) found = e;
                break;
            }
        }
        if (found == null) { bar.setVisibility(View.GONE); return; }
        final Library.Entry e = found;
        PikPakApi.PFile f = e.videos.get(0);
        float p = Prefs.progress(this, f.id);
        long len = Prefs.lengthMs(this, f.id), left = len - Prefs.resumeMs(this, f.id);
        ((TextView) findViewById(R.id.resumeTitle)).setText(e.name());
        ((TextView) findViewById(R.id.resumeInfo)).setText(len > 0 && left > 60_000
                ? "Đang xem dở · còn " + (left / 60_000) + " phút" : "Đang xem dở · " + Math.round(p * 100) + "%");
        ((android.widget.ProgressBar) findViewById(R.id.resumeProgress)).setProgress(Math.round(p * 1000));
        android.widget.ImageView thumb = findViewById(R.id.resumeThumb);
        thumb.setClipToOutline(true);
        MovieMeta m = e.code == null ? null : MetaFetcher.cached(this, e.code);
        if (m != null && !m.cover.isEmpty()) ImageLoader.load(thumb, m.cover, ImageLoader.FULL, 300);
        else ImageLoader.load(thumb, e.thumbnail(), ImageLoader.FULL, 300);
        Fx.privacy(thumb, Prefs.privacyMode(this));
        findViewById(R.id.resumeOpen).setOnClickListener(v -> openMovie(e));
        findViewById(R.id.resumePlay).setOnClickListener(v -> {
            if (Stream.isNas(e)) nasPlay(f, e, null);
            else if (e.shareId != null && !e.shareId.isEmpty()) openMovie(e);   // the detail page knows the link
            else PlayerLauncher.play(this, e, f, null, null);
        });
        findViewById(R.id.resumeClose).setOnClickListener(v -> {
            Prefs.setResumeBarHidden(this, e.key);
            bar.setVisibility(View.GONE);
            Ui.undoable(this, "Đã ẩn thanh Đang xem dở", () -> {
                Prefs.setResumeBarHidden(this, "");
                updateResumeBar();
            }, null);
        });
        bar.setVisibility(View.VISIBLE);
    }

    /** The bottom bar only shows on the drive's top level (not in folders, share links or lists). */
    private void updateNav() {
        boolean top = ids.size() == 1 && !savedMode && !linksMode && share == null;
        NavBar.attach(this, R.id.nav_library, top);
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
                filter = 0;
                load();
            });
            crumbs.addView(t, lp);
        }
        crumbs.post(() -> ((View) crumbs.getParent()).scrollTo(crumbs.getWidth(), 0));
    }

    @Override
    protected void showError(String msg) {
        if (adapter.getItemCount() == 0) Ui.empty(this, R.drawable.ic_info, "Chưa tải được", msg, "Thử lại", this::load);
        else toast(msg);
    }

    @Override
    protected void onBusy(boolean busy) {
        if (swipe != null) swipe.setRefreshing(busy);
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
            filter = 0;
            load();
        } else if (e.type == Library.MOVIE) {
            if (nas != null) nasMovie(e); else openMovie(e);
        } else if (nas != null) {
            nasFile(e.file);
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
        if (e.type == Library.FILE) { if (nas != null) nasFile(e.file); else fileMenu(e.file); return; }
        Preview.show(this, e, adapter.metaFor(e), () -> playNow(e), () -> openMovie(e), () -> movieSheet(e));
    }

    // ------------------------------------------------------------------ NAS

    /** The NAS a movie lives on: the one being browsed, or the one in its file ids (from "Đang xem dở"). */
    private Nas nasFor(Library.Entry e) {
        if (nas != null) return nas;
        return e == null || e.videos.isEmpty() ? null : Stream.nasOf(this, e.videos.get(0));
    }

    private void nasMovie(Library.Entry e) {
        if (nasFor(e) == null) { toast("NAS của phim này đã bị xoá khỏi app"); return; }
        Preview.show(this, e, adapter.metaFor(e), () -> nasPlay(e.videos.get(0), e, null),
                () -> nasSheet(e), () -> nasSheet(e));
    }

    private void nasPlay(PikPakApi.PFile v, Library.Entry e, String player) {
        Nas n = nasFor(e);
        if (n == null && v != null) n = Stream.nasOf(this, v);
        if (n == null) { toast("NAS của phim này đã bị xoá khỏi app"); return; }
        if (e == null) Stream.play(this, LocalServer.nasFile(n, v.nasPath, v.size), v.name, v.id, player);
        else Stream.playNas(this, n, e, v, player);
    }

    private void nasSheet(Library.Entry e) {
        Nas nas = nasFor(e);
        if (nas == null) { toast("NAS của phim này đã bị xoá khỏi app"); return; }
        MovieMeta m = adapter.metaFor(e);
        Ui.Sheet sh = new Ui.Sheet(this).header(e.name(), m != null ? m.displayTitle() : App.humanSize(e.totalSize()),
                m != null && !m.cover.isEmpty() ? m.cover : null, ImageLoader.POSTER);
        for (PikPakApi.PFile v : e.videos) {
            sh.add(R.drawable.ic_play, e.videos.size() > 1 ? v.name : "Phát", e.videos.size() > 1 ? App.humanSize(v.size) : null,
                    null, false, () -> nasPlay(v, e, null));
        }
        sh.add(R.drawable.ic_open_in_new, "Phát bằng trình phát khác…", () -> PlayerLauncher.choosePlayer(this,
                p -> nasPlay(e.videos.get(0), e, p)));
        int nSubs = 0;
        for (PikPakApi.PFile s : e.subs) if (s.nasPath != null) nSubs++;
        if (nSubs > 0) sh.add(R.drawable.ic_subtitles, nSubs + " phụ đề cạnh phim trên NAS", "Tự gắn khi phát, ưu tiên tiếng Việt",
                null, false, null);
        PikPakApi.PFile v0 = e.videos.get(0);
        boolean have = v0.size > 0 && MediaCache.cachedBytes(this, v0.id, v0.size) >= v0.size;
        sh.add(R.drawable.ic_download, have ? "Đã tải tạm, xem được không cần NAS" : MediaCache.isRunning(v0.id)
                        ? "Đang tải tạm…" : "Tải tạm về máy để xem offline", App.humanSize(v0.size), null, false,
                have || MediaCache.isRunning(v0.id) ? (Runnable) () -> NavBar.go(this, R.id.nav_offline)
                        : () -> Stream.tempNas(this, nas, e, v0));
        boolean watched = Prefs.isWatched(this, e.key);
        sh.add(watched ? R.drawable.ic_check_circle : R.drawable.ic_check_circle_outline,
                watched ? "Bỏ đánh dấu đã xem" : "Đánh dấu đã xem", () -> {
                    Prefs.setWatched(this, e.key, !watched);
                    adapter.refreshMarks();
                });
        sh.group().add(R.drawable.ic_folder, NasFs.parent(e.videos.get(0).nasPath).isEmpty() ? nas.name
                : nas.name + " › " + NasFs.parent(e.videos.get(0).nasPath), e.videos.get(0).name, null, false, null);
        sh.show();
    }

    private void nasFile(PikPakApi.PFile f) {
        if (f.isImage()) {
            List<PikPakApi.PFile> imgs = new ArrayList<>();
            int start = 0;
            for (Library.Entry x : adapter.entries()) {
                if (x.type != Library.FILE || !x.file.isImage()) continue;
                if (x.file.id.equals(f.id)) start = imgs.size();
                imgs.add(x.file);
            }
            final int first = start;
            App.bg(() -> {
                ArrayList<String> urls = new ArrayList<>();
                for (PikPakApi.PFile i : imgs) urls.add(LocalServer.url(LocalServer.nasFile(nas, i.nasPath, i.size)));
                return urls;
            }, urls -> startActivity(new Intent(this, ImageActivity.class).putStringArrayListExtra("urls", urls)
                    .putExtra("start", first)), e -> toast(App.errorText(e)));
            return;
        }
        if (f.isAudio() || f.isVideo()) { nasPlay(f, null, null); return; }
        new Ui.Sheet(this).header(f.name, App.humanSize(f.size), null, 0)
                .add(R.drawable.ic_open_in_new, "Mở bằng app khác", () -> App.bg(
                        () -> LocalServer.url(LocalServer.nasFile(nas, f.nasPath, f.size)), url -> {
                            String mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.ext());
                            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse(url),
                                    mime == null ? "*/*" : mime);
                            try { startActivity(Intent.createChooser(i, f.name)); }
                            catch (Exception ex) { toast("Không có app nào mở được loại file này"); }
                        }, e -> toast(App.errorText(e))))
                .show();
    }

    /** Tap on the big title: PikPak or one of the NAS, plus adding a NAS and torrents. */
    /** #037: the source switcher drops from the title like an account menu. */
    private void sourceSheet() {
        PopMenu pm = new PopMenu(this).section("Nguồn");
        pm.item(R.drawable.ic_cloud, getColor(R.color.accent), "PikPak", api().isLoggedIn() ? api().username() : "Chưa đăng nhập",
                nas == null, false, () -> { if (nas != null) finish(); });
        for (Nas n : Nas.all(this)) {
            boolean cur = nas != null && nas.id.equals(n.id);
            String route = n.route();
            pm.item(R.drawable.ic_dns, 0xFF2A8BD6, n.name, n.typeLabel() + " · " + (n.lan.isEmpty() ? n.ts : n.lan)
                    + (route.isEmpty() ? "" : " · " + route), cur, false, () -> {
                        if (cur) return;
                        startActivity(new Intent(this, MainActivity.class).putExtra("nas", n.id));
                        if (nas != null) finish();
                    });
        }
        if (Prefs.torboxOn(this)) pm.item(R.drawable.ic_cloud, 0xFF04BF8A, "TorBox", TorBox.hasKey(this)
                ? "Torrent trong tài khoản TorBox, xem online" : "Mở trang TorBox (gói free không có API)", false, false,
                () -> {
                    if (TorBox.hasKey(this)) startActivity(new Intent(this, TorBoxActivity.class));
                    else TorrentQuick.web(this, null);
                });
        pm.item(R.drawable.ic_send, 0xFF2AABEE, "Telegram", Tg.hasKeys(this) && Tg.everLoggedIn(this) ? "Kênh, nhóm, kho file"
                : "Đăng nhập để xem video, file Telegram", false, false,
                () -> NavBar.go(this, R.id.nav_telegram));
        pm.divider()
                .item(R.drawable.ic_add, "Thêm NAS / máy chủ", () -> startActivity(new Intent(this, NasEditActivity.class)))
                .item(R.drawable.ic_download, "Torrent & ed2k", () -> startActivity(new Intent(this, TorrentActivity.class)));
        if (nas != null) pm.item(R.drawable.ic_edit, "Sửa " + nas.name, () ->
                startActivity(new Intent(this, NasEditActivity.class).putExtra("nas", nas.id)));
        View anchor = findViewById(R.id.toolbar);
        View title = findViewById(R.id.collapsing);
        pm.show(title != null && title.getHeight() > anchor.getHeight() + 20 ? title : anchor, false, false);
    }

    static String magnetFrom(Intent i) {
        if (i == null) return null;
        String t = Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null ? i.getData().toString()
                : Intent.ACTION_SEND.equals(i.getAction()) ? i.getStringExtra(Intent.EXTRA_TEXT) : null;
        if (t == null) return null;
        int k = t.indexOf("magnet:?");
        if (k < 0) k = t.toLowerCase(java.util.Locale.ROOT).indexOf("ed2k://");
        if (k < 0) return null;
        String m = t.substring(k).split("\\s")[0];
        return m.length() > 20 ? m : null;
    }

    private final androidx.activity.result.ActivityResultLauncher<Intent> search = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() != RESULT_OK || r.getData() == null) return;
                try {
                    Library.Entry e = Library.fromSaved(new JSONObject(r.getData().getStringExtra("entry")));
                    if (e != null) openMovie(e);
                } catch (Exception ex) { toast(App.errorText(ex)); }
            });

    private void playNow(Library.Entry e) {
        if (nas != null || Stream.isNas(e)) { nasPlay(e.videos.get(0), e, null); return; }
        if (e.shareId != null && !e.shareId.isEmpty() && share == null) { openMovie(e); return; }
        PlayerLauncher.play(this, e, e.videos.get(0), null, null);
    }

    private void movieSheet(Library.Entry e) {
        if (nas != null || Stream.isNas(e)) { nasSheet(e); return; }
        MovieMeta m = adapter.metaFor(e);
        boolean watched = Prefs.isWatched(this, e.key);
        new Ui.Sheet(this)
                .header(e.name(), m != null ? m.displayTitle() : App.humanSize(e.totalSize()),
                        m != null && !m.cover.isEmpty() ? m.cover : e.thumbnail(),
                        m != null && !m.cover.isEmpty() ? ImageLoader.POSTER : ImageLoader.FULL)
                .add(R.drawable.ic_play_fill, "Phát ngay", () -> playNow(e))
                .add(R.drawable.ic_play_circle, "Phát bằng trình phát khác…", () -> PlayerLauncher.choosePlayer(this, p ->
                        PlayerLauncher.play(this, e, e.videos.get(0), p, null)))
                .add(watched ? R.drawable.ic_check_circle_outline : R.drawable.ic_check_circle,
                        watched ? "Bỏ đánh dấu đã xem" : "Đánh dấu đã xem", () -> {
                    Prefs.setWatched(this, e.key, !watched);
                    adapter.refreshMarks();
                    Ui.undoable(this, watched ? "Đã bỏ đánh dấu đã xem" : "Đã đánh dấu đã xem", () -> {
                        Prefs.setWatched(this, e.key, watched);
                        adapter.refreshMarks();
                    }, null);
                })
                .add("ⓘ  Xem chi tiết", () -> openMovie(e))
                .show();
    }

    private void metaBatch() {
        Runnable redraw = () -> adapter.refreshMarks();
        if (MetaBatch.running) { MetaBatch.show(this, redraw); return; }
        if (!Prefs.metadataOn(this)) {
            toast("Đang tắt lấy metadata trong Cài đặt");
            return;
        }
        String folder = ids.get(ids.size() - 1);
        String name = names.get(names.size() - 1);
        new AlertDialog.Builder(this)
                .setTitle("Lấy thông tin phim")
                .setMessage("Quét \"" + name + "\" và mọi thư mục con, tìm mã phim rồi lấy ảnh bìa, tiêu đề, diễn viên cho từng phim chưa có.\n\n"
                        + "Thư mục lớn có thể mất vài phút. Chạy được khi đóng hộp thoại, nhưng đừng tắt hẳn app.")
                .setPositiveButton("Bắt đầu", (d, w) -> MetaBatch.start(this, share, nas, folder, name, redraw))
                .setNegativeButton("Huỷ", null)
                .show();
    }

    /** "+": shortcuts that used to be chips on the home screen. */
    /** #475: the + button opens into its menu. */
    private void addSheet() {
        int links = Prefs.shareLinks(this).size(), saved = Prefs.savedList(this).size(),
                temps = Prefs.tempCopies(this).size(), active = Transfers.activeCount();
        PopMenu pm = new PopMenu(this)
                .item(R.drawable.ic_add, getColor(R.color.accent), "Mở link chia sẻ", null, false, false, this::openShareDialog)
                .item(R.drawable.ic_link, 0xFF2F7BEA, "Link chia sẻ đã lưu", links + " link", false, false,
                        () -> startActivity(new Intent(this, MainActivity.class).putExtra("links", true)))
                .item(R.drawable.ic_bookmark_border, 0xFFD98C12, "Danh sách của tôi", saved + " phim", false, false,
                        () -> startActivity(new Intent(this, MainActivity.class).putExtra("saved", true)));
        if (temps > 0) pm.item(R.drawable.ic_folder, 0xFF119C72, "Bản lưu tạm", temps + " video", false, false, this::tempCopiesDialog);
        pm.item(R.drawable.ic_download, 0xFF119C72, "Torrent & ed2k", "Magnet → NAS, PikPak hoặc xem trên máy", false, false,
                () -> startActivity(new Intent(this, TorrentActivity.class)));
        pm.divider();
        if (!savedMode && !linksMode) {
            pm.item(R.drawable.ic_image, 0, "Lấy thông tin phim cả thư mục",
                    MetaBatch.running ? MetaBatch.stage : "Ảnh bìa, diễn viên cho thư mục này và thư mục con", false, false, this::metaBatch);
        }
        pm.item(R.drawable.ic_download, 0, "Tải về và tiến độ", active > 0 ? active + " đang tải" : null, false, false, () -> Transfers.show(this))
                .item(R.drawable.ic_pie, "Dung lượng", () -> StorageDialog.show(this));
        View anchor = findViewById(20);
        pm.show(anchor != null ? anchor : findViewById(R.id.toolbar), false, true);
    }

    private void openMovie(Library.Entry e) {
        if (nas != null || Stream.isNas(e)) { nasMovie(e); return; }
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
                    Ui.undoable(this, "Đã bỏ " + list.size() + " bản khỏi danh sách", () -> {
                        for (int i = list.size() - 1; i >= 0; i--) {
                            JSONObject o = list.get(i);
                            Prefs.addTempCopy(this, o.optString("id"), o.optString("name"), o.optLong("size"), o.optString("key"));
                        }
                        invalidateOptionsMenu();
                    }, null);
                })
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void linkMenu(Library.Entry e) {
        String[] labels = {"Đổi tên", "Sao chép link", "Xoá khỏi danh sách"};
        int[] icons = {R.drawable.ic_edit, R.drawable.ic_link, R.drawable.ic_delete};
        Ui.Sheet sheet = new Ui.Sheet(this).header(e.linkTitle, "mypikpak.com/s/" + e.shareId, null, 0);
        for (int i = 0; i < labels.length; i++) {
            final int w = i;
            sheet.add(icons[i], labels[i], null, null, i == 2, () -> linkAction(e, w));
        }
        sheet.show();
    }

    private void linkAction(Library.Entry e, int w) {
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
                        Ui.undoable(this, "Đã xoá link \"" + e.linkTitle + "\"", () -> {
                            Prefs.addShareLink(this, e.shareId, e.sharePass, e.linkTitle);
                            load();
                        }, null);
                    }
    }

    private void fileMenu(PikPakApi.PFile f) {
        new Ui.Sheet(this)
                .header(f.name, App.humanSize(f.size), f.thumbnail, ImageLoader.FULL)
                .add(R.drawable.ic_open_in_new, "Mở bằng app khác", () -> resolve(f, this::openWithOtherApp))
                .add(R.drawable.ic_download, "Tải về máy", () -> resolve(f, this::download))
                .add(R.drawable.ic_link, "Sao chép link tải", () -> resolve(f, this::copyLink))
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
