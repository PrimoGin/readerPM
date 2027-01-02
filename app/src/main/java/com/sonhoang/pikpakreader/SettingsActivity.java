package com.sonhoang.pikpakreader;

import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;

/** "Cài đặt": grouped rows with icons and switches. */
public class SettingsActivity extends AppCompatActivity {

    private LinearLayout box;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        bar.setBackgroundColor(getColor(R.color.bg));
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        setSupportActionBar(bar);
        setTitle(pageTitle(page()));
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        NestedScrollView sv = new NestedScrollView(this);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 0, 0, Ui.dp(this, 24));
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        NavBar.addTo(this, root);
        setContentView(root);
    }

    @Override
    protected void onPause() {
        super.onPause();
        shown = false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        shown = true;
        build();
        NavBar.attach(this, R.id.nav_settings, page().isEmpty());
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    private void section(String name) {
        TextView t = Ui.text(this, name, 13, getColor(R.color.accent));
        t.setPadding(Ui.dp(this, 28), Ui.dp(this, 14), 0, Ui.dp(this, 8));
        box.addView(t);
    }

    private LinearLayout group() {
        LinearLayout g = Ui.group(this);
        box.addView(g);
        return g;
    }

    private void build() {
        box.removeAllViews();
        if (page().equals("adblock")) { adblockPage(); return; }
        if (page().equals("fragma")) { fragmaPage(); return; }
        if (page().equals("net")) { netPage(); return; }
        if (page().equals("subs")) { subsPage(); return; }
        if (page().equals("sub_pikpak")) { subPikpakPage(); return; }
        if (page().equals("sub_local") || page().equals("autosub")) { subLocalPage(); return; }
        if (page().equals("sub_translate")) { subTranslatePage(); return; }
        if (page().startsWith("model:")) { modelPage(page().substring(6)); return; }
        switch (page()) {
            case "down": downPage(); return;
            case "info": infoPage(); return;
            case "web": webPage(); return;
            case "notify": notifyPage(); return;
            case "look": lookPage(); return;
            case "account": accountPage(); return;
            case "tools": toolsPage(); return;
            default:
        }
        updateCard();

        section("Xem phim");
        Runnable re = this::build;
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_play, "Trình phát mặc định",
                PlayerLauncher.label(this, Prefs.player(this)), null, false, () -> SettingsDialog.pickPlayer(this, re)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_speed, "Bộ đệm khi xem",
                Prefs.BUFFER_NAMES[Prefs.bufferLevel(this)], null, false, () -> SettingsDialog.pickBuffer(this, re)));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_pip, "Hình trong hình",
                "Bấm Home khi đang xem thì phim thu nhỏ vào góc", Prefs.pipOn(this), v -> Prefs.setPipOn(this, v)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_subtitles, "Phụ đề",
                "PikPak AI, phụ đề trên máy, dịch phụ đề, thư mục phụ đề", null, false, () -> openPage("subs")));

        section("Thư viện");
        int missing = MetaMissing.count(this);
        g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_image, "Thông tin phim",
                "Ảnh bìa, diễn viên, dịch, quét lại PikPak" + (missing > 0 ? " · " + missing + " phim chưa tìm thấy" : ""), null, false, () -> openPage("info")));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_download, "Tải về",
                DownloadService.folderName(this) + " · số luồng, yt-dlp, ffmpeg", null, false, () -> openPage("down")));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_pie, "Dung lượng và bộ nhớ đệm",
                "PikPak, video tạm, dữ liệu duyệt web", null, false, () -> StorageDialog.show(this)));

        section("Duyệt web");
        g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_globe, "Trình duyệt",
                (Prefs.searchDdg(this) ? "Tìm bằng DuckDuckGo" : "Tìm bằng Google") + " · cửa sổ bật lên, thanh dưới", null, false, () -> openPage("web")));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_shield, "Chặn quảng cáo",
                WebAdBlock.summary(this) + (Prefs.adguardDns(this) ? " · DNS AdGuard" : ""), null, false,
                () -> openPage("adblock")));
        {
            WebDoh.Provider dns = WebDoh.provider(this);
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_dns, "Mạng và DNS",
                    "DNS: " + dns.name + (WebFrag.supported() && Prefs.webFrag(this) ? " · tách gói đang bật" : "")
                            + (Prefs.webDohOn(this) ? " · tự vượt chặn" : ""),
                    null, false, () -> openPage("net")));
        }

        section("Ứng dụng");
        g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_style, "Giao diện",
                "Bộ màu, sáng tối, kính, Fragma", null, false, () -> openPage("look")));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_timer, "Thông báo và chạy nền",
                Prefs.doneNotify(this) ? "Báo khi tải xong: bật" : "Báo khi tải xong: tắt", null, false, () -> openPage("notify")));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_lock, "Giấu phim đang xem dở",
                "Không hiện \"Tiếp tục xem\" và thanh Đang xem dở ở Thư viện. Vẫn xem được trong mục lọc Đang xem dở",
                Prefs.privateHome(this), v -> Prefs.setPrivateHome(this, v)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_key, "Tài khoản",
                (App.api(this).isLoggedIn() ? App.api(this).username() : "Chưa đăng nhập PikPak") + " · file đăng nhập, TorBox", null, false, () -> openPage("account")));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_gauge, "Công cụ",
                "Đo tốc độ, log lỗi, nhật ký mạng", null, false, () -> openPage("tools")));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_info, "Giới thiệu readerPM",
                "Phiên bản, người build, mã nguồn mở", null, false, () -> AboutSheet.show(this)));
    }

    // ------------------------------------------------------------------ pages off the main one (Sơn 31/12/2026)

    private void downPage() {
        Runnable re = this::build;
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_folder, "Thư mục tải về", DownloadService.folderName(this),
                null, false, () -> SettingsDialog.pickFolder(this, re)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_speed, "Số luồng cho mỗi file",
                Prefs.dlConnections(this) + " luồng · chia file ra tải cùng lúc cho nhanh", null, false,
                () -> SettingsDialog.pickConnections(this, re)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_download, "Tải cùng lúc",
                Prefs.dlParallel(this) + " file · file khác chờ đến lượt", null, false,
                () -> SettingsDialog.pickParallel(this, re)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_phone, "Bộ nhớ tạm cho video",
                Prefs.diskCacheGb(this) == 0 ? "Tắt" : Prefs.diskCacheGb(this) + " GB · dùng cho Tải tạm và xem offline",
                null, false, () -> SettingsDialog.pickDiskCache(this, re)));
        section("Tải từ trang web");
        g = group();
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_info, "Hỏi trước khi tải file từ trang web",
                "Tắt: trang bắt đầu tải là lưu luôn", Prefs.dlAskWeb(this), v -> Prefs.setDlAskWeb(this, v)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_play_circle, "yt-dlp (tải video YouTube và nhiều trang khác)",
                Ytdl.summary(this), null, false, () -> Ytdl.settings(this, re)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_extension, "ffmpeg",
                FfmpegInfo.summary(this), null, false, () -> FfmpegInfo.show(this)));
    }

    private void infoPage() {
        Runnable re = this::build;
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_image, "Lấy ảnh bìa, diễn viên",
                "Tìm metadata theo mã phim", Prefs.metadataOn(this), v -> Prefs.setMetadataOn(this, v)));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_translate, "Dịch sang tiếng Việt",
                "Tiêu đề và tag của phim lấy mới", Prefs.translateOn(this), v -> Prefs.setTranslateOn(this, v)));
        int missing = MetaMissing.count(this);
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_search, "Không tìm thấy: " + missing + " phim",
                missing == 0 ? "Phim nào lấy thông tin không được sẽ hiện ở đây"
                        : "Xem theo thư mục, thử lại, hoặc mở thư mục chứa phim", null, false,
                () -> MetaMissing.show(this, re)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_dns, "Tên miền JavBus (nguồn dự phòng)", Prefs.javbusHost(this),
                null, false, () -> SettingsDialog.editJavbus(this, re)));
        section("Danh sách phim của app");
        long scanned = getSharedPreferences("settings", MODE_PRIVATE).getLong("drive_scanned", 0);
        g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_refresh, "Quét lại cả PikPak",
                (scanned > 0 ? "Lần cuối " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ROOT)
                        .format(new java.util.Date(scanned)) : "Chưa quét") + " · app biết " + MovieIndex.size(this)
                        + " phim (cho Tìm kiếm và Xem gì hôm nay)", null, false, () -> {
                    if (!App.api(this).isLoggedIn()) { Toasts.show(this, "Hãy đăng nhập PikPak trước"); return; }
                    Toasts.show(this, "Đang quét PikPak… cứ dùng app bình thường");
                    int[] last = {0};
                    App.bg(() -> MovieIndex.scanDrive(this, App.api(this), n -> {
                        if (n - last[0] >= 50) { last[0] = n; Island.show("Đã quét " + n + " thư mục", true); }
                    }), n -> Island.show("Quét xong " + n + " thư mục · " + MovieIndex.size(this) + " phim", true),
                            e -> Toasts.show(this, "Quét chưa xong: " + App.errorText(e)));
                }));
    }

    private void webPage() {
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_search, "Tìm bằng DuckDuckGo",
                "Tắt: tìm bằng Google (mặc định)", Prefs.searchDdg(this), v -> Prefs.setSearchDdg(this, v)));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_block, "Chặn cửa sổ bật lên và chuyển hướng lạ",
                null, Prefs.adblockOn(this), v -> Prefs.setAdblockOn(this, v)));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_globe, "Trang web chạy dưới thanh dưới",
                "Thanh dưới của trình duyệt thành kính mờ, thấy trang phía sau, tự ẩn khi cuộn xuống. Tắt nếu trang bị che hoặc máy giật",
                Glass.webGlass(this), v -> Glass.setWebGlass(this, v)));
    }

    private void notifyPage() {
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_download, "Báo khi tải xong",
                "PikPak tải ngoại tuyến, qBittorrent trên NAS (kiểm tra khoảng 15 phút một lần)", Prefs.doneNotify(this), v -> {
                    Prefs.setDoneNotify(this, v);
                    DoneWorker.schedule(this);
                }));
        boolean free = batteryFree();
        boolean huawei = "HUAWEI".equalsIgnoreCase(android.os.Build.MANUFACTURER)
                || "HONOR".equalsIgnoreCase(android.os.Build.MANUFACTURER);
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_speed, "Cho chạy nền",
                (free ? "Đã cho phép: tải về và báo tin không bị máy dừng giữa chừng"
                        : "Máy đang tiết kiệm pin cho app nên tải về, báo tin có thể dừng khi tắt màn hình. Bấm để cho phép")
                        + (huawei ? "\nMáy Huawei: vào Pin > Khởi chạy ứng dụng > readerPM, chọn Quản lý thủ công và bật Chạy nền" : ""),
                null, false, free ? null : this::askBatteryFree));
    }

    private void lookPage() {
        LinearLayout g = group();
        g.addView(setPicker());
        String[] themes = {"Tối", "Sáng", "Theo máy"};
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_image, "Chế độ màu", themes[Glass.theme(this)], null, false,
                () -> choose("Chế độ màu", themes, Glass.theme(this), i -> Glass.setTheme(this, i))));
        section("Kính và chuyển động");
        String[] levels = {"Trong", "Vừa", "Đục"};
        g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_pip, "Độ trong của kính", levels[Glass.level(this)]
                        + " · thanh dưới, menu, bảng chọn", null, false,
                () -> choose("Độ trong của kính", levels, Glass.level(this), i -> { Glass.setLevel(this, i); recreate(); })));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_speed, "Làm mờ trực tiếp",
                "Tắt nếu máy bị giật: kính thành mờ đục, không thấy nội dung phía sau", Glass.enabled(this),
                v -> { Glass.setEnabled(this, v); recreate(); }));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_image, "Giao diện Fragma",
                Fragma.on(this) ? "Đang bật · " + fragmaParts() : "Đang tắt · giao diện cũ. Bấm để xem và bật",
                null, false, () -> openPage("fragma")));
    }

    private void accountPage() {
        LinearLayout g = group();
        PikPakApi api = App.api(this);
        if (api.isLoggedIn()) {
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_cloud, "PikPak", api.username(), null, false, null));
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_logout, "Đăng xuất", "Lần sau phải đăng nhập lại", null, true,
                    () -> ConfirmDialog.show(this, "Đăng xuất?", "Đăng xuất khỏi " + api.username() + ". Lần sau phải đăng nhập lại.", "Đăng xuất", () -> {
                        api.logout();
                        startActivity(new android.content.Intent(this, LoginActivity.class)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
                    })));
        } else Ui.addRow(this, g, Ui.row(this, R.drawable.ic_cloud, "Đăng nhập PikPak", null, null, false,
                () -> startActivity(new android.content.Intent(this, LoginActivity.class))));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_cloud, "TorBox",
                "Hiện TorBox trong bảng magnet, mục Torrent và nguồn của Thư viện. Tắt nếu không dùng", Prefs.torboxOn(this),
                v -> Prefs.setTorboxOn(this, v)));
        section("File đăng nhập");
        g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_lock, "Xuất file đăng nhập",
                "PikPak, Telegram API, NAS trong một file mã hoá", null, false,
                () -> startActivity(new android.content.Intent(this, CredActivity.class).putExtra("export", true))));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_key, "Nhập file đăng nhập",
                "Từ file .pkcred hoặc file JSON theo mẫu", null, false,
                () -> startActivity(new android.content.Intent(this, CredActivity.class))));
    }

    private void toolsPage() {
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_gauge, "Đo tốc độ",
                "PikPak, NAS, Telegram: xem trực tiếp được 720p, 1080p hay 4K", null, false,
                () -> startActivity(new android.content.Intent(this, SpeedTestActivity.class))));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_bug, "Log lỗi gần nhất", null, null, false,
                () -> SettingsDialog.lastCrash(this)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_info, "Nhật ký mạng",
                "Trình duyệt, tách gói và trình phát đã gọi máy chủ nào, kết quả ra sao", null, false, () -> NetLog.show(this)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_play_circle, "Nhật ký lỗi phát",
                "Phim không phát được vì sao, bộ giải mã nào, ở phút mấy", null, false, () -> PlayLog.show(this)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_globe, "WebView của máy",
                WebBrowserActivity.webviewVersion(this), null, false, null));
    }

    private static final String[] FRAGMA_TABS = {"Orbit", "Liquid", "Bubble"};

    /** The parts of "Giao diện Fragma" that are on, in a few words. */
    private String fragmaParts() {
        String[] names = {"thanh tab " + FRAGMA_TABS[Fragma.tabPick(this) - 1], "trình phát", "thư viện", "duyệt tệp", "đăng nhập"};
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            if (!Fragma.partPref(this, i)) continue;
            if (b.length() > 0) b.append(", ");
            b.append(names[i]);
        }
        return b.length() == 0 ? "chưa chọn phần nào" : b.toString();
    }

    /**
     * "Giao diện > Giao diện Fragma": one switch for the whole look, then each part on its own. Off is the app as
     * before; nothing is lost either way, and each screen takes the new look the next time it is shown.
     */
    private void fragmaPage() {
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_image, "Bật giao diện Fragma",
                "Tắt là giao diện cũ, y như trước. Đổi qua lại lúc nào cũng được, không mất gì",
                Fragma.on(this), v -> { Fragma.setOn(this, v); build(); }));
        if (!Fragma.on(this)) {
            note("Lấy kiểu dáng và chuyển động từ bộ mẫu Fragma UI (mã nguồn mở, giấy phép MIT), làm lại cho Android: "
                    + "thanh tab, nút trình phát và thanh tua có mốc chương, kệ phim xoay như cuộn phim, "
                    + "danh sách tệp kiểu cây thư mục, màn đăng nhập PikPak và ô nhập mã Telegram. Màu theo bộ màu đang dùng.");
            return;
        }
        section("Từng phần");
        g = group();
        String[] subs = {
                "Kiểu đang chọn: " + FRAGMA_TABS[Fragma.tabPick(this) - 1],
                "Nút điều khiển tròn trên nền kính, nút phát nổi bật; thanh chương phía trên thanh tua (VLC, phim có chương)",
                "Hàng Tiếp tục xem, Danh sách của tôi thành kệ phim xoay như cuộn phim, vuốt để lướt",
                "Thư mục PikPak, NAS: hàng kính bo tròn, icon thư mục trong ô màu, mũi tên vào thư mục",
                "Màn đăng nhập PikPak kiểu bầu trời đêm; ô nhập mã đăng nhập Telegram phát sáng"};
        String[] titles = {"Thanh tab", "Trình phát", "Thư viện phim", "Duyệt tệp", "Đăng nhập"};
        int[] icons = {R.drawable.ic_library, R.drawable.ic_play_circle, R.drawable.ic_star, R.drawable.ic_folder, R.drawable.ic_key};
        for (int i = 0; i < titles.length; i++) {
            final int part = i;
            Ui.addRow(this, g, Ui.switchRow(this, icons[i], titles[i], subs[i], Fragma.partPref(this, i),
                    v -> { Fragma.setPart(this, part, v); build(); }));
        }
        if (Fragma.partPref(this, Fragma.TABS)) {
            section("Kiểu thanh tab");
            g = group();
            String[] why = {"Tab đang chọn nở thành viên màu có chữ, tab khác chỉ có icon",
                    "Bong bóng kính trượt theo tab, nảy nhẹ, chữ luôn hiện",
                    "Tab đang chọn nổi lên thành ô màu, chữ hiện bên dưới"};
            for (int i = 0; i < FRAGMA_TABS.length; i++) {
                final int style = i + 1;
                Ui.addRow(this, g, Ui.row(this, Fragma.tabPick(this) == style ? R.drawable.ic_check_circle : R.drawable.ic_check_circle_outline,
                        FRAGMA_TABS[i], why[i], null, false, () -> {
                            // no bar on this sub-page: the new look shows when going back (calling NavBar here
                            // put the bar over the page's rows)
                            Fragma.setTabPick(this, style);
                            build();
                        }));
            }
        }
        note("Màu lấy theo bộ màu đang dùng (kỳ lân, phượng hoàng, rồng biển; sáng hoặc tối). Máy tắt hiệu ứng "
                + "chuyển động thì các phần này cũng đứng yên. Nguồn: Fragma UI (MIT), ghi trong Giới thiệu.");
    }

    /** "Duyệt web > Chặn quảng cáo": lists, rules, AdGuard DNS. */
    private void adblockPage() {
        section("Bộ lọc");
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_shield, "Bộ lọc quảng cáo",
                WebAdBlock.summary(this) + " · bấm để cập nhật ngay", null, false, () -> {
                    Toasts.show(this, "Đang tải bộ lọc…");
                    App.bg(WebAdBlock.EXEC, () -> WebAdBlock.update(getApplicationContext()),
                            n -> Toasts.show(this, "Đã cập nhật " + n + " danh sách lọc"),
                            e -> Toasts.show(this, "Cập nhật chưa được: " + App.errorText(e)));
                }));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_shield, "Chọn danh sách lọc",
                WebAdBlock.pickedNames(this), null, false, () -> WebAdBlockUi.listsSheet(this, this::recreate)));
        int custom = WebAdBlock.customList(this).size();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_link, "Danh sách lọc bằng link",
                custom == 0 ? "Chưa có" : custom + " link", null, false,
                () -> WebAdBlockUi.customDialog(this, this::recreate)));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_edit, "Quy tắc riêng",
                "Quy tắc kiểu uBlock và các phần tử đã ẩn trên trang", null, false,
                () -> WebAdBlockUi.rulesDialog(this, this::recreate)));

        section("Thêm");
        g = group();
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_visibility_off, "Tự nhận biết banner quảng cáo",
                "Ẩn banner mà danh sách lọc chưa có: khung nổi giữa trang, thanh dính đáy, ảnh dẫn sang trang khác, banner nhà cái. "
                        + "Trang nào bị ẩn nhầm thì tắt riêng ở nút khiên",
                WebAdBlock.bannersOn(this), v -> WebAdBlock.setBannersOn(this, v)));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_shield, "DNS AdGuard",
                "Thêm danh sách tên miền quảng cáo của DNS AdGuard vào bộ chặn",
                Prefs.adguardDns(this), v -> {
                    Prefs.setAdguardDns(this, v);
                    WebAdBlockUi.rebuild(this, null);
                }));
    }

    /** "Duyệt web > Mạng và DNS": packet splitting, DNS for WebView, ISP-block workaround. */
    private void netPage() {
        LinearLayout g;
        if (WebFrag.supported()) {
            section("Tách gói");
            g = group();
            Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_globe, "Tách gói để qua chặn tên trang",
                    "Nhà mạng chặn theo tên trang (lỗi connection reset): WebView đi qua proxy nhỏ trên máy, gói đầu được tách nhỏ",
                    Prefs.webFrag(this), v -> {
                        Prefs.setWebFrag(this, v);
                        WebFrag.apply(this, null);
                    }));
            String[] modes = WebFrag.MODE_NAMES;
            int curMode = java.util.Arrays.asList(WebFrag.MODES).indexOf(Prefs.webFragMode(this));
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_edit, "Cách tách gói", WebFrag.modeName(this), null, false,
                    () -> choose("Cách tách gói", modes, Math.max(0, curMode), i -> {
                        Prefs.setWebFragMode(this, WebFrag.MODES[i]);
                        recreate();
                    })));
        }

        section("DNS");
        g = group();
        WebDoh.Provider dns = WebDoh.provider(this);
        String[] names = new String[WebDoh.DNS.length];
        int cur = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = WebDoh.DNS[i].name + " · " + WebDoh.DNS[i].note;
            if (WebDoh.DNS[i] == dns) cur = i;
        }
        final int curDns = cur;
        String nextId = Prefs.nextDnsId(this).trim();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_dns, "DNS cho WebView",
                dns.name + " · " + dns.note + (dns.id.equals("nextdns") ? (nextId.isEmpty() ? " · chưa có ID" : " · ID " + nextId) : ""),
                null, false, () -> choose("DNS cho WebView", names, curDns, i -> {
                    WebDoh.Provider p = WebDoh.DNS[i];
                    Prefs.setWebDns(this, p.id);
                    WebDoh.reset();
                    if (p.id.equals("nextdns")) nextDnsDialog(); else recreate();
                })));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_globe, "Dùng DNS này cho mọi trang (thử)",
                "Tắt: chỉ trang bị nhà mạng chặn mới đi qua DNS này. Bật: mọi trang, trừ đăng nhập và gửi biểu mẫu",
                Prefs.webDnsAll(this), v -> Prefs.setWebDnsAll(this, v)));

        section("Vượt chặn");
        g = group();
        int doh = WebDoh.count(this);
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_globe, "Tự vượt chặn của nhà mạng",
                "Trang bị nhà mạng chặn (lỗi connection refused) được tải lại qua DNS ở trên"
                        + (doh > 0 ? "\nĐang đi vòng: " + doh + " trang" : ""),
                Prefs.webDohOn(this), v -> Prefs.setWebDohOn(this, v)));
        if (doh > 0)
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_refresh, "Xóa danh sách trang đi vòng",
                    "Các trang sẽ tải thẳng lại, bị chặn thì tự thêm lại", null, false, () -> {
                        WebDoh.clear(this);
                        recreate();
                    }));
    }

    // ---- on-device AI subtitles -------------------------------------------------------------

    private static String pageTitle(String p) {
        switch (p) {
            case "adblock": return "Chặn quảng cáo";
            case "fragma": return "Giao diện Fragma";
            case "net": return "Mạng và DNS";
            case "subs": return "Phụ đề";
            case "sub_pikpak": return "Phụ đề AI của PikPak";
            case "sub_local": case "autosub": return "Phụ đề AI trên máy";
            case "sub_translate": return "Dịch phụ đề";
            case "down": return "Tải về";
            case "info": return "Thông tin phim";
            case "web": return "Trình duyệt";
            case "notify": return "Thông báo và chạy nền";
            case "look": return "Giao diện";
            case "account": return "Tài khoản";
            case "tools": return "Công cụ";
            case "model:tiny": return "TinyASR";
            case "model:moon": return "Moonshine";
            default:
        }
        if (!p.startsWith("model:")) return "Cài đặt";
        ModelPack m = pack(p.substring(6));
        return m == null ? "Mô hình" : m.shortTitle();
    }

    private static ModelPack pack(String id) {
        for (ModelPack m : ModelPack.ALL) if (m.id.equals(id)) return m;
        return null;
    }

    // ------------------------------------------------------------------ Phụ đề (one entry, sub-pages)

    private ModelPack.Listener modelListen;
    private long modelShown;
    /** This page is the one on the screen. */
    private boolean shown;

    /** Rebuilds the page while a model downloads, and says when it is done or failed. */
    private void listenModels() {
        if (modelListen != null) return;
        modelListen = (got, total, done, error) -> {
            if (!shown) return;         // a page under this one: it is built again when it comes back
            long now = System.currentTimeMillis();
            if (!done && error == null && now - modelShown < 700) return;
            modelShown = now;
            if (done) Toasts.show(this, "Đã tải xong mô hình");
            else if (error != null) Toasts.show(this, "Chưa tải được mô hình: " + error);
            if (!isFinishing()) build();
        };
        for (ModelPack m : ModelPack.ALL) m.listen(modelListen);
        ModelNews.check(this, () -> { if (shown && !isFinishing()) build(); });
    }

    private void note(String text) {
        TextView t = Ui.text(this, text, 13, getColor(R.color.text2));
        t.setPadding(Ui.dp(this, 28), Ui.dp(this, 12), Ui.dp(this, 24), 0);
        box.addView(t);
    }

    private void subsPage() {
        listenModels();
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_cloud, "Phụ đề AI của PikPak",
                "PikPak nghe và viết phụ đề trên máy chủ · tài khoản Premium", null, false, () -> openPage("sub_pikpak")));
        String waiting = ModelNews.waiting(this);
        int have = 0;
        for (ModelPack m : ModelPack.ALL) if (m.ready(this)) have++;
        String asr = "nghe bằng " + earName() + " · " + have + " mô hình" + (waiting.isEmpty() ? "" : " · có bản mới: " + waiting);
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_subtitles, "Phụ đề AI trên máy",
                "Máy tự nghe tiếng phim, không cần PikPak · " + asr, null, false, () -> openPage("sub_local")));
        String tr = LocalMt.groqChosen(this) ? "Dịch bằng Groq · " + (Groq.hasKey(this) ? Groq.model(this) : "chưa có khoá")
                : LocalMt.chosen(this)
                ? "Dịch trên máy bằng Hy-MT3 · " + (ModelPack.HYMT.ready(this) ? "đã tải" : "chưa tải")
                : "Dịch bằng Gemini · " + (Gemini.hasKey(this) ? "có khoá" : "chưa có khoá")
                        + (Groq.hasKey(this) ? " · Groq dự phòng" : "");
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_translate, "Dịch phụ đề", tr, null, false,
                () -> openPage("sub_translate")));
        boolean all = LocalFilesActivity.allFiles(this);
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_folder, "Thư mục phụ đề",
                (LocalSubs.inDownload(this) ? LocalSubs.SHOWN : "Trong bộ nhớ riêng của app (máy chưa cho ghi vào Tải xuống)")
                        + " · " + LocalSubs.count(this) + " file · bấm để mở", null, false,
                () -> startActivity(new android.content.Intent(this, LocalFilesActivity.class)
                        .putExtra("dir", LocalSubs.dir(this).getAbsolutePath())
                        .putExtra("title", "Thư mục phụ đề"))));
        if (!all) Ui.addRow(this, g, Ui.row(this, R.drawable.ic_key, "Cấp quyền đọc file",
                "Để app thấy cả file phụ đề anh tự chép vào thư mục trên", null, false, () -> LocalFilesActivity.openAllFiles(this)));
        note("Mở phim là trình phát tự lấy phụ đề trong thư mục này theo mã phim hoặc tên phim. File .srt, .ass, .vtt anh tự chép vào "
                + "cũng dùng được: đặt tên có mã phim (HMN-637 abc.srt) hoặc trùng tên phim.");
        note("Trong trình phát (ExoPlayer hoặc VLC) bấm nút AI để bật: \"PikPak dịch sang tiếng Việt\" dùng máy chủ PikPak, "
                + "\"Máy dịch sang tiếng Việt\" dùng mô hình đã tải ở đây.");
    }

    private void subPikpakPage() {
        note("PikPak nghe tiếng phim trên máy chủ của PikPak rồi gửi phụ đề về, dịch được sang tiếng Việt hoặc tiếng Anh. "
                + "Cần tài khoản PikPak Premium; mỗi tháng có hạn mức theo phút, trình phát hiện phần còn lại khi bật.");
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_play, "Cách bật",
                "Mở một phim trong PikPak, bấm nút AI, chọn PikPak dịch sang tiếng Việt; giữ tiếng gốc hoặc dịch tiếng Anh thì ở mục Thêm",
                null, false, null));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_info, "Dữ liệu mạng",
                "Gửi tiếng phim lên PikPak khoảng 115 MB mỗi giờ phim · chỉ dùng cho phim trong PikPak", null, false, null));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_subtitles, "Không có Premium?",
                "Dùng Phụ đề AI trên máy: nghe ngay trên điện thoại, không tốn hạn mức", null, false,
                () -> openPage("sub_local")));
    }

    private String updateText(ModelPack m, ModelPack.Edition next) {
        String on = m.version(this);
        return (on.isEmpty() ? "" : "Đang dùng " + on + " · ") + "tải " + next.downloadSize + (next.note.isEmpty() ? "" : " · " + next.note)
                + " · bản cũ vẫn dùng được tới khi tải xong";
    }

    /** Download / stop and delete rows of one model. */
    private void modelRows(LinearLayout g, ModelPack m, String deleteNote) {
        boolean ready = m.ready(this), busy = m.downloading();
        Ui.addRow(this, g, Ui.row(this, busy ? R.drawable.ic_close : R.drawable.ic_download,
                busy ? "Dừng tải " + m.title : ready ? m.title : "Tải " + m.title,
                m.summary(this) + " · " + m.use, null, false,
                ready && !busy ? null : () -> {
                    if (m.downloading()) m.cancel();
                    else m.download(this);
                    build();
                }));
        ModelPack.Edition next = busy ? null : m.update(this);
        if (next != null) Ui.addRow(this, g, Ui.row(this, R.drawable.ic_refresh, "Cập nhật " + m.shortTitle() + " lên " + next.name,
                updateText(m, next), null, false, () -> { m.download(this); build(); }));
        long disk = m.onDisk(this);
        if (ready || disk > 0)
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_delete, "Xoá " + m.title,
                    "Trả lại " + App.humanSize(disk) + " · cần thì tải lại", null, true, () ->
                    new androidx.appcompat.app.AlertDialog.Builder(this)
                            .setTitle("Xoá " + m.title + "?")
                            .setMessage(deleteNote)
                            .setPositiveButton("Xoá", (d, w) -> { m.delete(this); build(); })
                            .setNegativeButton("Thôi", null)
                            .show()));
    }

    private String earName() {
        switch (AutoSub.picked(this)) {
            case "haas": return "Haas-ja";
            case "nano": return "Cohere Nano";
            case "tiny": return "TinyASR";
            case "qwen3": return "Qwen3-ASR";
            default: return "Tự chọn";
        }
    }

    /** What hears the films, what translates, one row a model (Sơn 31/12/2026); a model's own page has the rest. */
    private void subLocalPage() {
        listenModels();
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_audio, "Máy nghe bằng", AutoSub.picked(this).isEmpty()
                ? "SenseVoice nhận tiếng phim, rồi đổi bộ hợp nhất đã tải" : "tiny".equals(AutoSub.picked(this)) ? AutoSubUi.tinyNames(this) + " · phim tiếng khác thì tự chọn"
                : "haas".equals(AutoSub.picked(this)) ? "Chỉ nghe được phim tiếng Nhật" : "Cho mọi phim", earName(), false, this::pickEar));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_translate, "Dịch bằng", null,
                LocalMt.chosen(this) ? "Hy-MT3" : LocalMt.cloudName(this), false, () -> openPage("sub_translate")));

        newsLine();
        // as on the iPhone: what is here first, then what can be downloaded
        for (int here = 1; here >= 0; here--) {
            g = null;
            for (Object[] r : MODEL_ROWS) {
                ModelPack[] all = (ModelPack[]) r[0];
                boolean any = false;
                for (ModelPack m : all) any |= m.ready(this);
                if (any != (here == 1)) continue;
                if (g == null) {
                    section(here == 1 ? "Đã tải" : "Chưa tải");
                    g = group();
                }
                String use = (String) r[2];
                if (all.length > 1) familyRow(g, (String) r[1], use, all == MOON ? "moon" : "tiny", all);
                else modelRow(g, all[0], (String) r[1], all[0] == ModelPack.DENOISE && any && Prefs.aiDenoise(this) ? use + " · đang bật" : use);
            }
        }
        section("Bộ nhớ");
        g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_folder, "Mở thư mục mô hình",
                App.humanSize(ModelPack.allOnDisk(this)) + " · gỡ app thì thư mục này cũng bị xoá", null, false,
                () -> startActivity(new android.content.Intent(this, LocalFilesActivity.class)
                        .putExtra("dir", ModelPack.root(this).getAbsolutePath())
                        .putExtra("title", "Thư mục mô hình"))));

        section("Cách nghe");
        g = group();
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_visibility_off, "Bỏ dòng chỉ có tiếng rên, thở",
                "Phim tiếng Nhật: dòng không có lời nói (ああ、んっ…) không hiện và không tốn lượt dịch · áp dụng cho phần nghe từ lúc này",
                Prefs.aiSkipSounds(this), v -> Prefs.setAiSkipSounds(this, v)));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_globe, "Nghe trước phim web",
                "Phim trên trang web (HLS): tải trước tiếng tối đa 20 phút từ bản nhẹ nhất để dịch kịp · tốn thêm dữ liệu mạng, nên tắt khi xem bằng 4G",
                Prefs.aiWebAhead(this), v -> Prefs.setAiWebAhead(this, v)));
        Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_timer, "Chờ phụ đề",
                "Lúc bật dịch hoặc tua tới đoạn chưa nghe, phim tạm dừng tới khi có sẵn khoảng 1 phút câu (có nút Xem luôn)",
                Prefs.aiWait(this), v -> Prefs.setAiWait(this, v)));
        note("Máy tự nghe tiếng phim và viết phụ đề, không cần PikPak. Phim trên máy, NAS, Telegram, torrent được nghe "
                + "trước hình nên câu có sẵn khi tới; phim PikPak và phim web (HLS) cũng nghe trước tối đa 20 phút. Luồng phát trực tiếp "
                + "hay trang không cho đọc trước thì câu hiện sau lời nói một chút.");
    }

    private static final ModelPack[] MOON = {ModelPack.MOON_JA, ModelPack.MOON_KO, ModelPack.MOON_ZH, ModelPack.MOON_VI};

    private void pickEar() {
        String one = AutoSub.picked(this);
        String[] ids = {"auto", "haas", "nano", "tiny", "qwen3"};
        String[] names = {"Tự chọn theo tiếng của phim", "Haas-ja (chỉ phim tiếng Nhật)", "Cohere Nano cho mọi phim", "TinyASR (các tiếng đã tải)",
                "Qwen3-ASR cho mọi phim"};
        boolean[] have = {true, ModelPack.HAAS.ready(this), ModelPack.NANO.ready(this), ModelPack.anyTiny(this), ModelPack.QWEN3.ready(this)};
        for (int i = 0; i < names.length; i++) if (!have[i]) names[i] += " · chưa tải";
        int at = Math.max(0, java.util.Arrays.asList(ids).indexOf(one));
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Máy nghe bằng")
                .setSingleChoiceItems(names, at, (d, w) -> {
                    d.dismiss();
                    if (have[w]) { Prefs.setAiAsr(this, ids[w]); build(); }
                    else openPage("model:" + ids[w]);       // to download it
                })
                .setNegativeButton("Thôi", null).show();
    }

    /** Models, name, what for: the rows of "Phụ đề AI trên máy". */
    private static final Object[][] MODEL_ROWS = {
            {new ModelPack[]{ModelPack.HAAS}, "Haas-ja", "Phim tiếng Nhật"},
            {new ModelPack[]{ModelPack.SENSEVOICE}, "SenseVoice", "Trung, Anh, Nhật, Hàn, Quảng Đông"},
            {new ModelPack[]{ModelPack.VIET}, "Zipformer", "Phim nói tiếng Việt"},
            {new ModelPack[]{ModelPack.PARAKEET}, "Parakeet", "Phim tiếng Anh, châu Âu"},
            {new ModelPack[]{ModelPack.NANO}, "Cohere Nano", "14 thứ tiếng, có dấu câu"},
            {new ModelPack[]{ModelPack.QWEN3}, "Qwen3-ASR", "30 thứ tiếng, chậm hơn"},
            {ModelPack.TINY, "TinyASR", "Rất nhẹ, mỗi tiếng một gói"},
            {MOON, "Moonshine", "Nghe nhanh khi xem trực tiếp"},
            {new ModelPack[]{ModelPack.DENOISE}, "Lọc nhạc nền", "Lọc nhạc nền trước khi nghe"},
            {new ModelPack[]{ModelPack.HYMT}, "Hy-MT3", "Dịch không cần mạng"},
    };

    /** The list of new editions: asked for once when this page opens; "" before the first answer. */
    private String newsText = "";
    private boolean newsAsked, newsAsking;

    /** "Các mô hình đã tải đều là bản mới nhất" and the button to ask again. */
    private void newsLine() {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
        line.setPadding(Ui.dp(this, 28), Ui.dp(this, 14), Ui.dp(this, 22), 0);
        TextView t = Ui.text(this, "", 13, getColor(R.color.text2));
        line.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView b = pill("Kiểm tra bản mới", getColor(R.color.stroke), getColor(R.color.text));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
        bl.setMarginStart(Ui.dp(this, 12));
        line.addView(b, bl);
        box.addView(line);
        Runnable say = () -> {
            t.setText(newsAsking ? "Đang hỏi bản mới…" : newsText);
            b.setEnabled(!newsAsking);
            b.setAlpha(newsAsking ? 0.5f : 1f);
        };
        b.setOnClickListener(v -> { askNews(); say.run(); });
        if (!newsAsked) askNews();
        say.run();
    }

    private void askNews() {
        if (newsAsking) return;
        newsAsked = newsAsking = true;
        ModelNews.ask(this, (ok, news) -> {
            newsAsking = false;
            String w = ModelNews.waiting(this);
            newsText = !ok ? "Chưa hỏi được, anh kiểm tra mạng rồi thử lại."
                    : w.isEmpty() ? "Các mô hình đã tải đều là bản mới nhất." : "Có bản mới: " + w;
            if (!isFinishing()) build();
        });
    }

    /** A small round button. */
    private TextView pill(String text, int back, int ink) {
        TextView b = Ui.text(this, text, 13, ink);
        b.setGravity(android.view.Gravity.CENTER);
        b.setMinHeight(Ui.dp(this, 36));
        b.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(back);
        bg.setCornerRadius(Ui.dp(this, 18));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33FFFFFF), bg, null));
        return b;
    }

    /** The row's end becomes "Cập nhật": it downloads at once, the rest of the row opens the page. */
    private void updateButton(LinearLayout row, ModelPack[] all) {
        TextView b = pill("Cập nhật", getColor(R.color.accent), getColor(R.color.on_accent));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(Ui.dp(this, 10));
        row.addView(b, lp);
        b.setOnClickListener(v -> {
            for (ModelPack m : all) if (!m.downloading() && m.update(this) != null) m.download(this);
            build();
        });
    }

    /** One model in one row: what for, and how it stands. */
    private void modelRow(LinearLayout g, ModelPack m, String name, String use) {
        boolean ready = m.ready(this), busy = m.downloading();
        boolean news = !busy && m.update(this) != null;
        String v = m.version(this);
        LinearLayout row = Ui.row(this, m == ModelPack.HYMT ? R.drawable.ic_translate : R.drawable.ic_audio, v.isEmpty() ? name : name + " " + v,
                busy ? m.summary(this) : use, news ? null : busy ? "Đang tải" : ready ? "Đã tải" : m.onDisk(this) > 0 ? "Tải dở" : m.shortSize(), false,
                () -> openPage("model:" + m.id));
        if (news) updateButton(row, new ModelPack[]{m});
        Ui.addRow(this, g, row);
    }

    private void familyRow(LinearLayout g, String name, String use, String page, ModelPack[] all) {
        int have = 0;
        ModelPack busy = null;
        boolean news = false;
        for (ModelPack m : all) {
            if (m.ready(this)) have++;
            if (m.downloading()) busy = m;
            else if (m.update(this) != null) news = true;
        }
        news &= busy == null;
        LinearLayout row = Ui.row(this, R.drawable.ic_audio, name, busy != null ? busy.title + " · " + busy.summary(this) : use,
                news ? null : busy != null ? "Đang tải" : have + "/" + all.length + " gói", false, () -> openPage("model:" + page));
        if (news) updateButton(row, all);
        Ui.addRow(this, g, row);
    }

    /** One model (or a family of small ones): download, update, delete, and what it is. */
    private void modelPage(String id) {
        listenModels();
        LinearLayout g = group();
        if (id.equals("tiny")) {
            for (ModelPack mp : ModelPack.TINY)
                modelRows(g, mp, "Phim tiếng này sẽ quay về cách Tự chọn. Câu TinyASR đã nghe của các phim vẫn giữ.");
            note((TinyAsr.available() ? "" : "Bản app này thiếu bộ chạy TinyASR, tải về cũng chưa dùng được. ")
                + "TinyASR của Telegram, giấy phép Apache 2.0. Viết có dấu câu, tốn khoảng 100 MB bộ nhớ, và viết đúng tên theo Bảng tên "
                + "riêng của phim. Tải gói của tiếng cần nghe rồi chọn TinyASR ở Máy nghe bằng: nó tự nhận ra phim nói tiếng gì sau vài "
                + "câu, không cần SenseVoice. Phim Nhật thì Haas-ja vẫn đúng hơn.");
            return;
        }
        if (id.equals("moon")) {
            for (ModelPack mp : MOON)
                modelRows(g, mp, "Phim tiếng này khi xem trực tiếp sẽ quay lại nghe bằng SenseVoice (hoặc Zipformer).");
            note("Mô hình rất nhỏ, mỗi tiếng một mô hình. Chỉ dùng khi phim nghe trong lúc phát (phim web, PikPak không đọc trước được), "
                + "để câu hiện sớm hơn. Moonshine của Moonshine AI; mô hình không phải tiếng Anh theo Moonshine Community License, "
                + "chỉ dùng riêng, không thương mại.");
            return;
        }
        ModelPack m = pack(id);
        if (m == null) { finish(); return; }
        if (m == ModelPack.VIET) {
            modelRows(g, m, "Mục Phim tiếng Việt sẽ không chạy cho đến khi tải lại. Câu đã nghe của các phim vẫn giữ.");
        } else if (m == ModelPack.SENSEVOICE) {
            modelRows(g, m, "tiny".equals(AutoSub.picked(this)) ? "Anh đang chọn TinyASR nên không cần SenseVoice; "
                + "chỉ khi quay về Tự chọn mới phải tải lại." : "Phụ đề tiếng gốc và dịch sẽ không chạy cho đến khi tải lại. Câu đã nghe của các phim vẫn giữ.");
            note("Nhận ra phim nói tiếng gì, và nghe các tiếng Trung, Anh, Nhật, Hàn, Quảng Đông. Tự chọn cần có mô hình này.");
        } else if (m == ModelPack.PARAKEET) {
            modelRows(g, m, "Phim tiếng Anh và châu Âu sẽ quay lại nghe bằng SenseVoice. Câu đã nghe của các phim vẫn giữ.");
            note("Có Parakeet thì khi SenseVoice nhận ra phim nói tiếng Anh (khoảng 12 câu đầu), hoặc bản âm thanh ghi tiếng "
                + "Pháp, Đức, Tây Ban Nha, Nga… thì app tự chuyển sang Parakeet và nghe lại từ chỗ đang xem. Cần SenseVoice "
                + "để tìm đoạn có tiếng nói. Parakeet Ultra của Moondream (dựa trên Parakeet v3 của NVIDIA), giấy phép CC BY 4.0, "
                + "tải từ GitHub của anh (readerPM-Public-APK).");
        } else if (m == ModelPack.HAAS) {
            modelRows(g, m, "Phim tiếng Nhật sẽ quay lại nghe bằng SenseVoice. Câu đã nghe của các phim vẫn giữ.");
            note("Có Haas-ja thì khi SenseVoice nhận ra phim nói tiếng Nhật, app tự chuyển sang Haas-ja và nghe lại từ chỗ đang xem "
                + "(như Parakeet với tiếng Anh). Hoặc chọn thẳng Haas-ja ở Máy nghe bằng, khi đó phim nào cũng được nghe như "
                + "tiếng Nhật và không cần SenseVoice. Haas-ja của Third Intelligence, giấy phép Apache 2.0.");
        } else if (m == ModelPack.NANO) {
            modelRows(g, m, "Máy nghe sẽ quay về Tự chọn. Câu Cohere Nano đã nghe của các phim vẫn giữ.");
            note("Cohere Transcribe 2.0 Nano (Cohere Labs; Apache 2.0) nghe tiếng Việt, Anh, Nhật, Hàn, Trung, Pháp, Đức, Tây Ban Nha, "
                + "Ý, Bồ Đào Nha, Hà Lan, Ba Lan, Hy Lạp, Ả Rập, tự nhận ra tiếng và viết có dấu câu. Nhanh hơn, tốn ít bộ nhớ hơn "
                + "Qwen3-ASR; tiếng Trung thì Qwen3-ASR nhỉnh hơn.");
        } else if (m == ModelPack.QWEN3) {
            modelRows(g, m, "Máy nghe sẽ quay về Tự chọn. Câu Qwen3-ASR đã nghe của các phim vẫn giữ.");
            note("Qwen3-ASR (Qwen, Alibaba; Apache 2.0) nghe 30 thứ tiếng trong một mô hình, tự nhận ra tiếng, nghe tốt cả lời có nhạc "
                + "nền. Nặng và chậm hơn SenseVoice nên hợp với phim nghe trước (phim trên máy, NAS, PikPak); câu nghe bằng Qwen3-ASR "
                + "lưu riêng để so với SenseVoice.");
        } else if (m == ModelPack.DENOISE) {
            modelRows(g, m, "Lời nói sẽ được nghe như cũ, không lọc.");
            Ui.addRow(this, g, Ui.switchRow(this, R.drawable.ic_audio, "Lọc trước khi nghe",
                "Bỏ tiếng ồn và bớt nhạc nền khỏi từng câu trước khi máy nghe · tốn thêm chút pin",
                Prefs.aiDenoise(this), v -> Prefs.setAiDenoise(this, v)));
            note("DPDFNet của Ceva, giấy phép Apache 2.0. Có ích với phim hành động, phim nhiều nhạc; phim thoại yên tĩnh thì không cần.");
        } else if (m == ModelPack.HYMT) {
            modelRows(g, m, "Dịch trên máy sẽ không chạy cho đến khi tải lại. Câu đã dịch của các phim vẫn giữ.");
            note("Hy-MT3 1.8B của Tencent (giấy phép Apache 2.0), bản nén 4-bit, chạy bằng llama.cpp. Tải từ GitHub của anh "
                + "(readerPM-Public-APK), kèm giấy phép.");
        } else modelRows(g, m, "Cần thì tải lại.");
    }

    private void subTranslatePage() {
        listenModels();
        boolean local = LocalMt.chosen(this);
        String eng = LocalMt.engine(this);
        section("Dịch bằng");
        LinearLayout g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_cloud, "Gemini (khoá của anh)",
                "Nhanh, dịch 50 câu mỗi lần · cần mạng và khoá Google AI Studio", "gemini".equals(eng) ? "Đang dùng" : null, false, () -> {
                    LocalMt.setEngine(this, "gemini");
                    build();
                }));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_cloud, "Groq (khoá của anh)",
                "Rất nhanh · cần mạng và khoá Groq (dán ở mục Groq bên dưới)", "groq".equals(eng) ? "Đang dùng" : null, false, () -> {
                    LocalMt.setEngine(this, "groq");
                    if (!Groq.hasKey(this)) Toasts.show(this, "Dán khoá Groq ở mục Groq bên dưới");
                    build();
                }));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_phone, "Trên máy (Hy-MT3)",
                "Không cần mạng, không tốn lượt · chậm hơn, dùng nhiều pin", local ? "Đang dùng" : null, false, () -> {
                    LocalMt.setEngine(this, "local");
                    if (!ModelPack.HYMT.ready(this) && !ModelPack.HYMT.downloading())
                        Toasts.show(this, "Cần tải Hy-MT3 ở dòng bên dưới (nên dùng Wi-Fi)");
                    build();
                }));

        g = group();
        modelRow(g, ModelPack.HYMT, "Hy-MT3", "Mô hình dịch trên máy");

        section("Dịch bằng Gemini");
        g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_key, "Khoá API Gemini",
                Gemini.hasKey(this) ? "Đã lưu " + Gemini.keyHint(this)
                        + (Gemini.model(this).isEmpty() ? "" : " · đang dùng " + Gemini.model(this))
                        : "Chưa có · lấy miễn phí ở aistudio.google.com/apikey", null, false, this::geminiKeyDialog));
        if (Gemini.hasKey(this))
            Ui.addRow(this, g, Ui.row(this, R.drawable.ic_check_circle_outline, "Thử khoá",
                    "Hỏi Google các mô hình miễn phí khoá dùng được, xếp thứ tự tự đổi khi hết lượt", null, false, () -> {
                        Toasts.show(this, "Đang thử khoá…");
                        App.bg(() -> Gemini.pickModel(this),
                                m -> { Toasts.show(this, "Khoá dùng được · thứ tự: " + m); build(); },
                                e -> Toasts.show(this, "Khoá chưa dùng được: " + App.errorText(e)));
                    }));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_info, "Lượt gọi hôm nay (tổng " + Gemini.perDayTotal(this) + " lượt)",
                Gemini.usageText(this) + " Phim trên máy dịch mỗi lần 50 câu; phim xem qua mạng dịch theo từng đoạn vài giây nên tốn lượt hơn.",
                null, false, null));

        section(LocalMt.groqChosen(this) ? "Dịch bằng Groq" : "Groq (đang dự phòng cho Gemini)");
        g = group();
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_key, "Khoá API Groq",
                Groq.hasKey(this) ? "Đã lưu " + Groq.keyHint(this) + " · hôm nay " + Groq.usedToday(this) + " lần"
                        + (Groq.outToday(this) ? " (hết lượt)" : "")
                        : "Chưa có · lấy miễn phí ở console.groq.com/keys", null, false, this::groqKeyDialog));
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_translate, "Mô hình Groq", Groq.model(this), null, false, () -> {
            String[] ms = Groq.MODELS;
            String[] labels = {"openai/gpt-oss-120b (mặc định)", "qwen/qwen3.8-27b"};
            int cur = java.util.Arrays.asList(ms).indexOf(Groq.model(this));
            new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Mô hình Groq")
                    .setSingleChoiceItems(labels, cur, (d, w) -> { Groq.setModel(this, ms[w]); d.dismiss(); build(); })
                    .setNegativeButton("Thôi", null).show();
        }));
        note("Bộ dịch đang chọn hết lượt trong ngày (hoặc từ chối khoá) thì tự dịch tiếp bằng bộ kia nếu có khoá; cả hai cùng hết thì hiện tiếng gốc. "
                + "Không cần chạy lệnh curl trên trang Groq, chỉ cần dán khoá vào đây.");
    }

    private void groqKeyDialog() {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        e.setHint("gsk_…");
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        f.setPadding(pad, pad / 2, pad, 0);
        f.addView(e);
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Khoá API Groq")
                .setMessage("Dán khoá tạo ở console.groq.com. Khoá được mã hoá và chỉ lưu trên máy này. Để trống rồi Lưu để xoá khoá.")
                .setView(f)
                .setPositiveButton("Lưu", (d, w) -> {
                    Groq.setKey(this, e.getText().toString().trim());
                    build();
                    if (Groq.hasKey(this)) Toasts.show(this, "Đã lưu khoá Groq");
                })
                .setNegativeButton("Thôi", null)
                .show();
    }

    private void geminiKeyDialog() {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        e.setHint("AIza…");
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        f.setPadding(pad, pad / 2, pad, 0);
        f.addView(e);
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Khoá API Gemini")
                .setMessage("Dán khoá tạo ở Google AI Studio. Khoá được mã hoá và chỉ lưu trên máy này. Để trống rồi Lưu để xoá khoá.")
                .setView(f)
                .setPositiveButton("Lưu", (d, w) -> {
                    String k = e.getText().toString().trim();
                    Gemini.setKey(this, k);
                    build();
                    if (k.isEmpty()) return;
                    App.bg(() -> Gemini.pickModel(this),
                            m -> { Toasts.show(this, "Đã lưu khoá · thứ tự: " + m); build(); },
                            err -> Toasts.show(this, "Đã lưu khoá nhưng chưa thử được: " + App.errorText(err)));
                })
                .setNegativeButton("Thôi", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        if (modelListen != null) for (ModelPack m : ModelPack.ALL) m.unlisten(modelListen);
        super.onDestroy();
    }

    private String page() {
        String p = getIntent().getStringExtra("page");
        return p == null ? "" : p;
    }

    private void openPage(String page) {
        startActivity(new android.content.Intent(this, SettingsActivity.class).putExtra("page", page));
    }

    /** Background running: Android/HarmonyOS may stop downloads and checks when the app is idle. */
    private boolean batteryFree() {
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void askBatteryFree() {
        String pkg = "package:" + getPackageName();
        android.content.Intent[] tries = {
                new android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        android.net.Uri.parse(pkg)),
                new android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse(pkg)),
        };
        for (android.content.Intent i : tries) {
            try { startActivity(i); return; } catch (Exception ignored) { }
        }
        Toasts.show(this, "Máy không mở được trang này. Vào Cài đặt máy > Pin > Khởi chạy ứng dụng");
    }

    // ---- colour set and app icon -------------------------------------------------------------

    /** Three icon tiles; the chosen one has a ring. Picking one changes colours and the app icon. */
    private View setPicker() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 12));
        TextView t = Ui.text(this, "Bộ màu và icon", 15, getColor(R.color.text));
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        col.addView(t);
        int cur = ColorSet.current(this);
        TextView sub = Ui.text(this, ColorSet.NAMES[cur] + " · " + ColorSet.MOODS[cur] + ". Icon ngoài màn hình chính đổi theo",
                13, getColor(R.color.text2));
        sub.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 12));
        col.addView(sub);
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < ColorSet.NAMES.length; i++) {
            final int k = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setImageResource(ColorSet.ICONS[i]);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            int ring = Ui.dp(this, 3);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(ColorSet.ICON_BG[i]);
            bg.setCornerRadius(Ui.dp(this, 18));
            if (i == cur) bg.setStroke(ring, getColor(R.color.accent));
            iv.setBackground(bg);
            iv.setPadding(ring, ring, ring, ring);
            iv.setClipToOutline(true);
            cell.addView(iv, new LinearLayout.LayoutParams(Ui.dp(this, 66), Ui.dp(this, 66)));
            TextView name = Ui.text(this, ColorSet.NAMES[i], 12, getColor(i == cur ? R.color.accent : R.color.text2));
            if (i == cur) name.setTypeface(null, android.graphics.Typeface.BOLD);
            name.setPadding(0, Ui.dp(this, 6), 0, 0);
            cell.addView(name);
            cell.setOnClickListener(v -> {
                if (k == ColorSet.current(this)) return;
                Fx.press(v);
                Toasts.show(this, "Đổi sang " + ColorSet.NAMES[k] + ". Icon app đổi sau vài giây");
                v.postDelayed(() -> ColorSet.choose(this, k), 250);
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
        }
        col.addView(row);
        return col;
    }

    // ---- update card (readestPM style) ---------------------------------------------------------

    private ProgressPill updatePill;
    private final Runnable updateTick = this::paintUpdate;

    /** The app icon on its set's tile. */
    private android.widget.ImageView appIcon(int sizeDp) {
        android.widget.ImageView iv = new android.widget.ImageView(this);
        int set = ColorSet.current(this);
        iv.setImageResource(ColorSet.ICONS[set]);
        iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        android.graphics.drawable.GradientDrawable ib = new android.graphics.drawable.GradientDrawable();
        ib.setColor(ColorSet.ICON_BG[set]);
        ib.setCornerRadius(Ui.dp(this, sizeDp * 0.28f));
        iv.setBackground(ib);
        iv.setClipToOutline(true);
        return iv;
    }

    /** The version card, always first: this build and a check button, or the newer build to install. */
    private void updateCard() {
        Updater.Info info = Updater.pending(this);
        updatePill = null;
        if (info == null) { currentCard(); return; }
        LinearLayout card = Ui.group(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        top.addView(appIcon(58), new LinearLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView h = Ui.text(this, "Có bản " + info.name + " (" + info.code + ")", 19, getColor(R.color.text));
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        tx.addView(h);
        tx.addView(Ui.text(this, "readerPM " + CrashLog.version(this), 13, getColor(R.color.text2)));
        top.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(top);
        java.util.List<String> notes = Updater.bullets(info);
        if (!notes.isEmpty()) {
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), 0, 0);
            for (String n : notes) {
                TextView b = Ui.text(this, "•  " + n, 14, getColor(R.color.text));
                b.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 2));
                list.addView(b);
            }
            card.addView(list);
        }
        updatePill = new ProgressPill(this);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 56));
        pl.topMargin = Ui.dp(this, 14);
        card.addView(updatePill, pl);
        updatePill.setOnClickListener(v -> {
            if (Updater.ready != null) { Updater.install(this); return; }
            if (Updater.progress >= 0) return;
            Updater.download(this, info);
            paintUpdate();
        });
        box.addView(card);
        paintUpdate();
    }

    private void currentCard() {
        LinearLayout card = Ui.group(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        top.addView(appIcon(58), new LinearLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView h = Ui.text(this, "readerPM " + CrashLog.version(this), 19, getColor(R.color.text));
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        tx.addView(h);
        long last = Updater.lastChecked(this);
        String sub = last <= 0 ? "Chưa kiểm tra bản mới"
                : "Đang là bản mới nhất · kiểm tra lúc " + new java.text.SimpleDateFormat(
                        android.text.format.DateUtils.isToday(last) ? "HH:mm" : "HH:mm dd/MM", java.util.Locale.US)
                        .format(new java.util.Date(last));
        tx.addView(Ui.text(this, sub, 13, getColor(R.color.text2)));
        top.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        top.setOnClickListener(v -> AboutSheet.show(this));
        card.addView(top);
        TextView check = Ui.text(this, "", 15, getColor(R.color.text));
        check.setTypeface(null, android.graphics.Typeface.BOLD);
        check.setGravity(android.view.Gravity.CENTER);
        android.graphics.drawable.GradientDrawable cb = new android.graphics.drawable.GradientDrawable();
        cb.setColor(getColor(R.color.surface2));
        cb.setCornerRadius(Ui.dp(this, 25));
        check.setBackground(cb);
        Ui.lead(check, R.drawable.ic_refresh, getColor(R.color.text), 18,
                Updater.checking ? "Đang kiểm tra…" : "Kiểm tra bản mới");
        if (Updater.checking) {
            android.animation.ObjectAnimator spin = android.animation.ObjectAnimator.ofFloat(check, "alpha", 1f, 0.55f);
            spin.setDuration(600);
            spin.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            spin.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            spin.start();
        }
        check.setOnClickListener(v -> { if (!Updater.checking) Updater.manualCheck(this, this::build); });
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 50));
        cl.topMargin = Ui.dp(this, 14);
        card.addView(check, cl);
        box.addView(card);
    }

    private void paintUpdate() {
        if (updatePill == null) return;
        updatePill.removeCallbacks(updateTick);
        if (Updater.ready != null) {
            updatePill.set(1, "Cài đặt", "Đã tải xong");
            if (Updater.installWhenReady) {   // a check by hand found it: open the installer once
                Updater.installWhenReady = false;
                Updater.install(this);
            }
        } else if (Updater.progress >= 0) {
            float p = Updater.progress;
            updatePill.set(Math.max(p, 0.02f), Math.round(p * 100) + "%", "Đang tải");
            updatePill.postDelayed(updateTick, 250);
        } else {
            String err = Updater.error;
            updatePill.set(1, err != null ? "Tải lại" : "Tải về", err != null ? "Lỗi: " + err : "");
            if (err != null) Updater.error = null;
        }
    }

    private interface Pick { void on(int i); }

    /** NextDNS needs the configuration ID from my.nextdns.io; without one it answers without filtering. */
    private void nextDnsDialog() {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        e.setHint("abc123");
        e.setText(Prefs.nextDnsId(this));
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        f.setPadding(pad, pad / 2, pad, 0);
        f.addView(e);
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("ID NextDNS")
                .setMessage("Mã cấu hình 6 ký tự ở my.nextdns.io (mục Thiết lập). Để trống: NextDNS không lọc gì.")
                .setView(f)
                .setPositiveButton("Lưu", (d, w) -> {
                    Prefs.setNextDnsId(this, e.getText().toString().trim().replaceAll("[^A-Za-z0-9]", ""));
                    WebDoh.reset();
                    recreate();
                })
                .setNegativeButton("Bỏ qua", (d, w) -> recreate())
                .show();
    }

    private void choose(String title, String[] options, int current, Pick p) {
        Ui.Sheet sh = new Ui.Sheet(this).title(title);
        for (int i = 0; i < options.length; i++) {
            final int k = i;
            sh.add(i == current ? R.drawable.ic_check : 0, options[i], null, null, false, () -> p.on(k));
        }
        sh.show();
    }
}
