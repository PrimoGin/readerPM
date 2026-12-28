# Bàn giao cho bản iPhone (readerPM-iOS): việc bản Android làm ngày 28/12/2026

Viết từ phiên Android. Mã gốc ở repo `PrimoGin/readerPM`, nhánh `claude/project-thread-4u05yu`, thư mục `app/src/main/java/com/sonhoang/pikpakreader/` (gọi tắt là J). Phiên Android KHÔNG đọc mã iOS khi viết file này: mục nào cũng phải xem iOS đã có hay chưa trước khi làm.

**Cách làm với Sơn:** đọc xong thì đối chiếu với mã iOS, báo mục nào đã có, mục nào thiếu, bàn rồi mới làm. Chỉ dựng khi Sơn nói "build". Làm đến đâu ghi HANDOFF của iOS đến đó. Không ghi khoá, mật khẩu, token.

| # | Việc | Android | Đề nghị cho iOS |
|---|---|---|---|
| 1 | Không chèn mã vào ô kiểm tra Cloudflare | Sơn đã thử, chạy | Kiểm tra trước tiên |
| 2 | SubtitleCat | Sơn thử thấy phụ đề hiện | Nên làm |
| 3 | Kiểu chữ phụ đề | Đã viết, chưa ai thử trên máy | Nên làm |
| 4 | Dọn chữ Nhật, bỏ dòng rên thở | Có trong bản thử, chưa có phản hồi riêng | Nên làm |
| 5 | Câu tiếng Nhật tối đa 4 giây | Đã đo trên máy tính | Nên làm |
| 6 | Bảng tên riêng cho Hy-MT3 | Đã đo bằng mô hình thật | Chỉ khi iOS có Hy-MT3 |
| 7 | Hết phim tự sang tập kế | VLC mới có | iOS có rồi, bỏ qua |

## 1. Ô kiểm tra Cloudflare báo "Trình duyệt không được hỗ trợ"
- **Vì sao phải xem:** đoạn mã bắt link của Android chuyển từ `CaptureScript.swift` của iOS. Nó thay `fetch`, `XMLHttpRequest.open`, `Worker`, `URL.createObjectURL` trong MỌI khung, kể cả khung `challenges.cloudflare.com`. Cloudflare thấy hàm gốc bị thay thì từ chối. iOS có thể bị y vậy.
- **Thử nhanh:** mở `https://browser-compat.turnstile.workers.dev` trong trình duyệt của app. Báo "Browser not supported" là bị.
- **Sửa** (J`WebBrowserActivity.notInCheck`): đầu mọi đoạn mã chèn, thoát ngay nếu khung thuộc `challenges.cloudflare.com` (cả tên miền con), hoặc đường dẫn bắt đầu bằng `/cdn-cgi/challenge-platform/`. Khung `about:blank`, `srcdoc` không có địa chỉ thì xét `self.origin`, nếu là "null" thì xét `location.ancestorOrigins[0]`.
- Bộ chặn quảng cáo cũng chừa hai chỗ đó.
- Thêm mục "Mở lại kiểu nguyên bản" cho một thẻ: không chèn mã, không chặn, tên trình duyệt thật. Phòng khi trang vẫn kẹt.
- **Giới hạn:** người dùng tự bấm ô. Không tự giải ô, không giả làm trình duyệt khác.
- **Bài thử có sẵn:** `tools/tests/capture/frames.js` (Chrome thật, 8 khung).

## 2. SubtitleCat (J`SubCat.java`)
- **Tìm:** `https://www.subtitlecat.com/index.php?search=<mã phim>`. Đọc mọi thẻ `a[href]`, đổi ra địa chỉ đầy đủ rồi lọc theo mẫu `/subs/<số>/….html`. ĐỪNG lọc theo chữ `/subs/` trong href thô: trang có thể ghi `subs/…` không có gạch chéo đầu, Android từng ra 0 bản vì vậy.
- Trang ghi "N subtitles found" với N > 0 mà không đọc được bản nào thì báo "không đọc được danh sách", đừng báo "chưa có".
- **Ngôn ngữ của một bản:** link kết thúc bằng `-<mã>.srt` (`vi`, `en`, `zh-CN`, `es-419`…). Có link là tải được ngay (nút DOWNLOAD xanh); nút TRANSLATE vàng thì bỏ qua.
- Đọc trước trang của tối đa 8 bản (4 trang cùng lúc, chờ tối đa 12 giây) để ghi "Có tiếng Việt" và đưa lên đầu.
- **Dịch khi chưa có hoặc muốn hay hơn:** từ tiếng gốc của bản ("translated from Japanese"), không có thì theo thứ tự ở dưới.
  - Đang xem phim: tải bản gốc rồi chạy "dịch phụ đề có sẵn", xem được ngay.
  - Ngoài trang chi tiết: dịch cả file bằng Gemini/Groq, 40 câu mỗi lượt, gửi kèm 6 câu trước và bảng tên riêng, huỷ được. Nhóm bị chặn hoặc hết lượt thì Google dịch phần đó và báo số câu.
- **Tên file phải có số của trang** (`HMN-637 · SubtitleCat 889 · Tiếng Anh.srt`), không thì hai bản đè nhau và dùng nhầm bản dịch đã lưu.
- Mở được ngay trong trình phát; mã lấy từ tên phim và cho sửa.

- **Thứ tự bản (Sơn chọn):** phim có mã Nhật thì xếp bản từ tiếng Nhật trước, rồi Trung, tiếng khác, Anh cuối cùng. Phim không có mã thì bản có tiếng Việt lên đầu. Trong một bản: dịch từ tiếng gốc của nó, không có thì Nhật → Trung → Anh.

