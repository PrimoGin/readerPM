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

import org.drinkless.tdlib.TdApi;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Telegram: log in with the user's own API keys and phone, then the chat list. */
public class TelegramActivity extends BaseActivity implements Tg.Listener {

    private static final String F_ALL = "all", F_CHANNEL = "channel", F_GROUP = "group", F_PRIVATE = "private";
    private static final int[] AVATAR_COLORS = {0xFF5B3FD1, 0xFFE5532D, 0xFF2EBD6B, 0xFF2A8BD6, 0xFFD6612A, 0xFFB0379B, 0xFF1F9C8F};

    private FrameLayout content;
    private View loginView, listView;
    private String shownStep = "";
    private String filter = F_ALL;
    private String query = "";
    private final List<TextView> pills = new ArrayList<>();
    private ChatAdapter adapter;
    private TextView emptyText;
    private EditText search;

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
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        Tg.start(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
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
            menu.add(0, 1, 0, "Dọn file Telegram đã tải").setIcon(R.drawable.ic_delete);
            menu.add(0, 2, 0, "Đăng xuất Telegram").setIcon(R.drawable.ic_logout);
        }
        if (Tg.hasKeys(this)) menu.add(0, 3, 0, "Đổi API ID / API hash").setIcon(R.drawable.ic_key);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home: finish(); return true;
            case 1:
                Tg.storageUsed(used -> Ui.slideConfirm(this, "Dọn file Telegram",
                        "Xoá " + App.humanSize(used) + " video và ảnh Telegram đã tải trong app (file đã lưu vào thư mục Tải về vẫn giữ).",
                        "Trượt để xoá", () -> { Tg.trim(0); Ui.snack(this, "Đã dọn file Telegram"); }));
                return true;
            case 2:
                Ui.slideConfirm(this, "Đăng xuất Telegram", "Phiên đăng nhập trên máy này sẽ bị xoá.", "Trượt để đăng xuất", Tg::logOut);
                return true;
            case 3:
                Ui.slideConfirm(this, "Đổi API ID / API hash", "App sẽ đăng xuất Telegram và hỏi lại API ID, API hash.",
                        "Trượt để đổi", () -> { Tg.reset(this); shownStep = ""; render(); });
                return true;
        }
        return super.onOptionsItemSelected(item);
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
            shownStep = step;
            content.removeAllViews();
            listView = null;
            loginView = null;
            if (step.equals("ready")) {
                listView = buildList();
                content.addView(listView);
            } else {
                loginView = buildLogin(step, s);
                content.addView(loginView);
            }
            invalidateOptionsMenu();
        }
        if (err != null) loginError(err);
        if (listView != null) refreshList();
    }

    private void loginError(String err) {
        TextView t = loginView == null ? null : loginView.findViewWithTag("error");
        if (t != null) {
            t.setText(err);
            t.setVisibility(View.VISIBLE);
        } else {
            Ui.snack(this, err);
        }
        View btn = loginView == null ? null : loginView.findViewWithTag("button");
        if (btn != null) { btn.setEnabled(true); btn.setAlpha(1f); }
    }

    // ---- login -------------------------------------------------------------------------------------

    private View buildLogin(String step, TdApi.AuthorizationState s) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 32));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_send);
        logo.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        logo.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18));
        GradientDrawable lb = new GradientDrawable();
        lb.setShape(GradientDrawable.OVAL);
        lb.setColor(0xFF2AABEE);
        logo.setBackground(lb);
        box.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)));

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
        TextView t = Ui.text(this, title, 20, getColor(R.color.text));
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
        error.setPadding(0, 0, 0, Ui.dp(this, 10));

        switch (step) {
            case "keys": {
                EditText id = field(box, "API ID (dãy số)", InputType.TYPE_CLASS_NUMBER);
                EditText hash = field(box, "API hash", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                box.addView(error);
                button(box, "Lưu và tiếp tục", b -> {
                    int apiId;
                    try { apiId = Integer.parseInt(id.getText().toString().trim()); } catch (NumberFormatException e) { apiId = 0; }
                    String h = hash.getText().toString().trim();
                    if (apiId <= 0 || !h.matches("[0-9a-fA-F]{32}")) {
                        loginError("API ID là dãy số, API hash gồm 32 ký tự 0-9 a-f");
                        return false;
                    }
                    Tg.saveKeys(this, apiId, h);
                    Tg.start(this);
                    render();
                    return true;
                });
                link(box, "Mở my.telegram.org", () -> startActivity(new Intent(this, BrowserActivity.class)
                        .putExtra("url", "https://my.telegram.org/apps")));
                break;
            }
            case "phone": {
                EditText phone = field(box, "+84 912 345 678", InputType.TYPE_CLASS_PHONE);
                phone.setText("+84");
                phone.setSelection(phone.length());
                box.addView(error);
                button(box, "Gửi mã", b -> {
                    String v = phone.getText().toString().replaceAll("[\\s.-]", "");
                    if (v.startsWith("0")) v = "+84" + v.substring(1);
                    if (v.length() < 8) { loginError("Số điện thoại chưa đủ"); return false; }
                    Tg.setPhone(v, e -> loginError(App.errorText(e)));
                    return true;
                });
                break;
            }
            case "code": {
                EditText code = field(box, "Mã 5 số", InputType.TYPE_CLASS_NUMBER);
                code.setGravity(Gravity.CENTER);
                code.setLetterSpacing(0.5f);
                code.setTextSize(22);
                box.addView(error);
                button(box, "Xác nhận", b -> {
                    String v = code.getText().toString().trim();
                    if (v.isEmpty()) return false;
                    Tg.setCode(v, e -> loginError(App.errorText(e)));
                    return true;
                });
                link(box, "Gửi lại mã", () -> Tg.resendCode(e -> loginError(App.errorText(e))));
                break;
            }
            case "password": {
                EditText pw = field(box, "Mật khẩu", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                box.addView(error);
                button(box, "Đăng nhập", b -> {
                    String v = pw.getText().toString();
                    if (v.isEmpty()) return false;
                    Tg.setPassword(v, e -> loginError(App.errorText(e)));
                    return true;
                });
                break;
            }
            case "other":
                box.addView(error);
                link(box, "Đăng xuất và thử lại", Tg::logOut);
                break;
            default:
                box.addView(new ProgressBar(this), new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
                box.addView(error);
        }
        NestedScrollView sv = new NestedScrollView(this);
        sv.addView(box);
        return sv;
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

    private interface Submit { boolean go(View b); }

    private EditText field(LinearLayout box, String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTextColor(getColor(R.color.text));
        e.setHintTextColor(0xFF6B6B75);
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(getColor(R.color.surface));
        ib.setStroke(Ui.dp(this, 1), getColor(R.color.stroke));
        ib.setCornerRadius(Ui.dp(this, 14));
        e.setBackground(ib);
        e.setPadding(Ui.dp(this, 14), Ui.dp(this, 13), Ui.dp(this, 14), Ui.dp(this, 13));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, Ui.dp(this, 10));
        box.addView(e, lp);
        return e;
    }

    private void button(LinearLayout box, String label, Submit s) {
        TextView b = Ui.text(this, label, 16, 0xFFFFFFFF);
        b.setTag("button");
        b.setGravity(Gravity.CENTER);
        b.setTypeface(null, Typeface.BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF2AABEE);
        bg.setCornerRadius(Ui.dp(this, 25));
        b.setBackground(bg);
        b.setOnClickListener(v -> {
            View err = loginView == null ? null : loginView.findViewWithTag("error");
            if (err != null) err.setVisibility(View.GONE);
            if (s.go(v)) {
                v.setEnabled(false);
                v.setAlpha(0.5f);
                v.postDelayed(() -> { v.setEnabled(true); v.setAlpha(1f); }, 8000);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 50));
        lp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        box.addView(b, lp);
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

        search = new EditText(this);
        search.setHint("Tìm kênh, nhóm, người…");
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setTextColor(getColor(R.color.text));
        search.setHintTextColor(0xFF6B6B75);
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

        LinearLayout seg = new LinearLayout(this);
        GradientDrawable segBg = new GradientDrawable();
        segBg.setColor(getColor(R.color.surface));
        segBg.setCornerRadius(Ui.dp(this, 20));
        seg.setBackground(segBg);
        seg.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        pills.clear();
        for (String[] f : new String[][]{{F_ALL, "Tất cả"}, {F_CHANNEL, "Kênh"}, {F_GROUP, "Nhóm"}, {F_PRIVATE, "Riêng"}}) {
            TextView tv = Ui.text(this, f[1], 13, getColor(R.color.text2));
            tv.setGravity(Gravity.CENTER);
            tv.setTag(f[0]);
            tv.setOnClickListener(v -> { filter = (String) v.getTag(); paintPills(); refreshList(); });
            seg.addView(tv, new LinearLayout.LayoutParams(0, Ui.dp(this, 34), 1));
            pills.add(tv);
        }
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 6));
        col.addView(seg, gl);
        paintPills();

        FrameLayout frame = new FrameLayout(this);
        RecyclerView rv = new RecyclerView(this);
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
        emptyText = Ui.text(this, "Đang tải danh sách chat…", 14, getColor(R.color.text2));
        emptyText.setGravity(Gravity.CENTER);
        frame.addView(emptyText, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        col.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        return col;
    }

    private void paintPills() {
        for (TextView tv : pills) {
            boolean on = filter.equals(tv.getTag());
            tv.setTextColor(on ? 0xFFFFFFFF : getColor(R.color.text2));
            if (on) tv.setBackgroundResource(R.drawable.bg_pill_on);
            else tv.setBackground(null);
        }
    }

    private void refreshList() {
        if (adapter == null) return;
        List<TdApi.Chat> all = Tg.mainChats();
        List<TdApi.Chat> out = new ArrayList<>();
        String q = Library.fold(query);
        for (TdApi.Chat ch : all) {
            boolean ok;
            switch (filter) {
                case F_CHANNEL: ok = Tg.isChannel(ch); break;
                case F_GROUP: ok = Tg.isGroup(ch); break;
                case F_PRIVATE: ok = ch.type instanceof TdApi.ChatTypePrivate; break;
                default: ok = true;
            }
            if (ok && !q.isEmpty()) ok = Library.fold(ch.title).contains(q);
            if (ok) out.add(ch);
        }
        adapter.set(out);
        emptyText.setVisibility(out.isEmpty() ? View.VISIBLE : View.GONE);
        emptyText.setText(all.isEmpty() ? "Đang tải danh sách chat…" : "Không có chat nào khớp");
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
        String t = ch.title == null ? "" : ch.title.trim();
        letter.setText(t.isEmpty() ? "?" : t.substring(0, t.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(AVATAR_COLORS[(int) Math.abs(ch.id % AVATAR_COLORS.length)]);
        letter.setBackground(bg);
        if (ch.photo != null) Tg.image(iv, ch.photo.small, ch.photo.minithumbnail, 160);
        else { iv.setTag(R.id.image_url_tag, null); iv.setImageDrawable(null); }
    }

    private class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.Holder> {
        private List<TdApi.Chat> items = new ArrayList<>();

        void set(List<TdApi.Chat> list) { items = list; notifyDataSetChanged(); }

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
            h.title.setText(ch.title);
            String kind = Tg.isChannel(ch) ? "Kênh · " : Tg.isGroup(ch) ? "Nhóm · " : "";
            h.sub.setText(kind + Tg.preview(ch));
            h.time.setText(ch.lastMessage == null ? "" : when(ch.lastMessage.date));
            h.badge.setVisibility(ch.unreadCount > 0 ? View.VISIBLE : View.GONE);
            h.badge.setText(ch.unreadCount > 999 ? "999+" : String.valueOf(ch.unreadCount));
            h.itemView.setOnClickListener(v -> startActivity(new Intent(TelegramActivity.this, TgChatActivity.class)
                    .putExtra("chat", ch.id)));
        }

        @Override public int getItemCount() { return items.size(); }
    }
}
