package com.sonhoang.pikpakreader;

import android.content.Intent;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.textfield.TextInputLayout;

import org.drinkless.tdlib.TdApi;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Telegram tab: log in with the user's own API keys and phone, then the chat list. */
public class TelegramActivity extends BaseActivity implements Tg.Listener {

    private static final int[] AVATAR_COLORS = {0xFF5B3FD1, 0xFFE5532D, 0xFF2EBD6B, 0xFF2A8BD6, 0xFFD6612A, 0xFFB0379B, 0xFF1F9C8F};

    private FrameLayout content;
    private View loginView, listView;
    private String shownStep = "";
    private int filter;
    private String query = "";
    private ChatAdapter adapter;
    private TextView emptyText;
    private View skeleton;
    private MorphButton loginButton;
    private TextInputLayout loginField;
    private OtpView otp;
    private View avatarButton;
    private RecyclerView chatList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        setSupportActionBar(bar);
        setTitle("Telegram");
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        NavBar.addTo(this, root);
        setContentView(root);
        Tg.start(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        NavBar.attach(this, R.id.nav_telegram, true);
        Tg.listen(this);
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Tg.unlisten(this);
    }

    @Override
    public void changed() { render(); }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (Tg.ready()) {
            menu.add(0, 4, 0, "Kho file").setIcon(R.drawable.ic_folder).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            MenuItem me = menu.add(0, 5, 1, "Tài khoản");
            me.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            View av = avatar(this, 34);
            FrameLayout wrap = new FrameLayout(this);
            wrap.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 12), 0);
            wrap.addView(av, new FrameLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34), Gravity.CENTER));
            bindMe(av);
            av.setOnClickListener(v -> accountMenu(v));
            av.setContentDescription("Mở menu tài khoản Telegram");
            Fx.press(av);
            me.setActionView(wrap);
            avatarButton = av;
        } else if (Tg.hasKeys(this)) {
            menu.add(0, 3, 0, "Đổi API ID / API hash");
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home: finish(); return true;
            case 3: changeKeys(); return true;
            case 4: startActivity(new Intent(this, TgFilesActivity.class)); return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void bindMe(View av) {
        TdApi.User me = Tg.USERS.get(Tg.myId());
        TextView letter = (TextView) ((FrameLayout) av).getChildAt(0);
        ImageView iv = (ImageView) ((FrameLayout) av).getChildAt(1);
        String n = me == null ? "T" : Tg.userName(me.id);
        letter.setText(n.isEmpty() ? "T" : n.substring(0, n.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFF2AABEE);
        letter.setBackground(bg);
        if (me != null && me.profilePhoto != null) Tg.image(iv, me.profilePhoto.small, me.profilePhoto.minithumbnail, 160);
    }

    /** #408: who is signed in, and the account actions. */
    private void accountMenu(View anchor) {
        TdApi.User me = Tg.USERS.get(Tg.myId());
        String phone = me == null || me.phoneNumber == null ? "" : "+" + me.phoneNumber;
        new PopMenu(this)
                .header(me == null ? "Telegram" : Tg.userName(me.id), phone)
                .item(R.drawable.ic_bookmark, "Saved Messages", this::openSaved)
                .item(R.drawable.ic_folder, "Kho file", () -> startActivity(new Intent(this, TgFilesActivity.class)))
                .item(R.drawable.ic_delete, "Dọn file đã tải", this::cleanFiles)
                .item(R.drawable.ic_key, "Đổi API ID / API hash", this::changeKeys)
                .divider()
                .item(R.drawable.ic_logout, 0, "Đăng xuất Telegram", null, false, true, () ->
                        ConfirmDialog.show(this, "Đăng xuất Telegram?", "Phiên đăng nhập trên máy này sẽ bị xoá.", "Đăng xuất", Tg::logOut))
                .show(anchor, false, true);
    }

    private void openSaved() {
        Tg.savedChat(c -> startActivity(new Intent(this, TgChatActivity.class).putExtra("chat", c.id)),
                e -> Ui.snack(this, App.errorText(e)));
    }

    private void cleanFiles() {
        Tg.storageUsed(used -> ConfirmDialog.show(this, "Dọn file Telegram?",
                "Xoá " + App.humanSize(used) + " video, ảnh và file Telegram đã tải trong app. File đã lưu vào thư mục Tải về vẫn giữ.",
                "Dọn", () -> { Tg.trim(0); Ui.snack(this, "Đã dọn file Telegram"); }));
    }

    private void changeKeys() {
        ConfirmDialog.show(this, "Đổi API ID / API hash?", "App sẽ đăng xuất Telegram và hỏi lại API ID, API hash.",
                "Đổi", () -> { Tg.reset(this); shownStep = ""; render(); });
    }

    // ---- which screen ----------------------------------------------------------------------------

    private void render() {
        if (isFinishing()) return;
        String step;
        TdApi.AuthorizationState s = Tg.state();
        if (!Tg.hasKeys(this)) step = "keys";
        else if (s instanceof TdApi.AuthorizationStateReady) step = "ready";
        else if (s instanceof TdApi.AuthorizationStateWaitPhoneNumber) step = "phone";
        else if (s instanceof TdApi.AuthorizationStateWaitCode) step = "code";
        else if (s instanceof TdApi.AuthorizationStateWaitPassword) step = "password";
        else if (s instanceof TdApi.AuthorizationStateWaitEmailAddress || s instanceof TdApi.AuthorizationStateWaitEmailCode
                || s instanceof TdApi.AuthorizationStateWaitRegistration || s instanceof TdApi.AuthorizationStateWaitOtherDeviceConfirmation
                || s instanceof TdApi.AuthorizationStateWaitPremiumPurchase) step = "other";
        else step = "wait";
        String err = Tg.takeError();
        if (!step.equals(shownStep)) {
            String was = shownStep;
            shownStep = step;
            if ("code".equals(was) && otp != null && !step.equals("code")) otp.ok();
            Runnable swap = () -> {
                content.removeAllViews();
                listView = null;
                loginView = null;
                otp = null;
                loginButton = null;
                loginField = null;
                if (step.equals("ready")) {
                    listView = buildList();
                    content.addView(listView);
                } else {
                    loginView = buildLogin(step, Tg.state());
                    content.addView(loginView);
                    loginView.setAlpha(0f);
                    loginView.setTranslationY(Ui.dp(this, 16));
                    loginView.animate().alpha(1f).translationY(0).setDuration(450).setInterpolator(Fx.spring()).start();
                }
                invalidateOptionsMenu();
                if (listView != null) refreshList();
            };
            // a finished step shows its check first (#438), then the next screen
            if (loginButton != null && !was.isEmpty() && !was.equals("wait") && !step.equals("wait")) loginButton.ok(swap);
            else if ("code".equals(was) && otp != null) content.postDelayed(swap, 500);
            else swap.run();
        }
        if (err != null) loginError(err);
        if (listView != null) refreshList();
        if (avatarButton != null) bindMe(avatarButton);
    }

    private void loginError(String err) {
        if (loginButton != null) loginButton.idle();
        if (otp != null) { otp.bad(); }
        if (loginField != null) Fx.fieldError(loginField, err);
        else if (otp == null) Ui.snack(this, err);
        TextView t = loginView == null ? null : loginView.findViewWithTag("error");
        if (t != null && otp != null) {
            t.setText(err);
            t.setVisibility(View.VISIBLE);
        }
    }

    // ---- login -------------------------------------------------------------------------------------

    private View buildLogin(String step, TdApi.AuthorizationState s) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 32));

        ImageView logo = new ImageView(this);
        logo.setImageResource(step.equals("code") ? R.drawable.ic_phone : step.equals("password") ? R.drawable.ic_lock
                : step.equals("keys") ? R.drawable.ic_key : R.drawable.ic_send);
        logo.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        logo.setPadding(Ui.dp(this, 15), Ui.dp(this, 15), Ui.dp(this, 15), Ui.dp(this, 15));
        GradientDrawable lb = new GradientDrawable();
        lb.setCornerRadius(Ui.dp(this, 18));
        lb.setColor(0xFF2AABEE);
        logo.setBackground(lb);
        box.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58)));

        String title, sub;
        switch (step) {
            case "keys":
                title = "Kết nối Telegram";
                sub = "Telegram yêu cầu mỗi app có API ID riêng. Vào my.telegram.org → API development tools, tạo app rồi dán 2 dòng vào đây. Chúng được mã hoá và chỉ lưu trên máy này.";
                break;
            case "phone":
                title = "Đăng nhập Telegram";
                sub = "Nhập số điện thoại của tài khoản Telegram, có mã quốc gia.";
                break;
            case "code":
                title = "Nhập mã xác nhận";
                sub = codeHint(((TdApi.AuthorizationStateWaitCode) s).codeInfo);
                break;
            case "password":
                TdApi.AuthorizationStateWaitPassword p = (TdApi.AuthorizationStateWaitPassword) s;
                title = "Mật khẩu 2 lớp";
                sub = "Tài khoản có bật xác minh 2 bước." + (TextUtils.isEmpty(p.passwordHint) ? "" : " Gợi ý: " + p.passwordHint);
                break;
            case "other":
                title = "Cần app Telegram chính thức";
                sub = "Tài khoản này đang cần một bước (email, đăng ký mới hoặc xác nhận) mà app chưa hỗ trợ. Hãy đăng nhập bằng app Telegram chính thức một lần, rồi quay lại đây.";
                break;
            default:
                title = "Đang kết nối Telegram…";
                sub = "";
        }
        TextView t = Ui.text(this, title, 19, getColor(R.color.text));
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 6));
        box.addView(t);
        if (!sub.isEmpty()) {
            TextView st = Ui.text(this, sub, 13, getColor(R.color.text2));
            st.setGravity(Gravity.CENTER);
            st.setLineSpacing(0, 1.25f);
            st.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), Ui.dp(this, 18));
            box.addView(st);
        }
        TextView error = Ui.text(this, "", 13, 0xFFFF6B6B);
        error.setTag("error");
        error.setGravity(Gravity.CENTER);
        error.setVisibility(View.GONE);
        error.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 4));

        switch (step) {
            case "keys": {
                TextInputLayout id = Fx.field(this, box, "API ID (dãy số)", InputType.TYPE_CLASS_NUMBER);
                TextInputLayout hash = Fx.field(this, box, "API hash (32 ký tự)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                loginButton = button(box, "Lưu và tiếp tục");
                loginButton.setOnClickListener(b -> {
                    int apiId;
                    try { apiId = Integer.parseInt(Fx.text(id).trim()); } catch (NumberFormatException e) { apiId = 0; }
                    String h = Fx.text(hash).trim();
                    if (apiId <= 0) { Fx.fieldError(id, "API ID là dãy số"); return; }
                    if (!h.matches("[0-9a-fA-F]{32}")) { Fx.fieldError(hash, "API hash gồm 32 ký tự 0-9 a-f"); return; }
                    loginButton.busy();
                    Tg.saveKeys(this, apiId, h);
                    Tg.start(this);
                    render();
                });
                link(box, "Mở my.telegram.org", () -> startActivity(new Intent(this, BrowserActivity.class)
                        .putExtra("url", "https://my.telegram.org/apps")));
                link(box, "Nhập từ file đăng nhập", () -> startActivity(new Intent(this, CredActivity.class)));
                break;
            }
            case "phone": {
                loginField = Fx.field(this, box, "Số điện thoại", InputType.TYPE_CLASS_PHONE);
                if (loginField.getEditText() != null) {
                    loginField.getEditText().setText("+84");
                    loginField.getEditText().setSelection(3);
                }
                loginButton = button(box, "Gửi mã");
                loginButton.setOnClickListener(b -> {
                    String v = Fx.text(loginField).replaceAll("[\\s.-]", "");
                    if (v.startsWith("0")) v = "+84" + v.substring(1);
                    if (v.length() < 8) { Fx.fieldError(loginField, "Số điện thoại chưa đủ"); return; }
                    loginButton.busy();
                    Tg.setPhone(v, e -> loginError(App.errorText(e)));
                });
                break;
            }
            case "code": {
                otp = new OtpView(this, codeLength(((TdApi.AuthorizationStateWaitCode) s).codeInfo), 0xFF2AABEE);
                box.addView(otp, new LinearLayout.LayoutParams(-1, Ui.dp(this, 64)));
                box.addView(error);
                otp.setOnFull(code -> {
                    error.setVisibility(View.GONE);
                    Tg.setCode(code, e -> loginError(App.errorText(e)));
                });
                otp.postDelayed(otp::focus, 300);
                link(box, "Gửi lại mã", () -> Tg.resendCode(e -> loginError(App.errorText(e))));
                break;
            }
            case "password": {
                loginField = Fx.field(this, box, "Mật khẩu 2 lớp", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                loginButton = button(box, "Đăng nhập");
                loginButton.setOnClickListener(b -> {
                    String v = Fx.text(loginField);
                    if (v.isEmpty()) { Fx.fieldError(loginField, "Nhập mật khẩu"); return; }
                    loginButton.busy();
                    Tg.setPassword(v, e -> loginError(App.errorText(e)));
                });
                break;
            }
            case "other":
                link(box, "Đăng xuất và thử lại", Tg::logOut);
                break;
            default:
                box.addView(new ProgressBar(this), new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        }
        NestedScrollView sv = new NestedScrollView(this);
        sv.addView(box);
        return sv;
    }

    private int codeLength(TdApi.AuthenticationCodeInfo info) {
        try {
            TdApi.AuthenticationCodeType t = info.type;
            if (t instanceof TdApi.AuthenticationCodeTypeTelegramMessage) return Math.max(4, Math.min(8, ((TdApi.AuthenticationCodeTypeTelegramMessage) t).length));
            if (t instanceof TdApi.AuthenticationCodeTypeSms) return Math.max(4, Math.min(8, ((TdApi.AuthenticationCodeTypeSms) t).length));
        } catch (Exception ignored) { }
        return 5;
    }

    private String codeHint(TdApi.AuthenticationCodeInfo info) {
        if (info == null || info.type == null) return "Nhập mã Telegram vừa gửi.";
        String to = info.phoneNumber == null ? "" : " (" + info.phoneNumber + ")";
        if (info.type instanceof TdApi.AuthenticationCodeTypeTelegramMessage)
            return "Mã đã gửi vào app Telegram trên máy khác đang đăng nhập" + to + ". Mở mục tin nhắn từ \"Telegram\".";
        if (info.type instanceof TdApi.AuthenticationCodeTypeSms) return "Mã đã gửi qua SMS" + to + ".";
        if (info.type instanceof TdApi.AuthenticationCodeTypeCall) return "Telegram sẽ gọi điện đọc mã" + to + ".";
        return "Nhập mã Telegram vừa gửi" + to + ".";
    }

    private MorphButton button(LinearLayout box, String label) {
        MorphButton b = new MorphButton(this, label, 0xFF2AABEE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 50));
        lp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 8));
        box.addView(b, lp);
        return b;
    }

    private void link(LinearLayout box, String label, Runnable r) {
        TextView l = Ui.text(this, label, 14, 0xFF2AABEE);
        l.setGravity(Gravity.CENTER);
        l.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        l.setOnClickListener(v -> r.run());
        box.addView(l);
    }

    // ---- chat list -----------------------------------------------------------------------------------

    private View buildList() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        EditText search = new EditText(this);
        search.setHint("Tìm kênh, nhóm, người…");
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setTextColor(getColor(R.color.text));
        search.setHintTextColor(getColor(R.color.hint));
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        search.setCompoundDrawablePadding(Ui.dp(this, 8));
        if (search.getCompoundDrawablesRelative()[0] != null) search.getCompoundDrawablesRelative()[0].setTint(0xFF8A8A94);
        GradientDrawable sb = new GradientDrawable();
        sb.setColor(getColor(R.color.surface));
        sb.setCornerRadius(Ui.dp(this, 20));
        search.setBackground(sb);
        search.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { query = s.toString().trim(); refreshList(); }
        });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 8));
        col.addView(search, sl);

        PillTabs pills = new PillTabs(this, new String[]{"Tất cả", "Kênh", "Nhóm", "Riêng"}, getColor(R.color.accent));
        pills.setOnPick(i -> { filter = i; refreshList(); });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 6));
        col.addView(pills, gl);
        pills.select(filter, false);

        LinearLayout quick = new LinearLayout(this);
        quick.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 6));
        quick.addView(chip(R.drawable.ic_bookmark, "Saved Messages", this::openSaved), new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1));
        View gap = new View(this);
        quick.addView(gap, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        quick.addView(chip(R.drawable.ic_folder, "Kho file", () -> startActivity(new Intent(this, TgFilesActivity.class))),
                new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1));
        col.addView(quick);

        FrameLayout frame = new FrameLayout(this);
        RecyclerView rv = new RecyclerView(this);
        chatList = rv;
        LinearLayoutManager lm = new LinearLayoutManager(this);
        rv.setLayoutManager(lm);
        adapter = new ChatAdapter();
        rv.setAdapter(adapter);
        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView r, int dx, int dy) {
                if (dy > 0 && lm.findLastVisibleItemPosition() > adapter.getItemCount() - 8) Tg.loadMoreChats();
            }
        });
        frame.addView(rv, new FrameLayout.LayoutParams(-1, -1));
        ListFx.pull(rv, s -> {
            Tg.loadMoreChats();
            refreshList();
            s.postDelayed(() -> s.setRefreshing(false), 700);
        });
        BackToTop.attach(rv);
        skeleton = skeletonRows();
        frame.addView(skeleton, new FrameLayout.LayoutParams(-1, -2));
        emptyText = Ui.text(this, "", 14, getColor(R.color.text2));
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setVisibility(View.GONE);
        frame.addView(emptyText, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        col.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        return col;
    }

    private View chip(int icon, String label, Runnable r) {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(getColor(R.color.surface));
        g.setCornerRadius(Ui.dp(this, 14));
        c.setBackground(g);
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(0xFF2AABEE));
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18));
        il.setMarginEnd(Ui.dp(this, 8));
        c.addView(iv, il);
        c.addView(Ui.text(this, label, 13, getColor(R.color.text)));
        c.setOnClickListener(v -> r.run());
        Fx.press(c);
        return c;
    }

    /** #439: grey rows that breathe until the first chats arrive. */
    private View skeletonRows() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 8; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            View av = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(getColor(R.color.surface2));
            av.setBackground(g);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48));
            al.setMarginEnd(Ui.dp(this, 12));
            row.addView(av, al);
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            View a1 = new View(this), a2 = new View(this);
            for (View b : new View[]{a1, a2}) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(getColor(R.color.surface2));
                bg.setCornerRadius(Ui.dp(this, 7));
                b.setBackground(bg);
            }
            c.addView(a1, new LinearLayout.LayoutParams(Ui.dp(this, 110 + (i % 3) * 40), Ui.dp(this, 14)));
            LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(-1, Ui.dp(this, 11));
            l2.topMargin = Ui.dp(this, 9);
            c.addView(a2, l2);
            row.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(row);
            Ui.pulse(row);
        }
        return box;
    }

    private void refreshList() {
        if (adapter == null) return;
        List<TdApi.Chat> all = Tg.mainChats();
        List<TdApi.Chat> out = new ArrayList<>();
        String q = Library.fold(query);
        for (TdApi.Chat ch : all) {
            boolean ok;
            switch (filter) {
                case 1: ok = Tg.isChannel(ch); break;
                case 2: ok = Tg.isGroup(ch); break;
                case 3: ok = ch.type instanceof TdApi.ChatTypePrivate; break;
                default: ok = true;
            }
            if (ok && !q.isEmpty()) ok = Library.fold(Tg.title(ch)).contains(q);
            if (ok) out.add(ch);
        }
        boolean first = adapter.getItemCount() == 0 && !out.isEmpty();
        adapter.set(out, first);
        if (!all.isEmpty() && skeleton != null) skeleton.setVisibility(View.GONE);
        emptyText.setVisibility(!all.isEmpty() && out.isEmpty() ? View.VISIBLE : View.GONE);
        emptyText.setText("Không có chat nào khớp");
        if (all.size() < 30) Tg.loadMoreChats();
    }

    static String when(int unix) {
        if (unix <= 0) return "";
        long ms = unix * 1000L;
        if (DateUtils.isToday(ms)) return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(ms));
        if (System.currentTimeMillis() - ms < 6L * 86400000L) {
            return new SimpleDateFormat("EEE", new Locale("vi")).format(new Date(ms));
        }
        return new SimpleDateFormat("dd/MM", Locale.getDefault()).format(new Date(ms));
    }

    /** Round avatar: the chat photo, or a coloured circle with the first letter. */
    static View avatar(BaseActivity a, int sizeDp) {
        FrameLayout f = new FrameLayout(a);
        TextView letter = Ui.text(a, "", sizeDp > 40 ? 18 : 14, 0xFFFFFFFF);
        letter.setGravity(Gravity.CENTER);
        letter.setTypeface(null, Typeface.BOLD);
        f.addView(letter, new FrameLayout.LayoutParams(-1, -1));
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        f.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) { outline.setOval(0, 0, view.getWidth(), view.getHeight()); }
        });
        f.setClipToOutline(true);
        return f;
    }

    static void bindAvatar(View v, TdApi.Chat ch) {
        FrameLayout f = (FrameLayout) v;
        TextView letter = (TextView) f.getChildAt(0);
        ImageView iv = (ImageView) f.getChildAt(1);
        String t = Tg.title(ch) == null ? "" : Tg.title(ch).trim();
        letter.setText(t.isEmpty() ? "?" : t.substring(0, t.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Tg.isSaved(ch) ? 0xFF2AABEE : AVATAR_COLORS[(int) Math.abs(ch.id % AVATAR_COLORS.length)]);
        letter.setBackground(bg);
        if (ch.photo != null && !Tg.isSaved(ch)) Tg.image(iv, ch.photo.small, ch.photo.minithumbnail, 160);
        else { iv.setTag(R.id.image_url_tag, null); iv.setImageDrawable(null); }
    }

    private class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.Holder> {
        private List<TdApi.Chat> items = new ArrayList<>();

        void set(List<TdApi.Chat> list, boolean animate) {
            items = list;
            notifyDataSetChanged();
            if (animate && chatList != null) Fx.revealList(chatList);
        }

        class Holder extends RecyclerView.ViewHolder {
            View avatar;
            TextView title, sub, time, badge;
            Holder(View v) { super(v); }
        }

        @NonNull @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            BaseActivity a = TelegramActivity.this;
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(a, 14), Ui.dp(a, 9), Ui.dp(a, 14), Ui.dp(a, 9));
            android.util.TypedValue tv = new android.util.TypedValue();
            a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);
            row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            Holder h = new Holder(row);
            h.avatar = avatar(a, 48);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48));
            al.setMarginEnd(Ui.dp(a, 12));
            row.addView(h.avatar, al);
            LinearLayout mid = new LinearLayout(a);
            mid.setOrientation(LinearLayout.VERTICAL);
            h.title = Ui.text(a, "", 15, getColor(R.color.text));
            h.title.setSingleLine(true);
            h.title.setEllipsize(TextUtils.TruncateAt.END);
            h.title.setTypeface(null, Typeface.BOLD);
            mid.addView(h.title);
            h.sub = Ui.text(a, "", 13, getColor(R.color.text2));
            h.sub.setSingleLine(true);
            h.sub.setEllipsize(TextUtils.TruncateAt.END);
            h.sub.setPadding(0, Ui.dp(a, 2), 0, 0);
            mid.addView(h.sub);
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout right = new LinearLayout(a);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END);
            right.setPadding(Ui.dp(a, 8), 0, 0, 0);
            h.time = Ui.text(a, "", 11, getColor(R.color.text2));
            right.addView(h.time);
            h.badge = Ui.text(a, "", 11, 0xFFFFFFFF);
            h.badge.setGravity(Gravity.CENTER);
            h.badge.setMinWidth(Ui.dp(a, 20));
            h.badge.setPadding(Ui.dp(a, 6), Ui.dp(a, 1), Ui.dp(a, 6), Ui.dp(a, 1));
            GradientDrawable bb = new GradientDrawable();
            bb.setColor(0xFF2AABEE);
            bb.setCornerRadius(Ui.dp(a, 10));
            h.badge.setBackground(bb);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
            bl.topMargin = Ui.dp(a, 5);
            bl.gravity = Gravity.END;
            right.addView(h.badge, bl);
            row.addView(right);
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            TdApi.Chat ch = items.get(position);
            bindAvatar(h.avatar, ch);
            h.title.setText(Tg.title(ch));
            String kind = Tg.isChannel(ch) ? "Kênh · " : Tg.isGroup(ch) ? "Nhóm · " : "";
            h.sub.setText(kind + Tg.preview(ch));
            h.time.setText(ch.lastMessage == null ? "" : when(ch.lastMessage.date));
            h.badge.setVisibility(ch.unreadCount > 0 ? View.VISIBLE : View.GONE);
            h.badge.setText(ch.unreadCount > 999 ? "999+" : String.valueOf(ch.unreadCount));
            h.itemView.setOnClickListener(v -> startActivity(new Intent(TelegramActivity.this, TgChatActivity.class)
                    .putExtra("chat", ch.id)));
            h.itemView.setOnLongClickListener(v -> { peek(ch); return true; });
        }

        @Override public int getItemCount() { return items.size(); }
    }

    // ---- #358 long-press peek -----------------------------------------------------------------
    // Ported from Lucian UX/UI Prompt #358 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/

    /** A few of the newest messages, without opening the chat (nothing is marked read). */
    private void peek(TdApi.Chat ch) {
        android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 10));
        GlassView glass = new GlassView(this).corners(Ui.dp(this, 22));
        glass.addView(card, new FrameLayout.LayoutParams(-1, -2));
        TextView title = Ui.text(this, Tg.title(ch), 16, getColor(R.color.text));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(title);
        TextView kind = Ui.text(this, Tg.isChannel(ch) ? "Kênh" : Tg.isGroup(ch) ? "Nhóm" : "Chat riêng", 12, getColor(R.color.text2));
        kind.setPadding(0, 0, 0, Ui.dp(this, 8));
        card.addView(kind);
        LinearLayout msgs = new LinearLayout(this);
        msgs.setOrientation(LinearLayout.VERTICAL);
        TextView wait = Ui.text(this, "Đang tải…", 13, getColor(R.color.text2));
        msgs.addView(wait);
        card.addView(msgs);
        LinearLayout menu = Ui.group(this);
        Ui.addRow(this, menu, Ui.row(this, R.drawable.ic_send, "Mở chat", null, null, false, () -> {
            d.dismiss();
            startActivity(new Intent(this, TgChatActivity.class).putExtra("chat", ch.id));
        }));
        Ui.addRow(this, menu, Ui.row(this, R.drawable.ic_folder, "Mở phần Video và File", null, null, false, () -> {
            d.dismiss();
            startActivity(new Intent(this, TgChatActivity.class).putExtra("chat", ch.id).putExtra("tab", 1));
        }));
        if (ch.unreadCount > 0 && ch.lastMessage != null) {
            Ui.addRow(this, menu, Ui.row(this, R.drawable.ic_check_circle, "Đánh dấu đã đọc", null, null, false, () -> {
                d.dismiss();
                Tg.markRead(ch.id, new long[]{ch.lastMessage.id});
            }));
        }
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, -2);
        ml.topMargin = Ui.dp(this, 10);
        card.addView(menu, ml);
        FrameLayout host = new FrameLayout(this);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        gl.leftMargin = gl.rightMargin = Ui.dp(this, 18);
        host.addView(glass, gl);
        host.setOnClickListener(v -> d.dismiss());
        d.setContentView(host);
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setLayout(-1, -1);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.setDimAmount(0.45f);
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                w.getAttributes().setBlurBehindRadius(Ui.dp(this, 18));
            }
        }
        d.show();
        if (!Fx.reduced(this)) {
            glass.setScaleX(0.86f);
            glass.setScaleY(0.86f);
            glass.setAlpha(0f);
            glass.animate().scaleX(1).scaleY(1).alpha(1).setDuration(420).setInterpolator(Fx.spring()).start();
        }
        Tg.send(new TdApi.GetChatHistory(ch.id, 0, 0, 6, false), r -> {
            TdApi.Message[] got = ((TdApi.Messages) r).messages;
            msgs.removeAllViews();
            if (got.length == 0) { msgs.addView(Ui.text(this, "Chưa có tin nhắn", 13, getColor(R.color.text2))); return; }
            for (int i = Math.min(got.length, 5) - 1; i >= 0; i--) msgs.addView(peekBubble(got[i]));
        }, e -> wait.setText(App.errorText(e)));
    }

    private View peekBubble(TdApi.Message m) {
        Tg.Media x = Tg.media(m);
        String t = x == null ? Tg.other(m.content) : (x.caption != null && !x.caption.trim().isEmpty() ? x.caption
                : x.fileName() + (x.size() > 0 ? " · " + App.humanSize(x.size()) : ""));
        if (t == null || t.trim().isEmpty()) t = "…";
        TextView b = Ui.text(this, t.trim(), 13, getColor(R.color.text));
        b.setMaxLines(3);
        b.setEllipsize(android.text.TextUtils.TruncateAt.END);
        b.setPadding(Ui.dp(this, 10), Ui.dp(this, 7), Ui.dp(this, 10), Ui.dp(this, 7));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(getColor(R.color.surface2));
        float r = Ui.dp(this, 14), s = Ui.dp(this, 4);
        g.setCornerRadii(new float[]{r, r, r, r, r, r, s, s});
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = Ui.dp(this, 5);
        b.setLayoutParams(lp);
        return b;
    }
}
