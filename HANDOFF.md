# HANDOFF – readerPM

Tài liệu bàn giao cho phiên làm việc sau. Viết ngày 16/12/2026, cập nhật lần cuối **02/01/2027 21:37 trên nhánh `dev`** (đọc mục 0 trước). Ban đầu viết đối chiếu giữa phiên build cũ trên claude.ai ("Ứng dụng APK đọc file PikPak", 266 lượt, đọc hết từ lượt 0 đến 265) và mã nguồn trong repo lúc này.

> Không có token, mật khẩu hay khoá nào trong file này. Chỉ ghi **tên** secret.

---

## 0. Bắt đầu ở đây (cập nhật 02/01/2027 21:37) – đọc trước nhất

### ▶ Nhánh (từ 31/12/2026, Sơn chốt, theo kiểu readestPM)

| Nhánh | Để làm gì | Đẩy mã lên thì |
|---|---|---|
| **`dev`** | viết mã, HANDOFF; **làm việc ở đây** | không dựng gì |
| **`test/android`** | bản thử, khi Sơn nói "build" | dựng, đăng vào tag `test` |
| **`main`** | bản chính, khi Sơn nói "build X.Y.Z" | dựng, đăng vào tag `latest`, app mời cập nhật |
| `ffmpeg-build` | dựng ffmpeg rút gọn vào release `ffmpeg` | như cũ, giữ lại |

- **Bản thử:** commit trên `dev`, rồi `git push origin dev:test/android`. **Bản chính:** tăng số bản trên `dev`, đẩy `dev:test/android`, kiểm APK, rồi đẩy đúng commit đó vào `main` (`git push origin <sha>:refs/heads/main`). Luôn đi thẳng (fast-forward), không sửa trực tiếp trên `test/android` hay `main`.
- **Không cần `[skip ci]` trên `dev` nữa.** Commit cuối đem đi dựng mà có `[skip ci]` thì GitHub KHÔNG dựng: khi dựng, tạo một commit không có chữ đó. Lời commit cuối chính là ghi chú phát hành.
- Đưa mô hình lên kho mà không dựng app: mục 15cs, `ref=dev`.
- **Trên GitHub chỉ còn 4 nhánh trong bảng** (kiểm ngày 31/12/2026). Sơn đã xoá hết nhánh cũ: `claude/project-thread-4u05yu`, `claude/project-thread-28civd`, `claude/project-thread-uvudqd`, `tdlib-build`, `thu-cohere-nano`, `thu-do-mo-hinh`. Các mục cũ còn nhắc tên chúng là chuyện đã qua; `claude/project-thread-4u05yu` nay là `dev` (cùng lịch sử).
- `test/android` đã chạy đúng: bản thử đầu tiên là commit `6d7338c`, run `52979738125`, APK lên tag `test`.
- Dựng lại TDLib: chạy tay workflow "Build TDLib".

### ▶ Trạng thái mới nhất (02/01/2027 21:37) – đọc cái này trước
- **02/01/2027 21:37: Sơn nói "Dựng rồi build đi em": đã viết xong cả kế hoạch 15cw trên `dev`** (16 lỗi phát phim, nhật ký và tự cứu lỗi ExoPlayer, "Tạo phụ đề cả phim", "Dịch bằng…"), bỏ bước mô phỏng theo lời Sơn. Mô tả và danh sách thử: mục 15cx. **Chưa thử trên máy.** **ĐÃ DỰNG BẢN THỬ:** run `53311690844`, commit `fdb1029`, tag `test`, arm64 97.596.877 B, cùng chứng chỉ, số bản vẫn 4.9.2/58 (tải cài tay), APK có đủ chuỗi mới. `main` không đụng tới. **Chờ Sơn thử** danh sách cuối mục 15cx.
- **01/01/2027 19:57: Sơn thử bản thử `6d7338c`, báo phim trong Tải xuống không mở được bằng VLC.** Đã rà đường phát phim trên máy, ra 16 lỗi: mục 15cw.
- **31/12/2026 21:28: Sơn báo đã xoá secret `GEMINI_TEST_KEY`, khoá Gemini tạm và đã bật xác thực 2 lớp GitHub.** Đã gạch khỏi việc còn mở.
- **31/12/2026 21:27: Sơn đã xoá hết nhánh cũ**, mục "Nhánh" ở trên đã sửa cho khớp. Không đổi mã app, không dựng.
- **31/12/2026 21:17: ĐÃ DỰNG BẢN THỬ qua `test/android`, lần đầu theo nhánh mới, chạy đúng.** Run `52979738125`, commit `6d7338c`, tag `test`, arm64 97.549.589 B, cùng chứng chỉ, số bản vẫn 4.9.2/58, có mã mới. Bản chính (`latest`, `main`) không đụng tới. **Chờ Sơn thử:** danh sách cuối mục 15cv, và 6 mục của 4.9.2.
- **31/12/2026 21:10: rà mã phần phụ đề, đã sửa đủ 22 lỗi trên `dev` (mục 15cv), chưa thử trên máy.** Mã app mới sau 4.9.2 chỉ có phần này. Sơn nói "Build thử": đã dựng, xem dòng trên. Bài thử thêm, chạy trước khi dựng: `python3 tools/tests/{subfile,wait,localmt}/run.py`, `bash tools/tests/aisub/run.sh`, rồi `bash tools/tests/localsubs/run.sh`.
- **31/12 20:35: Sơn chuyển việc sang Claude Code.** `CLAUDE.md` là file Sơn tự viết (cách đưa mã từ `dev` sang `test/android` và `main` mà file đó bảo hỏi: đã chốt, ở mục "Nhánh" ngay trên). Kiểm trước khi dựng: `python3 tools/tests/regex/check.py`, `bash tools/tests/websub/run.sh`, `LC_ALL=C.UTF-8 python3 tools/tests/savesub/run.py`, `node tools/tests/capture/run.js`; có Android SDK thì thêm `gradle :app:compileReleaseJavaWithJavac`. Kiểm sau khi dựng: `bash tools/check_apk.sh test X.Y.Z "chuỗi mới"` (`latest` cho bản chính). Phiên tự tạo nhánh `claude/...` thì đưa mã về `dev`: nhánh đó không dựng được bản thử. **Việc còn mở:** (1) lần dựng đầu qua `test/android`: xong; (2) Sơn thử 6 mục của 4.9.2: màn mô hình mới và cập nhật BKAI, chữ sát đáy khi thanh tua hiện rồi ẩn, menu AI nằm ngang, tai nghe và cuộc gọi, lặp đoạn A–B, phụ đề của trang; (3) chờ Sơn chọn: gom hàng nút trình phát vào ⋯, Whisper turbo qua Groq (15cr); (4) PikPak iPhone có dùng Soniox không: chờ Sơn quay một phim đoạn 1:05–2:10, để tiếng gốc, ở PikPak iPhone và ở readerPM.
- **31/12 20:20: đổi nhánh theo bảng trên.** Phần dựng app đã sửa nhưng lúc đó chưa chạy với `test/android` (nay đã chạy, APK lên đúng tag `test`). Lúc đó chưa có mã app mới nào sau 4.9.2 (nay có 15cv).
- **31/12 17:40: ĐÃ PHÁT HÀNH 4.9.2/58** (`main` = `efe6a6d`, run `52949098776`; bản thử cùng mã: run `52948833152`), arm64 97.543.529 B, cùng chứng chỉ. Lần dựng đầu (`98088aa`) hỏng: sót một chỗ gọi `modelRow` ở trang Dịch phụ đề; javac không có SDK ở đây không báo được lỗi thiếu tham số khi kiểu Android chưa biết.
- **31/12 17:30: Sơn nói "Build 4.9.2".** Bản 4.9.2/58 gồm mọi thứ từ sau 4.9.1: 15cb–15ct. Các mục Sơn chưa thử: tai nghe và cuộc gọi, lặp đoạn, phụ đề của trang, chữ sát đáy, menu nằm ngang, màn mô hình mới.
- **31/12 13:40: đã đo Whisper và BKAI (15cr), chưa đổi app.** BKAI hơn mô hình tiếng Việt đang dùng ở cả 6 bộ thử: Sơn chọn đổi, **đã đưa lên qua nút "Cập nhật" (15cs)**. Whisper để sau.
- **31/12 11:45 Bản thử trước:** run `52903323218`, commit `be64ddc`, arm64 97.541.749 B, cùng chứng chỉ; số bản vẫn 4.9.1/57. Thêm 15cq. **Chờ Sơn thử:** chữ sát đáy, menu AI nằm ngang, ngắt câu ở đoạn nghe mới, tai nghe và cuộc gọi, lặp đoạn, phụ đề của trang. Chưa vào `main`.
- **31/12 trưa: Sơn thử được một phần, kết quả ở 15cp.** Haas-ja v1.5 chạy tốt. 4 lỗi giao diện và phụ đề đã sửa ở 15cq.
- **31/12 09:59 Bản thử trước:** run `52890137421`, commit `64f2883`, arm64 97.539.169 B, cùng chứng chỉ; số bản vẫn 4.9.1/57 (tải cài tay). Gồm 15cn và 15co (giao diện gọn). **Chờ Sơn thử:** hình các trang mới, Haas-ja v1.5 trên phim ở 15cj, tai nghe và cuộc gọi, lặp đoạn, phụ đề của trang. Chưa vào `main`.
- **30/12 22:34 Bản thử trước:** run `52781230941`, commit `bb467d9`, arm64 97.534.301 B, cùng chứng chỉ; số bản vẫn 4.9.1/57 (tải cài tay). Thêm 15cm. File mô hình v1.5 trên kho đã tải lại: đúng sha256, chạy được bằng sherpa 2.0.4 trên Linux. **Sơn thử sáng 31/12:** cập nhật Haas-ja và nghe lại phim ở 15cj rồi so với Cohere; còn tai nghe và cuộc gọi, lặp đoạn, phụ đề của trang. Chưa vào `main`.
- **30/12 20:44 Bản thử trước:** run `52762101240`, commit `671ed41`, arm64 97.499.789 B, cùng chứng chỉ; số bản vẫn 4.9.1/57 (tải cài tay). Thêm TinyASR nghe từng mẩu (15ck). Sơn đã thử, kết quả ở cuối 15ck: khá hơn nhưng còn kém Cohere. Còn chờ thử tai nghe và cuộc gọi, lặp đoạn, phụ đề của trang. Chưa vào `main`.
- **30/12 18:46 Bản thử trước:** run `52743000029`, commit `d381376`, arm64 97.498.961 B, cùng chứng chỉ; số bản vẫn 4.9.1/57 (tải cài tay). Thêm nút "Lưu phụ đề hiện có" (15ci). Sơn đã gửi file, kết quả ở 15cj: TinyASR nghe sót hơn nửa số chữ; chờ Sơn chọn cách sửa. Chưa vào `main`.
- **30/12 16:30 Bản thử trước:** run `52721319647`, commit `2d5c7d8`, arm64 97.498.101 B, cùng chứng chỉ; số bản vẫn 4.9.1/57 (tải cài tay). Thêm: gỡ màn hình khoá (15cg), câu tiếng Nhật dài hơn cho TinyASR và Nano (15ch). Đã mở APK: không còn `PlayService`. **Chờ Sơn thử:** nghe lại phim Nhật bằng TinyASR, tai nghe và cuộc gọi, lặp đoạn, phụ đề của trang. Chưa vào `main`.
- **30/12 14:26 Bản thử trước:** run `52702426707`, commit `3c6c090` (Sơn 14:22: "Ok build"), arm64 97.529.529 B, cùng chứng chỉ; số bản vẫn 4.9.1/57 (tải cài tay). Gồm **15cd, 15cf** (mục 1–7 của 15cb, nút x, TinyASR chạy riêng). Đã mở APK: có `libreaderpm_tinyasr.so` (980.080 B, đủ 7 hàm, căn 16 KB), dịch vụ và màn mới trong manifest. 7 file mô hình `tinyasr-*` tải được từ kho của Sơn, đúng cỡ và SHA-256. **CHƯA thử trên máy**, chờ Sơn thử theo danh sách đã gửi; chưa vào `main`.
- **Bản chính trước: 4.9.1** (versionCode 57), `main` = `e928784`, phát hành 28/12/2026 (Sơn 10:19: "Build 4.9.1 đi em"), run `52216295762` (bản thử cùng commit: `52216023479`). Gồm 15bq → 15bz. APK arm64 96.960.534 B, cùng chứng chỉ, có ở `latest` cả hai repo.
- **Chưa có phản hồi trên máy cho 4.9.1:** giờ chữ trên VLC (app tự vẽ, 15by), so sánh hai bản, dịch phụ đề đang xem (15bv), phụ đề AI phim Nhật (15bs), VLC sang tập kế (15bs), thư mục phụ đề bấm là mở (15bz, chưa dựng thử riêng).
- **28/12 Bản thử hiện tại (tag `test`):** run `52213315576`, commit `4ed7495`, arm64 96.956.854 B, cùng chứng chỉ; số bản vẫn 4.9/56 (tải cài tay). Thêm 15bx, 15by. Chờ Sơn thử; phát hành 4.9.1/57 khi Sơn nói.
- **28/12 09:20 Bản thử trước:** run `52207470770`, commit `0a0242d`, arm64 96.941.366 B, cùng chứng chỉ; số bản vẫn 4.9/56 (tải cài tay). Thêm 15bv, 15bw. Chờ Sơn thử dịch lúc đang xem; phát hành 4.9.1/57 khi Sơn nói.
- **28/12 Bản thử trước:** run `52198062080`, commit `6f7c417`, arm64 96.940.986 B, cùng chứng chỉ; số bản vẫn 4.9/56 (tải cài tay). Thêm 15bu (kiểu chữ phụ đề). Chờ Sơn thử; phát hành 4.9.1/57 khi Sơn nói. Bàn giao cho iOS: `docs/HANDOFF-iOS-28-12.md`.
- **28/12 07:35 Bản thử trước:** run `52193334301`, commit `0dc5c68`, arm64 96.620.115 B, cùng chứng chỉ; số bản vẫn 4.9/56 (tải cài tay). Gồm 15bq, 15bs, 15bt. 07:26 Sơn: tạm ổn, đang gom lỗi. 15bu ở bản sau; phát hành 4.9.1/57 khi Sơn nói.
- **28/12 05:46** Sơn báo 4.9 không qua được ô kiểm tra Cloudflare ("Trình duyệt không được hỗ trợ") → mục **15bq**: đã sửa, bản thử run `52184946290`, commit `e965e3f`, arm64 96.609.559 B; số bản vẫn 4.9/56, phải tải cài tay. **06:08 Sơn thử: trang kiểm tra của Cloudflare và trang bị kẹt đều vào được.** Chưa báo: trang phim còn hiện mục Xem/Tải không. Chưa vào `main`.
- **28/12 05:40** Phiên Claude chat đọc lại HANDOFF, chưa sửa mã. Đang chờ Sơn chọn việc kế và báo kết quả thử 4.9.
- **Bản chính trước:** **4.9** (versionCode 56), `main` = `2d781a8`, phát hành 26/12/2026 18:37 (Sơn 18:34: "em build vào nhánh chính 4.9"), run `51941900557`. Gồm mọi mục 15am → 15bp (gộp thẳng từ nhánh `claude/project-thread-4u05yu`, 104 commit + commit tăng số bản). APK arm64 96.607.919 B, chứng chỉ trùng, có trong `latest` của cả hai repo. Trước đó 4.8.2/55 (`dfb98d8`, 20/12). Repo `PrimoGin/readerPM` đang **công khai** (kiểm lại 28/12; readerPM-iOS và PlayerM cũng công khai).
- **26/12 12:37 Sơn thử `3d90c90`: trang đó đã bắt được link.** Hai chỗ chưa ổn: mục tải và nhật ký ghi "127.0.0.1", và nút X ở dòng tải không bấm được (dòng đã huỷ hiện dấu X chỉ là biểu tượng; bấm vào dòng mở nhật ký, phải "Xoá các mục đã xong"). Sơn hỏi cách tải bên iOS có giống không. → mục **15bc**, dựng ở `62161a2`.
- **26/12 12:52 Sơn: link lấy từ trang không phát được bằng trình phát của app.** VLC thoát luôn; ExoPlayer đọc được độ dài (1:59:04) rồi báo ERROR_CODE_IO_NETWORK_CONNECTION_FAILED. → mục **15bd**, dựng ở `62161a2`.
- **26/12 12:59 Sơn: trang vừa bắt link không vào được nữa** (ERR_TIMED_OUT trên Wi‑Fi). Cùng bản `3d90c90` vào được lúc 12:37; chuyển 4G thì vào được → lúc đầu đoán Wi‑Fi bị trang hoặc nhà mạng chặn tạm; **nguyên nhân chưa rõ** (xem 15bg). App iOS cũng đang không vào được cả Google, kênh iOS đang xem.
- **26/12 13:13 Sơn thử `62161a2` (trên 4G, Wi‑Fi vẫn bị trang chặn):** ExoPlayer xem link lấy từ trang bình thường. VLC chưa phát được phút nào, rồi app bị hệ thống đóng vì treo (ANR: `VlcPlayerActivity.onStop` → `MediaPlayer.stop` trên luồng chính chờ luồng đọc của VLC, luồng này chờ `HlsProxy.load` đang tải một mảnh). → mục **15be**. 13:18 Sơn chọn thêm **"Nhật ký mạng"** vào cùng bản (mục **15bf**). Cả hai dựng ở `fd81351`.
- **26/12 13:35 Sơn gửi Nhật ký mạng (Wi‑Fi):** tách gói nối được máy chủ của trang trong 515 ms (DNS riêng), 30 giây sau trang báo ERR_TIMED_OUT. Chữ "sau 3 ms" là đo sai (WebView chỉ gọi `onPageStarted` khi trang đã về, kể cả trang lỗi), thời gian thật khoảng 30 s. Nghĩa là nối được nhưng không nhận được trả lời: chặn sau khi nối (nhà mạng lọc gói, hoặc phía trang). → mục **15bg** (dựng ở `fe437f4`): đo đúng thời gian, ghi số byte gửi/nhận của mỗi đường tách gói không nhận được gì. 13:39 Sơn đổi sang "Tách tên trang thành nhiều gói nhỏ" trên Wi‑Fi vẫn không vào được → không phải kiểu tách gói; không đổi mặc định. 13:54 Sơn: trình duyệt trong app readerPM **iOS** không vào được cả Google, cả trên 4G (kênh iOS đang xem, chưa rõ Safari). Không có bằng chứng Wi‑Fi nhà Sơn mất mạng. **Nguyên nhân Android không vào trang trên Wi‑Fi vẫn chưa rõ.** 13:55 Safari vào Google bình thường (mạng ổn). Đoán: nhà mạng Wi‑Fi lọc được kiểu tách gói. 14:00 Sơn chọn "Làm đi": tách gói tự đổi kiểu khi máy chủ im lặng → mục **15bi** (dựng ở `fe437f4`).
- **26/12 13:38 Nhật ký mạng tiếp (dòng sau 13:36 là 4G):** trình phát mở danh sách lấy từ trang 5 ms; mảnh 0 131 KB/2,1 s, mảnh 1 531 KB/8,4 s, mảnh 2 1446 KB/21,7 s, đều qua tách gói: mỗi kết nối chỉ khoảng 65 KB/s, chậm hơn tốc độ phim cần. Tải về được vì chạy 8 kết nối cùng lúc. → mục **15bh** (dựng ở `fe437f4`): `HlsProxy` lấy trước 5 mảnh song song, xin trước khi mảnh đang phát về. 13:50 Sơn: lần đó là VLC (ExoPlayer cùng link phát được). VLC mặc định chờ đủ 20 s phim mới bắt đầu (mức đệm "Lớn"), ExoPlayer chỉ ~2,5 s; ở ~65 KB/s một kết nối thì VLC phải chờ hơn 1 phút. Thêm vào 15bh: VLC qua `HlsProxy` chỉ chờ 3 s và không dùng bộ đọc trước riêng của VLC.
- **26/12 14:20 Nhật ký mạng trên `fe437f4`:** Wi‑Fi: kiểu "many" (Sơn đã chọn tay) bị cắt ngay sau lời chào (reset), app tự đổi sang "both" thì máy chủ trả lời lời chào; nhưng 60 s sau trang vẫn ERR_TIMED_OUT. 4G: trang về sau 14 s. Mỗi dòng tách gói hiện 2 lần: 2 kết nối cùng lúc (app tự tải trang qua DNS riêng bằng OkHttp, rồi trình duyệt tự thử). 14:22 Sơn: trên Wi‑Fi chưa mở được lần nào, 4G thì được. → mục **15bj** (dựng ở `54b04af`): ghi số byte nhận/gửi khi đường tách gói đóng, ghi lần app tự tải trang, sửa đo giờ.
- **26/12 14:50 Nhật ký Wi‑Fi trên `54b04af`:** "many" bị reset ngay sau lời chào; "both" có trả lời nhưng một đường nhận 2.772 B rồi bị đóng ngay (app tự tải báo SSLHandshakeException connection closed), đường kia nhận 1.386 B rồi im 30 s → hết giờ. Đọc: cả hai đều đúng 1–2 gói TCP đầy đủ rồi bị cắt/rớt giữa lúc bắt tay; máy chủ không tự cắt lúc đó, gói đầy đủ về được nên không phải lỗi MTU, 4G cùng mã qua được nên không phải lỗi chuyển tiếp của app. Nhiều khả năng nhà mạng Wi‑Fi có máy lọc ghép lại được lời chào đã tách, đọc ra tên trang chậm một nhịp rồi chặn. App đang chấm "both" là được chỉ vì có trả lời đầu. 14:54 Sơn: "Làm đi" → mục **15bk** (dựng ở `e2d3865`). Đề xuất: chấm kiểu theo cả đường (đóng mà nhận < vài KB = hỏng trên mạng đó, lần sau thử kiểu khác: tcp, tls, plain chưa thử) và thêm kiểu tách có nghỉ 0,2–0,5 s giữa các mảnh. Có thể không kiểu nào qua; khi đó Wi‑Fi chỉ còn 4G/VPN.
- **Bản thử trước (26/12):** run `51939675155`, commit `b96d880` (26/12 18:16, Sơn nói Build 18:13): có 15bo. APK arm64 96.607.559 B, cùng chứng chỉ, có `assets/quicsend.js` và mã mới. **18:17–18:19 Sơn (Wi‑Fi):** nút Play bấm được, hiện mục tải có link; "gửi dữ liệu qua HTTP/3: …(POST) trả 200 sau 601 ms, 45 KB" → 15bo chạy. Nhưng phim không phát (trình phát trang báo không phát được; VLC, Exo cũng không): máy chủ chứa mảnh phim (tên phụ của trang) bị cắt với mọi kiểu tách, đi thẳng cũng reset, và qua Cronet cũng `ERR_CONNECTION_RESET` (mã -101 là TCP, tức Cronet không dùng QUIC với máy chủ đó, rơi về TCP). `HlsProxy`/trình tải của app chưa dùng Cronet. Một POST tới đường dẫn kiểm tra của Cloudflare (`/cdn-cgi/challenge-platform/…`) vẫn đi đường thường và bị reset (không qua fetch/XHR đã bọc). **18:24 Sơn: Chrome trên Wi‑Fi nhà cũng không phát được phim đó** → máy chủ mảnh phim bị chặn hẳn trên Wi‑Fi đó, cả HTTP/3. Dừng sửa phần này: trang và lần gửi dữ liệu qua HTTP/3 chạy được (15bl–15bo giữ lại), nhưng xem/tải phim của trang này trên Wi‑Fi nhà thì dùng 4G. **18:26 Sơn: sang 4G thì nút Play lại không chạy** (lỗi do 15bo): `quicsend.js` đã gắn vào WebView lúc ở Wi‑Fi vẫn chạy trên 4G; `WebQuic.send` thấy máy chủ không đi thẳng trên mạng di động nên trả "0", và mã trả lỗi `Failed to fetch` cho trang thay vì để trang tự gửi. 18:32 Sơn: "Làm đi" → mục **15bp**; 18:34 Sơn: "em build vào nhánh chính 4.9" → phát hành **4.9**/56 (`2d781a8`, run `51941900557`, 18:37). Tạm thời: đóng hẳn app rồi mở lại khi đang ở 4G. **18:26 nhật ký 4G (sau khi mở lại app):** trang qua tách gói trả 200, Play chạy, bộ chuyển của trình phát lấy 8 mảnh đầu (~0,7–1,4 MB mỗi mảnh, 1,7–5,3 s/mảnh) → đường tải mảnh trên 4G ổn. **18:31 Sơn: VLC phát được link lấy từ trang trên 4G** (chưa thử tua).
- **Bản thử trước:** run `51938640686`, commit `56ce564` (26/12 18:06): có 15bn. APK arm64 96.603.115 B. **18:08 nhật ký Sơn (Wi‑Fi, bấm Play):** trang chính qua HTTP/3 trả 200; 36 file con qua HTTP/3 được (200 × 31, 302 × 5); **lần trang gửi dữ liệu (POST) lên máy chủ chính để xin link phim đi đường thường và bị reset** → đó là chỗ hỏng nút Play. Thêm một lỗi của 15bm: file con bị chuyển hướng (302) đang bị đổi thành 200 rỗng (không theo chuyển hướng). Đề xuất cho Sơn (chưa làm, chờ đồng ý): với máy chủ đã đi thẳng, chèn mã vào trang bọc `fetch`/`XMLHttpRequest`, yêu cầu không phải GET tới chính máy chủ đó thì đưa phương thức, header, thân qua cầu JS cho app gửi bằng Cronet rồi trả kết quả cho trang; file con theo chuyển hướng. **18:10 Sơn: "Làm đi" → mục 15bo (dựng ở `b96d880`, 18:13 Sơn nói Build).**
- **Bản thử trước:** run `51937431668`, commit `1e3d68c` (26/12 17:56, Sơn nói Build 17:51): có 15bm. APK arm64 96.602.775 B (+2,9 MB vì Cronet, `libcronet.119.0.6045.31.so` 5,0 MB), cùng chứng chỉ, có mã mới. Lần dựng đầu `9386f14` (run `51937250229`) hỏng ở `processReleaseMainManifest`: AGP 9 báo namespace `org.chromium.net` trùng giữa cronet-embedded, cronet-common, cronet-api; sửa bằng `android.uniquePackageNames=false` trong `gradle.properties`. **17:57–17:58 nhật ký Sơn (Wi‑Fi):** sau ~70 s thử các kiểu tách (tls và slow mỗi kiểu im 30 s), 17:58:39 chuyển đi thẳng, 17:58:41 "trang (qua HTTP/3): … trả 200 sau 432 ms", trang xong sau 1,3 s. HTTP/3 qua được bộ lọc. **18:00 Sơn: trang vào được nhưng không hiện mục tải, nút Play của trình phát trang không chạy.** Nhật ký lúc bấm Play (18:01) chỉ có dòng trang chính qua HTTP/3, không có dòng tách gói nào cho máy chủ khác. 18:02 Sơn: "Làm đi" → mục **15bn** (ghi nhật ký file con; dựng ở `56ce564`, 18:04 Sơn nói Build) để tìm chỗ hỏng. 18:05 Sơn gửi nhật ký của một trang khác (bản `1e3d68c`): trang đó vào được qua tách gói trên Wi‑Fi bình thường. Ý rút ngắn lần đầu (chưa làm, chưa bàn): coi đường "có trả lời lời chào rồi im" là hỏng sau ~8 s thay vì chờ 30 s; hoặc 2 lần tải trang lỗi liên tiếp với một máy chủ thì chuyển HTTP/3 luôn. Sau lần đầu app nhớ 7 ngày nên vào ngay.
- **Bản thử trước nữa:** run `51935011681`, commit `1096fa9` (26/12 17:33): có 15bl. APK arm64 93.721.587 B. **17:35 nhật ký Sơn (Wi‑Fi):** 15bl chạy đúng (mọi kiểu thua → "từ nay trang này đi thẳng", tải lại 2 lần, không còn dòng tách gói) nhưng đi thẳng cũng bị reset sau ~0,15 s; 17:35:54 tự bỏ đi thẳng. **17:37 (có lẽ đã tắt hẳn Tách gói, mở lại app):** vẫn reset sau 0,2–1,2 s. Nghĩa là lần 17:21 vào được có lẽ là may (trình duyệt còn nhớ đường HTTP/3 từ lần vào bằng 4G lúc 17:13), không phải vì đi thẳng. Trên Wi‑Fi đó trang hiện chỉ vào được bằng 4G hoặc VPN. **17:38 Sơn xác nhận: tắt hẳn Tách gói vẫn không vào được.** ~~Kết luận: bị chặn hẳn~~ **Sửa 17:40:** Sơn nói Chrome và Iceraven vào được trang trên cùng Wi‑Fi; Chrome tắt DNS bảo mật vẫn vào được. Vậy khác biệt nằm ở trình duyệt: Chrome/Iceraven có ECH (giấu tên trang, khoá lấy từ bản ghi HTTPS qua DNS) và HTTP/3 (QUIC); WebView trong readerPM có lẽ không dùng được (WebView của máy, DNS hệ thống). **17:47 Sơn: Chrome tắt "Experimental QUIC protocol" thì KHÔNG vào được** → bộ lọc Wi‑Fi chỉ đọc TLS trên TCP; HTTP/3 (QUIC, UDP) qua được. WebView không đi được HTTP/3 vì phải nối TCP trước mới biết Alt-Svc, mà TCP bị cắt. Đề xuất cho Sơn (chưa làm, chờ đồng ý): thêm Cronet (cronet-embedded, ~4–8 MB) và với máy chủ đã bị đánh dấu đi thẳng (15bl) thì `shouldInterceptRequest` tải GET của máy chủ đó bằng Cronet với `addQuicHint(host, 443, 443)` rồi đưa WebView; POST/đăng nhập có thể chưa chạy (WebView không đưa thân yêu cầu); chưa làm cho tải/phát phim. **17:48 Sơn: "Làm đi" → mục 15bm (dựng ở `1e3d68c`, 17:51 Sơn nói Build).** Còn chờ: VLC phát link lấy từ trang trên 4G. 15bl giữ (vô hại: đi thẳng lỗi thì tự quay lại tách gói).
- **Bản thử trước:** run `51918608476`, commit `e2d3865` (26/12 15:00, Sơn nói Build 14:57): có 15bk. APK arm64 93.718.735 B. **17:12 nhật ký của Sơn (Wi‑Fi):** cả 6 kiểu tách và cả "plain" đều thua. `many`, `tcp`, `slow2`, `plain` bị reset ngay sau lời chào; `both`, `tls`, `slow` nhận 1.386–2.772 B bắt tay của máy chủ rồi bị cắt hoặc im 30 s. Trình duyệt chỉ gửi đúng lời chào 517 B. 4G vào trong 2,4 s. Kết luận: bộ lọc nhà mạng Wi‑Fi ghép lại được mọi kiểu tách bằng thời gian/độ dài; tách gói thường không qua được. Đề xuất cho Sơn (chưa làm): (1) thêm kiểu lừa bằng TTL thấp như ByeDPI (gói giả và gửi lệch thứ tự, không cần root), có thể vẫn thua; (2) trên Wi‑Fi đó dùng 4G hoặc VPN; có thể thử trước app ByeByeDPI để biết kiểu TTL có qua được không rồi mới code. **17:16 Sơn chọn (2) thử ByeByeDPI trước** (bằng Chrome, tắt tách gói readerPM; thử mặc định → disorder → fake TTL ~8). Có kết quả mới code (1); không cách nào qua thì dừng. **17:21 Sơn: tắt tách gói thì trang vào được trên Wi‑Fi** (đi thẳng, 1,7 s), nên không cần ByeByeDPI. Lý do em đoán: WebView đi thẳng tự dùng ECH (Cloudflare) hoặc HTTP/3 (QUIC); qua proxy CONNECT thì Chromium gửi ClientHello thường lộ SNI, và không dùng QUIC. OkHttp (app tự tải trang) cũng bị reset. 17:23 Sơn: "Làm đi" → mục **15bl** (dựng ở `1096fa9`, 17:30 Sơn nói Build): trang bị cắt với mọi kiểu tách trên một mạng thì tự đi thẳng trên mạng đó, nhớ 7 ngày, tự tải lại trang; bỏ lần app tự tải trước cho trang đó. VLC với link lấy từ trang vẫn chưa có kết quả.
- **Bản trước đó:** run `51915045241`, commit `54b04af` (26/12 14:24): 15bj.
- **Bản trước nữa:** run `51913542627`, commit `fe437f4` (26/12 14:11): 15bg + 15bh + 15bi.
- **Bản trước nữa:** run `51909047645`, commit `fd81351` (26/12 13:28): 15be + 15bf.
- **Bản trước nữa:** run `51906893070`, commit `62161a2` (26/12 13:07): 15bc + 15bd. ExoPlayer phát được link lấy từ trang; VLC không.
- **Bản trước nữa:** run `51902505817`, commit `3d90c90`, 26/12/2026 12:25, `readerPM-arm64-v8a.apk` 93.711.275 byte, cùng chứng chỉ (SHA-256 `c7506ac4…a676`). Gồm 15at → 15bb (Sơn 12:22: "Build"). Đã mở APK: có `assets/capture.js` và mã mới (foundText, webViewOn). Chưa thử trên máy. Bản thử trước: run `51790647257`, `723317b` (25/12 20:16, 93.705.816 byte).
- **26/12 12:06 Sơn gửi 2 nhật ký của phim Sơn thử trên `723317b`:** lượt 25/12 23:42 xong 708 MB, chỉ 1 mảnh 404 (máy chủ báo code=4008 not found) và được ở vòng hỏi lại 1. Lượt 22:58 nhiều mảnh 404 ngay đầu, IP khác (một nút cache khác); nhật ký Sơn dán bị cắt nên chưa rõ kết quả. Có vẻ nút cache chưa có mảnh, hỏi lại sau là được: vòng hỏi lại làm đúng việc. Sơn cũng báo **có trang không bắt được link video nữa** (app iPhone vẫn bắt được) → mục **15az** (dựng ở `3d90c90`). 12:13 Sơn gửi video màn hình: trang tải bình thường và **phim phát được** nhưng không hiện mục tải (Xem/Tải), nên nghi vấn tải lại trang của 15az không phải nguyên nhân của trang này. Nguyên nhân có lẽ: Android chỉ bắt link theo đuôi địa chỉ (.m3u8, .mp4…), iOS bắt cả theo nội dung trả về (`CaptureScript.swift`). 12:14 Sơn hỏi đã so với iOS chưa (iOS cùng trang vẫn hiện HLS): đã chuyển cách bắt link của iOS sang Android, mục **15ba** (dựng ở `3d90c90`). 12:19 Sơn: trước đây Android vẫn bắt được trang này (không nhớ bản thử nào). Rà lại: phần bắt link không đổi từ 17/12 (chỉ thêm chép header ở 15ay); tìm ra một lỗ hổng cũ: yêu cầu đi qua service worker của trang không được dò link (mục **15bb**), hợp với "trước bắt được, giờ không". Đã sửa, dựng ở `3d90c90`.
- **Nhật ký từ `43959e5` (Sơn 20:00):** link không hết hạn (đọc lại danh sách y như cũ), 1 luồng cũng vậy. Các mảnh nằm trên kho ảnh của một CDN lớn (đuôi .png), trả 404 kèm JSON ~250 byte lúc có lúc không: một mảnh lần đầu 404, 11 giây sau được; ba mảnh bị bỏ sau ~15 giây. Trang vẫn phát phim bình thường từ đầu. → mục **15ay**.
- **Sơn thử `3f3f90b` (19:00–19:36):** phim không còn chết sau 8 lần, nhưng dòng tải cứ hiện "Link hết hạn, đang mở lại trang" (từ 28%, 198/701 MB), cả khi đặt 1 luồng. Link danh sách không có token hay hạn dùng; mở thẳng thì gặp trang chặn của Cloudflare. Nghi máy chủ từ chối theo tốc độ chứ không phải hết hạn: mục **15ax** thêm nhật ký tải, tự chậm lại, ghi đúng lý do.
- **Làm hôm 25/12 (Claude Duet; phiên Claude chat hết hạn mức từ chiều 24/12):**
  - **15at:** hai bản sửa 6 lỗi (viết song song 24/12) đã gộp làm một ở `e24afa6`, lấy bản `uvudqd` làm gốc.
  - **15au:** tải phim chia mảnh theo cách bản iPhone: link mảnh hết hạn thì hỏi lại danh sách ngay; lần nào tải thêm được thì không tính lượt; link danh sách hết hạn thì mở lại trang ngầm lấy link mới; không được thì tạm dừng, giữ phần đã tải, có nút quả địa cầu. Sửa lỗi "404 rồi sau 8 lần chết hẳn".
  - **15av:** chỉnh phụ đề (sớm muộn, cỡ chữ, vị trí), bảng tên riêng khi dịch, phụ đề song song (bản dịch trên, tiếng gốc nhỏ dưới) như iOS.
  - **Bài thử:** `tools/tests/hls/run.sh` (cách chạy ở 15au), 45/45 đạt (15ax thêm 10, 15ay thêm 5, 15az thêm 1, 15bc thêm 1); `node tools/tests/capture/run.js` 4/4.
  - **15aw:** sửa app văng ở viên "Chuẩn bị phụ đề" (`WaitCard`, log Sơn gửi 18:30) và 2 chỗ cùng kiểu. Bản `3f3f90b` và mọi bản từ 15w (20/12, gồm 4.8 → 4.8.2) đều còn lỗi này; có trong bản thử mới.
  - **15bp (vào 4.9, `2d781a8`):** sửa lỗi của 15bo: khi app không nhận gửi qua HTTP/3 (vd. đã sang 4G, máy chủ không bị chặn ở đó) thì trang tự gửi như bình thường, không báo lỗi; nút Play trên 4G chạy lại mà không cần đóng app.
  - **15bo (dựng ở `b96d880`):** trang của máy chủ đã đi thẳng có thêm mã `quicsend.js`: lần trang gửi dữ liệu (fetch/XHR không phải GET) tới chính máy chủ đó được chuyển cho app gửi qua HTTP/3 rồi trả kết quả lại; file con qua HTTP/3 đi theo chuyển hướng (trước bị đổi thành 200 rỗng).
  - **15bn (dựng ở `56ce564`):** Nhật ký mạng ghi file con của trang: mỗi file lỗi (máy chủ, đường dẫn ngắn, lấy/gửi, lỗi hay mã trả về); file qua HTTP/3 gộp theo máy chủ và mã mỗi ~10 s; lần trang gửi dữ liệu (POST…) tới máy chủ đã đi thẳng thì ghi là đi đường thường, có thể bị cắt.
  - **15bm (dựng ở `1e3d68c`):** trang đã chuyển sang đi thẳng (15bl) thì app tải trang và các file của trang đó qua HTTP/3 bằng Cronet (bộ máy mạng của Chrome, `org.chromium.net:cronet-embedded:119.6045.31`), báo trước cho Cronet đi HTTP/3 ngay. Chỉ GET/HEAD; đăng nhập/gửi biểu mẫu có thể chưa chạy; tải/phát phim chưa đụng.
  - **15bl (dựng ở `1096fa9`):** trang bị cắt với mọi kiểu tách gói (và cả không tách) trên một mạng thì tự đi thẳng trên mạng đó (Wi‑Fi và 4G nhớ riêng, 7 ngày), trình duyệt tự tải lại trang; app không tự tải trước trang đó nữa; đi thẳng cũng lỗi thì lần sau quay lại tách gói.
  - **15bk (dựng ở `e2d3865`):** tách gói chấm kiểu theo cả kết nối (trình duyệt chưa gửi gì sau lời chào mà đường đã đóng = bị cắt giữa lúc bắt tay → kiểu đó bỏ qua trên mạng đó, lần sau thử kiểu khác); thêm 2 kiểu có nghỉ: "slow" (như cách đầu, nghỉ 0,3 s) và "slow2" (3 phần, nghỉ 0,5 s).
  - **15bj (dựng ở `54b04af`):** Nhật ký mạng: mỗi đường tách gói khi đóng ghi đã nhận/gửi bao nhiêu (nhận rất ít sau hơn 20 s thì ghi rõ); lần app tự tải trang qua DNS riêng (OkHttp) ghi mã trả về hoặc lỗi; giờ trang đo theo từng địa chỉ (hết lẫn "24 ms").
  - **15bi (dựng ở `fe437f4`):** tách gói giữ lời chào TLS của trình duyệt; máy chủ im 6 s thì nối lại và gửi bằng kiểu tách khác (cuối cùng là không tách); kiểu được thì nhớ theo máy chủ + loại mạng (Wi‑Fi/di động) cho lần sau.
  - **15bh (dựng ở `fe437f4`):** `HlsProxy` lấy trước 5 mảnh cùng lúc (trước là 2, sau khi mảnh hiện tại về), giữ 16 mảnh, bỏ mảnh lấy trước khi người xem tua đi chỗ khác; VLC qua `HlsProxy` chỉ chờ 3 s phim trước khi phát (trước 20 s).
  - **15bg (dựng ở `fe437f4`):** Nhật ký mạng đo thời gian trang từ lúc gửi yêu cầu (không còn "3 ms" sai); tách gói ghi dòng "nối được nhưng không nhận được gì trong N s (đã gửi X B, kiểu …)"; mỗi dòng ghi loại mạng [Wi-Fi]/[4G/5G].
  - **15bf (dựng ở `fd81351`):** Cài đặt → Ứng dụng → "Nhật ký mạng" (Sao chép, Xoá): trang mở/lỗi/mã trả về, tách gói nối được hay không, trình phát mở danh sách và từng mảnh (bao lâu, cách nào).
  - **15be (dựng ở `fd81351`):** dừng VLC ngoài luồng chính (hết treo app khi đóng); trình phát xin mảnh mỗi cách 1 lần, chờ nối 8 s, đường không tới được thì bỏ cả cách không tên trang của đường đó; đóng trình phát thì `HlsProxy` ngừng tải trước.
  - **15bd (dựng ở `62161a2`):** trình phát (VLC và ExoPlayer) phát danh sách lấy từ trang qua `HlsProxy`, đi qua tách gói như trình duyệt và tải về; `HlsProxy` có 2 đường như tải về.
  - **15bc (dựng ở `62161a2`):** không còn chữ 127.0.0.1 (ghi "danh sách lấy từ trang · mảnh ở <máy chủ>"); danh sách lấy từ trang lưu vào máy như iOS nên tải tiếp được sau khi đóng app; nút X như iOS ("Bỏ tải?" rồi bỏ dòng), dòng lỗi/huỷ có X xoá khỏi danh sách.
  - **15bb:** dò link video cả ở các yêu cầu đi qua service worker của trang.
  - **15ba:** bắt link video như iOS: script chèn vào mọi khung trước khi trang chạy, nhận ra danh sách HLS theo nội dung (#EXTM3U) và kiểu file, thẻ video, blob:, Worker (`assets/capture.js`).
  - **15az:** sửa nghi vấn trang không bắt được link (trình duyệt không tải lại trang đầu khi proxy tách gói đã do việc tải bật trước), nhật ký mỗi mảnh một dòng, vòng hỏi lại kéo dài khi còn lấy được mảnh.
  - **15ay:** mảnh 404 để dành, hỏi lại 6 vòng (~6 phút) rồi mới bỏ; hỏi như trang (chép header trang gửi, 404 cũng thử không Referer); đổi đường qua tách gói / đi thẳng, nhớ cách được theo từng máy chủ; nhật ký ghi cách, đường, IP, lời báo lỗi của máy chủ.
  - **15ax:** tải phim chia mảnh: nhật ký tải (chạm vào dòng tải → "Sao chép nhật ký"), tự giảm luồng và nghỉ khi máy chủ từ chối, chỉ mở lại trang khi chính danh sách bị từ chối, bỏ qua một đoạn mất hẳn rồi tải tiếp phần sau.
- **Giới hạn đã biết:** ExoPlayer không dời giờ được phụ đề có sẵn trong phim; VLC đổi cỡ chữ phụ đề có sẵn phải tự mở lại phim (1,5 giây); Hy-MT3 chưa dùng bảng tên riêng; mở lại trang chưa làm cho việc tải có tiếng tách riêng (`url2`). Việc tải đã báo "Lưu lỗi" ở bản `cb782c3` phải tải lại từ đầu (bản cũ đã xoá phần đã tải); việc còn đang chờ thử lại thì tải tiếp được.
- **Chờ Sơn thử bản thử mới:** tải lại phim đang dừng **từ trang** (để app chép được header trang gửi; việc tải cũ không có), để chạy hết các vòng hỏi lại (~6 phút sau khi các mảnh khác xong), rồi chạm vào dòng → "Sao chép nhật ký" gửi lại; "Chỉnh phụ đề" trên VLC và ExoPlayer; bật dịch xem tiếng gốc dưới bản dịch, thêm thử bảng tên riêng.
- **Repo `PrimoGin/readerPM` đang CÔNG KHAI** (Sơn chuyển 25/12 ~18:22 để GitHub Actions chạy miễn phí; lần đầu bị chặn vì thanh toán). Ai cũng đọc được HANDOFF và mã: không ghi chuyện riêng của Sơn, không ghi khoá, mật khẩu, token.
- ~~Nhắc Sơn xoá secret `GEMINI_TEST_KEY` và khoá Gemini tạm nếu chưa xoá.~~ **Xong, Sơn báo 31/12/2026.**
- **Bản iPhone** ở repo `PrimoGin/readerPM-iOS` và phiên riêng; phiên này chỉ làm Android. Handoff chung về dịch và nghe AI: `docs/HANDOFF-dich-va-nghe-AI.md`. Việc ngày 28/12 cần đưa sang iOS: `docs/HANDOFF-iOS-28-12.md`.
- **Ranh giới đã chốt với Sơn (20/12):** không gắn Torrentio, kho Stremio hay bộ tìm torrent; không đăng nhập TorBox bằng phiên web để lách API trả phí.
- Lịch sử từng đợt (15am → 15as, các bản thử 21/12 → 24/12, danh sách gom 20/12) nằm ở mục 15 và bảng các lần dựng dưới đây.

Mục này viết để một chat Claude mới (claude.ai, không có bộ nhớ của kênh) làm tiếp được một mình. Đọc mục 0 → 1 → 14, rồi mục 15 (từ 15j trở đi là phần phụ đề AI; phát hành 4.6.7 → 4.7: mục 17; 15v → 15al đã vào 4.8 → 4.8.2; 15am, 15an, 15ao chỉ ở bản thử). Chữ "CHƯA dựng" trong tiêu đề các mục cũ là lúc viết; bảng các lần dựng dưới đây ghi mục nào vào bản nào. Dự án trình phát máy tính PlayerM: mục 16 (repo riêng `PrimoGin/PlayerM`).

**Câu mở đầu Sơn dán vào chat mới:** "Anh đang làm app Android readerPM. Repo PrimoGin/readerPM, nhánh dev. Em đọc HANDOFF.md (mục 0, 1, 14 và các mục 15 mới nhất ở cuối) rồi làm tiếp với anh. Nhớ: viết tiếng Việt, bàn với anh trước, chỉ dựng bản khi anh nói build, làm đến đâu ghi HANDOFF đến đó." Nếu chat không đọc được repo thì Sơn tải `HANDOFF.md` từ nhánh `dev` rồi gửi kèm.

**Đang ở đâu**
- **Nhánh làm việc:** `dev` (xem "Nhánh" ở đầu mục 0). Trước 31/12/2026 là `claude/project-thread-4u05yu`, tách từ `main` 4.6.6 (`ed0bb4b`) ngày 17/12. Các mục 0b, 3, 13 nhắc nhánh `claude/project-thread-28civd` là chuyện cũ.
- **Bản chính thức (tag `latest`, app tự cập nhật từ đây):** **4.9.2** (versionCode 58), phát hành 31/12/2026 17:38, `main` = `efe6a6d`, run `52949098776`. Bản kế: Sơn chọn số. Các lần phát hành: 4.9.1/57 (`e928784`, 28/12, 15bq → 15bz), 4.9/56 (`2d781a8`, 26/12, 15am → 15bp), 4.8.2/55 (`dfb98d8`, 20/12, 15al), 4.8.1/54 (`e2c6fbe`, 20/12, 15ak), 4.8/53 (`9da9d0c`, 20/12, 15v–15aj), 4.7/52 (`f30a613`, 19/12 ~23:00, 15u), 4.6.9/51 (`09d41d0`, 15t), 4.6.8/50 (`728dd12`, 15s), 4.6.7/49 (`505157d`, 19/12, 15 → 15r; mục 17), 4.6.6/48 (17/12).
- **Bản thử mới nhất (tag `test`, pre-release trên repo public `PrimoGin/readerPM-Public-APK`):** run `51939675155`, commit `b96d880` (26/12 18:16, 96.607.559 byte, 15ap → 15bo); trước đó `56ce564`, `1e3d68c`, `1096fa9`, `e2d3865`, `54b04af`, `fe437f4`, `fd81351`, `62161a2`, `3d90c90`, `723317b` (25/12 20:16), `43959e5`, `3f3f90b`, `cb782c3`. Chứng chỉ phải là SHA-256 `c7506ac4b341d6f2e858e56e09cdb2d4c0b76cc1335640d8775efb762896a676`. Trong release `test` còn sót file `readerPM-armeabi-v7a.apk` cũ ngày 17/12 (không dùng).
- **Mọi mục 15a → 15av đã dựng** (bản thử hoặc phát hành); 15am → 15av chỉ ở bản thử. 15aw, 15ax: dựng ở `43959e5`; 15ay ở `723317b`; chỉ ở bản thử. 15az, 15ba, 15bb ở `3d90c90`; 15bc, 15bd ở `62161a2`; chỉ ở bản thử. 15be, 15bf ở `fd81351`. 15bg, 15bh, 15bi ở `fe437f4`; 15bj ở `54b04af`; 15bk ở `e2d3865`; 15bl ở `1096fa9`; 15bm ở `1e3d68c`; 15bn ở `56ce564`; 15bo ở `b96d880`; 15bp không dựng thử riêng, vào thẳng **4.9** (`2d781a8`).

**Các lần dựng bản thử trên nhánh `claude/project-thread-4u05yu` cũ** (đều lên tag `test`, cùng chứng chỉ):

| Run | Commit | Nội dung | APK arm64 |
|---|---|---|---|
| 50063741639 | eeff98f | Trình tải kiểu IDM/MDM, yt-dlp, ffmpeg (15) | 80,6 MB |
| 50078748914 → 50096779686 | 469b546 → eb2c300 | Icon/menu, danh sách HLS, link PikPak trong Telegram (15a–15d) | 80,6 MB |
| 50120737562 → 50142160604 | d414cbe → fbfe3a5 | Tab Tải xuống, Thư mục trên máy, xoay trình phát, file ẩn, bài tiếp, giữ metadata (15e–15i) | 80,7 MB |
| 50178148293, 50181667325 | 709c2e1, cbd0186 | Phụ đề AI của PikPak cho ExoPlayer, VLC | 80,7 MB |
| 50200618033, 50217645460 | 56c3d2d, 46ea9ef | Phụ đề AI trên máy: SenseVoice + Gemini, sửa lỗi phim trên máy (15j) | ~91 MB |
| 50223824025 | 222d089 | Zipformer tiếng Việt, Hy-MT3 dịch trên máy, mục Phụ đề (15k) | 93 MB |
| 50267924472 | 28470c4 | Sửa Hy-MT3 lẫn tiếng, 5 cải tiến (15l, 15m) | 93.080.812 B |
| 50295820979 | 59f8479 | SenseVoice nghe chuẩn hơn (15n) | 93.082.008 B |
| 50330095953 | cc8ccca | Parakeet Ultra (15o) | 93.083.652 B |
| 50347872024 | 6692302 | Nghe lại bằng Parakeet để so với SenseVoice (15p) | 93.084.896 B |
| 50450347383 | bfcc566 | Nhãn mô hình, ẩn Parakeet cho phim châu Á (15q) | 93.084.924 B |
| 50452066906 (+ main 50452310016) | 505157d | **Phát hành 4.6.7** (15 → 15r) | |
| 50456243943 (+ main 50456516463) | 728dd12 | **Phát hành 4.6.8** (15s, menu AI vuốt được) | |
| 50483042947 | 8b6f861 | Ghi lý do app tự thoát (15t) | |
| 50484023397 (+ main 50484254877) | 09d41d0 | **Phát hành 4.6.9** (15t) | |
| 50507076734 (+ main 50507338409) | f30a613 | **Phát hành 4.7** (15u, nghe trước phim web) | |
| 50509146399, 50511854734 | f85460f, b3ed421 | 15v: đọc trước phim web, tự tải mảnh HLS | |
| 50553595305, 50563340746 | 841d4b3, 907e1b5 | 15w: Chờ phụ đề | |
| 50579961132 | 86f59c3 | 15x: Groq dự phòng, tên Hán-Việt/Romaji | |
| 50585323812, 50587584983, 50589072014 | e78f653, 0aea25a, a72ee0d | 15y–15af: Xem ngay, TorBox, chọn file torrent, dọn dung lượng, sửa ANR, tải tiếp torrent | |
| 50592684378 | 36064ee | 15ag–15ai: Groq chọn được, vào phim torrent nhanh, seed/leech | |
| 50597553148 (+ main 50597828345) | 9da9d0c | **Phát hành 4.8** (15v–15aj) | |
| 50598450639 (+ main 50598718979) | e2c6fbe | **Phát hành 4.8.1** (15ak, VLC đọc HLS có đầu giả) | |
| 50602787781 (+ main 50603058937) | dfb98d8 | **Phát hành 4.8.2** (15al, sửa OutOfMemory HlsProxy) | 93.136.496 B |
| 50606033844 | 7c40295 | 15am: Qwen3-ASR, Haas-ja, Moonshine, DPDFNet; đưa mô hình lên asr-models | |
| 50611021644 | 0f8f435 | 15an: log khi app tự thoát | 93.665.808 B |
| 50822099582 | dad29ef | 15ao: Giao diện Fragma | 93.675.816 B |
| 50825822768 | bc59ab3 | 15ao: sửa 3 lỗi thanh tab | 93.675.328 B |
| 51392337048 | 13adf80 | 15ap, 15aq: Cohere Nano, rà bộ dịch | 93.676.256 B |
| 51505503164 | cb782c3 | 15ar, 15as: Helium, Gemma 4, dịch theo bài thử thật | 93.678.148 B |
| 51776236281 (lần 2) | 3f3f90b | 15at–15av: gộp 6 lỗi, tải HLS như iOS, chỉnh phụ đề, tên riêng, song song | 93.693.032 B |
| 51787682415 | 43959e5 | 15aw, 15ax: sửa văng viên Chuẩn bị phụ đề, nhật ký tải, tự chậm lại | 93.702.504 B |
| 51790647257 | 723317b | 15ay: mảnh 404 hỏi lại theo vòng, hỏi như trang, đổi đường | 93.705.816 B |
| 51902505817 | 3d90c90 | 15az–15bb: bắt link như iOS, qua service worker, tải lại trang đầu, nhật ký gọn | 93.711.275 B |
| 51906893070 | 62161a2 | 15bc–15bd: chữ nguồn thay 127.0.0.1, nút X, lưu danh sách lấy từ trang, phát nó qua HlsProxy + tách gói | 93.712.811 B |
| 51909047645 | fd81351 | 15be–15bf: VLC dừng ngoài luồng chính, trình phát xin mảnh nhanh hơn, Nhật ký mạng | 93.716.183 B |
| 51913542627 | fe437f4 | 15bg–15bi: nhật ký mạng đo đúng + loại mạng, VLC chờ 3 s + 5 mảnh cùng lúc, tách gói tự đổi kiểu | 93.717.459 B |
| 51915045241 | 54b04af | 15bj: nhật ký mạng ghi byte mỗi đường tách gói, lần app tự tải trang, giờ theo địa chỉ | 93.717.955 B |
| 51918608476 | e2d3865 | 15bk: tách gói chấm kiểu theo cả kết nối, 2 kiểu có nghỉ | 93.718.735 B |
| 51935011681 | 1096fa9 | 15bl: trang bị cắt với mọi kiểu tách thì tự đi thẳng | 93.721.587 B |
| 51937250229 | 9386f14 | 15bm: HỎNG (namespace Cronet trùng) | – |
| 51937431668 | 1e3d68c | 15bm: tải trang bị chặn qua HTTP/3 bằng Cronet | 96.602.775 B |
| 51938640686 | 56ce564 | 15bn: nhật ký mạng ghi file con của trang | 96.603.115 B |
| 51939675155 | b96d880 | 15bo: trang bị chặn gửi dữ liệu qua HTTP/3, file con theo chuyển hướng (bản thử cuối) | 96.607.559 B |
| 51941900557 (main) | 2d781a8 | **Phát hành 4.9**/56 (15am → 15bp, gồm 15bp chưa dựng thử riêng) | 96.607.919 B |
| 52184946290 | e965e3f | 15bq: chừa ô kiểm tra Cloudflare, "Mở lại kiểu nguyên bản" (bản thử) | 96.609.559 B |
| 52193334301 | 0dc5c68 | 15bs, 15bt: SubtitleCat, phụ đề Nhật, tên riêng Hy-MT3, VLC sang tập kế (bản thử) | 96.620.115 B |
| 52198062080 | 6f7c417 | 15bu: kiểu chữ phụ đề (bản thử) | 96.940.986 B |
| 52207470770 | 0a0242d | 15bv, 15bw: dịch phụ đề lúc đang xem, SubtitleCat Nhật → Trung → Anh (bản thử) | 96.941.366 B |
| 52213315576 | 4ed7495 | 15bx, 15by: một thư mục phụ đề, bảng Phụ đề riêng, so sánh hai bản (bản thử) | 96.956.854 B |
| 52216023479 (+ main 52216295762) | e928784 | **Phát hành 4.9.1**/57 (15bq → 15bz) | 96.960.534 B |

(Các run lỗi biên dịch, đã sửa ngay ở run sau: `50141845962`, `50450154415`, `50511689443`, `50592492747`, `50605471693`. Cột APK để trống là chưa ghi cỡ lúc đó.)

**Sơn đã thử và xác nhận chạy:** tải về và YouTube; Phụ đề AI của PikPak ở cả ExoPlayer và VLC; phụ đề AI trên máy với phim PikPak và phim trên máy; dịch bắt kịp phim (bản 15m). Ngày 19/12 lúc 12:20 Sơn báo đã thử Parakeet: **nghe tiếng Anh ổn hơn SenseVoice nhiều**. Chưa báo riêng kết quả 15n và mục "Nghe lại bằng Parakeet" (15p). Ngày 21/12 Sơn thử Giao diện Fragma (`dad29ef`) bằng video màn hình: báo thanh tab "bị lỗi" → 3 lỗi đã sửa ở `bc59ab3` (mục 15ao), chưa thử lại. Chưa có phản hồi trên máy cho 4.8.2, 15am, 15an.

**Mô hình AI tải riêng (app chỉ tải từ repo public của Sơn, không tải từ nơi khác)**

| Gói (`ModelPack`) | Release trên `readerPM-Public-APK` | Tệp | Giấy phép |
|---|---|---|---|
| SenseVoice int8 2024-07-17 + Silero VAD | `asr-models` | `silero_vad.onnx`, `sensevoice-tokens.txt`, `sensevoice-int8-2024-07-17.onnx.gz` (~160 MB tải) | Release không kèm tệp giấy phép cho SenseVoice; mục Giới thiệu ghi nguồn Alibaba FunAudioLLM. Silero VAD: MIT. |
| VietASR Zipformer tiếng Việt | `asr-models` | `vi-zipformer-*` + LICENSE + README (~78 MB) | Tệp LICENSE là của sherpa-onnx; giấy phép riêng của mô hình chưa xác minh. Sơn bảo để nguyên, chỉ ghi nguồn trong Giới thiệu (15l). |
| Parakeet Ultra (Moondream, dựa trên NVIDIA Parakeet TDT 0.6B v3) | `asr-models` | `parakeet-ultra-*` 6 tệp (~485 MB tải, ~670 MB trên máy) | CC BY 4.0 (+ NVIDIA Open Model License cho mô hình gốc), có `parakeet-ultra-LICENSE.txt` |
| Hy-MT3 1.8B Q4_K_M (Tencent) | `mt-models` | `Hy-MT3-1.8B-Q4_K_M.gguf` (~1,35 GB) + LICENSE | Apache-2.0 |
| Qwen3-ASR 0.6B int8 (15am) | `asr-models` | `qwen3-asr-*` (decoder 756 MB) + LICENSE | Apache-2.0 |
| Haas-ja-v1.0 int8, tiếng Nhật (15am) | `asr-models` | `haas-ja-*` (encoder 652 MB) + LICENSE | Apache-2.0 |
| Moonshine ja/ko (tiny), zh/vi (base) (15am) | `asr-models` | `moonshine-{ja,ko,zh,vi}-*` + `moonshine-LICENSE.txt` | Moonshine Community License, không thương mại (Sơn dùng riêng) |
| DPDFNet2 16 kHz, lọc tiếng (15am) | `asr-models` | `dpdfnet2.onnx` + LICENSE | Apache-2.0 |

CI (bước "Mô hình nhận giọng lên release asr-models" và "Bộ dịch Hy-MT3 lên release mt-models" trong `build.yml`) chỉ chạy khi dựng (`test/android` hoặc `main`), tải từ nguồn gốc, kiểm sha256 rồi đưa lên phần còn thiếu bằng secret `PUBLIC_REPO_TOKEN`. Các release này không phải `latest`. Trên máy, mô hình nằm ở `Android/data/com.sonhoang.pikpakreader/files/models/<sensevoice|vi|parakeet|mt>` (Sơn chọn giữ trong thư mục riêng của app).

**Phụ đề AI hiện có gì (tóm tắt, chi tiết ở 15j–15am; sau 15q còn có: phim web đọc trước qua ffmpeg (15u, 15v), Chờ phụ đề (15w), Groq là bộ dịch chọn được (15ag); bản thử có thêm Qwen3-ASR, Haas-ja, Moonshine, lọc tiếng DPDFNet (15am))**
- Cài đặt → Xem phim → **Phụ đề**: 4 trang con: Phụ đề AI của PikPak; Phụ đề AI trên máy (tải/xoá SenseVoice, Zipformer, Parakeet Ultra); Dịch phụ đề (chọn Gemini hoặc Hy-MT3 trên máy, khoá Gemini, thử khoá, lượt gọi); Thư mục mô hình.
- Nút **AI** trong trình phát (ExoPlayer và VLC): Tắt; Phụ đề AI của PikPak (chỉ file PikPak, cần Premium); "Trên máy": phim tiếng Việt (Zipformer), tiếng gốc, dịch sang Việt/Anh, dịch phụ đề có sẵn sang Việt/Anh; chọn bộ dịch.
- **Nghe lại bằng Parakeet (15p):** mục trong menu AI, nhớ theo từng phim. Nghe lại cả phim bằng Parakeet vào cache riêng, lưu `<phim>.ai.parakeet.vi.srt`; file SenseVoice `<phim>.ai.vi.srt` giữ nguyên. So bằng cách chọn file trong danh sách phụ đề của trình phát, nhãn "Phụ đề AI · SenseVoice/Parakeet/Zipformer · …". Sơn nói không cần nút đổi nhanh trên màn hình phim (18/12 23:58).
- **Tự chọn mô hình nghe:** SenseVoice nghe trước, khoá ngôn ngữ theo phim (12 phiếu, ≥3/4). Khoá ra tiếng Anh, hoặc nhãn bản âm thanh là tiếng châu Âu SenseVoice không biết, mà đã tải Parakeet → chuyển sang Parakeet Ultra và nghe lại từ chỗ đang xem. Nhãn bản âm thanh là tiếng Việt mà đã tải Zipformer → chuyển sang Zipformer.
- **Dịch:** Gemini bằng khoá AI Studio của Sơn, tự đổi mô hình khi hết lượt (`Gemini.PLAN`, tổng khoảng 1.100 lượt/ngày); hoặc Hy-MT3 trên máy (dịch trước tối đa 10 phút, chậm hơn phim 30 s thì tạm chuyển Gemini nếu có khoá). Câu chưa kịp dịch hiện tiếng gốc (Sơn chọn).
- **Khoá Gemini:** Sơn tự nhập trong app, lưu mã hoá bằng Android Keystore (`Secret`, prefs "gemini"). Không có trong repo hay file này. Không bao giờ hỏi Sơn gửi khoá vào chat.

**Việc còn mở (25/12/2026)**
1. Chờ Sơn thử bản thử mới (15at → 15ay, xem đầu mục) và gửi nhật ký tải của phim đang dừng. Từ các bản trước vẫn chưa có phản hồi: Giao diện Fragma (15ao), mô hình nghe mới (15am, 15ap), bộ dịch mới (15ar, 15as); nếu đổi Groq → Hy-MT3 vẫn thoát app thì xin "Log lỗi gần nhất".
2. Chờ phản hồi trên máy: 4.8.2 (phim web trên VLC), viên báo torrent, vào phim torrent nhanh, số seed/leech.
3. Trang không bắt được link: đã bắt được ở `3d90c90` (Sơn 26/12 12:37). 15bc (chữ 127.0.0.1, nút X, lưu danh sách vào máy) và 15bd (phát danh sách lấy từ trang) đã dựng ở `62161a2`: ExoPlayer phát được; VLC chưa. 15be, 15bf dựng ở `fd81351`, chờ Sơn thử.
4. Sơn chưa trả lời: trình phát mặc định riêng cho video web (VLC lỗi link web thì tự sang ExoPlayer: đã có); Groq/Gemini có tắt "dự phòng chéo" không.
5. Thanh tab tự ẩn khi cuộn: Sơn chọn "Giữ như cũ" (21/12 21:41), không thêm công tắc.
6. **Để sau:** lọc nhạc nền GTCRN (đã có DPDFNet ở 15am, chỉ làm nếu vẫn nghe kém). Không thêm Dolphin, không cần Zipformer Nhật/Hàn. mở lại trang cho việc tải có tiếng tách riêng; lọc giọng thì thầm WhisperSeg (15br, đo riêng trước); NAS tự sang tập kế.
7. Gộp nhánh vào `main` và phát hành bản mới (sau 4.9): **chỉ khi Sơn nói rõ** (cách làm ở mục 14).
8. Dọn tên nội bộ cũ (`Theme.PikPakReader`, giao diện JS "PikPakReader", `rootProject.name`): Sơn chưa chọn, để nguyên. Package id không bao giờ đổi.
9. ~~Việc của Sơn: xoá secret `GEMINI_TEST_KEY` và khoá Gemini tạm; bật xác thực 2 lớp GitHub trước 29/01/2027.~~ **Xong, Sơn báo 31/12/2026.**

**Quy tắc của Sơn (nhắc lại, chi tiết mục 1):** viết tiếng Việt; bàn trước mọi câu hỏi, **chỉ dựng khi Sơn nói "build"**; làm trên nhánh `dev` (đẩy lên không dựng), chỉ đẩy sang `test/android` khi Sơn nói "build"; `latest` giữ bản đang phát hành (nay 4.9.2) và không đụng `main` cho tới khi Sơn bảo gộp/phát hành; không đổi package id `com.sonhoang.pikpakreader` hay khoá ký `app/pikpak-reader.jks`; không ghi token, mật khẩu, khoá API vào file; ghi mỗi đợt việc vào HANDOFF này kèm commit và run.

---

## 0b. Tóm tắt cũ ngày 17/12/2026 (trước khi phát hành 4.6.6; đã cũ, giữ để tra)

- **Bản chính thức** (tag `latest`, app cập nhật từ đây): **4.6.6** (versionCode 48), phát hành ngày 17/12/2026 khi Sơn nói "build". `main` đã gộp toàn bộ nhánh `claude/project-thread-28civd`; chỉ còn bản arm64 (bỏ `armeabi-v7a`). Bản trước là 4.6.4 (4.6.5 không phát hành riêng). Chi tiết: mục 9.
- **Toàn bộ việc mới nằm trên nhánh `claude/project-thread-28civd`**, chưa gộp vào `main`. Nhánh này chứa mọi thứ của nhánh `claude/project-thread-n7mggk` (4.6.5, mục 8) cộng thêm trình duyệt WebView (mục 13). (Chuyện cũ 17/12: nay làm trên `dev`, xem đầu mục 0.)
- **Bản thử** mới nhất: tag `test` (pre-release) trên repo public `PrimoGin/readerPM-Public-APK`, run `49988011233` ngày 17/12/2026, đủ mọi việc tới §13h, APK arm64 54 MB. Bản này **văng khi mở trình duyệt** (lỗi nút "i", đã sửa ở §13g).
- **Bản thử mới (run `50018065499`, 17/12/2026, commit `2208c12`):** có sửa lỗi văng nút "i" (§13g) và đợt rà soát ổn định + giao diện (§13i). Đã lên tag `test`, Sơn chưa thử.
- **Bản thử mới nhất (run `50028805045`, commit `44406c4`):** thêm §13j tự nhận biết banner quảng cáo mà danh sách lọc chưa có. Đã lên tag `test`; Sơn thử ngày 17/12/2026: banner cờ bạc đã hết.
- **Sau bản thử đó (chưa build):** §13k bỏ tự kiểm tra cập nhật theo chu kỳ, chỉ còn nút kiểm tra, có bản mới thì tự tải về.
- **Trình duyệt giờ chỉ còn WebView** (Gecko đã bỏ, §13f), có chặn quảng cáo kiểu uBlock (adblock-rust của Brave + bộ lọc của uBO, §13, §13a, §13h), DNS riêng (§13c, §13d), tách gói qua chặn SNI của nhà mạng (§13e).
- **Kế hoạch đã thống nhất với Sơn:** gom hết vào bản **4.6.6** rồi gộp `main` và phát hành **một lần**, chỉ khi Sơn nói "build". Việc cần làm lúc đó và việc còn chờ Sơn chọn: mục 9.
- **Cách làm tiếp ở chat Claude thường:** mục 14.
- **Đang làm (chưa build, chưa vào `main`):** trình tải về kiểu IDM/MDM trong trình duyệt và tải video (nhiều luồng, tải tiếp, HLS, yt-dlp, ffmpeg rút gọn của MDM: ghép video, ghi phát trực tiếp, MP3/Opus/FLAC), nhánh `claude/project-thread-4u05yu`, mục 15.

---

## 1. Quy tắc làm việc với Sơn (quan trọng nhất)

- **Viết tiếng Việt.** Sơn gọi tắt các bước, ví dụ "làm từ 1-5", "BUILD".
- **Bàn bạc trước, chỉ build khi Sơn nói "build"/"BUILD".** Câu gốc: "hãy bàn bạc trước khi nào build thì tôi sẽ báo". Có thay đổi lớn về giao diện thì dựng **minh hoạ (file HTML)** cho Sơn xem trước.
- **Chỉ `test/android` và `main` mới dựng khi push** (từ 31/12/2026, xem đầu mục 0). Đẩy lên `dev` không dựng.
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
- **Trình duyệt:** bản 4.6.4 dùng GeckoView (Firefox) + uBlock Origin. Từ nhánh `claude/project-thread-28civd` **chỉ còn WebView của máy**, chặn quảng cáo bằng adblock-rust với bộ lọc uBO/EasyList, DNS qua HTTPS tự chọn, tách gói qua chặn SNI; thẻ, nút tải video nổi kiểu Cốc Cốc (chỉ file video nguyên khối), nút "i" thông tin phim (mục 13).
- **Giao diện:** 3 bộ màu kèm icon app (Kỳ lân mặc định, Phượng hoàng, Rồng biển), mỗi bộ có bản sáng/tối; kính mờ Liquid Glass; nhiều mẫu lấy ý tưởng từ lucianlabs (Lucian UX/UI); icon Uicons by Flaticon.
- **Cập nhật trong app:** kiểu readestPM, đọc bản mới từ repo public, tải và mở trình cài ngay trong app.

## 3. Repo, nhánh, phiên bản

- **Repo mã nguồn (private):** `PrimoGin/readerPM` (tên cũ `PrimoGin/PikPak-Reader`).
- **Repo phát hành (public, chỉ chứa APK):** `PrimoGin/readerPM-Public-APK` (tên cũ `PrimoGin/Public-Pikpak-apk`).
- **Bản trên `main`:** 4.9.2, versionCode 58 (commit `efe6a6d`), phát hành 31/12/2026 (các bản trước: mục 0).
- **Package id:** `com.sonhoang.pikpakreader`. **Giữ nguyên**: đổi id thì không cài đè được, Sơn mất đăng nhập và dữ liệu.
- **Nhánh:** xem bảng ở đầu mục 0. Đã xoá trước đây: `claude/project-thread-n7mggk`, `gecko-162`, `probe`, `pikpak-probe`.
- **Thông số build** (`app/build.gradle`): minSdk 26, targetSdk 34, compileSdk 37, chỉ dựng `arm64-v8a` (bỏ `armeabi-v7a` từ 4.6.6). Nhánh 28civd không còn GeckoView; thêm `io.github.mlm-games:adblock:0.1.3`, `androidx.webkit:webkit:1.12.1`, `okhttp-dnsoverhttps:4.12.0`. CI dùng **JDK 21** (thư viện adblock cần).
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
| Trình duyệt (nhánh 28civd) | `WebBrowserActivity` (thẻ, menu, Bridge `__rpm`, chọn phần tử, nút "i"), `WebAdBlock` (bộ chặn), `WebAdBlockUi` (bảng chọn danh sách/quy tắc), `WebDoh` (DNS qua HTTPS), `WebFrag` (proxy tách gói), `AdBlock` (danh sách máy chủ quảng cáo cũ, dự phòng), `assets/rpm/adblock.js` (script đầu trang). Bản 4.6.4 trên `main` vẫn là `BrowserActivity`, `Gecko`, `WebPrompts`. |
| Cài đặt, cập nhật | `SettingsActivity`, `Updater`, `AboutSheet`, `StorageDialog`, `SpeedTestActivity`/`SpeedGauge`, `CrashLog` |
| Giao diện dùng chung | `Ui`, `Glass`/`GlassView`, `ColorSet`, `PillTabs`, `PopMenu`, `Toasts`, `Island`, `StretchSwitch`, `CheckMark`, `MorphButton`, `ProgressPill`, `ConfirmDialog`, `Fx`, `ListFx` |

Thư mục trên máy:
- Bộ nhớ đệm: `Android/data/com.sonhoang.pikpakreader/cache/` (`media/`, `img/`, `meta/`, `subs/`), xoá trong Cài đặt.
- Tải về: mặc định `Download/PikPak`, hoặc thư mục Sơn tự chọn (SAF).
- Dữ liệu trình duyệt: WebView lưu ở `app_webview/`; bộ chặn ở `files/webadblock/` (`engine.bin`, `generic.txt`, `proc.txt`, `lists/`). Hồ sơ Gecko cũ `files/mozilla/` bị xoá khi mở app (nhánh 28civd).

## 5. Build và phát hành

- **`.github/workflows/build.yml` ("Build APK")** chạy khi push lên **`test/android`** (và nhánh `test/…` khác) hoặc **`main`**, không chạy ở `dev`, và chạy tay được (workflow_dispatch).
  1. Tải `tdlib-android.zip` từ release tag `tdlib` của chính repo private, chép thư viện `.so` và lớp Java TDLib vào app.
  2. `gradle assembleRelease`, đổi tên file thành `readerPM-<abi>.apk` (từ 4.6.5; trước đó `PikPakReader-<abi>.apk`).
  3. **Nhánh `test/android`:** đăng bản thử vào release tag `test` (pre-release) của repo public; app không đọc tag này.
  4. **Chỉ trên `main`:** xoá APK cũ trong release `latest` của hai repo, rồi tạo release tag `latest` tên `readerPM <phiên bản>` ở repo private, rồi đăng cùng APK lên repo public (tag `latest`) bằng secret **`PUBLIC_REPO_TOKEN`**.
- **`.github/workflows/ffmpeg.yml` (chỉ ở nhánh `ffmpeg-build`):** dựng ffmpeg rút gọn vào release `ffmpeg`; `build.yml` lấy từ đó (mục 15).
- **`.github/workflows/tdlib.yml`:** dựng TDLib (chỉ chạy tay). Bản đang dùng là TDLib 1.8.72, chỉ cần dựng lại khi muốn nâng TDLib.
- **Secret `PUBLIC_REPO_TOKEN`:** là fine-grained token tên **"PikPak public release"**, không hết hạn, chỉ có quyền Contents: Read and write trên repo public. GitHub không cho xem lại giá trị; nếu cần thì Regenerate rồi dán lại vào secret. Không bao giờ yêu cầu Sơn gửi token vào chat.
- App đọc bản mới từ release `latest` của repo public (`Updater`), so sánh versionCode. Mỗi bản mới phải **tăng versionCode và versionName**, và ghi chú phát hành nên viết dạng gạch đầu dòng để thẻ cập nhật hiển thị đẹp.
- GitHub yêu cầu tài khoản Sơn **bật xác thực 2 lớp trước 29/01/2027**, nếu không thao tác có thể bị hạn chế. **Xong, Sơn báo 31/12/2026.**

## 6. Máy thử của Sơn

- **Huawei Mate 80 RS Ultimate, HarmonyOS 7**, chạy APK qua lớp tương thích **卓易通**.
- Log lỗi từ app ghi máy là **"HUAWEI SGU-AL10 · Android 16 (API 36)"** (thông tin do 卓易通 báo ra).
- Không có Google Play; WebView là Huawei WebView (lõi Chromium). Bản 4.6.4 dùng GeckoView đi kèm app; nhánh 28civd chuyển hẳn sang WebView sau khi Sơn thử và thấy ổn (§13e, §13f).
- Nhà mạng của Sơn chặn một số trang bằng DNS (trả REFUSED/địa chỉ giả) và bằng SNI (`ERR_CONNECTION_RESET`). Cách tách gói mặc định (§13e) qua được ngày 17/12/2026.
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

## 8. Đợt 4.6.5 trên nhánh `claude/project-thread-n7mggk` (chưa vào `main`)

Phiên bản trên nhánh: **4.6.5, versionCode 47**. Các commit có `[skip ci]` trừ commit build thử (`f1c51a0`).

**a) Chạy ngầm, Sơn yêu cầu "làm từ 1-5"** (commit `4f8b944`):
1. **Một dịch vụ chạy nền chung** (`DownloadService`): ngoài Tải về, các việc khác đăng ký bằng `hold(key, Bg)`/`release(key)`, chung một thông báo tiến độ.
2. **Giữ máy thức:** wake lock (15 phút, tự gia hạn) và Wi‑Fi lock khi có việc chạy. Thêm quyền `WAKE_LOCK`.
3. **Hàng đợi tải lưu lại và tải tiếp:** SharedPreferences `downloads`/`queue`, mở app là tải tiếp (`resumeSaved`); HTTP Range; lỗi mạng thử lại tối đa 5 lần, PikPak xin link mới (`enqueuePikPak`).
4. **Lấy thông tin phim và giữ ảnh bìa khi tải** (`DownloadMeta`, `ImageLoader.keep`, `Prefs.fillOffline`).
5. **Tải tạm, torrent trên máy, Telegram, lấy thông tin hàng loạt** chạy dưới dịch vụ nền.

**b) Sơn chọn mục 3, 4, 7, 10 của danh sách việc dở** (commit `4285e34`; mục 8, trang chi tiết video Telegram, Sơn bỏ):
- **Đổi tên:** APK tên `readerPM-<abi>.apk`, artifact `readerPM`; build đẩy bản công khai lên `PrimoGin/readerPM-Public-APK`; `Updater.REPO` và trang Giới thiệu trỏ về repo đó; README cả hai repo viết lại (README repo public nằm trên nhánh cùng tên của repo đó, chưa vào `main` của nó). Package id giữ nguyên. Tên nội bộ người dùng không thấy (`Theme.PikPakReader`, giao diện JS "PikPakReader", `rootProject.name`) để nguyên.
- **Workflow:** thêm bước "Xoa APK cu trong release latest" (chỉ trên `main`) xoá mọi `.apk` trong release `latest` của hai repo trước khi đăng, để app không chọn nhầm file tên cũ. Phát hành chính thức (tag `latest`) chỉ chạy trên `main`; build ở nhánh `claude/…` đăng bản thử vào tag `test` (pre-release) của repo public.
- **Xoá APK cập nhật đã cài:** `Updater.cleanInstalled()` gọi trong `MainActivity.onCreate`, xoá `cache/updates/readerPM-<code>.apk(.part)` có code ≤ bản đang cài. Không đụng file người dùng tải.
- **VLC có vòng tốc độ** giống ExoPlayer: view mới `SpeedRing`, thứ tự 1x → 1.25x → 1.5x → 2x → 0.75x.
- **Phiên bản** 4.6.5/47.

**c) Danh sách "Không tìm thấy"** (commit `f1f18da`, Sơn duyệt "thêm cả hai"):
- `MetaMissing` lưu mã không tìm thấy kèm thư mục (SharedPreferences `meta_missing`), từ "Lấy thông tin phim" cả thư mục (`MetaBatch`) và khi tải phim (`DownloadMeta`, thư mục lấy từ `MovieIndex.find`, nhóm "Phim đã tải về").
- Cài đặt → Thông tin phim có dòng "Không tìm thấy: N phim"; nhấn mở danh sách theo thư mục; nút "Thử lại" chạy trong dịch vụ nền (bỏ dấu không tìm thấy rồi lấy lại); nhấn thư mục hoặc mã thì mở thư mục chứa nó (PikPak, link chia sẻ; NAS chỉ mở tới gốc NAS).
- Mã nào tìm được thì tự rời danh sách (`MetaFetcher.save`).
- 34 mã Sơn thấy hôm 16/12 chưa có trong danh sách: cần chạy "Lấy thông tin phim" một lần nữa sau khi cài.

**d) Nhóm Telegram có chủ đề** (commit `f1c51a0`). Sơn chốt: hiện danh sách chủ đề trước giống Telegram, có dòng "Tất cả" để xem trộn như cũ; tab Video, Ảnh, File lọc theo chủ đề đang mở.
- `Tg.openChat` kiểm tra `Supergroup.isForum`; nhóm có chủ đề mở `TgTopicsActivity` (chủ đề, số chưa đọc, tin mới nhất, ghim, đã đóng).
- `TgChatActivity` nhận `topic`/`topicName`/`general`: lịch sử bằng `GetForumTopicHistory`, tìm và các tab dùng `SearchChatMessages.topicId`, tin mới lọc theo `Message.topicId`, gửi tin vào đúng chủ đề (chủ đề "Chung" gửi không kèm chủ đề).
- Chỉ nhóm mới có chủ đề; kênh vẫn như cũ. Các lối mở khác (Kho file, "Mở phần Video và File") vẫn mở cả nhóm.

**Build thử:** Sơn cho phép riêng một lần: viết xong (c) và (d) thì build luôn trên nhánh riêng, không vào `main`. Các lần sau vẫn chờ Sơn nói "build". Kết quả ghi ngay dưới đây.

**Kết quả build thử (16/12/2026, run `49885236429`, commit `f1c51a0`):** biên dịch **thành công**, ra 2 APK (arm64 khoảng 147 MB). Không có lỗi code nào phải sửa. Nhưng bước tải APK lên Actions **thất bại**: GitHub báo hết dung lượng lưu artifact (repo đang giữ 56 artifact cũ, khoảng 11,5 GB, từ các bản build 14–16/12). Không có gì được phát hành. Đang chờ Sơn chọn cách lấy APK thử (mục 9).

**Build thử lần 2 (17/12/2026, Sơn chọn "Cách 1, build"):** build từ nhánh `claude/…` đăng APK vào bản phát hành thử (pre-release) tag **`test`** trên repo public `readerPM-Public-APK`. App chỉ đọc tag `latest` (`Updater`: `releases/tags/latest`), nên không mời cập nhật lên bản thử. Artifact Actions tự xoá sau 3 ngày (`retention-days: 3`), và nếu bộ nhớ Actions đầy thì bước tải artifact được bỏ qua chứ không làm hỏng cả build. Kết quả ghi ở dòng dưới.

**Kết quả build thử lần 2 (run `49934147410`, commit `bafdf80`): thành công.** Bản thử nằm ở release tag `test` (pre-release) của `readerPM-Public-APK`, có `readerPM-arm64-v8a.apk` (khoảng 147 MB) và `readerPM-armeabi-v7a.apk`. Release `latest` vẫn là 4.6.4, chưa đổi. Đang chờ Sơn cài thử và báo kết quả; muốn phát hành chính thức thì Sơn nói "build" để gộp vào `main`.

**Giới hạn còn lại:**
- Việc tải qua máy chủ nội bộ (Telegram, torrent, NAS) không lưu hàng đợi, app bị tắt hẳn thì không tự tải tiếp.
- Chưa thử với 卓易通.

**Khi Sơn nói "build" để phát hành:** gộp nhánh vào `main` (build và phát hành lên hai repo), xem kết quả Actions. Mỗi lần phát hành sau phải tăng versionCode/versionName.

## 9. Bản 4.6.6 và việc còn chờ (17/12/2026)

**Đã phát hành 4.6.6 (17/12/2026):** Sơn nói "build". Gộp nhánh `claude/project-thread-28civd` vào `main` (fast-forward), tăng lên 4.6.6/48, bỏ `armeabi-v7a` (`splits.abi.include` chỉ còn `arm64-v8a`, bước TDLib trong `build.yml` chỉ chép arm64). CI trên `main` đăng APK lên tag `latest` của hai repo, xoá APK cũ trước. Ghi chú phát hành lấy từ commit message (dòng bắt đầu bằng "-" thành gạch đầu dòng trong thẻ cập nhật, tối đa 6 dòng). Từ nay làm tiếp trên `main` hoặc nhánh mới tách từ `main`.

**Kết quả build:** run `50040525035` (commit `d9e513c`) **thành công**. Tag `latest` trên cả hai repo là "readerPM 4.6.6", versionCode=48, một file `readerPM-arm64-v8a.apk` 54.019.549 byte (khoảng 54 MB); APK cũ của 4.6.4 (tên `PikPakReader-…`, cả v7a) đã bị xoá. Máy đang dùng 4.6.4 bấm "Kiểm tra bản mới" sẽ thấy 4.6.6. Chưa thử cài đè trên máy Sơn.

**Kế hoạch 4.6.6 đã thống nhất (đã làm):** gom mọi việc trên nhánh `claude/project-thread-28civd` vào một bản, gộp `main` và phát hành **một lần**, chỉ khi Sơn nói "build". Đã chốt cho 4.6.6:
- Tăng phiên bản lên **4.6.6** (versionCode 48 hoặc cao hơn) trong `app/build.gradle`.
- **Bỏ `armeabi-v7a`** (sửa `splits.abi.include` trong `app/build.gradle` và bước đổi tên/đăng APK trong `build.yml` nếu có nhắc tới).
- Giấy phép icon: Sơn nói không phải lo, giữ nguyên.

**Còn chờ Sơn chọn (hỏi trước khi làm):**
- ~~Chu kỳ kiểm tra bản mới~~: Sơn chọn ngày 17/12/2026 bỏ hẳn chu kỳ, chỉ còn nút kiểm tra và tự tải về. Đã làm, §13k.
- Dọn tên nội bộ cũ (`Theme.PikPakReader`, giao diện JS "PikPakReader", `rootProject.name`). Package id thì **không đổi**. Sơn chưa chọn; đề nghị để nguyên.
- Xoá các nhánh cũ `gecko-162`, `probe`: đã xem 17/12/2026, an toàn để xoá (`gecko-162` nằm trọn trong `main`, `probe` chỉ có một workflow dò thư viện). Phiên Claude không có quyền xoá nhánh, **Sơn tự xoá** ở trang Branches. `n7mggk` xoá sau khi gộp.
- Kết quả Sơn thử bản `test` mới nhất (§13h): chặn quảng cáo có sạch hơn không, trang nào bị vỡ.
- Kết quả Sơn thử bản `test` run `50018065499` (§13g, §13i). Cần xem: thanh dưới trình duyệt có giật không, dòng "Cho chạy nền" mở được hộp xin phép trên 卓易通 không, màu Telegram ở cả 3 bộ màu sáng/tối.

~~Việc của Sơn: bật xác thực 2 lớp GitHub trước 29/01/2027.~~ **Xong, Sơn báo 31/12/2026.**

## 10. Việc chưa làm và ý tưởng để ngỏ

Đã đề xuất trong phiên cũ nhưng chưa làm (kiểm tra lại trong repo hôm nay):

- ~~**Cập nhật trong app:** kiểm tra theo chu kỳ~~: đã bỏ chu kỳ, chỉ kiểm tra bằng nút (§13k). (Xoá APK cập nhật cũ đã làm ở 4.6.5.)
- **Bỏ bản `armeabi-v7a`:** Sơn đã đồng ý, làm trong 4.6.6 (mục 9). Hiện vẫn build cả hai.
- **Telegram:** video chưa có trang chi tiết như phim PikPak/NAS (Sơn bỏ việc này ngày 16/12/2026); chưa lấy metadata theo mã phim trong chú thích.
- **Thư viện:** chưa có dòng "Xin chào Sơn", mục "Phim mới thêm", ảnh ngang cho "Tiếp tục xem".
- **Kính mờ:** thanh tiêu đề phía trên chưa thành kính; trong Duyệt web thanh đáy không trong suốt thật (bản Gecko không chụp được trang; với WebView chưa làm lại).
- **Bảo mật:** đã bật 2FA GitHub (Sơn báo 31/12/2026).
- **Dọn nhánh** `gecko-162`, `probe`: đã xem, an toàn, Sơn tự xoá (mục 9).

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

## 13. Thử trình duyệt WebView có chặn quảng cáo (nhánh `claude/project-thread-28civd`)

> Đoạn mở đầu mục 13 tả bản thử đầu tiên (còn Gecko song song). Từ §13f Gecko đã bỏ; các ý về "Lõi trình duyệt" và Gecko dưới đây chỉ còn là lịch sử.

**Vì sao:** GeckoView chiếm khoảng 92 MB trong APK 147 MB (đo bản 4.6.5 arm64: libxul 66 MB, omni.ja 15 MB). Sơn dùng trình duyệt trong app và muốn chặn quảng cáo, nên hỏi có lõi nào nhẹ hơn. Ngày 17/12/2026 Sơn nói "Làm bản thử". Nhánh này tách từ `claude/project-thread-n7mggk` (4.6.5), **giữ nguyên Gecko**, thêm lõi thứ hai để so sánh trong cùng một APK. Phiên bản vẫn 4.6.5/47.

**Cách dùng:** Cài đặt > Duyệt web > **Lõi trình duyệt**: "Firefox (GeckoView)" (mặc định) hoặc "WebView của máy (bản thử)". Dòng này hiện luôn bản WebView của máy. Khi chọn WebView có thêm dòng **Bộ lọc quảng cáo** (số danh sách, lần cập nhật, bấm để cập nhật). Trong trình duyệt WebView, menu có mục "Lõi trình duyệt" để chuyển về Firefox.

**Thư viện chặn quảng cáo:** `io.github.mlm-games:adblock:0.1.3` (Maven Central, giấy phép MPL-2.0, repo github.com/mlm-games/adblock-rs-kt-wrapper). Là lớp bọc Kotlin/JNI cho **adblock-rust 0.13.2 của Brave**: đọc cú pháp EasyList/uBlock, chặn theo yêu cầu mạng, ẩn phần tử riêng từng trang, chạy scriptlet (`resources.json` đi kèm). Thêm khoảng 1,3 MB nén cho arm64. Rủi ro: thư viện mới (2 bản, một người làm), file `.so` dựng sẵn. Đã loại `Edsuns/AdblockAndroid` (LGPL, ngừng từ 2022, không tài liệu).

**Bộ lọc:** EasyList, EasyPrivacy, uBlock filters, uBlock unbreak, ABPVN (mỗi cái có địa chỉ dự phòng). Tải lần đầu khi mở trình duyệt WebView, tự cập nhật mỗi 7 ngày, lưu bộ chặn đã dựng ở `files/webadblock/engine.bin`. Khi chưa tải xong thì dùng danh sách máy chủ quảng cáo cũ (`AdBlock.java`). Bật/tắt chung và tắt riêng từng trang ở nút khiên (dùng chung `AdBlock.allowedSite`).

**File:**
- `WebBrowserActivity.java` (mới): bản WebView của `BrowserActivity`. Giữ: thẻ (tối đa 6 thẻ sống), lịch sử, dấu trang, trang ghim, bảng lệnh, tìm trong trang, chế độ máy tính, toàn màn hình video, cửa sổ bật lên mở thành thẻ, chặn chuyển hướng lạ, bắt link chia sẻ PikPak/magnet/ed2k, nhấn giữ link và ảnh, nút video nổi (bắt link video theo đuôi file, sự kiện phát, m3u8), lưu video, chọn file để tải lên, đăng nhập HTTP, khôi phục khi trang bị sập.
- `WebAdBlock.java` (mới): quản lý bộ chặn (tải, dựng, lưu, kiểm tra yêu cầu, CSS ẩn và scriptlet cho trang).
- `res/layout/activity_browser_web.xml`: bản sao `activity_browser.xml`, chỉ đổi `GeckoView` thành `FrameLayout`.
- `Prefs`: `browser_engine` (gecko/webview), `web_adblock`, `browserClass()`. `NavBar`, `TelegramActivity` mở trình duyệt theo lựa chọn. `SettingsActivity`: hai dòng mới. `AndroidManifest`: thêm activity. `build.gradle`: thêm `adblock` và `androidx.webkit:webkit:1.12.1`.

**Không mang sang được (so với Gecko):**
- Không có tiện ích Firefox, không có bảng uBlock Origin, không cài thêm tiện ích.
- Ẩn phần tử chung: thư viện không trả quy tắc chung theo class/id, nên app tự làm (xem §13a). Quy tắc ẩn nâng cao, scriptlet bị CSP chặn, loại yêu cầu, khung about:blank, service worker: xem §13h.
- Nhấn giữ lên video không có menu (WebView không báo loại phần tử); video vẫn lấy qua nút nổi.
- Video có đường dẫn không đuôi file mà máy chủ chỉ báo loại qua header thì có thể không bắt được.
- Toàn màn hình, PiP, chất lượng phát phụ thuộc WebView của máy (trên Huawei chạy qua 卓易通, chưa rõ bản).
- Đăng nhập Google có thể từ chối WebView.
- Mục Dung lượng vẫn chỉ đếm dữ liệu Gecko (`files/mozilla`) (đã sửa ở §13f: đo `app_webview`).

**Nếu sau này bỏ hẳn Gecko:** APK arm64 giảm khoảng 90 MB (từ ~147 MB còn ~57 MB).

**Build:** thư viện chặn quảng cáo dựng cho Java 21, nên workflow đổi JDK 17 → 21 (17/12/2026).

**Trạng thái:** đã soát bằng `javac` với `android-all` (Robolectric) và các lớp androidx giả lập: các file mới và file sửa không có lỗi; hai đoạn JS chạy `node --check` đạt. Sơn nói "Build" ngày 17/12/2026: run `49945141850` (commit `1c5583d`) **thành công**, APK lên tag `test` của `readerPM-Public-APK` (arm64 khoảng 148,5 MB). `latest` vẫn 4.6.4, chưa gộp vào `main`. Đang chờ Sơn thử và so với Gecko.

### 13a. Chặn quảng cáo kỹ hơn (4 hướng, 17/12/2026)

Sơn thử bản WebView: có chặn nhưng chưa triệt để, chọn "Làm cả 4 hướng". Chỉ sửa mã, commit `[skip ci]`, **chưa build**.

1. **Ẩn khung quảng cáo chung kiểu uBlock.** Thư viện chỉ trả quy tắc ẩn riêng từng trang; khoảng 13.000 quy tắc chung theo class/id của EasyList (`##.ad-banner`, `###top_ad`) bị bỏ sót. Nay khi dựng bộ chặn, `WebAdBlock.Generic` đọc các dòng đó (bỏ cú pháp riêng của uBO như `:has-text(`), cả ngoại lệ `site#@#sel`, `~site##sel` và `@@||site^$generichide`, lưu ở `files/webadblock/generic.txt`. Script đầu trang (`PAGE_START_JS`) gom class/id trang đang dùng (lúc đầu và khi trang thay đổi), gửi theo lô cho `__rpm.generic`, nhận CSS ẩn đúng các phần tử đó.
2. **Chọn danh sách lọc.** `WebAdBlock.LISTS` (id, tên, ghi chú, bật sẵn, địa chỉ + dự phòng raw.githubusercontent). Bật sẵn giống uBO: EasyList, EasyPrivacy, uBlock filters/unbreak/quick fixes/badware/privacy, Peter Lowe, URLhaus, ABPVN. Tắt sẵn: AdGuard Base, AdGuard Mobile, bảng hỏi cookie, cửa sổ phiền (uBO), Fanboy Annoyances. Tệp hosts được đổi sang `||tên^`. Danh sách tải về lưu ở `files/webadblock/lists/`, đổi lựa chọn chỉ tải cái mới (`rebuild`), cập nhật tuần/“Cập nhật ngay” tải lại hết (`update`).
3. **Link danh sách riêng và quy tắc riêng.** Hai ô nhập nhiều dòng (`WebAdBlockUi.customDialog`, `rulesDialog`), lưu ở prefs `webadblock` (`custom_urls`, `my_rules`), lưu xong dựng lại bộ chặn. Quy tắc `site##sel` có hiệu lực ngay không cần dựng lại.
4. **Chọn phần tử để ẩn.** `PICKER_JS` trong `WebBrowserActivity`: chạm chọn phần tử, khung đỏ, thanh dưới có Rộng hơn / Hẹp hơn / Ẩn / Thoát (dựng bằng DOM trong shadow root, không dùng innerHTML vì trang có Trusted Types). "Ẩn" ghi `host##selector` vào quy tắc riêng. Mở từ menu (“Chọn phần tử để ẩn”), từ bảng Chặn quảng cáo, và từ menu nhấn giữ link/ảnh (“Ẩn phần tử này”, chọn sẵn chỗ vừa chạm). Bảng Chặn quảng cáo có “Bỏ các phần tử đã ẩn trên trang này”.

**Chỗ chỉnh:** Cài đặt > Duyệt web (khi đang dùng WebView): Chọn danh sách lọc, Danh sách lọc bằng link, Quy tắc riêng. Trong trình duyệt: menu > Chặn quảng cáo.

**File:** `WebAdBlock.java` (viết lại), `WebAdBlockUi.java` (mới), `WebBrowserActivity.java` (Bridge `generic`, `hide`; picker; mục menu), `SettingsActivity.java` (3 dòng).

**Đã soát:** `javac` với lớp giả lập (không lỗi ở các file trên), ba đoạn JS `node --check` đạt, bộ đọc quy tắc chung chạy thử với EasyList + uBlock filters: 13.227 quy tắc, 548 trang có ngoại lệ, 547 trang tắt ẩn chung. Chưa dựng bằng Gradle, chưa thử trên máy.

### 13b. DNS AdGuard (17/12/2026)

Sơn hỏi thêm DNS AdGuard, chọn "Làm cả hai". Một công tắc **DNS AdGuard** ở Cài đặt > Duyệt web (pref `adguard_dns`, mặc định tắt):
- **Firefox (Gecko):** `Gecko.runtime()` đặt DNS qua HTTPS `https://dns.adguard-dns.com/dns-query`, chế độ TRR "first" (hỏi AdGuard trước, chỉ dùng DNS của máy khi không tới được AdGuard; tên miền AdGuard đã chặn thì không hỏi lại chỗ khác). API `GeckoRuntimeSettings` có từ GeckoView 124. Bật/tắt áp dụng ngay qua `Gecko.applyDns()`.
- **WebView:** WebView không cho app đổi DNS, nên công tắc bật danh sách `adg-dns` (AdGuard DNS filter, khoảng 200.000 dòng `||tên^`) trong `WebAdBlock.LISTS` rồi dựng lại bộ chặn. Mục này trong bảng chọn danh sách dùng chung công tắc đó.
- Nếu HarmonyOS có mục DNS riêng tư cho cả máy thì có thể dùng dns.adguard-dns.com ở đó, không cần app (chưa kiểm tra).

Chỉ sửa mã, commit `[skip ci]`, chưa build. Không soát được `Gecko.java` bằng `javac` (thiếu thư viện GeckoView ở máy soát); các file khác không lỗi.

**Build 17/12/2026:** Sơn nói "Build": run `49962192785` (commit `e30feb3`, gồm §13a và §13b) **thành công**, APK lên tag `test` (arm64 khoảng 148,5 MB). `latest` vẫn 4.6.4, chưa gộp `main`. Chờ Sơn thử.

### 13c. Vượt chặn DNS của nhà mạng cho WebView (17/12/2026)

Sơn báo vài trang Gecko mở được mà WebView lỗi `net::ERR_CONNECTION_REFUSED`. Lý do có lẽ nhà mạng chặn bằng DNS (trả địa chỉ giả), Gecko đi qua DNS AdGuard nên không bị. Sơn chọn "Cách 2":
- `WebDoh.java`: OkHttp với `okhttp-dnsoverhttps:4.12.0` (thêm vào `app/build.gradle`), hỏi tên miền ở AdGuard DoH (bootstrap 94.140.14.14 / 94.140.15.15), không trả lời được thì hỏi Cloudflare DoH. `fetch()` tải hộ WebView các yêu cầu GET/HEAD: chép header, gắn cookie từ `CookieManager`, lưu `Set-Cookie` lại; trang chính không theo chuyển hướng mà trả một trang nhỏ `location.replace()` (WebView không nhận mã 3xx).
- `TabClient.onReceivedError`: trang chính lỗi `ERROR_CONNECT` / `ERROR_HOST_LOOKUP` / `ERROR_TIMEOUT` → lưu tên miền gốc vào danh sách (prefs `webdoh`/`sites`), báo "đang tải lại qua DNS AdGuard" rồi tải lại. Lỗi của ảnh/script trên trang → thêm tên miền đó tới khi tắt app. Đã đi qua AdGuard mà vẫn lỗi → báo nhà mạng chặn cách khác, không lặp.
- `shouldInterceptRequest`: tên miền trong danh sách thì tải qua `WebDoh.fetch()` (sau bước chặn quảng cáo), lỗi thì để WebView tải như thường.
- Giao diện: công tắc "Tự vượt chặn của nhà mạng" (pref `web_doh`, mặc định bật) và "Xóa danh sách trang đi vòng" ở Cài đặt > Duyệt web (khi dùng WebView); trong bảng Chặn quảng cáo có công tắc "Đi qua DNS AdGuard trên <tên miền>".
- Giới hạn: POST (đăng nhập, gửi biểu mẫu) không đi vòng được vì WebView không đưa nội dung POST; WebSocket, service worker và một số video phát trực tiếp có thể vẫn lỗi; chặn theo SNI/IP thì DNS không giúp được.

Chỉ sửa mã, commit `[skip ci]`, chưa build. Soát bằng `javac` (có jar OkHttp): không lỗi.

**Build 17/12/2026:** Sơn nói "Build luôn" (chưa thêm nút mở bằng Firefox cho lỗi connection reset): run `49975648009` (commit `d261787`) **thành công**, APK lên tag `test`. `latest` vẫn 4.6.4, chưa gộp `main`.

### 13d. Chọn DNS cho WebView (17/12/2026)

Sơn muốn thử thêm các DNS khác cho WebView. `WebDoh.DNS` có 9 lựa chọn (DNS qua HTTPS, kèm IP khởi động): AdGuard (mặc định), AdGuard không lọc, Cloudflare 1.1.1.1, Cloudflare 1.1.1.2 (chặn độc hại), Google, Quad9, Mullvad, Mullvad chặn quảng cáo, NextDNS (ô nhập ID cấu hình, để trống thì không lọc). Không tới được DNS đã chọn thì hỏi Cloudflare (hoặc Google nếu đã chọn Cloudflare).
- Cài đặt > Duyệt web (khi dùng WebView): "DNS cho WebView" (pref `web_dns`, `nextdns_id`), công tắc "Dùng DNS này cho mọi trang (thử)" (pref `web_dns_all`, mặc định tắt: mọi yêu cầu GET/HEAD đi qua OkHttp, POST vẫn đi đường thường), "Tự vượt chặn của nhà mạng" giờ dùng DNS đã chọn.
- Firefox (Gecko) vẫn dùng AdGuard qua công tắc "DNS AdGuard" như §13b, chưa theo lựa chọn này.
- Chưa thử được các địa chỉ DNS từ máy soát (mạng ở đó chặn), địa chỉ lấy theo trang chính thức của từng nơi.

Chỉ sửa mã, commit `[skip ci]`, chưa build. Soát bằng `javac`: không lỗi.

**Build 17/12/2026:** Sơn nói "Build luôn" (Firefox vẫn AdGuard): run `49977938317` (commit `92ebd6c`) **thành công**, APK lên tag `test`. `latest` vẫn 4.6.4, chưa gộp `main`.

### 13e. Tách gói để qua chặn tên trang (17/12/2026)

Sơn thử (DNS tắt): Iceraven và lõi Gecko vào được các trang bị chặn, trình duyệt Huawei và WebView (cùng Chromium) thì không. Kiểm tra bằng `crypto.cloudflare.com/cdn-cgi/trace` xác nhận Gecko qua được nhờ ECH (tên trang được mã hoá). Nhà mạng chặn theo SNI (lỗi `ERR_CONNECTION_RESET`), DNS không giúp được. Sơn chọn cách tách gói (giống ByeDPI):
- `WebFrag.java`: proxy HTTP CONNECT trên `127.0.0.1` (cổng ngẫu nhiên), WebView chỉ đưa HTTPS qua đó bằng `androidx.webkit.ProxyController` (`ProxyConfig.MATCH_HTTPS`, tính năng `PROXY_OVERRIDE`). Proxy đọc gói ClientHello đầu tiên, tìm tên trang (SNI) rồi gửi đi thành nhiều mảnh; phần sau chuyển nguyên. Tên miền đi vòng theo §13c/§13d thì proxy hỏi DNS đã chọn (`WebDoh.lookup`), còn lại dùng DNS của máy. Các yêu cầu do `WebDoh` tự tải (OkHttp) cũng đi qua proxy khi nó bật.
- 4 cách tách (pref `web_frag_mode`): `both` mặc định (2 bản ghi TLS, mỗi bản ghi một gói TCP, cắt giữa tên trang), `tcp` (1 bản ghi, 2 gói TCP), `tls` (2 bản ghi trong 1 lần gửi), `many` (tên trang thành nhiều gói 2 byte).
- Giao diện: Cài đặt > Duyệt web (khi dùng WebView) có công tắc "Tách gói để qua chặn tên trang" (pref `web_frag`, mặc định **bật**) và "Cách tách gói"; bảng Chặn quảng cáo trong trình duyệt có cùng công tắc và chọn cách tách để so nhanh. WebView không hỗ trợ `PROXY_OVERRIDE` thì các mục này ẩn.
- Đã thử trên máy soát: tìm SNI đúng trên ClientHello thật, cả 4 cách tách đều bắt tay TLS 1.3 thành công với máy chủ thử cục bộ. Chưa thử được với nhà mạng của Sơn: cách này có thể không qua được nếu bộ lọc ghép gói lại trước khi đọc.
- Thêm khoảng vài chục KB mã, không thêm thư viện.

Chỉ sửa mã, commit `[skip ci]`, chưa build. Soát bằng `javac`: không lỗi.

Build: 17/12/2026 Sơn nói "Build trên tag test", run 49982851796 (commit 42fcbf1) thành công, tag `test` trên readerPM-Public-APK đã cập nhật (arm64 148,48 MB). `latest` vẫn 4.6.4, chưa gộp vào main.

### 13f. Bỏ hẳn GeckoView (17/12/2026)
Sơn thử bản tách gói (§13e): qua được nhà mạng ngay lần đầu với cách mặc định. Anh chọn "Bỏ Gecko luôn" vì WebView đã dùng các bộ lọc của uBlock.
- Gỡ thư viện `org.mozilla.geckoview:geckoview` (build.gradle) và kho Maven của Mozilla (settings.gradle).
- Xoá `Gecko.java` (runtime, uBlock Origin, tiện ích, DoH AdGuard của Firefox), `BrowserActivity.java`, `WebPrompts.java`, `res/layout/activity_browser.xml`, tiện ích phụ `assets/ppreader/` (WebBrowserActivity đã có bản script trang riêng), và khai báo `.BrowserActivity` trong manifest.
- `Prefs.browserClass` luôn trả về `WebBrowserActivity`; bỏ pref `browser_engine`. Cài đặt > Duyệt web bỏ mục "Lõi trình duyệt", thay bằng dòng chỉ xem "WebView của máy" (phiên bản). Menu trình duyệt bỏ mục "Lõi trình duyệt" và bảng chuyển về Firefox. Các mục bộ lọc, DNS, tách gói giờ luôn hiện.
- Công tắc "DNS AdGuard" giờ chỉ thêm danh sách tên miền của AdGuard vào bộ chặn WebView (không còn DoH của Firefox).
- Bộ nhớ đệm (Cài đặt > Bộ nhớ đệm): xoá cache dùng `WebView.clearCache`, xoá toàn bộ dùng `CookieManager`, `WebStorage`, `WebViewDatabase`; dung lượng đo ở thư mục `app_webview` thay cho `files/mozilla`.
- `App.onCreate` xoá hồ sơ Gecko cũ `files/mozilla` (cache, cookie, uBlock Origin) ở luồng nền, một lần.
- Giới thiệu: thay GeckoView bằng adblock-rust (MPL 2.0) trong danh sách thư viện.
- Ước tính APK arm64 giảm từ ~148,5 MB xuống khoảng 56–58 MB (GeckoView chiếm ~92 MB theo đo bản 4.6.5).
- Chưa kiểm được: chỉ soát bằng `javac` với stub (không lỗi mới), chưa build Gradle; đăng nhập các trang trong Firefox cũ không chuyển sang WebView, anh cần đăng nhập lại.

Chỉ sửa mã, commit `[skip ci]`, chưa build.

### 13g. Nút thông tin phim nhỏ, kéo được (17/12/2026)
Ảnh chụp của Sơn: viên "Thông tin <mã>" ở giữa đáy che mất nút "Ẩn" của thanh chọn phần tử.
- Mã phim trên trang giờ hiện bằng nút tròn 40dp chỉ có chữ "i" (`infoDot` trong `WebBrowserActivity`), mặc định ở góc dưới bên phải. Bấm để xem thông tin, giữ để hiện mã, kéo để dời. Thả ra thì nút bám vào cạnh trái hoặc phải gần nhất và giữ độ cao; vị trí được nhớ cho mọi trang (pref `info_dot_end`, `info_dot_y`).
- Khi thanh chọn phần tử đang mở (`picking`), app ẩn nút "i", viên báo link PikPak và nút video. Script của thanh gọi `__rpm.pickDone()` khi đóng để hiện lại. Đổi trang hoặc đổi tab cũng xoá trạng thái này.
- Viên giữa đáy vẫn dùng cho "N link PikPak trên trang" và "Trang muốn chuyển sang…".
- **Lỗi văng (sửa 17/12/2026):** bản build `49988011233` văng mỗi lần mở trình duyệt (`NullPointerException` ở `activate()`), vì `setupInfoDot()` được gọi sau `restoreTabs()` mà `activate()` đã ẩn nút. Đã chuyển `setupInfoDot()` lên trước `restoreTabs()`. Chưa build lại.

Chỉ sửa mã, commit `[skip ci]`, chưa build. Soát bằng `javac`: không lỗi.

Build: chưa build riêng; được build chung ở §13h.

### 13h. Thu hẹp khoảng cách với uBlock Origin (17/12/2026)

Sơn hỏi vì sao tiện ích uBO trên Gecko chặn tốt hơn bộ lọc trên WebView dù đã thêm nhiều danh sách và DNS AdGuard. Đã tìm ra 5 chỗ hụt, Sơn chọn "Làm cả 5 mục":

1. **Quy tắc ẩn nâng cao (procedural) bị mất.** Thư viện adblock-rust có tính các quy tắc `:has-text()`, `:upward()`, `:remove()`, `:style()`… nhưng lớp bọc JNI không trả ra (chỉ trả `selectors` và `js`). Nay `WebAdBlock.Proc` tự đọc các dòng `site#?#…` và `site##…` có cú pháp nâng cao lúc dựng bộ chặn, lưu `files/webadblock/proc.txt` (EasyList ~290, uBO filters ~240, ABPVN ~9 quy tắc, có quy tắc `:style()` cho trang Việt). Script đầu trang có bộ chạy riêng: `has-text`/`contains`, `min-text-length`, `upward`/`nth-ancestor`, `xpath`, `matches-css(-before/-after)`, `matches-attr`, `matches-path`, `watch-attr`, `has`/`if`, `not`/`if-not` (lồng được), và hành động ẩn, `remove()`, `style()`, `remove-attr()`, `remove-class()`. Chưa hỗ trợ `:others()`, `:matches-prop()` (bỏ qua quy tắc đó). `:style()` trên bộ chọn thường được đổi thẳng thành CSS.
2. **Scriptlet bị CSP chặn `eval`.** Trước đây scriptlet chạy bằng `eval` trong trang nên trang có CSP chặn hết. Nay khi trang chính được tải, `WebBrowserActivity.preScripts` đăng ký scriptlet của đúng tên miền đó bằng `WebViewCompat.addDocumentStartJavaScript` (chạy trước mọi script của trang, không bị CSP, ở mọi khung cùng nguồn), gỡ bản đăng ký cũ khi đổi trang. `eval` chỉ còn là dự phòng; trang chặn `eval` ở khung chính thì gọi `__rpm.needEval` để app chạy bằng `evaluateJavascript`.
3. **Đoán sai loại yêu cầu.** WebView không cho biết yêu cầu là script, XHR hay ảnh, nên quy tắc `$script`, `$xhr`… hay trượt. Nay script đầu trang móc `XMLHttpRequest.open`, `fetch`, `sendBeacon` báo loại qua `__rpm.kind` (lưu tạm theo thẻ, tối đa 3.000 địa chỉ), còn `WebAdBlock.type()` đoán thêm theo `Sec-Fetch-Dest`, đuôi file (`.json`/`.xml` → xhr; `.mpd`/`.ts`/`.m4s` hoặc có `Range` → media), phương thức không phải GET, header `X-Requested-With`, và `Accept: */*` không đuôi → script.
4. **Khung `about:blank`/`srcdoc` không được ẩn quảng cáo.** WebView không chạy script đầu trang trong các khung này. Nay script ở trang cha tự gắn vào mọi khung cùng nguồn (khi khung tải xong và khi trang thêm khung), dùng địa chỉ của trang cha để lấy quy tắc.
5. **Yêu cầu từ service worker không qua bộ chặn.** Thêm `ServiceWorkerControllerCompat` + `ServiceWorkerClientCompat` (khi WebView hỗ trợ): yêu cầu của service worker được kiểm tra theo trang ở thẻ đang mở, bị chặn thì trả rỗng và cộng vào số đã chặn.

**File:** `assets/rpm/adblock.js` (mới, thay hằng `PAGE_START_JS` cũ; `WebAdBlock.pageJs()` nạp một lần), `WebAdBlock.java` (`Proc`, `type()`, `cosmeticJson()`, `scriptlets()`, bộ nhớ quy tắc theo tên miền), `WebBrowserActivity.java` (`preScripts`, `swClient`, Bridge `kind`, `needEval`).

**Đã soát:** `javac` với lớp giả lập (không lỗi ở hai file Java); `node --check` đạt; chạy thử script trong jsdom: ẩn/xoá/đổi style theo quy tắc nâng cao, `:not(:has-text())` không ẩn nhầm, scriptlet chạy, XHR báo loại đúng, khung about:blank được gắn CSS, phần tử thêm sau được ẩn. **Chưa thử trên máy.**

**Rủi ro cần để ý khi Sơn thử:** quy tắc nâng cao có thể làm trang nặng hơn một chút (chạy lại tối đa mỗi 100–1.000 ms khi trang thay đổi); scriptlet chạy sớm hơn nên trang nào trước đây chạy được có thể bị vỡ (tắt chặn riêng trang đó ở nút khiên).

**Build 17/12/2026:** Sơn cho phép riêng lần này ("Em code xong tự build luôn nhé, chỉ lần này thôi"): build lên tag `test`, gồm §13f (bỏ Gecko), §13g (nút "i") và §13h. Kết quả ghi ở dòng dưới. Các lần sau vẫn chờ Sơn nói "build".

**Kết quả:** run `49988011233` (commit `6512fc0`) **thành công**. Tag `test` trên `readerPM-Public-APK` đã cập nhật: `readerPM-arm64-v8a.apk` 54,0 MB (trước khi bỏ Gecko là 148,5 MB), `readerPM-armeabi-v7a.apk` 49,5 MB. `latest` vẫn 4.6.4, chưa gộp `main`. Chưa thử trên máy.

### 13i. Rà soát ổn định và giao diện (17/12/2026)

Sơn nhờ rà soát cả app ("Rà soát lại xem cần làm gì và thêm gì cho ổn định và đẹp"), rồi chọn làm hết ("Em làm tất cho anh đi, rồi sửa luôn phần lỗi vừa rồi"). Chỉ sửa mã, commit `[skip ci]`, **chưa build, chưa thử trên máy**.

**Ổn định (S1–S8):**
1. **Làm mới phiên PikPak hai lần cùng lúc.** `PikPakApi.ensureAccessToken` thành `synchronized`; khi máy chủ báo token hết hạn (401 hoặc mã 16/4121/4122), `refreshAfterReject(usedToken)` chỉ làm mới nếu token vẫn là cái vừa bị từ chối (luồng khác đã làm mới thì dùng luôn). Trước đây hai luồng cùng làm mới, refresh token cũ bị vô hiệu, có lúc văng ra màn đăng nhập.
2. **Văng khi kết quả về sau lúc rời màn hình; hết bộ nhớ thì vòng xoay mãi.** `App.bg` có thêm bản nhận `Executor`; bắt `OutOfMemoryError` (báo "Máy thiếu bộ nhớ, thử lại sau") và mọi `Throwable`; mỗi lần trả kết quả bọc trong `deliver()` bỏ qua `BadTokenException` và `IllegalStateException` của màn hình đã đóng. `BaseActivity.alive()`; `handleError`/`noOriginal` không hiện hộp thoại khi màn hình đã đóng.
3. **Tìm kiếm khựng lần đầu.** `App.onCreate` đọc trước `MovieIndex` ở luồng nền; `SearchActivity` lấy số phim bằng `App.bg`.
4. **File lưu hỏng khi app bị tắt giữa chừng.** `AppDirs.writeAtomic()` (ghi `.tmp`, fsync, `ATOMIC_MOVE`, dự phòng `renameTo`) và `AppDirs.replace()`. Dùng cho chỉ mục phim (`MovieIndex.save`, dựng JSON ngoài khoá), file thông tin phim và bộ nhớ tag của `MetaFetcher`, các file của bộ chặn quảng cáo (`engine.bin` chỉ thay khi `serializeTo` thành công).
5. **Proxy tách gói giữ kết nối chết mãi.** `WebFrag`: sau CONNECT đặt `soTimeout` 60 giây và keep-alive cho cả hai đầu; hai chiều dùng chung mốc hoạt động cuối, im quá 5 phút thì đóng.
6. **DNS không nhớ kết quả.** `WebDoh` có bộ nhớ 300 tên, sống 5 phút; máy chủ chính trả rỗng hoặc lỗi thì hỏi máy chủ dự phòng; xoá bộ nhớ khi đổi DNS.
7. **Dựng bộ lọc tốn bộ nhớ và chiếm luồng chung.** `WebAdBlock.EXEC` (một luồng riêng, ưu tiên thấp) cho cập nhật/dựng lại; tải từng danh sách thẳng vào file (`fetchTo`, kiểm tra đầu file không phải HTML, đủ 200 byte) rồi đọc theo dòng; giải phóng chuỗi quy tắc ngay sau khi nạp vào bộ chặn.
8. **Gợi ý cho chạy nền.** Cài đặt > Thông báo có dòng "Cho chạy nền": kiểm tra `isIgnoringBatteryOptimizations`, bấm thì mở hộp xin phép (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, thêm quyền `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` trong manifest), không được thì mở trang pin hoặc trang thông tin app. Máy Huawei/Honor có thêm dòng hướng dẫn "Pin > Khởi chạy ứng dụng > readerPM > Quản lý thủ công, bật Chạy nền". **Chưa biết 卓易通 trên HarmonyOS có mở được hộp này không.**

**Giao diện (U1–U5):**
1. **Màu Telegram theo bộ màu.** Bỏ xanh cố định `0xFF2AABEE` ở `TelegramActivity`/`TgChatActivity` (nút, ảnh đại diện "Tin nhắn đã lưu", số chưa đọc, nút gửi, tên người gửi, ô mã OTP) sang `R.color.accent`, chữ trên nền màu dùng `on_accent`. Đỏ báo lỗi `0xFFFF6B6B` (khó đọc ở chế độ sáng) đổi sang `R.color.danger` ở Telegram, `OtpView`, `Transfers`, dòng nguy hiểm trong `Ui.row`, "Xoá NAS", "Đóng tất cả thẻ". Link trong tin nhắn: tin gửi dùng `on_accent`, tin nhận dùng `accent` (trước là xanh nhạt cố định). Còn giữ: icon Telegram trong menu nguồn (màu thương hiệu), `Island` (nền tối cố định).
2. **Emoji thành biểu tượng.** `BrowseAdapter.icon()` trả drawable (thư mục, video, nhạc, ảnh, phụ đề, sách/PDF, nén, APK, khác), `item_file.xml` đổi ô icon thành `ImageView` tô màu `accent`. Link PikPak dùng `ic_link`/`ic_globe`. Menu ở `MainActivity` dùng `add(icon, …)` thay "✏ 🔗 🗑 ○ ✓ ↗ ⬇". Kính lúp ở màn tìm kiếm không ra kết quả thành `ic_search`.
3. **Màn trống thống nhất.** `Ui.empty(Activity, int icon, …)` (icon là drawable, `view_empty.xml` đổi sang `ImageView`); thêm `Ui.emptyView(...)` tạo khối trống cho màn dựng bằng mã; lớp mới `EmptyBox` thay `TextView emptyText` ở `TelegramActivity`, `TgChatActivity`, `TgTopicsActivity`, `TgFilesActivity` (`setText` giữ nguyên cách gọi, lỗi dùng `error()`, tab media dùng `show(icon, …)`). Torrent: "Chưa có torrent nào", "Chưa có nhiệm vụ nào" dùng `Ui.emptyView`.
4. **Tách Cài đặt > Duyệt web.** Trang chính còn: Tìm bằng DuckDuckGo, Chặn cửa sổ bật lên, WebView của máy, và hai dòng mở trang con. `SettingsActivity` nhận extra `page`: `"adblock"` (Chặn quảng cáo: Bộ lọc, Chọn danh sách, Danh sách bằng link, Quy tắc riêng; mục Thêm: DNS AdGuard) và `"net"` (Mạng và DNS: Tách gói, Cách tách gói; DNS: DNS cho WebView, Dùng DNS này cho mọi trang; Vượt chặn: Tự vượt chặn, Xóa danh sách đi vòng). Trang con ẩn thanh tab dưới.
5. **Kính thật cho thanh dưới trình duyệt.** Cài đặt mới "Trang web chạy dưới thanh dưới" (Giao diện, mặc định bật; pref `glass_web`, `Glass.webFloat()` = bật và "Làm mờ trực tiếp" bật). Khi bật: `NavBar.attach` dùng `Glass.floatUnder` cho trình duyệt như các màn khác; trang chạy dưới thanh, `GlassView` chép trang để làm mờ (với trình duyệt chép tối đa mỗi 120 ms, chép thêm một lần khi dừng; không chép khi thanh đã trượt ra ngoài màn hình); cuộn xuống thì thanh trượt đi, cuộn lên thì hiện lại, đổi trang/đổi tab thì hiện lại. Trang ngắn không cuộn được thì khung trang chừa chỗ cho thanh (`fitShort`) để không che nút cuối trang. Nút video nổi và viên báo nâng lên trên thanh, nút "i" không kéo xuống dưới thanh được. **Rủi ro:** trên máy yếu có thể giật khi cuộn (tắt cài đặt này), phần tử cố định ở đáy trang bị che cho tới khi cuộn xuống.

**File:** `App`, `BaseActivity`, `PikPakApi`, `SearchActivity`, `MovieIndex`, `AppDirs`, `MetaFetcher`, `WebAdBlock`, `WebAdBlockUi`, `WebFrag`, `WebDoh`, `SettingsActivity`, `Glass`, `GlassView`, `NavBar`, `WebBrowserActivity`, `Ui`, `EmptyBox` (mới), `BrowseAdapter`, `MainActivity`, `OfflineActivity`, `TelegramActivity`, `TgChatActivity`, `TgTopicsActivity`, `TgFilesActivity`, `TorrentActivity`, `Transfers`, `OtpView`, `NasEditActivity`, `AndroidManifest.xml`, `item_file.xml`, `view_empty.xml`.

**Đã soát:** `javac` với lớp giả lập: số lỗi ở mọi file y như trước khi sửa (chỉ lỗi thiếu thư viện giả lập: jsoup, recyclerview, material, TDLib…), các file chỉ dùng Android thuần không lỗi.

**Build 17/12/2026:** Sơn nói "Build". Run `50018065499` (commit `2208c12`) **thành công**, tag `test` cập nhật: arm64 khoảng 54 MB, v7a khoảng 49,5 MB. `latest` vẫn 4.6.4, chưa gộp `main`. Chưa thử trên máy.

### 13j. Tự nhận biết banner quảng cáo (17/12/2026)

**Vì sao:** trên bản `50018065499` Sơn vẫn thấy banner nhà cái (khung 9BET nổi giữa trang, thanh VIC "nổ hũ" dưới trình phát) trên một trang phim. Không danh sách nào (ABPVN, EasyList, uBO, hostsVN) có luật cho trang đó: ABPVN chỉ có `.banner-preload`, `catfish-*` cho vài trang cụ thể (baprang1, vn-motchill…). Banner tải từ chính tên miền trang nên DNS cũng không chặn. Sơn chọn: làm bộ chặn chung, **không chỉ banner cờ bạc mà mọi banner quảng cáo**. Chưa biết tên trang.

**Cách làm** (`assets/rpm/adblock.js` phần 7, chạy khi JSON có `banners: true`):
1. **Tên class/id hay gặp** (`BWORDS`: catfish, banner-preload, preload-ad, sticky-ad, float-ad, popup-ad, banner-ads, top-ads, bottom-ads, quangcao…), ẩn bằng CSS ngay từ đầu (`[class*="…" i]`, trừ html/body).
2. **Xem từng ảnh / khung / khối có ảnh nền** (tối đa 600 mỗi lượt, 250 ms sau mỗi thay đổi trang, khi ảnh tải xong và ở giây 1, 3, 6, 10, 20). Cộng điểm: bấm dẫn sang tên miền khác hoặc qua link chuyển tiếp (`/go/`, `?url=`) +2; chữ nhà cái trong địa chỉ/tên (9bet, nohu, w88, tai-xiu…) +3; chữ quảng cáo (ads, banner, qc, sponsor…) +1; ảnh GIF +1; hình dạng banner (dải ngang ≥ 2,8:1 hoặc cỡ IAB 300×250, 320×50, 728×90…) +1; alt mô tả dài -2. Ảnh nhỏ (< 100×28) bỏ qua; khung YouTube/trình phát/captcha/bình luận không đụng.
3. **Nằm trong khung cố định (fixed/sticky):** +2. Ẩn cả khung nổi nếu nó chỉ là quảng cáo (ít chữ, ≤ 3 ảnh, ≤ 4 link) – popup giữa màn và nền tối của nó, thanh dính đáy. Khung cố định có video (trình phát nổi) hoặc nhiều chữ (thanh menu của trang) thì không ẩn. Không dẫn ra ngoài thì phải có nút đóng hoặc chữ/ảnh GIF quảng cáo.
4. **Banner trong trang:** phải dẫn ra ngoài và đủ 4 điểm; ẩn khối nhỏ nhất bao quanh mà không chứa gì khác (`unit`).
5. Ẩn popup to thì mở lại cuộn trang nếu popup đã khoá (`overflow:hidden` trên html/body).
6. Số banner đã ẩn cộng vào "đã chặn N mục" của trang (`Bridge.hid`).

**Cài đặt:** Cài đặt > Duyệt web > Chặn quảng cáo > Thêm > **"Tự nhận biết banner quảng cáo"** (mặc định bật; pref `banners` trong `webadblock`). Nút khiên trong trình duyệt có **"Tự ẩn banner trên <trang>"** để tắt riêng trang bị ẩn nhầm (pref `banner_off`, theo tên miền gốc). Trang tắt ẩn chung (`$generichide`) hoặc tắt chặn thì cũng không chạy.

**File:** `adblock.js`, `WebAdBlock` (bannersOn/setBannersOn, bannersOffOn/setBannersOffOn, `banners` trong `cosmeticJson`), `WebBrowserActivity` (Bridge.hid, công tắc trong nút khiên), `SettingsActivity`.

**Đã soát:** `node --check`; thử bằng jsdom trên trang giả: ẩn đúng popup cố định dẫn ra ngoài, thanh GIF dẫn sang trang nhà cái, banner "9bet" đi qua `/go/`, khối `.banner-preload`; không ẩn đầu trang dính có logo, ảnh bài viết có alt dài, huy hiệu Google Play, ảnh phim trong trang, khung YouTube, ứng dụng nằm trong khung cố định. `javac` với lớp giả lập: số lỗi không đổi. **Chưa build, chưa thử trên máy.** Rủi ro: có thể ẩn nhầm ảnh dẫn ra ngoài có hình dạng banner (tắt riêng trang ở nút khiên).

**Build 17/12/2026:** Sơn nói "Build". Run `50028805045` (commit `44406c4`) **thành công**, tag `test` cập nhật: arm64 khoảng 54 MB, v7a khoảng 49,6 MB. `latest` vẫn 4.6.4, chưa gộp `main`. Chưa thử trên máy.

### 13k. Cập nhật chỉ bằng nút, tự tải về (17/12/2026)

**Sơn chọn:** "chỉ cần nút kiểm tra thôi, và tự tải về, ko cần chu kì" (anh tự biết khi nào có bản mới).

**Đã làm (chưa build):**
- `Updater.java`: bỏ `autoCheck`, `EVERY_MS` (12 tiếng), `autoOn`/`setAutoOn`. `manualCheck` là cách kiểm tra duy nhất; có bản mới thì gọi `download` ngay và đặt `installWhenReady`.
- `NavBar.java`: bỏ lần kiểm tra lặng lẽ khi mở app (`startupChecks`).
- `SettingsActivity.java`: bỏ thẻ "Tự kiểm tra bản mới". Thẻ phiên bản vẫn có nút "Kiểm tra bản mới"; khi tìm thấy bản mới, thẻ chuyển sang thanh tải với phần trăm, tải xong thì tự mở màn cài đặt của Android **một lần** (nếu anh còn ở trang Cài đặt). Rời trang giữa chừng thì vẫn tải nền, xong có thông báo "Đã tải xong", quay lại bấm "Cài đặt".
- Khoá cũ `upd_auto` trong SharedPreferences để nguyên, không còn ai đọc.

**Đã soát:** `javac` với lớp giả lập, lỗi chỉ khác do lớp giả (không có lỗi mới thật). Chưa build, chưa thử trên máy.

### 13z. Trình duyệt WebView hiện có gì (tổng hợp)

**Cài đặt > Duyệt web** (từ §13i chia thành trang chính và hai trang con): trang chính có Tìm bằng DuckDuckGo · Chặn cửa sổ bật lên · WebView của máy (chỉ xem phiên bản) · **Chặn quảng cáo** (trang con: Bộ lọc quảng cáo, Chọn danh sách lọc, Danh sách lọc bằng link, Quy tắc riêng, Tự nhận biết banner quảng cáo (§13j, mặc định bật), DNS AdGuard) · **Mạng và DNS** (trang con: Tách gói để qua chặn tên trang (mặc định bật), Cách tách gói, DNS cho WebView (9 lựa chọn, NextDNS có ô ID), Dùng DNS này cho mọi trang (thử, mặc định tắt), Tự vượt chặn của nhà mạng (mặc định bật), Xóa danh sách trang đi vòng). Cài đặt > Giao diện có "Trang web chạy dưới thanh dưới".

**Trong trình duyệt:** nút khiên/menu > Chặn quảng cáo (bật/tắt chung, tắt riêng trang, tự ẩn banner trên trang, đi qua DNS trên tên miền này, tách gói và cách tách để so nhanh, bỏ phần tử đã ẩn trên trang); menu > Chọn phần tử để ẩn; nhấn giữ link/ảnh > Ẩn phần tử này; nút "i" thông tin phim (kéo được); nút video nổi; viên báo link PikPak.

**Bộ chặn có 6 lớp:** (1) chặn yêu cầu mạng bằng adblock-rust, (2) CSS ẩn riêng từng trang + scriptlet, (3) ẩn chung theo class/id (`generic.txt`), (4) quy tắc ẩn nâng cao (`proc.txt`), (5) danh sách máy chủ quảng cáo cũ (`AdBlock`) khi bộ chặn chưa dựng xong, (6) tự nhận biết banner mà danh sách chưa có (§13j). Dữ liệu ở `files/webadblock/`, tự cập nhật mỗi 7 ngày.

## 14. Cách làm tiếp (khi chuyển sang chat Claude thường)

1. **Đọc mục 0, 1, 9 trước.** Quy tắc: viết tiếng Việt, bàn trước, chỉ build khi Sơn nói "build".
2. **Lấy mã:** repo `PrimoGin/readerPM` (công khai từ 25/12), nhánh **`dev`**. Chat thường có thể không có quyền repo; khi đó Sơn tải zip nhánh này từ GitHub và gửi file cần sửa, hoặc dùng Claude Code gắn repo.
3. **Sửa mã:** làm trên `dev`, đẩy lên `dev` không kích hoạt dựng.
4. **Build thử (khi Sơn nói "build"):** `git push origin dev:test/android`, commit cuối không có `[skip ci]`. Bản thử lên **tag `test`** (pre-release) của `readerPM-Public-APK`; app không tự mời cập nhật lên bản thử, Sơn tải APK trong trang release đó và cài đè.
5. **Phát hành chính thức (bản kế tiếp, chỉ khi Sơn bảo gộp/phát hành):** tăng versionCode/versionName trong `app/build.gradle` (đang 58/"4.9.2", Sơn chọn số bản kế), dựng thử qua `test/android`, đạt thì đẩy đúng commit đó vào `main`: workflow xoá APK cũ trong `latest`, đăng release `latest` ở cả hai repo bằng secret `PUBLIC_REPO_TOKEN`, app trên máy Sơn sẽ mời cập nhật. Ghi chú phát hành viết dạng gạch đầu dòng.
6. **Soát lỗi không cần build:** đã quen dùng `javac` với jar `android-all` (Robolectric) cộng vài lớp androidx giả lập; JS chạy `node --check` và thử trong jsdom. Lỗi ở các file khác do thiếu stub là bình thường. Từ phụ đề AI: thêm `classes.jar` của sherpa-onnx 2.0.3 (lấy trong file `.aar` ở release GitHub của k2-fsa), jar OkHttp, và lớp `TdApi`/`Client` của TDLib vào classpath; so số lỗi từng file với lần trước, chỉ lỗi thiếu stub (media3, libvlc, androidx) là chấp nhận được. Sau khi dựng: tải APK ở tag `test`, kiểm cỡ, chứng chỉ (đọc APK Signing Block, SHA-256 chứng chỉ đầu phải là `c7506ac4…a676`) và tìm chuỗi code mới trong `classes*.dex`.
7. **Ghi lại** mỗi đợt việc vào HANDOFF này (mục mới dưới mục 13 hoặc mục 8), kèm commit và run id khi build.

## 15. Trình tải về và tải video trong trình duyệt (nhánh `claude/project-thread-4u05yu`, 17/12/2026)

**Sơn hỏi:** gắn MDM (Mister Download Manager, `anefzaoui/misterdownloadmanager`, anh đã fork và build) vào WebView được không; đọc kỹ MDM xem có gì thêm vào app theo "cách 3"; "em cứ chạy code thử đi, xem sao, nếu được thì anh mới build". Nhánh mới tách từ `main` (4.6.6, `ed0bb4b`), mọi commit có `[skip ci]`, **chưa build**, tag `latest` không đụng.

**MDM:** lõi viết bằng Rust (thư mục `crates/`), app Android chạy GameActivity, nên **không dùng lại mã được**, chỉ học cách làm. MDM tải video bằng youtubedl-android 0.18.1 (Python 3 + QuickJS) và ffmpeg rút gọn của riêng họ (`tools/ffmpeg/build.sh`). Theo CHANGELOG của MDM, đổi ffmpeg đầy đủ sang bản rút gọn làm app Android giảm từ 76,5 xuống 43,9 MB.

**6 việc Sơn chọn và chỗ làm:**
1. *Bắt file trang web bắt đầu tải:* `WebBrowserActivity.fileDownload` (trước đây chỉ báo "Trình duyệt này không tải file"). Bảng nhỏ có tên (từ Content-Disposition), cỡ, Tải về / Phát (nếu là video) / Sao chép link; tải bằng cookie, User-Agent và trang giới thiệu (referer) của trang. Cài đặt > Lưu trữ > "Hỏi trước khi tải file từ trang web" (mặc định bật; tắt thì tải luôn). File `blob:`/`data:` (trang tự tạo trong trình duyệt) báo chưa tải được.
2. *Tải nhiều luồng:* `MultiGet.java` (dò cỡ bằng `Range: bytes=0-0`, chia phần, mỗi luồng ghi thẳng vào đúng chỗ trong file bằng `FileChannel`, luồng xong sớm thì chia đôi phần lớn nhất còn lại, kiểu IDM). Cài đặt > Lưu trữ > "Số luồng cho mỗi file" (1/2/4/8/16, mặc định 8) và "Tải cùng lúc" (1–4 file, mặc định 2). Máy chủ không cho chia thì tải một luồng như cũ.
3. *Tạm dừng / tải tiếp, cả khi tắt app hay rớt mạng, tự thử lại:* các phần (`parts`) lưu trong hàng chờ (SharedPreferences `downloads`), mở app lại thì tải tiếp; mất mạng thì chờ có mạng (không tính vào số lần thử); thử lại tới 8 lần. Bấm tạm dừng giữ nguyên trạng thái tạm dừng cả sau khi mở lại app.
4. *Chạy nền có thông báo:* thông báo "Đang tải N file · tốc độ", danh sách từng file, nút **Dừng hết**; mỗi file xong hoặc lỗi có thông báo riêng, bấm vào mở bảng Đang tải. Bảng Đang tải (`Transfers.java`) có nút "Dừng hết / Tiếp tục hết", từng file hiện số luồng, mảnh HLS, đang ghép.
5. *Nút "có video":* HLS (.m3u8) giờ tải được: `HlsGrab.java` đọc danh sách chất lượng (kể cả tiếng tách riêng), tải mảnh song song, giải mã AES-128, gộp; rồi `Mux.java` (MediaMuxer của Android) chuyển sang MP4; không chuyển được thì giữ file `.ts`. DASH (.mpd) vẫn chỉ phát. Mảnh video YouTube (`googlevideo…mime=video`) không còn bị coi là file tải được; trang YouTube (watch/shorts/live, youtu.be) hiện nút "Tải video" dùng yt-dlp.
6. *Nhấn giữ link:* thêm "Tải file ở link này" và "Tải video ở link này (yt-dlp)" (đã có mở thẻ mới, sao chép link).

**yt-dlp (`Ytdl.java`):** thư viện `io.github.junkfood02.youtubedl-android:library:0.18.1`. yt-dlp **chỉ dùng để đọc trang** (`-J --no-playlist`, cookie WebView ghi ra file kiểu Netscape); file hình và tiếng do trình tải của app tải nhiều luồng (yêu cầu 10 MB/lần cho YouTube), rồi ghép bằng MediaMuxer: H.264 + AAC thành MP4, VP9 + Opus thành WebM (khi chiều cao đó không có H.264); "Chỉ tiếng" lưu M4A. Không cần ffmpeg. yt-dlp trong thư viện là bản 2025.11.12 (cũ); `app/build.gradle` có task `ytdlpZipapp` tự dựng bản **2026.12.12** (+ `yt-dlp-ejs` 0.9.0) từ wheel trên PyPI, kiểm sha256, đặt thành `res/raw/ytdlp` của app để thay bản của thư viện (đã thử task riêng: file chạy được, `--version` ra 2026.12.12). Cài đặt > Lưu trữ > "yt-dlp": xem bản, "Cập nhật yt-dlp" (lấy bản mới từ GitHub của yt-dlp), "Chuẩn bị ngay". Lần đầu dùng giải nén Python ~40 MB vào bộ nhớ app.

**ffmpeg rút gọn của MDM (Sơn chọn "cách 1", 17/12/2026):**
- *Dựng ở đâu:* nhánh **`ffmpeg-build`** (nhánh mồ côi, chỉ có `tools/ffmpeg/` và `.github/workflows/ffmpeg.yml`, giống cách làm `tdlib-build`). `build.sh` và `components.txt` chép nguyên từ MDM (commit ghi trong `tools/ffmpeg/MDM-COMMIT.txt`, giấy phép GPL 3 của repo MDM): ffmpeg 9.1 + LAME, Opus, libvpx, OpenH264, dav1d, OpenSSL 3, mọi nguồn kiểm sha256, NDK 28.2.13676358, API 26. Push vào nhánh này (hoặc bấm Run workflow) là dựng lại và đăng `ffmpeg-android.zip` vào release **`ffmpeg`** của repo riêng `PrimoGin/readerPM`. Lần dựng đầu: run `50060930879`, thành công, khoảng 9 phút.
- *Vào APK thế nào:* `build.yml` có bước "ffmpeg" ngay trước "Build APK": tải release `ffmpeg`, chép `lib/arm64-v8a/*.so` vào `app/src/main/jniLibs/arm64-v8a/` và giấy phép vào `app/src/main/assets/licenses/ffmpeg/`. Thiếu release thì chỉ cảnh báo, APK vẫn build (không có ffmpeg). `useLegacyPackaging true` là bắt buộc: ffmpeg là chương trình `libffmpeg.so` phải được giải nén ra thư mục thư viện mới chạy được.
- *Dung lượng thật (đo từ file zip):* 8 file .so tổng 18,0 MB, nén trong APK khoảng **8,2 MB** (libavcodec 8,2 MB → 3,8; libavformat 6,8 → 3,1; còn lại nhỏ). Không trùng tên với thư viện của VLC (libvlc.so, libc++_shared.so).
- *Mã:* `Ffmpeg.java` chạy chương trình bằng `ProcessBuilder` với `LD_LIBRARY_PATH` = thư mục thư viện, `TMPDIR`, `HOME`, và `SSL_CERT_FILE` trỏ tới file PEM app tự xuất từ kho chứng chỉ của Android (`AndroidCAStore`, cả chứng chỉ người dùng tự cài; làm lại mỗi ngày) vì OpenSSL không đọc được thư mục chứng chỉ của Android. Đọc tiến độ qua `-progress pipe:1`, độ dài qua dòng `Duration:`; huỷ thì gửi SIGTERM (ffmpeg đóng file gọn). `FfmpegInfo.java`: Cài đặt > Lưu trữ > "ffmpeg" (có hay không, bản, giấy phép LGPL 3 và giấy phép từng thư viện, bắt buộc phải cho xem).
- *Dùng vào đâu (`DownloadService`):* (1) ghép hình + tiếng và chuyển HLS sang MP4 giờ dùng ffmpeg `-c copy` trước (không nén lại), ffmpeg lỗi thì lùi về MediaMuxer như cũ, vẫn lỗi thì HLS giữ `.ts`; (2) **ghi phát trực tiếp** (HLS live, cả từ trình duyệt lẫn yt-dlp): ffmpeg ghi ra `.ts`, bấm tạm dừng là dừng ghi và lưu thành MP4, huỷ là bỏ; rớt mạng hay tắt app thì lần sau ghi tiếp vào mảnh mới rồi nối; (3) **đổi tiếng sang MP3 / Opus / FLAC** (`Job.conv`). `Ytdl.choices(in, ffmpeg)`: có ffmpeg thì mọi độ phân giải đều ghép được (VP9/AV1/H.265 với tiếng nào cũng được, vào MP4, WebM hoặc MKV tuỳ cặp mã), thêm 3 dòng "Chỉ tiếng · MP3/Opus/FLAC", và trang phát trực tiếp hiện các chất lượng để ghi.
- *Chưa làm được:* DASH (.mpd) vẫn chỉ phát (bản ffmpeg này không có bộ đọc DASH; YouTube thì yt-dlp đã tách sẵn file nên không cần), HLS mã hoá SAMPLE-AES và video có DRM. Link YouTube hết hạn sau vài giờ: tải dở quá lâu rồi tiếp thì có thể lỗi 403, phải tải lại.

**Dung lượng APK arm64 (ước tính, chưa build được ở đây vì máy làm việc không vào được dl.google.com để có Android SDK):** bản 4.6.6 = 54,0 MB. yt-dlp: libpython 14,05 MB + QuickJS 0,43 MB + yt-dlp 2,94 MB + mã Java/Kotlin thêm khoảng 0,8 MB ≈ +18 MB. ffmpeg rút gọn: +8,2 MB (đo thật). Tổng **khoảng 80 MB**; cài vào máy chiếm thêm khoảng 18 MB cho ffmpeg và khoảng 40 MB khi giải nén Python lần đầu dùng yt-dlp. (So sánh: ffmpeg đầy đủ của youtubedl-android là +35,4 MB.)

**Đã soát:** `javac` với `android-all` + lớp androidx giả lập + jar của youtubedl-android: các file mới (`MultiGet`, `Mux`, `HlsGrab`, `Ytdl`, `Ffmpeg`, `FfmpegInfo`) không lỗi; các file sửa chỉ còn lỗi do thiếu lớp androidx giả lập. Chưa build, chưa thử trên máy.

**Build thử:** 17/12/2026 13:26 Sơn nói "build": nhánh này dựng bản test (tag `test` trên repo công khai), không gộp vào `main`, tag `latest` giữ 4.6.6. Run `50063741639` thành công (khoảng 3 phút), tag `test` có `readerPM-arm64-v8a.apk` **80,6 MB** (80.639.126 byte). Đã mở APK kiểm tra: có đủ 8 file .so của ffmpeg, giấy phép ở `assets/licenses/ffmpeg/`, và yt-dlp 2026.12.12 trong tài nguyên raw. Chờ Sơn cài thử.

Bản ffmpeg dựng ra đã soát: `libffmpeg.so` là chương trình PIE arm64, chỉ cần thư viện của chính nó và của Android (`build.sh` của MDM tự kiểm), mọi phân đoạn căn 16 KB. Chưa chạy thử trên máy.

**File:** mới `MultiGet.java`, `HlsGrab.java`, `Mux.java`, `Ytdl.java`, `Ffmpeg.java`, `FfmpegInfo.java`; `.github/workflows/build.yml` (bước ffmpeg); sửa `DownloadService.java` (viết lại phần chạy: nhiều luồng, HLS, ghép, tạm dừng, chờ mạng, nhiều file cùng lúc, thông báo), `WebBrowserActivity.java`, `Transfers.java`, `Prefs.java`, `SettingsDialog.java`, `SettingsActivity.java`, `app/build.gradle`.

### 15a. Đồng bộ icon và menu (17/12/2026, chưa build)

Sơn chỉ ra màn Tải xuống còn icon emoji ô xanh và menu ⋮ màu xám. Đã sửa và rà cả app (commit có `[skip ci]`):
- **Màn Tải về & tiến độ (`Transfers.java`):** icon trạng thái là icon nét mảnh tô theo màu trạng thái (đang tải, xong, lỗi, đã huỷ, tải tạm); nút tiếp tục, tạm dừng, huỷ là icon, có mô tả cho trình đọc màn hình.
- **Nút "Đang tải · n" ở màn Tải xuống:** icon tải về qua `Ui.lead`.
- **Menu ⋮ ở màn Tải xuống:** dùng menu kính `PopMenu` giống thư viện (có icon, mục xoá màu đỏ, "Đang tải (n)" khi có việc chạy).
- **Menu Android còn lại (Telegram, phụ đề…):** `themes.xml` thêm `popupMenuStyle`, `actionOverflowMenuStyle`, `listPopupWindowStyle` (nền `bg_popup.xml` theo bộ màu, bo 16dp, viền mảnh) và màu chữ theo bộ màu. Kiểu cha `Widget.Material3.PopupMenu*` của material 1.12.0, chưa thử dựng ở máy này.
- **Trình phát ExoPlayer:** nút Link, khung hình, hẹn giờ tắt và thẻ "Bản tiếp theo" dùng icon (`ic_link`, `ic_aspect`, `ic_timer`, `ic_play_fill`). **VLC:** nút Link và hẹn giờ dùng `drawableStart` trong `activity_vlc.xml`.
- **Telegram:** ô "▶" của video vẽ bằng hình tam giác trong `RingView`; dòng xem trước chat ghi "Video · / Ảnh · / File ·" thay emoji; trạng thái gửi lỗi là "!".
- **Torrent:** icon hàng là icon nét mảnh.
- **Trình duyệt:** menu nhấn giữ có icon cho "Mở trong thẻ mới" và "Ẩn phần tử này" (`Ui.iconFor` thêm ➕ và 🚫); dòng chặn quảng cáo ở trang đầu có icon khiên; gợi ý "Bấm nút ghim"; thông tin phim ghi "Phát hành / Hãng / Diễn viên / Thể loại" thay emoji.
- Phụ đề tải về máy bỏ tiền tố "⬇" trong tên (đã có dòng "Đã tải về máy").
- `Ui.lead` nhận chữ rỗng để chỉ hiện icon.
Giữ nguyên các dấu ✓ ! ● trong chữ và thông báo nhỏ (là ký tự chữ, không thành ô màu).

**Build thử 15a:** 17/12/2026 14:41 Sơn nói "Build": dựng bản test từ nhánh này, không gộp, `latest` giữ 4.6.6. Run `50078748914` thành công, tag `test` có `readerPM-arm64-v8a.apk` 80,6 MB (80.641.094 byte), đã mở APK thấy code mới.

### 15b. Danh sách video tìm thấy nói rõ từng luồng HLS (17/12/2026, chưa build)

Sơn thấy 3 dòng "HLS · tải từng mảnh rồi gộp" giống hệt nhau. Giờ khi mở danh sách, app đọc trước từng playlist .m3u8 (song song, tối đa khoảng 15 giây, không tải video) bằng `HlsGrab.probe` rồi mới hiện:
- Dòng ghi độ dài và chất lượng, ví dụ "Video 24:10 · 1080p, 720p", dòng phụ "Bấm Tải để chọn chất lượng · bản cao nhất khoảng 900 MB" (ước theo BANDWIDTH × độ dài).
- Playlist con thuộc một master cũng có trong danh sách thì gộp vào dòng master. Cùng một luồng dưới địa chỉ khác (token khác) chỉ hiện một lần (so số mảnh, độ dài, mảnh đầu).
- Dưới 90 giây ghi "Đoạn ngắn … · Có thể là quảng cáo hoặc đoạn xem trước", xếp cuối. Luồng trực tiếp ghi "Trực tiếp". Đọc lỗi ghi "chưa đọc được thông tin", vẫn bấm Tải được.
- Bảng chọn chất lượng khi Tải có thêm dung lượng ước tính của từng bản.
File: `HlsGrab.java` (`variantsOf`, `mediaOf`, `Info`, `probe`), `WebBrowserActivity.java` (`mediaSheet`, `hlsText`, `hlsNet`, `saveHls`).

**Build thử 15b:** 17/12/2026 15:26 Sơn nói "Build": dựng bản test từ nhánh này, không gộp, `latest` giữ 4.6.6. Run `50088355992` thành công, tag `test` có `readerPM-arm64-v8a.apk` 80,6 MB (80.644.742 byte), đã mở APK thấy code mới.

### 15c. Luồng HLS đọc không được thì nói lý do (17/12/2026, chưa build)
Sơn thử bản 15b: dòng đầu hiện độ dài, 2 dòng sau vẫn không có thông tin (đọc thử thất bại).
- `HlsGrab.fetch()`: tự đi theo chuyển hướng (kể cả http↔https, tối đa 6 lần), lỗi ≥400 báo "Máy chủ trả lỗi N", trả về địa chỉ cuối để tính mảnh tương đối cho đúng.
- `HlsGrab.Info` có `why` (lý do) và `at` (lúc đọc). Lý do: không phải danh sách HLS, danh sách chất lượng rỗng, máy chủ trả lời quá chậm, không tìm thấy máy chủ, máy chủ trả lỗi N, đọc quá lâu (>15 s).
- `mediaSheet()`: luồng đọc hỏng được đọc lại khi mở danh sách sau 20 s; dòng hỏng ghi "HLS · chưa đọc được luồng" / "Lý do: … · vẫn bấm Tải được".
- Gộp dòng: so địa chỉ bỏ phần `?…` (token), nên bản chất lượng của danh sách chính đã đọc được không hiện thành dòng riêng; các dòng hỏng trùng địa chỉ (khác token) chỉ hiện một.

**Build thử 15c:** 17/12/2026 15:38 Sơn nói "Build": dựng bản test từ nhánh này, không gộp, `latest` giữ 4.6.6. Run `50091049217` thành công, tag `test` có `readerPM-arm64-v8a.apk` 80,6 MB (80.645.822 byte), đã mở APK thấy code mới.

### 15d. Link PikPak trong Telegram mở vào Thư viện (17/12/2026, chưa build)
Trước đây chữ trong tin Telegram dùng `setAutoLinkMask(WEB_URLS)`: bấm link nào cũng mở bằng app ngoài, nên link PikPak nhảy sang app PikPak; link ẩn của Telegram (chữ gắn link) thì không bấm được.
- File mới `PikLinks.java`: `open(Activity, url)` nhận link `mypikpak.com/s/…` → lưu vào "Link chia sẻ đã lưu" và mở `MainActivity` với `share` (giống trình duyệt; chưa đăng nhập thì báo). `linkify(text, fmt)` gắn link cho địa chỉ trong chữ và link ẩn (`TextEntityTypeTextUrl`); link khác vẫn mở bằng app ngoài như cũ.
- `Tg.Media.fmt` giữ `FormattedText` (chữ + link) của tin và chú thích ảnh/video/file.
- `TgChatActivity`: bỏ autoLink, dùng `PikLinks.linkify` + `LinkMovementMethod` khi tin có link.
- `WebBrowserActivity.openShare` gọi `PikLinks.open` (một chỗ dùng chung).
- App chưa vẽ nút bấm dưới tin (inline keyboard) và khung xem trước link, nên chưa có gì để sửa ở đó.

**Build thử 15d:** 17/12/2026 16:08 Sơn nói "Build": dựng bản test từ nhánh này, không gộp, `latest` giữ 4.6.6. Run `50096779686` thành công, tag `test` có `readerPM-arm64-v8a.apk` 80,6 MB (80.646.934 byte), đã mở APK thấy code mới.

### 15e. File đã tải hiện trong tab Tải xuống, "Mở thư mục tải về" mở trong app (17/12/2026, chưa build)
Sơn: bấm "Mở thư mục tải về" thì máy hiện bảng "Mở bằng" (Trình cài đặt gói, OpenVPN, Trình duyệt, AirDroid) hoặc quay vòng; phim tải xong không hiện ở tab Tải xuống. Lý do: `openFolder` gửi `ACTION_VIEW` với kiểu thư mục, lớp Android của HarmonyOS không có app quản lý file nhận; tab Tải xuống chỉ liệt kê phim "Tải tạm", còn "Tải về"/trình tải trình duyệt lưu ra Download/PikPak nên không hiện. Sơn chọn cách 1 (màn thư mục trong app).
- File mới `DlFolder.java`: đọc thư mục tải về (thư mục chọn trong Cài đặt qua SAF; mặc định Download/PikPak qua MediaStore.Downloads, Android 10+ chỉ thấy file app tự lưu, file từ trước lần cài lại không thấy), mở (video phát bằng ExoPlayer trong app, `fileId` = `local:<uri>` để nhớ chỗ xem; file khác mở bằng app ngoài), gửi, xoá, ảnh nhỏ video (`loadThumbnail`).
- `OfflineActivity`: sau các phim Tải tạm có tiêu đề "Đã tải về máy · <thư mục>" và danh sách file; bấm để mở, giữ để Phát/Mở bằng app khác/Gửi/Xoá (có Hoàn tác). Tóm tắt trên cùng đếm cả hai; trống cả hai thì hiện "Chưa có gì tải về". Một lượt tải về xong là danh sách tự cập nhật. Menu ⋮ "Đến file đã tải về máy".
- `FolderPickActivity.openFolder`: mở tab Tải xuống và cuộn tới phần "Đã tải về máy" (dùng cho Thư viện, Cài đặt).

### 15f. Link thường trong Telegram mở trong trình duyệt của app (17/12/2026, chưa build)
Sơn: link (không phải PikPak) bấm trong tin Telegram nhảy ra trình duyệt ngoài; muốn mở trong tab Duyệt web.
- `PikLinks.openInBrowser(a, url)`: link http/https (hoặc dạng `ten.mien/...` không có `https://`, tự thêm) mở `WebBrowserActivity` thành tab mới, cờ `REORDER_TO_FRONT`, extra `fromLink`. Link PikPak vẫn vào Thư viện; `tg:`, `mailto:`, `tel:` vẫn mở bằng app ngoài.
- `WebBrowserActivity`: tab mở từ link ngoài được nhớ (`linkTab`); bấm Back ở trang đầu của tab đó thì quay lại màn Telegram (tab vẫn được lưu), thay vì hiện trang bắt đầu.

### 15g. Khung chat Telegram có thanh 5 tab, tự ẩn khi đọc tin cũ (17/12/2026, chưa build)
Sơn chọn cách 1 (lần đầu ghi nhầm cách 2 — ẩn tiêu đề và ô nhắn tin — đã làm ở 890ea18 rồi revert ở ae4c3bd).
- `TgChatActivity`: phần dưới (`footer` = thanh trả lời + ô nhắn tin + thanh tab `NavBar.addTo`) nổi ở đáy khung (FrameLayout, BOTTOM); `padUnderFooter()` chừa chỗ cho danh sách tin và lưới. `onResume` gọi `NavBar.attach(this, nav_telegram, true, false)`.
- `navOnScroll`: danh sách tin đảo ngược nên đọc tin cũ (ngón tay vuốt xuống) là dy < 0 → thanh tab trượt xuống ẩn, ô nhắn tin trượt xuống thế chỗ; vuốt ngược một chút hoặc tới tin mới nhất thì hiện lại. Lưới Video/Ảnh/File theo chiều thường. Bàn phím mở thì ẩn thanh tab, đóng thì hiện lại (`keyboardUp` qua `WindowInsetsCompat`).
- `NavBar.attach(a, current, visible, floatOver)`: `floatOver=false` bỏ qua `Glass.floatUnder` cho màn tự đặt thanh.

### 15h. Thư mục trên máy: duyệt bộ nhớ máy, phát video và nhạc trong app (17/12/2026, chưa build)
Sơn chọn cách B: xin quyền "Quản lý tất cả file"; máy không cho bật thì dùng hộp chọn thư mục của máy (SAF) thay thế.
- File mới `LocalFilesActivity.java` (mở từ tab Tải xuống: chip "Thư mục trên máy ›" và menu ⋮). Có quyền (`Environment.isExternalStorageManager()`, Android 10 trở xuống: `READ_EXTERNAL_STORAGE`) thì mở cả bộ nhớ từ thư mục mở lần trước, đi lên/xuống bằng Back. Chưa có quyền thì màn đầu có: "Cho phép xem mọi file trên máy" (mở trang cài đặt quyền; máy không có trang đó thì tự mở hộp chọn thư mục), "Thêm thư mục…" (SAF, nhớ quyền đọc lâu dài trong `local_files`/`trees`), và các thư mục đã chọn (giữ để bỏ).
- Danh sách: thư mục trước, tên xếp theo số tự nhiên (Tập 2 trước Tập 10), bỏ file ẩn. Bấm video hoặc nhạc → `PlayerActivity` (ExoPlayer, nhớ chỗ xem theo `local:<uri>`), file khác → app ngoài. Giữ: Phát / Mở bằng app khác / Gửi (không có xoá).
- `DlFolder.F`: thêm `dir`, `docId`, `audio()`, `playable()`; `open` phát cả nhạc; ảnh nhỏ cho `file://` dùng `ThumbnailUtils`.
- Manifest: `READ_EXTERNAL_STORAGE` (maxSdk 32), `MANAGE_EXTERNAL_STORAGE`, activity mới; `shared_files.xml` thêm `external-path` để gửi file sang app khác.

### 15i. Trình phát xoay theo hình video, có nút xoay (17/12/2026, chưa build)
Sơn chọn cách 2.
- Bỏ `screenOrientation="sensorLandscape"` của `PlayerActivity` và `VlcPlayerActivity`.
- File mới `PlayerRotate.java`: lúc mở giữ nguyên chiều máy đang cầm (`LOCKED`); biết kích thước hình (đã tính xoay lưu trong file) thì video dọc → `SENSOR_PORTRAIT`, video ngang → `SENSOR_LANDSCAPE`. Nút xoay đổi tay cho video đang xem. Nhạc không có hình nên giữ chiều đang cầm.
- ExoPlayer: `onVideoSizeChanged` (tính `unappliedRotationDegrees`, `pixelWidthHeightRatio`); nút xoay ở hàng công cụ trên trái. VLC: `Event.Vout`/`Playing` → `checkShape` (tính `VideoTrack.orientation`); nút `btnRotate` trong `activity_vlc.xml`. Icon mới `ic_rotate.xml`.

**Build thử 15e–15i:** 17/12/2026 18:00 Sơn nói "Build": dựng bản test từ nhánh này (tab Tải xuống có file đã tải, link Telegram mở trong app, thanh tab trong chat Telegram, Thư mục trên máy, xoay trình phát), không gộp, `latest` giữ 4.6.6.
Kết quả: run 50120737562 thành công, tag `test` có `readerPM-arm64-v8a.apk` 80,674,342 B (18:03). Đã mở APK kiểm tra: có LocalFilesActivity, PlayerRotate, chuỗi "Thư mục trên máy", "Đã tải về máy", fromLink; chữ ký cùng cert c7506ac4…a676.
**Sửa lỗi sau build 18:00:** mở "Thư mục trên máy" bị văng (theme mặc định đã có action bar nên setSupportActionBar lỗi). Đã đặt theme `Theme.PikPakReader.NoBar` cho LocalFilesActivity; rà các activity dùng setSupportActionBar khác, đều đã có NoBar. 18:13 Sơn nói "Build": run 50123393928 thành công, tag `test` có APK arm64 80,674,338 B (18:16). Đã kiểm tra trong APK: LocalFilesActivity có theme NoBar giống OfflineActivity, cùng chứng chỉ.
**Hiện file ẩn (19:15, Sơn chọn cách 1):** Thư mục trên máy có nút ⋮ với công tắc "Hiện file ẩn" (tên bắt đầu bằng dấu chấm), nhớ trong SharedPreferences "local_files" khoá "hidden", mặc định tắt; áp dụng cho cả thư mục máy và thư mục chọn bằng hộp chọn. 19:17 Sơn nói "Build": run 50136349573 thành công, APK arm64 80,674,894 B (19:20), đã kiểm tra có chuỗi "Hiện file ẩn", theme NoBar, cùng chứng chỉ.
**Bài tiếp trong cùng thư mục (19:35):** phát file từ "Thư mục trên máy" hoặc "Đã tải về máy" thì DlFolder.open gửi kèm danh sách file video/nhạc của thư mục theo thứ tự đang hiện (extras queueUrls/queueNames/queueIndex, tối đa 200 file mỗi bên). PlayerActivity bọc ExoPlayer bằng QueuePlayer (ForwardingPlayer) để nút next/prev chạy (prev: quá 3 giây thì về đầu file), hết file tự phát file kế. File trên máy chỉ mở bằng ExoPlayer nên VLC không đổi. Chưa build.
**Bộ nhớ đệm chọn mục để xoá (19:37):** hộp Cài đặt → Bộ nhớ đệm giờ là danh sách ô tick (CheckMark.Row), không tick sẵn mục nào, nút "Xoá mục đã chọn" hỏi lại kèm danh sách và cảnh báo (metadata, phụ đề, đăng xuất web). Bỏ nút "Xoá tất cả bộ nhớ đệm". Chưa build.
Nguyên nhân khả dĩ metadata tự mất (chưa sửa, chờ Sơn chọn): (1) meta/ và img/ nằm trong Android/data/…/cache, trình dọn dẹp của máy hoặc "Xoá bộ nhớ đệm" của hệ thống xoá được; (2) "Làm mới metadata" mà web không tìm thấy thì MetaFetcher.get(force) ghi đè thông tin cũ bằng notFound.
**Giữ metadata (19:39, Sơn chọn sửa cả hai):** meta/ (metadata, _index.json, _tags_vi.json) chuyển sang Android/data/…/files/meta qua `AppDirs.metaDir`; lần mở app đầu tiên `AppDirs.moveMeta` chuyển file cũ sang (cờ "meta_kept" trong prefs "settings"). `MetaFetcher.get(force)` không tìm thấy thì giữ và trả lại thông tin cũ, không ghi notFound. 19:45 Sơn nói "Build": run 50141845962 lỗi biên dịch (hàm hasNext() trong QueuePlayer trùng tên hàm của Player), đổi tên thành qHasNext/qHasPrev rồi build lại: run 50142160604 thành công, APK arm64 80,677,506 B (19:49), đã kiểm tra có mã mới, cùng chứng chỉ.
- 17/12 21:5x Nghiên cứu Phụ đề AI của PikPak (chưa code): đọc PikPak 2.7.1 trên nhánh tạm `pikpak-probe` (Sơn xoá sau). PikPak gọi `GET https://api-drive.mypikpak.com/subsrelay/v1/node?gcid=…&accept_protocol=default_v1.0` (OAuth Bearer) → trả `url` websocket, danh sách ngôn ngữ, `quota` (usage/limit giây, next_reset_time). Rồi mở websocket (Authorization: Bearer), gửi JSON `type:start` (gcid, media_id, file_id, audio_format pcm_s16le, sample_rate, num_channels, target_language), đẩy tiếng PCM đang phát theo thời gian thực, nhận `tokens` (text, translation, start_ms/end_ms, is_final). Nhà cung cấp nhận giọng là Soniox. Chỉ Premium (lỗi vip_required, quota_exceeded).
- 17/12 23:xx Code thử Phụ đề AI cho ExoPlayer (Sơn nói Build 17/12 22:57): `AiSubtitle.java` (websocket OkHttp, khung nhị phân = 2 byte độ dài header big-endian + JSON {position_ms} + PCM16 mono 16 kHz little-endian, gói 200 ms; pause/resume/seek/keepalive 5 s/stop; tự nối lại 5 lần; ghép token thành dòng theo start_ms/end_ms, nếu mốc thời gian lệch >60 s thì hiện kiểu trực tiếp). PlayerActivity: nút "AI" trên thanh công cụ (chỉ hiện với file PikPak) → Tắt / Tự nhận ngôn ngữ / Dịch tiếng Việt / Dịch tiếng Anh; lấy tiếng qua `TeeAudioProcessor` trong `DefaultRenderersFactory.buildAudioSink`; chữ hiện ở giữa dưới. PikPakApi: `PFile.hash` (gcid), `aiSubtitleNode(gcid)`, `accessToken()`. Chưa thử: PikPak có nhận client web YUMx5nI8ZU8Ap8pm cho API này không; API media3 1.4.1 chưa biên dịch được ở máy (chỉ CI). Tốn ~115 MB/giờ mạng khi bật. VLC chưa có.
- 17/12 23:3x Phụ đề AI cho VLC (Sơn chọn "VLC tự chép tiếng", Sơn nói Build 17/12 23:18; 23:29 Sơn báo chạy ổn cả ExoPlayer và VLC): `VlcAiPipe.java` tạo named pipe (Os.mkfifo, tên ai-audio-<nanoTime>.pcm trong cache) và cho VLC media option `:sout=#duplicate{dst=display,dst="transcode{acodec=s16l,channels=1,samplerate=16000}:std{access=file,mux=dummy,dst=<pipe>}",select="audio"}` (libvlc-all 3.7.6 arm64 có đủ duplicate/display/transcode/std/file/mux dummy/araw/soxr, đã kiểm trong libvlc.so). Pipe không có mốc thời gian: đếm từ `:start-time` (mở lại phim đúng chỗ khi bật AI) và từ chỗ tua (`jumpTo` → pipe.seeked bỏ 300 ms dữ liệu cũ). Luồng đọc không bao giờ chặn VLC; luồng gửi chỉ gửi trước hình tối đa 4 s. VlcPlayerActivity: nút "AI" trên thanh trên (chỉ file PikPak), menu giống ExoPlayer + "Xem tiếp bằng ExoPlayer". Dự phòng: nếu VLC lỗi khi có sout hoặc 12 s phát mà pipe không có byte nào → mở lại không sout và hỏi chuyển ExoPlayer (Intent extra "ai" giữ lựa chọn, PlayerActivity đọc extra này).

### 15j. Phụ đề AI trên máy, không cần PikPak (17–18/12/2026; Sơn nói "Build" lúc 01:22 ngày 18/12, dựng lên tag test)
Sơn chọn cách 3: máy tự nhận giọng (SenseVoice qua sherpa-onnx), dịch bằng Gemini với khoá AI Studio của Sơn (gói miễn phí Gemini Flash-Lite: 15 lần/phút, 250K token/phút, 500 lần/ngày). Giữ nguyên Phụ đề AI của PikPak.
- Thư viện: sherpa-onnx 2.0.3 (Apache-2.0) không có trên Maven Central. CI (bước "sherpa-onnx") tải `sherpa-onnx-2.0.3.aar` từ release GitHub của k2-fsa, kiểm sha256 `4c766e2e…2ec50`, lấy `classes.jar` → `app/libs/sherpa-onnx.jar` (gitignore) và 2 file arm64 `libsherpa-onnx-jni.so` + `libonnxruntime.so` → jniLibs. APK thêm khoảng 10 MB. build.gradle: `fileTree(libs, *.jar)` + `kotlin-stdlib` (lớp của sherpa viết bằng Kotlin).
- Mô hình (tải riêng khi Sơn bật, nút xoá trong Cài đặt): release `asr-models` trên PrimoGin/readerPM-Public-APK, 3 file `silero_vad.onnx`, `sensevoice-tokens.txt`, `sensevoice-int8-2024-07-17.onnx.gz` (~160 MB tải, ~240 MB trên máy). CI (bước "Mô hình nhận giọng…", chỉ chạy khi build, cần PUBLIC_REPO_TOKEN) tự tạo release (không phải latest) và tải lên phần còn thiếu, lấy từ k2-fsa và kiểm sha. Dùng bản SenseVoice int8 **2024-07-17**; bản 2025-09-09 int8 thử trên máy chủ nhận sai hết (gán <|yue|>, chữ rác) nên bỏ.
- `AsrModel.java`: tải 3 file vào Android/data/…/files/asr (OkHttp, nối tiếp bằng Range, 5 lần thử), giải nén gz, kiểm cỡ + sha256; `ready/summary/download/cancel/delete/listen`.
- `Gemini.java`: khoá lưu mã hoá (prefs "gemini", Secret); `pickModel` hỏi ListModels lấy Flash-Lite mới nhất (bỏ preview nếu có bản thường); `translate` gửi JSON schema mảng {i,t}, kèm 5 câu trước làm ngữ cảnh, cách nhau ≥4,2 s, đếm lượt theo ngày giờ Mỹ (Google reset theo giờ Thái Bình Dương); lỗi 429/403/400 → `Refused` (hết lượt ngày / khoá sai / chờ).
- `SubEngine.java`: giao diện chung cho `AiSubtitle` (PikPak) và `AutoSub` (trên máy); `VlcAiPipe` nhận SubEngine.
- `AudioAhead.java`: đọc lại tiếng phim bằng MediaExtractor + MediaCodec, đổi về 16 kHz mono, gói 200 ms; chỉ cho file trên máy (file:, content:, đường dẫn) và máy chủ nội bộ 127.0.0.1 (không tốn thêm mạng). Có thể nhảy tới chỗ khác.
- `AutoSub.java`: Silero VAD (ngưỡng 0,5, lặng 0,3 s, câu ≤8 s) cắt câu → SenseVoice (tự nhận ngôn ngữ, ITN) viết ra chữ; câu dài cắt theo dấu câu. Hai cách lấy tiếng: **đọc trước** (AudioAhead, file trên máy không giới hạn, máy chủ nội bộ đi trước tối đa 10 phút; dịch mỗi lần 50 câu; nghe hết cả phim → tự quay lại phần chưa nghe → lưu `.srt` vào danh sách phụ đề của phim (`LocalSubs.save`) hoặc cạnh file video, tên `<phim>.ai.vi.srt`) và **nghe khi phát** (tap ExoPlayer / pipe VLC, cho PikPak và web, câu hiện sau lời nói ~1–2 s; dịch ngay từng đoạn vài giây). Câu đã nghe/dịch giữ theo phim trong files/autosub/<sha1>.json, xem lại không tốn gì. Đọc trước lỗi → tự chuyển nghe khi phát (VLC mở lại có pipe).
- Trình phát: nút AI hiện cho mọi nguồn; menu: Tắt, mục PikPak (chỉ file PikPak), mục "Trên máy · không cần PikPak" (tiếng gốc / dịch Việt / dịch Anh), "Cài đặt phụ đề trên máy". Chưa có mô hình hoặc chưa có khoá → hộp thoại mở Cài đặt. Đích lưu dạng `local:orig|vi|en`, sang ExoPlayer vẫn giữ.
- Cài đặt → Xem phim → "Phụ đề AI trên máy" (trang `autosub`): tải/dừng/xoá mô hình (tiến độ trực tiếp), khoá Gemini (lưu, thử), lượt gọi hôm nay.
- Giới hạn thật của gói miễn phí: phim đọc trước tốn rất ít lượt (~30–40 lần cho phim 2 giờ). Nghe khi phát (PikPak, web) gọi Gemini mỗi đoạn vài giây có thoại, 500 lượt ≈ 30–40 phút thoại liên tục mỗi ngày; hết lượt thì hiện tiếng gốc.
- Kiểm tra: javac với android-all + okhttp thật + stub media3: các file mới không lỗi; file sửa chỉ còn lỗi thiếu thư viện như trước. Chưa chạy trên máy; API sherpa khớp classes.jar 2.0.3. Mô hình 2024-07-17 thử bằng sherpa-onnx Python: Nhật, Anh, Trung, Hàn đúng, nhanh ~22 lần thời gian thật trên 2 luồng x86.
- **Tự đổi mô hình Gemini (18/12/2026 00:2x, Sơn chọn, chưa build):** `Gemini.PLAN` theo hạn mức gói miễn phí trên khoá của Sơn: 3.5 Flash Lite (15/phút, 500/ngày) → 3.1 Flash Lite (15/500) → 3.8 Flash (5/20) → 3.6 Flash (5/20) → 3 Flash (5/20) → 4 Hydrogen (5/20) → 2.5 Flash Lite (10/20), tổng 1.100 lượt/ngày. Các mô hình 0/0 trên khoá của Sơn (3.1 Pro, 2 Flash, 2 Flash Lite, 4 Neon, 4 Carbon) cố ý không có trong danh sách. `pickModel` đọc ListModels bằng khoá của anh (có phân trang), so tên lõi (`core()`: "gemini-3.1-flash-lite-preview-09-2025" → "3 1 flash lite", cả `name` lẫn `displayName`), ưu tiên bản không preview; lưu chuỗi trong prefs "gemini" khoá "chain". Đếm lượt theo từng mô hình theo ngày giờ Thái Bình Dương; giãn cách theo hạn mức phút của mô hình đang dùng (60 s / số lượt + 0,3 s). Hết lượt (đếm đủ, hoặc Google trả 429 theo ngày hay "limit: 0") → đánh dấu mô hình đó hết hôm nay, gọi ngay mô hình kế. Mô hình biến mất (404) → hỏi lại danh sách một lần. Cài đặt: "Thử khoá" hiện thứ tự, dòng lượt gọi hiện từng mô hình. Đổi khoá thì xoá chuỗi cũ.
- **Phim PikPak cũng đọc trước (18/12/2026 01:1x, Sơn chọn "cách 1", chưa build):** `PikPakApi.parseFile` ghi thêm `smallLink`/`smallHeight` = bản chuyển mã nhỏ nhất trong `medias` (có chiều cao, không phải .m3u8); vòng lặp không `break` sớm nữa nhưng `mediaLink` vẫn là bản origin/default đầu tiên. `AutoSubUi.pikpakSound(ctx, fileId, share)` trả `AudioAhead.Link`: lấy `getFile` (hoặc `shareFile`), dùng `smallLink`, không có thì link gốc; `get(true)` hỏi PikPak link mới. `AudioAhead` nhận `Link`; với link web, đọc lỗi hoặc dừng sớm (còn hơn 15 s mới hết phim) thì mở lại từ chỗ dừng với link mới, tối đa 4 lần liền không có tiếng mới rồi mới chuyển sang nghe khi phát. `AutoSub` có constructor thêm tham số `link`; có link thì đọc trước, đi trước hình tối đa 10 phút như máy chủ nội bộ. ExoPlayer và VLC truyền link khi `fileId` là mã PikPak; VLC không mở ống chép tiếng cho phim PikPak nữa trừ khi đọc trước hỏng (`aiLive`). Tốn thêm dữ liệu cỡ bản nhỏ mỗi phim; Sơn nói không bật phụ đề khi xem bằng 4G. Phim trên web (m3u8) vẫn nghe khi phát.
- **Sửa lỗi phim trên máy không ra phụ đề (18/12/2026 03:30, Sơn nói Build):** trong `AutoSub.startReader`, điều kiện chờ `pos > posMs + lead` với `lead = Long.MAX_VALUE` (file trên máy) bị tràn số khi `posMs > 0`, làm phần đọc trước ngủ mãi. Nay là `lead != Long.MAX_VALUE && pos - posMs > lead`.

### 15k. Nghe tiếng Việt, dịch trên máy, gom mục Phụ đề (18/12/2026; Sơn chọn "Cả hai" lúc 11:04, cho dựng bản thử lúc 11:08)
Sơn chọn: (a) mô hình nghe tiếng Việt Zipformer, (b) bộ dịch chạy trên máy Hy-MT3 1.8B, Gemini vẫn giữ làm lựa chọn; mô hình kéo về GitHub của Sơn (readerPM-Public-APK), app chỉ tải từ đó, kèm giấy phép; hiện thư mục mô hình; gom mọi thứ phụ đề vào một mục "Phụ đề" trong Cài đặt.
- **Gói mô hình chung `ModelPack.java`** (thay `AsrModel.java`): 3 gói `SENSEVOICE`, `VIET`, `HYMT`, mỗi gói tải/dừng/xoá riêng, tiến độ trực tiếp, nối tiếp bằng Range, kiểm sha256, kiểm chỗ trống trước khi tải. Thư mục: `Android/data/com.sonhoang.pikpakreader/files/models/<sensevoice|vi|mt>`. Lần đầu mở, file cũ ở `files/asr` tự chuyển sang `models/sensevoice` (không phải tải lại). File không biết trước cỡ (Hy-MT3) có file ghi chú `<tên>.ok` ghi độ dài đã kiểm sha.
- **(a) Zipformer tiếng Việt** (`sherpa-onnx-zipformer-vi-int8-2025-04-20`, gốc huggingface.co/zzasdf/viet_iter3_pseudo_label, ~70.000 giờ, Apache-2.0): release `asr-models`, file `vi-zipformer-encoder.int8.onnx` (70,9 MB), `vi-zipformer-decoder.onnx`, `vi-zipformer-joiner.int8.onnx`, `vi-zipformer-tokens.txt`, kèm `vi-zipformer-LICENSE.txt` (Apache-2.0) và `vi-zipformer-README.md`; gói có thêm `silero_vad.onnx` riêng (643 KB) để xoá độc lập. Tổng ~78 MB. `AutoSub` đích mới `local:viet` dùng `OfflineTransducerModelConfig`; mô hình viết HOA không dấu câu nên `vietCase()` đổi về chữ thường, viết hoa chữ đầu (thử bằng sherpa-onnx Python trên 3 file mẫu: đúng). Câu đã nghe lưu riêng (khoá cache `vi-zipformer:` + phim) để không lẫn với SenseVoice; .srt tên `<phim>.ai.vi.srt`. Menu AI trong trình phát: mục đầu "Phim tiếng Việt".
- **(b) Hy-MT3 1.8B** (Tencent, ra 24/11/2026, Apache-2.0): release `mt-models`, `Hy-MT3-1.8B-Q4_K_M.gguf` (~1,35 GB, sha256 `bae6e591…a942`) + `Hy-MT3-LICENSE.txt`, CI lấy từ huggingface.co/tencent/Hy-MT3-1.8B-GGUF và kiểm sha. Chạy bằng llama.cpp: `ci/llama-jni/` (CMakeLists + `llama_jni.cpp`) dựng `libreaderpm_llama.so` (llama.cpp tag **b12939**, commit 0df4073, gói tĩnh, `GGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16` — máy cũ hơn ARMv8.2 sẽ không chạy được bộ dịch). CI bước "Dựng libreaderpm_llama.so" có cache theo tag + hash thư mục; lỗi thì APK vẫn ra, bộ dịch báo "bản này chưa có bộ chạy". API llama.cpp bản này dùng `llama_batch_ext_*` + `llama_process` (không còn `llama_decode`). Đã biên dịch thử trên x86 được.
- `LocalMt.java`: mở mô hình một lần (n_ctx 3072, 2–4 luồng), lời nhắc theo khuôn chat của Hy-MT (`<｜hy_begin▁of▁sentence｜><｜hy_User｜>…<｜hy_Assistant｜>`, mẫu "Translate the following text into Vietnamese…"), lấy mẫu theo Tencent (temp 0,7, top_k 20, top_p 0,6, phạt lặp 1,05). Mỗi lần 8 câu, mỗi câu một dòng; số dòng trả về khác thì dịch từng câu. Lỗi không chạy được (thiếu thư viện, không mở được mô hình) → `LocalMt.Fatal` → phụ đề hiện tiếng gốc. Rảnh 2 phút thì trả bộ nhớ. Chưa gửi câu trước làm ngữ cảnh.
- Chọn bộ dịch: prefs "settings" khoá `mt_engine` = `gemini` (mặc định) / `local`. `AutoSub` dùng Gemini (50 câu/lần) hoặc Hy-MT3 (8 câu/lần); dòng trạng thái hiện "Dịch trên máy bằng Hy-MT3 · khoảng x giây mỗi câu".
- **Cài đặt → Xem phim → "Phụ đề"** (trang `subs`) mở 4 trang con: "Phụ đề AI của PikPak" (`sub_pikpak`, cách bật, hạn mức, dữ liệu), "Phụ đề AI trên máy" (`sub_local`, tải/xoá Zipformer tiếng Việt và SenseVoice; trang cũ `autosub` trỏ về đây), "Dịch phụ đề" (`sub_translate`, chọn Gemini / Trên máy, tải/xoá Hy-MT3, khoá Gemini, thử khoá, lượt gọi), "Thư mục mô hình" (`sub_models`, đường dẫn, tổng dung lượng, nút mở thư mục trong app, từng mô hình: mở/tải/dừng/xoá).
- `LocalFilesActivity` nhận extra `dir` (+ `title`): mở đúng thư mục đó, không lên quá nó, không ghi "last".
- Kiểm tra: javac như 15j — số lỗi từng file y như trước (chỉ lỗi thiếu thư viện). Chưa chạy trên máy, chưa thử Hy-MT3 thật (sandbox không vào được huggingface.co).
- Ngày 18/12 lúc 15:03 Sơn chốt giữ thư mục mô hình trong thư mục riêng của app (không chuyển sang Download/readerPM). Mặc định khác em tự chọn khi Sơn ngủ: Hy-MT3 bản Q4_K_M; 8 câu mỗi lần; bộ dịch mặc định vẫn Gemini; Zipformer chỉ ra phụ đề tiếng Việt (không dịch).

### 15l. Sửa Hy-MT3 dịch lẫn Anh/Việt/Trung (18/12/2026, dựng cùng 15m lúc 16:36)
Sơn báo: chọn dịch trên máy, "Dịch sang tiếng Việt" mà phụ đề lúc tiếng Anh, lúc Việt, lúc Trung. Nguyên nhân: gửi 8 câu nối "\n" với lời nhắc mặc định thì mô hình có lúc chép nguyên vài câu (số dòng vẫn khớp nên app nhận); câu gốc tiếng Trung mà hỏi bằng tiếng Anh; câu dịch hỏng được lưu theo phim; câu chưa kịp dịch hiện tiếng gốc. Sơn chọn (15:25) giữ hiện tiếng gốc cho câu chưa kịp dịch.
- `LocalMt.translate(…, spoken, target, stop)`: hỏi theo bảng mẫu trong README Hy-MT3 (github.com/Tencent-Hunyuan/Hy-MT3): câu tiếng Trung (SenseVoice báo zh/yue, hoặc có chữ Hán không có kana) hỏi bằng tiếng Trung với tên 越南语/英语, còn lại hỏi bằng tiếng Anh; gửi nhiều câu dùng mẫu "Delimiters", ngăn cách bằng `|||`, tách theo `|||`.
- Kiểm từng câu (`LocalMt.bad`): rỗng, còn chữ Hán/kana/Hangul, hoặc chép y câu gốc (≥ 3 từ) → dịch lại riêng câu đó với temp 0 (chọn chữ chắc nhất, vẫn phạt lặp 1,05). Vẫn hỏng thì để rỗng: phụ đề hiện tiếng gốc và không dịch lại.
- `llama_jni.cpp`: nhánh temp ≤ 0 thêm phạt lặp trước greedy (đổi file này nên CI dựng lại libreaderpm_llama.so).
- `AutoSub` khi đọc file lưu: bỏ câu dịch vi/en không rỗng mà hỏng (để dịch lại); câu rỗng giữ nguyên.
- Nhãn menu "Máy nghe, Gemini dịch" trong ảnh Sơn là lúc còn chọn Gemini; code đã đổi nhãn theo bộ dịch đang chọn.
- javac: số lỗi từng file y như trước. Chưa chạy thật.
- Sơn (15:51) bảo để yên các mô hình đã đưa lên GitHub của anh, không tra giấy phép thêm, không xoá gì; chỉ cần ghi nguồn trong mục Giới thiệu. `AboutSheet`: khối mới "Mô hình AI" mở trang "Nguồn các mô hình AI" (SenseVoice, VietASR Zipformer của ĐH Giao thông Thượng Hải + Tencent AI Lab, bài arXiv 2505.21527, đăng ở Hugging Face zzasdf/viet_iter3_pseudo_label; Hy-MT3 của Tencent; Silero VAD); thêm sherpa-onnx và llama.cpp vào danh sách giấy phép. Sơn sẽ thử tiếp rồi sửa gộp một lần, chưa build.

### 15m. Năm cải tiến phụ đề (18/12/2026; Sơn chọn "Làm cả 5" lúc 15:55, nói "Build" lúc 16:36: dựng 15l + 15m + ghi nguồn lên tag test)
1. **Xưng hô nhất quán (Hy-MT3):** `LocalMt.translate` gửi kèm tối đa 3 câu trước (gốc → bản dịch đã hiện) theo mẫu "Structured Data 2 / thông tin nền" trong README Hy-MT3 (`[Background Information]… [Source Text]`, tiếng Trung `【背景信息】…【待翻译文本】`), ghép thêm luật giữ dấu `|||` khi gửi nhiều câu. Một câu đơn có câu trước thì cũng hỏi kèm nền (temp 0). Câu hỏng vẫn dịch lại riêng, không kèm nền.
2. **Tự chuyển sang Gemini khi Hy-MT3 chậm:** `AutoSub.checkLag` (mỗi giây trên luồng chính): có câu chưa dịch mà hình đã qua (kết thúc trong 1–20 s trước chỗ đang xem, đã chờ dịch > 8 s) liên tục 30 s, và có khoá Gemini còn lượt hôm nay → phần còn lại dịch bằng Gemini (50 câu/lần), báo một lần "Hy-MT3 dịch chậm hơn phim…". Chỉ trong lần xem đó; lựa chọn bộ dịch trong Cài đặt không đổi. Không có khoá thì cứ chạy Hy-MT3. Lưu ý: nếu mất mạng thì Gemini cũng không dịch được.
3. **Hy-MT3 dịch trước tối đa 10 phút:** `pick()` bỏ qua câu bắt đầu sau chỗ đang xem quá 10 phút (Gemini không giới hạn). Nghe tiếng phim vẫn như cũ.
4. **Chọn bộ dịch ngay trong menu AI:** `AutoSubUi.addItems(m, current, set, restart)` thêm mục "Bộ dịch": Gemini / Hy-MT3 trên máy. Chọn Hy-MT3 khi chưa tải → hỏi tải; chọn Gemini khi chưa có khoá → hộp thoại mở Cài đặt. Đổi bộ dịch khi đang dịch → phụ đề khởi động lại với bộ dịch mới (`restartAi()` trong ExoPlayer và VLC).
5. **Dịch phụ đề có sẵn:** đích mới `local:subvi` / `local:suben` ("Dịch phụ đề có sẵn sang tiếng Việt/Anh"). `SubFile.java` tìm: phụ đề mở cùng phim (`subUrls`), phụ đề đã lưu cho phim (`LocalSubs`), file .srt/.vtt/.ass/.ssa cạnh file phim trên máy (tên bắt đầu bằng tên phim), và phụ đề dạng chữ trong file phim trên máy (ffmpeg `-i` liệt kê; lấy ra bằng `-map 0:s:N -c:s srt`, giữ trong cache/subx). Phụ đề hình (PGS, DVD) bỏ qua. Phim trên mạng không lấy phụ đề bên trong (phải tải cả phim). Nhiều phụ đề → hộp chọn; lựa chọn nhớ theo phim trong lúc app chạy; menu có "Chọn phụ đề khác để dịch". Đọc SRT, WebVTT, ASS (bỏ thẻ, bỏ dòng ASS trùng), mã UTF-8/UTF-16 (có BOM)/GB18030. `AutoSub` chế độ `cues`: không nghe, không đọc tiếng; câu nạp sẵn, dịch theo lô (Gemini 50, Hy-MT3 8 trong cửa sổ 10 phút), lưu riêng (`subs:` + phim + `#` + mã phụ đề), dịch xong cả phim lưu `<phim>.dich.vi.srt`. Phụ đề gốc của trình phát vẫn hiện nếu đang bật (báo khi bắt đầu). `Ffmpeg.probe()` mới.
- ffmpeg của app (MDM) có sẵn demuxer matroska/mov, decoder subrip/ass/ssa/movtext/webvtt, muxer srt (xem `tools/ffmpeg/components.txt` nhánh ffmpeg-build).
- Kiểm tra: javac như 15j, số lỗi từng file y như trước (chỉ thiếu thư viện); các file mới/sửa (`SubFile`, `AutoSub`, `AutoSubUi`, `LocalMt`) không lỗi. Thử riêng bộ đọc SRT/VTT/ASS/GB18030 và mẫu dòng "Stream #…: Subtitle" trên Java máy tính: đúng. Chưa chạy trên máy.
- **Đã dựng (18/12/2026 16:43):** commit 28470c4, run 50267924472 thành công. Tag test: `readerPM-arm64-v8a.apk` 93.080.812 byte, chứng chỉ SHA-256 c7506ac4…a676 (trùng bản latest). APK có `libreaderpm_llama.so` dựng lại (có phạt lặp ở nhánh greedy) và code mới (`local:subvi`). Không gộp vào main; latest vẫn 4.6.6.

### 15n. SenseVoice nghe chuẩn hơn, bớt sót câu (18/12/2026; Sơn thử bản 15m: dịch đã bắt kịp nhưng nghe chưa chuẩn/thiếu câu; 19:12 chọn "Sửa 3 chỗ trước"; 19:31 nói "Build bản sửa trước": dựng lên tag test, chưa thêm mô hình mới)
1. **Lấy kênh thoại cho âm thanh 5.1:** trước đây trộn đều mọi kênh nên nhạc/tiếng động át giọng. `AudioAhead.centre()` tìm kênh giữa (theo channel mask nếu có, không thì thứ tự Android: trái, phải, giữa…; 3, 5–8 kênh), `AudioAhead.mono()` = 0,7·giữa + 0,15·(trái+phải), bỏ LFE và kênh vòm; 2 kênh vẫn lấy trung bình. Dùng ở cả đọc trước (`AudioAhead.take`) và nghe khi phát của ExoPlayer (`AutoSub.sink`). `AudioAhead` đặt `KEY_MAX_OUTPUT_CHANNEL_COUNT=8` (Android 12+) để bộ giải mã không tự trộn 5.1 xuống 2 kênh. VLC nghe khi phát vẫn để VLC tự trộn xuống mono (`channels=1`, có tính kênh giữa).
2. **Cắt câu hợp với phim (Silero VAD):** ngưỡng 0,5 → 0,4; khoảng lặng tách câu 0,3 → 0,5 giây; câu ngắn nhất 0,25 → 0,2 giây (đoạn dưới 0,2 giây mới bỏ); câu dài nhất 8 → 15 giây. Mỗi câu gửi cho mô hình kèm thêm 0,2 giây tiếng trước và sau (vòng đệm 40 giây `ring`, `padded()`), giờ hiện câu vẫn theo VAD.
3. **Khóa ngôn ngữ SenseVoice theo phim:** đầu phim vẫn `auto`; mỗi câu dài từ 1 giây là một phiếu (zh/en/ja/ko/yue). Đủ 12 phiếu và một thứ tiếng chiếm từ 3/4 → tạo lại SenseVoice với ngôn ngữ đó (`makeRec`), lưu `heard_lang` trong file cache của phim (mở lại phim dùng luôn). Lẫn lộn tới 40 phiếu → thôi, giữ `auto`. Dòng trạng thái hiện "Nghe tiếng Anh · …". Mô hình tiếng Việt (Zipformer) không đổi.
4. **Phim có 2 bản tiếng:** đọc trước nghe đúng bản đang phát: `AutoSub.preferAudio(lang, index)` → `AudioAhead.prefer()`/`pick()`: khớp ngôn ngữ (đổi về ISO 639-2) nếu chỉ một track khớp, không thì theo thứ tự track âm thanh, không thì track đầu. ExoPlayer lấy từ `getCurrentTracks()`, VLC lấy thứ tự track đang phát (`vlcAudioIndex()`). Link PikPak (bản chuyển mã nhỏ) chỉ xét ngôn ngữ. Bộ đọc trước giờ khởi động qua `main.post` để kịp nhận `preferAudio`.
- Kiểm tra: javac như 15j, chỉ thêm lỗi thiếu thư viện (media3 `Tracks`, libvlc `MediaPlayer` không có trong stub); `AutoSub`, `AudioAhead` không lỗi. Chưa chạy trên máy.
- Chưa làm (để sau nếu vẫn kém): lọc nhạc nền (GTCRN của sherpa-onnx, dưới 1 MB), Parakeet v3 cho phim tiếng Anh (gói sherpa-onnx int8 ~490 MB; giấy phép CC-BY-4.0 chưa đọc được trang gốc) và tự đổi mô hình theo tiếng đã khóa. Dolphin small không thêm: Zipformer (VietASR) nghe tiếng Việt tốt hơn trên cùng bộ thử (Common Voice 11,5% vs 16,3%, FLEURS 11,0% vs 13,8%). Không cần Zipformer Nhật/Hàn (SenseVoice đã có).
- **Đã dựng (18/12/2026 19:34):** commit 59f8479, run 50295820979 thành công. Tag test: `readerPM-arm64-v8a.apk` 93.082.008 byte, chứng chỉ SHA-256 c7506ac4…a676 (trùng bản latest), dex có code mới (`heard_lang`). Không gộp vào main; latest vẫn 4.6.6.

### 15o. Parakeet (Ultra) cho phim tiếng Anh và châu Âu (18/12/2026; Sơn 22:12 "Em thêm cho anh parekeet đi", 22:12 "Em kéo model về github của a luôn nhé", 22:39 chọn "Đổi sang Ultra"; 22:45 nói "Build": dựng lên tag test, đưa Parakeet Ultra lên asr-models)
- **Giấy phép (đã đọc trang gốc):** trang mô hình của NVIDIA (build.nvidia.com/nvidia/parakeet-tdt-0_6b, chính là v3, 25 thứ tiếng) ghi "NVIDIA open model licence agreement" và "Abide by CC-BY-4.0 License"; README trong gói sherpa-onnx ghi `license: cc-by-4.0`, trọng số của NVIDIA, bản ONNX do sherpa-onnx (Apache-2.0) chuyển. Cả hai giấy phép đều cho chia sẻ lại, kể cả thương mại, miễn ghi nguồn và kèm giấy phép (NVIDIA Open Model: kèm thỏa thuận và dòng "Licensed by NVIDIA Corporation under the NVIDIA Open Model License"). Không gỡ hay giảm "guardrail" nào (bản int8 của sherpa-onnx, app không sửa).
- **Kho tải của Sơn:** CI (bước "Mô hình nhận giọng lên release asr-models") tải `sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2` (488.251.891 byte, sha256 a2bc5086…e3d1) từ k2-fsa, kiểm sha256 từng file, đưa lên release `asr-models` của readerPM-Public-APK: `parakeet-v3-encoder.int8.onnx.gz` (gzip của encoder 653.312.901 byte → 465.836.960 byte), `parakeet-v3-decoder.int8.onnx`, `parakeet-v3-joiner.int8.onnx`, `parakeet-v3-tokens.txt`, `parakeet-v3-README.md`, `parakeet-v3-LICENSE.txt` (ghi nguồn NVIDIA, CC BY 4.0, dòng NVIDIA Open Model License, nói rõ bản chuyển của sherpa-onnx không sửa, chỉ nén gzip; kèm văn bản CC BY 4.0 lấy từ creativecommons.org khi chạy CI). Chỉ tải lên phần còn thiếu. Đã chạy thử đoạn lệnh trong sandbox (gh giả): đủ 6 file.
- **App:** `ModelPack.PARAKEET` (id `parakeet`, tải ~485 MB, trên máy ~670 MB), thêm vào `ALL`; Cài đặt > Phụ đề > Phụ đề AI trên máy có mục "Phim tiếng Anh, châu Âu (Parakeet, không bắt buộc)" với tải/dừng/xoá và ghi chú; Thư mục mô hình tự có dòng Parakeet; Giới thiệu > Mô hình AI ghi nguồn NVIDIA + CC BY 4.0.
- **Tự đổi mô hình (`AutoSub`):** Parakeet không tự nhận ngôn ngữ, nên ngôn ngữ lấy từ (a) phiếu khóa ngôn ngữ của SenseVoice (15n) ra `en`, hoặc (b) nhãn bản âm thanh là một trong 24 tiếng châu Âu SenseVoice không biết (Pháp, Đức, Tây Ban Nha, Nga, Ý…; `iso2()` đọc mã fre/fra/fr-FR hay tên "French", "Track 2 - [English]", "Tiếng Pháp"). Có Parakeet đã tải → `makeRec(PARAKEET)` kiểu `nemo_transducer`, `para=true`; VAD vẫn là Silero của gói SenseVoice. Khi đổi giữa phim (đang đọc trước) thì bỏ các câu SenseVoice đã nghe từ chỗ đang xem trở đi và đọc lại từ đó (`redoAhead`), câu đã hiện giữ nguyên. Cache phim lưu `asr: parakeet`; phim từng nghe bằng SenseVoice có `heard_lang` hợp thì lần mở sau cũng nghe lại phần phía trước bằng Parakeet. Câu nhỏ tiếng được nâng âm lượng tối đa 8 lần trước khi đưa Parakeet (`louder`, theo ghi chú sherpa-onnx #4024). Dòng trạng thái: "Nghe tiếng Anh bằng Parakeet · …". Dịch vẫn Gemini/Hy-MT3 như cũ (Hy-MT3 hỏi bằng tiếng Anh cho mọi tiếng không phải Trung).
- **Bản âm thanh ghi tiếng Việt → Zipformer:** `AutoSub.byTrack()`: chọn "Tiếng gốc" hoặc "Dịch sang tiếng Việt" mà bản âm thanh ghi tiếng Việt và đã tải Zipformer → chuyển sang mục Phim tiếng Việt (có thông báo). ExoPlayer đọc `Format.language` (không có thì `label`), VLC đọc tên track (`vlcAudioName()`) và đưa mã này cho `preferAudio` luôn.
- **Số liệu tham khảo (README sherpa-onnx, FLEURS, WER):** v3: Anh 11,16%, Đức 6,84, Pháp 8,69, Tây Ban Nha 4,55. v2 (chỉ tiếng Anh, 482 MB): Anh 6,48. "Parakeet Ultra" (Moondream hậu huấn luyện từ v3, CC BY 4.0, cùng kiến trúc, gói `sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8` 487.134.290 byte): Anh 8,51, Đức 5,20, Pháp 7,48, Tây Ban Nha 3,81. Sơn chọn Ultra lúc 22:39 (xem mục "Đổi sang Ultra" dưới).
- Kiểm tra: javac như 15j; `AutoSub`, `ModelPack`, `SettingsActivity`, `AboutSheet` không thêm lỗi; Player/VLC chỉ thêm lỗi thiếu stub (media3 `Format`, libvlc `TrackDescription`). Thử `iso2()` riêng: eng→en, fre→fr, ger→de, vie→vi, "Track 2 - [English]"→en, "French (AC3)"→fr, "Tiếng Việt"→vi, und→"". Chưa chạy trên máy.
- **Đổi sang Ultra (22:39, commit sau c3ddc94):** `ModelPack.PARAKEET` giữ id `parakeet`, tên "Parakeet Ultra", file trên release `parakeet-ultra-*` (encoder 652.282.345 byte, gzip 464.656.087 byte; sha256 encoder b43072e1…80a3, decoder 1fab98fe…a922, joiner 8a71aacc…24c2, tokens giống v3). CI lấy `sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8.tar.bz2` (487.134.290 byte, sha256 d216b71d…7c09), `parakeet-ultra-LICENSE.txt` ghi nguồn Moondream + NVIDIA v3 + CC BY 4.0 (+ dòng NVIDIA Open Model License cho mô hình gốc). Không còn file `parakeet-v3-*` nào (chưa từng dựng). Giới thiệu ghi "Parakeet Ultra (Moondream, dựa trên Parakeet TDT 0.6B v3 của NVIDIA)". Code nghe không đổi. Chạy thử lại đoạn CI trong sandbox: đủ 6 file.
- **Giấy phép Ultra:** README của sherpa-onnx (`license: cc-by-4.0`, "licensed under CC BY 4.0") và trang mixpeek ("CC-BY-4.0 license, same as the NVIDIA original"); OpenRouter không ghi giấy phép, chỉ trỏ về huggingface.co/moondream/parakeet-ultra. Trang gốc trên Hugging Face không mở được từ máy dựng thử (proxy chặn huggingface.co); giấy phép Moondream riêng (moondream.ai/licenses/model/1.0) chỉ nói về mô hình nhìn ảnh Moondream, không nhắc Parakeet. Sơn đã biết điều này khi chọn.
- **Đã dựng (18/12/2026 22:50):** commit cc8ccca, run 50330095953 thành công. Release asr-models có đủ 6 tệp `parakeet-ultra-*` (encoder .gz 464.656.087 byte, decoder 11.845.274, joiner 6.355.277, tokens 93.939, LICENSE 19.701 có ghi nguồn Moondream/NVIDIA/sherpa-onnx và toàn văn CC BY 4.0, README). Tag test: `readerPM-arm64-v8a.apk` 93.083.652 byte, chứng chỉ SHA-256 c7506ac4…a676 (trùng bản latest), dex có code mới (`nemo_transducer`, `parakeet-ultra-…`). Không gộp vào main; latest vẫn 4.6.6.

### 15p. "Nghe lại bằng Parakeet" để so với SenseVoice (18/12/2026; Sơn 23:54 hỏi cách thử Parakeet trên phim đã có sub SenseVoice, 23:58 chọn cách 1 "nhưng có nút bật qua lại hay sao"; 00:18 ngày 19/12 nói "Build": dựng lên tag test)
- **Mục mới trong menu AI** (ExoPlayer và VLC, `AutoSubUi.addItems(..., filmKey)`): "Nghe lại bằng Parakeet", có dấu tick theo từng phim. Chỉ hiện khi đang bật "Tiếng gốc" / "Dịch sang tiếng Việt" / "Dịch sang tiếng Anh" và đã tải Parakeet. Bấm: bật/tắt cho phim này (lưu trong prefs "autosub", tập `pk_films` gồm sha1 của khoá phim), hiện thông báo, rồi khởi động lại phụ đề AI. Bấm lần nữa: quay về SenseVoice. Không thêm nút riêng trên màn hình (Sơn chưa yêu cầu).
- **Cache riêng:** khi bật, `AutoSub` dùng file cache `sha1("parakeet:" + khoá phim)`, nên câu SenseVoice đã nghe và file .srt của nó giữ nguyên. Ngôn ngữ lấy từ `heard_lang` trong cache SenseVoice của phim nếu Parakeet nghe được tiếng đó, không thì `en`. Cache Parakeet còn trống thì đọc từ đầu phim (kể cả phim PikPak), để có đủ một file .srt mới.
- **Tên file .srt có tên mô hình:** `<phim>.ai.parakeet.vi.srt`, `<phim>.ai.zipformer.vi.srt`; SenseVoice giữ tên cũ `<phim>.ai.vi.srt` (file cũ không bị ghi đè). Đổi sang Parakeet giữa phim (`redoAhead`) giờ cũng đặt lại `srtSaved=false`, trước đây sẽ không ghi file .srt mới.
- **Nhãn trong danh sách phụ đề:** `AutoSub.subLabel(name)`: ExoPlayer `setLabel(...)` và tên track trong hộp chọn của VLC (`pickTrack`) hiện "Phụ đề AI · SenseVoice · tiếng Việt", "Phụ đề AI · Parakeet · tiếng Việt", "Phụ đề AI · Zipformer · tiếng Việt", "Dịch phụ đề có sẵn · …". Tên khác giữ nguyên. Chuyển qua lại giữa hai bản là chọn trong danh sách phụ đề của trình phát (file mới chỉ hiện sau khi mở lại phim).
- **Giới hạn đã biết:** file Zipformer cũ (trước 15p cũng tên `.ai.vi.srt`) sẽ hiện nhãn SenseVoice. Parakeet chỉ nghe tiếng Anh và tiếng châu Âu; phim tiếng Nhật/Hàn/Trung bật mục này sẽ nghe sai (ghi chú trong menu nói "Cho phim tiếng Anh, châu Âu").
- Kiểm tra: javac như 15j, 1598 lỗi như mốc (toàn lỗi thiếu stub sẵn có), không file nào thêm lỗi. Chưa chạy trên máy.
- **Đã dựng (19/12/2026 00:21):** commit 6692302, run 50347872024 thành công. Tag test: `readerPM-arm64-v8a.apk` 93.084.896 byte, chứng chỉ SHA-256 c7506ac4…a676 (trùng bản latest), dex có code mới (`pk_films`, `parakeet:`). Không gộp vào main; latest vẫn 4.6.6.

### 15q. Sửa 2 lỗi của 15p (19/12/2026; Sơn 12:20: "em sửa 2 lỗi trên cho anh nhé"; 12:40 nói "build")
Sơn báo trước đó: đã thử Parakeet, nghe tiếng Anh ổn hơn SenseVoice nhiều.
1. **Nhãn mô hình sai cho file Zipformer cũ:** file .srt SenseVoice từ nay tên `<phim>.ai.sensevoice.<vi|en|goc>.srt` (trước là `<phim>.ai.vi.srt`). `AutoSub.subLabel` nhận `sensevoice|parakeet|zipformer`; file cũ không có tên mô hình (có thể của SenseVoice hoặc Zipformer) hiện "Phụ đề AI · tiếng Việt", không gán mô hình nào. Không đổi tên hay xoá file cũ. Không chỗ nào khác trong code tìm file theo tên `.ai.vi.srt` (đã grep).
2. **Phim Nhật/Hàn/Trung với "Nghe lại bằng Parakeet":** `AutoSub.asianFilm(ctx, filmKey)` đọc `heard_lang` trong cache SenseVoice của phim (`sha1(filmKey).json`); là `zh/yue/ja/ko` thì trả mã đó. Menu AI (`AutoSubUi.addItems`): phim như vậy **không hiện** mục "Nghe lại bằng Parakeet". Nếu phim đã bật mục này từ trước (lúc SenseVoice chưa khoá tiếng) thì hiện dòng xám "Phim này nghe ra tiếng Nhật…, Parakeet không nghe được nên đang dùng SenseVoice · bấm để bỏ" (bấm: xoá khỏi `pk_films`). `forcedPara` trong `AutoSub` thêm điều kiện `asianFilm == null`, nên dù còn trong `pk_films` thì phim này vẫn nghe bằng SenseVoice. `AutoSub.langName()` đổi mã sang tên tiếng Việt.
- Giới hạn còn lại: phim mới mở lần đầu, SenseVoice chưa đủ 12 phiếu khoá tiếng mà bật ngay "Nghe lại bằng Parakeet" thì app chưa biết là phim châu Á; ghi chú trong menu vẫn nói "Cho phim tiếng Anh, châu Âu".
- Lần dựng đầu (run 50450154415, commit fa446a0) lỗi biên dịch: `langName` đã có sẵn trong AutoSub (private); đã bỏ bản trùng, đổi bản cũ thành package-private, chịu null.
- Kiểm tra: thử riêng `subLabel` trên Java máy tính: `.ai.vi.srt` → "Phụ đề AI · tiếng Việt", `.ai.sensevoice.vi.srt` → "… SenseVoice …", `.ai.parakeet.en.srt`, `.ai.zipformer.vi.srt`, `.dich.vi.srt`, tên lạ giữ nguyên: đúng. Chưa chạy javac đầy đủ với stub (sandbox phiên này không có android-all), chưa dựng, chưa thử trên máy.
- **Đã dựng (19/12/2026 12:46):** commit bfcc566, run 50450347383 thành công. Tag test: `readerPM-arm64-v8a.apk` 93.084.924 byte (log CI). Không gộp vào main; latest vẫn 4.6.6. Chưa thử trên máy.

### 15ap. Dò thêm mô hình nghe (23/12/2026 23:16; mới nghiên cứu, CHƯA có mã)
Sơn: "Kiểm tra thêm các mô hình đọc giọng và xem cái nào có thể bỏ vào app" (hiểu là mô hình NGHE cho phụ đề AI). Chờ Sơn chọn.
- **Đề xuất 1: Cohere Transcribe 2.0 Nano** (450M, Apache-2.0, 14 tiếng: vi, ja, zh, ko, en, fr, de, es, it, pt, nl, pl, el, ar; tự nhận tiếng; có dấu câu). File `sherpa-onnx-cohere-transcribe-2.0-nano-int8.tar.bz2` ở release asr-models của k2-fsa (515.904.224 byte nén, ~955 MB giải nén). Không có mốc giờ từng từ; mỗi lần nghe tối đa ~35 s (VAD cắt câu sẵn).
  - **sherpa-onnx 2.0.4 KHÔNG chạy được** (thử thật: báo lỗi shape, ra rỗng). Hỗ trợ đã gộp vào master 12–17/12 (#4481, #4493, #4535), bản sau 2.0.4 chưa phát hành (master vẫn ghi 2.0.4). Chờ bản mới, hoặc tự dựng AAR từ master.
- **Đo ở đây** (x86, 2 luồng, 10 đoạn FLEURS vi/ja/zh/ko/en, sạch và ồn 5 dB; ít mẫu, FLEURS có thể nằm trong dữ liệu học; CHƯA đo trên điện thoại):
  | Bộ | RTF | RAM đỉnh |
  |---|---|---|
  | SenseVoice | 0,047 | 510 MB |
  | Haas-ja | 0,083 | 1,35 GB |
  | Qwen3-ASR 0.6B | 0,293 | 3,25 GB |
  | Zipformer vi | 0,016 | 594 MB |
  | Cohere Nano (chạy thẳng onnxruntime bằng script của tác giả) | 0,084 | 1,69 GB |
  - Nano nghe Nhật, Anh, Việt tốt hơn Qwen3 trên các đoạn này; tiếng Trung không hơn (FLEURS CER hãng ghi: Nano 8,83, Qwen3-0.6B 7,73). Qwen3 nghe tiếng Việt sai nhiều; Zipformer vi đúng nhưng ra CHỮ HOA, không dấu câu.
- **CẬP NHẬT 23:40: Nano CHẠY ĐƯỢC với sherpa-onnx 2.0.4**, không phải chờ bản mới. Sơn đồng ý ("Ừ") chạy thử riêng Nano. `tools/wrap_cohere_nano.py` bọc file chính chủ của k2-fsa (không dùng bản đóng gói của người ngoài): đổi 9 mã mở đầu thành 6, cache khai [4,1,8,512,128], sửa offset. Thử bằng gói Python sherpa-onnx 2.0.4 trên x86: vi/ja/zh/ko/en ra chữ đúng như chạy thẳng, câu cắt 5 s cũng nghe được, im lặng và tiếng ồn trắng không bịa chữ; RTF 0,089, RAM 1,7 GB. Chưa thử AAR Android, chưa thử tiếng phim thật.
  - `use_itn=false` nghĩa là TỰ NHẬN TIẾNG trong bản bọc (Nano không dùng itn). Biết tiếng thì đặt rõ, câu ngắn chính xác hơn.
  - 2.0.4 chỉ cho tối đa 6 mã/giây: câu nói rất nhanh có thể bị cụt; thêm im lặng vào cuối câu để nới (thử thêm 4 s, kết quả vẫn đúng).
  - **24/12 00:05 ĐÃ VIẾT vào app, CHƯA DỰNG** (Sơn: "Anh đã chuyển repo sang public rồi, em rà hết rồi làm tiếp"). `Prefs.ai_asr` thêm "nano"; `ModelPack.NANO` (tải ~580 MB gz, ~955 MB trên máy, có silero riêng); `AutoSub.picked()/pick/one` thay cờ `qwen`; câu lưu riêng `nano:` + phim, .srt tên `coherenano`. `hearNano()`: đặt tiếng theo từng câu; câu chạm trần 6 mã/giây thì nghe lại với im lặng nối sau (thử với câu tăng tốc 1,7 lần: Nhật, Hàn hết cụt). Tiếng lấy từ nhãn bản âm thanh, không có thì tự nhận, 12 câu dài đồng ý 3/4 thì giữ cố định (`scriptLang` nhận ja/ko/zh/vi theo chữ viết).
  - Giao diện: Cài đặt › Phụ đề AI có mục "Bộ nghe phim" (Tự chọn / Cohere Nano / Qwen3-ASR) và mục tải Cohere Nano; menu AI trong trình phát thêm Cohere Nano khi đã tải; Giới thiệu thêm nguồn.
  - CI: bước "Mô hình nghe thêm" tải bản gốc, bọc bằng `tools/wrap_cohere_nano.py` (onnx 1.24.0, protobuf 7.36.1), kiểm sha256 trước và sau, nén gzip rồi đưa lên `asr-models`. Đã chạy lại script trong môi trường sạch: ra đúng sha256.
  - Đã kiểm: cú pháp Java, chữ ký lớp Java của AAR 2.0.4, script CI (chỉ cú pháp). CHƯA biên dịch với Android SDK, chưa thử trên máy.
- **GitHub Actions đang bị chặn** (23/12 23:33, run `51383003750`): "recent account payments have failed or your spending limit needs to be increased". Chưa dựng được APK cho tới khi Sơn xem Billing. Nhánh `thu-cohere-nano` là nhánh thử của Claude, chỉ có bài thử, xoá được (Claude không có quyền xoá nhánh).
- **Đề xuất 2: Gipformer 1.5 68M** (tiếng Việt, MIT, ~70 MB int8, cùng kiểu zipformer transducer nên thay được VIET). Chưa thử: chỉ có trên HuggingFace, môi trường này không vào được. Chưa có số so với Zipformer 70.000 giờ đang dùng.
- **Chưa cần:** Kanaria v1.0 (Nhật, 262M, Apache-2.0): nhanh gấp đôi Haas-ja, độ đúng ngang hoặc kém; chưa có bản trong release sherpa-onnx.
- **FireRedVAD**: master sherpa-onnx đã thêm (sau 2.0.4), xem lại cùng lúc nâng bản.

### 15aq. Rà và sửa bộ dịch (24/12/2026; Sơn "Build" lúc 00:16 sau khi em đề xuất 3 mục)
- **Đã làm:** (1) `Gemini.PLAN` đảo thứ tự, chuỗi đã lưu tự xếp lại (`rank`); đoạn từ 20 câu trở lên dùng mô hình mạnh, dưới 20 câu dùng Lite (`pick`, `STRONG_LINES`) để không phí 20 lượt/ngày; mô hình quá tải nghỉ ít nhất 1 phút, mô hình không trả bản dịch nghỉ 10 phút, bộ kế tiếp dịch thay, tối đa đổi 2 lần mỗi đoạn. (2) Gemini 4 gửi thinkingLevel "low". (3) Groq cách nhau 6,3 s, danh sách còn gpt-oss-120b và qwen3.8-27b, mô hình cũ đã lưu tự về mặc định.
- Dưới đây là phần nghiên cứu trước khi sửa:
- **Gemini:** `PLAN` đang ưu tiên bản Lite (3.5 rồi 3.1 Flash Lite, 500 lượt/ngày mỗi bản), bản mạnh hơn (3.8 Flash, 4 Hydrogen, 3.6, 3 Flash: 20 lượt/ngày mỗi bản) chỉ chạy khi Lite hết. Đề xuất đảo thứ tự: 3.8 Flash → 4 Hydrogen → 3.6 → 3 → Lite. 80 lượt x 50 câu, đủ vài phim khi nghe trước; nghe khi phát tốn lượt hơn.
- **Lỗi tiềm ẩn:** `withThinking` gửi "minimal" cho Gemini 4, trong khi Hydrogen chỉ có low/medium/high/xhigh → tốn thêm một lượt gọi lỗi rồi chạy mức mặc định cao. Cần đổi thành "low" cho Gemini 4.
- **Groq:** từ 14/12/2026 trang hạn mức ghi 10 lượt/phút, 100 lượt/ngày (trước là 30 và 1.000). `GAP_MS` 2,5 s là quá nhanh, cần hơn 6 s. Ba mô hình trong danh sách chọn đã bị tắt (llama-3.3-70b, qwen3-32b, kimi-k2); còn gpt-oss-120b, thêm được qwen/qwen3.8-27b.
- **Chất lượng:** gpt-oss-120b kém hẳn Gemini 3 Flash ở bài dịch khứ hồi LiT (41,9 so với 87,2, arXiv 2604.12911). Điểm tiếng Việt cao nhất ở bảng lingo.dev 11/2026 là GPT-6.2 Astra 98,50; Gemini 4 Carbon 95,97 (đều trả tiền; văn bản phần mềm, AI chấm). Chưa có bài đo nào cho phụ đề phim sang tiếng Việt; chưa thử với khoá của Sơn.

### 15ar. Thêm Gemini Helium, Gemma 4 31B và 26B (24/12/2026 10:25; ĐÃ VIẾT, CHƯA DỰNG)
- Hạn mức theo ảnh AI Studio của Sơn: Helium 5/phút, 20/ngày, 250K token/phút; Gemma 4 31B và 26B mỗi bản 30/phút, 14.400/ngày, 16K token/phút.
- Đoạn dài (từ 20 câu): 3.8 Flash → Helium → 4 Hydrogen → 3.6 → 3 Flash → Gemma 31B → Gemma 26B → Lite. Câu lẻ: Lite → Gemma 26B → Gemma 31B → còn lại (`small`).
- `PLAN_V` = 2: khoá đã lưu tự hỏi lại Google danh sách ở lần dịch đầu, Sơn không phải bấm Thử khoá. Thêm mô hình vào `PLAN` thì tăng số này.
- Gemma: giữ nhịp theo ước lượng token (`tokens`, `GEMMA_TPM`), thinkingLevel "minimal" (Gemma chỉ có high/minimal), bị báo lỗi về schema thì gửi lại không kèm schema. Mọi mô hình: quá 90 giây không trả lời thì nghỉ 10 phút, mô hình sau dịch thay.
- Đã kiểm: khớp tên mô hình (chạy thử `core`), cú pháp Java. CHƯA gọi API thật: chưa biết tốc độ Gemma và schema có chạy không.
- Phần nghiên cứu trước khi viết:
- **Gemini Helium** (`gemini-helium`, ra 18/12/2026, kế nhiệm 4 Hydrogen, có gói miễn phí, có mức thinking "minimal"): cùng khoá Gemini. Tên không có số nên `PLAN` và regex `gemini-[3-9]` trong `withThinking` chưa nhận. Chưa rõ số lượt/ngày, chưa có điểm dịch.
- **Gemma 4 31B** (`gemma-4-31b-it`): cùng khoá Gemini. Bài LiT (arXiv 2604.12911), chuỗi Trung-Thái-Việt-Tagalog: Gemma 92,5; Gemini 3 Flash 93,0; gpt-oss-120b 49,0. Các trang ghi 1.500 hoặc 14.400 lượt/ngày, phải xem AI Studio của Sơn. Cần thử systemInstruction, JSON và tốc độ.
- **Cohere Command A Translate**: khoá thử 1.000 lượt/tháng, chưa thấy số đo tiếng Việt. Mistral đã bỏ API miễn phí (11/2026), GitHub Models đã đóng.
- Đề xuất: Helium vào nhóm mạnh; Gemma 4 31B đứng sau nhóm mạnh, trước Lite cho đoạn dài.

### 15as. Thử dịch thật 9 mô hình bằng khoá tạm của Sơn (24/12/2026 10:20–10:40; đã sửa mã, dựng 11:01)
Chạy trên GitHub (run `51499453080`, nhánh `thu-cohere-nano`, khoá ở secret `GEMINI_TEST_KEY`), 22 câu mỗi tiếng Nhật, Anh, Hàn, Trung, đoạn 50 câu và 2 câu lẻ, đúng lời dặn và schema của app. Một lần chạy, một khung giờ; chất lượng do Claude đọc và chấm.
| Mô hình | 22 câu | 50 câu | Ghi chú |
|---|---|---|---|
| 4 Hydrogen | 2–6 s | 8 s | tự nhiên nhất, 1 lần quá tải |
| 3 Flash | 2–3 s | 5 s | tốt, nhanh, 2 lần quá tải |
| Helium | 38–111 s | 7 s | hay ngang Hydrogen, nhưng quá tải nhiều |
| 3.8 Flash | 9–155 s | 43 s | tốt, tiếng Nhật và Anh không xong; KHÔNG nhận thinkingLevel "minimal" |
| 3.1 Flash Lite | 1,5–5 s | 23 s | tốt bất ngờ |
| 3.5 Flash Lite | 1,5–3 s | 4 s | được, có câu dính chữ |
| 3.6 Flash | 22–96 s | 31 s | nhiều câu gượng, sai ý |
| Gemma 4 31B | 31–50 s | không xong | dịch tốt, quá tải gần như liên tục |
| Gemma 4 26B | 13–53 s | 59 s | dịch khá, 2 lần trả danh sách RỖNG |
- Thứ tự mới (thay thứ tự ở 15aq, 15ar), đoạn dài: 4 Hydrogen → 3 Flash → Helium → 3.8 Flash → 3.1 Lite → 3.5 Lite → Gemma 31B → Gemma 26B → 3.6 Flash. Câu lẻ: 3.1 Lite → 3.5 Lite → các bản 20 lượt → Gemma. `PLAN_V` = 3.
- Lỗi đã sửa: 3.8 Flash gửi "low"; trả lời rỗng hoặc thiếu quá nửa thì đưa mô hình khác (trước đây các câu đó mất bản dịch); lỗi 5xx nghỉ 5 phút và không trừ lượt trong app; quá 40 s (Gemma 90 s) thì đổi, tối đa đổi 4 lần mỗi đoạn.
- Schema JSON chạy được với mọi mô hình, kể cả Gemma.

### 15at. Bù 6 lỗi theo bảng đối chiếu ba bản (24/12 viết hai lần, 25/12 gộp làm một)
Ngày 24/12 hai phiên cùng viết mục này: nhánh này (`bb9ba09`) và nhánh `claude/project-thread-uvudqd` (`7175cf9`), cùng gốc `36aae29`. 25/12 Sơn: "Làm đi" → gộp ở `e24afa6` (commit gộp, giữ cả hai nhánh, không xoá `uvudqd`): **lấy bản uvudqd làm gốc**, thêm 3 phần của bản kia.
1. **Dịch thiếu câu:** `Gemini.parse` (và `salvage` khi trả lời bị cụt) để `null` cho câu thiếu hoặc rỗng; `AutoSub` hỏi lại, 3 lần vẫn thiếu thì giữ tiếng gốc (`Line.misses`). Cache lên `v` 2: câu dịch rỗng của bản cũ được dịch lại.
2. **Đoạn bị từ chối:** `NoAnswer.blocked` (SAFETY, PROHIBITED_CONTENT, BLOCKLIST, RECITATION, SPII, OTHER, `promptFeedback.blockReason`) không bắt mô hình khác nghỉ; `AutoSub` gửi lại nhóm 10 câu, vẫn bị chặn thì nhóm đó giữ tiếng gốc. (Bản `bb9ba09` chia đôi với MỌI trả lời rỗng, có thể tốn vài chục lượt cho một đoạn: không lấy.)
3. **Chữ bịa từ nhạc nền:** `HeardText.noise` lọc ở `addLines` cho MỌI bộ nghe; khi đã chốt tiếng phim thì xoá luôn câu bịa đã hiện trước đó. `HeardText.sure`: câu ngắn không được tính phiếu đoán tiếng.
4–6. **Tải HLS:** xem 15au (viết lại theo bản iPhone). `tsStart`: đầu là ảnh thật thì tìm tới 4 MB, kiểm thêm byte 0x47 thứ tư.
- Bài thử: `tools/tests/hls/run.sh` (mục 15au).

### 15au. Tải phim chia mảnh (HLS) theo cách của bản iPhone (25/12/2026; Sơn: "Làm đi", "Xong thì build luôn")
**Lỗi Sơn gặp:** bản `cb782c3` tải phim chia mảnh một lúc thì báo 404; phần đã tải còn giữ, tải tiếp được, nhưng **sau 8 lần thì chết hẳn**. Nguyên nhân (thấy trong mã, dựng lại được bằng máy chủ giả): link hết hạn giữa chừng.
- Link mảnh hết hạn mà danh sách còn: app đọc lại danh sách và tải tiếp được, nhưng `j.tries` chỉ về 0 khi bấm Tiếp tục → phim dài hết hạn quá 8 lần là hỏng, rồi **xoá hết phần đã tải**. Mỗi lần còn chờ ~30 giây.
- Link danh sách hết hạn: đọc lại cũng 404 → 8 lần → hỏng, xoá phần đã tải.
**Đã sửa:**
1. `HlsGrab.Book` (như `HLSDownload.Book` của iOS): mảnh bị 403/404/410 thì hỏi lại danh sách NGAY (một lần cho mọi luồng; chỉ hỏi lại khi đã tải thêm được mảnh từ lần hỏi trước), tải mảnh bằng địa chỉ mới. Vẫn không có thì hỏi lại 3 lần như cũ, rồi bỏ mảnh đó. Thiếu quá 2% (ít nhất 3), quá nửa, hoặc 7 mảnh liền = link hết hạn. Thiếu vài mảnh lúc gần xong thì hỏi lại một mảnh đã có để biết có phải hết hạn. Tải xong ghi "thiếu khoảng N giây máy chủ không còn".
2. `RetryRule`: lần thử nào tải thêm được thì không tính lượt (lượt về 0). Mất mạng không tính. Hết 8 lượt KHÔNG tiến được mới dừng: phim HLS có mảnh thì **tạm dừng, giữ phần đã tải** (`expired`), không xoá.
3. Link danh sách hết hạn (`Gone` trong chuỗi lỗi): `LinkFinder` mở lại trang (Referer của việc tải) trong WebView ẩn, tắt tiếng mọi khung, không bấm gì, không cho chuyển sang trang khác hay mở app khác, chờ tối đa 45 giây các link `.m3u8` trang tự gọi. Chỉ nhận link **cùng số mảnh và một mảnh đã tải giống hệt** (`HlsGrab.compare`; danh sách chất lượng thì thử từng chất lượng). Tối đa 2 lần mở trang mỗi đợt không tiến được. Không được (trang bắt giải "không phải người máy", phải bấm, phải qua quảng cáo) thì dừng như mục 2. Chưa làm cho việc tải có tiếng tách riêng (`url2`): những việc đó chỉ dừng và giữ phần đã tải.
4. Dòng tải bị dừng vì hết hạn (màu cam): nút **quả địa cầu** mở lại trang trong trình duyệt của app; bắt lại đúng phim đó (cùng tên, cùng trang) thì tải tiếp, so một mảnh trước khi nối. Nút Tiếp tục thử lại link cũ.
5. Mạng như trình duyệt: gửi `Origin` (theo Referer, như trình phát), cookie lấy mới mỗi lần từ trình duyệt cho đúng máy chủ của mảnh (không có thì dùng cookie lúc bấm tải), bị 403 thì hỏi lại một lần không Referer/Origin, chuyển hướng (cả http sang https) tự đi theo, khoá AES kiểm mã trả về, header của yt-dlp giữ cho phim HLS của yt-dlp. Phim web (có Referer, không phải PikPak) đi qua **proxy tách gói** của trình duyệt (`WebFrag.forDownloads`, tự bật nếu đang tắt mà Cài đặt bật), proxy này dùng cả DNS riêng cho trang đã chọn. Nếu proxy làm hỏng một máy chủ nào đó thì tắt "Tách gói" trong Cài đặt là tải thẳng như cũ.
6. Phần đầu fMP4 (`EXT-X-MAP`) tải trước tiên, có thử lại và kiểm mã.
- **Việc kẹt từ bản `cb782c3`:** việc đang chờ thử lại (chưa báo lỗi) được giữ trong danh sách tải, cập nhật xong sẽ tải tiếp với luật mới. Việc đã báo "Lưu lỗi" thì bản cũ đã xoá phần đã tải và không lưu việc đó: phải tải lại từ đầu.
- **Bài thử** `tools/tests/hls/run.sh` (cần `ANDROID_JAR` = android.jar của SDK hoặc android-all của Robolectric; tự lấy org.json, OkHttp, Okio, Kotlin từ Maven Central; máy chủ giả `srv.py`): 28/28 đạt ngày 25/12. Gồm: danh sách hết hạn (báo hết hạn, giữ mảnh), mảnh hết hạn 14 lần trong một phim (xong một lượt, đủ và đúng thứ tự), 2 mảnh mất hẳn (bỏ 2, đúng thứ tự), 403 khi có Referer, chuyển hướng, đầu ảnh PNG, dừng giữa chừng rồi tải tiếp (chỉ tải phần thiếu), so link mới cùng/khác phim, luật lượt thử (30 lần có tiến triển không dừng; không tiến được thì 9 lần dừng và giữ), cùng các bài của 15at và 15av.
- **Chỉ điện thoại mới thấy:** `LinkFinder` với trang thật (WebView ẩn trong dịch vụ tải), proxy tách gói với CDN thật, cookie mới, nút quả địa cầu.

### 15av. Chỉnh phụ đề, bảng tên riêng, phụ đề song song (25/12/2026; Sơn: "làm chung bản này luôn", "Giống iOS")
Theo iOS Bản 12 (HANDOFF iOS mục 32, `SubtitleViews.swift`). Mở bằng **"Chỉnh phụ đề"** trong menu AI của cả VLC và ExoPlayer (`SubAdjust`).
1. **Chữ sớm hay muộn:** nút −0,5 / −0,1 / +0,1 / +0,5 giây (giữ tay thì chạy liên tục), "Về gốc", tối đa 10 phút; dương là chữ hiện muộn hơn. Nhớ theo phim + phụ đề (`SubLook.offset`, 200 mục). Phụ đề app vẽ (AI, phụ đề đang dịch): `AutoSub.setOffset`. VLC: phụ đề có sẵn trong phim hay file rời qua `setSpuDelay`, áp lại khi đổi rãnh và khi mở phim. **ExoPlayer không dời giờ được phụ đề có sẵn** (media3 không có): bảng ghi rõ, cần thì xem bằng VLC.
2. **Cỡ chữ 60–240%, vị trí cao tới 80% màn hình** (dùng chung mọi phim, `SubLook.size/lift`): phụ đề app vẽ đổi ngay. ExoPlayer: `SubtitleView` đổi ngay. VLC 3 chỉ nhận lúc mở (`--sub-text-scale`, `--sub-margin`, đã kiểm có trong libvlc.so 3.7.6) nên chỉnh xong 1,5 giây phim tự mở lại đúng chỗ, chọn lại đúng rãnh phụ đề. Phụ đề dạng ảnh có thể không đổi.
3. **Hiện cả tiếng gốc** (bật sẵn, như iOS): khi đang dịch, bản dịch đậm ở trên, tiếng gốc cỡ 0,72 ở dưới (`SubLook.show`). Áp cho phụ đề AI và phụ đề file đang dịch (app vẽ cả hai), ở cả hai trình phát. Phụ đề có sẵn trong phim do trình phát vẽ: một dòng như iOS. Phụ đề AI của PikPak (Premium): một dòng.
4. **Bảng tên riêng** (khi đang dịch): mỗi dòng "tên gốc = tên dịch" (`NameList`), một bảng cho mỗi phim/bộ phim của Thư viện (`movieKey`), phim web dùng chung, còn lại một bảng chung. Gửi kèm lời dặn Gemini và Groq (`Gemini.NAMES` quanh mỗi lần gọi), quá 40 tên thì chỉ gửi tên có trong đoạn đang dịch. Sửa bảng thì chỉ dịch lại câu có tên vừa đổi. **Hy-MT3 trên máy chưa dùng bảng này.**
- Chưa làm (iOS có): tự sang tập kế sau 10 giây (Sơn chưa hỏi cho Android).
- **Chỉ điện thoại mới thấy:** giao diện bảng, VLC mở lại khi đổi cỡ, ExoPlayer `SubtitleView` (không có thư viện media3-ui ở máy làm việc nên chưa biên dịch thử được dòng đó).

### 15aw. Sửa app văng ở viên "Chuẩn bị phụ đề" (25/12/2026 18:30–18:45; Sơn: "Sửa đi, gom sau"; dựng cùng 15ax)
**Lỗi Sơn gửi** (bản thử hồi trưa, log ghi 4.8.2/55 vì bản thử giữ số bản): `NullPointerException` ở `WaitCard.hide` dòng 100, trong lúc kết thúc hiệu ứng mờ.
- **Nguyên nhân:** khi chờ phụ đề xong, viên mờ dần 0,16 giây rồi mới ẩn, và lệnh ẩn đọc lại trường `card`. Nếu đúng lúc đó Sơn thoát phim hoặc tắt phụ đề AI, `AutoSub.close()` gọi `releaseWait` (bắt đầu mờ) rồi `card.remove()` (đặt `card = null`) → hết 0,16 giây lệnh ẩn gặp `null` và app văng. Có từ khi thêm Chờ phụ đề (15w, 20/12): mọi bản 4.8 → 4.8.2 và bản thử `3f3f90b` đều còn.
- **Sửa (`WaitCard`):** lệnh ẩn giữ tham chiếu riêng tới viên thay vì đọc trường; `remove()` dừng hiệu ứng trước khi gỡ. Thêm cờ `shown`: gọi `show()` lại trong lúc đang hiện dần (mỗi 0,4 giây khi cập nhật tiến độ) không còn bắt đầu lại từ trong suốt, nên viên không chớp; đang mờ đi mà được hiện lại thì hiện tiếp từ độ mờ hiện tại, và lệnh ẩn cũ không ẩn mất nó.
- **Rà các chỗ cùng kiểu** (hiệu ứng có lệnh chạy khi xong, hoặc lệnh chạy sau một lúc):
  - Đã sửa: `PickDeck.fling` (bài phim bay đi 0,32 giây rồi đóng bảng và mở phim: rời màn hình giữa chừng thì không đóng bảng, không mở phim nữa); `ConfirmDialog` (đóng bảng sau 0,32 giây: không đóng nếu màn hình đã huỷ, tránh lỗi bảng không còn gắn vào cửa sổ).
  - Không có rủi ro (dùng biến cục bộ hoặc đã kiểm): `MiniPlayer` (lớp phủ là biến cục bộ), `PlayerActivity` (nút khoá), `Lightbox`, `Toasts` (đánh dấu đã gỡ), `TorrentHint` (kiểm màn hình còn sống), `SpeedTestActivity`, `PopMenu` (kiểm `isShowing`). `AutoSub` sau khi đóng: `close()` xoá hết lệnh đã hẹn trên luồng chính, `tick` và các lệnh hẹn đều kiểm `closed`; còn vài thông báo từ luồng nền (lưu phụ đề, lỗi mô hình) chỉ hiện Toast, không chạm vào giao diện đã gỡ.
- Biên dịch: không có lỗi mới ở 3 tệp đã sửa (máy làm việc chỉ có thư viện thay thế, xem 15au). Chỉ điện thoại mới thấy được: thoát phim ngay lúc viên đang mờ.

### 15ax. Tải phim chia mảnh: nhật ký tải, tự chậm lại, ghi đúng lý do (25/12/2026 19:36–20:10; Sơn: "Làm rồi build luôn"; dựng ở `43959e5`, run `51787682415`)
**Sơn thử `3f3f90b`:** phim trên một trang web tải tiếp được sau mỗi lần dừng, nhưng dòng tải cứ hiện "Link hết hạn, đang mở lại trang để lấy link mới", cả khi đặt "1 luồng". Link danh sách có dạng `/stream/<mã>/<tên>-1080.m3u8`, không có token hay hạn dùng; mở thẳng thì gặp trang chặn Cloudflare. Không vào được máy chủ đó từ máy làm việc.
**Vòng lặp trong mã cũ (15au):** mảnh bị 403/404 → đọc lại danh sách, link y như cũ → hỏi lại 3 lần rồi bỏ mảnh → 7 mảnh liền = "hết hạn" → mở lại trang 45 giây → trang đưa đúng link cũ, `fits` nhận ngay (so mảnh khớp) → tải tiếp vài mảnh → lặp lại. Lượt thử về 0 mỗi khi tải thêm được nên không bao giờ dừng, và mọi lỗi đều hiện là "hết hạn". Nghi máy chủ từ chối theo tốc độ (hoặc chặn app), không phải hết hạn; nhật ký sẽ cho biết chắc.
**Đã làm:**
1. **Phân biệt lý do** (`HlsGrab.Refused`, `refusal()`): 403/401 "Máy chủ từ chối", 429 "Máy chủ báo tải quá nhanh", 502/503/504/520–530 "Máy chủ đang bận", 404/410 "Mảnh không còn" (`Gone`), mã 200 mà nhận về trang web (`webPage`) "Máy chủ trả trang web thay vì đoạn phim" (không lưu trang đó thành mảnh). Đọc tối đa 4 KB trả về để nhận ra trang chặn (Cloudflare, hỏi người hay máy, captcha, cấm truy cập, tải quá nhanh), chỉ tìm vài chữ, không chép nội dung. **"Link hết hạn" (`Expired`) chỉ khi đọc lại chính danh sách bị từ chối**; link mảnh đổi khi đọc lại thì tải tiếp bằng link mới, không báo gì.
2. **Tự chậm lại** (`HlsGrab.Gate`, giữ trong việc tải qua các lượt, `Job.gate`): bị từ chối thì mọi luồng nghỉ, số luồng giảm một nửa (tới 1), nghỉ 5 giây rồi gấp đôi mỗi đợt tới 2 phút, hoặc theo `Retry-After` của máy chủ (tối đa 5 phút); tải được 15 mảnh liền thì thêm 1 luồng; đọc lại danh sách cũng chờ hết lượt nghỉ. Mảnh bị 403 không bao giờ bị bỏ, chỉ hỏi lại chậm hơn; 5 phút không tải thêm được mảnh nào thì dừng lượt đó (lượt thử theo `RetryRule`: có tiến thì thử tiếp, 8 lượt không tiến thì dừng và giữ phần đã tải). Dòng tải hiện lý do và thời gian chờ, ví dụ "Máy chủ từ chối (403), chờ 10 giây, tải chậm lại còn 2 luồng · mảnh 230/701".
3. **Không mở lại trang vô ích:** chỉ mở khi danh sách bị từ chối. Trang đưa lại đúng link cũ thì ghi "máy chủ từ chối app", không mở lại nữa trong lượt đó (`pageTries = 2`), báo lỗi đúng mã.
4. **Mất một đoạn thì tải tiếp:** mảnh 404 (sau khi đọc lại danh sách và hỏi lại 2 lần có nghỉ) được bỏ qua, các luồng vẫn tải phần sau. Xong mà thiếu không quá 5% (ít nhất 3 mảnh) và có mảnh sau đoạn thiếu tải được thì ghép, ghi "thiếu khoảng N giây máy chủ không còn"; thiếu nhiều hơn thì lần sau hỏi lại các mảnh đó. 20 mảnh liền không còn thì dừng lượt (trước đây 7).
5. **403 rồi hỏi lại không Referer/Origin:** chỉ thử một lần cho cả việc tải; nếu được thì từ đó không gửi, nếu vẫn 403 thì thôi (trước đây mảnh nào cũng hỏi đôi).
6. **Như trình phát của trang:** phim web gửi `Accept: */*` (HttpURLConnection mặc định gửi một chuỗi Accept lạ). Không lách Cloudflare hay bước hỏi người hay máy.
7. **Nhật ký tải** (`DlLog`, `files/dllog/<uid>.txt`, tối đa 96 KB, quá thì giữ 64 KB mới nhất; xoá khi bấm Xoá mục đã xong): giờ, số mảnh, mã trả về, tên máy chủ (`Server`), có cf-ray không, `Retry-After`, loại nội dung, có phải trang chặn, request gửi những gì (Referer, Origin, UA của trang, cookie trình duyệt hay cookie lúc bấm tải, qua tách gói; chỉ ghi tên, không ghi giá trị), số luồng, đọc lại danh sách thì link mảnh đổi bao nhiêu, mở lại trang thì trang đưa link gì (chỉ tên máy và tên file, `HlsGrab.safe`), đầu/cuối mỗi lượt và bước tiếp. Không có cookie, token, chuỗi sau dấu ?, hay thư mục của link. **Mở:** Tải về (danh sách tải) → chạm vào dòng phim → bảng "Nhật ký tải" → **Sao chép nhật ký**. Dòng đã dừng hay lỗi có thêm chữ "chạm để xem nhật ký".
- **Bài thử thêm** (`srv.py` I, J, K, M, P và nhật ký): quá 2 mảnh cùng lúc bị 403 trang Cloudflare → tự giảm còn 1 luồng, đủ phim, không bỏ mảnh, không gọi là hết hạn; 429 kèm Retry-After 1 giây → chờ rồi đủ phim; 200 mảnh mất 8 mảnh liền giữa phim → bỏ 8, phần sau đủ, đúng thứ tự; mảnh 403 mãi mà danh sách không đổi → không báo hết hạn, báo "Máy chủ từ chối (403)", giữ 30 mảnh, lần sau vẫn 1 luồng; trang "Just a moment" với mã 200 → không lưu, chờ rồi đủ phim; nhật ký không có chuỗi sau dấu ?, không quá 96 KB. Tổng 38/38 đạt (thời gian nghỉ thu nhỏ trong bài thử).
- **Chỉ điện thoại mới thấy:** máy chủ thật trả gì (nhật ký), có hết dừng hay không khi chậm lại, bảng nhật ký và nút sao chép.

### 15ay. Mảnh 404 lúc có lúc không: để dành và hỏi lại theo vòng, hỏi như trang, đổi đường (25/12/2026 20:01–20:35; Sơn: "Làm rồi build luôn"; dựng ở `723317b`, run `51790647257`)
**Nhật ký Sơn gửi (bản `43959e5`, 1 luồng):** các mảnh nằm trên kho ảnh của một CDN lớn (đuôi .png); máy chủ trả **404, `application/json`, ~250 byte**. Đọc lại danh sách: link y như cũ. Một mảnh 404 rồi 11 giây sau được; ba mảnh hỏi 2–3 lần trong ~15 giây rồi bị bỏ. Request gửi Referer, Origin, UA của trang, qua tách gói. Trang vẫn phát phim từ đầu, nên mảnh còn trên kho: app hỏi khác trang, đi đường khác, hoặc bỏ cuộc quá sớm (chưa biết chắc cái nào).
**Đã làm:**
1. **Để dành mảnh 404/410** (`Book.later`): không chặn luồng, các luồng tải tiếp mảnh khác. Hết lượt đầu thì hỏi lại các mảnh để dành **6 vòng, chờ 10, 20, 40, 60, 90, 120 giây** (`HlsGrab.ROUNDS`, ~6 phút), mỗi vòng đọc lại danh sách một lần (link đổi thì dùng link mới, danh sách bị từ chối thì "hết hạn"). Dòng tải hiện "Còn N mảnh máy chủ chưa trả, hỏi lại sau X giây (vòng r/6)". Hết 6 vòng mới tính là mất (luật thiếu ≤5% như 15ax). Bỏ luật "20 mảnh liền" và "quá nửa giữa chừng" của 15ax.
2. **Mỗi lần hỏi thử đủ các cách** (`HlsGrab.anyWay`, `ways`): có/không Referer và Origin (`BARE`), và hai đường (`ROUTE`): qua proxy tách gói với DNS của nó, hoặc đi thẳng bằng DNS của máy (`DownloadService.split`, `openRange(..., otherRoute)`; chỉ phim web khi bật Tách gói, không thì chỉ có 2 cách). Cách nào được thì nhớ theo tên máy chủ (`HlsGrab.WAYS`, dùng chung cho trình phát và các việc tải khác trong lúc app mở), lần sau hỏi cách đó trước. Từ chối vì tốc độ (429, 5xx, trang chặn) thì không đổi cách mà chậm lại như 15ax. Đường thẳng mà DNS máy không phân giải được tên thì bỏ qua, dùng đường kia.
3. **Hỏi như trang:** trình duyệt trong app chép các header trình phát của trang gửi khi xin danh sách (`WebBrowserActivity.PAGE_HEADERS`, chỉ Origin, Accept, Accept-Language, Sec-Fetch-Dest/Mode/Site, sec-ch-ua…; không bao giờ Cookie, Range, Host), gắn vào việc tải (`Job.headers`), mọi mảnh gửi y vậy. Chỉ có với việc tải mới bấm từ trang; việc tải cũ đang dừng thì không. Cách "không Referer" bỏ cả Origin của trang.
4. **Nhật ký:** mỗi lần bị từ chối ghi cách hỏi và đường ("có Referer, qua tách gói → 404 …"), IP theo DNS máy khi đi thẳng, và lời máy chủ trong JSON (`jsonSays`: code, message…, bỏ chuỗi chữ số dài, link, phần sau dấu ?). Mảnh được ở vòng nào, được khi hỏi cách nào ("từ nay hỏi <máy chủ> kiểu này trước").
- **Bài thử thêm** (`srv.py` R, S, T, U): 404 ngẫu nhiên 1/3 lần hỏi → đủ phim, không bỏ mảnh; 404 khi có Referer → hỏi không Referer, nhớ cách; chỉ đường thứ hai lấy được → đổi đường, nhớ; 2 mảnh 404 trong 1,2 giây đầu → được ở vòng hỏi lại; nhật ký có "code=40400, message=… request id …" mà không có mã yêu cầu. Tổng 43/43.
- **Chưa làm, cách cuối nếu vẫn 404:** xin mảnh qua chính WebView ẩn của trang (như `LinkFinder`): mở trang ngầm, chạy `fetch()` trong trang để trình duyệt xin mảnh với đúng header, cookie và đường của trang, rồi chuyển bytes về app qua giao diện JS (base64, vài MB mỗi mảnh). Làm được nhưng không gọn: trang phải mở suốt lúc tải, chậm, tốn bộ nhớ, và `fetch()` bị CORS chặn nếu kho không cho trang đọc. Chỉ làm nếu nhật ký mới cho thấy cả 4 cách vẫn 404 mà trang vẫn phát.
- **Ghi chú cho bản iPhone** (repo `PrimoGin/readerPM-iOS`, phiên khác; không sửa ở đây): `HLSDownload` có cùng điểm yếu: mảnh 404 hỏi 3 lần rồi bỏ, không để dành hỏi lại theo vòng, không thử không Referer khi 404, không đổi đường. Phim dừng ở ~30% ngày 23/12 có thể cùng nguyên nhân. Nên làm như 15ay: để dành mảnh 404, hỏi lại ~6 phút theo vòng, thử không Referer/Origin, ghi lời báo lỗi JSON.
- Repo đang công khai: HANDOFF không ghi tên trang, tên phim hay tên máy chủ của phim Sơn tải.

### 15az. Trang không bắt được link; nhật ký gọn; hỏi lại thêm vòng (26/12/2026 12:06–12:20; dựng ở `3d90c90`, run `51902505817`)
**Nhật ký Sơn gửi (bản `723317b`, phim Sơn thử):** lượt mới xong 708 MB: một mảnh 404 (JSON code=4008 "not found") ở cả 4 cách, được ở vòng hỏi lại 1. Lượt trước: gần như mảnh nào cũng 404 ở cả 4 cách lúc đầu, DNS máy trả IP của một nút cache khác. Không cách nào (có/không Referer, tách gói/đi thẳng) khác cách nào: giống nút cache chưa có mảnh, hỏi lại sau thì có. Mỗi mảnh 4 dòng làm nhật ký quá dài để dán (bị cắt).
**Trang không bắt được link (Sơn: bản này có trang không bắt được link, app iPhone vẫn bắt được):** rà mọi thay đổi từ `cb782c3` tới `723317b` có chạm trình duyệt: chỉ có (a) chép header trang (15ay, chỉ ghi lại, không đổi gì việc tải trang) và (b) `WebFrag.forDownloads` (15au): việc tải phim web bật proxy tách gói trước khi mở trình duyệt. Trình duyệt chỉ tải lại trang đầu sau khi WebView đã đi qua proxy nếu **proxy chưa chạy** (`fragLate = … && WebFrag.port() == 0`). Proxy đã do việc tải bật trước thì không tải lại, nên trang mở lúc WebView chưa kịp đi qua proxy có thể bị nhà mạng chặn theo tên trang (mã trình phát không tải được, không có link nào để bắt). **Nghi vấn, chưa chắc** (chưa biết trang nào, bản trước có bắt được không).
**Đã sửa:**
1. `WebFrag.webViewOn()`: chỉ đúng khi `setProxyOverride` đã xong; trình duyệt dựa vào đó (không dựa vào proxy chạy hay không) để tải lại trang đầu khi WebView đã đi qua proxy.
2. Nhật ký: mỗi mảnh một dòng cho mọi cách ("404 ở cả 4 cách · … · máy chủ nói: code=4008, message=not found · IP …"; khác nhau thì ghi từng cách), "link mảnh y như cũ" chỉ ghi một lần mỗi lượt, cuối lượt ghi danh sách mảnh bỏ qua. Trang chặn: bỏ chữ "forbidden" (403 thường không phải trang chặn).
3. Vòng hỏi lại: vòng cuối còn lấy được mảnh thì thêm một vòng (chờ như vòng cuối), tối đa 12 vòng.
- Bài thử: 44/44 (thêm: nhật ký gọn, "y như cũ" một lần).
- **Video Sơn gửi (12:13, 6 giây, đã xem 6 khung hình):** trang tải bình thường, bấm phát thì phim chạy (thanh thời gian 0:01 / 2:10:20), nhưng không nổi lên mục tải. Vậy trang không bị chặn và nghi vấn tải lại trang ở trên không phải nguyên nhân của trang này (vẫn giữ sửa đó vì đúng). **Nguyên nhân có lẽ:** Android chỉ bắt link khi địa chỉ có đuôi video (`isMedia`: .m3u8, .mpd, .mp4…, `mime=video`) hoặc thẻ video phát một file trực tiếp (`HELPER_JS`, sự kiện play). Trang phát HLS qua bộ phát JS mà danh sách không có đuôi .m3u8 (hoặc nằm trong blob:, hay do Worker xin) thì Android không thấy. iOS (`Sources/Browser/CaptureScript.swift`) chèn script vào mọi khung trước khi trang chạy, bắt theo **nội dung**: fetch/XHR trả về bắt đầu bằng `#EXTM3U` hay có kiểu mpegurl/dash, `HTMLMediaElement.src`, sự kiện loadstart/play, `URL.createObjectURL` của blob danh sách, Worker dạng blob (BroadcastChannel), `PerformanceObserver` các tài nguyên. **Đề xuất:** chuyển script đó sang Android (đã có sẵn chỗ chèn `addDocumentStartJavaScript` cho mọi khung và cầu `__rpm.media`), danh sách chỉ nằm trong blob thì làm sau (cần lưu tạm và phục vụ qua `LocalServer`). Chờ Sơn đồng ý.

### 15ba. Bắt link video như bản iPhone (26/12/2026 12:14–12:45; Sơn: "so sánh với cách bắt link của ios chưa"; dựng ở `3d90c90`, run `51902505817`)
**So sánh từng bước** (iOS `PrimoGin/readerPM-iOS` `Sources/Browser/CaptureScript.swift` + `BrowserTab.received`, bản `c693842`):
| Bước | iOS | Android trước 15ba |
|---|---|---|
| Chặn request theo địa chỉ | không có (WKWebView không cho) | `shouldInterceptRequest` + `isMedia`: đuôi .m3u8, .mpd, .mp4, .webm, .mkv, .mov, .m4v, .flv, `mime=video`, `.m3u8?` |
| Nhận danh sách HLS theo nội dung | fetch/XHR: trả về bắt đầu bằng `#EXTM3U` (địa chỉ không đuôi .m3u8, kiểu file ghi sai) | không |
| Theo kiểu file trả về | `content-type` mpegurl, dash+xml, video/* (trừ mp2t, iso.segment) | chỉ khi đọc kích thước file trực tiếp |
| Thẻ video | gán `src`, sự kiện loadstart và play | chỉ sự kiện play, chỉ `currentSrc` http |
| Danh sách chỉ trong trang (blob:) | `URL.createObjectURL`: đọc blob, lưu danh sách (`SavedPlaylist`) | không |
| Worker (bộ phát chạy trong luồng phụ) | chèn script vào Worker dạng blob, báo về qua BroadcastChannel | không (`shouldInterceptRequest` thấy request của Worker, nhưng chỉ theo đuôi) |
| `PerformanceObserver` | các tài nguyên đã tải, theo đuôi | không |
| Khung (iframe) | chèn vào mọi khung | chèn vào mọi khung (`addDocumentStartJavaScript`), đã có |
Trang trong video của Sơn phát được mà Android không thấy link: hợp với trường hợp danh sách không có đuôi .m3u8 (hay nằm trong blob:/Worker), chỉ nhận ra được theo nội dung.
**Đã làm:** `app/src/main/assets/capture.js` = script của iOS, chỉ đổi chỗ báo về: `__rpm.found(link, kiểu, khung)` và `__rpm.foundText(danh sách, khung)` (cờ `__rpmC`, vì trên Android `__rpm` là cầu JS). Nạp vào `pageScripts` (chèn mọi khung trước khi trang chạy). `Bridge.found`: kiểu mpegurl thì đánh dấu là luồng HLS (`streams`), rồi thêm vào danh sách video như link bắt được trước đây (Referer = khung đã xin, như iOS). `Bridge.foundText` → `savedList`: danh sách blob: mà mọi mảnh (và `URI=` của khoá) có địa chỉ đầy đủ thì phục vụ từ máy qua `LocalServer` (`http://127.0.0.1:…/danh-sach-trong-trang.m3u8`), địa chỉ tương đối thì bỏ (không có gốc để ghép). Việc tải từ danh sách blob: chỉ tiếp được khi app còn mở (địa chỉ trên máy mất khi app đóng). Sửa script thì sửa cả bản iOS (ghi chú đầu file).
- Bài thử: `node tools/tests/capture/run.js` (Node 18+): danh sách không đuôi .m3u8 nhận ra theo #EXTM3U, ảnh thường không báo, thẻ video gán src, danh sách blob: gửi về dạng chữ: 4/4. Bài thử HLS vẫn 44/44 (không đổi).
- Chỉ điện thoại mới thấy: trang thật có hiện mục tải (Xem/Tải) hay không.

### 15bb. Dò link cả ở yêu cầu đi qua service worker (26/12/2026 12:19–12:55; Sơn: "sao lúc trước trang này android vẫn bắt đc mà"; dựng ở `3d90c90`, run `51902505817`)
**Rà lịch sử** (Sơn không nhớ bản thử nào bắt được): `isMedia`, `HELPER_JS` và nhánh dò link trong `TabClient.shouldInterceptRequest` không đổi từ 17/12 (`b2bffc7`). Từ 4.8.2 (`dfb98d8`) tới `723317b`, trong trình duyệt chỉ có thêm chép header trang (15ay, ghi lại rồi mới báo link, không bỏ link nào) và `WebFrag.forDownloads` (15au, xem 15az). Chặn quảng cáo (`WebAdBlock`, `AdBlock`), `WebDoh`, danh sách lọc trong `assets` đều không đổi. Video Sơn gửi: không có nút nào bị thanh tab che (đã xem khung cuối, cỡ thật). Vậy nhiều khả năng **không phải lỗi mới của mình, mà trang đổi cách phát** (chắc khoảng vừa, chưa thử được trên trang thật).
**Lỗ hổng cũ tìm ra:** trang có service worker thì yêu cầu xin danh sách/mảnh do worker gửi đi **không** qua `TabClient.shouldInterceptRequest` mà qua `ServiceWorkerClientCompat.shouldInterceptRequest`; chỗ đó chỉ chặn quảng cáo, không dò link. Worker chỉ chạy từ lần vào trang thứ hai trở đi (lần đầu nó mới được cài), nên "lúc trước bắt được, giờ không" hợp với chuyện trang thêm worker hoặc worker đã cài trên máy Sơn.
**Đã sửa:** trong `swClient()`, yêu cầu có đuôi video (`isMedia`) cũng được báo về tab đang mở như ở `TabClient` (Referer của yêu cầu, cookie, chép header), và vẫn chặn quảng cáo như cũ (kể cả khi tắt chặn quảng cáo thì vẫn dò link). Script bắt link kiểu iOS (15ba) bắt được cả trường hợp này vì nó nghe `fetch` của trang trước khi tới worker. Hai cách bổ sung nhau.
- Biên dịch: không có lỗi mới. Chỉ điện thoại mới thấy.

### 15bc. Không hiện 127.0.0.1; lưu danh sách lấy từ trang như iOS; nút X ở dòng tải (26/12/2026 12:37–12:50; dựng ở `62161a2`)
**Sơn thử `3d90c90`:** trang đó đã bắt được link (danh sách chỉ nằm trong trang, giữ qua `LocalServer`), nhưng mục tải ghi "1304 mảnh · 127.0.0.1" và nhật ký ghi "Danh sách: 127.0.0.1/…". Nút X ở dòng tải không bấm được: dòng đã huỷ hiện biểu tượng X bên trái (chỉ là biểu tượng, `ic_close`), bấm vào dòng thì mở nhật ký; phải "Xoá các mục đã xong" mới hết. Nhật ký trong ảnh: "lượt dừng ở 172/1304: Đã tạm dừng", rồi lượt mới, "lượt dừng ở 192/1304: Đã huỷ": do bấm Tạm dừng rồi Huỷ (X bên phải), không phải lỗi tải.
**So với iOS** (`SavedPlaylist.swift`, `DownloadsView.swift`): iOS ghi danh sách lấy từ trang ra file trong máy (`Application Support/playlists/<sha>.m3u8`, xoá sau 1 tháng), xem và tải từ file đó, nên tải tiếp được sau khi đóng app; Android 15ba chỉ giữ trong bộ nhớ qua `LocalServer` (địa chỉ 127.0.0.1 mất khi đóng app). Mảnh thì cả hai đều xin thẳng máy chủ của trang. iOS: dòng đang tải hay tạm dừng có X "Bỏ tải" → hỏi "Bỏ tải “tên”? Phần đã tải sẽ bị xoá." (Bỏ tải / Để đó) rồi bỏ cả dòng; dòng xong không có X, có "Dọn danh sách".
**Đã làm:**
1. `WebBrowserActivity.where()`: danh sách giữ trên máy ghi "danh sách lấy từ trang · mảnh ở <máy chủ của mảnh>" ở mục tải, bảng chọn luồng và nhật ký (`DownloadService.logText`, `HlsGrab.safe` cho `file:`).
2. Như iOS: `savedList` ghi thêm danh sách vào `files/playlists/<băm>-<độ dài>.m3u8` (xoá file cũ hơn 1 tháng). Bấm Tải thì việc tải dùng `file:` đó (`startHls`); `HlsGrab.fetch` đọc được `file:`, file mất thì báo "Danh sách phim này không còn, anh mở lại trang để bắt lại". Xem phim vẫn qua `LocalServer` như 15ba.
3. Nút X như iOS: dòng đang tải/tạm dừng → đã tải được gì thì hỏi "Bỏ tải “tên”? Phần đã tải (… MB) sẽ bị xoá." (`ConfirmDialog`), đồng ý thì huỷ và bỏ dòng khỏi danh sách (`DownloadService.discard`, `Job.dropped`); chưa tải gì thì bỏ luôn. Dòng lỗi hoặc đã huỷ có X bên phải để xoá khỏi danh sách (`DownloadService.remove`, xoá cả nhật ký). Biểu tượng bên trái của dòng đã huỷ đổi từ X sang `ic_block`. Bấm vào dòng vẫn mở nhật ký.
- Bài thử: thêm W (danh sách `file:` đọc được, tải đủ phim, file mất thì báo mở lại trang): 45/45. Biên dịch không có lỗi mới. Chỉ điện thoại mới thấy: bảng hỏi, dòng biến mất sau khi bỏ.

### 15bd. Phát danh sách lấy từ trang bằng trình phát của app (26/12/2026 12:52–13:05; dựng ở `62161a2`)
**Sơn thử `3d90c90`:** bấm Xem trên luồng "danh sách lấy từ trang": VLC thoát luôn; ExoPlayer hiện độ dài 1:59:04 (đọc được danh sách từ 127.0.0.1) rồi báo `ERROR_CODE_IO_NETWORK_CONNECTION_FAILED`, tức không nối được tới máy chủ của mảnh.
**Nguyên nhân:** tải về xin mảnh qua máy chủ tách gói của app (`WebFrag.forDownloads`, cùng DNS riêng) nên qua được chặn của nhà mạng; trình phát thì đi thẳng (`DefaultHttpDataSource` của ExoPlayer, VLC tự xin). Máy chủ của mảnh bị chặn theo tên trên điện thoại Sơn, nên trình phát không nối được. VLC còn không đọc được mảnh có đầu hình giả phía trước, và khi lỗi thì không thử `HlsProxy` cũng không chuyển ExoPlayer vì địa chỉ là 127.0.0.1 (đoán là VLC hết phim ngay nên đóng; chưa xem nhật ký văng). iOS đưa mọi phim HLS qua `HLSProxy` của nó.
**Đã làm:**
1. `HlsProxy.net()`: xin danh sách, khoá và mảnh với tên trang (Referer, Origin), UA, cookie, Accept */*; qua máy chủ tách gói khi bật (như tải về), đường còn lại (đi thẳng) là cách thứ hai, có kiểu không tên trang (`HlsGrab.anyWay`, nhớ cách đã được trong `WAYS`, dùng chung với tải về).
2. `WebBrowserActivity.pageList(u)`: luồng là danh sách lấy từ trang. VLC (`start`) và ExoPlayer (`start`) gặp luồng này thì mở qua `HlsProxy.wrap` ngay từ đầu (như iOS); ExoPlayer nếu wrap lỗi thì phát thẳng như cũ. VLC: lỗi thì vẫn được thử `HlsProxy` và chuyển ExoPlayer với danh sách lấy từ trang.
3. Cookie cho danh sách lấy từ trang: lấy cookie trình duyệt của máy chủ mảnh (trước đây để trống).
- Bài thử 45/45 (đường phát chỉ thử được trên điện thoại). Biên dịch không có lỗi mới. Cần Sơn thử: Xem bằng VLC và ExoPlayer; nếu VLC vẫn văng thì gửi "Log lỗi gần nhất".

### 15be. VLC treo với link lấy từ trang (26/12/2026 13:13–13:25; dựng ở `fd81351`)
**Sơn thử `62161a2` trên 4G:** ExoPlayer phát link lấy từ trang bình thường (qua `HlsProxy`, 15bd). VLC chưa phát được phút nào; thoát ra thì app bị đóng vì treo. Nhật ký ANR: luồng chính ở `VlcPlayerActivity.release` (từ `onStop`) → `MediaPlayer.stop` → `input_Close` chờ luồng đọc của VLC; luồng phục vụ của `LocalServer` chờ khoá của mảnh trong `HlsProxy.load`, khoá do luồng khác đang tải đúng mảnh đó giữ.
**Đoán nguyên nhân VLC không phát (chưa kiểm được):** VLC là trình phát đầu tiên xin mảnh của phim này. Mỗi mảnh `HlsGrab.anyWay` thử lần lượt 4 cách (có/không tên trang × qua tách gói/đi thẳng), mỗi cách đứt kết nối thì thử lại 3 lần, mỗi lần chờ nối tới 15 s: nếu đường tách gói không tới được máy chủ mảnh trên 4G thì mất cả phút mới tới cách đi thẳng. ExoPlayer chạy sau, khi `WAYS` đã nhớ cách được, nên nhanh.
**Đã làm:**
1. `VlcPlayerActivity.release`: gỡ khung hình trên luồng chính, còn `stop()`/`release()` của VLC và LibVLC chạy trên một luồng riêng (`STOPPER`), không còn treo app khi đóng.
2. `HlsGrab.Net.tries()` (mặc định 3; `HlsProxy` = 1) và `HlsProxy`: chờ nối 8 s, đọc 20 s. `anyWay`: một đường không tới được máy chủ thì bỏ luôn cách không tên trang của đường đó (đứt kết nối không do tên trang); áp cho cả tải về.
3. `HlsProxy.stop()` khi đóng trình phát (VLC, ExoPlayer) có dùng `HlsProxy`: mảnh mới không tải nữa; `wrap` mới cũng dừng phim cũ.
- Bài thử 45/45. Biên dịch không có lỗi mới. Cần Sơn thử lại VLC; nếu vẫn không phát thì gửi "Log lỗi gần nhất".

### 15bf. "Nhật ký mạng" (26/12/2026 13:18–13:35; Sơn: "Thêm vào"; dựng ở `fd81351`)
Sơn hỏi có xem được nhật ký mạng không. Trước đây app chỉ có nhật ký từng lượt tải và log lỗi. Thêm `NetLog`: file `files/netlog/net.txt` (qua `DlLog`, tối đa 96 KB, giữ 64 KB mới nhất), mở ở Cài đặt → Ứng dụng → "Nhật ký mạng", có Sao chép và Xoá. Chỉ ghi tên máy chủ và tên file (`HlsGrab.safe`), không cookie, không phần sau dấu ?, không link đầy đủ.
- Trình duyệt (`TabClient`): trang tải xong sau bao lâu, lỗi trang chính (vd. hết giờ chờ) sau bao lâu, mã HTTP lỗi của trang chính; kèm đi qua tách gói hay thẳng, có DNS riêng không.
- Tách gói (`WebFrag.serve`): mỗi máy chủ không nối được (DNS máy hay riêng, bao lâu); nối được thì ghi 1 dòng mỗi 5 phút cho mỗi máy chủ (kèm IP), để khỏi tràn.
- Trình phát (`HlsProxy`): mở danh sách (bao lâu, lỗi gì), từng mảnh: dung lượng, bao lâu, cách nào được (có/không tên trang, qua tách gói/đi thẳng), các cách hỏng (dòng của `HlsGrab.anyWay`), mảnh không lấy được.
- Biên dịch không có lỗi mới; bài thử 45/45.

### 15bg. Nhật ký mạng: đo đúng giờ trang, đường tách gói không nhận được gì (26/12/2026 13:35–13:45; dựng ở `fe437f4`)
**Nhật ký Sơn gửi (Wi‑Fi, `fd81351`):** 13:34:53 tách gói nối được máy chủ của trang trong 515 ms (DNS riêng, IP của một mạng phân phối); 13:35:23 trang lỗi ERR_TIMED_OUT "sau 3 ms", cùng giây "tải xong 15 ms".
**Đọc:** `loadStart` đặt ở `onPageStarted`, mà WebView (Chromium) chỉ gọi hàm này khi trang đã về, kể cả trang lỗi, nên "3 ms" là đo sai. Từ lúc nối được tới lúc báo lỗi là 30 s: kết nối tới máy chủ được nhưng không có trả lời (bắt tay TLS treo). Có thể là chặn sau khi nối (nhà mạng hoặc phía trang) hoặc mạng Wi‑Fi trục trặc; **chưa rõ**. 13:54: trình duyệt của app readerPM iOS cũng không vào được Google, cả trên 4G (kênh iOS đang xem). Bản có 15bg ghi số byte gửi/nhận sẽ giúp phân biệt. "tải xong 15 ms" là trang lỗi của WebView.
**Đã làm:**
1. `TabClient.shouldInterceptRequest`: yêu cầu trang chính thì đặt `loadStart` (lúc gửi); `onPageStarted` chỉ đặt khi chưa có.
3. `NetLog.add`: mỗi dòng mở đầu bằng loại mạng đang dùng ([Wi-Fi], [4G/5G], kèm VPN nếu có), vì Sơn gửi nhật ký trộn dòng Wi‑Fi và 4G (dòng 13:36:19 "tải xong 2788 ms" là lúc đã sang 4G).
2. `WebFrag.serve`/`pipe`: đếm byte mỗi chiều; đường nào đóng mà không nhận được byte nào thì ghi "tách gói: <máy chủ> nối được nhưng không nhận được gì trong N s (đã gửi X B, kiểu <cách tách>)".
- 13:39 Sơn thử "Tách tên trang thành nhiều gói nhỏ" trên Wi‑Fi: vẫn không vào. 13:54: trình duyệt của app readerPM iOS cũng không vào được Google, cả trên 4G (việc của kênh iOS). Nguyên nhân Android không vào trang trên Wi‑Fi **chưa rõ** (không phải kiểu tách gói). Không đổi mặc định tách gói. Lời đề nghị cũ: trên Wi‑Fi đổi "Cách tách gói" (Cài đặt hoặc bảng Chặn quảng cáo trong trình duyệt) sang "Tách tên trang thành nhiều gói nhỏ" hoặc kiểu khác rồi thử lại; được thì là nhà mạng lọc kiểu mới.
- Biên dịch không có lỗi mới.

### 15bh. Bộ chuyển của trình phát lấy nhiều mảnh cùng lúc (26/12/2026 13:38–13:50; dựng ở `fe437f4`)
**Nhật ký mạng Sơn gửi (4G, `fd81351`):** mở danh sách lấy từ trang 5 ms; tách gói nối máy chủ mảnh 527 ms; mảnh 0 131 KB trong 2,1 s, mảnh 1 531 KB trong 8,4 s, mảnh 2 1.446 KB trong 21,7 s (có Referer, qua tách gói). Cả ba đều khoảng 65 KB/s: mỗi kết nối chỉ được chừng đó (do máy chủ hoặc nhà mạng), không phải mảnh chậm dần. Một mảnh ~6 s phim nặng ~1,4 MB, cần ~240 KB/s, nên một kết nối một lúc không đủ. Tải về được vì chạy 8 kết nối cùng lúc. Chưa rõ lần này là VLC hay ExoPlayer (đã hỏi Sơn).
**Đã làm (`HlsProxy`):** lấy trước 5 mảnh cùng lúc (`AHEAD_PIECES`, 5 luồng; trước là 2 mảnh, 3 luồng), xin ngay khi trình phát hỏi một mảnh (trước là chờ mảnh đó về mới xin tiếp); giữ 16 mảnh trên đĩa (trước 10); mảnh lấy trước không còn gần chỗ đang xem (tua) thì bỏ (`Film.at`). Ít hơn 8 kết nối của tải về để khỏi hỏi trang quá dồn.
- 13:50 Sơn: lần chậm đó là **VLC**; ExoPlayer cùng link phát được. Khác nhau: VLC chờ đủ `network-caching` mới phát, mức đệm mặc định "Lớn" = 20 s phim (`vlcCaching`), ExoPlayer chỉ chờ ~2,5 s. Ở ~65 KB/s một kết nối, 20 s phim (~4 mảnh) mất hơn 1 phút. Sửa: `vlcCaching()` = 3 s khi phim đi qua `HlsProxy` (`webUrl != null`), và bỏ `prefetch-buffer-size` của VLC lúc đó (`HlsProxy` đã lấy trước).
- Bài thử 45/45; biên dịch không lỗi mới.

### 15bi. Tách gói tự đổi kiểu khi máy chủ im lặng (26/12/2026 13:55–14:10; Sơn: "Làm đi"; dựng ở `fe437f4`)
**Bối cảnh:** trên Wi‑Fi, Android nối được máy chủ của trang (0,5 s, DNS riêng chạy đúng) nhưng sau lời chào đã tách gói thì không nhận được gì, 30 s sau trang báo hết giờ; trên 4G thì qua. Đổi tay sang "nhiều gói nhỏ" cũng không qua. Safari trên iPhone vào Google bình thường (mạng ổn). Đoán: nhà mạng Wi‑Fi (khác nhà mạng 4G) lọc được kiểu tách. Trước đây tách gói không có đường lui, cứ chờ tới khi trình duyệt bỏ.
**Đã làm (`WebFrag`):**
1. `readHello`: đọc trọn bản ghi TLS đầu (ClientHello) của trình duyệt và giữ lại; `writeHello(out, rec, mode)` gửi theo kiểu `both/tcp/tls/many` hoặc `plain` (không tách). Thay `sendFirst`.
2. `greet`: gửi lời chào theo kiểu đầu, chờ byte trả lời đầu tiên tối đa `quietMs` = 6 s; im lặng, đóng ngay hoặc đứt thì đóng kết nối đó, nối lại máy chủ và gửi cùng lời chào bằng kiểu kế tiếp (`order`: kiểu đã nhớ, kiểu đang chọn trong Cài đặt, các kiểu còn lại, cuối cùng `plain`). Có trả lời thì chuyển byte đầu cho trình duyệt rồi chạy như cũ. Lời chào không phải TLS thì gửi đi ngay, không chờ.
3. Kiểu được nhớ trong `WORKED` theo "máy chủ|loại mạng" (wifi/mobile, `netKind`), chỉ trong lúc app chạy; Nhật ký mạng ghi từng kiểu không trả lời và kiểu được.
4. Bỏ dòng "nối được nhưng không nhận được gì" của 15bg (nay `greet` ghi rõ từng kiểu).
- 5 kiểu × 6 s = 30 s, vừa thời gian trình duyệt chờ một trang; lần sau dùng ngay kiểu đã được.
- Bài thử mới `tools/tests/frag/run.sh` (cần `ANDROID_JAR`, dùng stub cho androidx/Prefs/WebDoh/NetLog/App): máy chủ giả im lặng lần 1 → nối lại kiểu khác, trình duyệt nhận được trả lời; nhật ký đúng; lần sau 1 kết nối; không phải TLS thì không chờ; thứ tự kiểu: 5/5. Bài thử HLS 45/45. Biên dịch không có lỗi mới.

### 15bj. Nhật ký mạng: byte nhận/gửi mỗi đường, lần app tự tải trang, giờ theo địa chỉ (26/12/2026 14:20–14:30; dựng ở `54b04af`)
**Nhật ký Sơn gửi (`fe437f4`):** [Wi‑Fi] tách gói nối được máy chủ trang 449 ms; kiểu "many" (Sơn chọn tay lúc thử 13:39, nên được thử trước) bị reset ngay sau lời chào; app đổi sang "both" thì máy chủ trả lời và app nhớ "both"; 60 s sau trang lỗi ERR_TIMED_OUT "sau 24 ms". [4G] trang về sau 14 s. Mỗi dòng tách gói xuất hiện 2 lần cùng giây.
**Đọc:** (1) Lời chào qua được ("both"), vậy chặn theo tên đã vượt; nhưng sau đó trang không về: hoặc gói lớn của máy chủ (chứng chỉ, nội dung) bị mất trên đường Wi‑Fi, hoặc nhà mạng cắt sau. Chưa đủ số liệu để biết. (2) Hai kết nối cùng lúc: trang có DNS riêng thì `WebDoh.fetch` (OkHttp, qua tách gói) tự tải trang chính trong `shouldInterceptRequest`, lỗi thì trả null để WebView tự tải lại; nên một lần mở trang có thể chờ OkHttp (đọc tối đa 30 s) rồi WebView thêm lần nữa ≈ 60 s. (3) "24 ms" do `loadStart` dùng chung: `onPageFinished` của trang lỗi trước xoá mốc vừa đặt.
**Đã làm:**
1. `WebFrag.serve`: đếm byte cả lời chào (`greet` cộng byte trả lời đầu); khi đường đóng ghi "đường tới <máy chủ> đóng sau N s, nhận X, gửi Y"; nhận < 16 KB mà kéo dài > 20 s thì luôn ghi kèm "gói của máy chủ có thể bị mất dọc đường", còn lại 1 dòng/5 phút mỗi máy chủ.
2. `WebDoh.fetch`: trang chính app tự tải ghi "trả <mã> sau … ms" hoặc "không tải được sau N s: <lỗi>, để trình duyệt tự thử".
3. `Tab.starts` (theo địa chỉ) thay `loadStart`: lỗi/xong đo đúng từ lúc gửi yêu cầu của chính địa chỉ đó; dòng "tải xong" đổi thành "xong sau …".
- Bài thử tách gói 5/5 (đổi chữ ký `greet`), biên dịch không lỗi mới. Cần Sơn thử lại trên Wi‑Fi rồi gửi nhật ký để biết đường nhận được bao nhiêu.

### 15bk. Tách gói chấm kiểu theo cả kết nối; thêm kiểu có nghỉ (26/12/2026 14:54–15:05; Sơn: "Làm đi"; dựng ở `e2d3865`)
**Bối cảnh:** nhật ký Wi‑Fi 14:50 (`54b04af`): "many" bị reset ngay; "both" nhận 1–3 KB trả lời của máy chủ rồi đường bị đóng (app tự tải: SSLHandshakeException connection closed) hoặc im 30 s; trình duyệt chỉ gửi đúng lời chào (517 B) rồi không gửi thêm gì. 4G cùng mã qua được. Đoán: máy lọc của nhà mạng Wi‑Fi ghép lại lời chào đã tách, nhận ra tên trang chậm một nhịp rồi chặn. 15bi coi "có trả lời đầu" là được nên nhớ nhầm "both".
**Đã làm (`WebFrag`):**
1. `greet` báo kiểu đã dùng (`used[0]`). Khi đường đóng, nếu trình duyệt chưa gửi thêm byte nào sau lời chào (`sent <= hello.length`) mà máy chủ đã trả lời ít nhiều, thì bắt tay bị cắt: `cutBeforeHandshake` ghi kiểu đó vào `BAD` (theo "máy chủ|loại mạng"), bỏ khỏi `WORKED`, ghi Nhật ký mạng "bị cắt giữa lúc bắt tay khi tách kiểu …: lần sau trên mạng này thử kiểu khác".
2. `order(chosen, remembered, bad)`: bỏ qua kiểu trong `BAD`; kiểu nào cũng bị cắt thì xoá `BAD` và thử lại hết.
3. Hai kiểu mới, cũng chọn được ở Cài đặt → Cách tách gói: `slow` = như "both" (2 bản ghi TLS, 2 gói TCP) nghỉ 0,3 s giữa hai phần; `slow2` = 1 bản ghi chia 3 gói TCP (đầu bản ghi, tới giữa tên trang, phần còn lại), nghỉ 0,5 s giữa mỗi phần. Thứ tự thử: kiểu đã nhớ, kiểu chọn trong Cài đặt, both, tcp, tls, many, slow, slow2, rồi không tách.
- Có thể không kiểu nào qua được nếu máy lọc đủ mạnh; khi đó trên Wi‑Fi chỉ còn 4G hoặc VPN.
- Bài thử tách gói 7/7 (thêm: bỏ qua kiểu bị cắt; cắt hết thì thử lại tất cả). Biên dịch không lỗi mới.

### 15bl. Trang bị cắt với mọi kiểu tách thì tự đi thẳng (26/12/2026 17:23–17:40; Sơn: "Làm đi"; dựng ở `1096fa9`)
**Bối cảnh:** nhật ký 17:12 trên `e2d3865` (Wi‑Fi): cả 6 kiểu tách và "plain" qua proxy đều bị reset hoặc cắt giữa lúc bắt tay. 17:21 Sơn tắt tách gói thì trang vào được trên Wi‑Fi sau 1,7 s (đi thẳng). Đoán: WebView tự kết nối thì dùng được ECH (Cloudflare giấu tên trang) hoặc HTTP/3 (QUIC); qua proxy CONNECT thì Chromium gửi lời chào thường lộ tên trang và không dùng QUIC. OkHttp (app tự tải trang) cũng bị reset vì cùng lý do.
**Đã làm:**
1. `WebFrag.FAILED` ("máy chủ|loại mạng" → các kiểu đã hỏng: reset/im/đóng sau lời chào trong `greet`, hoặc bị cắt giữa lúc bắt tay trong `cutBeforeHandshake`). Một đường bắt tay trọn vẹn (`sent > hello.length`) thì xoá. Khi đủ cả 6 kiểu và "plain": `goDirect` → `DIRECT` (lưu `SharedPreferences` "webfrag"/"direct", dạng `host|mạng=hạn`, hạn 7 ngày), xoá `BAD`/`WORKED` của khoá đó, ghi Nhật ký mạng "từ nay trang này đi thẳng trên mạng này", gọi lại `apply`.
2. `apply`: `ProxyConfig` thêm `addBypassRule(host)` cho mọi máy chủ đi thẳng của loại mạng hiện tại. `watchNetwork` (`registerDefaultNetworkCallback`) gọi lại `apply` khi đổi Wi‑Fi ↔ 4G.
3. `greet`: máy chủ đã đi thẳng mà vẫn tới proxy (trình duyệt chưa nhận quy tắc mới, hoặc tải phim của app) thì bỏ cuộc sau kiểu đầu (`return null`), đỡ mất ~15 s.
4. `WebBrowserActivity.onReceivedError` (khung chính): `WebFrag.takeReload(host)` cho tải lại tối đa 2 lần trong 15 s đầu sau khi chuyển (Toast "… bị cắt khi tách gói trên mạng này, đang tải lại đi thẳng…"); sau 15 s mà đi thẳng vẫn lỗi thì `directFailed` bỏ đi thẳng, lần sau quay lại tách gói.
5. `shouldInterceptRequest`: máy chủ đi thẳng thì không dùng `WebDoh.fetch` (app tự tải qua proxy sẽ hỏng). `route()` ghi "đi thẳng" cho máy chủ đó. `WebFrag.status` (bảng Chặn quảng cáo) thêm "· N trang đi thẳng vì bị cắt với mọi kiểu".
- Chưa có nút xoá danh sách đi thẳng trong Cài đặt (`WebFrag.clearDirect()` có sẵn); tự hết sau 7 ngày hoặc khi đi thẳng lỗi.
- Phần tải/phát phim của trang đó trên Wi‑Fi chưa rõ: `HlsProxy`/tải về vẫn thử đường tách gói trước (giờ bỏ cuộc nhanh) rồi đi thẳng bằng OkHttp; nếu máy chủ phim cũng bị chặn kiểu này thì có thể vẫn lỗi.
- Bài thử tách gói 13/13 (thêm 6: thiếu "plain" chưa đi thẳng; đủ thì đi thẳng; tải lại tối đa 2 lần; lỗi ngay sau khi chuyển vẫn giữ; trang khác không đổi; máy chủ reset mọi kiểu → `greet` bỏ cuộc và đi thẳng). HLS 45/45. Biên dịch không lỗi mới (thêm 1 lỗi thiếu `androidx.webkit` như cũ ở máy biên dịch thử).


### 15bm. Trang bị cắt với mọi kiểu tách thì tải qua HTTP/3 bằng Cronet (26/12/2026 17:48–18:00; Sơn: "Làm đi"; dựng ở `1e3d68c`)
**Bối cảnh:** trên Wi‑Fi nhà Sơn, trang bị cắt với mọi kiểu tách và cả khi đi thẳng (15bl, 17:35–17:38), nhưng Chrome và Iceraven vào được; Chrome tắt DNS bảo mật vẫn vào, **tắt "Experimental QUIC protocol" thì không vào được** (17:47). Vậy bộ lọc chỉ đọc TLS trên TCP; HTTP/3 (QUIC, UDP) qua được. WebView không tự đi HTTP/3 được: nó biết máy chủ có HTTP/3 (Alt-Svc) từ một kết nối TCP trước, mà kết nối đó bị cắt.
**Đã làm:**
1. `app/build.gradle`: thêm `org.chromium.net:cronet-embedded:119.6045.31` (ở Google Maven; không có trên Maven Central). APK +2,9 MB. `gradle.properties`: `android.uniquePackageNames=false` (3 gói của Cronet 119 cùng namespace `org.chromium.net`, AGP 9 báo lỗi).
2. File mới `WebQuic.java`: mỗi máy chủ một `CronetEngine` (QUIC, HTTP/2, brotli, `addQuicHint(host, 443, 443)` vì gợi ý chỉ đặt được lúc dựng engine). `wants(req)`: https, GET/HEAD, `WebFrag.direct(host)`. `fetch`: `engine.openConnection(url)` (HttpURLConnection của Cronet), không tự theo chuyển hướng, chép header của WebView (bỏ accept-encoding, cookie, host, connection), gửi cookie của `CookieManager`, nhận `Set-Cookie`; chuyển hướng ở khung chính thì trả trang nhỏ `location.replace` như `WebDoh`; mã ≥ 400 đọc `getErrorStream`. Lỗi thì trả null (WebView tự thử). Nhật ký mạng: "trang (qua HTTP/3): host trả N sau … ms" hoặc "không tải được sau …". Cronet không mở được thì ghi "HTTP/3: không mở được bộ máy Cronet" và thôi dùng.
3. `WebBrowserActivity.shouldInterceptRequest`: cả khung chính và file của trang, nếu `WebQuic.wants(req)` thì `viaQuic` (trước `WebDoh`). Vẫn bắt link phim như cũ (phát hiện chạy trước). `route()` ghi "đi thẳng, HTTP/3".
- Giới hạn: POST (đăng nhập, biểu mẫu) và WebSocket không qua đây; tải/phát phim (`HlsProxy`, tải về) chưa dùng HTTP/3; nếu nhà mạng chặn cả QUIC thì hết tác dụng. Lần đầu trên một mạng vẫn phải qua 15bl (thử hết kiểu tách, lỗi 1–2 lần) rồi mới chuyển.
- Không có bài thử chạy được cho Cronet ở máy biên dịch thử (cần thư viện thật); biên dịch với stub `CronetEngine` không lỗi mới.


### 15bn. Nhật ký mạng ghi file con của trang (26/12/2026 18:02–18:10; Sơn: "Làm đi"; dựng ở `56ce564`)
**Bối cảnh:** bản `1e3d68c` trên Wi‑Fi: trang chính qua HTTP/3 trả 200, trang hiện, nhưng nút Play của trình phát trên trang không chạy và app không bắt được link. Nhật ký chỉ ghi trang chính, nên không biết file con nào hỏng.
**Đã làm (chỉ thêm ghi nhật ký, không đổi cách tải):**
1. `WebBrowserActivity.subLog`: `onReceivedError` và `onReceivedHttpError` của file con (không phải khung chính) ghi "file con: máy chủ/đường dẫn (lấy | gửi POST…) lỗi … / trả NNN (đường đi)". Cùng máy chủ + kiểu + lỗi chỉ ghi 1 lần mỗi 5 phút (`NetLog.now`). Đường dẫn cắt ở 50 ký tự, bỏ phần sau dấu `?`.
2. `shouldInterceptRequest`: yêu cầu gửi dữ liệu (không phải GET/HEAD) tới máy chủ đã đi thẳng ghi "trang gửi dữ liệu (POST), không qua HTTP/3 được, đi đường thường (có thể bị cắt)" (1 lần mỗi 5 phút mỗi máy chủ).
3. `WebQuic`: file con qua HTTP/3 đếm theo máy chủ và mã ("mã 200", "lỗi IOException"…), ghi gộp mỗi ~10 s: "file con qua HTTP/3: máy chủ N file (mã 200 × a, …)"; lỗi thì thêm 1 dòng có đường dẫn (1 lần mỗi 5 phút mỗi loại lỗi).
- Biên dịch không lỗi mới. Quảng cáo bị chặn trả 200 rỗng nên không làm đầy nhật ký.


### 15bo. Trang bị chặn gửi dữ liệu qua HTTP/3; file con theo chuyển hướng (26/12/2026 18:10–18:30; Sơn: "Làm đi"; dựng ở `b96d880`)
**Bối cảnh:** nhật ký 18:08 (`56ce564`, Wi‑Fi, bấm Play): 36 file con qua HTTP/3 được, nhưng trang gửi POST lên máy chủ chính để xin link phim đi đường thường (WebView không đưa thân yêu cầu cho `shouldInterceptRequest`) và bị reset. 5 file trả 302 bị `WebQuic` đổi thành 200 rỗng.
**Đã làm:**
1. File mới `app/src/main/assets/quicsend.js`: bọc `window.fetch` và `XMLHttpRequest` (open/setRequestHeader/send). Yêu cầu không phải GET/HEAD tới chính máy chủ của khung (https, cùng host) thì dựng `Request` để lấy thân (`arrayBuffer`, kể cả FormData/URLSearchParams) và header, gọi `__rpm.quicSend(KEY, id, …)`, rồi hỏi `__rpm.quicTake(KEY, id)` mỗi 40 ms (tối đa 120 s; hỏi vòng vì khung con không nhận được `evaluateJavascript`). fetch trả `Response` dựng lại; XHR gán `readyState/status/response/responseText/responseURL`, `getResponseHeader`, `getAllResponseHeaders` rồi phát `readystatechange`, `load`, `loadend` (lỗi: `error`). XHR đồng bộ và yêu cầu tới máy chủ khác đi như cũ.
2. `WebBrowserActivity.quicScript(tab, host)`: `addDocumentStartJavaScript` chỉ cho gốc `https://host` (máy chủ đã đi thẳng), thay `%KEY%` bằng `WebQuic.KEY` (ngẫu nhiên mỗi lần mở app) để khung của trang khác không dùng được cầu. Gọi khi tạo tab (mọi máy chủ đi thẳng trên mạng hiện tại, `WebFrag.directHostsNow()`), khi tải lại sau lúc chuyển đi thẳng, và khi khung chính đi HTTP/3 (lần đó có thể muộn, có từ lần tải sau).
3. `Bridge.quicSend/quicTake` → `WebQuic.send/take`: kiểm khoá, phương thức `[A-Z]{3,10}` không phải GET/HEAD, https, `WebFrag.direct(host)`, thân ≤ 20 MB; gửi trên 4 luồng bằng `HttpURLConnection` của Cronet (theo chuyển hướng, cookie của `CookieManager`, thêm Origin, Referer = trang, User-Agent), nhận `Set-Cookie`, trả JSON `{s, t, h, u, b (base64)}` hoặc `{e:1}`; kết quả giữ tối đa 2 phút. Nhật ký mạng: "gửi dữ liệu qua HTTP/3: máy chủ/đường dẫn (POST) trả N sau … ms, … B" hoặc lỗi.
4. `WebQuic.fetch`: file con `setInstanceFollowRedirects(true)`; khung chính vẫn không theo (trả trang nhỏ `location.replace`).
- Thử bằng node: bọc fetch gửi đúng khoá, phương thức, địa chỉ, thân, header; trả JSON đúng; GET và máy chủ khác đi như cũ. Phần XHR chưa thử được ngoài máy. Biên dịch: thêm 1 lỗi thiếu `WebViewCompat` của máy biên dịch thử (stub androidx), không có lỗi thật mới.
- Giới hạn: biểu mẫu gửi bằng chuyển trang (form submit), `sendBeacon`, WebSocket chưa qua đây; nếu trình phát lấy phim từ máy chủ khác cũng bị chặn thì cần thêm bước.


### 15bp. Trang tự gửi khi app không gửi qua HTTP/3 (26/12/2026 18:32–18:40; Sơn: "Làm đi"; vào 4.9 `2d781a8`)
**Bối cảnh:** 18:26 Sơn sang 4G thì nút Play trang phim không chạy. `quicsend.js` gắn vào WebView lúc ở Wi‑Fi (máy chủ đi thẳng ở đó) vẫn còn trên 4G; `WebQuic.send` thấy máy chủ không đi thẳng trên mạng di động nên trả "0", mà mã lại trả lỗi `Failed to fetch` cho trang. Đóng app mở lại thì hết (khi tạo tab chỉ gắn cho máy chủ đi thẳng của mạng hiện tại).
**Đã làm:**
1. `Bridge.quicOk(key, url)` → `WebQuic.allowed(url)`: "1" chỉ khi https và `WebFrag.direct(host)` trên mạng hiện tại.
2. `quicsend.js`: fetch lấy phương thức và địa chỉ trước (không đọc thân), hỏi `quicOk`; không được thì gọi `fetch` gốc nguyên vẹn. XHR hỏi `quicOk` ở `open`; không được thì không bọc. Nếu đã đọc thân mà `quicSend` vẫn trả "0" (mạng vừa đổi): fetch gọi lại bản gốc (trừ khi đầu vào là `Request`, thân đã bị đọc), XHR gọi `send` gốc với thân cũ.
- Thử bằng node: lúc cho phép đi HTTP/3 → qua app; lúc không → `fetch` gốc được gọi đúng 1 lần, cả với `Request`. Biên dịch không lỗi mới.

### 15bq. Ô kiểm tra Cloudflare báo "Trình duyệt không được hỗ trợ" (28/12/2026 05:46, bản 4.9; đã sửa, dựng bản thử 28/12)
**Sơn báo (ảnh):** trên Wi-Fi, một trang hiện ô Cloudflare với chữ đó; trình duyệt khác vào bình thường.
**Đã thấy trong mã (chưa chứng minh trên máy là nguyên nhân):**
1. `capture.js` (15ba, có từ 4.9, 4.8.2 không có) chèn vào MỌI khung, kể cả khung `challenges.cloudflare.com`, và thay `fetch`, `XMLHttpRequest.open`, `Worker`, `URL.createObjectURL`. Chạy thử bằng node: cả 4 hàm không còn là bản gốc. Tài liệu Cloudflare dặn không sửa hành vi gốc của trình duyệt. Nghi nhiều nhất.
2. `rpm/adblock.js`, `HELPER_JS` và chặn quảng cáo cũng không chừa khung này.
3. Khung này có thể do app tự tải hộ (`viaDoh` khi bật DNS riêng cho mọi trang, `viaQuic`) thay vì trình duyệt.
4. `mobileUa` bỏ dấu WebView trong tên trình duyệt, có từ trước 4.8.2; tên này có thể không khớp phần còn lại WebView tự khai.
**05:54 Sơn thử:** bản cũ vào bình thường; bỏ hết danh sách lọc vẫn lỗi; trang kiểm tra của Cloudflare cũng báo "Unsupported Environment", ghi rõ không phải do tên trình duyệt.
**Đã làm:** `WebBrowserActivity.notInCheck` bọc mọi mã app chèn: không chạy trong `*.challenges.cloudflare.com`, khung con không địa chỉ của nó, và `/cdn-cgi/challenge-platform/`; `isCheck`: không chặn quảng cáo với yêu cầu tới đó. Tải hộ (DNS riêng, HTTP/3) và tên trình duyệt GIỮ như cũ. Trang chính chứa ô vẫn có mã của app (để bắt link).
**Bài thử:** `NODE_PATH=/opt/npm-tools/node_modules node tools/tests/capture/frames.js` (Chrome thật, 8 khung + bắt link) đạt hết; chạy với `OLD=1` (như 4.9) thì khung Cloudflare có mã của app. Chưa thử được với Cloudflare thật (máy làm việc không vào được).
**05:59 Sơn chọn "1" (thêm nút rồi dựng):** ⋮ → "Mở lại kiểu nguyên bản" (`Tab.plain`, `setPlain`): WebView mới, không chèn mã, không cầu `__rpm`, không chặn quảng cáo, tên WebView thật (`uaOf`; đang bật "cho máy tính" thì vẫn tên máy tính); tải lại trang, mất lịch sử lùi của thẻ. Theo từng thẻ, không lưu qua lần mở app sau. Bắt link theo đuôi địa chỉ và chặn cửa sổ bật lên vẫn chạy.
**Đề xuất ban đầu:** chừa hẳn `challenges.cloudflare.com` (không chèn mã, không chặn, không tải hộ); trang có ô này thì có lựa chọn mở lại không chèn mã, tên trình duyệt thật. Người dùng vẫn tự bấm ô. KHÔNG tự giải ô, KHÔNG giả dấu vết trình duyệt khác.

### 15br. Xem dự án WhisperJAV (28/12/2026 06:10, Sơn gửi link; CHƯA làm, chờ Sơn chọn)
Sơn đã chọn "hướng 2": gom thêm rồi phát hành một lần (VLC tự sang tập kế; bảng tên riêng cho Hy-MT3; phim web lỗi VLC thì sang ExoPlayer; 15bq đã xong).
`meizhong986/WhisperJAV` (MIT, Python, máy tính): bộ làm phụ đề tiếng Nhật, không nhúng nguyên vào app được. Đọc mã ở `18d29a5`. Có thể mượn:
1. Dọn lặp (`modules/repetition_cleaner.py`): "ああああ" → "ああ", cụm lặp 3–4 lần gọn lại; dòng chỉ có tiếng thở/rên thì bỏ. `HeardText` của app chưa có.
2. Câu Nhật dài tối đa 4 s (họ đo trên 7 cảnh phim truyền hình, 305 câu: cuối câu khớp hơn 10–24%, chữ gần như không đổi; dưới 4 s thì hại chữ). App: `setMaxSpeechDuration(15f)`.
3. TEN VAD: sherpa-onnx 2.0.4 có sẵn `TenVadModelConfig`; mới là phương án, chưa đo.
4. WhisperSeg (`TransWithAI/Whisper-Vad-EncDec-ASMR-onnx`, MIT, ~119 MB, học ~500 giờ ASMR Nhật, hợp tiếng thì thầm): sherpa không chạy sẵn, phải tự tính mel và gọi ONNX Runtime; chưa đo tốc độ.
Không lấy: danh sách ~3.590 câu bịa tiếng Nhật (chủ yếu lỗi riêng của Whisper, app không dùng Whisper); nghe 2 lượt rồi ghép (quá nặng khi vừa xem vừa nghe).

### 15bs. Gom cho bản kế: dọn chữ Nhật, câu ngắn, tên riêng cho Hy-MT3, VLC sang bản kế (28/12/2026 06:13–06:45; Sơn duyệt danh sách; dựng bản thử 28/12)
1. **Dọn chữ** (`HeardText.tidy`): giữ 2 lần cho âm/cụm lặp nhiều lần. **Bỏ dòng chỉ có tiếng rên, thở** (`HeardText.sounds`, `Prefs.aiSkipSounds`, để sẵn BẬT): công tắc ở Cài đặt → Xem phim → Phụ đề → Phụ đề AI trên máy. "はい", "うん", "いい", "ええ", câu hỏi "え？" được giữ. Chỉ áp dụng cho phần nghe mới. Bài thử: `tools/tests/heard/T.java` (biên dịch cùng `HeardText.java`).
2. **Câu tiếng Nhật ngắn hơn** (`makeVad`, `fitVad`): khi biết phim là tiếng Nhật, bộ dò giọng đổi giới hạn 15 s → 4 s (mềm: quá 4 s thì nhận chỗ nghỉ ngắn hơn, không cắt giữa chữ). Đo 5 đoạn ReazonSpeech (50 s) bằng sherpa 2.0.4: câu dài nhất 12,1 → 6,8 s; Haas-ja sai 5,1% → 5,1%, SenseVoice 11,1% → 11,1%; 3 s thì xấu đi (6,6%, 14,6%). Mẫu nhỏ, là giọng đọc rõ, chưa phải phim.
3. **Bảng tên riêng cho Hy-MT3** (`NameList.terms`, mẫu thuật ngữ trong README Hy-MT3; chỉ tên có trong câu, tối đa 12). Thử bằng đúng tệp GGUF + llama.cpp b12939: không bảng đúng 1/8 tên, có bảng 8/8, số câu vẫn khớp (Trung, Nhật, Anh → Việt).
4. **VLC sang bản kế** (`offerNext`, `playNext`): như ExoPlayer, thẻ đếm 5 giây, chạm để phát ngay, vuốt để đóng. Mở trình phát mới, giữ Phụ đề AI, tốc độ, khung hình, hẹn giờ tắt. Chỉ phim PikPak có nhiều bản/tập trong Thư viện (như ExoPlayer; NAS chưa có ở cả hai).
5. **Phim web lỗi trên VLC → ExoPlayer: đã có từ 20/12** (`toExo`), mục "Việc còn mở" số 4 ghi nhầm. Chỉ thêm: VLC tự kết thúc khi chưa phát được giây nào cũng coi là lỗi (trước đó VLC thoát luôn). Hẹn giờ tắt của VLC không còn mất khi trình phát mở lại phim.
**Đã soát:** javac với lớp giả (bắt được 1 lỗi thứ tự khai báo, đã sửa). Chưa biên dịch bằng Android SDK, chưa thử trên máy.

### 15bt. SubtitleCat báo "chưa có phụ đề" dù trang có (28/12/2026 06:53, Sơn gửi video; dựng bản thử 28/12)
App 4.9 tìm "HMN-637" báo chưa có, trang web có 3 bản. `SubCat.search` chỉ nhận link có `/subs/` trong thuộc tính href; trang ghi `subs/…` (không có gạch chéo đầu) thì bỏ hết. (Chưa xem được HTML gốc của trang từ máy làm việc: đây là suy từ bài thử, mã cũ ra 0 bản đúng ở kiểu đó, 3 bản ở hai kiểu kia.)
Sửa: `results()` đọc địa chỉ đầy đủ (`absUrl`) theo mẫu `/subs/<số>/….html`, kiểu nào cũng nhận; trang nói có N bản mà app không đọc được thì báo đúng vậy, không báo "chưa có"; địa chỉ có chữ Hán được mã hoá; nhận mã `es-419`.
**Thêm ba việc (07:10 Sơn: "Ok dựng đi rồi build"):**
1. Danh sách kết quả ghi "Có/Chưa có tiếng Việt" và đưa bản có tiếng Việt lên đầu: đọc trước trang của tối đa 8 bản, 4 trang cùng lúc, chờ tối đa 12 s (`readLanguages`).
2. Trang chi tiết phim: "Dịch bằng Gemini/Groq" cả file (`online`): 40 câu/lượt, có bảng tên riêng, huỷ được; câu bị chặn hoặc hết lượt thì Google dịch phần đó và báo số câu. Dịch từ tiếng gốc của bản (Nhật, Trung…), không có thì từ tiếng Anh. Tên file có số của trang để hai bản không đè nhau.
3. Trong trình phát (VLC, ExoPlayer; cả phim web, phim trên máy): menu **AI → "Tìm trên SubtitleCat"**; VLC có thêm nút trong bảng Phụ đề. Mã lấy từ tên phim, sửa được (`SubCat.ask`, `findSub`, `addSub`). Chọn "Dịch bằng … khi xem" thì chạy "Dịch phụ đề có sẵn" (`catSub`). ExoPlayer mở lại phim đúng chỗ để nhận file mới. Phim không có trong Thư viện lưu phụ đề ở `cat_<mã>`.
Bảng Phụ đề của ExoPlayer là của media3, không thêm nút được nên chỉ có ở menu AI.

### 15bu. Kiểu chữ phụ đề (28/12/2026 07:26–07:45; Sơn duyệt mô phỏng, thêm đổ bóng, phông; dựng bản thử 28/12)
Sơn thử `0dc5c68`: "Tạm thời ok rồi", đang gom lỗi để dựng một lần. SubtitleCat hiện được ở cả VLC và ExoPlayer (ảnh).
"Chỉnh phụ đề" có thêm ô xem trước và mục **Kiểu chữ**, dùng chung mọi phim, cả hai trình phát: Màu (7), Phông (của máy + 5 phông có đủ chữ Việt ở `assets/fonts`, giấy phép OFL), Nét, Viền, Đổ bóng, Nền đen (0–100%). Mặc định: trắng, viền vừa, bóng nhẹ, KHÔNG nền.
- `SubText`: TextView tự vẽ viền + bóng. Dùng cho phụ đề AI, và cho phụ đề của phim/file trong ExoPlayer (`filmCues` lấy từ `onCues`); chữ có chỗ riêng trên hình hoặc phụ đề ảnh vẫn do `SubtitleView` vẽ (đã đặt cùng màu, viền, phông).
- VLC: `SubLook.vlc` thêm `--freetype-*` lúc mở; phim tự mở lại sau 1,5 s. Phông: VLC chỉ dùng của máy. Phụ đề .ass do libass vẽ, giữ kiểu riêng.
- Chưa đụng: trình phát thu nhỏ (`MiniPlayer`). Chưa biên dịch bằng Android SDK, chưa thử trên máy.

### 15bv. "Dịch phụ đề có sẵn" báo "Syntax error in regexp pattern" (28/12/2026 08:43, Sơn gửi ảnh, bản `6f7c417`; đã sửa, dựng bản thử 28/12)
`SubFile.clean` và `parseAss` có mẫu với dấu `}` không gạch chéo: Java trên máy tính nhận, Android (ICU) từ chối. Có từ 18/12 (`ade65ad`): từ đó "Dịch phụ đề có sẵn" (15m) và "Dịch bằng … khi xem" (15bt) hỏng với MỌI file phụ đề. Sửa 2 mẫu; rà 224 mẫu trong app, không còn chỗ nào. Thêm `python3 tools/tests/regex/check.py`, chạy trước mỗi lần dựng. Thử đọc .srt và .ass trên máy tính đạt.
**08:56 Sơn:** để gom lần sau dựng. Báo thêm: xem phim web thì bị, xem từ thư viện PikPak thì không. Đọc mã: mọi đường dịch trong trình phát đều qua `SubFile.load`, không phân biệt web hay PikPak; đường không dính là "Dịch bằng Gemini" ở trang chi tiết phim (`SubCat.online`), phụ đề tải sẵn, và máy tự nghe. **09:03 Sơn xác nhận:** phim PikPak cũng lỗi y vậy nếu dịch lúc đang xem. Đúng nguyên nhân trên, một chỗ sửa cho cả hai; bản sau thử lại cả hai loại phim.

### 15bw. SubtitleCat: ưu tiên tiếng Nhật → Trung → Anh cuối (28/12/2026 09:08, Sơn yêu cầu; dựng bản thử 28/12)
Phim có mã Nhật (`JavCode.find`): bản từ tiếng Nhật lên đầu (bản đầu ghi "Nên chọn để dịch"), rồi Trung, tiếng khác, Anh cuối; vẫn ghi có/chưa có tiếng Việt. Phim không có mã: giữ như cũ, bản có tiếng Việt lên đầu. Trong một bản: dịch từ tiếng gốc của bản đó, không có thì Nhật → Trung → Anh.

### 15bx. Mọi phụ đề về một thư mục `Download/readerPM/Phu de` (28/12/2026 09:26, Sơn yêu cầu: không để trong Android/data, một thư mục, trình phát tự lấy; dựng bản thử 28/12)
Trước: `cache/subs/<phim>/` (trình dọn dẹp xoá được), `files/autosub/*.srt`, cạnh file phim. Nay tất cả qua `LocalSubs` (viết lại):
- **Thư mục:** thử ghi vào Tải xuống; máy không cho thì tạm để `files/subs` và chuyển sang khi ghi được. File cũ ở hai chỗ trên tự chuyển lúc mở app. `.srt` cạnh phim trên máy từ trước thì để yên. `files/autosub/*.json` (câu đã nghe, đã dịch dở) giữ chỗ cũ.
- **Tìm phụ đề của phim** (`fits`): theo ghi chú lúc lưu (prefs `sub_notes`), mã phim trong tên file, rồi tên phim. File Sơn tự chép vào cũng nhận. Tiếng Việt trước, rồi file mới nhất.
- **Trình phát** (`forPlayer`, gọi trong `onCreate` của VLC và ExoPlayer, và khi sang file kế): tự thêm tối đa 12 file, hiện file đầu; phim web, NAS, trên máy đều vậy. Chọn "Không dùng phụ đề" thì không tự lấy (`subsOff`).
- **Hết chồng chữ:** khi phụ đề AI hoặc bản dịch bắt đầu hiện thì phụ đề của trình phát ẩn đi, tắt AI thì hiện lại (`spuHidden`, `aiShown`).
- Cài đặt → Xem phim → Phụ đề → "Thư mục phụ đề": số file, chép đường dẫn, hoặc cấp quyền. Mục xoá trong Bộ nhớ đệm đổi lời nhắc.
- Mục 2 (nút Lưu ra Tải xuống) không cần nữa vì file đã nằm ở đó. Thử 16 trường hợp bằng file thật trên máy tính đạt. Chưa thử trên HarmonyOS.

### 15by. Bảng Phụ đề riêng, tách khỏi AI, so sánh hai bản (28/12/2026 09:36, Sơn yêu cầu, 09:53 duyệt mô phỏng và chọn "2": làm luôn, dựng chung; dựng bản thử 28/12)
Sơn: VLC chỉ hiện "Track 1, Track 2", không rõ tên; muốn so hai phụ đề; tách phụ đề thường khỏi phụ đề AI; thêm nút chọn phụ đề mở thư mục.
Đã xem: VLC có sẵn `btnSub`, nhưng cùng hình với `btnAi`. VLC tự đặt tên rãnh cho file gắn ngoài.
Đề xuất: hai trình phát dùng chung một bảng "Phụ đề" (nút CC) và menu "AI" riêng. **App tự vẽ mọi file .srt/.ass/.vtt** (`SubFile` đọc, `SubText` vẽ), không đưa vào VLC/ExoPlayer nữa: có tên thật, đổi bản ngay, hiện hai bản cùng lúc (A trắng, B vàng), VLC đổi được phông và kiểu ngay, ExoPlayer chỉnh sớm muộn được. Phụ đề nằm trong phim vẫn do trình phát vẽ, tên theo ngôn ngữ. "Mở thư mục phụ đề" mở danh sách mọi file trong `Phu de`. .ass mất vị trí và màu riêng khi app vẽ.
**Đã làm:** `SubDeck.java` (đọc, vẽ, bảng chọn, so sánh), dùng ở cả hai trình phát qua `SubDeck.Host`.
- File đọc được (.srt .ass .ssa .vtt) không còn đưa vào VLC (`addSlave`) hay ExoPlayer (`SubtitleConfiguration`). Loại khác (.sub, .sup) vẫn đưa cho trình phát.
- Khi file đang hiện: VLC `setSpuTrack(-1)` (`syncSpu`, nhớ rãnh cũ ở `spuHidden`), ExoPlayer tắt loại TEXT (`textOff`). Khi chữ AI hiện thì file ẩn (`aiWords` / `aiShown`). Chọn gì trong bảng Phụ đề thì AI tắt.
- VLC chỉ báo giờ 4 lần mỗi giây: ở giữa tự đếm theo tốc độ phát (`timeAt`, `timeWhen`).
- Nút: VLC `btnSub` đổi hình `ic_cc`; ExoPlayer ẩn nút CC của media3, đặt nút của app vào đúng chỗ (`ccButton`).
- So sánh: A màu đã chọn, B vàng (hoặc trắng nếu A vàng), nút "Đổi A / B". Sớm muộn lưu theo từng file, áp cho A.
- "Mở thư mục phụ đề": danh sách mọi file, có ô lọc, "File ở nơi khác…" thì chép vào thư mục. File tên không có mã được ghi nhớ cho phim đó (`LocalSubs.tie`).
- AI → "Dịch phụ đề đang xem": dịch đúng file đang hiện, không hỏi lại. SubtitleCat chuyển từ menu AI sang bảng Phụ đề.
- Thử trên máy tính: tìm câu theo giờ, tên file, tên rãnh (15/15). Chưa thử trên máy.

### 15bz. Cài đặt → Thư mục phụ đề: bấm là mở (28/12/2026 10:14, Sơn báo chỉ chép được đường dẫn; vào 4.9.1)
Mở bằng trình quản lý file của app (`LocalFilesActivity`, `dir`). Bấm hoặc giữ một file: Xem chữ, Đổi tên (`LocalSubs.rename`, giữ ghi nhớ phim), Gửi, Mở bằng app khác, Xoá. Chép đường dẫn chuyển vào ⋮. Chưa có quyền thì có thêm dòng "Cấp quyền đọc file". Sơn báo máy đã có quyền và thư mục nằm ở Tải xuống. Vào 4.9.1.

### 15ca. Xem QUAN-Transcribe-1.0 (29/12/2026 20:56, Sơn gửi link; CHƯA làm, chờ Sơn chọn)
`qnguyen3/QUAN-Transcribe` (đọc mã ở `88ddcd2`): chỉ nghe tiếng Việt, bộ âm thanh EmbeddingGemma 2 + CTC, 356 triệu tham số, chữ thường, không dấu câu, số viết bằng chữ. Trang mô hình: sai trung bình 6,87% trên 8 bộ thử, không so với Zipformer. Chỉ có bản PyTorch; trang không nhắc ONNX, sherpa-onnx, điện thoại. Trọng số cần tài khoản Hugging Face (máy làm việc không vào được trang đó).
Đánh giá: không giúp phim Nhật. Chỉ thay được Zipformer cho phim nói tiếng Việt. Muốn dùng phải tự chuyển ONNX, nén int8 (ước khoảng 350–400 MB) rồi bọc cho sherpa như Nano. Đề xuất: chưa làm; nếu Sơn hay xem phim tiếng Việt thì đo với Zipformer trên cùng đoạn tiếng trước.

### 15cb. So với bản iPhone (Bản 21, `2f5f1a1`), Sơn hỏi 30/12/2026 11:54; CHỈ ĐỌC MÃ, CHƯA LÀM, chờ Sơn chọn số
Sơn thử 30/12 11:51 (ghi ở HANDOFF iOS mục 57): PikPak nghe và dịch trên Android ra đúng từng chữ như app PikPak.
**Lỗi thấy khi đọc:** `AiSubtitle.addFinal` nối hai tin không chèn dấu cách ("này,người"). Khi sửa: chỉ chèn khi cả hai phía không phải chữ Nhật, Trung.
**Bộ lọc quảng cáo thiếu danh sách con:** `WebAdBlock.addList` bỏ mọi dòng bắt đầu bằng `!`, nên bỏ luôn `!#include`; `filters.txt` của uBlock trỏ tới 11 file con (kiểm 30/12 ở bản GitHub). iPhone cùng nguồn, ghép vào thì từ 77.743 lên 93.197 quy tắc. Khi sửa: hiểu cả `!#if`, xem `FilterIncludes.swift`.
**Android chưa có (đã tìm trong mã):** (1) dấu cách trên; (2) rút tai nghe, có cuộc gọi thì dừng phim, nút trên tai nghe và màn hình khoá (không có MediaSession, AudioFocus, BECOMING_NOISY); (3) phụ đề của trang web (`capture.js` không bắt `<track>`/.vtt, `HlsGrab` chỉ lấy tiếng trong EXT-X-MEDIA); (4) mở file video từ app Quản lý tệp (manifest chỉ nhận link PikPak, magnet, .torrent, chữ); (5) lặp một đoạn; (6) trình duyệt: kéo xuống tải lại, mở lại thẻ vừa đóng, cỡ chữ trang; (7) cửa sổ đăng nhập bật lên giữ `opener` (`onCreateWindow` chỉ lấy link rồi mở thẻ thường), tải file `blob:`, camera/micro (`onPermissionRequest`); (8) dịch trang; (9) chế độ đọc; (10) thẻ riêng tư; (11) thẻ phụ đề gọn; vạch chương khi không bật Fragma.
**Đã có, khỏi làm:** nền sáng/theo máy, phim thu nhỏ, đã xem, gom bản cùng mã, xem gì hôm nay, file đăng nhập, hoàn tác xoá, hẹn giờ tắt, HTTP/3, tự sang tập kế, so sánh phụ đề, thư mục phụ đề.

**Sơn 30/12 12:03:** thêm dấu x ở thanh địa chỉ (x trong ô xoá chữ, x ngoài ô thôi nhập, ↖ đưa gợi ý lên ô, x ở ô "Tìm trong trang"); xếp vào (6). 12:50: Sơn còn xem cần thêm gì, CHƯA chốt danh sách.

### 15cc. Xem TinyASR của Telegram (30/12/2026 12:50, Sơn nhờ kiểm); ĐÃ ĐO Ở ĐÂY, CHƯA ĐƯA VÀO APP, chờ Sơn chọn
`github.com/dkaraush/tinyasr` (`c2e03f2`, 29/12), Rust + C API, 38 gói cho 75 tiếng, 30–38 MB mỗi gói. **Giấy phép đổi từ GPL-3 sang Apache-2.0 ngày 29/12** (`ded454f`); trang Hugging Face và báo có thể còn ghi GPL. Chưa có thẻ phát hành, API còn đổi: phải ghim commit.
**Bảng của họ, ReazonSpeech (tiếng Nhật từ truyền hình), CER:** Moonshine 5,56 · TinyASR 12,36 · Nano 13,67 · Whisper Large v3 16,16 · SenseVoice 23,59 · Qwen3-0.6B 28,05. Không có Haas-ja, Zipformer vi. Tiếng Việt FLEURS WER 6,78 (Nano 7,17, Moonshine 9,39).
**Đo ở đây** (x86, 2 luồng, 5 đoạn ReazonSpeech, 50 giây; ít mẫu, chưa có phim thật, CHƯA đo trên điện thoại):
| | sạch | ồn 10 dB (6 lượt) | thời gian / tiếng |
|---|---|---|---|
| Haas-ja | 4,5% | 4,5% | 0,13 |
| TinyASR | 6,6% | 15,2% | 0,045 |
| SenseVoice | 11,6% | 9,6% | 0,05 |
- Phần kém khi ồn: ở lượt đã xem chữ ra thì mất trọn một đoạn 3–4 giây, các đoạn khác đúng y (nghi bộ dò giọng của nó bỏ qua). Nối 5 đoạn thành một: 6,6–13,6%.
- RAM: chạy riêng 1 đoạn 68 MB; 20 phút tiếng 172–194 MB, trong đó khoảng 78 MB là tiếng do bài thử nạp sẵn. (Đừng dùng số RSS khi gọi từ Python: bị cộng RAM của tiến trình mẹ.)
- Gợi ý tên riêng (`set_context`): "やんばるクイナ" → "ヤンバルクイナ" đúng. Có thể lấy tên phim, bảng tên riêng, tên diễn viên.
- Tiếng Việt: 4 câu, chữ gần như trùng Zipformer nhưng có viết hoa và dấu câu; mất một chữ đầu câu ("Rồi"), thừa một dấu phẩy.
- Kiểu nghe cả file trả khúc dài 12–18 giây, chỉ có giờ đầu/cuối khúc; phụ đề phải dùng kiểu `session` (có giờ từng chữ). Chưa thử.
- Chưa biên dịch được cho Android ở đây (mạng chặn static.rust-lang.org), phải làm trên GitHub Actions.
Bài đo: `tools/tests/tinyasr/` (đường dẫn trỏ /tmp, phải sửa lại khi chạy).
**Đề xuất:** thêm TinyASR làm bộ nghe chọn tay cho phim Việt và phim Nhật, giữ Haas-ja là bộ chính xác nhất cho phim Nhật; đo phim thật trên máy rồi mới đổi mặc định.

### 15cd. Viết mục 1–7 của 15cb, nút x và TinyASR (30/12/2026 13:09, Sơn: "Làm luôn từ 1 đến 7 và thêm tinyasr đc ko, a test luôn"). ĐÃ DỰNG bản thử `3c6c090`, chờ thử trên máy
| Việc | File | Ghi chú |
|---|---|---|
| 1 Bộ lọc | `FilterParts`, `WebAdBlock.fetchTo` | Ghép `!#include`, hiểu `!#if` (mình là chromium, mobile, ublock). Danh sách uBlock chính 5.884 → 23.566 dòng quy tắc (đo với file thật 30/12). `format`=2 nên lần đầu tải lại hết. Thiếu mẩu thì giữ bản cũ nếu bản cũ dài hơn |
| 2 Dấu cách PikPak | `AiSubtitle.gap` | Không thêm cho chữ Nhật, Trung, Thái, trước dấu câu |
| 3 Tai nghe, cuộc gọi, màn hình khoá | `MediaKeys`, `PlayService` | MediaSession, AudioFocus, BECOMING_NOISY cho cả hai trình phát; `MiniPlayer` dùng sẵn của media3. Khoá máy lúc đang phát: dừng, tắt rãnh hình, giữ trình phát bằng dịch vụ `mediaPlayback`; dừng 15 phút thì tự nhả. VLC đang nghe AI trực tiếp (có `pipe`) thì nhả như cũ. Đừng gọi stopService khi dịch vụ chưa kịp startForeground (văng app): cờ `coming/notAnyMore` |
| 4 Phụ đề của trang | `WebSub`, `capture.js`, `SubFile.read` | Địa chỉ `websub:…` chỉ sống khi app mở, tải khi cần. Tiếng Việt tự bật, tiếng khác chỉ để sẵn (`subsQuiet`). Tải phim thì cất vào thư mục phụ đề |
| 5 Mở video từ Quản lý tệp | `OpenVideoActivity` | Đọc được đường dẫn thì phát thẳng, không thì qua `LocalServer` bằng file đã mở. Trình phát ngoài hoặc "hỏi" thì dùng VLC |
| 6 Lặp đoạn | `AbLoop` | Một nút A–B, ba lần bấm |
| 7 Trình duyệt | `WebBrowserActivity`, `PullWeb` | x trong ô, x tròn, ↖, x ô tìm; kéo tải lại (chỉ khi WebView tự báo kéo quá đầu trang); mở lại thẻ (20 thẻ, trong lúc app mở); cỡ chữ theo từng trang. Trang nằm trong `SwipeRefreshLayout`: lề dưới phải đặt cho `pull`, không đặt cho `host` |
| TinyASR | `TinyAsr`, `ci/tinyasr-jni`, `ModelPack.TINY_*`, `AutoSub.tinyPick` | Chọn tay ở Bộ nghe phim. Phim nước ngoài vẫn để SenseVoice nhận tiếng rồi mới đổi sang |

**Vì sao TinyASR rơi câu khi ồn (15cc): bộ dò giọng riêng của nó.** App đã tự cắt câu nên bản dựng đặt ngưỡng của nó về 0 (`build.sh`). Đo lại 5 câu, 6 lượt: ồn 15/10/5 dB sai 6,6 / 6,6 / 6,9% (trước 12,3 / 15,2 / 15,5%), sạch 6,6%. Tức là ồn 5 dB vẫn hơn SenseVoice (10,9%), kém Haas-ja (4,5%). Câu bị tách đôi ("舞い。.看板") cũng hết.
**Đã thử:** lớp `TinyAsr` thật chạy với thư viện dựng cho Linux: Nhật, Việt, Trung, Hàn, Anh ra chữ đúng, gợi ý tên được, tiếng im và tiếng quá ngắn không văng. `tools/tests/websub/run.sh` 21/21, `tools/tests/filters` đạt, `tools/tests/capture/run.js` 9/9, `frames.js` đạt, regex 0 lỗi, javac không có tên lạ của mình.
**CHƯA thử được ở đây:** biên dịch Android thật, dựng TinyASR cho arm64 (chỉ chạy được trên GitHub), mọi thứ trên máy. `tools/tests/hls/run.sh` không chạy được (thiếu android.jar); phần tải HLS không đổi.
**CI lần dựng tới:** tự đưa 7 file `tinyasr-*` lên release `asr-models`; bước TinyASR lỗi thì APK vẫn ra, app báo "thiếu bộ chạy TinyASR": phải xem nhật ký bước đó và kiểm `libreaderpm_tinyasr.so` có trong APK.

### 15ce. Bỏ SenseVoice khỏi bước nhận tiếng phim khi chọn TinyASR (30/12/2026 13:48, Sơn hỏi; ĐÃ ĐO, CHƯA VIẾT, chờ Sơn đồng ý)
Mã 15cd vẫn cần SenseVoice cho phim nước ngoài (khoảng 12 câu đầu), phim Việt thì không. Thay được bằng `tinylid` có sẵn trong thư viện TinyASR (4,4 MB, 78 tiếng, chưa có trong gói tải của app).
Đo 21 file (Nhật, Việt, Hàn, Trung, Anh, Nga), chọn trong 7 tiếng: cả câu 21/21 sạch, 19/21 ồn 5 dB; đoạn 4 giây 50/53 và 47/53; đoạn 2 giây 101/110 và 94/110; khoảng 20 ms mỗi lần (x86). Chỗ sai phần lớn có điểm tin cậy thấp. Cách làm: bỏ phiếu vài câu đầu theo điểm tin cậy, chốt tiếng rồi nghe thẳng bằng TinyASR; phim tiếng ngoài các gói đã tải mới cần SenseVoice.

**TinyASR so với Cohere Nano, tiếng Nhật (30/12 13:55, Sơn hỏi dùng thay được không):** cùng 5 đoạn, TinyASR tắt bộ dò giọng: sạch, ồn 15 và 10 dB đều 6,6% và 6,6%; ồn 5 dB 7,1% và 7,1%. Thời gian/tiếng 0,045 và 0,078 (x86, Nano một lượt). Bảng của tác giả TinyASR (CER, Tiny / Nano): ReazonSpeech 12,36 / 13,67; FLEURS 7,71 / 4,29; JSUT 7,45 / 6,46; Common Voice 15,13 / 13,72. Kết luận: phim Nhật thay được Nano; Haas-ja vẫn đúng nhất.

### 15cf. TinyASR chạy riêng, không cần SenseVoice (30/12/2026 14:13, Sơn: "Để sensevoice đó đi em, cho nó là 1 sự lựa chọn, a ko dùng thì xoá đi… em kéo tiny về kho của anh luôn chứ"). ĐÃ DỰNG bản thử `3c6c090`, chờ thử trên máy
- SenseVoice giữ nguyên (Tự chọn vẫn dùng). Chọn TinyASR thì `TinyAsr.Ear` (tinylid) nghe từng câu, `FilmLang` cộng điểm tin cậy, chốt khi ≥3 câu, tổng ≥2,0 và chiếm ≥70%, tối đa 12 câu; câu chờ nằm ở `AutoSub.held` rồi nghe bù, không mất câu. Đang chờ thì không lưu (`undecided`).
- Đo trong 19 tiếng (giả lập bốc 4–5 câu): đúng 99,95–100%, cả khi ồn 5 dB. Ít file mẫu.
- Ra tiếng chưa có gói TinyASR: thử Parakeet, Haas-ja, Moonshine, SenseVoice nếu đã tải; không có thì báo tên gói cần tải.
- Câu đã nói sẵn tiếng đích (phim Việt, dịch sang Việt) không gửi đi dịch.
- Mỗi gói thêm `lid.bin` (4 MB): Nhật 45, Việt 43, Trung và Hàn 44, Anh-Nga-Ukraina 40 MB.
- **Kho của Sơn:** lần dựng tới CI đưa 8 file `tinyasr-*` (5 gói, lid, silero, LICENSE) lên `asr-models` của readerPM-Public-APK; app chỉ tải từ đó. Trước lần dựng đó chưa có file nào.

### 15cg. Sơn thử bản `3c6c090` (30/12/2026 15:51). CHƯA SỬA GÌ, chờ Sơn chọn
Ổn: 1 (hai trình phát chạy bình thường), 6 (trình duyệt), 8 (mở từ Quản lý tệp), 9 (hết dính chữ, thử 1 phim). Chưa thử: 3 tai nghe và cuộc gọi, 4 lặp đoạn, 7 phụ đề của trang.
- **2 màn hình khoá: "không được"**, chưa rõ hỏng ở bước nào (đã hỏi). Nghi: app chạy trong 卓易通, `MediaKeys.locked()` hỏi khoá máy của Android bên trong nên có thể luôn trả "không khoá" và phim bị nhả như cũ; hoặc thông báo phát nhạc không ra được màn khoá của HarmonyOS. Sơn cũng không cho app chạy nền. Chưa kiểm được.
- **5 TinyASR nghe rồi dịch kém Cohere.** Đo lại: lần đo "bằng nhau" ở 15ce cho nghe CẢ CÂU, còn app cắt tiếng Nhật tối đa 4 giây (`makeVad`, 15br). CER 5 đoạn, 2 lượt, Tiny / Nano / Haas: mẩu 4 giây sạch 23,0 / 16,9 / 12,9; 8 giây sạch 10,6 / 10,1 / 9,3, ồn 10 dB 18,7 / 10,1 / 9,1; cả câu 6,6 / 6,6 / 4,5. Bài thử cắt ngang câu ở chỗ bất kỳ, app thì tìm chỗ ngắt nên ngoài đời đỡ hơn. `tools/tests/tinyasr/run8.py`.
- Đề xuất: tiếng Nhật cắt tối đa 15 giây thay vì 4, cho cả ba bộ nghe; phải nghe lại phim đã nghe thì mới thấy khác.

**Màn hình khoá: ĐÃ GỠ (30/12/2026 16:10, Sơn: "bỏ đi, ko cần đâu em"); dựng ở `2d5c7d8`.** Xoá `PlayService`, quyền `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `behindLock`, `letGo`. Khoá máy thì phim được nhả như trước 30/12, mở máy thì `start()` mở lại đúng chỗ. `MediaKeys` giữ nút tai nghe, rút tai nghe, cuộc gọi. Đừng làm lại phần này.

### 15ch. Câu tiếng Nhật dài hơn cho TinyASR và Cohere Nano (30/12/2026, Sơn 16:11: "Ok sửa rồi build luôn đi em")
Đo lại bằng ĐÚNG bộ dò giọng của app (`tools/tests/tinyasr/run9.py`: 5 đoạn ReazonSpeech nối liền, 4 thứ tự, thêm 0,2 s hai đầu như `padded`). Tỉ lệ chữ sai %, 4 giây → 15 giây:
| | TinyASR | Cohere Nano | Haas-ja |
|---|---|---|---|
| nghỉ 0,12 s, sạch | 9,1 → 6,1 | 8,7 → 7,2 | 5,3 → 8,2 |
| nghỉ 0,12 s, ồn 10 dB | 7,6 → 6,1 | 6,2 → 5,9 | 6,1 → 7,3 |
| nghỉ 0,35 s, sạch | 7,6 → 6,1 | 7,2 → 6,1 | 5,3 → 7,4 |
| nghỉ 0,35 s, ồn 10 dB | 8,2 → 6,3 | 6,7 → 6,2 | 6,9 → 9,3 |
- Nên `shortLines()` chỉ bỏ mức 4 giây khi TinyASR hoặc Nano đang nghe TRƯỚC; Haas-ja và các bộ khác giữ 4 giây; nghe trong lúc phát cũng giữ 4 giây (câu dài sẽ hiện trễ).
- **Số ở 15cg (cắt chỗ bất kỳ) nói quá mức hại của 4 giây**: với bộ dò thật, TinyASR ở 4 giây chỉ kém Nano 0,4–1,5 điểm. Vậy chưa chắc đây là lý do bản dịch qua Gemini kém hơn trên phim thật. Mẫu là giọng đọc rõ, chưa có phim thật. Nếu Sơn vẫn thấy kém: xin một đoạn SRT gốc của cả hai bộ để so.
- Câu dài được `split` theo dấu câu, giờ từng mẩu ước theo số chữ (TinyASR không trả giờ từng chữ), có thể lệch nhẹ.

### 15ci. Nút "Lưu phụ đề hiện có" (30/12/2026, Sơn 18:42: "Build cho anh bản 3 đi")
- Trước đó: `.srt` chỉ ghi khi nghe (và dịch) XONG cả phim (`maybeSrt`), và chỉ một thứ tiếng; phần dở nằm ở `Android/data/…/files/autosub/*.json`.
- Nút ở menu Phụ đề AI, chỉ hiện khi phụ đề trên máy đang bật (`AutoSubUi.addSave` → `AutoSub.saveNow`). Ghi tiếng gốc và bản dịch thành hai file; câu chưa dịch thì bỏ khỏi file dịch. Dịch phụ đề có sẵn thì chỉ ghi bản dịch.
- Phần chưa xong mang tên `….dang-do.<bộ nghe>.<goc|vi|en>.srt`; `LocalSubs.list` bỏ qua các file này nên trình phát không tự mở nhầm, vẫn thấy trong thư mục phụ đề. Bấm lại thì ghi đè.
- Thêm `tinyasr` vào `subLabel` (trước đó file của TinyASR hiện nguyên tên file).
- Kiểm: `python3 tools/tests/savesub/run.py`.
- Mục đích gần: Sơn lấy file tiếng Nhật của cùng một phim nghe bằng TinyASR và Cohere để so lỗi nghe với lỗi dịch.

### 15cj. So TinyASR với Cohere trên phim thật (30/12/2026 20:09, Sơn gửi 4 file). CHƯA SỬA, chờ Sơn chọn
- Nút 15ci chạy được trên máy (đủ 4 file, tên đúng). Phim Nhật dạng trò chuyện hai người, so 13 phút 15 giây đầu (`tools/tests/tinyasr/cmp_srt.py`); mốc là chữ của Nano, không phải bản chép tay.
- **Lỗi ở khâu NGHE, không phải dịch:** Nano 2.644 chữ, TinyASR 1.250 (47%). Theo độ dài câu app đưa vào: dưới 4 s 96%, 4–8 s 72%, 8–15 s 36%, trên 15 s 42%. Câu dài nó thường chỉ trả một câu rồi bỏ phần còn lại. Bản dịch Gemini bám đúng phần chữ nhận được.
- **Mức 15 giây ở 15ch không hợp với TinyASR trên phim này** (bài đo 15ch là giọng đọc một người). Với Nano thì câu dài vẫn đủ chữ.
- Hội thoại giả nhiều giọng (`run11.py`), dòng khoảng 12 s: TinyASR 720 chữ; bật lại bộ dò giọng riêng của nó 693 (không phải thủ phạm); cắt ở chỗ nhỏ tiếng nhất thành mẩu 2–4,5 s 883. Bài giả KHÔNG tái hiện được mức mất nặng như phim thật, nên cách cắt nhỏ chưa chắc đủ.
- Đề xuất: phim Nhật dùng Cohere Nano. Nếu Sơn vẫn muốn TinyASR: chỉ riêng nó cắt mẩu 2–4,5 s ở chỗ nhỏ tiếng nhất, rồi so lại đúng phim này.

### 15ck. TinyASR nghe từng mẩu khi hội thoại dày (30/12/2026 20:28, Sơn: "Làm kiểu cắt mẩu đi"). ĐÃ DỰNG bản thử `671ed41`
- `TalkCut` + `AutoSub.hearTalk`, chỉ cho TinyASR và tiếng Nhật: mỗi câu nghe hai lượt, cả câu và từng mẩu 1,2–3 s (cắt ở chỗ nhỏ tiếng nhất). Lấy bản mẩu khi nó nhiều hơn 15% chữ, không thì giữ cả câu.
- Chữ sai %, qua đúng bộ dò giọng của app (`run13.py`), cả câu → luật mới: hội thoại ghép 21,1 → 15,7 (ồn 12 dB 29,0 → 21,9); một người đọc 6,6 → 6,6 (ồn 6,2 → 6,2). Chỉ dùng mẩu thì một người đọc xấu đi (10,9; ồn 18,2). Mẩu 2–4,5 s và 3–6 s kém hơn 1,2–3 s. Kiểu cắt 4 giây cũ: 21,0 (ồn 25,2). Cohere Nano cùng bài sạch: 12,8.
- Chạy lớp Java thật với mô hình thật trên Linux (`RunCut.java`): 15,9 và 6,6, khớp. Nghe hai lượt tốn khoảng gấp đôi thời gian (329 s tiếng: 17 s + 19 s trên máy này).
- Bản mẩu ghép thành dòng khoảng 14 chữ hoặc 4 s, giờ lấy theo mẩu nên sát hơn; dấu chấm cuối mẩu của mô hình không đáng tin nên đổi thành "、".
- Bộ nhớ câu đã nghe của TinyASR đổi khoá `tiny:` → `tiny2:`, nên phim đã nghe bằng TinyASR tự nghe lại, không phải xoá gì.
- Bài ghép không sót nặng như phim thật, nên phải thử lại đúng phim ở 15cj rồi so bằng `cmp_srt.py`.

**Kết quả trên máy (30/12 21:45, Sơn gửi file của `671ed41`, cùng phim, 13 phút 15 giây đầu, mốc là Cohere Nano 2.644 chữ):** TinyASR 1.250 → 1.910 chữ (47% → 72%); chữ trùng với Nano 998 → 1.471 (37% → 55%). Trong số chữ nó viết ra, phần trùng Nano không đổi (79% → 77%): bớt sót, còn nghe nhầm thì vẫn vậy, có câu nhầm sang nghĩa khác hẳn nên bản dịch lạc. Đã khuyên Sơn dùng Cohere Nano cho phim Nhật và không sửa TinyASR thêm; giữ kiểu cắt mẩu. Chờ Sơn chốt.

### 15cl. Dò bản mới của các mô hình (30/12/2026 21:47, Sơn hỏi). CHƯA SỬA, chờ Sơn chọn
- **Có bản mới đáng đổi: Haas-ja v1.5** (Third Intelligence, Apache-2.0, 18/12/2026; app đang dùng v1.0). Bản ONNX của sherpa-onnx có từ 29–30/12: `sherpa-onnx-nemo-haas-ja-v1.5-int8` (tải 529 MB) và `-int4` (345 MB), so với 660 MB hiện nay.
- Bộ giải mã v1.5 có thêm đầu vào `mode` mà 2.0.4 chưa biết; bọc lại bằng `tools/tests/tinyasr/wrap15.py` (nối cứng mode, như đã làm với Cohere Nano) thì **chạy được trên sherpa 2.0.4 của Python**. Chưa thử trên Android; int4 cần kiểm ONNX Runtime trong AAR có đủ toán tử. Encoder đi kèm file `.weights`, phải để cùng thư mục, đúng tên.
- Đo ở đây (mẫu nhỏ): 5 câu đọc rõ, chữ sai %, sạch/ồn 10/ồn 5: v1.0 4,5/4,5/4,5; v1.5 int8 6,1/4,5/4,5; v1.5 int4 4,5/4,5/4,5; Nano 6,6/6,6/6,6. Hội thoại ghép (`run15.py`, `run16.py`; mốc là chữ máy nghe từng lượt, không phải bản chép tay), câu 15 s: v1.0 11,5; v1.5 int8 10,5 (kiểu "intended" 7,2); v1.5 int4 8,8 (8,6); Nano 11,4. v1.5 nghe câu 15 s tốt hơn câu 4 s, nên nếu đổi thì `shortLines()` cho nó dùng 15 s.
- Không có bản mới: sherpa-onnx (2.0.4), TinyASR (vẫn `c2e03f2`). sherpa-onnx bản sau 2.0.4 sẽ tự hỗ trợ TinyASR và Haas v1.5.
- Mới nhưng chưa dùng được: Kanaria v1.0 (Parakeet Inc, 262 triệu tham số, tiếng Nhật, ngang Haas v1.0 mà nhanh hơn), chưa có trong sherpa-onnx.

### 15cm. Haas-ja v1.5, chọn thẳng Haas-ja, nút "Cập nhật" mô hình, lịch dò (30/12/2026 22:19, Sơn: "Ok làm đi rồi build luôn nhé, mai anh test")
- **Lịch dò:** việc hẹn giờ "Dò bản mới mô hình readerPM" (id `trig_01L5r8sLgPNjVTyj9t51W66H`), 7:34 sáng thứ Hai giờ VN, chỉ đọc và báo, so với `docs/MO-HINH.md`. **Đổi mô hình thì sửa file đó.**
- **`ModelPack.Edition`:** một mô hình có nhiều bản. Bản mới tải vào thư mục con riêng (`models/haas/v1.5/`), đủ và đúng sha256 mới xoá bản cũ; tải đứt thì bản cũ vẫn chạy. `active()` chọn bản mới nhất đủ file. `onDisk` và `delete` giờ tính cả thư mục con (trước đây sót `tokenizer/` của Qwen3).
- **`ModelNews`:** đọc `models.json` trên release `asr-models` (từ `ci/models.json`) khi mở trang mô hình trong Cài đặt, tối đa 2 lần mỗi ngày. Bản cùng kiểu thì không cần dựng app; cách làm ở `docs/MO-HINH.md`.
- **Haas-ja v1.5:** bản 4 bit, tải khoảng 335 MB, 396 MB trên máy (v1.0: 660). Bộ giải mã bọc bằng `tools/wrap_haas_ja.py`, nối cứng "intended" (bỏ ậm ừ, nói vấp). ONNX Runtime 1.28.2 trong AAR có `MatMulNBits` (xem chuỗi trong .so), nhưng CHƯA chạy thử trên điện thoại. Đọc liền: sai 4,5–5,3% ở cả câu 4 s lẫn 15 s, nên `shortLines()` cho v1.5 dùng 15 s khi nghe trước; v1.0 giữ 4 s.
- **Bộ nghe "Haas-ja"** (`ai_asr` = `haas`): phim nào cũng nghe như tiếng Nhật, không cần SenseVoice (bản v1.5 kèm bộ dò giọng); câu đã nghe giữ riêng theo bản. Bản âm thanh ghi tiếng khác thì nhắc một câu. "Tự chọn" vẫn tự dùng Haas-ja khi SenseVoice nhận ra tiếng Nhật.
- Kiểm: lớp `ModelPack`, `ModelNews` thật với file thật (`tools/tests/models/`, cần gson của gradle): cập nhật, đứt mạng, bản từ danh sách, mục sai, xoá.

### 15cn. Hai nút đầu Thư viện và menu Phụ đề AI gọn, theo bản iOS (30/12/2026 23:02–23:14, Sơn duyệt phác thảo: "Ok em viết đi"). Dựng 31/12
- **Đầu Thư viện** (`BrowseAdapter.Doors`): "Danh sách của tôi" (kèm số phim) và "Xem gì hôm nay?", chỉ ở trang đầu của PikPak và NAS. Bỏ hai mục này khỏi menu ⋮ và dấu +. Bên iOS: `LibraryShortcuts` trong `Sources/Library/MyFilms.swift`. Icon mới `ic_sparkle`.
- **Menu Phụ đề AI** (`AutoSubUi.Menu`, chung cho hai trình phát, thay `addItems`): trang đầu có Tắt, PikPak nghe và dịch (phim PikPak), Máy nghe rồi dịch, Máy nghe bằng ›, Dịch bằng ›, Chỉnh chữ, Thêm ›, và dòng trạng thái ở cuối. Mục ít dùng nằm trong Thêm; mục nào ở đó đang bật thì dòng Thêm ghi tên. Bộ nghe chưa tải vẫn hiện, bấm là hỏi tải. Khác iOS: nút CC vẫn riêng, có "Dịch bằng" ở trang đầu.
- `PopMenu` có trang con: `page()`, `back()`, `note()`, `turn()`; `place()` tính lại chỗ và chiều cao khi đổi trang. `GlassView` chụp lại nền khi đổi cỡ.
- Chưa nhìn được trên máy (ở đây không có Android SDK): khi thử xem thẻ đổi cỡ giữa các trang có giật không, máy nằm ngang có phải cuộn không, chữ hai nút có bị nhỏ quá không.

### 15co. Cài đặt, trang mô hình và menu Thư viện gọn lại (31/12/2026 09:23 "1-2-4 đi", 09:55 "Viết rồi build luôn đi em")
- **Cài đặt** (`SettingsActivity`): trang chính 16 dòng, 4 nhóm (Xem phim, Thư viện, Duyệt web, Ứng dụng). Trang con mới: `down` (Tải về), `info` (Thông tin phim), `web`, `notify`, `look` (Giao diện), `account` (đăng xuất, file đăng nhập, TorBox), `tools` (đo tốc độ, log, nhật ký, WebView). Bỏ dòng "Chế độ kín đáo" vì chỉ là lời hướng dẫn (icon con mắt vẫn còn).
- **Phụ đề AI trên máy:** "Máy nghe bằng", "Dịch bằng" ở đầu, mỗi mô hình một dòng (`modelRow`, `familyRow` cho TinyASR và Moonshine), bấm vào là trang riêng `model:<id>` có Tải, Cập nhật, Xoá, giải thích. Bỏ trang `sub_models` (trùng). Bộ nghe chưa tải mà chọn thì mở trang của nó.
- **Menu Thư viện:** dấu + chỉ còn việc thêm; ⋮ giữ tải về, dung lượng, thông tin cả thư mục, làm mới, về gốc, sửa NAS. Đăng xuất ở Cài đặt › Tài khoản.
- Trang nằm dưới không còn tự dựng lại và báo "Đã tải xong" lặp khi mô hình đang tải (`shown`).
- Mục 3 (gom nút trong trình phát) Sơn KHÔNG chọn.

### 15cp. Sơn thử bản `64f2883` (31/12, 11:26)

- **Haas-ja v1.5 chạy được trên máy anh.** Phim ABP-685, 9 phút 36 giây đầu, so với Cohere Nano (2.099 chữ): Haas-ja 1.982 chữ, trùng 78 %;
  TinyASR (đã cắt mẩu) 1.544 chữ, trùng 58 %. Nano không phải bản chép đúng, nên đây là độ giống, không phải độ đúng. Mỗi bên có chỗ nghe đúng hơn.
- **Chữ cao dù để "Sát đáy":** gốc của chữ AI là 90 dp (ExoPlayer, `aiBottom = mp * 9`) và 72 dp (VLC), còn `lift` chỉ cộng thêm. Màn ngang thành
  khoảng 25 % chiều cao. File phụ đề và phụ đề trong phim thì 8 %. CHƯA SỬA, đang chờ anh chọn.
- **`AutoSub.split`** cắt cứng ở 30 chữ khi câu Nhật không có dấu, nên đứt giữa từ ("プ/レイ", "見た/い") và có dòng bắt đầu bằng "。". Dòng dài nhất 16 giây. CHƯA SỬA.
- Menu AI: "PikPak nghe và dịch" là dịch sang tiếng Việt (`target` "vi") nhưng tên không nói. Màn ngang: dòng "Thêm" nằm dưới mép, không có dấu hiệu cuộn. CHƯA SỬA.

### 15cq. Bốn mục sửa sau 15cp (31/12, Sơn: "Làm cả 4 rồi build")

1. **"Sát đáy" là sát đáy:** `SubLook.foot(h)` = 3 % chiều cao, dùng chung cho chữ AI, file phụ đề (`SubDeck`) và phụ đề trong phim (ExoPlayer), cả hai trình phát.
   Khi nút của trình phát hiện, `SubLook.raise(view, bar)` đẩy chữ lên trên thanh tua (ExoPlayer 90 dp, VLC 72 dp) bằng translationY, nút ẩn thì về chỗ. Phụ đề do chính VLC vẽ không nhích được.
   Xoay màn hình thì chữ được đặt lại (trước đây chữ AI không theo).
2. **Tên:** "PikPak dịch sang tiếng Việt", "Máy dịch sang tiếng Việt", "Máy dịch sang tiếng Anh".
3. **`PopMenu`** (mọi menu nổi): thiếu chỗ thì dòng thấp lại còn 38 dp (`tighter`), rồi thẻ nhích lên che một phần nút neo nếu nhờ vậy mà đủ; vẫn thiếu thì cuộn, mép có dòng khuất thì mờ dần.
4. **`LineCut.java`** thay `AutoSub.split`: câu Nhật, Trung, Hàn cắt ở dấu, rồi ở chỗ hết cụm từ (hiragana sang kanji/katakana, đuôi です, けど, から...), không cắt giữa katakana, số, chữ Latin.
   Nói chậm thì dòng ngắn hơn (khoảng 6 giây tiếng nói). Giờ của từng dòng chia theo chỗ có tiếng nói (`Voice`), bỏ khoảng lặng; không biết thì chia theo số chữ như cũ. Tiếng viết có dấu cách: cách cắt giữ nguyên.
   Bài thử: `tools/tests/linecut/RunLine.java` (biên dịch cùng `LineCut.java`; thêm đường dẫn .srt để xem trên câu thật). Trên file Haas-ja của Sơn: hết đứt giữa từ, dòng dài nhất 16 → 8,3 giây khi chưa có âm thanh để tính khoảng lặng.
   Phụ đề đã nghe trước bản này giữ dòng cũ (không đổi khoá cache); chỉ phần nghe mới có cách cắt mới.

Chưa thấy trên máy thật.

### 15cr. Đo Whisper và BKAI (31/12/2026, Sơn: "Em đo test whisper cho anh, cũng test thêm mục 1"). CHỈ ĐO, chưa đổi app

Đo trên GitHub, sherpa-onnx 2.0.4 (Whisper: faster-whisper int8, cùng trọng số với bản trên Groq). Bộ đo và bảng đủ: `tools/tests/do-ci`.

**Tiếng Việt, từ sai %** (Zipformer đang dùng → BKAI; Nano; Whisper turbo / large trên 60 câu đầu):
| Bộ thử | Đang dùng | BKAI | Nano | turbo | large |
|---|---|---|---|---|---|
| Đọc tin (FLEURS, 200) | 7,0 | 4,6 | 4,7 | 7,9 | 8,3 |
| Đọc tin, ồn 10 dB (60) | 8,0 | 5,5 | 6,0 | 10,6 | 8,9 |
| Nói về nghề, lẫn tiếng Anh (200) | 37,9 | 27,7 | 28,5 | 43,0 | 68,5 |
| Nói về học hành (200) | 30,1 | 23,0 | 28,6 | 73,5 | 43,4 |
| Hội thoại (DataStudio, 181) | 14,7 | 11,4 | 13,0 | 29,0 | 33,0 |
| Giọng vùng miền (ViMD, 118) | 8,2 | 5,5 | 8,1 | 14,0 | 13,5 |

- **BKAI hơn ở cả 6 bộ**, cùng tốc độ, cùng cỡ. FLEURS và ViMD: BKAI có học phần train và ViMD được dùng để chọn mô hình, nên hai số đó hơi đẹp; các bộ còn lại không thấy nằm trong danh sách dữ liệu của họ. Dò theo chùm (beam) chỉ hơn 0–1 điểm.
- **Thay được ngay:** `tokens.txt` giống hệt bản đang dùng, nhãn ONNX và tên đầu vào/ra cũng vậy (zipformer2). Đưa qua `ci/models.json` thì app hiện "Cập nhật", không phải dựng app. Giấy phép CC BY-NC 4.0: phi thương mại, phải ghi tên BKAI.

**Tiếng Nhật, chữ sai %:**
| Bộ thử | Haas-ja v1.5 | Nano (đã gộp lặp) | turbo | large |
|---|---|---|---|---|
| Truyền hình, từng câu (150) | 15,3 | 9,7 | 13,7 | 16,9 |
| Như trên, ồn 10 dB | 13,8 | 14,8 | 19,0 | 19,4 |
| Nhiều người nói dồn, 10–15 s (45) | 26,9 | 44,0 | 16,6 | 18,1 |

- "Nói dồn" là câu truyền hình của nhiều người ghép sát nhau, to nhỏ chênh tới 14 dB: khó hơn phim thật. Nano hay lặp một chữ đến hết đoạn (12/45); app đã gộp lặp (`HeardText.tidy`) nhưng phần sau chỗ lặp thì mất. File Nano của phim ABP-685 không thấy lặp.
- Whisper **bịa chữ khi không có tiếng người** (cười, thở, mưa, máy): turbo 58/58 đoạn ("ご視聴ありがとうございました"), large 52/58; Haas 14/58 (đa số là "ハハハ"), Nano 12/58. Bộ dò giọng lọc bớt nhưng tiếng thở, cười vẫn lọt.
- Haas nghe theo mẩu 3–6 s: đoạn dồn 26,9 → 23,2 nhưng câu thường và ồn xấu đi; chưa đáng.
- Lần đo Nano đầu tiên bỏ trống nhiều câu là lỗi mã đo (gói Python không đọc được mã nửa chữ), không phải lỗi app.

**Chờ Sơn chọn:** BKAI (qua "Cập nhật"), Whisper turbo qua Groq.

### 15cs. Mô hình tiếng Việt BKAI qua nút "Cập nhật" (31/12/2026, Sơn chọn A). Không dựng app

- Lên release `asr-models`: `vi-bkai-{tokens.txt,decoder.onnx,joiner.int8.onnx,encoder.int8.onnx,LICENSE.txt}`, nguyên gốc từ Hugging Face bản `130795a`, mã kiểm khớp LFS. Giấy phép CC BY-NC 4.0 (nền là GipFormer 1.5 của G-Group AI Lab).
- `ci/models.json`: gói `vi` bản `n` 2, tên "BKAI", `app` 57. Cần app có nút Cập nhật (bản thử từ 30/12 22:34); 4.9.1 chính thức không thấy.
- **Đưa mô hình lên mà không dựng app:** `build.yml` có việc `mo-hinh`: `gh api -X POST repos/PrimoGin/readerPM/actions/workflows/build.yml/dispatches -f ref=dev -F 'inputs[chi_mo_hinh]=true'`. Chạy lần 1 để đưa file, thử, rồi thêm `ci/models.json` và chạy lần 2.
- Kiểm: file tải lại từ kho chạy đúng trên sherpa 2.0.4 (kiểu `transducer` như app); `ModelPack`/`ModelNews` thật với file thật (`tools/tests/models/.../TV.java`): mời, đứt mạng giữ bản cũ, lên bản mới, dọn bản cũ. Chưa chạy trên điện thoại.
- **iOS dùng chung danh sách:** Bản 24 trở lên đọc cùng `models.json`, gói `vi` khớp tên file nên cũng hiện Cập nhật (đọc mã `6dbda80`, chưa thử trên iPhone).
- App hỏi danh sách tối đa 12 giờ một lần, nên mở Cài đặt lúc sáng thì tối mới thấy. Nút hỏi ngay và tên BKAI trong Giới thiệu: đã viết ở 15ct.

### 15ct. Màn mô hình làm theo iOS (31/12/2026 16:40, Sơn: "Coi bên ios nó đang làm thế nào, coi làm theo nó"). ĐÃ VIẾT, CHƯA DỰNG

Theo mã iOS `c2851bc` (`Speech/SpeechViews.swift`, `ModelNews.swift`; bên đó cũng chưa dựng, sẽ ở Bản 25).
- **Hỏi bản mới:** mở trang "Phụ đề AI trên máy" là hỏi ngay (`ModelNews.ask`), có dòng trả lời và nút "Kiểm tra bản mới". Mở app thì hỏi nhiều nhất 12 giờ một lần và nhắc bằng thông báo ngắn, mỗi bản một lần (`tell`).
- **Danh sách:** chia "Đã tải" và "Chưa tải"; số bản nằm sau tên ("Haas-ja v1.5"); chưa tải thì bên phải ghi dung lượng; có bản mới thì bên phải là nút "Cập nhật", bấm là tải luôn, bấm chỗ khác của dòng thì vào trang riêng.
- `Ui.row`: chừa 10 dp giữa chữ và ô bên phải (dòng Parakeet bị sát). Giới thiệu › Mô hình AI có BKAI và giấy phép.
- Chưa chép: câu "Có bản …, cần lên bản app mới hơn" của iOS.
- Kiểm: `ModelNews`, `ModelPack` thật với danh sách thật (`TV.java`). Giao diện chưa thấy trên máy.

### 15cu. TinyASR tiếng Việt so với BKAI (31/12/2026 17:10, Sơn: "Em đo cho anh đi"). CHỈ ĐO

Cùng 6 bộ và cách chấm ở 15cr, TinyASR dựng như trong app (`tools/tests/do-ci/tiny-vi.workflow.yml`, `do-tiny-vi.py`). Từ sai %:
| Bộ thử | TinyASR | Zipformer cũ | BKAI | TinyASR hơn hay kém BKAI (95 %) |
|---|---|---|---|---|
| Đọc tin | 5,1 | 7,1 | 4,6 | kém 0,1–1,0 |
| Đọc tin, ồn 10 dB | 5,9 | 8,0 | 5,4 | chưa phân biệt được |
| Hội thoại | 15,3 | 14,6 | 11,4 | kém 2,4–5,6 |
| Giọng vùng miền | 7,1 | 8,2 | 5,5 | kém 1,0–2,3 |
| Nói về học hành | 32,5 | 30,1 | 22,9 | kém 6,6–12,4 |
| Nói về nghề, lẫn tiếng Anh | 34,0 | 38,1 | 27,6 | kém 3,9–9,0 |

BKAI đúng nhất. TinyASR nhẹ hơn (43 MB so với 80 MB), có dấu câu và chữ hoa; nói chuyện thì sót chữ (dài 0,89–0,95 so với lời chuẩn), như ở tiếng Nhật. App giữ như cũ: chọn TinyASR thì phim tiếng Việt vẫn nghe bằng TinyASR.

### 15cv. Rà mã phần phụ đề (31/12/2026, Sơn: "Sửa lỗi 1 đến 9", rồi "Sửa tiếp 10 đến 22"). ĐÃ DỰNG BẢN THỬ `6d7338c`

**Đã sửa:**
1. Phim bị giữ mãi ở "Chuẩn bị phụ đề": thôi chờ bản dịch khi bộ dịch tắt (hết lượt, khoá hỏng, Hy-MT3 không mở được) hoặc hỏng 3 lần liền (mất mạng); phát luôn khi mô hình nghe không mở được (`AutoSub.waitsTr`, `waitCheck`).
2. PikPak đóng kết nối hoặc báo `stop`: tự nối lại (`AiSubtitle.dropped`, `again`), 5 lần liền không ra chữ thì báo và thôi. Đang dừng phim thì đợi phát tiếp mới nối.
3. Mất kết nối lúc dừng phim: phát tiếp là có tiếng gửi đi ngay, không kẹt `paused`.
4. Dịch phụ đề có sẵn: tên file có thêm nguồn, `<phim>.dich.tu<tiếng><4 chữ>.vi.srt` (`SubFile.tag`), hiện là "Dịch từ phụ đề tiếng Nhật · tiếng Việt · bản abcd". Chỉ dùng chữ cái để `JavCode` không tưởng là mã phim. File cũ `.dich.sensevoice.` vẫn đọc được.
5. Thoát phim giữa câu: chỉ ghi "đã nghe" tới chỗ chắc chắn (`sureMs`), lần sau nghe lại câu dở. Câu đã mất từ trước không tự về.
6. Tín hiệu hết phim đợi hàng chờ có chỗ, không rơi nữa.
7. `LineCut`: chữ có dấu cách chỉ cắt ở dấu cách sau dấu câu; số "1,500,000", "3.5" và "..." "?!" giữ nguyên (cả câu tiếng Nhật).
8. `SubFile.decode`: thêm Shift-JIS, EUC-JP, Windows-1258/1252, UTF-16 không có dấu đầu, UTF-8 hỏng vài chữ. Chưa đoán được Big5, EUC-KR, TCVN3, VNI.
9. `.ass`: bỏ đoạn vẽ hình giữa `{\p1}` và `{\p0}`.

10. "Phim 1" không nhận phụ đề của "Phim 10" (`SubFile.beside`); "Phim 2.srt" cũng không vào "Phim" khi có "Phim 2" cạnh đó.
11. Dịch phụ đề có sẵn: hai người nói cùng lúc thì hiện cả hai (`AutoSub.at`, `linesAt`). Phim nghe trên máy vẫn một câu một lúc.
12. Tải phim web có hai phụ đề cùng tiếng: tên thêm nhãn của trang ("Phim.en.English SDH.vtt") hoặc số.
13. App không đè file Sơn để vào hay sửa tay: ghi ra " (2)". `sub_notes` nhớ cỡ và giờ sửa của file app ghi (khoá "/" + tên); file từ bản cũ có ghi chú, hoặc mang tên phụ đề AI, vẫn coi là của app.
14. Ghi .srt cả phim hỏng: báo một lần, thử lại mỗi 31 giây tới 5 lần, rồi thử lại khi mở phim lần sau. Chỉ lưu khi đã nghe hết (`heardAll`): trước đó chỉ cần đọc hết file, nên có thể lưu sớm thiếu câu.
15. `&quot;` `&#39;` `&#x27;` và ký hiệu tương tự hiện đúng chữ.
16. .srt thiếu dòng trống: số thứ tự không dính vào lời.
17. Luồng phụ đề HLS hỏng mẩu đầu: tính giờ từ độ dài các mẩu trong danh sách.
18. Đổi tên file: chỉnh sớm/muộn theo cùng (`SubLook.renamed`).
19. "Không hiện phụ đề" tắt luôn phụ đề AI; VLC mở lại phim cũng không tự bật phụ đề trong phim (`spuNone`).
20. Chỉnh sớm/muộn có tác dụng với phụ đề AI của PikPak. Sớm hơn chỉ tới chỗ PikPak đã gửi chữ; khi giờ của PikPak lệch hẳn phim (`liveMode`) thì chưa dời được. Bảng Chỉnh phụ đề thêm một dòng nói rõ.
21. Đọc mã thấy đúng là lỗi: lúc phim bắt đầu chạy VLC thường chưa chọn phụ đề, nên lấy nhầm mức chỉnh. Nay đặt lại sau khi VLC chọn (`spuTime`). Cần thử trên máy.
22. Đọc mã thấy đúng là lỗi: Hy-MT3 không trả được một câu thì hỏi mãi câu đó. Nay thử một câu mẫu: mẫu chạy được thì câu kia để tiếng gốc, mẫu cũng hỏng thì báo lỗi như cũ.

**Kiểm:** bài thử mới `subfile`, `wait`, `localsubs`, `localmt`, `aisub` (websocket thật trên máy, tải thư viện từ Maven Central); thêm ca vào `linecut`, `savesub`; `websub`, `regex`, `capture` vẫn đạt. javac với android-all (và libvlc 3.7.6): không có lỗi mới so với trước. Lỗi 19, 21 và phần nối vào hai trình phát chưa có bài thử tự chạy. Đã biên dịch đủ ở lần dựng thử.

**Sơn thử sau khi dựng:** phụ đề AI PikPak dừng lâu rồi phát tiếp; dịch hai phụ đề khác nhau của một phim ra hai file; mở file Nhật Shift-JIS; phim tiếng Anh hay Việt nghe trên máy xem chỗ ngắt câu; thoát giữa câu rồi mở lại; tắt mạng lúc "Chuẩn bị phụ đề" xem phim có tự phát; chỉnh muộn 2 giây phụ đề trong phim (VLC), thoát, mở lại; bật phụ đề AI rồi chọn "Không hiện phụ đề"; chỉnh muộn phụ đề AI PikPak; sửa tay một file .srt rồi cho app lưu lại.

### 15cw. Rà đường phát phim trên máy (01/01/2027 19:57). ĐÃ SỬA 02/01/2027, xem 15cx

Sơn: phim MP4 3,7 GB trong Tải xuống báo `ERROR_CODE_DECODING_FAILED` ở ExoPlayer, đặt VLC mặc định không ăn, không có mục chọn VLC. Mở qua "Mở bằng app khác" → "Xem bằng readerPM" thì VLC phát được (Sơn đã thử). Đọc mã, chưa chạy lại trên máy:

1. `DlFolder.open` luôn mở `PlayerActivity`, không đọc `Prefs.player`. Khi sửa: VLC chưa có `queueUrls` (file trước/sau), và địa chỉ `content://` phải đi như `OpenVideoActivity` (đường dẫn thật, không có thì `LocalServer`), giữ khoá chỗ đang xem.
2. Menu giữ file (`OfflineActivity.fileMenu`, `LocalFilesActivity.hold`) không có "Phát bằng…".
3. `PlayerActivity.onPlayerError` không tự sang VLC. Tránh hai trình phát đẩy qua lại nhau.
4. Phim "Tải tạm" (`playOffline`, `playTemp`) chỉ có ExoPlayer: địa chỉ giả, VLC không đọc được kho tạm. Cần đưa kho tạm qua `LocalServer`.
5. ExoPlayer: bấm Home lúc đếm ngược "Bản tiếp theo" thì `handler`/`playNext` vẫn `start()` khi màn đã dừng, phim phát tiếng ở nền. Cùng kiểu: kết quả `HlsProxy.wrap` về sau `onStop`, cả hai trình phát.
6. VLC `EndReached` không xem đang ở đâu: nếu mất mạng giữa phim mà VLC báo hết phim thì bị ghi "đã xem", mất chỗ đang xem. (Nghi, chưa tái hiện.)
7. ExoPlayer `playNext` không ghi `url`/`fileId`/`name` mới vào Intent: thu nhỏ ở bản 2 thì chỗ đang xem ghi vào bản 1.
8. `playQueue` không ghi `queueIndex`: thu nhỏ rồi mở to lại thì nút trước/sau nhảy sai file.
9. `MiniPlayer` dùng ExoPlayer trơn, không kho tạm, không Referer/cookie: phim Tải tạm và phim web cần Referer bật lại toàn màn hình ngay.
10. Một phim hai khoá chỗ đang xem: `local:content://…` (Tải xuống) và `local:file://…` (mở từ app khác, Thư mục trên máy).
11. ExoPlayer tạo lại (tắt màn hình, ra khỏi app) thì tốc độ về 1x, nút vẫn ghi số cũ.
12. VLC mở lại phim (tắt màn hình, bật/tắt phụ đề AI) thì tiếng và phụ đề trong phim đã chọn về mặc định.
13. Đang dừng phim, ra ngoài rồi quay lại thì phim tự phát (cả hai).
14. Hẹn giờ tắt ở ExoPlayer: hết giờ nút vẫn ghi số phút; không chặn đếm ngược "Bản tiếp theo".
15. Nhạc trong Tải xuống: menu giữ không có "Phát trong app" (`f.video()` thay vì `f.playable()`).
16. `LocalFilesActivity.load`: bấm nhanh hai thư mục, thư mục đọc chậm về sau đè lên, đường dẫn và danh sách lệch nhau.

**Kế hoạch ngày 02/01/2027 (Sơn chốt 01/01/2027 20:21: "ok ghi hết vào handoff để mai làm nhé")**

Thứ tự làm, tất cả trên `dev`, gom một lần dựng, **chỉ dựng khi Sơn nói "build thử"**:
1. Làm mô phỏng cho Sơn duyệt TRƯỚC khi viết (tham khảo lucian-uxui): (a) mục "Phát bằng…" ở menu giữ vào file; (b) nút file trước/sau ở VLC; (c) "Tạo phụ đề cả phim": bảng chọn, thông báo tiến độ, thông báo xong; (d) "Dịch bằng…" khi giữ vào file .srt; (e) dòng "Nhật ký lỗi phát" trong Cài đặt.
2. Sửa 16 lỗi ở trên. Lỗi không đụng giao diện thì sửa được ngay, không phải chờ duyệt mô phỏng.
3. Viết phần "Tạo phụ đề cả phim" theo mô phỏng đã duyệt.
4. Chạy lại các bài thử, rà mã, cập nhật file này, chờ Sơn nói dựng.

**"Tạo phụ đề cả phim"** (Sơn: máy không nghe và dịch cùng lúc, để đỡ nóng):
- Giữ vào phim trong Tải xuống (và Thư mục trên máy) → chọn bộ nghe → máy CHỈ nghe, chạy nền, xuất .srt tiếng gốc. Không mở trình phát.
- Thông báo có phần trăm, thời gian còn lại, nút dừng; dùng `DownloadService.hold/release`. Bị hệ thống dừng thì lần sau nghe tiếp từ phần đã có (`AutoSub` đã giữ `done` trong cache).
- Nghe xong: thông báo có nút "Dịch bằng Gemini" / "Dịch bằng Groq". Sơn bấm mới gửi, app KHÔNG tự dịch.
- Giữ vào file .srt trong thư mục phụ đề: thêm "Dịch bằng…", dịch nguyên file, không mở phim. Dùng lại `SubCat.online` + `cloud` (đang dịch nguyên file tải từ SubtitleCat). Bản dịch ra file riêng, không đè file gốc; đặt tên theo kiểu `.dich.` của `AutoSub.srtName`.
- Máy nóng thì nghỉ rồi nghe tiếp: xem `PowerManager.getCurrentThermalStatus` có chạy trong 卓易通 không. Chưa biết.
- Chưa biết: 卓易通 có dừng app khi tắt màn hình không; tốc độ nghe thật trên điện thoại. Ước chừng cho phim 2 giờ 30 phút, suy từ RTF trên x86 nhân 1,5–3, CHƯA ĐO: SenseVoice 10–20 phút, Nano và Haas-ja 20–40 phút, Qwen3 1–2 tiếng, Parakeet chưa có số. Cách Sơn đo: bật nghe, dừng phim, ghi số "đã nghe" trong menu AI, 5 phút sau ghi lại.
- Đã có trong trình phát, giữ nguyên: AI → Thêm → "Chỉ hiện tiếng gốc" (`AutoSub.ORIGINAL`, nghe hết phim tự lưu .srt gốc, kể cả khi đang dừng phim), "Dịch phụ đề đang xem" (`SUB_VI`), AI → "Dịch bằng". Hy-MT3 chỉ dịch trước 10 phút nên không hợp để dịch cả phim lúc dừng.

**Lỗi ExoPlayer: nhật ký và tự cứu** (Sơn 01/01/2027 20:29: "Thêm vào kế hoạch"; làm cùng lỗi 3):
- `ERROR_CODE_DECODING_FAILED` (4003) là bộ giải mã đã nhận phim rồi hỏng khi đang chạy, không phải thiếu codec (4005) hay không khởi động được (4001). Nguyên nhân chưa rõ: file lỗi một đoạn, bộ giải mã của máy kén, hoặc 卓易通.
- Nhật ký lỗi phát: mã lỗi, hình hay tiếng (`ExoPlaybackException.rendererName/rendererFormat`), tên bộ giải mã (`AnalyticsListener`), kiểu nén, độ phân giải, phút bị lỗi, lỗi gốc. Để trong Cài đặt cạnh "Nhật ký mạng", có nút sao chép, giữ gọn như `NetLog`/`DlLog`. KHÔNG ghi link phim, token. Dòng mới trong Cài đặt: đưa vào mô phỏng.
- Tự cứu: lỗi giải mã → thử lại MỘT lần cùng chỗ bằng bộ giải mã phần mềm của máy (`MediaCodecSelector` xếp bộ phần mềm lên trước) → vẫn lỗi thì sang VLC đúng chỗ đang xem. `setEnableDecoderFallback` chỉ cứu lúc khởi động bộ giải mã, không đủ cho lỗi này. Không đẩy qua lại giữa hai trình phát.
- Không gắn thêm bộ codec cho ExoPlayer (app nặng thêm, VLC đã lo).
- Chờ Sơn thử: mở phim đó bằng ExoPlayer, tua tới phút 10 và 60. Chỗ khác xem được thì nghi file lỗi quanh phút 42; chỗ nào cũng lỗi thì do bộ giải mã của máy hoặc 卓易通.

**Còn chờ Sơn:** kết quả 11 mục thử của bản `6d7338c` (cuối mục 15cv) và 6 mục của 4.9.2. Lỗi báo thêm thì gom vào đợt này.

### 15cx. Sửa 16 lỗi phát phim, nhật ký lỗi, "Tạo phụ đề cả phim", "Dịch bằng…" (02/01/2027 21:37)

Viết xong, **chưa thử trên máy**. Không làm mô phỏng trước (Sơn nói dựng luôn), nên mọi chỗ giao diện mới dưới đây còn chờ Sơn ưng.

**Cách làm, theo số lỗi ở 15cw:**
- 1, 2, 10, 15: `DlFolder.F` có `path` (đường dẫn thật khi app đọc được), `url()`, `key()` = `local:` + `url()`. Mọi nơi dùng `f.key()`, không tự ghép `"local:" + f.uri`. Chỗ đang xem và phần đã nghe dưới khoá cũ được chuyển sang (`Prefs.moveResume`, `AutoSub.adopt`). `DlFolder.choose` = "Phát bằng…". VLC có `queueUrls`, nút file trước/sau, hết phim sang file kế. `content://` cho VLC đi qua `LocalServer.content`.
- 3: `PlayerActivity.failed`: link khác → bộ giải mã phần mềm một lần (bỏ qua khi hình lớn hơn khoảng 1080p) → VLC cùng chỗ. Lỗi mạng (2xxx) không sang VLC. `FROM_VLC`/`FROM_EXO` trong intent chặn đẩy qua lại.
- 4: `MediaCache.serve` đưa kho tạm qua `LocalServer` cho VLC, app ngoài và máy nghe. Phim tạm chưa tải đủ ở màn phim vẫn dùng ExoPlayer (VLC không tự tải phần thiếu).
- 5: cờ `started`, không mở phim khi màn đã dừng. 6: VLC chỉ coi là hết phim khi còn dưới 30 giây hoặc 2%; ngắt giữa chừng thì mở lại một lần, ngắt nữa thì giữ chỗ và báo.
- 7, 8: intent luôn là phim đang phát. 9: `MiniPlayer` đọc phim như `PlayerActivity` (`source`, `item`), giữ tốc độ. 11, 12, 13: giữ tốc độ, tiếng, phụ đề, trạng thái dừng khi mở lại. 14: hết giờ hẹn thì nút về trống và bỏ đếm ngược. 16: số thứ tự lần đọc thư mục.
- VLC mở lại lúc đang dừng: phát câm tới khung hình đầu rồi dừng (VLC không hiện hình khi chưa phát).

**Mới:**
- `PlayLog` ("Nhật ký lỗi phát", Cài đặt, dưới "Nhật ký mạng"). Lọc link, đường dẫn, tên máy chủ bằng `PlayLog.clean`.
- `WholeSub` ("Tạo phụ đề cả phim"): giữ vào phim trong Tải xuống (cả Tải tạm đủ 100%) và Thư mục trên máy. Từng phim một, chỉ nghe. Nhường khi trình phát đang nghe (`AutoSub.playerHears`), nghỉ khi máy báo nóng mức 3 trở lên (Android 10+). Máy nghe chọn ở đây là lựa chọn chung với menu AI. Hàng chờ không giữ qua lần đóng app, phần đã nghe thì giữ. Xong: thông báo ghi số câu và **thời gian nghe thật**, có nút dịch.
- `SubTranslate` ("Dịch bằng…"): giữ vào file trong Thư mục phụ đề, hoặc nút trên thông báo. Ra file `.dich.<dấu>.vi.srt`. Câu cả hai không dịch được thì dùng Google và báo số câu.
- Nút "Dừng phụ đề" trên thông báo chạy nền dừng cả nghe và dịch.

**Bài thử:** thêm `python3 tools/tests/wholesub/run.py`. Đã chạy qua: wholesub, subfile, wait, localmt, savesub, regex, websub 27/27, aisub, localsubs, capture 9/9, linecut. Các bài này không chạy trình phát.

**Sơn thử, theo thứ tự:**
1. Cài đặt để VLC mặc định, mở phim MP4 3,7 GB trong Tải xuống: phải vào VLC.
2. Giữ vào phim đó → "Phát bằng…" → ExoPlayer: lỗi thì tự thử bộ phần mềm rồi sang VLC đúng phút. Sau đó mở Cài đặt → "Nhật ký lỗi phát", sao chép gửi lại.
3. VLC: nút file trước/sau; hết phim có sang file kế không.
4. Giữ vào một phim NGẮN → "Tạo phụ đề cả phim"; xem thông báo, tắt màn hình vài phút xem có chạy tiếp trong 卓易通 không; ghi lại thời gian nghe.
5. Bấm "Dịch bằng Gemini" trên thông báo; rồi giữ vào file .srt trong Thư mục phụ đề → "Dịch bằng…" → Groq.
6. Mở lại phim: phụ đề vừa tạo có tự hiện không.
7. Dừng phim, ra ngoài, quay lại: vẫn dừng; đặt tốc độ, đổi tiếng: còn nguyên. Thử cả hai trình phát.
8. Phim Tải tạm đủ 100%: phát bằng VLC, rồi thu nhỏ bằng ExoPlayer.
9. Hẹn giờ tắt ở ExoPlayer.

## 16. PlayerM: trình phát cho máy tính (Windows), dự án mới (19/12/2026, đang bàn, chưa có mã)
- **Sơn chốt (12:29–12:32):** làm một trình phát cho máy tính có (a) phụ đề AI theo các mô hình như readerPM, (b) phát phim từ NAS SMB, (c) phát phim PikPak, đăng nhập bằng ô nhỏ trong menu **Sửa** của trình phát. Máy của Sơn chạy **Windows**. Tách **repo mới** (Sơn tạo, gợi ý tên `PrimoGin/PlayerM`, private). Tên app: **PlayerM**.
- **Hướng kỹ thuật em đề xuất (Sơn chưa phản đối):** Java/Kotlin desktop, dùng lại lõi của readerPM (`PikPakApi`, `NasFs`/smbj, `AutoSub`, `ModelPack`, `Gemini`, `LocalMt`); phát bằng libVLC qua vlcj; lấy tiếng phim cho AI bằng ffmpeg (thay MediaCodec của Android); sherpa-onnx và llama.cpp bản Windows x64; đóng gói `.exe` bằng jpackage, kèm sẵn Java và VLC (~150–200 MB); dựng bằng GitHub Actions runner Windows, đăng lên release riêng. Mô hình AI tải từ release `asr-models`/`mt-models` của readerPM-Public-APK như bản điện thoại. Mật khẩu PikPak/NAS lưu mã hoá bằng Windows DPAPI.
- **Giai đoạn:** (1) trình phát + menu Sửa (đăng nhập PikPak, thêm NAS) + duyệt thư mục; (2) phụ đề AI SenseVoice/Parakeet/Zipformer; (3) dịch Gemini/Hy-MT3, dịch phụ đề có sẵn.
- **Minh hoạ giao diện (12:45):** file `minh-hoa-PlayerM.html` đã gửi Sơn trong chat (không nằm trong repo): cửa sổ chính (thư viện trái 3 tab Trên máy/PikPak/NAS, phim phải, thanh điều khiển có tốc độ, bản tiếng, CC, AI, danh sách phát, toàn màn), menu Sửa (Tài khoản PikPak, Thêm NAS SMB, Thư mục trên máy, Phụ đề AI và mô hình, Khoá Gemini, Cài đặt), hộp thoại Đăng nhập PikPak, hộp thoại Thêm NAS (địa chỉ nhà + Tailscale, Tự chọn/Wifi nhà/Tailscale, Thử kết nối), menu AI giống bản điện thoại. Màu bộ Kỳ lân, icon Uicons.
- **Đã chuyển sang repo riêng (19/12 12:37):** Sơn tạo repo private `PrimoGin/PlayerM`. Mọi việc PlayerM từ nay ghi ở `HANDOFF.md` trong repo đó (nhánh `main`). Mục này chỉ để trỏ sang.

### 15r. Nút AI không hiện trong trình phát VLC (19/12/2026 13:00; Sơn gửi ảnh: ExoPlayer có nút AI, VLC không có; lúc viết CHƯA dựng [nay: đã vào 4.6.7], chờ Sơn nói build)
- Nguyên nhân: trong `res/layout/activity_vlc.xml` nút `btnAi` có `android:visibility="gone"` và `VlcPlayerActivity` không chỗ nào bật lại (chỉ gắn `setOnClickListener` → `aiMenu`). Menu AI, `AutoSub`, `VlcAiPipe` của VLC vẫn có đủ, chỉ là không có nút để mở. (Mục 0 ghi Sơn từng xác nhận Phụ đề AI của PikPak chạy trên VLC; có thể lần đó mở qua ExoPlayer, hoặc nút bị ẩn ở một bản sau; clone nông nên không tra được lịch sử.)
- Sửa: bỏ `visibility="gone"` của `btnAi` (luôn hiện, như ExoPlayer: nút AI hiện cho mọi nguồn từ 15j); icon đổi `ic_translate` → `ic_subtitles` cho giống nút AI của ExoPlayer.
- Chưa dựng, chưa thử trên máy.

## 17. Phát hành 4.6.7 (19/12/2026; Sơn 13:02: "build đi rồi gộp vào main luôn nhé")
- Tăng `app/build.gradle` lên versionCode **49** / versionName **"4.6.7"** trên nhánh `claude/project-thread-4u05yu`, dựng thử lên tag `test` trước, thành công thì đẩy nhánh vào `main` (fast-forward từ `ed0bb4b`, 74 commit + commit tăng phiên bản) → workflow đăng release `latest` ở cả hai repo, app trên máy Sơn mời cập nhật.
- Ghi chú phát hành = tin nhắn commit tăng phiên bản (6 gạch đầu dòng; thẻ cập nhật trong app chỉ hiện tối đa 6).
- Gồm mọi mục 15 → 15r (trình tải về, tab Tải xuống, Thư mục trên máy, xoay trình phát, Telegram mở link, phụ đề AI trên máy, dịch Gemini/Hy-MT3, Parakeet, nút AI trong VLC).
- **Đã phát hành (19/12/2026 ~13:15):** commit `505157d`. Bản thử: run 50452066906 (tag `test`) thành công. `main` fast-forward `ed0bb4b..505157d`, run 50452310016 thành công: release `latest` ở `PrimoGin/readerPM` và `PrimoGin/readerPM-Public-APK`, body `versionCode=49 versionName=4.6.7` + ghi chú 6 gạch đầu dòng, `readerPM-arm64-v8a.apk` 93.084.924 byte. Chưa thử trên máy. Từ nay làm tiếp trên nhánh `claude/project-thread-4u05yu` (đang bằng `main`) hoặc nhánh mới tách từ `main`.

### 15s. Menu AI không vuốt lên xuống được (19/12/2026 13:41, Sơn báo trên 4.6.7, cả ExoPlayer và VLC; 13:47 "build 4.6.8": đã phát hành trong 4.6.8)
- Nguyên nhân: `PopMenu` (menu kính dùng cho nút AI và nhiều chỗ khác) đặt các dòng trong một `LinearLayout`, không có cuộn; cửa sổ cao bằng nội dung. Menu AI dài (PikPak + Trên máy + Bộ dịch) vượt quá chiều cao màn hình khi xem phim nằm ngang, phần dưới bị cắt và không vuốt được.
- Sửa (`PopMenu.java`): dòng và vệt sáng (`hl`) nằm chung một `FrameLayout` bên trong `ScrollView` (vệt sáng cuộn theo dòng). `show()` tính chỗ trống dưới (hoặc trên) nút; nếu ít hơn min(chiều cao menu, 260 dp) thì dùng cả chiều cao màn; khung menu cao tối đa bằng chỗ đó (ít nhất 120 dp), dời `y` để cả khung nằm trong màn. Menu ngắn thì y như cũ.
- Áp dụng cho mọi `PopMenu` (menu ⋮ Thư viện, menu tải về…), không chỉ menu AI.
- Chưa dựng, chưa thử trên máy.
- **4.6.8 (19/12/2026 ~13:55, Sơn 13:47 "buil 4.6.8"):** chỉ thêm 15s (PopMenu cuộn được). versionCode 50. Commit `728dd12`; bản thử run 50456243943 (tag `test`) thành công, rồi `main` fast-forward `17a611c..728dd12`, run 50456516463 thành công, `latest` ở cả hai repo body `versionCode=50 versionName=4.6.8`. Chưa thử trên máy.

### 15t. App tự thoát khi xem phim trong Duyệt web, log không ghi gì (19/12/2026 18:39; Sơn 18:40 "Dựng đi rồi build luôn")
- Trước đây `CrashLog` chỉ bắt lỗi Java (`setDefaultUncaughtExceptionHandler`); lỗi native, hệ thống đóng vì thiếu RAM, treo (ANR) không để lại gì.
- **Ghi lý do thoát lần trước** (`CrashLog.checkExit`, gọi trong `install`, API 30+): đọc `ActivityManager.getHistoricalProcessExitReasons`, lấy lần thoát mới nhất của tiến trình chính (tên = package). Prefs `settings/exit_seen` nhớ mốc đã xem (lần chạy đầu của bản này chỉ ghi mốc, không báo). Báo khi: CRASH_NATIVE, ANR, EXCESSIVE_RESOURCE_USAGE, INITIALIZATION_FAILURE, DEPENDENCY_DIED luôn; LOW_MEMORY, SIGNALED, OTHER chỉ khi lúc đó app đang trên màn (importance ≤ VISIBLE). Bỏ qua thoát bình thường (người dùng đóng, cập nhật, bị đóng khi chạy nền). Ghi vào `last_crash.txt` (nếu chưa có log lỗi Java) → hiện bảng "App vừa bị lỗi lần trước" khi mở lại và trong Cài đặt → Log lỗi gần nhất. Nội dung: lý do tiếng Việt, mã reason/status/importance, PSS/RSS MB, mô tả; ANR: đoạn stack từ luồng "main" (≤5000 ký tự); native: các chuỗi đọc được trong tombstone có `.so`, `SIG`, `abort`, `Fatal`, `::`, `Java_` (≤80 dòng).
- **Mất renderer WebView không kéo cả app:** mọi WebView dùng chung một tiến trình renderer; khi nó chết, Android gọi `onRenderProcessGone` của **mọi** WebViewClient, chỉ cần một cái không xử lý (trả false) là app bị giết. Trình duyệt chính (`TabClient`) đã xử lý (tải lại trang), nhưng WebView tạm bắt cửa sổ bật lên (`onCreateWindow`, `tmp`), `CaptchaActivity` và `SubtitleSearchActivity` thì chưa → thêm `onRenderProcessGone` trả true (WebView tạm: huỷ; hai màn kia: huỷ WebView, báo "Trang bị lỗi, mở lại giúp nhé", đóng màn). Nghi đây là nguyên nhân chính (WebView tạm của cửa sổ bật lên bị chặn/không có URL vẫn sống khi trang phim bật quảng cáo).
- **Đã dựng (19/12/2026 ~18:55):** commit `8b6f861`, run 50483042947 thành công, tag `test` (versionName vẫn 4.6.8/50 vì chưa tăng; bản chính vẫn 4.6.8). Chưa thử trên máy; muốn chắc phải chờ Sơn gặp lại và gửi log. Khi phát hành: tăng 4.6.9/51.
- **Bổ sung (19/12 18:51, CHƯA dựng):** Sơn nói lúc bị thoát là đang xem phim của trang web **bằng trình phát của app** (trình duyệt nằm dưới, bị ẩn). Lúc đó Android hay giết renderer của WebView bị ẩn để lấy RAM cho trình phát → đúng trường hợp `onRenderProcessGone` ở trên. Thêm: `WebBrowserActivity` có cờ `resumed` (onResume/onPause); nếu renderer của tab đang mở chết khi trình duyệt đang ẩn thì **không tải lại ngay** (tránh trang phim chạy tiếng/ngốn RAM dưới nền), đặt `reloadOnResume`, khi quay lại trình duyệt mới tạo lại WebView, tải lại trang, báo "Trang đã được tải lại".
- **4.6.9 (19/12/2026 ~19:05, Sơn 18:52 "build 4.6.9"):** 15t (ghi lý do app tự thoát; WebView phụ xử lý mất renderer; trình duyệt chờ quay lại mới tải trang). versionCode 51. Commit `09d41d0`; bản thử run 50484023397 thành công, `main` fast-forward `c979c7f..09d41d0`, run 50484254877 thành công, `latest` ở cả hai repo body `versionCode=51 versionName=4.6.9`. Chưa thử trên máy; chờ Sơn báo còn bị thoát không (nếu còn: lần mở sau sẽ có log lý do).

### 15u. Phim web (HLS) cũng nghe trước; 20 phút; bỏ khoảng trắng chữ Nhật/Trung (19/12/2026 22:35–22:43; Sơn: "Ok em nhé, đổi sang 20p cho a đi"; 22:48 "Build nhưng là bản 4.7": đã phát hành trong 4.7)
Sơn báo: xem phim web bằng trình phát của app, phụ đề dịch không kịp (hiện câu tiếng Nhật); thử cả Hy-MT3 và Gemini đều vậy. Nguyên nhân: phim web (m3u8) trước đây chỉ "nghe khi phát" (không đọc trước) nên câu nào cũng phải nghe xong mới dịch.
1. **Nghe trước phim HLS** (`AudioAhead`): `hlsAhead(ctx, url)` = http(s) + `.m3u8` + công tắc bật + có ffmpeg. `run()` gọi `readHls` thay `readFrom` với link HLS. `readHls`: đọc playlist bằng `HlsGrab` (kèm header của phim: User-Agent, Referer, Cookie), playlist chính thì lấy **bản băng thông thấp nhất**, có nhóm tiếng riêng (`audioUrl`) thì chỉ đọc tiếng; luồng trực tiếp hay SAMPLE-AES thì báo lỗi → AutoSub chuyển sang nghe khi phát như cũ. Độ dài phim = tổng EXTINF. `pipeFrom`: ffmpeg của app (`Ffmpeg.pipe`, mới, = `start`) `-ss <từ> -i <playlist> -vn -map 0:a:0? -ac 1 -ar 16000 -c:a pcm_s16le -f wav pipe:1` (ffmpeg tự lo AES-128, byte range, fMP4); app bỏ đầu WAV, cắt gói 200 ms, vị trí = điểm bắt đầu + số mẫu. Nhảy (phần đã nghe) thì mở lại ffmpeg từ chỗ mới; ffmpeg dừng sớm hơn hết phim 15 s thì `run()` mở lại từ chỗ dừng (tối đa 4 lần liền như link PikPak). Mảnh tải do ffmpeg giữ trong bộ nhớ, không ghi ra máy.
   - `AutoSub.ahead` thêm `AudioAhead.hlsAhead`; `AutoSub.readsAhead(Context, url)` (đổi chữ ký) để VLC không mở ống chép tiếng cho phim HLS đọc trước được.
2. **20 phút:** `AutoSub.SERVER_LEAD_MS` 10 → **20 phút** (mọi phim đọc qua mạng: PikPak, web, máy chủ nội bộ). `LOCAL_AHEAD_MS` (Hy-MT3 dịch trước) vẫn 10 phút.
3. **Công tắc** Cài đặt → Phụ đề → Phụ đề AI trên máy: "Nghe trước phim web" (pref `ai_web_ahead`, mặc định bật, `Prefs.aiWebAhead`). Dòng ghi chú đầu trang sửa lại cho đúng.
4. **Bỏ khoảng trắng giữa chữ Hán/Kana** (`AutoSub.cjkJoin`, trong `addLines` trước khi tách câu và dịch): xoá khoảng trắng nằm giữa hai ký tự thuộc U+3000–303F, 3040–30FF, 3400–4DBF, 4E00–9FFF, F900–FAFF, FF01–FF60, FF66–FF9F, U+2026. Tiếng Hàn giữ khoảng trắng. Thử trên Java máy tính: "どこも 空いて ないよ…" liền lại, "안녕 하세요" giữ nguyên, "I am 日本 人 ok" → "I am 日本人 ok".
- Giới hạn: khi đọc trước đã đi xa 20 phút, AutoSub chặn đọc → ffmpeg đứng chờ; kết nối mảnh đang tải có thể bị máy chủ đóng → ffmpeg có thể bỏ qua một mảnh (một khoảng không có câu) hoặc dừng (app mở lại). Chưa biên dịch thử (sandbox không có android.jar), chưa dựng, chưa thử trên máy.
- **4.7 (19/12/2026 ~23:00, Sơn 22:48 "Build nhưng là bản 4.7"):** 15u. versionCode 52, versionName "4.7". Commit `f30a613`; bản thử run 50507076734 thành công (biên dịch qua, phần 15u chưa từng biên dịch trước đó), `main` fast-forward `7ad4045..f30a613`, run 50507338409 thành công, `latest` ở cả hai repo body `versionCode=52 versionName=4.7`. Chưa thử trên máy.

### 15v. 4.7 vẫn "Nghe khi phát" với phim web (19/12/2026 22:59, Sơn gửi ảnh menu AI: "Nghe khi phát · đã nghe 1:15 · 4 câu", Hy-MT3; lúc viết CHƯA dựng [nay: đã dựng b3ed421, vào 4.8])
- Không rõ Sơn đã lên 4.7 chưa (4.7 xong ~22:58), và 4.7 chỉ báo lý do hỏng bằng một dòng thoáng qua.
- **Phát hiện lỗi thật trong 15u:** thử ffmpeg (6.1, máy em) với HLS tự tạo: `-ss` đặt trước `-i` **không tua** với đầu vào HLS (ra đủ 30 s thay vì 18 s), dù với file .ts thì tua được. Bản 4.7 vì vậy có thể đưa tiếng từ đầu phim mà gắn mốc giờ ở chỗ đang xem (sai giờ câu).
- **Sửa:** không dùng `-ss` nữa. `HlsGrab.Seg.dur` (mới, từ #EXTINF). `AudioAhead.pipeFrom(m, fromMs)` tìm mảnh chứa `fromMs`, `HlsGrab.from(m, k)` (mới) viết playlist từ mảnh đó (địa chỉ tuyệt đối, cùng KEY/IV, MEDIA-SEQUENCE = seq mảnh đầu để IV suy từ số thứ tự vẫn đúng, BYTERANGE ghi rõ vị trí, EXT-X-MAP), ghi ra cache `autosub-hls-<nano>.m3u8`, ffmpeg đọc file đó với `-protocol_whitelist file,http,https,tcp,tls,crypto,data`; mốc giờ = đầu mảnh + số mẫu; xoá file sau. Đã thử trên máy em (ffmpeg 6.1 + Java): HLS mã hoá AES-128, 8 mảnh 4 s, từ mảnh 3 → ra đúng 18,0 s.
- **Status giữ lý do:** `AutoSub.liveWhy`; menu AI hiện "Nghe khi phát (không đọc trước được: …)" hoặc "(đã tắt Nghe trước phim web)" / "(bản này thiếu ffmpeg)" / "(đọc trước đã hỏng lần trước)" (VLC mở lại ống chép tiếng).
- Chưa dựng, chưa thử trên máy.
- **Bổ sung 23:04** (Sơn: "A dùng 4.7 xịn mà em" → 4.7 vẫn nghe khi phát, không kèm lý do). Nghi: link trang đưa cho trình phát **không có ".m3u8"** trong địa chỉ (trình duyệt nhận luồng theo Content-Type `mpegurl` hoặc `mime=video`), nên `hlsAhead` trả false ngay, hoặc là file video thường (mp4 trên web) vốn chưa bao giờ đọc trước. Sửa: `AudioAhead.hlsAhead` → **`webAhead`**: mọi link http(s) khi công tắc bật (link có .m3u8 thì cần ffmpeg). Lần đọc đầu `run()` quyết định `hls`: có ".m3u8", hoặc (không phải link PikPak) `sniffHls` đọc 64 byte đầu thấy `#EXTM3U` hay Content-Type chứa `mpegurl` → `readHls`; còn lại là file video thường → `readFrom` (MediaExtractor qua http + header, như phim PikPak, tốn dữ liệu bằng cả file vì hình tiếng xen nhau). Thiếu ffmpeg mà là HLS → lỗi "bản này thiếu ffmpeg để đọc HLS" → nghe khi phát kèm lý do. Status: link http không đọc trước → "(link này không đọc trước được)" khi không rõ lý do khác.
- **Đã dựng bản thử (19/12/2026 ~23:15, Sơn 23:08 "Build"):** commit `f85460f` (commit rỗng để chạy CI sau các commit `[skip ci]`), run 50509146399 thành công, tag `test`. versionName vẫn "4.7"/52 (chưa tăng, Sơn phải cài tay từ tag test). Bản chính vẫn 4.7. Chưa thử trên máy.
- **23:29 Sơn thử bản thử `f85460f`:** menu AI ghi "Nghe khi phát (không đọc trước được: ffmpeg không đọc được tiếng: Error opening input files: Invalid data found when processing input)" (phim SNOS-525 trên web, Hy-MT3). Tức là đã nhận ra HLS, tải playlist được, nhưng **bộ đọc HLS của ffmpeg không mở được** (nghi: trang gắn đầu ảnh giả PNG/JPEG trước mỗi mảnh .ts để giả làm ảnh, hoặc đuôi mảnh lạ bị ffmpeg mới chặn, `extension_picky`). Thử trên máy em: 3 mảnh TS có 8 byte PNG + 300 byte rác phía trước → ffmpeg báo "png chunk too big / Output file does not contain any stream".
- **Sửa (CHƯA dựng):** không cho ffmpeg đọc HLS nữa. `AudioAhead.pipeFrom`: ffmpeg `-i pipe:0` (tự dò dạng: TS hoặc fMP4), một luồng `autosub-hls-feed` của app tải từng mảnh bằng `HlsGrab.bytes` (mới, tách từ `piece`: tải + giải mã AES-128 + thử lại 4 lần), mảnh TS bỏ phần đầu giả bằng `HlsGrab.tsStart` (tìm 3 byte 0x47 cách nhau 188, trong 64 KB đầu), fMP4 thì ghi init (`EXT-X-MAP`) trước; ghi vào stdin của ffmpeg theo nhịp ffmpeg đọc (đọc trước bị chặn ở 20 phút → ffmpeg chờ → app ngừng tải mảnh, không giữ kết nối treo). Lỗi tải mảnh báo "không tải được mảnh phim: …"; lỗi ffmpeg báo 2 dòng cuối. `HlsGrab.from` (playlist cắt) còn trong code nhưng không dùng. Thử trên máy em (Java + ffmpeg 6.1): 3 mảnh có đầu PNG giả → bỏ 308 byte mỗi mảnh → ra đúng 12,0 s.
- **Đã dựng bản thử (19/12/2026 ~23:45, Sơn 23:33 "Build"):** lần 1 run 50511689443 lỗi biên dịch (`replace('\n', ' · ')` viết chuỗi trong dấu nháy đơn), sửa thành `replace("\n", " · ")`; lần 2 commit `b3ed421`, run 50511854734 thành công, tag `test`. versionName vẫn "4.7". Chưa thử trên máy.

### 15w. "Chờ phụ đề" (20/12/2026 06:16–06:24; Sơn thử bản thử b3ed421: phim web đã hiện "Đọc trước"; hỏi có phải dừng chút cho phim tải; duyệt minh hoạ `minh-hoa-cho-phu-de.html`, "Ok, Build")
- Khi đọc trước được (`ahead`) và công tắc **Chờ phụ đề** bật (`Prefs.aiWait`, pref `ai_wait`, mặc định bật; Cài đặt → Phụ đề AI trên máy, dưới "Nghe trước phim web"): lúc bắt đầu và mỗi lần tua (`seeked`), nếu phía trước chỗ đang xem chưa có đủ **60 giây** câu sẵn sàng (đã nghe và, nếu dịch, đã dịch; gần cuối phim thì chỉ cần tới hết phim) → `ui.hold(true)` (dừng phim) và hiện thẻ kính `WaitCard` giữa màn: "Đang chuẩn bị phụ đề", "có sẵn X / 60 giây · N câu đã dịch", thanh tiến độ, nút **Xem luôn**. Đủ thì ẩn thẻ, `ui.hold(false)` (phát tiếp). Sơn tự bấm phát (vị trí chạy quá 1,5 s) → thôi chờ đoạn đó. Đọc trước hỏng (`goLive`) hay tắt AI → thôi chờ, phát tiếp. Menu AI thêm dòng "Đang chờ phụ đề · có sẵn X giây / cần Y giây".
- Code: `AutoSub.waitCheck` (gọi trong `tick` 150 ms, thẻ cập nhật mỗi 400 ms), `readyAhead`, `readyLines`, `releaseWait`; `AiSubtitle.View` thêm `default hold(boolean)` và `default overlay()`; ExoPlayer và VLC cài `hold` (pause/play) và `overlay` (lớp FrameLayout chứa `aiText`). Lớp mới `WaitCard`.
- **Đã dựng bản thử (20/12/2026 ~06:40):** commit `841d4b3`, run 50553595305 thành công, tag `test` (versionName vẫn "4.7"). Gồm cả 15v. Chưa thử trên máy.
- **08:07 Sơn thử bản `841d4b3`:** thẻ chờ hiện đúng ("có sẵn 12 / 60 giây", phim SNOS-525) nhưng **to quá, che màn** → `WaitCard` đổi thành **viên thuốc nhỏ ở trên giữa** (dưới thanh trên 64 dp, không phủ giữa màn): xoay nhỏ 15 dp · "Chuẩn bị phụ đề" · "12/60 giây · N câu" · nút chữ "Xem luôn" màu nhấn; thanh tiến độ 2 dp ở đáy viên thuốc. CHƯA dựng.
- Sơn cũng gửi "Log lỗi gần nhất": lỗi cũ của **4.6.6 ngày 18/12** (LocalFilesActivity `setSupportActionBar` khi theme có sẵn action bar), **đã sửa từ 18/12** (theme NoBar, xem mục 15 phần "Sửa lỗi sau build 18:00"). Log cũ còn nằm đó vì file chỉ thay khi có lỗi mới; mà `CrashLog.checkExit` (15t) lại bỏ qua khi đã có file → sửa: chỉ bỏ qua khi file mới hơn lần thoát (cùng lần lỗi Java), log cũ hơn thì ghi đè.
- **Đã dựng bản thử (20/12/2026 ~08:20, Sơn 08:09 "build"):** commit `907e1b5`, run 50563340746 thành công, tag `test` (versionName vẫn "4.7"). Gồm 15v + 15w (viên nhỏ) + sửa log. Chưa thử trên máy. Phát hành khi Sơn nói (gợi ý 4.7.1/53).

### 15x. Học từ Tamkun: Groq dự phòng, tắt "suy nghĩ" Gemini, tên Hán-Việt/Romaji, cứu JSON cụt (20/12/2026 10:11–10:20; Sơn: "ok nhé làm đi em"; lúc viết CHƯA dựng [nay: đã dựng 86f59c3, vào 4.8])
- Sơn gửi repo `github.com/congtam88/Tamkun` (MIT, app dịch truyện tranh Nhật/Trung → Việt trên Windows bằng Gemini Vision, dự phòng Groq → OpenRouter). Lấy 4 ý cho phần dịch phụ đề. OpenRouter: Sơn hỏi, em khuyên **chưa cần** (gói miễn phí ~50 lượt/ngày, mô hình hay đổi); Groq làm theo API kiểu OpenAI nên thêm OpenRouter sau chỉ cần đổi địa chỉ + khoá. Sơn đã tạo khoá Groq (không gửi vào chat; hỏi lệnh curl mẫu của Groq: không cần chạy).
1. **Groq dự phòng** (`Groq.java` mới): `https://api.groq.com/openai/v1/chat/completions`, mô hình mặc định `openai/gpt-oss-120b` (`reasoning_effort: low`; qwen3 `none`), temperature 0,2, `response_format: json_object` (lời dặn thêm "bọc mảng trong {\"items\": [...]}"; mô hình từ chối JSON/reasoning thì gửi lại không có), cách nhau ≥2,5 s mỗi lần. Khoá mã hoá bằng `Secret`, prefs "groq" (không vào bản sao lưu .pkcred, như khoá Gemini). 429 có "per day"/RPD/TPD hoặc chờ >15 phút → hết lượt hôm nay (`out` = ngày UTC). `AutoSub.cloud()`: Gemini trước; Gemini hết lượt (`daily`) hoặc từ chối khoá (`badKey`) và Groq còn dùng được → Groq. `AutoSub.cloudReady()` thay mọi chỗ `Gemini.hasKey && !outToday`. Status menu AI: "Đang dịch bằng Groq · model", "Gemini hôm nay x/y · Groq hôm nay n lần". Menu AI mục Bộ dịch: "Gemini · Groq" khi có khoá Groq. Cài đặt → Phụ đề → Dịch phụ đề: mục mới "Dự phòng: Groq" (Khoá API Groq, Mô hình Groq: gpt-oss-120b / llama-3.3-70b-versatile / qwen/qwen3-32b / moonshotai/kimi-k2-instruct, ghi chú không cần chạy curl).
2. **Gemini không "suy nghĩ"** (`Gemini.withThinking`): mô hình `gemini-2.x` → `thinkingBudget` 0 (Pro: 128), `gemini-3+` → `thinkingLevel` "minimal" (Pro: "low"); Google trả 400 nhắc "thinking" thì nhớ mô hình đó (`NO_THINK`) và gửi lại không có. temperature 0,3 → **0,15**.
3. **Tên riêng** (`Gemini.system(target, src)`, dùng chung Gemini + Groq; `src` = `heardLang` của AutoSub): dịch sang Việt + phim Trung/Quảng Đông → tên người, nơi, môn phái, chiêu, bảo vật viết **Hán-Việt** (李逍遥 → Lý Tiêu Dao, 峨眉派 → phái Nga Mi), không Pinyin; thành ngữ, thơ dịch theo nghĩa. Phim Nhật → tên **romaji**, không dịch nghĩa, bỏ -san/-chan nếu không quan trọng. Còn lại: giữ tên.
4. **Cứu JSON cụt** (`Gemini.salvage`, `parse` gọi khi đọc không được): lấy các cặp {"i","t"} còn nguyên bằng regex (đã thử: chuỗi bị cắt giữa câu thứ 3 → lấy được câu 0, 1, kể cả dấu " thoát). Câu thiếu để null → được dịch lại sau.
- Hy-MT3 (`LocalMt`) chưa đổi lời dặn tên.
- **Đã dựng bản thử (20/12/2026 ~11:25, Sơn 11:17 "build"):** commit `86f59c3`, run 50579961132 thành công (biên dịch qua lần đầu), tag `test` (versionName vẫn "4.7"). Gồm 15v + 15w + 15x. Chưa thử trên máy; Sơn cần dán khoá Groq ở Cài đặt → Phụ đề → Dịch phụ đề → Dự phòng: Groq.

### 15y. Magnet: "Xem ngay" (stream chỉ phần sắp chiếu), TorBox, sửa bảng magnet bị lặp (20/12/2026 11:22–11:43; Sơn: "thêm dòng xem ngay, thêm torbox để a xem online thử trên torbox luôn, sửa lỗi lặp ở dưới"; lúc viết CHƯA dựng [nay: đã dựng e78f653, vào 4.8])
- Bối cảnh: Sơn hỏi về TorBox / WebTorrent / VLC magnet / Offcloud / Premiumize. Kết luận đã báo: WebTorrent, VLC magnet không cần (readerPM đã có libtorrent; VLC desktop cần plugin vlc-bittorrent, Android không có); Offcloud/Premiumize/TorBox cùng loại PikPak; làm TorBox vì PikPak 10 TB đã đầy. Gói Free TorBox (tin 2024): 1 lượt cùng lúc, 10 lượt/tháng, ≤10 GB mỗi torrent, file 30 ngày không mở bị xoá; Essential ~3 USD/tháng. Chỉ nối tài khoản của Sơn, **không** gắn addon tìm phim (Torrentio…).
1. **Bảng magnet** (`WebBrowserActivity.magnetMenu`): đầu bảng thêm "Xem ngay (stream trên máy)" và "Xem trên TorBox" (không cho ed2k). Bấm link magnet trên trang giờ mở bảng này (trước mở thẳng trang Torrent). **Lặp:** bảng thứ hai chồng lên (trang/clipboard gọi 2 lần) → giữ `magnetSheet` (Dialog), đang mở thì bỏ qua lần gọi sau.
2. **Xem ngay** (`TorrentQuick.watchNow`, `TorrentStream.watch`): job `watchOnly`; mỗi lần đọc, `window()` đặt ưu tiên mảnh: từ mảnh đang đọc tới +256 MB (≥16 mảnh), 6 mảnh đầu TOP, giữ 2 mảnh đầu/cuối file (đầu file, chỉ mục MP4), còn lại IGNORE (chỉ đặt lại khi lệch ≥8 mảnh). `lastRead` cập nhật khi đọc/chờ mảnh; luồng `torrent-watch` 10 s một lần: 2 phút không ai đọc (đã thoát trình phát) và không "Lưu" → `stop()` (xoá file tạm) + Island "Đã dừng torrent xem ngay và xoá file tạm". "Lưu vào máy" trong mục Torrent (`keep`) → `wholeFile()` trả ưu tiên cả file. Hộp chờ "Xem ngay" (trạng thái, Huỷ); nhiều video → chọn; phát bằng `Stream.play` (máy chủ nội bộ).
3. **TorBox** (`TorBox.java` mới): `https://api.torbox.app/v1/api`, `Authorization: Bearer <khoá>`; `createtorrent` (multipart: magnet / file, seed=3, allow_zip=false) → `torrent_id`; `mylist?bypass_cache=true[&id=]` (ready = download_finished && download_present; files: id, short_name, size, mimetype); `requestdl?token&torrent_id&file_id` → link HTTPS (vài giờ); `controltorrent` {operation: delete}; `user/me` → plan (0 Free, 1 Essential, 2 Pro, 3 Standard). Lỗi TorBox (`success:false`, `error`) dịch: BAD_TOKEN, MONTHLY_LIMIT, ACTIVE_LIMIT, DOWNLOAD_TOO_LARGE… Khoá mã hoá `Secret`, prefs "torbox". `TorrentQuick.torbox`: gửi lên → hộp chờ hiện % mỗi 3 s → xong thì chọn video → `Stream.playUrl` (mới: phát link web thẳng bằng Exo/VLC/app ngoài; khoá xem tiếp `torbox:<id>:<file>`). Chưa có khoá → snack mở trang Torrent tab TorBox (`target` extra) và hộp nhập khoá.
4. **Trang Torrent** (`TorrentActivity`): thanh chọn 4 nơi "NAS / PikPak / TorBox / Trên máy" (`TARGETS`); TorBox: lời giải thích gói, "Thêm torrent" gửi lên TorBox; mục "Trên TorBox · gói X · n" (dòng Khoá TorBox, danh sách, bấm Xem khi xong / chờ khi đang tải; giữ: Xem, Tải về máy qua `DownloadService.enqueueUrl`, Xoá khỏi TorBox). Danh sách làm mới cùng nhịp 2,5 s.
- Chưa biên dịch thử (không có android.jar), chưa dựng, chưa thử trên máy. API libtorrent4j dùng thêm: `TorrentHandle.prioritizePieces(Priority[])`, `TorrentInfo.numPieces()`.

### 15z. Dọn dung lượng: thêm các chỗ app chiếm bộ nhớ (20/12/2026 12:00; Sơn: "kiểm tra mục dung lượng có chỗ nào dùng dung lượng của máy có thể xóa thì thêm vào"; lúc viết CHƯA dựng [nay: đã dựng e78f653, vào 4.8])
- `SettingsDialog.cacheDialog` ("Bộ nhớ đệm", mở từ nút dọn trong "Dung lượng"): thêm 5 mục (chỉ số 6–10): Phụ đề AI đã nghe (`files/autosub`, cảnh báo phải nghe lại); Torrent còn sót (`TorrentStream.leftovers`: thư mục `torrent/*` không thuộc job đang chạy + `torrent-files/`); File tải dở bị bỏ lại (`DownloadService.orphanTmp`: `files/dl-tmp/<uid>` mà uid không có trong `ALL` hoặc hàng đợi đã lưu "queue" → không đụng việc tải đang dừng/chờ); Video, ảnh, file Telegram (`SettingsDialog.tgFiles`: các thư mục con của `filesDir/tdlib`, giữ file database ở gốc nên không đăng xuất); Bản cập nhật APK (`cache/updates`). Tổng tính thêm các mục này. Lời nhắc: mô hình AI xoá ở Cài đặt → Phụ đề → Phụ đề AI trên máy.
- `StorageDialog` (thước "Trên máy"): thêm 2 phần: "AI (mô hình, phụ đề đã nghe)" (tím B388FF) và "Torrent, tải dở, Telegram" (xanh ngọc 4DD0E1); trước đây "app dùng" bỏ sót các thứ này (mô hình AI có thể vài GB).
- Câu hỏi của Sơn về chọn file trong torrent: hiện tab "Trên máy" tự chọn video lớn nhất, sau khi có thông tin thì bấm giữ torrent → "Chọn video khác" (chỉ video, một file). Chưa có danh sách mọi file / chọn nhiều file cho NAS, PikPak, Trên máy → đề xuất bảng chọn file, chờ Sơn duyệt + minh hoạ.

### 15aa. Chọn file trong torrent + TorBox thành nguồn trong Thư viện (20/12/2026 12:05–12:30; Sơn: "có làm luôn", "với Torbox làm một mục chọn nguồn trong Thư viện giống NAS"; lúc viết CHƯA dựng [nay: đã dựng e78f653, vào 4.8])
- **Bảng chọn file** (`TorrentPick.java` mới): hộp thoại danh sách mọi file (tên, dung lượng, thư mục con), tick sẵn video (trừ tên có "sample") và phụ đề (srt/ass/ssa/vtt/sub/idx/sup); không có video/phụ đề thì tick hết. Dòng đầu "n file · đã chọn k · X / tổng"; nút "Tải X GB", "Chọn hết/Bỏ hết", "Huỷ". Torrent 1 file thì bỏ qua bảng.
- `TorrentActivity.withFiles`: với tab **Trên máy** và **NAS**, bấm Thêm torrent → `TorrentStream.meta()` (`fetchMagnet` 60 s trên điện thoại, thư mục tạm `torrent/meta-*` xoá ngay) → bảng chọn. Không lấy được (không ai trả lời) → gửi cả torrent như cũ + toast. Mở file .torrent cũng hiện bảng. ed2k/PikPak/TorBox: vẫn cả torrent (API PikPak, TorBox chưa kiểm cách chọn file).
- Trên máy: `Job.want` (Set chỉ số file); `start/startFile(..., want)` (magnet đã lấy thông tin ghi thành `torrent-files/<hash>.torrent`); `run()` ưu tiên file đã tick, phát video lớn nhất trong số đã tick; `complete()` = mọi file tick xong; "Lưu vào máy" lưu thêm các file tick khác (`doneFile` → `DownloadService.enqueueUrl`); `choose()`/`wholeFile()` giữ các file tick.
- NAS: `QBit.addPicked` gửi file .torrent (multipart "torrents") kèm paused+stopped (qB 4/5), rồi `torrents/filePrio` priority 0 cho file không tick (thử lại 10×0,5 s), rồi `torrents/start` (qB 5) hoặc `resume` (qB 4). Hash = `TorrentInfo.infoHash().toHex()`.
- **TorBox trong Thư viện**: `TorBoxActivity.java` mới (manifest đã khai), mở từ menu Nguồn (bấm tiêu đề Thư viện) mục "TorBox" (màu 04BF8A) cạnh PikPak/NAS/Telegram. Có ô dán magnet (lấy từ extra "magnet" hoặc clipboard) + "Gửi lên TorBox"; danh sách torrent (đang tải hiện %, làm mới 4 s; xong thì 30 s); bấm torrent đã xong → bảng: video (bấm xem `TorrentQuick.playTorbox`), mọi file (Tải về máy), Xoá khỏi TorBox (hỏi lại). Chưa xong → hộp chờ `follow`. Dòng Khoá TorBox ở cuối. Hộp nhập khoá dùng chung `TorrentQuick.keyDialog` (trang Torrent cũng gọi). Bảng magnet chưa có khoá → snack "Nhập khoá" mở TorBoxActivity.
- Sơn hỏi gắn Torrentio/kho tìm của Stremio: đã từ chối (giữ đúng mục "không tích hợp nguồn tìm phim lậu"), chỉ dùng magnet Sơn tự dán/bấm.
- Chưa biên dịch. API dùng thêm: `FileStorage.totalSize()`, `filePath(i)`, `Sha1Hash.toHex()`, okhttp `RequestBody.create(byte[], MediaType)`.

### 15ab. Bảng magnet báo "Đã có trong PikPak" (20/12/2026 12:35; lúc viết CHƯA dựng [nay: đã dựng 0aea25a, vào 4.8])
- Sơn gửi repo tuanvhit/Ext.to-PikPak-Assistant (extension Chrome tìm phim trên ext.to + kiểm tra PikPak) và xin làm "chỗ tự thêm link nguồn, hiện bảng kết quả". Đã từ chối phần tìm/gom kết quả (vẫn là bộ tìm torrent lậu, giống Torrentio); chỉ làm phần quy trình chung.
- Đã có sẵn từ trước, không làm lại: bắt magnet khi trang bấm Copy (`WebBrowserActivity.clipWatch`), dấu trang (ngôi sao trên thanh địa chỉ, ghim ở trang đầu, `Prefs.bookmarks`).
- Mới: `PikPakApi.findOffline(magnet)` đọc 100 việc "Tải ngoại tuyến" gần nhất (đang chạy/chờ/xong), so info hash (`params.url` của việc, `TorrentStream.btih()` đổi cả base32 sang hex), không có thì so tên `dn`. `OfflineTask.url` mới. Bảng magnet (khi đã đăng nhập PikPak) có dòng chữ trên nút PikPak: "Đang xem…" → "✓ Đã có trong PikPak của anh (đang tải x%): tên" (xanh) hoặc "Chưa có trong PikPak của anh". Lời nhắc khoá TorBox trong bảng đổi thành "Thư viện → nguồn TorBox".

### 15ac. TorBox gói free: mở trang web; công tắc ẩn TorBox (20/12/2026 12:41; lúc viết CHƯA dựng [nay: đã dựng 0aea25a, vào 4.8])
- Sơn kiểm tra: gói free TorBox không có API key (trang Settings hiện "Upgrade to Access API"). Sơn hỏi đăng nhập thay khoá → từ chối (dùng phiên web để gọi API là lách giới hạn gói). Sơn chọn: chưa có khoá thì mở trang web TorBox + công tắc ẩn.
- `TorrentQuick.web(a, magnet)`: chép magnet (trong trình duyệt dùng `copyQuiet` để bảng magnet không bật lại), mở `https://torbox.app/dashboard` trong trình duyệt của app (đang ở trình duyệt thì `openTab`, tab mới). `TorrentQuick.torbox` không khoá → `web`.
- Bảng magnet: có khoá → "Xem trên TorBox"; không khoá → "Mở TorBox trên web". Nguồn Thư viện "TorBox": không khoá → mở web. Tab TorBox ở trang Torrent: không khoá, Thêm torrent → web; lời giải thích mới.
- `Prefs.torboxOn` (pref `torbox_on`, mặc định bật), công tắc "TorBox" ở Cài đặt → Mạng. Tắt: ẩn dòng trong bảng magnet, nguồn Thư viện, tab TorBox (3 tab như cũ, `TARGETS` thành trường thường; target đã lưu là torbox → Trên máy), mục danh sách TorBox.

### 15ad. Sửa treo (ANR) khi bấm tiêu đề Thư viện (20/12/2026 12:55; log Sơn gửi, bản thử 4.7)
- Log: "bg anr: Input dispatching timed out", main kẹt ở `Nas.route()` (MainActivity.sourceSheet:732) chờ khoá của đối tượng Nas đang bị luồng khác giữ trong `host()` (dò wifi nhà 1,5 s rồi Tailscale tới 6 s, khi ở ngoài và Tailscale tắt).
- Sửa `Nas`: `chosen/chosenAt/viaTs` volatile; `route()` và `resetRoute()` bỏ `synchronized`; `host()` trả ngay khi có đường còn hạn, còn dò thì dưới khoá riêng `probe` (`probeHost`), gán `chosen` sau cùng bằng biến cục bộ.

### 15ae. Torrent trên máy: phim đứng 0:00 khi bấm Xem (20/12/2026 13:00; video màn hình Sơn gửi)
- Torrent "Trên máy" 71 %, 2 MB/s, ~100 nguồn; bấm Xem → trình phát quay vòng, 0:00/0:00 (chưa đọc được chỉ mục). Nghi: MP4 để "moov" ở cuối file, dài hơn 2 mảnh cuối đã ưu tiên → trình phát chờ đọc dần từng mảnh.
- Sửa: `TorrentStream.edges()` ưu tiên TOP ≥16 MB mỗi đầu file (thay 5 mảnh đầu + 2 mảnh cuối), dùng ở `run()` và `choose()`; `window()` (Xem ngay) giữ 16 MB cuối thay 2 mảnh. Chưa xác nhận trên máy; nếu vẫn đứng: thử VLC, xin log.

### 15af. Torrent trên máy: tải tiếp chỗ cũ + Tạm dừng (20/12/2026 13:01)
- Sơn: torrent đang 71 % thì thấy lại từ 13–20 %. Danh sách torrent trên máy chỉ nằm trong bộ nhớ (`JOBS`); app bị đóng (ANR 12:53 hoặc hệ thống dọn) thì mất, thêm lại thì trước đây vào thư mục mới `torrent/<thời gian>` → tải từ đầu.
- Sửa: thư mục theo info hash `torrent/<btih hex>` (magnet: `btih()`; file .torrent: `fileHash()` qua `TorrentInfo`); thêm lại cùng torrent → libtorrent kiểm tra file sẵn có rồi tải tiếp. `start()` cũng trả job đang chạy cùng hash (magnet và .torrent của cùng torrent không thành 2 job). Chưa khôi phục tự động danh sách khi mở lại app (phải bấm Thêm lại).
- Bảng giữ torrent: dòng "Tạm dừng" / "Tải tiếp" (`TorrentStream.pause` → `TorrentHandle.pause()/resume()`, `Job.paused`, info "x% · Tạm dừng").

### 15ag. Groq thành bộ dịch chọn được (20/12/2026 13:17; Sơn: "là lựa chọn chứ ko phải dùng xong cái này mới đến cái kia"; lúc viết CHƯA dựng [nay: đã dựng 36064ee, vào 4.8])
- Pref `mt_engine` (prefs "settings") có 3 giá trị: "gemini" | "groq" | "local". `LocalMt.engine/setEngine/groqChosen/cloudName` (giữ `chosen()` = local).
- `AutoSub.cloud()`: chọn Groq → Groq trước; Groq hết lượt/khoá hỏng mà Gemini còn → Gemini. Chọn Gemini → như cũ (Gemini trước, Groq dự phòng). Dòng trạng thái không ghi "(Gemini hết lượt…)" khi Groq là bộ đã chọn.
- Menu AI (`AutoSubUi`) mục Bộ dịch: 3 dòng Gemini / Groq / Hy-MT3; `choose(c, engine, …)`; thiếu khoá → `noKey(a, "Groq"|"Gemini")`. Chữ mô tả các mục dịch dùng tên bộ đang chọn.
- Cài đặt › Phụ đề › Dịch phụ đề: thêm dòng "Groq (khoá của anh)" trong "Dịch bằng"; mục Groq đổi tên theo vai trò ("Dịch bằng Groq" / "Groq (đang dự phòng cho Gemini)").
- Video 13:11 (web HLS, VLC báo không phát được; ExoPlayer phát được): đoạn HLS ngụy trang ảnh → VLC không đọc. Sơn: "có exo rồi thì cũng ko là vấn đề". Không làm proxy riêng cho trang đó.
- Lưu ý: video 12:58 (torrent đứng 0:00) là ExoPlayer (thanh có 1x, hẹn giờ), không phải VLC.

### 15ah. Torrent: vào phim nhanh hơn (tìm chỉ mục MP4) + thẻ "Đang tải đầu phim" trên trình phát (20/12/2026 13:30; Sơn: "làm cả 2, thông báo không chiếm chỗ mà dễ nhìn"; lúc viết CHƯA dựng [nay: đã dựng 36064ee, vào 4.8])
- Video 13:22: lần 1 bấm Xem lúc 42 %, 2,1 MB/s → đứng 00:00 ~15 s (đang tải 32 MB hai đầu); lần 2 lúc 75 %, 8 MB/s → chạy ngay.
- `TorrentStream.edges(j, …)`: đầu 4 MB + đoán cuối 16 MB (TOP), ghi `Job.startNeed` (mảnh cần trước khi có hình) và `keepTailFrom`.
- `locateIndex(j)` (luồng "torrent-index", chỉ .mp4/.m4v/.mov; gọi sau khi bắt đầu và sau `choose`): đọc tiêu đề các hộp cấp 1 từ đầu file (`readAt` chờ đúng mảnh, tối đa 60 s/mảnh, size 64-bit, size 0) tới khi gặp "moov" → TOP đúng các mảnh moov, trả 16 MB đoán ở cuối về DEFAULT (Xem ngay: IGNORE), `startNeed` = đầu 4 MB + moov; moov ở đầu thì không giữ đuôi. `window()` giữ từ `keepTailFrom`.
- Đợi trong `source().read`: `Job.waitPiece/waitSince`. `TorrentStream.waitHint()` (đợi >0,7 s): "Đang tải đầu phim x/y MB · tốc độ · n nguồn" + tiến độ (khi `startNeed` chưa đủ), "Đang tải đoạn phim tiếp theo · …", "Chưa có nguồn nào chia sẻ, đang tìm…", "Torrent đang tạm dừng…".
- `TorrentHint.attach(activity)` (gọi trong onCreate của PlayerActivity và VlcPlayerActivity, sau setContentView): viên thuốc đen mờ 70 %, chữ trắng 12,5sp đậm một dòng, vạch tiến độ 2 dp màu accent, ở giữa màn hình dịch xuống 64 dp (dưới nút phát/vòng quay), hiện/ẩn mờ dần, làm mới 0,5 s, không bắt chạm.

### 15ai. Số seed / leech của torrent (20/12/2026 13:36; Sơn: "cho thêm seeder và leecher để biết chọn nguồn khác"; lúc viết CHƯA dựng [nay: đã dựng 36064ee, vào 4.8])
- `TrackerScrape.java` mới: tracker lấy từ `tr=` của magnet và danh sách announce của .torrent (`TorrentInfo.trackers()`); hỏi tối đa 8 tracker song song, chờ ≤6 s: UDP (BEP 15: connect 0x41727101980 → scrape action 2) và HTTP (đổi "announce" → "scrape", đọc `8:completei…e`, `10:incompletei…e`); lấy số lớn nhất. `text()`: "120 seed · 35 leech", 0 seed → "không ai giữ đủ file…", <5 → "ít người chia sẻ, có thể chậm" (chữ cam), không tracker → "chỉ tìm nguồn qua DHT".
- Hiện ở: bảng magnet trong trình duyệt (dòng dưới tiêu đề), hộp chờ Xem ngay (dòng thứ 3), bảng "Chọn video trong torrent" (Xem ngay), bảng chọn file (`TorrentPick.show(a, magnet, data, …)`, dưới dòng đếm file). Helper `TorrentQuick.swarmLine/swarmInto`.

### 15aj. Viên báo torrent thu nhỏ ở góc (20/12/2026 14:09; Sơn: "hơi chiếm chỗ… 1 viên nhỏ nhấn vào thì nở ra rồi mấy giây thu nhỏ"; lúc viết CHƯA dựng [nay: vào 4.8])
- `TorrentHint` viết lại: viên nhỏ góc trên phải (dưới hàng nút trên 64 dp, cách lề phải 12 dp), nền đen 60 %, vòng quay 12 dp + chữ ngắn 11,5sp ("62%" khi tải đầu phim, "2.3 MB/s" khi chờ đoạn tiếp, "0 nguồn", "Tạm dừng"). Bấm → nở ra câu đầy đủ + vạch tiến độ, 4 s sau tự thu lại (bấm lần nữa cũng thu). `waitHint()` trả thêm phần tử thứ 3 là chữ ngắn.

### 15ak. VLC đọc HLS có "đầu giả" + tự chuyển ExoPlayer (20/12/2026 14:50; phát hành 4.8.1)
- `HlsProxy.java` mới: `wrap(url, referer, ua, cookie)` (gọi ngoài luồng chính) đọc playlist bằng header của trang; không phải HLS → null. Trả địa chỉ `LocalServer` của playlist đã viết lại:
  - master: mỗi biến thể / `#EXT-X-MEDIA` / `#EXT-X-I-FRAME-STREAM-INF` URI → playlist con của proxy (đọc lười, mỗi lần đọc lại tải lại → live chạy được).
  - media: bỏ `#EXT-X-KEY` AES-128 (proxy giải mã), giữ SAMPLE-AES nguyên; bỏ `#EXT-X-BYTERANGE` (proxy tự tải đúng đoạn); `#EXT-X-MAP` → init của proxy; mỗi đoạn → `s<k>.ts` (hoặc `.m4s` khi fMP4).
  - Mỗi đoạn: `HlsGrab.bytes` (giải AES-128) → `HlsGrab.tsStart` cắt đầu giả (không cắt với fMP4) → giữ 8 đoạn gần nhất trong bộ nhớ, tải trước 2 đoạn kế (3 luồng).
  - `LocalServer.mime`: `.m3u8` → application/vnd.apple.mpegurl, `.m4s` → video/iso.segment.
- `VlcPlayerActivity`, sự kiện `EncounteredError` (khi không có pipe AI, sau fallback cũ): link http (không phải 127.0.0.1) → thử một lần qua `HlsProxy` ở đúng vị trí; không phải HLS hoặc vẫn lỗi → `toExo(at)`: mở `PlayerActivity` với cùng extras, url gốc, `resume` = vị trí, toast "VLC không đọc được, chuyển sang ExoPlayer", đóng VLC.
- Không sửa VLC/ffmpeg. PlayerM dùng y hệt (PlayerM HANDOFF mục 15a).
- 20/12 15:13 Sơn xác nhận: **VLC đã đọc được** luồng HLS đầu giả (4.8.1), chỉ chậm hơn ExoPlayer. Em đề xuất làm nhanh (nhớ máy chủ cần làm sạch, tải trước 3 đoạn, đưa dữ liệu dần, giảm đệm VLC) → Sơn 15:23: "thôi ko cần, muốn nhanh thì dùng exo, như vậy là ổn" → KHÔNG làm.

### 15al. Sửa tràn bộ nhớ (OutOfMemoryError) của HlsProxy (20/12/2026 15:35; log Sơn gửi, bản 4.8.1; phát hành 4.8.2)
- Log: `OutOfMemoryError … 14893072 byte` trong `HlsGrab.readAll` ← `HlsProxy.load` (luồng tải trước). Nguyên nhân: mỗi `Piece` giữ mảng `data` mãi (mọi đoạn đã xem nằm trong RAM, đoạn 4K ~15 MB) + 8 đoạn trong bộ nhớ đệm + tải trước trùng nhau + `ByteArrayOutputStream` nhân đôi khi lớn dần → chạm trần 512 MB.
- Sửa: đoạn ghi ra file `cache/hls-proxy/<phim>/p<n>.bin`, giữ 10 file mới nhất (cũ thì xoá), mỗi lần `wrap` xoá thư mục phim trước; `Piece` không giữ dữ liệu, mở file khi đọc; khoá theo đoạn (`busy`) để VLC và luồng tải trước không tải trùng; `HlsGrab.readAll(in, Content-Length)` cấp sẵn đủ chỗ. `HlsProxy.wrap(ctx, …)` thêm Context.

### 15am. Thêm 4 nhóm mô hình AI (20/12/2026 16:00–16:40; Sơn: "làm cả 4, test build trước, kéo mô hình về github của anh")
- **sherpa-onnx 2.0.3 → 2.0.4** (`build.yml`, SHA AAR `1a0408dd…5efc`): cần cho bộ giải mã KDA của Haas-ja (#4310); API Java chỉ thêm lớp, không đổi gì app đang dùng.
- **CI** bước mới "Mô hình nghe thêm…": tải từ k2-fsa/sherpa-onnx (asr-models, speech-enhancement-models), kiểm sha256 TỪNG FILE, đặt tên phẳng rồi `gh release upload` lên `asr-models` của readerPM-Public-APK (chỉ phần thiếu; xoá ngay):
  - Qwen3-ASR 0.6B int8 2026-03-25 (Apache-2.0): `qwen3-asr-{conv_frontend.onnx, encoder.int8.onnx, decoder.int8.onnx (756 MB), merges.txt, tokenizer_config.json, vocab.json, LICENSE.txt}`.
  - Haas-ja-v1.0 int8 (Third Intelligence, Apache-2.0): `haas-ja-{encoder.int8.onnx (652 MB), decoder.int8.onnx, joiner.int8.onnx, tokens.txt, README.md, LICENSE.txt}`.
  - Moonshine quantized 2026-02-27: `moonshine-{ja,ko}` (tiny), `moonshine-{zh,vi}` (base) `-{encoder_model.ort, decoder_model_merged.ort, tokens.txt}`, `moonshine-LICENSE.txt` (tiếng khác tiếng Anh: Moonshine Community License, KHÔNG thương mại → Sơn dùng riêng).
  - DPDFNet2 16 kHz (Ceva, Apache-2.0): `dpdfnet2.onnx`, `dpdfnet-LICENSE.txt`.
  - Kế hoạch ban đầu "tách tiếng UVR/Spleeter": API Java của sherpa-onnx không có source separation → dùng bộ lọc tiếng DPDFNet (OfflineSpeechDenoiser) thay.
- **ModelPack** (sha/size đã tính từ file thật): `QWEN3` (kèm silero riêng, thư mục con `tokenizer/`; download tạo thư mục cha cho file), `HAAS`, `MOON_JA/KO/ZH/VI` (`moonFor(lang)`), `DENOISE`; `ALL` có đủ (trang Thư mục mô hình tự liệt kê).
- **Prefs**: `ai_asr` ("auto" | "qwen3"), `ai_denoise` (mặc định bật, chỉ chạy khi đã tải DPDFNet).
- **AutoSub**:
  - `qwen` (chọn Qwen3 + đã tải): `makeAlt("qwen3")` ngay từ đầu, VAD lấy silero của gói Qwen3, câu lưu riêng (`qwen3:` + phim), không bỏ phiếu ngôn ngữ; tiếng của câu lấy từ `getLang()` (qua `iso2`).
  - Haas: `useHaas("ja")` khi đã tải → lúc mở (ngôn ngữ đã biết) hoặc khi bỏ phiếu xong ra tiếng Nhật → `toAlt("haas")` + `redoAhead("haas")` (như Parakeet); qua `louder()`.
  - Moonshine: `useMoon(lang)` chỉ khi **nghe khi phát** (`!ahead`) và có gói tiếng đó (ja chỉ khi chưa có Haas); phim tiếng Việt nghe khi phát + có `MOON_VI` → Moonshine thay Zipformer.
  - DPDFNet: `denoiser` tạo lúc mở mô hình; mỗi câu (sau VAD, trước khi nghe) qua `clean()`.
  - `redoAhead(String asr)`; dòng trạng thái và tên .srt theo `engineName()` (`qwen3asr`, `haasja`, `moonshine`); `subLabel` hiểu tên mới.
  - `AutoSub.pack(ctx, target)` → Qwen3 khi chọn + đã tải (PlayerActivity, VlcPlayerActivity, AutoSubUi.canStart dùng bản này).
- **Giao diện**: Cài đặt › Phụ đề › Phụ đề AI trên máy: mục Haas-ja, Qwen3-ASR (+ "Bộ nghe phim": Tự chọn / Qwen3-ASR), Moonshine (4 gói), Lọc nhạc nền (DPDFNet + công tắc). Menu AI trong trình phát: mục "Bộ nghe" (khi đã tải Qwen3) để đổi qua lại so sánh. Giới thiệu › Nguồn mô hình AI: thêm 4 nguồn.
- Chưa biên dịch thử trước khi dựng; chưa thử trên máy. Lần dựng đầu sẽ tải ~2,3 GB mô hình lên release (lâu hơn bình thường).
- **Đã dựng bản thử** (tag `test`): run `50606033844`, commit `7c40295` (run trước `50605471693` lỗi biên dịch thừa ")" ở tên .srt nhưng bước CI đã tải xong mô hình). Đã kiểm trên release `asr-models`: qwen3-asr-*, haas-ja-*, moonshine-{ja,ko,zh,vi}-*, moonshine-LICENSE.txt, dpdfnet2.onnx đều có, đúng cỡ. Chưa thử trên máy.

### 15an. App thoát khi đổi Groq → Hy-MT3 mà không có log (20/12/2026 17:00; lúc viết CHƯA dựng [nay: đã dựng 0f8f435, chỉ ở bản thử])
- Sơn: đang xem (VLC, phim Nhật) đổi bộ dịch Groq → Hy-MT3 thì app thoát; "Log lỗi gần nhất" không có gì. Nghi: mở Hy-MT3 (GGUF 1,35 GB, llama.cpp) cùng lúc VLC + mô hình nghe (có thể Haas 652 MB) → hệ thống Huawei giết vì bộ nhớ mà không gắn lý do quen (reason khác/0) hoặc lỗi native; `exitReason` cũ bỏ qua lý do lạ.
- `CrashLog`: `mark(ctx, việc)` (ghi việc đang làm + RAM máy trống/tổng, Java, native heap, `commit()` ngay) và `done(ctx)`; gọi quanh `LocalMt.open` (nInit) và `AutoSub.ensureModel`. Lần mở app sau, `checkExit` đọc dấu này: lần thoát xảy ra sau dấu → luôn ghi log (kể cả lý do không tên) kèm dòng "Lúc đó app đang: …". `exitReason`: lý do không có trong danh sách mà app đang trên màn hình → ghi "Hệ thống đóng app lúc đang mở (reason=N)"; bỏ qua EXIT_SELF, USER_REQUESTED, PACKAGE_UPDATED.
- Sơn hỏi vì sao Hy-MT3 chậm hơn Gemini/Groq: đã giải thích (CPU điện thoại sinh từng chữ ~vài chục token/giây; Gemini/Groq chạy trên máy chủ chuyên dụng hàng trăm–nghìn token/giây; mạng chỉ thêm ~0,5 s mỗi lô 50 câu).

### 15ao. Giao diện Fragma: 5 phần, gom một dòng (21/12/2026 21:20; Sơn: "em làm luôn cả 5 mục đi, gom lại 1 dòng \"Giao diện Fragma\""; 21:26 Sơn nói "Build": dựng lên tag test)
- **Nguồn:** Fragma UI (github minh-kendo25/Fragma-UI, MIT, React/CSS cho web). Chỉ lấy kiểu dáng và chuyển động từ các file `src/pieces/*.tsx`, viết lại bằng Java/Android, không chép code. Ghi nguồn trong Giới thiệu › Giấy phép (dòng "Fragma UI") và dòng chân trang.
- **Cài đặt › Giao diện › Giao diện Fragma** (trang con `page=fragma` trong `SettingsActivity.fragmaPage()`): công tắc chính (mặc định TẮT = giao diện cũ y như trước); khi bật có 5 công tắc riêng (mặc định bật cả 5) và chọn kiểu thanh tab Orbit / Liquid (mặc định) / Bubble. Lưu ở prefs `fragma` (`Fragma.java`: `on`, `tabs/player/library/files/login`, `tab_style`). Đổi qua lại không mất dữ liệu; mỗi màn nhận kiểu mới khi hiện lại (thanh tab đổi ngay khi quay về màn, `NavBar.attach` → `LiquidTabBar.setStyle`).
- **1. Thanh tab** (`LiquidTabBar`, thanh 5 tab dưới đáy dùng chung mọi màn: Thư viện, Telegram, Duyệt web, Tải xuống, Cài đặt): thêm `style` 0 = kính lỏng cũ, 1 Orbit (OrbitDock: tab chọn nở thành viên màu có icon + chữ, tab khác chỉ icon; bố cục tính lại theo lò xo), 2 Liquid (LiquidDock: bong bóng kính cao hơn thanh, gradient trắng + màu bộ, viền sáng, lò xo nảy nhẹ, icon tab chọn phóng 1,22, chữ luôn hiện, kéo bong bóng được), 3 Bubble (BubbleNav: tab chọn nổi lên 16 dp thành ô màu bo 19 dp có bóng, chữ hiện dưới, tab khác chỉ icon). Màu: `accent`/`on_accent`/`icon2` của bộ đang dùng (kỳ lân, phượng hoàng, rồng biển; sáng/tối). Máy tắt hiệu ứng (`Fx.reduced`) → nhảy thẳng, không lò xo. Thanh viên PillTabs trong các màn (Telegram, Torrent…) không đổi.
- **2. Trình phát** (`FragmaPlayer`): Mist Player: nút tua lùi/tới tròn kính, nút phát tròn màu bộ với icon `on_accent`, nhún khi bấm, dải kính bo tròn sau hàng nút (VLC); ExoPlayer: nút phát, Trước/Sau, thanh thời gian (`DefaultTimeBar`) theo màu bộ. Chapter Track: **chỉ VLC** (ExoPlayer không cho danh sách chương): phim có ≥2 chương (`MediaPlayer.getChapters(-1)`, đã kiểm API trong libvlc-all 3.7.6) → dải khối chương có tên phía trên thanh tua, khối đang xem sáng màu, dòng "02 / 07 · tên chương" chữ nghiêng; bấm khối để nhảy (`jumpTo`). Phim không có chương thì không hiện gì.
- **3. Thư viện phim** (`ReelDeck`, gắn trong `BrowseAdapter.bindShelf`): các hàng "Tiếp tục xem", "Danh sách của tôi" thành kệ xoay kiểu cuộn phim: bìa 150 dp chồng lên nhau 20 %, bìa giữa nằm trên, các bìa khác xoay ≤40°, nhỏ lại, tối dần; vuốt dừng đúng bìa (PagerSnapHelper); tiêu đề hàng thêm "02 / 07". Bấm, bấm giữ như cũ. Lưới phim chính không đổi.
- **4. Duyệt tệp** (`BrowseAdapter.fragmaRow`): hàng thư mục/tệp PikPak và NAS (cùng adapter) thành hàng kính bo 16 dp, icon thư mục trong ô màu nhạt, mũi tên vào thư mục, nhún khi bấm. Tắt thì trả lại nền `bg_row`.
- **5. Đăng nhập** (`FragmaLogin`, `OtpView`): màn đăng nhập PikPak kiểu Night Login: nền phát sáng màu bộ, khung kính, tranh "bầu trời" có hành tinh phát sáng và vành nghiêng, ô nhập bo 14 dp, nút Đăng nhập màu bộ. Ô nhập mã (Fusion OTP) dùng ở đăng nhập Telegram (app không có ô mã cho PikPak): ô kính gradient, viền sáng và chữ phát sáng khi đã nhập.
- **Kiểm tra:** javac như 15j (sherpa 2.0.3 nên mốc lỗi mới 1657 ở `0f8f435`); file mới `Fragma`, `FragmaPlayer` không lỗi; các lỗi còn lại ở file đụng tới đều là thiếu stub (RecyclerView, media3-ui, Material; Google Maven bị chặn trong máy dựng thử nên không lấy được). Thêm libvlc-all 3.7.6 vào classpath: các dòng VLC mới không lỗi. **Chưa chạy trên máy, chưa dựng.**
- **Còn để Sơn chọn sau khi thử:** độ đậm của nền kính trong chế độ sáng; có muốn thêm thanh chương cho ExoPlayer bằng mốc tự đặt không (hiện không có).
- **Đã dựng (21/12/2026 21:30):** commit `dad29ef`, run `50822099582` thành công. Tag test: `readerPM-arm64-v8a.apk` 93.675.816 byte, chứng chỉ SHA-256 c7506ac4…a676 (trùng bản latest), dex có `Fragma`, `FragmaPlayer$ChapterTrack`, `FragmaLogin$Sky`, nguồn Fragma UI. Gồm cả 15am, 15an. Không gộp main; latest vẫn 4.8.2. Chưa thử trên máy.
- **Sửa sau khi Sơn thử (21/12 21:35, video quay màn hình; em chỉ xem ảnh tách từ video bằng ffmpeg, không nghe):** Sơn: "Cái liquid hình như bị lỗi", "Cả ba thanh tab mới đều bị". Thấy trong ảnh: (1) ở trang Giao diện Fragma, bấm chọn kiểu nào (cả 3 kiểu) thì thanh tab hiện ra đè lên các hàng của trang con (trang con vốn không có thanh) vì `fragmaPage()` gọi `NavBar.attach(..., true)` → bỏ lời gọi đó, kiểu mới hiện khi quay về màn trước; (2) Liquid: bong bóng cao 70 dp, rộng 1,18 ô nên tràn ra ngoài thanh, ở tab đầu/cuối bị cắt ở đầu bo tròn, chữ màu bộ trên bong bóng màu bộ khó đọc → bong bóng nằm gọn trong thanh (cao 54 dp, rộng ≈ 1 ô, kẹp không vượt hai đầu thanh), bóng đổ nhẹ hơn, sắc màu nhạt hơn, chữ tab đang chọn dùng màu chữ của giao diện, icon phóng 1,12 thay 1,22. Commit `[skip ci]`, chưa dựng.
- **21:37 Sơn: "thanh trượt lên xuống"** (video thứ hai): đó là tự ẩn thanh khi cuộn có từ trước (`Glass.scrolled`, #212), áp cho mọi kiểu. Hỏi thêm công tắc / luôn đứng yên / giữ như cũ → **21:41 Sơn chọn "Giữ như cũ"**, không đổi gì.
- **21:41 Sơn hỏi "có bị lại lỗi mất thanh tab không" → 21:43 "Sửa luôn":** thanh có thể kẹt ẩn khi (a) cuộn xuống cho thanh ẩn rồi sang tab khác, quay về vẫn ẩn; (b) thanh đang ẩn mà danh sách ngắn lại, không cuộn được. Sửa: `NavBar.attach` (mỗi lần mở/quay về màn) gọi `Glass.reveal` hiện thanh ngay; `Glass.scrolled` nhớ danh sách vừa làm thanh ẩn (tag `nav_list`, WeakReference), sau mỗi lần dàn trang (`unstick`) nếu danh sách đó đã về đầu, không cuộn được nữa hay không còn hiện thì thanh trượt lên lại. Vẫn giữ trượt khi cuộn như Sơn chọn. Thanh của khung chat Telegram (tự đặt, `floatOver=false`) không đổi. `[skip ci]`, chưa dựng; gom chung với 2 chỗ sửa trên.
- **21:46 Sơn nói "build"** cho 3 chỗ sửa thanh tab: dựng lên tag `test` (kết quả dòng dưới).
- **Đã dựng (21/12/2026 21:49):** commit `bc59ab3`, run `50825822768` thành công. Tag test: `readerPM-arm64-v8a.apk` 93.675.328 byte, chứng chỉ SHA-256 c7506ac4…a676, dex có code mới (`unstick`, `nav_list`). Gồm Giao diện Fragma + 3 chỗ sửa thanh tab + 15am/15an. Không gộp main; latest vẫn 4.8.2. Chưa thử trên máy.

## 18. readerPM cho iPhone (22/12/2026, ĐÃ CHUYỂN sang repo `PrimoGin/readerPM-iOS`, mục này chỉ là lịch sử)
**Sơn chốt (11:18):** làm PikPak, NAS, lõi VLC, phụ đề, dịch Gemini/Groq; làm Telegram; phụ đề AI chỉ mô hình nhẹ; trình duyệt bắt link (nghiên cứu); tải video: cách 1 (bắt link) + thử cách 2 (gắn Python + yt-dlp). **BỎ:** torrent, tải nền, tự cập nhật trong app, dịch trên máy (Hy-MT3), mô hình nặng (Qwen3, Haas, Parakeet).
- Viết lại bằng Swift/SwiftUI, repo private riêng (Sơn tạo); dựng .ipa bằng GitHub Actions máy macOS (phút tính đắt hơn Linux → gom việc rồi mới dựng). Cài như readestPM: Apple ID miễn phí, 7 ngày, tối đa 3 app/máy.
- **Minh hoạ:** https://claude.ai/artifact/UnrRBgVAYFknGXtbrC4Tty (Thư viện, Trình duyệt, Tải về, Phụ đề AI, Trình phát; màu bộ Kỳ lân tối). Chờ Sơn duyệt.
- **Bắt link (cách 1):** WKWebView không có shouldInterceptRequest. `ios/capture.js` chèn bằng WKUserScript (atDocumentStart, forMainFrameOnly=false, content world = page): hook fetch/XHR (đuôi + Content-Type), HTMLMediaElement.src, loadstart/play, PerformanceObserver, Worker dạng blob → `webkit.messageHandlers.media`. Lấy cookie bằng WKHTTPCookieStore. Thử `ios/capture_test.py` trên CHROMIUM (chưa phải WebKit): 7/7 ca bắt được (m3u8 gốc, thẻ source, XHR kiểu hls.js, link không đuôi, iframe khác tên miền, worker, worker không đuôi). Không bắt được: worker không phải blob, trang chống hook, DRM (không làm).
- **yt-dlp (cách 2), số đo thật:** Python 3.13-b20 iOS (BeeWare Python-Apple-support) rút gọn (bỏ test, idlelib, tkinter, unittest, ensurepip…) + yt-dlp 2026.12.12 = **11,4 MB nén** (~34 MB sau cài). yt-dlp vẫn nạp được khi chặn các gói đã bỏ (thử Python 3.13 trên Linux). YouTube cần bộ chạy JS: thử plugin yt-dlp-apple-webkit-jsi. yt-dlp để trong Documents để tự tải bản mới. Tải và ghép làm trong app (URLSession + ffmpeg dạng thư viện, không chạy được chương trình con).
- **Cỡ các phần khác (arm64, nén):** MobileVLCKit 3.6.0 14,5 MB; TDLibFramework 1.8.71 22,7 MB; sherpa-onnx + onnxruntime ước ~11 MB (theo bản Android). Cả .ipa ước 65–75 MB, chưa kể mô hình tải riêng.
- Thứ tự: (1) PikPak, NAS, VLC, phụ đề, Gemini/Groq; (2) trình duyệt + tải + thử yt-dlp; (3) phụ đề AI SenseVoice/Moonshine; (4) Telegram.
