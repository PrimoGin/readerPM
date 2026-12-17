package com.sonhoang.pikpakreader;

import android.Manifest;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

/** Shared plumbing: fresh links, captcha page, share password, expired login. */
public abstract class BaseActivity extends AppCompatActivity {

    /** Non-null when browsing someone else's share link. */
    protected PikPakApi.Share share;
    private Runnable retryAfterCaptcha;

    private final ActivityResultLauncher<Intent> captcha = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK && r.getData() != null) {
                    api().setCaptchaToken(r.getData().getStringExtra(CaptchaActivity.EXTRA_TOKEN));
                    if (retryAfterCaptcha != null) retryAfterCaptcha.run();
                } else {
                    toast("Chưa hoàn tất xác minh");
                }
                retryAfterCaptcha = null;
            });

    protected PikPakApi api() { return App.api(this); }

    public interface WithFile { void go(PikPakApi.PFile f); }
    public interface WithFiles { void go(List<PikPakApi.PFile> f); }

    /** Fetch fresh links for a file (own drive or share), then run the action. */
    public void resolve(PikPakApi.PFile f, WithFile then) {
        onBusy(true);
        final PikPakApi.Share sh = share;
        App.bg(() -> sh == null ? api().getFile(f.id) : api().shareFile(sh, f.id), file -> {
            onBusy(false);
            if (file.name == null || file.name.isEmpty()) file.name = f.name;
            String link = file.originalLink();
            if (link == null || link.isEmpty()) {
                toast("PikPak chưa cấp link cho file này, thử lại sau ít phút");
                return;
            }
            then.go(file);
        }, e -> {
            onBusy(false);
            handleError(e, () -> resolve(f, then));
        });
    }

    /** Resolve several files (e.g. subtitles) in one go; failures are skipped. */
    public void resolveAll(List<PikPakApi.PFile> files, WithFiles then) {
        if (files.isEmpty()) { then.go(new ArrayList<>()); return; }
        final PikPakApi.Share sh = share;
        App.bg(() -> {
            List<PikPakApi.PFile> out = new ArrayList<>();
            for (PikPakApi.PFile f : files) {
                if (LocalSubs.isLocal(f)) { out.add(f); continue; }   // already a file:// link
                try {
                    PikPakApi.PFile r = sh == null ? api().getFile(f.id) : api().shareFile(sh, f.id);
                    if (r.name == null || r.name.isEmpty()) r.name = f.name;
                    if (r.originalLink() != null && !r.originalLink().isEmpty()) out.add(r);
                } catch (Exception ignored) { }
            }
            return out;
        }, then::go, e -> then.go(new ArrayList<>()));
    }

    /** Spinner hook for subclasses. */
    protected void onBusy(boolean busy) { }

    /** False once the screen is closing: nothing should be shown on it then. */
    public boolean alive() { return !isFinishing() && !isDestroyed(); }

    protected void handleError(Exception e, Runnable retry) {
        if (!alive()) return;   // the answer came after the screen was closed
        if (e instanceof PikPakApi.NeedCaptchaException) {
            retryAfterCaptcha = retry;
            captcha.launch(new Intent(this, CaptchaActivity.class)
                    .putExtra(CaptchaActivity.EXTRA_URL, ((PikPakApi.NeedCaptchaException) e).url));
            return;
        }
        if (e instanceof PikPakApi.NeedPassCodeException && share != null) {
            askSharePassword(((PikPakApi.NeedPassCodeException) e).wrong, retry);
            return;
        }
        if (e instanceof PikPakApi.ApiException) {
            PikPakApi.ApiException a = (PikPakApi.ApiException) e;
            if (a.code == 4126 || a.code == 4011 || a.code == 7 || "invalid_grant".equals(a.reason)
                    || "unauthenticated".equals(a.reason) || "permission_denied".equals(a.reason)) {
                String who = api().username();
                api().logout();
                startActivity(new Intent(this, LoginActivity.class).putExtra("expired", true).putExtra("user", who)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                finish();
                return;
            }
        }
        showError(App.errorText(e));
    }

    protected void showError(String msg) { toast(msg); }

    protected void askSharePassword(boolean wrong, Runnable retry) {
        final EditText pwd = new EditText(this);
        pwd.setHint("Mật khẩu");
        pwd.setSingleLine(true);
        FrameLayout box = new FrameLayout(this);
        int pad = dp(20);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(pwd);
        new AlertDialog.Builder(this)
                .setTitle(wrong ? "Sai mật khẩu, nhập lại" : "Link này cần mật khẩu")
                .setView(box)
                .setPositiveButton("OK", (d, w) -> {
                    share.passCode = pwd.getText().toString().trim();
                    share.passCodeToken = "";
                    retry.run();
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    // ------------------------------------------------------------------ file actions (links already fresh)

    private final ActivityResultLauncher<String> storagePerm = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) toast("Cần quyền bộ nhớ để tải file về");
                else toast("Đã cấp quyền, bấm Tải về lần nữa nhé");
            });

    /** Once: ask for notifications (finished downloads are announced in the background). */
    protected void askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33 || !Prefs.doneNotify(this)) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        android.content.SharedPreferences sp = getSharedPreferences("settings", MODE_PRIVATE);
        if (sp.getBoolean("asked_notif", false)) return;
        sp.edit().putBoolean("asked_notif", true).apply();
        notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS);
    }

    private final ActivityResultLauncher<String> notifPerm = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> { });

    /** "Tải về": first time asks where; afterwards saves to the chosen folder (or Download/PikPak). */
    public void download(PikPakApi.PFile file) {
        if (file.isVideo() && !file.hasOriginal()) {
            noOriginal(file);
            return;
        }
        if (!Prefs.downloadAsked(this)) {
            Prefs.setDownloadAsked(this);
            new AlertDialog.Builder(this)
                    .setTitle("Lưu file tải về ở đâu?")
                    .setMessage("Đổi lại được bất cứ lúc nào ở Cài đặt → Thư mục tải về.")
                    .setPositiveButton("Chọn thư mục…", (d, w) -> {
                        startActivity(new Intent(this, FolderPickActivity.class));
                        toast("Chọn xong thì bấm Tải về lần nữa");
                    })
                    .setNegativeButton("Download/PikPak", (d, w) -> download(file))
                    .show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!Prefs.downloadTree(this).isEmpty() || Build.VERSION.SDK_INT >= 29) {
            DownloadService.enqueuePikPak(this, file.id, file.originalLink(), file.name, file.size);
            Ui.snack(this, "Đang tải về " + DownloadService.folderName(this), "Xem tiến độ", () -> Transfers.show(this));
            return;
        }
        systemDownload(file);
    }

    private void systemDownload(PikPakApi.PFile file) {
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            storagePerm.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return;
        }
        String safe = file.name.replaceAll("[\\\\/:*?\"<>|]", "_");
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(file.originalLink()))
                .setTitle(file.name)
                .setDescription("readerPM")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "PikPak/" + safe)
                .addRequestHeader("User-Agent", PikPakApi.USER_AGENT);
        r.setAllowedOverMetered(true);
        ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
        toast("Đang tải về Download/PikPak");
    }

    /**
     * PikPak only gave the streaming playlist (.m3u8) of this video: saving that link gives a tiny text
     * file, not the video. Usually a share link that was not saved to the drive.
     */
    public void noOriginal(PikPakApi.PFile file) {
        if (!alive()) return;
        new AlertDialog.Builder(this)
                .setTitle("Không tải được file gốc")
                .setMessage("PikPak chỉ cấp luồng phát (.m3u8) cho \"" + file.name + "\", không cấp file gốc. "
                        + "Tải link này về chỉ được một file danh sách vài KB, không phải video.\n\n"
                        + (share != null
                        ? "Với link chia sẻ: dùng \"Lưu rồi phát\" để lưu vào drive của bạn, rồi tải từ drive."
                        : "Thử lại sau ít phút: file vừa tải xong trên PikPak đôi khi chưa có link gốc."))
                .setPositiveButton("OK", null)
                .show();
    }

    public void copyLink(PikPakApi.PFile file) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("PikPak link", file.originalLink()));
        toast("Đã chép link (link có hạn dùng vài giờ)");
    }

    /** Generic "open with" chooser for any file type. */
    public void openWithOtherApp(PikPakApi.PFile file) {
        String mime = file.mimeType;
        if (mime == null || mime.isEmpty()) {
            mime = file.isVideo() ? "video/*" : file.isAudio() ? "audio/*" : file.isImage() ? "image/*" : "*/*";
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse(file.isVideo() ? file.bestLink(false) : file.originalLink()), mime);
        i.putExtra("title", file.name);
        try {
            startActivity(Intent.createChooser(i, "Mở bằng"));
        } catch (Exception e) {
            toast("Không có app nào mở được loại file này");
        }
    }

    public int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    public void toast(String s) {
        if (isFinishing()) Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
        else Toasts.show(this, s);
    }
}
