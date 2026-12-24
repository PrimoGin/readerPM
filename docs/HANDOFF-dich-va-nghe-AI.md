# HANDOFF nhỏ: dịch phụ đề và nghe AI (từ readerPM Android)

Viết 24/12/2026 11:05, cho phiên làm **readerPM-iOS** và **PlayerM** (Windows). Chép phần cần vào HANDOFF của repo mình.
Mã mẫu: repo `PrimoGin/readerPM`, nhánh `claude/project-thread-4u05yu`, `app/src/main/java/com/sonhoang/pikpakreader/`: `Gemini.java`, `Groq.java`, `AutoSub.java`, `ModelPack.java`; HANDOFF mục 15ap–15as.

**Mức tin cậy:** phần dịch đã gọi API thật một lần (24/12, 10:20–10:40), chất lượng do Claude đọc và chấm. Cohere Nano mới thử trên máy chủ. Mã Android chưa được Sơn xác nhận trên máy. Dựng bản: chỉ khi Sơn nói "build".

## 1. Dịch bằng Gemini

Hạn mức gói miễn phí của khoá Sơn, tính riêng từng mô hình (ngày tính theo giờ Los Angeles):

| Mô hình | Lượt/phút | Lượt/ngày | thinkingLevel | Kết quả thử |
|---|---|---|---|---|
| Gemini 4 Hydrogen | 5 | 20 | `low` (không có minimal) | tự nhiên nhất, 2–9 s |
| Gemini 3 Flash | 5 | 20 | `minimal` | tốt, 2–5 s |
| Gemini Helium (`gemini-helium`) | 5 | 20 | `minimal` | hay ngang Hydrogen, hay quá tải |
| Gemini 3.8 Flash | 5 | 20 | `low` (gửi minimal bị lỗi 400) | tốt, quá tải nặng |
| Gemini 3.1 Flash Lite | 15 | 500 | `minimal` | tốt, thường 2–5 s |
| Gemini 3.5 Flash Lite | 15 | 500 | `minimal` | được, đôi lúc dính chữ |
| Gemma 4 31B (`gemma-4-31b-it`) | 30 | 14.400 | `minimal` | dịch tốt, quá tải gần như liên tục, 31–50 s |
| Gemma 4 26B (`gemma-4-26b-a4b-it`) | 30 | 14.400 | `minimal` | khá, có lúc trả danh sách rỗng, 13–59 s |
| Gemini 3.6 Flash | 5 | 20 | `minimal` | kém nhất, chậm |

Gemma chỉ nhận 16.000 token/phút. Cả 9 dùng chung khoá và địa chỉ `v1beta/models/<id>:generateContent`, đều nhận `systemInstruction` và `responseSchema`.

**Thứ tự gọi**
- Đoạn từ 20 câu trở lên: 4 Hydrogen → 3 Flash → Helium → 3.8 Flash → 3.1 Lite → 3.5 Lite → Gemma 31B → Gemma 26B → 3.6 Flash.
- Dưới 20 câu (nghe trực tiếp): 3.1 Lite → 3.5 Lite → các bản 20 lượt → Gemma.
- Mỗi đoạn tối đa 50 câu, kèm 6 câu trước đã dịch làm ngữ cảnh.

**Luật bắt buộc**
1. Lấy id từ `GET v1beta/models` rồi khớp theo tên, đừng viết chết id: có bản `-preview`, và Helium không có số trong tên. Thêm mô hình mới thì phải hỏi lại danh sách đã lưu.
2. 429 theo ngày (`PerDay`, `limit: 0`): bỏ mô hình đó đến hết ngày. 429 theo phút: nghỉ ít nhất 1 phút.
3. 5xx: nghỉ mô hình đó 5 phút, chuyển ngay đoạn cho mô hình sau, không trừ lượt trong app.
4. Quá 40 s (Gemma 90 s): bỏ, nghỉ 10 phút, chuyển mô hình.
5. Mã 200 vẫn có thể trả `[]` hoặc thiếu câu: nếu thiếu quá nửa thì đưa mô hình khác. Không làm thì mất câu dịch.
6. Tối đa đổi 4 lần mỗi đoạn, hết thì báo lỗi rồi thử lại sau.
7. Lỗi 400 nhắc `thinking` hoặc `schema`: bỏ đúng phần đó, gửi lại một lần, nhớ cho lần sau.
8. JSON bị cắt giữa chừng: giữ các cặp `{"i","t"}` còn nguyên, hỏi lại câu thiếu.
9. Bỏ các `part` có `thought: true`. `temperature` 0.15.

**Lời dặn (systemInstruction), giữ nguyên tiếng Anh**
> You translate film subtitles into natural, spoken Vietnamese. The input is JSON: "context" holds earlier lines with their translations (for reference only, do not return them) and "lines" holds the lines to translate, each with an index i. The lines come from automatic speech recognition and may contain mistakes or cut sentences: use the context to guess what was meant. Keep each translation short like a subtitle, {TÊN}, and pick Vietnamese pronouns that fit the speakers when the context shows them. Return a JSON array with exactly one object {"i": index, "t": translation} for every input line, in the same order, and nothing else.