## 3. Kiểu chữ phụ đề (J`SubText.java`, `SubLook.java`, `SubAdjust.java`)
- Lưu chung cho mọi phim. **Mặc định:** trắng, viền vừa, bóng nhẹ, KHÔNG nền đen (Sơn không thích nền đen).

| Mục | Lựa chọn | Số liệu |
|---|---|---|
| Màu | Trắng, Vàng, Xanh trời, Xanh lá, Hồng, Cam, Xám | `FFFFFF FFE45C A8E6FF 9BF6A5 FFB3D1 FFB366 D0D0D0` |
| Phông | Của máy + 5 phông | `app/src/main/assets/fonts/*.ttf`, giấy phép OFL (`OFL.txt` đi kèm) |
| Nét | Thường, Đậm | |
| Viền đen | Không, Vừa, Dày | nét vẽ rộng 0 / 0,10 / 0,18 cỡ chữ, vẽ dưới chữ |
| Đổ bóng | Không, Nhẹ, Đậm | lệch và nhoè 0,05 / 0,09 cỡ chữ; đen 63% / 100% |
| Nền đen | 0, 25, 50, 75, 100% | |

- Có ô xem trước luôn nằm trên cùng, và nút "Về kiểu chữ thường".
- **VLC:** tuỳ chọn `--freetype-color`, `-bold`, `-background-opacity` (0–255), `-outline-thickness` (0/4/6), `-outline-opacity`, `-shadow-opacity`. Android chỉ nhận lúc mở phim. iOS dùng bộ vẽ chữ có thể khác, phải kiểm tra tên tuỳ chọn trong VLCKit.

## 4. Dọn chữ khi nghe tiếng Nhật (J`HeardText.java`, bài thử `tools/tests/heard/T.java`)
- `tidy`: âm hoặc cụm lặp nhiều lần chỉ giữ 2 lần ("ああああああ" → "ああ", "ダメダメダメダメダメ" → "ダメダメ"). Chỉ với chữ châu Á.
- `sounds`: dòng chỉ có tiếng rên, thở thì bỏ, không hiện, không gửi đi dịch. Có công tắc, để sẵn BẬT (Sơn chọn). Giữ lại "はい", "うん", "ううん", "いい", "ええ", "おい", "おお" và mọi câu có dấu hỏi.
- Ý tưởng lấy từ dự án WhisperJAV (giấy phép MIT); mã tự viết.

## 5. Câu tiếng Nhật ngắn hơn (J`AutoSub.makeVad`, `fitVad`)
- Khi biết phim là tiếng Nhật: Silero VAD đổi `maxSpeechDuration` từ 15 xuống **4 giây**. Các số khác giữ nguyên (ngưỡng 0,4; im lặng 0,5; ngắn nhất 0,2). Tiếng khác giữ 15.
- Đổi bộ dò ở lúc không có ai đang nói, để không mất chữ.
- Đo trên 5 đoạn giọng đọc Nhật (50 giây): câu dài nhất 12,1 → 6,8 giây; Haas-ja sai 5,1% cả hai; SenseVoice 11,1% cả hai. **3 giây thì xấu đi** (6,6% và 14,6%). Mẫu nhỏ, chưa phải tiếng phim.

## 6. Bảng tên riêng cho Hy-MT3 (J`NameList.terms`)
Đặt trước lời nhắc, chỉ những tên có trong câu, tối đa 12:

    参考下面的翻译：
    李逍遥 翻译成 Lý Tiêu Dao

Nguồn không phải tiếng Trung thì dùng `Reference the following translations:` và `A translates to B`. Đo: không bảng đúng 1/8 tên, có bảng 8/8.

## 7. Thêm sau buổi sáng (đã vào Android 4.9.1)
- **Bảng Phụ đề riêng, tách khỏi AI** (J`SubDeck.java`): app tự đọc và vẽ file .srt .ass .vtt thay cho trình phát. Nhờ vậy có tên thật, đổi bản ngay, **so sánh hai bản** (A màu đã chọn ở trên, B vàng ở dưới, nút đổi A / B), chỉnh sớm muộn được với mọi file. Phụ đề nằm trong phim vẫn do trình phát vẽ, chỉ liệt kê theo ngôn ngữ. VLC báo giờ thưa (Android khoảng 4 lần mỗi giây) nên phải tự đếm ở giữa.
- **Một thư mục phụ đề** (J`LocalSubs.java`), mở phim là tự lấy: khớp theo mã phim trong tên file, rồi tên phim, rồi ghi nhớ lúc lưu. "Iron Man" không được lấy của "Iron Man 2". Tiếng Việt hiện trước. Trên iOS thư mục hợp lý là thư mục của app trong ứng dụng Tệp.
- **Chữ AI hiện thì phụ đề thường ẩn**, tắt AI thì hiện lại.
- Android chưa có phản hồi trên máy cho mục 7 lúc viết.

## Câu mở đầu để Sơn dán vào phiên iOS
"Anh đang làm app readerPM cho iPhone, repo PrimoGin/readerPM-iOS. Em đọc HANDOFF.md của repo đó và file HANDOFF-iOS-28-12.md anh gửi kèm. Đối chiếu với mã iOS, báo anh mục nào đã có, mục nào thiếu, rồi bàn trước khi làm. Viết tiếng Việt, chỉ dựng khi anh nói build."
