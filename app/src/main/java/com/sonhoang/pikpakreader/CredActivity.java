package com.sonhoang.pikpakreader;

import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** "Nhập / Xuất file đăng nhập": PikPak, Telegram API keys and the NAS list from or into one file. */
public class CredActivity extends AppCompatActivity {

    private LinearLayout box;
    private boolean export;
    private byte[] file;
    private String fileName = "";
    private JSONObject doc;
    private TextInputLayout pass, pass2;
    private CheckBox cPik, cTg, cNas, cSet;
    private MorphButton go;
    private TextView fileRow, fileSub;

    private final ActivityResultLauncher<String[]> open = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::opened);
    private final ActivityResultLauncher<String> create = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/octet-stream"), this::write);
    private final ActivityResultLauncher<Intent> captcha = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK && r.getData() != null) {
                    signIn(r.getData().getStringExtra(CaptchaActivity.EXTRA_TOKEN));
                } else {
                    fail("Chưa hoàn tất xác minh PikPak.");
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        export = getIntent().getBooleanExtra("export", false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        setSupportActionBar(bar);
        setTitle(export ? "Xuất file đăng nhập" : "Nhập file đăng nhập");
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 32));
        NestedScrollView sv = new NestedScrollView(this);
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        if (export) buildExport(); else buildImport();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    // ---- shared pieces ---------------------------------------------------------------------------

    private TextView note(String s) {
        TextView t = Ui.text(this, s, 13, getColor(R.color.text2));
        t.setLineSpacing(0, 1.3f);
        t.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 12));
        box.addView(t);
        return t;
    }

    private CheckBox check(String label, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setTextColor(getColor(R.color.text));
        c.setTextSize(14);
        c.setChecked(on);
        c.setButtonTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.accent)));
        box.addView(c);
        return c;
    }

    private MorphButton button(String label) {
        MorphButton b = new MorphButton(this, label, getColor(R.color.accent));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 50));
        lp.setMargins(0, Ui.dp(this, 14), 0, Ui.dp(this, 8));
        box.addView(b, lp);
        return b;
    }

    private void fail(String msg) {
        if (go != null) go.idle();
        Ui.snack(this, msg);
    }

    // ---- import ------------------------------------------------------------------------------------

    private void buildImport() {
        note("Chọn file .pkcred đã xuất từ app (mã hoá), hoặc file JSON bạn tự viết theo mẫu. App đăng nhập PikPak, "
                + "lưu API ID Telegram và danh sách NAS. Telegram vẫn hỏi mã xác nhận một lần.");
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(getColor(R.color.surface));
        g.setCornerRadius(Ui.dp(this, 14));
        row.setBackground(g);
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.ic_lock);
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(0xFF9C88FF));
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24));
        il.setMarginEnd(Ui.dp(this, 12));
        row.addView(iv, il);
        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        fileRow = Ui.text(this, "Chọn file…", 15, getColor(R.color.text));
        fileSub = Ui.text(this, "Chạm để mở thư mục", 12, getColor(R.color.text2));
        txt.addView(fileRow);
        txt.addView(fileSub);
        row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> open.launch(new String[]{"*/*"}));
        Fx.press(row);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.bottomMargin = Ui.dp(this, 12);
        box.addView(row, rl);
    }

    private void opened(Uri uri) {
        if (uri == null) return;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new Exception("Không đọc được file");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) {
                bo.write(b, 0, n);
                if (bo.size() > 2_000_000) throw new Exception("File quá lớn, không phải file đăng nhập");
            }
            file = bo.toByteArray();
        } catch (Exception e) {
            Ui.snack(this, App.errorText(e));
            return;
        }
        fileName = nameOf(uri);
        fileRow.setText(fileName);
        boolean enc = Cred.isEncrypted(file);
        fileSub.setText(enc ? "Mã hoá · cần mật khẩu file" : "JSON thường (không mã hoá)");
        while (box.getChildCount() > 2) box.removeViewAt(2);
        doc = null;
        if (enc) {
            pass = Fx.field(this, box, "Mật khẩu file", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            go = button("Mở file");
            go.setOnClickListener(v -> decrypt());
            if (pass.getEditText() != null) pass.getEditText().requestFocus();
        } else {
            decrypt();
        }
    }

    private String nameOf(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        return "file đăng nhập";
    }

    private void decrypt() {
        String pw = pass == null ? "" : Fx.text(pass);
        if (go != null) go.busy();
        App.bg(() -> Cred.read(file, pw), d -> {
            doc = d;
            if (go != null) {
                go.ok(this::showContents);
            } else {
                showContents();
            }
        }, e -> {
            if (go != null) go.idle();
            if (pass != null && (e instanceof Cred.WrongPassword || e.getCause() instanceof Cred.WrongPassword)) {
                Fx.fieldError(pass, "Sai mật khẩu file");
            } else {
                Ui.snack(this, "Không đọc được file: " + App.errorText(e));
            }
        });
    }

    private void showContents() {
        while (box.getChildCount() > 2) box.removeViewAt(2);
        String[] parts = Cred.summary(doc);
        TextView h = Ui.text(this, "Trong file có:", 13, getColor(R.color.text2));
        h.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), 0, Ui.dp(this, 2));
        box.addView(h);
        cPik = parts[0] == null ? null : check(parts[0], true);
        cTg = parts[1] == null ? null : check(parts[1], true);
        cNas = parts[2] == null ? null : check(parts[2], true);
        cSet = parts.length > 3 && parts[3] != null ? check(parts[3], true) : null;
        if (cPik == null && cTg == null && cNas == null && cSet == null) {
            note("File này không có thông tin đăng nhập nào app dùng được.");
            return;
        }
        go = button("Nhập và đăng nhập");
        go.setOnClickListener(v -> apply());
        note("Telegram vẫn hỏi mã gửi vào máy khác một lần.");
        for (int i = 2; i < box.getChildCount(); i++) Fx.reveal(box.getChildAt(i), i - 2);
    }

    private void apply() {
        go.busy();
        boolean tg = cTg != null && cTg.isChecked(), nas = cNas != null && cNas.isChecked();
        boolean set = cSet != null && cSet.isChecked();
        App.bg(() -> {
            if (set) Cred.applySettings(this, doc);
            Cred.applyLocal(this, doc, tg, nas);
            return true;
        }, ok -> {
            if (set) Glass.applyTheme(getApplicationContext());
            if (cPik != null && cPik.isChecked()) signIn(null);
            else done();
        }, e -> fail("Không nhập được: " + App.errorText(e)));
    }

    private void signIn(String captchaToken) {
        JSONObject p = doc.optJSONObject("pikpak");
        if (p == null) { done(); return; }
        String u = p.optString("username"), pw = p.optString("password"), rt = p.optString("refresh_token");
        App.bg(() -> {
            PikPakApi api = App.api(this);
            if (!u.isEmpty() && !pw.isEmpty()) {
                api.login(u, pw, captchaToken);
                api.rememberPassword(pw);
            } else if (!rt.isEmpty()) {
                api.loginWithRefreshToken(rt);
            } else {
                throw new Exception("File không có mật khẩu hay refresh token PikPak");
            }
            return true;
        }, ok -> done(), e -> {
            if (e instanceof PikPakApi.NeedCaptchaException) {
                captcha.launch(new Intent(this, CaptchaActivity.class)
                        .putExtra(CaptchaActivity.EXTRA_URL, ((PikPakApi.NeedCaptchaException) e).url));
            } else {
                fail("PikPak: " + App.errorText(e));
            }
        });
    }

    private void done() {
        go.ok(() -> {
            Ui.snack(this, "Đã nhập file đăng nhập");
            startActivity(new Intent(this, App.api(this).isLoggedIn() ? MainActivity.class : LoginActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
        });
    }

    // ---- export ------------------------------------------------------------------------------------

    private void buildExport() {
        PikPakApi api = App.api(this);
        note("Tạo một file chứa thông tin đăng nhập, mã hoá bằng mật khẩu bạn đặt, để đăng nhập nhanh khi cài lại app "
                + "hoặc sang máy mới. Không ai mở được file nếu không có mật khẩu đó; quên mật khẩu thì file bỏ đi.");
        cPik = api.isLoggedIn() ? check("PikPak · " + api.username()
                + (api.remembersPassword() ? " (tài khoản + mật khẩu)" : " (refresh token)"), true) : null;
        if (cPik != null && !api.remembersPassword()) {
            note("App chưa ghi nhớ mật khẩu PikPak nên file chỉ có refresh token, có thể hết hạn sau một thời gian. "
                    + "Đăng xuất rồi đăng nhập lại với \"Ghi nhớ mật khẩu\" để file có đủ.");
        }
        cTg = Tg.hasKeys(this) ? check("Telegram API ID, API hash", true) : null;
        int n = Nas.all(this).size();
        cNas = n > 0 ? check(n + " NAS (kèm mật khẩu SMB/FTP/WebDAV, qBittorrent)", true) : null;
        cSet = check("Cài đặt và dữ liệu xem (đã lưu, đã xem, điểm sao, xem tới đâu)", true);
        if (cPik == null && cTg == null && cNas == null && cSet == null) {
            note("Chưa có gì để xuất: hãy đăng nhập PikPak, Telegram hoặc thêm NAS trước.");
            return;
        }
        View sp = new View(this);
        box.addView(sp, new LinearLayout.LayoutParams(-1, Ui.dp(this, 10)));
        pass = Fx.field(this, box, "Mật khẩu file (ít nhất 6 ký tự)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass2 = Fx.field(this, box, "Nhập lại mật khẩu", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        go = button("Tạo file");
        go.setOnClickListener(v -> {
            String a = Fx.text(pass), b = Fx.text(pass2);
            if (a.length() < 6) { Fx.fieldError(pass, "Ít nhất 6 ký tự"); return; }
            if (!a.equals(b)) { Fx.fieldError(pass2, "Hai mật khẩu chưa giống nhau"); return; }
            create.launch("pikpak-reader.pkcred");
        });
        TextView w = note("Giữ file ở nơi riêng tư. Đừng gửi file kèm mật khẩu trong cùng một chỗ.");
        w.setTypeface(null, Typeface.ITALIC);
    }

    private void write(Uri uri) {
        if (uri == null) return;
        go.busy();
        String pw = Fx.text(pass);
        App.bg(() -> {
            JSONObject all = Cred.collect(this);
            if (cPik == null || !cPik.isChecked()) all.remove("pikpak");
            if (cTg == null || !cTg.isChecked()) all.remove("telegram");
            if (cNas == null || !cNas.isChecked()) all.remove("nas");
            if (cSet == null || !cSet.isChecked()) all.remove("settings");
            byte[] out = Cred.encrypt(all, pw);
            try (OutputStream os = getContentResolver().openOutputStream(uri, "wt")) {
                if (os == null) throw new Exception("Không ghi được file");
                os.write(out);
            }
            return true;
        }, ok -> go.ok(() -> {
            Ui.snack(this, "Đã tạo file đăng nhập");
            finish();
        }), e -> fail("Không tạo được file: " + App.errorText(e)));
    }
}
