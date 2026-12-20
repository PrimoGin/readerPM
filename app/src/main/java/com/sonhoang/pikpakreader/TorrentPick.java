package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import org.libtorrent4j.FileStorage;
import org.libtorrent4j.TorrentInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The list of files in a torrent, to tick what to download (Sơn 20/12): videos and subtitles are
 * ticked at first, samples and the rest are not. Used before a torrent goes to the phone or the NAS.
 */
final class TorrentPick {

    private TorrentPick() { }

    interface Picked { void done(Set<Integer> want, Set<Integer> skip, String hash, String name); }

    static boolean video(String n) {
        return n.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|mkv|avi|mov|wmv|webm|m4v|ts|m2ts|flv|rmvb|mpg|mpeg)$");
    }

    static boolean sub(String n) {
        return n.toLowerCase(Locale.ROOT).matches(".*\\.(srt|ass|ssa|vtt|sub|idx|sup)$");
    }

    /** Shows the list; a torrent of one file goes straight on. */
    static void show(Activity a, byte[] data, Picked picked) { show(a, null, data, picked); }

    /** {@code magnet}: its trackers are asked for seeders and leechers, shown under the count. */
    static void show(Activity a, String magnet, byte[] data, Picked picked) {
        TorrentInfo ti;
        try { ti = TorrentInfo.bdecode(data); }
        catch (Exception e) { Ui.snack(a, "Thông tin torrent hỏng: " + App.errorText(e)); return; }
        FileStorage fs = ti.files();
        int n = fs.numFiles();
        String hash = ti.infoHash().toHex();
        if (n <= 1) { picked.done(all(n), new HashSet<>(), hash, ti.name()); return; }

        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        java.util.Collections.sort(order, (x, y) -> fs.filePath(x).compareToIgnoreCase(fs.filePath(y)));
        boolean anyMedia = false;
        for (int i = 0; i < n; i++) if (video(fs.fileName(i)) || sub(fs.fileName(i))) { anyMedia = true; break; }

        int pad = Ui.dp(a, 20);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        TextView head = Ui.text(a, "", 13, a.getColor(R.color.text2));
        head.setPadding(0, 0, 0, pad / 3);
        box.addView(head);
        TextView swarm = Ui.text(a, "", 13, a.getColor(R.color.text2));
        swarm.setPadding(0, 0, 0, pad / 3);
        box.addView(swarm);
        TorrentQuick.swarmInto(swarm, magnet, data, hash);
        CheckMark.Row[] rows = new CheckMark.Row[n];
        String root = ti.name() + "/";
        for (int i : order) {
            String name = fs.fileName(i);
            String path = fs.filePath(i);
            if (path.startsWith(root)) path = path.substring(root.length());
            String folder = path.length() > name.length() ? path.substring(0, path.length() - name.length() - 1) : "";
            boolean on = anyMedia ? (video(name) && !name.toLowerCase(Locale.ROOT).contains("sample")) || sub(name) : true;
            CheckMark.Row row = new CheckMark.Row(a, name + "\n" + App.humanSize(fs.fileSize(i))
                    + (folder.isEmpty() ? "" : " · " + folder), on);
            row.label.setTextSize(14);
            row.setPadding(0, pad / 3, 0, pad / 3);
            rows[i] = row;
            box.addView(row);
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle(ti.name())
                .setView(sv)
                .setPositiveButton("Tải", null)
                .setNeutralButton("Chọn hết", null)
                .setNegativeButton("Huỷ", null)
                .show();
        Runnable count = () -> {
            int k = 0;
            long size = 0;
            for (int i = 0; i < n; i++) if (rows[i].isChecked()) { k++; size += fs.fileSize(i); }
            head.setText(n + " file · đã chọn " + k + " · " + App.humanSize(size) + " / " + App.humanSize(fs.totalSize()));
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setText(k == 0 ? "Tải" : "Tải " + App.humanSize(size));
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setText(k == n ? "Bỏ hết" : "Chọn hết");
        };
        for (CheckMark.Row r : rows) r.setOnToggle(on -> count.run());
        count.run();
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            boolean allOn = true;
            for (CheckMark.Row r : rows) if (!r.isChecked()) { allOn = false; break; }
            for (CheckMark.Row r : rows) r.setChecked(!allOn);
            count.run();
        });
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Set<Integer> want = new HashSet<>(), skip = new HashSet<>();
            for (int i = 0; i < n; i++) (rows[i].isChecked() ? want : skip).add(i);
            if (want.isEmpty()) { Ui.snack(a, "Chọn ít nhất một file"); return; }
            dlg.dismiss();
            picked.done(want, skip, hash, ti.name());
        });
    }

    private static Set<Integer> all(int n) {
        Set<Integer> s = new HashSet<>();
        for (int i = 0; i < n; i++) s.add(i);
        return s;
    }
}
