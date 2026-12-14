package com.sonhoang.pikpakreader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds a movie code such as IPZZ-991 or FC2-PPV-1234567 in a file name. No Android classes. */
public final class JavCode {

    private JavCode() { }

    private static final Pattern FC2 =
            Pattern.compile("(?i)FC2[\\s_-]*(?:PPV)?[\\s_-]*(\\d{5,8})");
    private static final Pattern HYPHEN =
            Pattern.compile("(?<![A-Za-z0-9])([A-Za-z]{2,7})[-_ ](\\d{2,5})(?!\\d)");
    private static final Pattern GLUED =
            Pattern.compile("(?<![A-Za-z0-9])([A-Za-z]{2,6})(\\d{3,5})(?![\\dA-Za-z])");
    /** Content-id style, e.g. 1start00123 or h_1234abc00123. */
    private static final Pattern CID =
            Pattern.compile("(?<![A-Za-z])(?:h_\\d+|\\d{1,3})([a-z]{2,6})(\\d{5})(?!\\d)");

    /** Prefixes that look like codes but are not (codecs, resolutions, sites...). */
    private static final String[] BLOCK = {
            "MP", "MKV", "AVI", "HEVC", "AVC", "AAC", "AC", "DTS", "FLAC", "WEB", "WEBDL", "WEBRIP",
            "HDR", "SDR", "BD", "BDRIP", "DVD", "DVDRIP", "FHD", "UHD", "HD", "SD", "VR", "CH",
            "PART", "CD", "DISC", "EP", "VOL", "SEASON", "S", "E", "X", "H", "AV", "COM", "NET",
            "TOP", "PPV", "FC", "PT", "BIT", "FPS", "KBPS", "MBPS", "LTX", "UNCENSORED", "LEAK",
    };

    /** Normalised code ("IPZZ-991", "FC2-PPV-1234567") or null if the name has none. */
    public static String find(String fileName) {
        if (fileName == null) return null;
        String n = fileName;
        int at = n.lastIndexOf('@');
        if (at >= 0 && at < n.length() - 1) n = n.substring(at + 1);   // "av4ch.com@DLDSS-508.mp4"
        n = n.replaceAll("(?i)\\b[\\w-]+\\.(com|net|org|cc|tv|me|xyz|vip|club|top|la|io)\\b", " ");
        n = n.replaceAll("(?i)\\.(mp4|mkv|avi|wmv|mov|ts|m2ts|flv|webm|m4v|rmvb|iso|srt|ass|ssa|vtt)$", "");
        n = n.replaceAll("(?i)\\b(\\d{3,4}p|[hx]\\.?26[45]|4k|8k|60fps)\\b", " ");

        Matcher m = FC2.matcher(n);
        if (m.find()) return "FC2-PPV-" + m.group(1);

        String best = pick(HYPHEN.matcher(n));
        if (best != null) return best;
        best = pick(GLUED.matcher(n));
        if (best != null) return best;
        Matcher c = CID.matcher(n.toLowerCase(Locale.ROOT));
        if (c.find()) return format(c.group(1), c.group(2));
        return null;
    }

    private static String pick(Matcher m) {
        while (m.find()) {
            String letters = m.group(1).toUpperCase(Locale.ROOT);
            if (blocked(letters)) continue;
            return format(letters, m.group(2));
        }
        return null;
    }

    private static boolean blocked(String letters) {
        for (String b : BLOCK) if (b.equals(letters)) return true;
        return false;
    }

    private static String format(String letters, String digits) {
        String d = digits.replaceFirst("^0+(?=\\d{3})", "");   // 00123 -> 123, keep at least 3 digits
        if (d.length() < 3) d = String.format(Locale.ROOT, "%03d", Integer.parseInt(d));
        return letters.toUpperCase(Locale.ROOT) + "-" + d;
    }

    /** DMM content id guess: IPZZ-991 -> ipzz00991. */
    public static String contentId(String code) {
        String[] p = code.toLowerCase(Locale.ROOT).split("-");
        if (p.length != 2) return code.toLowerCase(Locale.ROOT);
        StringBuilder d = new StringBuilder(p[1]);
        while (d.length() < 5) d.insert(0, '0');
        return p[0] + d;
    }

    /** Short tags read from the file name, shown as badges on each version. */
    public static List<String> fileTags(String fileName) {
        List<String> out = new ArrayList<>();
        if (fileName == null) return out;
        String n = fileName.toUpperCase(Locale.ROOT);
        String base = n.replaceAll("\\.[A-Z0-9]{2,4}$", "");
        if (n.matches(".*(UNCEN|UNCENSORED|無碼|无码|-U\\b|_U\\b).*")) out.add("Không che");
        if (n.contains("LEAK")) out.add("Leak");
        if (n.contains("LTX")) out.add("LTX");
        if (base.matches(".*\\d{3,5}-?C$") || n.contains("中文") || n.contains("CHS") || n.contains("CHT"))
            out.add("Phụ đề Trung");
        if (n.contains("2160P") || n.contains("4K") || n.contains("UHD")) out.add("4K");
        else if (n.contains("1080P") || n.contains("FHD")) out.add("1080p");
        if (n.contains("HEVC") || n.contains("H265") || n.contains("X265")) out.add("HEVC");
        if (n.matches(".*(CD|PART|PT)[-_ ]?[1-9]\\b.*")) {
            Matcher m = Pattern.compile("(CD|PART|PT)[-_ ]?([1-9])\\b").matcher(n);
            if (m.find()) out.add("Phần " + m.group(2));
        }
        return out;
    }
}
