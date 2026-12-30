package com.sonhoang.pikpakreader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Writer;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * uBlock's lists are cut into files ("!#include filters-2026.txt") and have parts for one kind of browser
 * ("!#if env_firefox … !#else … !#endif"). Written out whole here, without the parts that are not for this one (the
 * iPhone app's FilterIncludes; Sơn 30/12/2026: without it eleven files of uBlock's main list were never read).
 */
final class FilterParts {

    private FilterParts() { }

    interface Source { BufferedReader open(String url) throws IOException; }

    /** What this browser is, in uBlock's words: every other word is false. */
    private static final Set<String> OURS = new HashSet<>(Arrays.asList("ext_ublock", "env_chromium", "env_mobile", "cap_user_stylesheet", "true"));
    private static final int DEEP = 3;

    /** Copies the list, its parts in their places. A part that cannot be fetched is left out; returns how many were. */
    static int write(Source src, String url, BufferedReader in, Writer out) throws IOException { return write(src, url, in, out, 0, new HashSet<>()); }

    private static int write(Source src, String url, BufferedReader in, Writer out, int depth, Set<String> seen) throws IOException {
        seen.add(url);
        int missing = 0;
        Deque<boolean[]> ifs = new ArrayDeque<>();      // {this branch counts, the ones around it count}
        for (String line; (line = in.readLine()) != null; ) {
            String l = line.trim();
            if (l.startsWith("!#if ")) {
                boolean around = ifs.isEmpty() || ifs.peek()[0];
                ifs.push(new boolean[]{around && holds(l.substring(5)), around});
            } else if (l.equals("!#else")) {
                if (!ifs.isEmpty()) { boolean[] t = ifs.peek(); t[0] = t[1] && !t[0]; }
            } else if (l.startsWith("!#endif")) {
                if (!ifs.isEmpty()) ifs.pop();
            } else if (!ifs.isEmpty() && !ifs.peek()[0]) {
                continue;
            } else if (l.startsWith("!#include ")) {
                String part = beside(url, l.substring(10).trim());
                if (part == null || depth >= DEEP || seen.contains(part)) continue;
                try (BufferedReader r = src.open(part)) {
                    missing += write(src, part, r, out, depth + 1, seen);
                } catch (IOException e) {
                    missing++;
                }
            } else {
                out.write(line);
                out.write('\n');
            }
        }
        return missing;
    }

    /** A file in the list's own folder (or under it), as uBlock allows; null for anything else. */
    static String beside(String url, String name) {
        if (name.isEmpty() || name.contains("..") || name.contains(":") || name.startsWith("/") || name.contains("\\")) return null;
        int q = url.indexOf('?');
        String u = q < 0 ? url : url.substring(0, q);
        int cut = u.lastIndexOf('/');
        return cut < 8 ? null : u.substring(0, cut + 1) + name;
    }

    /** "env_chromium && !env_mv3", with brackets. A condition that cannot be read counts as true: rather a rule too many. */
    static boolean holds(String cond) {
        try {
            int[] at = {0};
            String s = cond.replaceAll("\\s+", "");
            boolean v = or(s, at);
            return at[0] != s.length() || v;
        } catch (RuntimeException e) {
            return true;
        }
    }

    private static boolean or(String s, int[] at) {
        boolean v = and(s, at);
        while (s.startsWith("||", at[0])) { at[0] += 2; v = and(s, at) | v; }
        return v;
    }

    private static boolean and(String s, int[] at) {
        boolean v = one(s, at);
        while (s.startsWith("&&", at[0])) { at[0] += 2; v = one(s, at) & v; }
        return v;
    }

    private static boolean one(String s, int[] at) {
        char c = s.charAt(at[0]);
        if (c == '!') { at[0]++; return !one(s, at); }
        if (c == '(') {
            at[0]++;
            boolean v = or(s, at);
            if (s.charAt(at[0]) != ')') throw new IllegalArgumentException();
            at[0]++;
            return v;
        }
        int from = at[0];
        while (at[0] < s.length() && (Character.isLetterOrDigit(s.charAt(at[0])) || s.charAt(at[0]) == '_')) at[0]++;
        if (at[0] == from) throw new IllegalArgumentException();
        return OURS.contains(s.substring(from, at[0]));
    }
}
