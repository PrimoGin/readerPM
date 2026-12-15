package com.sonhoang.pikpakreader;

import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;

import java.net.Inet4Address;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Add or edit a NAS: SMB / FTP / WebDAV, home + Tailscale addresses, optional qBittorrent. */
public class NasEditActivity extends AppCompatActivity {

    private Nas nas;
    private boolean editing;
    private String type = Nas.SMB;
    private final List<TextView> typeTabs = new ArrayList<>();
    private EditText name, lan, ts, port, path, user, pass, qbPort, qbUser, qbPass;
    private TextView pathLabel, pathHint;
    private com.google.android.material.materialswitch.MaterialSwitch https, qb;
    private LinearLayout qbBox, httpsRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String id = getIntent().getStringExtra("nas");
        Nas existing = id == null ? null : Nas.get(this, id);
        editing = existing != null;
        nas = existing != null ? existing : new Nas();
        type = nas.type;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        MaterialToolbar bar = new MaterialToolbar(this);
        root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 56)));
        setSupportActionBar(bar);
        setTitle(editing ? "Sửa " + nas.name : "Thêm NAS");
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 32));
        NestedScrollView sv = new NestedScrollView(this);
        sv.addView(box);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        // type
        LinearLayout seg = new LinearLayout(this);
        GradientDrawable sb = new GradientDrawable();
        sb.setColor(getColor(R.color.surface));
        sb.setCornerRadius(Ui.dp(this, 22));
        seg.setBackground(sb);
        seg.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        for (String[] t : new String[][]{{Nas.SMB, "SMB"}, {Nas.FTP, "FTP"}, {Nas.DAV, "WebDAV"}}) {
            TextView tv = Ui.text(this, t[1], 14, getColor(R.color.text2));
            tv.setGravity(Gravity.CENTER);
            tv.setTag(t[0]);
            tv.setOnClickListener(v -> setType((String) v.getTag()));
            seg.addView(tv, new LinearLayout.LayoutParams(0, Ui.dp(this, 38), 1));
            typeTabs.add(tv);
        }
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 12));
        box.addView(seg, sl);

        LinearLayout g = Ui.group(this);
        box.addView(g);
        Ui.addRow(this, g, Ui.row(this, R.drawable.ic_search, "Tìm NAS trong mạng nhà",
                "Điện thoại cần đang dùng wifi nhà", null, false, this::scan));

        name = field(box, "Tên hiển thị", "NAS phòng khách", nas.name, InputType.TYPE_CLASS_TEXT);
        lan = field(box, "Địa chỉ trong nhà", "192.168.1.10", nas.lan, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ts = field(box, "Địa chỉ Tailscale (dùng khi ở ngoài)", "100.x.x.x hoặc tên máy, ví dụ omv-nas", nas.ts,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        port = field(box, "Cổng (để trống = mặc định)", "", nas.port > 0 ? String.valueOf(nas.port) : "", InputType.TYPE_CLASS_NUMBER);
        path = field(box, "Thư mục chia sẻ", "", nas.path, InputType.TYPE_CLASS_TEXT);
        pathLabel = (TextView) ((LinearLayout) path.getParent()).getChildAt(0);
        pathHint = Ui.text(this, "", 12, getColor(R.color.text2));
        pathHint.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 6));
        box.addView(pathHint);
        user = field(box, "Tên đăng nhập (trống = khách)", "", nas.user, InputType.TYPE_CLASS_TEXT);
        pass = field(box, "Mật khẩu", "", nas.pass, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        LinearLayout hg = Ui.group(this);
        httpsRow = hg;
        LinearLayout.LayoutParams hl = (LinearLayout.LayoutParams) hg.getLayoutParams();
        hl.topMargin = Ui.dp(this, 6);
        box.addView(hg);
        LinearLayout hr = Ui.switchRow(this, R.drawable.ic_lock, "Dùng HTTPS", null, nas.https, v -> { });
        https = (com.google.android.material.materialswitch.MaterialSwitch) hr.getChildAt(hr.getChildCount() - 1);
        Ui.addRow(this, hg, hr);

        TextView qh = Ui.text(this, "qBittorrent trên NAS", 13, getColor(R.color.accent));
        qh.setPadding(Ui.dp(this, 28), Ui.dp(this, 16), 0, Ui.dp(this, 8));
        box.addView(qh);
        LinearLayout qg = Ui.group(this);
        box.addView(qg);
        LinearLayout qr = Ui.switchRow(this, R.drawable.ic_download, "Có qBittorrent (Web UI)",
                "Gửi magnet về NAS và xem tiến độ", nas.qb, v -> qbBox.setVisibility(v ? View.VISIBLE : View.GONE));
        qb = (com.google.android.material.materialswitch.MaterialSwitch) qr.getChildAt(qr.getChildCount() - 1);
        Ui.addRow(this, qg, qr);
        qbBox = new LinearLayout(this);
        qbBox.setOrientation(LinearLayout.VERTICAL);
        box.addView(qbBox);
        qbPort = field(qbBox, "Cổng Web UI", "8080", String.valueOf(nas.qbPort), InputType.TYPE_CLASS_NUMBER);
        qbUser = field(qbBox, "Tên đăng nhập Web UI", "admin", nas.qbUser, InputType.TYPE_CLASS_TEXT);
        qbPass = field(qbBox, "Mật khẩu Web UI", "", nas.qbPass, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        qbBox.setVisibility(nas.qb ? View.VISIBLE : View.GONE);

        TextView save = Ui.text(this, "Kiểm tra và lưu", 16, 0xFFFFFFFF);
        save.setGravity(Gravity.CENTER);
        save.setTypeface(null, android.graphics.Typeface.BOLD);
        save.setBackgroundResource(R.drawable.bg_pill_on);
        save.setOnClickListener(v -> testAndSave());
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 50));
        bl.setMargins(Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 14), 0);
        box.addView(save, bl);
        if (editing) {
            TextView del = Ui.text(this, "Xoá NAS này khỏi app", 15, 0xFFFF6B6B);
            del.setGravity(Gravity.CENTER);
            del.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 8));
            del.setOnClickListener(v -> Ui.slideConfirm(this, "Xoá " + nas.name + "?",
                    "Chỉ xoá cấu hình trong app, file trên NAS giữ nguyên.", "Trượt để xoá", () -> {
                        Nas.remove(this, nas.id);
                        finish();
                    }));
            box.addView(del, new LinearLayout.LayoutParams(-1, -2));
        }
        setType(type);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    private EditText field(LinearLayout parent, String label, String hint, String value, int type) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), 0);
        TextView l = Ui.text(this, label, 12, getColor(R.color.text2));
        l.setPadding(Ui.dp(this, 6), 0, 0, Ui.dp(this, 5));
        wrap.addView(l);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setHint(hint);
        e.setText(value);
        e.setTextSize(15);
        e.setTextColor(getColor(R.color.text));
        e.setHintTextColor(getColor(R.color.hint));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.surface));
        bg.setStroke(Ui.dp(this, 1), getColor(R.color.stroke));
        bg.setCornerRadius(Ui.dp(this, 12));
        e.setBackground(bg);
        e.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        wrap.addView(e, new LinearLayout.LayoutParams(-1, -2));
        parent.addView(wrap);
        return e;
    }

    private void setType(String t) {
        type = t;
        for (TextView tv : typeTabs) {
            boolean on = t.equals(tv.getTag());
            tv.setTextColor(getColor(on ? R.color.text : R.color.text2));
            tv.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            tv.setBackgroundResource(on ? R.drawable.bg_pill_on : 0);
        }
        switch (t) {
            case Nas.SMB:
                pathLabel.setText("Thư mục chia sẻ (share)");
                path.setHint("Phim");
                pathHint.setText("Tên thư mục chia sẻ trong OMV → Dịch vụ → SMB/CIFS → Thư mục chia sẻ. Có thể thêm thư mục con: Phim/Phim lẻ");
                break;
            case Nas.FTP:
                pathLabel.setText("Thư mục gốc (trống = gốc FTP)");
                path.setHint("Phim");
                pathHint.setText("Cổng mặc định 21");
                break;
            default:
                pathLabel.setText("Đường dẫn WebDAV");
                path.setHint("dav/Phim");
                pathHint.setText("Cổng mặc định 80 (443 khi bật HTTPS)");
        }
        httpsRow.setVisibility(Nas.DAV.equals(t) ? View.VISIBLE : View.GONE);
    }

    private Nas fromForm() {
        Nas n = new Nas();
        n.id = nas.id;
        n.type = type;
        n.name = name.getText().toString().trim();
        n.lan = lan.getText().toString().trim();
        n.ts = ts.getText().toString().trim();
        if (n.name.isEmpty()) n.name = n.lan.isEmpty() ? (n.ts.isEmpty() ? "NAS" : n.ts) : "NAS " + n.lan;
        try { n.port = Integer.parseInt(port.getText().toString().trim()); } catch (Exception e) { n.port = 0; }
        n.path = path.getText().toString().trim();
        n.user = user.getText().toString().trim();
        n.pass = pass.getText().toString();
        n.https = https.isChecked();
        n.qb = qb.isChecked();
        try { n.qbPort = Integer.parseInt(qbPort.getText().toString().trim()); } catch (Exception e) { n.qbPort = 8080; }
        n.qbUser = qbUser.getText().toString().trim();
        n.qbPass = qbPass.getText().toString();
        return n;
    }

    private void testAndSave() {
        Nas n = fromForm();
        if (n.lan.isEmpty() && n.ts.isEmpty()) {
            Ui.snack(this, "Nhập địa chỉ trong nhà hoặc địa chỉ Tailscale");
            return;
        }
        if (Nas.SMB.equals(n.type) && n.path.isEmpty()) {
            Ui.snack(this, "Nhập tên thư mục chia sẻ (share) của NAS");
            return;
        }
        AlertDialog wait = new AlertDialog.Builder(this).setTitle("Đang kiểm tra…")
                .setMessage("Thử kết nối " + n.typeLabel() + (n.qb ? " và qBittorrent" : "")).setCancelable(false).show();
        App.bg(() -> {
            StringBuilder sb = new StringBuilder();
            boolean ok;
            try {
                NasFs.forget(n.id);
                List<NasFs.Item> items = NasFs.list(n, "");
                sb.append("✓ ").append(n.typeLabel()).append(" ").append(n.route()).append(": thấy ")
                        .append(items.size()).append(" mục");
                ok = true;
            } catch (Exception e) {
                sb.append("✗ ").append(n.typeLabel()).append(": ").append(App.errorText(e));
                ok = false;
            }
            if (n.qb) {
                try { sb.append("\n✓ qBittorrent ").append(QBit.version(n)); }
                catch (Exception e) { sb.append("\n✗ qBittorrent: ").append(App.errorText(e)); }
            }
            return new Object[]{ok, sb.toString()};
        }, r -> {
            wait.dismiss();
            boolean ok = (Boolean) r[0];
            new AlertDialog.Builder(this)
                    .setTitle(ok ? "Kết nối được" : "Chưa kết nối được")
                    .setMessage((String) r[1])
                    .setPositiveButton(ok ? "Lưu" : "Vẫn lưu", (d, w) -> {
                        Nas.save(this, n);
                        Ui.snack(this, "Đã lưu " + n.name);
                        finish();
                    })
                    .setNegativeButton("Sửa lại", null)
                    .show();
        }, e -> { wait.dismiss(); Ui.snack(this, App.errorText(e)); });
    }

    /** Looks for machines answering on the chosen protocol's port in this wifi's /24 network. */
    private void scan() {
        int p = Nas.FTP.equals(type) ? 21 : Nas.DAV.equals(type) ? 80 : 445;
        try { if (!port.getText().toString().trim().isEmpty()) p = Integer.parseInt(port.getText().toString().trim()); }
        catch (Exception ignored) { }
        final int scanPort = p;
        String base = null;
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        LinkProperties lp = cm == null ? null : cm.getLinkProperties(cm.getActiveNetwork());
        if (lp != null) for (LinkAddress la : lp.getLinkAddresses()) {
            if (la.getAddress() instanceof Inet4Address && !la.getAddress().isLoopbackAddress()) {
                String ip = la.getAddress().getHostAddress();
                if (ip != null && !ip.startsWith("100.")) base = ip.substring(0, ip.lastIndexOf('.') + 1);
            }
        }
        if (base == null) { Ui.snack(this, "Chưa thấy mạng wifi nhà, hãy bật wifi"); return; }
        final String prefix = base;
        AlertDialog wait = new AlertDialog.Builder(this).setTitle("Đang tìm…")
                .setMessage("Quét " + prefix + "1–254, cổng " + scanPort).setCancelable(false).show();
        App.bg(() -> {
            List<String> found = Collections.synchronizedList(new ArrayList<>());
            ExecutorService ex = Executors.newFixedThreadPool(48);
            for (int i = 1; i < 255; i++) {
                final String ip = prefix + i;
                ex.execute(() -> {
                    try (Socket s = new Socket()) {
                        s.connect(new InetSocketAddress(ip, scanPort), 450);
                        found.add(ip);
                    } catch (Exception ignored) { }
                });
            }
            ex.shutdown();
            ex.awaitTermination(15, TimeUnit.SECONDS);
            List<String> out = new ArrayList<>(found);
            out.sort((x, y) -> Integer.compare(Integer.parseInt(x.substring(x.lastIndexOf('.') + 1)),
                    Integer.parseInt(y.substring(y.lastIndexOf('.') + 1))));
            return out;
        }, list -> {
            wait.dismiss();
            if (list.isEmpty()) { Ui.snack(this, "Không thấy máy nào mở cổng " + scanPort + " trong mạng này"); return; }
            Ui.Sheet sh = new Ui.Sheet(this).title("Thấy " + list.size() + " máy");
            for (String ip : list) sh.add(R.drawable.ic_dns, ip, "cổng " + scanPort + " đang mở", null, false, () -> lan.setText(ip));
            sh.show();
        }, e -> { wait.dismiss(); Ui.snack(this, App.errorText(e)); });
    }
}
