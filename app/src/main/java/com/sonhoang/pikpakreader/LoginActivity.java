package com.sonhoang.pikpakreader;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

public class LoginActivity extends AppCompatActivity {

    private EditText user, pass, token;
    private View passwordGroup, tokenGroup, button, progress;
    private TextView error, switchMode;
    private CheckMark.Row remember;
    private boolean tokenMode = false;

    private final ActivityResultLauncher<Intent> captcha = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (r.getResultCode() == RESULT_OK && r.getData() != null) {
                    doLogin(r.getData().getStringExtra(CaptchaActivity.EXTRA_TOKEN));
                } else {
                    showError("Chưa hoàn tất xác minh.");
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        user = findViewById(R.id.username);
        pass = findViewById(R.id.password);
        token = findViewById(R.id.refreshToken);
        passwordGroup = findViewById(R.id.passwordGroup);
        tokenGroup = findViewById(R.id.tokenGroup);
        button = findViewById(R.id.loginButton);
        progress = findViewById(R.id.progress);
        error = findViewById(R.id.error);
        switchMode = findViewById(R.id.switchMode);

        String last = getIntent().getStringExtra("user");
        if (last == null || last.isEmpty()) last = App.api(this).username();
        if (!last.isEmpty() && !last.equals("refresh token")) user.setText(last);
        if (getIntent().getBooleanExtra("expired", false)) {
            showError("Phiên đăng nhập PikPak đã hết hạn. Đăng nhập lại một lần, bật \"Ghi nhớ mật khẩu\" để app tự gia hạn lần sau.");
            pass.requestFocus();
        }
        remember = new CheckMark.Row(this, "Ghi nhớ mật khẩu (mã hoá trên máy) để tự đăng nhập lại", true);
        remember.label.setTextColor(getColor(R.color.text2));
        remember.label.setTextSize(13);
        ((android.view.ViewGroup) passwordGroup).addView(remember);
        TextView fromFile = new TextView(this);
        fromFile.setText("Đăng nhập bằng file đăng nhập (.pkcred / JSON)");
        fromFile.setTextColor(getColor(R.color.accent));
        fromFile.setTextSize(14);
        fromFile.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));
        fromFile.setOnClickListener(v -> startActivity(new Intent(this, CredActivity.class)));
        android.view.ViewGroup parent = (android.view.ViewGroup) switchMode.getParent();
        parent.addView(fromFile, parent.indexOfChild(switchMode) + 1);
        if (Fragma.part(this, Fragma.LOGIN)) {
            // Giao diện Fragma: night sky, frosted card (the form itself is unchanged)
            View root = ((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0);
            View scroll = root instanceof android.view.ViewGroup ? ((android.view.ViewGroup) root).getChildAt(0) : null;
            View form = scroll instanceof android.view.ViewGroup ? ((android.view.ViewGroup) scroll).getChildAt(0) : null;
            if (form instanceof android.widget.LinearLayout) FragmaLogin.style(this, root, (android.widget.LinearLayout) form);
        }

        button.setOnClickListener(v -> doLogin(null));
        switchMode.setOnClickListener(v -> {
            tokenMode = !tokenMode;
            passwordGroup.setVisibility(tokenMode ? View.GONE : View.VISIBLE);
            tokenGroup.setVisibility(tokenMode ? View.VISIBLE : View.GONE);
            switchMode.setText(tokenMode ? "Dùng email + mật khẩu" : "Dùng refresh token thay mật khẩu");
            error.setVisibility(View.GONE);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        NavBar.attach(this, R.id.nav_library, true);
    }

    private void doLogin(String captchaToken) {
        final String u = user.getText().toString().trim();
        final String p = pass.getText().toString();
        final String t = token.getText().toString().trim();
        if (tokenMode ? t.isEmpty() : (u.isEmpty() || p.isEmpty())) {
            showError("Nhập đủ thông tin nhé.");
            return;
        }
        setBusy(true);
        App.bg(() -> {
            if (tokenMode) App.api(this).loginWithRefreshToken(t);
            else {
                App.api(this).login(u, p, captchaToken);
                App.api(this).rememberPassword(remember.isChecked() ? p : null);
            }
            return true;
        }, ok -> {
            startActivity(new Intent(this, MainActivity.class));
            finish();
        }, e -> {
            setBusy(false);
            if (e instanceof PikPakApi.NeedCaptchaException) {
                captcha.launch(new Intent(this, CaptchaActivity.class)
                        .putExtra(CaptchaActivity.EXTRA_URL, ((PikPakApi.NeedCaptchaException) e).url));
            } else {
                showError(App.errorText(e));
            }
        });
    }

    private void setBusy(boolean b) {
        button.setEnabled(!b);
        progress.setVisibility(b ? View.VISIBLE : View.GONE);
        if (b) error.setVisibility(View.GONE);
    }

    private void showError(String s) {
        error.setText(s);
        error.setVisibility(View.VISIBLE);
    }
}
