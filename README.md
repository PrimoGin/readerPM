# readerPM

App Android để duyệt, xem và tải phim từ PikPak, Telegram, torrent và NAS, gom tất cả vào một thư viện phim.

Bản cài sẵn nằm ở repo công khai [readerPM-Public-APK](https://github.com/PrimoGin/readerPM-Public-APK/releases/tag/latest).

## Tính năng chính
- **PikPak**: đăng nhập bằng tài khoản hoặc refresh token, duyệt thư mục, phát trực tiếp, tải về.
- **Thư viện phim**: tự nhận mã phim trong tên file, gom các bản cùng mã, lấy ảnh bìa, tiêu đề, diễn viên, tag (có dịch tiếng Việt).
- **Trình phát**: VLC nhúng (mặc định) hoặc ExoPlayer. Có vòng tốc độ, giữ màn hình để xem 2×, chạm 2 lần để tua ±10 giây, vuốt chỉnh sáng/âm lượng, phụ đề, PiP.
- **Telegram** (TDLib): đọc kênh, nhóm, xem và tải video.
- **Torrent**, **NAS** và trình duyệt trong app.
- 3 bộ màu và biểu tượng app (sáng/tối).
- Tự kiểm tra bản mới từ repo readerPM-Public-APK.

## Build
- Viết mã ở nhánh `dev` (không tự build). Push lên `test/android` thì GitHub Actions ("Build APK") dựng bản thử, đăng vào release `test` của readerPM-Public-APK.
- Chỉ nhánh `main` mới đăng bản lên release `latest` ở repo này và ở readerPM-Public-APK (cần secret `PUBLIC_REPO_TOKEN`).
- File APK có tên `readerPM-arm64-v8a.apk` (hầu hết máy đời mới) và `readerPM-armeabi-v7a.apk` (máy rất cũ).
- Bản mới cài đè được lên bản cũ vì app dùng một khoá ký cố định (`app/pikpak-reader.jks`). Package id giữ là `com.sonhoang.pikpakreader`.

## Lưu ý
- PikPak không có API chính thức. App gọi API giống rclone và OpenList, nên nếu PikPak đổi API thì app có thể ngừng chạy đến khi được sửa.
- Token đăng nhập chỉ lưu trong bộ nhớ riêng của app trên điện thoại.
- Khoá ký nằm sẵn trong repo, chỉ dùng cho app cá nhân.
