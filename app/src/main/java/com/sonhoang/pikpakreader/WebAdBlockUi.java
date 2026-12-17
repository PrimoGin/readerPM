package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

/**
 * Screens for the WebView ad blocker's lists, shared by Settings and the browser menu:
 * which lists are on, list addresses of the user's own, and the user's own rules.
 */
final class WebAdBlockUi {

    private WebAdBlockUi() { }

    /**
     * The filter lists, each with a check; closing the sheet rebuilds the blocker if anything changed.
     * @param after runs on the UI thread once a rebuild finished (to refresh a row or reload the page); may be null
     */
    static void listsSheet(Activity a, Runnable after) {
        boolean[] changed = {false};
        Ui.Sheet sh = new Ui.Sheet(a).header("Danh sách lọc",
                "Bật thêm để chặn kỹ hơn. Nhiều danh sách thì dựng lâu hơn và tốn bộ nhớ hơn một chút; "
                        + "đóng bảng này là bộ chặn được dựng lại.", null, 0);
        for (WebAdBlock.List_ l : WebAdBlock.LISTS) {
            if (l == WebAdBlock.LISTS[0]) sh.group();
            if (l.id.equals(WebAdBlock.DNS_LIST)) sh.group();   // the lists that are off by default
            sh.check(R.drawable.ic_shield, l.name, l.note, WebAdBlock.listOn(a, l), on -> {
                WebAdBlock.setListOn(a, l, on);
                changed[0] = true;
            });
        }
        int custom = WebAdBlock.customList(a).size();
        sh.group().add(R.drawable.ic_link, "Thêm danh sách bằng link",
                custom == 0 ? "Dán link danh sách lọc dạng uBlock / AdBlock Plus / hosts" : custom + " link đang dùng",
                null, false, () -> customDialog(a, after));
        int rules = countRules(WebAdBlock.myRules(a));
        sh.add(R.drawable.ic_edit, "Quy tắc riêng của tôi",
                rules == 0 ? "Viết quy tắc theo cú pháp uBlock" : rules + " quy tắc (có cả phần tử đã ẩn)",
                null, false, () -> rulesDialog(a, after));
        sh.show().setOnDismissListener(d -> { if (changed[0]) rebuild(a, after); });
    }

    /** One list address per line. */
    static void customDialog(Activity a, Runnable after) {
        EditText e = box(a, WebAdBlock.customUrls(a), "https://…/filter.txt");
        new AlertDialog.Builder(a)
                .setTitle("Danh sách lọc bằng link")
                .setMessage("Mỗi dòng một link (danh sách kiểu uBlock, AdBlock Plus, AdGuard hoặc tệp hosts).")
                .setView(wrap(a, e))
                .setPositiveButton("Lưu", (d, w) -> {
                    String now = e.getText().toString().trim();
                    if (now.equals(WebAdBlock.customUrls(a).trim())) return;
                    WebAdBlock.setCustomUrls(a, now);
                    rebuild(a, after);
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    /** The user's own rules, uBlock syntax. */
    static void rulesDialog(Activity a, Runnable after) {
        EditText e = box(a, WebAdBlock.myRules(a), "||quangcao.com^\nvidu.com##.banner\n@@||trangcanmo.com^");
        new AlertDialog.Builder(a)
                .setTitle("Quy tắc riêng")
                .setMessage("Mỗi dòng một quy tắc, cú pháp uBlock:\n"
                        + "||tenmien.com^  chặn mọi thứ từ tên miền đó\n"
                        + "trang.com##.lop  ẩn phần tử trên trang đó\n"
                        + "##.lop  ẩn trên mọi trang\n"
                        + "@@||tenmien.com^  bỏ chặn\n"
                        + "Phần tử ẩn bằng cách chọn trên trang cũng nằm ở đây.")
                .setView(wrap(a, e))
                .setPositiveButton("Lưu", (d, w) -> {
                    String now = e.getText().toString().trim();
                    if (now.equals(WebAdBlock.myRules(a).trim())) return;
                    WebAdBlock.setMyRules(a, now);
                    rebuild(a, after);
                })
                .setNegativeButton("Huỷ", null)
                .show();
    }

    /** Rebuild in the background (only lists not on the phone yet are downloaded). */
    static void rebuild(Activity a, Runnable after) {
        Toast.makeText(a, "Đang dựng lại bộ chặn…", Toast.LENGTH_SHORT).show();
        App.bg(WebAdBlock.EXEC, () -> WebAdBlock.rebuild(a.getApplicationContext()),
                n -> {
                    Toast.makeText(a, "Bộ chặn dùng " + n + " danh sách", Toast.LENGTH_SHORT).show();
                    if (after != null) after.run();
                },
                e -> Toast.makeText(a, "Chưa dựng được: " + App.errorText(e), Toast.LENGTH_LONG).show());
    }

    private static int countRules(String s) {
        int n = 0;
        for (String l : s.split("\n")) {
            l = l.trim();
            if (!l.isEmpty() && !l.startsWith("!")) n++;
        }
        return n;
    }

    private static EditText box(Activity a, String text, String hint) {
        EditText e = new EditText(a);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setSingleLine(false);
        e.setMinLines(4);
        e.setMaxLines(12);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setTextSize(13);
        e.setHorizontallyScrolling(false);
        e.setHint(hint);
        e.setText(text);
        return e;
    }

    private static FrameLayout wrap(Activity a, EditText e) {
        FrameLayout f = new FrameLayout(a);
        int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
        f.setPadding(pad, pad / 2, pad, 0);
        f.addView(e);
        return f;
    }
}
