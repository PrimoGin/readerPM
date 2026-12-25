package com.sonhoang.pikpakreader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The log of one download (Sơn 25/12: "Sao chép nhật ký"): what the server answered, when the app slowed down,
 * whether a list read again had new addresses. Lines carry no cookie, token or full address, so it can be pasted.
 * Kept small: past {@link #CAP} bytes only the newest {@link #KEEP} stay.
 */
final class DlLog {
    static final int CAP = 96 * 1024, KEEP = 64 * 1024;

    private DlLog() { }

    static File file(File filesDir, String uid) { return new File(new File(filesDir, "dllog"), uid + ".txt"); }

    static synchronized void add(File f, String line) {
        try {
            File dir = f.getParentFile();
            //noinspection ResultOfMethodCallIgnored
            if (dir != null) dir.mkdirs();
            String t = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.ROOT).format(new Date());
            try (OutputStream o = new FileOutputStream(f, true)) {
                o.write((t + " " + line.replace('\n', ' ') + "\n").getBytes(StandardCharsets.UTF_8));
            }
            if (f.length() > CAP) trim(f);
        } catch (IOException ignored) { }
    }

    /** Keeps the newest {@link #KEEP} bytes, from the start of a line. */
    private static void trim(File f) throws IOException {
        byte[] tail = new byte[KEEP];
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            r.seek(f.length() - KEEP);
            r.readFully(tail);
        }
        int from = 0;
        while (from < tail.length && tail[from] != '\n') from++;
        try (OutputStream o = new FileOutputStream(f)) {
            o.write("… (đã bỏ phần cũ)\n".getBytes(StandardCharsets.UTF_8));
            o.write(tail, Math.min(tail.length, from + 1), tail.length - Math.min(tail.length, from + 1));
        }
    }

    static synchronized String read(File f) {
        if (!f.exists()) return "";
        try (InputStream in = new FileInputStream(f)) { return new String(HlsGrab.readAll(in), StandardCharsets.UTF_8); }
        catch (IOException e) { return ""; }
    }

    static synchronized void delete(File f) {
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
