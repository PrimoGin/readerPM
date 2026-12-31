# CLAUDE.md — readerPM

Đặt file này ở gốc repo PrimoGin/readerPM, đổi tên thành `CLAUDE.md`.
Bản iOS nằm ở repo riêng PrimoGin/readerPM-iOS và làm trong phiên riêng; có thể dùng lại file này và sửa phần "Dự án".

## Cách làm việc với anh Sơn
- Trả lời bằng tiếng Việt. Anh xưng "anh", gọi Claude là "em".
- Đầu mỗi phiên: đọc `HANDOFF.md` (mục "Bắt đầu ở đây" / mục 0), tóm tắt trạng thái, liệt kê việc còn mở theo số, rồi hỏi anh chọn việc nào trước. Chưa sửa gì khi anh chưa chọn.
- Bàn với anh trước. Đề xuất việc dưới dạng danh sách đánh số.
- Thay đổi giao diện: làm mô phỏng cho anh duyệt trước. Dùng Lucian UX/UI (skill lucian-uxui) làm tham khảo chính.
- Chỉ build khi anh nói "build". Gom hết lỗi vào một lần build; trước khi build rà toàn bộ code tìm lỗi khác.
- Sau khi build: tự kiểm tra nếu làm được, rồi ghi rõ anh cần test gì, theo thứ tự.
- Sau mỗi phần việc: cập nhật `HANDOFF.md`, kể cả phần trạng thái ở đầu file.
- Không ghi API key, mật khẩu, token vào file; không nhờ anh gửi key trong chat. Khóa ký để ở GitHub Secrets.
- Không cần `[skip ci]` trên `dev` (đẩy lên không build). Commit đem đi build không được có `[skip ci]`, nếu có thì GitHub sẽ không build.

## Dự án
- App Android xem video đa năng cho anh dùng cá nhân (trước đây là PikPak Reader): PikPak, NAS, phụ đề, Telegram, tải video.
- Repo nguồn: readerPM. Bản phát hành công khai: readerPM-Public-APK (cũng là nơi chứa các mô hình AI để tải trong app).
- Phụ đề AI: Parakeet cho tiếng Anh tốt hơn SenseVoice. Khi dịch phụ đề có sẵn, ưu tiên .srt tiếng Nhật, rồi tiếng Trung, cuối cùng tiếng Anh.
- Phụ đề lưu trong một thư mục ngoài dữ liệu app để trình phát tự đọc; liệt kê các track theo tên, tách phụ đề AI khỏi phụ đề thường; có tùy chỉnh cỡ chữ, màu, đổ bóng, phông, không nền đen.
- Không tích hợp nguồn tìm phim / torrent (Torrentio, Stremio indexers).
- Anh không chia sẻ APK cho ai.

## Quy tắc cố định
- Nhánh (sắp xếp lại ngày 2026-12-31): làm việc và `HANDOFF.md` nằm trên `dev` (thay cho claude/project-thread-4u05yu); bản build thử Android trên `test/android`; bản phát hành chính thức giữ trên `main`. Mặc định chỉ sửa trên `dev`. Chỉ đụng `test/android` khi anh nói "build thử" và `main` khi anh nói "phát hành". Cách đưa code từ `dev` sang hai nhánh đó: xem mục "Nhánh" ở đầu `HANDOFF.md`. Phiên tự tạo nhánh `claude/...` thì đưa code về `dev`, vì nhánh đó không build được bản thử.
- Khi build bản iOS (repo readerPM-iOS): ghi ghi chú cập nhật và giữ 3 bản đánh số mới nhất (build 4 xóa build 1).
- yt-dlp của bản iOS vào build 5.
- Mạng Wi-Fi công ty của anh có thể chặn một số trang; thử lại ở Wi-Fi nhà trước khi kết luận app lỗi.
