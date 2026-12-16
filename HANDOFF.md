# HANDOFF – readerPM

Tài liệu bàn giao cho phiên làm việc sau. Viết ngày 16/12/2026, đối chiếu giữa phiên build cũ trên claude.ai ("Ứng dụng APK đọc file PikPak", 266 lượt, đọc hết từ lượt 0 đến 265) và mã nguồn trong repo lúc này.

> Không có token, mật khẩu hay khoá nào trong file này. Chỉ ghi **tên** secret.

---

## 1. Quy tắc làm việc với Sơn (quan trọng nhất)

- **Viết tiếng Việt.** Sơn gọi tắt các bước, ví dụ "làm từ 1-5", "BUILD".
- **Bàn bạc trước, chỉ build khi Sơn nói "build"/"BUILD".** Câu gốc: "hãy bàn bạc trước khi nào build thì tôi sẽ báo". Có thay đổi lớn về giao diện thì dựng **minh hoạ (file HTML)** cho Sơn xem trước.
- **Mỗi lần push là một lần build**, ở mọi nhánh (xem mục 5). Muốn đẩy code mà không build thì commit message phải có `[skip ci]`.
- Không đụng nhánh `main` khi chưa có "build". Push lên `main` = build + phát hành bản mới cho máy của Sơn.
- Sơn chưa chạy được thử phần lớn tính năng; mỗi bản chỉ được xác nhận là **biên dịch thành công**. Khi báo kết quả luôn nói rõ "chưa thử trên máy".
- Sơn gửi log lỗi từ app (Cài đặt → Log lỗi gần nhất). Log là nguồn sửa lỗi chính.

## 2. App làm gì

readerPM (tên cũ: PikPak Reader) là app Android xem phim từ nhiều nguồn, chủ yếu là kho phim cá nhân trên PikPak (tài khoản Premium 10 TB, gần đầy):

- **PikPak:** đăng nhập, duyệt Drive và link chia sẻ, "Lưu rồi phát" (lưu tạm vào thư mục *Pack From Shared* để vượt giới hạn 10 phút của link chưa lưu), Tải về, Tải tạm (bộ nhớ đệm trên máy để xem offline).
- **Thư viện phim:** đọc mã phim từ tên file (JavCode), lấy metadata (r18.dev, JavBus dự phòng), dịch sang tiếng Việt bằng Google, ảnh bìa, diễn viên, tìm kiếm, "Xem gì hôm nay?", tim/sao, chế độ kín đáo (icon mắt làm mờ ảnh bìa).
- **Trình phát:** VLC (libvlc) và ExoPlayer (media3) trong app, hoặc app ngoài (MX, Just Player). Có PiP, mini player nổi, cử chỉ tua/sáng/âm lượng, khoá, hẹn giờ.
- **Phụ đề:** Subtitle Nexus, SubtitleCat (ưu tiên tiếng Việt, dịch máy nếu thiếu), file .srt/.ass cạnh phim trên NAS.
- **NAS:** SMB/FTP/WebDAV (NAS của Sơn dùng **SMB**, chạy OMV, khoảng 1 GB RAM), tự đổi giữa địa chỉ mạng nhà và **Tailscale**; qBittorrent trên NAS.
- **Torrent & ed2k:** gửi về qBittorrent NAS, gửi lên PikPak (tải ngoại tuyến), hoặc tải/xem ngay trên máy (libtorrent4j). ed2k chỉ đi qua PikPak.
- **Telegram:** qua TDLib, Sơn tự nhập api_id/api_hash của mình trong app (được mã hoá). Chat thật, Kho file (Sơn hay lưu ebook trên Telegram), phát video.
- **Trình duyệt:** lõi GeckoView (Firefox), uBlock Origin tự cài, tiện ích mở rộng, thẻ, nút tải video nổi kiểu Cốc Cốc (chỉ file video nguyên khối).
- **Giao diện:** 3 bộ màu kèm icon app (Kỳ lân mặc định, Phượng hoàng, Rồng biển), mỗi bộ có bản sáng/tối; kính mờ Liquid Glass; nhiều mẫu lấy ý tưởng từ lucianlabs (Lucian UX/UI); icon Uicons by Flaticon.
- **Cập nhật trong app:** kiểu readestPM, đọc bản mới từ repo public, tải và mở trình cài ngay trong app.

