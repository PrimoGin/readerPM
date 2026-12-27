package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Names and terms the translation must always write one way ("Lý Tiêu Dao"), one list per film or series of the
 * library so every episode shares it; films of web pages share one list (the iPhone app's NameList). Sent with the
 * instructions to Gemini, Groq and Hy-MT3.
 */
final class NameList {

    private NameList() { }

    static final int MOST = 200;

    /** One name: as it is in the subtitles, and as it must be written in the translation. */
    static final class Name {
        final String original, translated;
        Name(String o, String t) { original = o.trim(); translated = t.trim(); }
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("names", Context.MODE_PRIVATE);
    }

    /** The list a film belongs to: its library entry (a series shares one), else web films together, else one for the rest. */
    static String key(String movieKey, String url) {
        if (movieKey != null && !movieKey.isEmpty()) return "film:" + movieKey;
        if (url != null && url.startsWith("http") && !url.contains("mypikpak")) return "web";
        return "other";
    }

    static List<Name> load(Context c, String key) {
        List<Name> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null && !o.optString("o").trim().isEmpty() && !o.optString("t").trim().isEmpty())
                    out.add(new Name(o.optString("o"), o.optString("t")));
            }
        } catch (Exception ignored) { }
        return out;
    }

    static void save(Context c, String key, List<Name> names) {
        JSONArray a = new JSONArray();
        try {
            for (Name n : names) if (a.length() < MOST) a.put(new JSONObject().put("o", n.original).put("t", n.translated));
        } catch (Exception ignored) { }
        if (a.length() == 0) sp(c).edit().remove(key).apply();
        else sp(c).edit().putString(key, a.toString()).apply();
    }

    /** Lines "original = translation" for editing. */
    static String text(List<Name> names) {
        StringBuilder b = new StringBuilder();
        for (Name n : names) b.append(n.original).append(" = ").append(n.translated).append('\n');
        return b.toString().trim();
    }

    /** Reads the lines "original = translation" back; lines without both halves are left out. */
    static List<Name> parse(String text) {
        Map<String, Name> m = new LinkedHashMap<>();
        for (String line : (text == null ? "" : text).split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            Name n = new Name(line.substring(0, eq), line.substring(eq + 1));
            if (!n.original.isEmpty() && !n.translated.isEmpty()) m.put(n.original.toLowerCase(Locale.ROOT), n);
        }
        return new ArrayList<>(m.values());
    }

    /** A long list: only the names in the lines being translated, to keep the calls light. */
    static List<Name> needed(List<Name> names, List<String> texts) {
        if (names.size() <= 40) return names;
        String all = String.join("\n", texts).toLowerCase(Locale.ROOT);
        List<Name> out = new ArrayList<>();
        for (Name n : names) if (all.contains(n.original.toLowerCase(Locale.ROOT))) out.add(n);
        return out;
    }

    /** The sentence added to the instructions; "" without names. */
    static String order(List<Name> names) {
        if (names == null || names.isEmpty()) return "";
        JSONObject o = new JSONObject();
        try { for (Name n : names) o.put(n.original, n.translated); } catch (Exception ignored) { }
        return " The viewer has fixed how these names and terms must be written in the translation, as JSON of original "
                + "to translation; always use exactly these, also when the original is misheard or spelled a little "
                + "differently: " + o + ".";
    }

    /** Hy-MT3 is small: only the names in these lines, in the words its makers give for terms ("" with none). */
    static String terms(List<Name> names, String text, boolean zh) {
        if (names == null || names.isEmpty() || text == null) return "";
        String all = text.toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Name x : names) {
            if (n >= 12 || !all.contains(x.original.toLowerCase(Locale.ROOT))) continue;
            b.append(x.original).append(zh ? " 翻译成 " : " translates to ").append(x.translated).append('\n');
            n++;
        }
        return n == 0 ? "" : (zh ? "参考下面的翻译：\n" : "Reference the following translations:\n") + b + "\n";
    }

    /** Originals whose writing changed between two lists (added, removed or written otherwise). */
    static List<String> changed(List<Name> before, List<Name> after) {
        Map<String, String> a = new LinkedHashMap<>(), b = new LinkedHashMap<>();
        for (Name n : before) a.put(n.original.toLowerCase(Locale.ROOT), n.translated);
        for (Name n : after) b.put(n.original.toLowerCase(Locale.ROOT), n.translated);
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : b.entrySet()) if (!e.getValue().equals(a.get(e.getKey()))) out.add(e.getKey());
        for (String k : a.keySet()) if (!b.containsKey(k)) out.add(k);
        return out;
    }
}
