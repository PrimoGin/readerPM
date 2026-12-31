# Mô hình app đang dùng

Cập nhật file này mỗi khi đổi mô hình. Việc hẹn giờ "Dò bản mới mô hình readerPM" (sáng thứ Hai, chỉ đọc và báo) so với bảng này.

| Mô hình | Bản đang dùng | Nguồn |
|---|---|---|
| Bộ chạy sherpa-onnx | 2.0.4 | github.com/k2-fsa/sherpa-onnx |
| SenseVoice (Trung, Anh, Nhật, Hàn, Quảng Đông) | int8 2024-07-17 | sherpa-onnx, release `asr-models` |
| Zipformer tiếng Việt | int8 2025-04-20 | sherpa-onnx |
| Parakeet Ultra (Anh, châu Âu) | int8, 0.6b-ultra | sherpa-onnx, moondream/parakeet-ultra |
| Haas-ja (Nhật) | v1.5, 4 bit, kiểu "intended" | sherpa-onnx, third-intelligence/Haas-ja-v1.5 |
| Cohere Transcribe Nano (14 tiếng) | 2.0, int8, bọc lại | sherpa-onnx, CohereLabs |
| Qwen3-ASR 0.6B (30 tiếng) | int8 2026-03-25 | sherpa-onnx, Qwen |
| Moonshine ja, ko (tiny), zh, vi (base) | quantized 2026-02-27 | sherpa-onnx |
| TinyASR ja, vi, zh, ko, en-ru-uk | commit c2e03f2 | github.com/dkaraush/tinyasr |
| DPDFNet2 16 kHz (lọc nhạc nền) | dpdfnet2.onnx | sherpa-onnx |
| Hy-MT3 1.8B (dịch trên máy) | Q4_K_M | huggingface.co/tencent/Hy-MT3-1.8B-GGUF |
| llama.cpp (chạy Hy-MT3) | b12939 | github.com/ggml-org/llama.cpp |
| Dịch qua mạng | Gemini (app tự nhận theo danh sách của Google), Groq gpt-oss-120b và qwen3.8-27b | |

## Đã biết, bỏ qua
- Kanaria v1.0 (Parakeet Inc, tiếng Nhật): ngang Haas-ja v1.0, nhanh hơn, nhưng sherpa-onnx chưa chạy được. Nhắc lại khi sherpa-onnx hỗ trợ.
- SenseVoice 2025-09-09, Parakeet Redux: có trong sherpa-onnx, chưa đo, chưa có lý do đổi.
- **BKAI `bkai-gipformer-rs`** (tra 31/12/2026): chỉ tiếng Việt, Zipformer 68,6M, int8 79 MB (có bản ONNX), chữ thường không dấu câu, CC BY-NC (chỉ dùng phi thương mại). **Đã đo 31/12: hơn Zipformer đang dùng ở cả 6 bộ thử, chạy thẳng bằng sherpa-onnx 2.0.4, thay được qua `ci/models.json`** (HANDOFF 15cr). Chờ Sơn chọn.
- **Whisper large-v3 / turbo** (tra 31/12/2026): sherpa-onnx chạy được, nhưng int8 khoảng 1,8 GB / 1 GB, luôn tính cửa sổ 30 giây, hay bịa chữ ở đoạn im. Không đưa vào máy. Có thể gọi qua Groq (khoá đã có trong app): chưa làm, chờ Sơn chọn. Đã đo 31/12 (HANDOFF 15cr): tiếng Nhật nói dồn thì turbo hơn Haas-ja, tiếng Việt thì kém, hay bịa chữ ở tiếng cười, tiếng thở.
- **Qwen3-ASR 1.7B:** app dùng bản 0.6B. Bản lớn đúng hơn nhưng nén 8 bit khoảng 2,5 GB: quá nặng cho điện thoại.
- llama.cpp ra bản liên tục: chỉ đổi khi mô hình dịch mới cần.

## Đưa bản mới tới app
**Cùng kiểu với bản đang dùng** (cùng tên file trong máy, app không phải sửa mã): không cần dựng app.
1. Thử, đo, hỏi Sơn.
2. Thêm bước CI chép file lên release `asr-models` (tên file mới, đừng đè tên cũ), kiểm sha256.
3. Ghi vào `ci/models.json`; CI kiểm bằng `tools/check_models_json.py` rồi tải lên. App đọc khi mở Cài đặt › Phụ đề (tối đa 2 lần mỗi ngày) và hiện nút "Cập nhật".
```json
{"v": 1, "packs": {"haas": {"n": 3, "name": "v1.6", "app": 58, "size": "khoảng 335 MB", "note": "đúng hơn khi ồn",
  "parts": [{"asset": "haas-ja-v1.6-decoder.int8.onnx", "local": "decoder.int8.onnx", "size": 1, "sha256": "…", "gz": false, "transfer": 1}]}}}
```
`n` phải lớn hơn bản trong app (Haas-ja v1.5 là 2, các mô hình khác là 1). `app` là versionCode thấp nhất chạy được. `parts` phải đủ mọi file, kể cả file không đổi. `size` là cỡ sau khi giải nén gz, `transfer` là cỡ tải.

**Khác kiểu:** sửa `ModelPack` (thêm `Edition`), `AutoSub.makeAlt`, rồi dựng app.