`{TÊN}` theo tiếng phim:
- Trung: `write Chinese names of people, places, sects, martial arts moves and treasures in their Sino-Vietnamese (Hán-Việt) reading with capitals, e.g. 李逍遥 -> Lý Tiêu Dao, 峨眉派 -> phái Nga Mi, never in Pinyin; translate idioms and lines of poetry by their meaning (a well-known Hán-Việt idiom may stay as it is)`
- Nhật: `write Japanese names in romaji (e.g. Tanaka Yuki), never translate their meaning, and leave out honorifics like -san or -chan unless they matter`
- Tiếng khác: `keep names as they are`

Đầu vào: `{"context":[{"text","translation"}],"lines":[{"i","text"}]}`. Schema trả về: mảng `{i: INTEGER, t: STRING}`, cả hai bắt buộc.

## 2. Dịch bằng Groq (dự phòng)
- Từ 14/12/2026: 10 lượt/phút, 100 lượt/ngày, 8.000 token/phút mỗi mô hình. Gọi cách nhau ít nhất 6,3 s.
- Còn `openai/gpt-oss-120b` (mặc định) và `qwen/qwen3.8-27b`. Llama 3.3 70B, Qwen3 32B, Kimi K2 đã tắt: khoá cài đặt cũ lưu các tên này phải đưa về mặc định.
- Sơn muốn Groq là một **lựa chọn** trong mục Bộ dịch. Chỉ tự chuyển sang bộ kia khi bộ đang chọn hết lượt ngày hoặc khoá bị từ chối.

## 3. Bộ nghe Cohere Transcribe 2.0 Nano
- 14 tiếng (vi en ja ko zh fr de es it pt nl pl el ar), có dấu câu, Apache-2.0. Trên máy chủ 2 luồng: 1 phút tiếng mất khoảng 5 s, RAM 1,7 GB. Chiếm khoảng 955 MB.
- **sherpa-onnx 2.0.4 không đọc được file gốc**. Dùng bản đã bọc trong release `asr-models` của `PrimoGin/readerPM-Public-APK` (giải nén gzip rồi kiểm sha256):
  - `cohere-nano-encoder.int8.onnx.gz` → `178e6ab1e93f4e3f19fcaef52d7051c18fa948ada3546018881d6beee968d04a`
  - `cohere-nano-decoder.int8.onnx.gz` → `002d10a92376fc06bd10a83974fc464349eea85f693912be4432ba4f01f1ffd9`
  - `cohere-nano-tokens.txt` → `21ab6cd6f8e45f78021764f2e904e66434ff3a82508463a7f0a218eada320899`
- Bản bọc làm riêng cho 2.0.4. Lên sherpa-onnx mới hơn thì thử lại, có thể phải dùng file gốc. Script: `tools/wrap_cohere_nano.py`.
- Trong bản bọc, `use_itn = 0` nghĩa là **tự nhận tiếng**; biết tiếng phim thì đặt `language` và `use_itn = 1` theo từng câu (`stream.setOption`), nghe chắc hơn.
- 2.0.4 cắt ở 6 token/giây, người nói nhanh bị cụt câu: câu nào chạm trần thì nghe lại với đoạn im lặng nối sau (dài bằng câu + 3 s), lấy kết quả dài hơn.
- Nano không cho biết đã nghe tiếng gì: đoán theo chữ viết (kana, hangul, chữ Hán, dấu tiếng Việt); 12 câu dài mà 3/4 giống nhau thì giữ cố định.
- Nên dùng: Hàn, hoặc khi cần một mô hình cho nhiều tiếng. Nhật dùng Haas-ja, Việt dùng Zipformer, Anh dùng Parakeet (Sơn đã khen), Trung dùng Qwen3-ASR hoặc SenseVoice.

## 4. Riêng từng bản
- **iOS:** Sơn chốt chỉ dùng mô hình nghe nhẹ (SenseVoice, Moonshine). Nano nặng 955 MB và tốn RAM: **hỏi Sơn trước**, chưa đo trên iPhone. Phần dịch dùng được ngay. Khoá lưu Keychain.
- **PlayerM (Windows):** máy bàn chạy Nano thoải mái hơn, nhưng vẫn phải kiểm phiên bản sherpa-onnx đang dùng. Khoá lưu bằng DPAPI hoặc Credential Manager.
- **Cả hai:** khoá do Sơn tự nhập trong app; không gửi qua chat, không ghi vào log, HANDOFF hay repo (các repo đang công khai). Cần thử API thì để khoá tạm trong GitHub Secret, thử xong xoá. Gói miễn phí của Google có thể dùng nội dung gửi lên để huấn luyện.