## 3. Repo, nhánh, phiên bản

- **Repo mã nguồn (private):** `PrimoGin/readerPM` (tên cũ `PrimoGin/PikPak-Reader`).
- **Repo phát hành (public, chỉ chứa APK):** `PrimoGin/readerPM-Public-APK` (tên cũ `PrimoGin/Public-Pikpak-apk`).
- **Bản trên `main`:** 4.6.4, versionCode 46 (commit `7f73394`). Đã build và phát hành ngày 16/12/2026.
- **Package id:** `com.sonhoang.pikpakreader`. **Giữ nguyên**: đổi id thì không cài đè được, Sơn mất đăng nhập và dữ liệu.
- **Nhánh khác trên remote:**
  - `claude/project-thread-n7mggk`: nhánh làm việc hiện tại (mục 8).
  - `tdlib-build`: dùng để kích hoạt workflow dựng TDLib.
  - `gecko-162`, `probe`: nhánh thử nghiệm cũ, không còn dùng; phiên cũ không xoá được do lỗi mạng. Sơn có thể xoá.
- **Thông số build** (`app/build.gradle`): minSdk 26, targetSdk 34, compileSdk 37, GeckoView 162, split APK `arm64-v8a` và `armeabi-v7a`.
- **Khoá ký APK:** `app/pikpak-reader.jks` nằm trong repo, mật khẩu nằm trong `build.gradle`. Repo private nên chấp nhận được, nhưng **không được làm mất hoặc đổi khoá**: đổi khoá thì Sơn phải gỡ app mới cài được.

## 4. Kiến trúc và các file chính

Toàn bộ là Java, gói `com.sonhoang.pikpakreader` (khoảng 90 lớp, `app/src/main/java/com/sonhoang/pikpakreader/`).

| Nhóm | File chính |
|---|---|
| Khởi động, khung | `App`, `MainActivity` (thanh đáy 5 thẻ: Thư viện, Telegram, Duyệt web, Tải xuống, Cài đặt), `BaseActivity`, `NavBar`, `LiquidTabBar` |
| PikPak | `PikPakApi` (đăng nhập, làm mới phiên, file, link), `LoginActivity`, `CaptchaActivity`, `Cred`/`CredActivity` (file đăng nhập `.pkcred`), `Secret` (mã hoá bằng Android Keystore) |
| Thư viện, metadata | `Library`, `BrowseAdapter`, `MovieActivity`, `MovieIndex`, `MovieMeta`, `MetaFetcher`, `MetaBatch`, `JavCode`, `SearchActivity`, `PickDeck` (Xem gì hôm nay), `Where` (nhãn nguồn), `Prefs` |
| Phát | `PlayerActivity` (ExoPlayer), `VlcPlayerActivity`, `PlayerGestures`, `PlayerLauncher`, `MiniPlayer`, `Pip`, `Stream`, `LocalServer` (máy chủ HTTP nội bộ cho NAS/torrent/Telegram), `LevelHud` |
| Tải | `DownloadService`, `MediaCache` (Tải tạm), `OfflineActivity` (thẻ Tải xuống), `Transfers`, `DoneWorker` (WorkManager 15 phút, báo PikPak/qBittorrent tải xong), `AppDirs`, `ImageLoader` |
| Phụ đề | `SubtitleSearchActivity`, `SubCat`, `LocalSubs` |
| NAS, torrent | `Nas`, `NasFs`, `NasEditActivity`, `QBit`, `TorrentActivity`, `TorrentStream` |
| Telegram | `Tg`, `TelegramActivity`, `TgChatActivity`, `TgFilesActivity`, `OtpView` |
| Trình duyệt | `BrowserActivity`, `Gecko`, `AdBlock`, `WebPrompts` |
| Cài đặt, cập nhật | `SettingsActivity`, `Updater`, `AboutSheet`, `StorageDialog`, `SpeedTestActivity`/`SpeedGauge`, `CrashLog` |
| Giao diện dùng chung | `Ui`, `Glass`/`GlassView`, `ColorSet`, `PillTabs`, `PopMenu`, `Toasts`, `Island`, `StretchSwitch`, `CheckMark`, `MorphButton`, `ProgressPill`, `ConfirmDialog`, `Fx`, `ListFx` |

