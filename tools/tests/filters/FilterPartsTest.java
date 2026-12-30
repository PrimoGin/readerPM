package com.sonhoang.pikpakreader;
// javac -d /tmp/fp app/src/main/java/com/sonhoang/pikpakreader/FilterParts.java tools/tests/filters/FilterPartsTest.java
// java -cp /tmp/fp com.sonhoang.pikpakreader.FilterPartsTest [thư mục chứa filters của uAssets]
import java.io.*; import java.nio.file.*; import java.util.*;
public class FilterPartsTest {
    static int bad;
    static void chk(String n, boolean ok) { System.out.println((ok ? "PASS " : "FAIL ") + n); if (!ok) bad++; }
    static String run(Map<String, String> net, String text, int[] miss) throws IOException {
        StringWriter w = new StringWriter();
        miss[0] = FilterParts.write(u -> { String t = net.get(u); if (t == null) throw new IOException("404"); return new BufferedReader(new StringReader(t)); },
                "https://x.io/f/filters.txt", new BufferedReader(new StringReader(text)), w);
        return w.toString();
    }
    public static void main(String[] a) throws Exception {
        int[] m = new int[1];
        Map<String, String> net = new HashMap<>();
        net.put("https://x.io/f/a.txt", "a1\n!#include sub/b.txt\na2");
        net.put("https://x.io/f/sub/b.txt", "b1\n!#include ../../bad.txt");
        net.put("https://x.io/f/loop.txt", "l1\n!#include loop.txt");
        chk("ghép file con lồng nhau, đúng chỗ", run(net, "t\n!#include a.txt\nz", m).equals("t\na1\nb1\na2\nz\n") && m[0] == 0);
        chk("file con thiếu thì đếm, phần còn lại vẫn đủ", run(net, "t\n!#include no.txt\nz", m).equals("t\nz\n") && m[0] == 1);
        chk("file tự gọi chính nó không lặp mãi", run(net, "!#include loop.txt", m).equals("l1\n"));
        chk("bỏ phần của Firefox, giữ phần else", run(net, "!#if env_firefox\nf\n!#else\nc\n!#endif\nz", m).equals("c\nz\n"));
        chk("if lồng nhau trong nhánh bị bỏ", run(net, "!#if env_firefox\n!#if env_chromium\nx\n!#else\ny\n!#endif\n!#include a.txt\n!#endif\nz", m).equals("z\n"));
        chk("điều kiện", FilterParts.holds("env_chromium") && !FilterParts.holds("!env_chromium") && FilterParts.holds("(env_firefox || env_mobile) && !ext_ubol")
                && !FilterParts.holds("cap_html_filtering") && FilterParts.holds("env_firefox||ext_ublock") && FilterParts.holds("???"));
        chk("không ra ngoài thư mục, không sang máy khác", FilterParts.beside("https://x.io/f/a.txt", "../b") == null && FilterParts.beside("https://x.io/f/a.txt", "https://y") == null);
        if (a.length > 0) {
            File dir = new File(a[0]);
            StringWriter w = new StringWriter();
            int miss = FilterParts.write(u -> Files.newBufferedReader(new File(dir, u.substring(u.indexOf("/f/") + 3)).toPath()), "https://x.io/f/filters.txt",
                    Files.newBufferedReader(new File(dir, "filters.txt").toPath()), w);
            long before = Files.lines(new File(dir, "filters.txt").toPath()).filter(l -> !l.isEmpty() && !l.startsWith("!")).count();
            long after = w.toString().lines().filter(l -> !l.isEmpty() && !l.startsWith("!")).count();
            System.out.println("uBlock filters thật: " + before + " -> " + after + " quy tắc, thiếu " + miss + " file");
            chk("danh sách thật có thêm quy tắc", after > before && miss == 0);
        }
        System.exit(bad);
    }
}
