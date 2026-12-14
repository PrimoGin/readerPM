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

        String last = App.api(this).username();
        if (!last.isEmpty() && last.contains("@")) user.setText(last);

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
            else App.api(this).login(u, p, captchaToken);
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
