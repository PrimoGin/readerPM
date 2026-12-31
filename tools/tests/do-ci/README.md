Đo mô hình nghe trên máy của GitHub (máy làm việc không vào được Hugging Face).

Cách chạy: tạo nhánh tạm chỉ có `do.py`, `score.py` và một workflow (`on: push`, không dùng secret, không có `build.yml`):
`pip install numpy scipy soundfile pandas pyarrow onnx sherpa-onnx==2.0.4 faster-whisper`, rồi `python -u do.py <haas|nano|zip|whisper-turbo|whisper-large> <ja|vi>`,
gửi `kq-*.json` lên artifact (giữ 1 ngày); bước chấm tải artifact về thư mục `kq/` và chạy `python -u score.py` (cần `num2words`). Đọc kết quả trong nhật ký. Xong thì xoá nhánh.
Số: chữ sai (tiếng Nhật, chấm theo ký tự) hoặc từ sai (tiếng Việt), chữ số quy về một kiểu; trong ngoặc là khoảng 95 %.