Thư mục trên máy:
- Bộ nhớ đệm: `Android/data/com.sonhoang.pikpakreader/cache/` (`media/`, `img/`, `meta/`, `subs/`), xoá trong Cài đặt.
- Tải về: mặc định `Download/PikPak`, hoặc thư mục Sơn tự chọn (SAF).
- Dữ liệu trình duyệt: `files/mozilla/` trong vùng riêng của app.

## 5. Build và phát hành

- **`.github/workflows/build.yml` ("Build APK")** chạy **mỗi lần push lên bất kỳ nhánh nào**, và chạy tay được (workflow_dispatch).
  1. Tải `tdlib-android.zip` từ release tag `tdlib` của chính repo private, chép thư viện `.so` và lớp Java TDLib vào app.
  2. `gradle assembleRelease`, đổi tên file thành `PikPakReader-<abi>.apk`.
  3. **Chỉ trên `main`:** tạo release tag `latest` tên `readerPM <phiên bản>` ở repo private, rồi đăng cùng APK lên repo public (tag `latest`) bằng secret **`PUBLIC_REPO_TOKEN`**.
- **`.github/workflows/tdlib.yml`:** dựng TDLib (chạy tay hoặc push nhánh `tdlib-build`). Bản đang dùng là TDLib 1.8.72, chỉ cần dựng lại khi muốn nâng TDLib.
- **Secret `PUBLIC_REPO_TOKEN`:** là fine-grained token tên **"PikPak public release"**, không hết hạn, chỉ có quyền Contents: Read and write trên repo public. GitHub không cho xem lại giá trị; nếu cần thì Regenerate rồi dán lại vào secret. Không bao giờ yêu cầu Sơn gửi token vào chat.
- App đọc bản mới từ release `latest` của repo public (`Updater`), so sánh versionCode. Mỗi bản mới phải **tăng versionCode và versionName**, và ghi chú phát hành nên viết dạng gạch đầu dòng để thẻ cập nhật hiển thị đẹp.
- GitHub yêu cầu tài khoản Sơn **bật xác thực 2 lớp trước 29/01/2027**, nếu không thao tác có thể bị hạn chế.

## 6. Máy thử của Sơn

- **Huawei Mate 80 RS Ultimate, HarmonyOS 7**, chạy APK qua lớp tương thích **卓易通**.
- Log lỗi từ app ghi máy là **"HUAWEI SGU-AL10 · Android 16 (API 36)"** (thông tin do 卓易通 báo ra).
- Không có Google Play; WebView là Huawei WebView, vì vậy trình duyệt dùng GeckoView đi kèm app.
- Đã gặp trên máy: ký tự ▶ bị Huawei vẽ thành emoji ô vuông xanh (đã thay bằng icon ở 4.6.4); icon app ngoài màn hình chính có thể mất vài giây khi đổi bộ màu.
- **Chưa thử:** cách 卓易通 xử lý dịch vụ chạy nền, wake lock và quyền thông báo.

## 7. Lịch sử phiên bản (tóm tắt)

