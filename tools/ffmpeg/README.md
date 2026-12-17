# ffmpeg rút gọn cho readerPM (công thức của MDM)

`build.sh` và `components.txt` chép nguyên từ Mister Download Manager
(https://github.com/anefzaoui/misterdownloadmanager, thư mục `tools/ffmpeg`, giấy phép GPL 3),
commit ghi trong `MDM-COMMIT.txt`. Không sửa gì: mọi nguồn (ffmpeg 9.1, LAME, Opus, libvpx,
OpenH264, dav1d, OpenSSL 3) được tải đúng phiên bản và kiểm SHA-256 trước khi dựng.

Nhánh `ffmpeg-build` chỉ để dựng ffmpeg (giống nhánh `tdlib-build`): mỗi lần push, workflow
`.github/workflows/ffmpeg.yml` dựng bản arm64-v8a bằng NDK 28.2.13676358 và đăng vào release
`ffmpeg` của repo này (`ffmpeg-android.zip`). Bản build APK của readerPM tải file đó, chép
`lib/arm64-v8a/*.so` vào APK và giấy phép vào `assets/licenses/ffmpeg/`.

Bản ffmpeg này là LGPL 3 trở lên (có OpenSSL 3), không bật phần GPL nào. Giấy phép từng thư viện
nằm trong `licenses/` của file zip.
