# PikPak Reader

Ứng dụng Android để duyệt và xem file trên PikPak trực tiếp, không cần tải về trước.

## Tính năng (bản 2.0)
- **Thư viện phim kiểu Netflix**: app tự nhận mã phim trong tên file (vd `IPZZ-991`, `av4ch.com@DLDSS-508-LTX.mp4`), gom các bản cùng mã thành một phim, hiện lưới ảnh bìa.
- **Metadata tự lấy từ web**: r18.dev (nguồn chính) và JavBus (nguồn dự phòng). Lấy ảnh bìa, tiêu đề, ngày phát hành, thời lượng, hãng, nhãn, series, đạo diễn, tag, diễn viên (có ảnh) và ảnh mẫu. Tiêu đề và tag được dịch sang tiếng Việt (Google, có thể tắt). Dữ liệu được cache trên máy.
- **Trang chi tiết phim**: nút Phát / Tiếp tục xem, Danh sách, Đánh dấu đã xem, Quản lý. Mục Phiên bản có các nút Xem bản này, Phụ đề, Tải về, Phát bằng…, Link.
- **3 kiểu trình phát**: VLC nhúng trong app (mặc định, phát được MKV/HEVC/ASS; có tốc độ phát, đổi tỉ lệ khung hình, chọn track âm thanh/phụ đề, chạm 2 lần để tua ±10 giây), ExoPlayer nhúng, hoặc app ngoài đã cài (VLC, MX Player, mpv, Just Player…).
- Tự gắn phụ đề .srt/.ass/.vtt cùng tên hoặc cùng mã trong thư mục; nhớ vị trí đang xem; tự đánh dấu đã xem khi xem gần hết.
- Nhập mã phim bằng tay khi app không tự nhận ra (Quản lý → Tìm metadata bằng mã khác).

## Tính năng cơ bản
- Đăng nhập bằng email/số điện thoại + mật khẩu, hoặc dán **refresh token** (lấy từ rclone.conf / OpenList).
- Tự mở trang xác minh khi PikPak đòi captcha.
- Duyệt thư mục, có ảnh thu nhỏ, sắp xếp tên theo kiểu tự nhiên (Tập 2 đứng trước Tập 10).
- **Video / nhạc**: phát trực tiếp trong app (ExoPlayer). Nếu không phát được thì dùng "Mở bằng app khác" để mở bằng VLC hoặc MX Player.
- **Ảnh**: xem toàn màn hình, vuốt trái/phải để chuyển ảnh, chạm 2 lần để phóng to/thu nhỏ.
- **Text** (txt, srt, json, log…): đọc ngay trong app.
- Nhấn giữ một file để: tải về `Download/PikPak`, mở bằng app khác, hoặc sao chép link tải.

## Build ra APK bằng GitHub (không cần cài gì lên máy)
1. Tạo một repo mới trên GitHub (để Private cũng được), ví dụ `pikpak-reader`.
2. Bấm **Add file → Upload files**, kéo **toàn bộ nội dung** của thư mục này vào, gồm cả thư mục ẩn `.github`, rồi Commit.
   - Lưu ý: trình duyệt hay bỏ qua thư mục ẩn `.github`. Nếu vậy, hãy tạo file `.github/workflows/build.yml` bằng **Add file → Create new file** rồi dán nội dung từ file cùng tên ở đây vào.
3. Mở tab **Actions**. Workflow "Build APK" sẽ tự chạy, mất khoảng 3–6 phút.
4. Khi build xong, vào **Releases → "PikPak Reader - ban moi nhat"**. Hầu hết điện thoại đời mới dùng `PikPakReader-arm64-v8a.apk`; máy rất cũ dùng bản `armeabi-v7a`.
5. Cài APK. Android sẽ hỏi quyền cài app từ nguồn ngoài, bạn cho phép là được.

Mỗi lần sửa code và commit, Actions sẽ build lại. Bản mới cài đè lên bản cũ được vì app dùng một khoá ký cố định (`app/pikpak-reader.jks`).

## Lưu ý
- PikPak không công bố API chính thức. App dùng chung cách gọi API với rclone và OpenList (client web), nên nếu PikPak đổi API thì app có thể ngừng chạy cho đến khi được cập nhật.
- Link tải/phát chỉ dùng được trong vài giờ. App luôn lấy link mới mỗi khi bạn mở file.
- Token đăng nhập được lưu trong bộ nhớ riêng của app trên điện thoại, không gửi đi đâu khác ngoài máy chủ PikPak.
- Khoá ký và mật khẩu khoá nằm sẵn trong repo. Chỉ nên dùng cho app cá nhân.