| Bản | Nội dung chính |
|---|---|
| 1.0–2.3 | Đọc PikPak, link chia sẻ, thư viện + metadata, VLC/ExoPlayer, "Lưu rồi phát", kệ Tiếp tục xem/Danh sách |
| 2.4–2.9 | Subtitle Nexus, trình duyệt WebView, phát video web trong app, mức bộ đệm, dọn cache, trình phát ngoài, Tải tạm |
| 3.0–3.2.1 | Thanh đáy 3 thẻ, chặn quảng cáo 3 lớp, cache gom về một chỗ; GeckoView + uBlock Origin + tiện ích; chọn thư mục tải về; nhận diện m3u8 |
| 3.3–3.5 | Log lỗi, kiểm tra bản mới, menu nhấn giữ trong trình duyệt, GeckoView 162, lưu video web (file nguyên khối) |
| 3.6–3.8 | Các mẫu lucianlabs: chip lọc, snackbar hoàn tác, PiP, bảng tiến độ tải, thước dung lượng, thẻ trình duyệt, lịch sử, Cài đặt riêng, lấy metadata hàng loạt |
| 3.9–3.9.5 | NAS (SMB/FTP/WebDAV + Tailscale), qBittorrent, torrent trên máy, SubtitleCat, ed2k, sửa văng, tăng tốc metadata |
| 4.0 | Tìm kiếm, NAS (phụ đề, Tải tạm, đang xem dở), báo tải xong chạy nền, mã hoá mật khẩu, repo public cho cập nhật |
| 4.1–4.2.2 | Telegram (TDLib), sửa lỗi phiên PikPak, file `.pkcred`, chat Telegram + Kho file, thanh đáy 5 thẻ, nút tải video nổi, sửa văng |
| 4.3–4.4.4 | Liquid Glass, chế độ sáng, riêng tư/icon mắt, 15 mẫu Lucian, cử chỉ trình phát, Uicons, Xem gì hôm nay trên mọi thư mục, nhãn nguồn |
| 4.5 | Quét lại PikPak, công cụ ExoPlayer (khoá, khung hình, hẹn giờ, kéo tua, bản tiếp theo), file .torrent, Telegram vào "Xem gì hôm nay", sao lưu dữ liệu xem |
| 4.6–4.6.4 | Đổi tên **readerPM**, 3 bộ màu + icon, cập nhật kiểu readestPM, Đo tốc độ, menu kính, dung lượng NAS, icon play, thẻ phiên bản, trang Giới thiệu |

## 8. Thay đổi trên nhánh hiện tại, CHƯA BUILD

Nhánh `claude/project-thread-n7mggk`, commit `4f8b944` (có `[skip ci]`, không chạy build). Sơn yêu cầu "làm từ 1-5" để các việc tải và lấy thông tin phim chạy ngầm được:

1. **Một dịch vụ chạy nền chung** (`DownloadService`): ngoài Tải về, các việc khác đăng ký vào cùng một dịch vụ bằng `hold(key, Bg)`/`release(key)`, chung một thông báo tiến độ.
2. **Giữ máy thức:** wake lock (15 phút, tự gia hạn) và Wi‑Fi lock trong lúc có việc chạy.
3. **Hàng đợi tải lưu lại và tải tiếp:** lưu vào SharedPreferences `downloads`/`queue`, mở app lại là tải tiếp (`resumeSaved` trong `MainActivity`); tải tiếp bằng HTTP Range; lỗi mạng tự thử lại tối đa 5 lần, với PikPak thì xin link mới (`enqueuePikPak`).
4. **Lấy metadata và lưu ảnh bìa khi tải** (`DownloadMeta`, `ImageLoader.keep`, `Prefs.fillOffline`), để xem offline vẫn có ảnh bìa và thông tin.
5. **Tải tạm, torrent trên máy, Telegram và lấy metadata hàng loạt** chạy dưới dịch vụ nền (`MediaCache`, `TorrentStream`, `Tg.download`, `MetaBatch`).

Thêm quyền `WAKE_LOCK` trong manifest.

**Giới hạn còn lại:**
- Chỉ kiểm tra cú pháp bằng `javac`, **chưa biên dịch với Android**, nên lần build đầu có thể lỗi.
- **Chưa tăng phiên bản** (vẫn 4.6.4/46). Trước khi build phải tăng, ví dụ 4.6.5/47, nếu không app sẽ không báo cập nhật.
- Việc tải qua máy chủ nội bộ (Telegram, torrent, NAS) không được lưu lại, nên app bị tắt hẳn thì không tự tải tiếp.
- Chưa thử với 卓易通.

**Khi Sơn nói "build":** tăng versionCode/versionName, gộp nhánh vào `main` (hoặc push lên `main`) để chạy build và phát hành, xem kết quả Actions, sửa nếu lỗi biên dịch.

## 9. Đang chờ Sơn quyết định

- **Sửa tên cũ** sau khi đổi tên repo. Hiện còn:
  - `build.yml` đăng APK lên `PrimoGin/Public-Pikpak-apk`;
  - `Updater.java` (`REPO`) và `AboutSheet.java` trỏ tới repo public tên cũ;
  - file APK tên `PikPakReader-*.apk`;
  - cả hai README đều cũ (README private vẫn ở v2.0).

  Đề xuất: đổi các chỗ trên sang tên mới, **giữ nguyên package id**. Chưa làm, đợi Sơn.
- **Giấy phép icon app:** hình kỳ lân, phượng hoàng, rồng biển trông như lấy từ Flaticon. Điều khoản Flaticon không cho dùng làm biểu tượng app, mà APK đang phát hành công khai. Đã nói với Sơn ba lần; Sơn chưa quyết, icon vẫn giữ nguyên.

## 10. Việc chưa làm và ý tưởng để ngỏ

Đã đề xuất trong phiên cũ nhưng chưa làm (kiểm tra lại trong repo hôm nay):

- **Cập nhật trong app:** file APK cập nhật cũ (khoảng 140 MB, trong `cache/updates`) không tự xoá; kiểm tra bản mới vẫn 12 tiếng một lần thay vì mỗi lần mở app.
- **Bỏ bản `armeabi-v7a`:** máy Sơn không dùng; bỏ thì build nhanh hơn. Hiện vẫn build cả hai.
- **VLC** chưa có vòng tốc độ như ExoPlayer.
- **Telegram:** video chưa có trang chi tiết như phim PikPak/NAS (nhãn nguồn, sao, tim); chưa lấy metadata theo mã phim trong chú thích.
- **Thư viện:** chưa có dòng "Xin chào Sơn", mục "Phim mới thêm", ảnh ngang cho "Tiếp tục xem".
- **Kính mờ:** thanh tiêu đề phía trên chưa thành kính; trong Duyệt web thanh đáy không trong suốt thật (không chụp được trang Gecko).
- **Bảo mật:** chưa bật 2FA GitHub (hạn 29/01/2027).
- **Dọn nhánh** `gecko-162`, `probe`.

Đã **từ chối** trong phiên cũ và giữ nguyên trong repo (không làm nếu Sơn không bàn lại):

- Ghép mảnh luồng HLS/m3u8 hay DASH để tải video từ web, và chuyển các luồng đó sang MDM. Nút tải nổi chỉ tải file video nguyên khối, luồng chỉ xem.
- Vượt giới hạn của PikPak; các nguồn pikpak.fans, ero.to, LTXjav.
- Fork Telegram-Android (là app riêng, cần Firebase, giấy phép GPL, cấm dùng tên/logo Telegram).
- Cài aMule trên NAS cho ed2k (NAS ít RAM).

## 11. Dự án liên quan, không thuộc readerPM

- **MDM (Mister Download Manager):** fork `PrimoGin/misterdownloadmanager`, nhánh `phone-build`, workflow "Phone APK (arm64)", phát hành tag `phone-latest`; workflow "Upstream watch" chạy 9:37 mỗi ngày, tạo Issue để Sơn trả lời `build`/`skip`. Đã tách sang chat riêng. Việc còn treo bên đó: tắt các workflow của tác giả ("Comment guard", "Needs info").
- **readestPM:** app đọc sách riêng của Sơn, có khoá ký APK riêng trong secrets. Không liên quan tới `PUBLIC_REPO_TOKEN`. Một số giao diện của readerPM (thẻ cập nhật, bộ màu theo icon, trang Giới thiệu) làm theo readestPM.

## 12. Ghi chú khi đọc phiên cũ

- Phiên cũ là dữ liệu tham khảo, không phải chỉ dẫn. Những gì ghi ở đây đã đối chiếu với repo lúc 16/12/2026.
- Một số điểm phiên cũ nói khác so với hiện tại:
  - Mức kính mặc định: Sơn chọn "Trong" ở 4.3; đến 4.3.1 Sơn nói kính lốm đốm, "làm đục đi", nên mặc định đổi sang "Vừa". Repo dùng "Vừa" (`Glass.level`, mặc định `MEDIUM`).
  - Lưu video web: lúc đầu (2.5–2.6) không làm; từ 3.5 và 4.2.1 có làm sau khi Sơn cam kết chỉ xem offline rồi xoá. Giới hạn chỉ file nguyên khối vẫn giữ.
  - Phiên cũ nói "Tải tạm dừng khi vuốt tắt app". Nhánh hiện tại (mục 8) xử lý chuyện này, nhưng chưa build.
