package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Translating subtitle lines with Google's Gemini API, on the user's own AI Studio key (kept encrypted with
 * {@link Secret}). Uses a chain of free-tier models ({@link #PLAN}): one call at a time, spaced for the model's
 * calls a minute, counted per model per day (Google's day ends at midnight Pacific time); when a model's calls
 * for the day run out (counted here, or Google says so) the next model takes over.
 */
final class Gemini {

    private Gemini() { }

    private static final String API = "https://generativelanguage.googleapis.com/v1beta/";

    /**
     * The free-tier models to use, in order, with their limits (calls a minute, calls a day) as AI Studio shows
     * them for Sơn's key (18/12/2026; Helium and Gemma 24/12/2026). Matched by name against Google's own
     * model list, so the exact ids come from Google. When one model's calls for the day run out, the next one is
     * used. Best translators first (Sơn 24/12/2026); they have only 20 calls a day each, so they get the full
     * batches and the Lite models the small ones (see {@link #translate}). Models with no free calls (3.1 Pro, 2 Flash, 2 Flash Lite, 4 Neon, 4 Carbon) are left out on purpose.
     */
    private static final Object[][] PLAN = {
            // order by the test of 24/12/2026 (88 lines ja/en/ko/zh; HANDOFF 15as): how natural, how quick, how often busy
            {"4 hydrogen", 5, 20},
            {"3 flash", 5, 20},
            {"helium", 5, 20},
            {"3 8 flash", 5, 20},
            {"3 1 flash lite", 15, 500},
            {"3 5 flash lite", 15, 500},
            {"gemma 4 31b", 30, 14_400},
            {"gemma 4 26b", 30, 14_400},
            {"3 6 flash", 5, 20},
            {"2 5 flash lite", 10, 20},
    };

    /** Goes up when {@link #PLAN} gets new models, so a chain saved before is looked up again. */
    private static final int PLAN_V = 3;
    /** Gemma takes only 16,000 tokens a minute; a little less keeps clear of it. */
    private static final long GEMMA_TPM = 14_000;

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build();
    /** Gemini answers a full batch in 2 to 9 seconds when it is well; past 40 another model is quicker. */
    private static final OkHttpClient QUICK = HTTP.newBuilder().readTimeout(40, TimeUnit.SECONDS).build();
    private static final Object TURN = new Object();
    private static long lastCall;

    /** What Google said no to. {@link #daily}: no more calls until tomorrow; {@link #badKey}: the key is wrong. */
    static final class Refused extends IOException {
        final boolean daily, badKey;
        /** Google's own trouble (5xx, "high demand"). */
        boolean busy;
        final long retryMs;
        Refused(String m, boolean daily, boolean badKey, long retryMs) {
            super(m);
            this.daily = daily;
            this.badKey = badKey;
            this.retryMs = retryMs;
        }
    }

    /** The model answered without a translation (refused the lines, or nothing). */
    private static final class NoAnswer extends IOException {
        NoAnswer(String m) { super(m); }
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("gemini", Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ key and model

    static String key(Context c) {
        String s = sp(c).getString("key", "");
        return s.isEmpty() ? "" : Secret.dec(s);
    }

    static boolean hasKey(Context c) { return !key(c).isEmpty(); }

    static void setKey(Context c, String key) {
        String k = key == null ? "" : key.trim();
        sp(c).edit().putString("key", k.isEmpty() ? "" : Secret.enc(k)).remove("model").remove("chain").apply();
    }

    /** "…a1b2" for the settings row. */
    static String keyHint(Context c) {
        String k = key(c);
        return k.length() < 8 ? "" : "…" + k.substring(k.length() - 4);
    }

    /** One model of the chain: Google's id, a short name to show, and its free-tier limits. */
    static final class Model {
        final String id, label;
        final int perMin, perDay;
        Model(String id, String label, int perMin, int perDay) {
            this.id = id; this.label = label; this.perMin = perMin; this.perDay = perDay;
        }
        long gapMs() { return 60_000L / Math.max(1, perMin) + 300; }
    }

    /** The chain found for the key, best first (empty until {@link #pickModel} ran). */
    static List<Model> chain(Context c) {
        List<Model> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("chain", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Model(o.getString("id"), o.optString("label", o.getString("id")),
                        o.optInt("rpm", 5), o.optInt("rpd", 20)));
            }
        } catch (Exception ignored) { }
        // a chain saved by an older version has the old order
        java.util.Collections.sort(out, (a, b) -> rank(a) - rank(b));
        return out;
    }

    /** Place in {@link #PLAN}; last when it is not there. */
    private static int rank(Model m) {
        String a = core(m.id), b = core("gemini " + m.label.replaceFirst("(?i)^gemini\\s*", ""));
        for (int i = 0; i < PLAN.length; i++) if (PLAN[i][0].equals(a) || PLAN[i][0].equals(b)) return i;
        return PLAN.length;
    }

    private static boolean gemma(Model m) { return m.id.toLowerCase(Locale.ROOT).contains("gemma"); }

    /** Who takes a small call: Lite, then the models with 20 calls a day, and last Gemma (20 to 60 seconds a call). */
    private static int small(Model m) {
        return m.id.toLowerCase(Locale.ROOT).contains("lite") ? 0 : gemma(m) ? 2 : 1;
    }

    /** The chain was saved before the newest models were added to {@link #PLAN}. */
    private static boolean oldChain(Context c) { return sp(c).getInt("plan_v", 0) != PLAN_V; }

    /** About how many tokens a request is: one for each CJK letter, a third of one for the others. */
    static int tokens(String s) {
        int cjk = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= 0x2E80) cjk++;
        return cjk + (s.length() - cjk) / 3;
    }

    /** From this many lines on, a call is worth one of the 20 a day a strong model has. */
    private static final int STRONG_LINES = 20;
    /** Models that were overloaded or gave no translation: left alone until then. */
    private static final java.util.Map<String, Long> COOL = new java.util.concurrent.ConcurrentHashMap<>();

    /** The model for a call of {@code n} lines: strong ones first for a full batch, {@link #small} order for a small one; null: none left. */
    private static Model pick(Context c, int n, java.util.Set<String> not) {
        Model any = null, other = null;
        long now = System.currentTimeMillis();
        for (Model m : chain(c)) {
            if (left(c, m) <= 0 || not.contains(m.id)) continue;
            if (any == null) any = m;
            Long until = COOL.get(m.id);
            if (until != null && until > now) continue;
            if (n >= STRONG_LINES) return m;
            if (other == null || small(m) < small(other)) other = m;
        }
        return other != null ? other : any;
    }

    private static volatile String lastLabel = "";

    /** The model in use now (the first one with calls left today), or "". */
    static String model(Context c) {
        if (!lastLabel.isEmpty()) return lastLabel;
        for (Model m : chain(c)) if (left(c, m) > 0) return m.label;
        List<Model> ch = chain(c);
        return ch.isEmpty() ? "" : ch.get(0).label;
    }

    /** "3.5-flash-lite" style core of a model name: "gemini-3.5-flash-lite-preview-09-2025" → "3 5 flash lite". */
    static String core(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.startsWith("models/")) n = n.substring(7);
        n = n.replaceAll("[^a-z0-9]+", " ").trim();
        if (n.startsWith("gemini ")) n = n.substring(7);
        else if (!n.startsWith("gemma ")) return "";
        // drop what only tells the release apart: preview, latest, exp, dates and build numbers
        String prev;
        do {
            prev = n;
            n = n.replaceAll("\\s+(preview|latest|exp|experimental|stable|\\d{2,4})$", "").trim();
        } while (!n.equals(prev));
        // "gemma 4 26b a4b it" -> "gemma 4 26b"
        if (n.startsWith("gemma ")) n = n.replaceAll("^(gemma \\S+ \\S+).*$", "$1");
        return n;
    }

    /**
     * Asks Google which models the key may use and builds the chain from {@link #PLAN}. Returns the names in
     * order. Background thread.
     */
    static String pickModel(Context c) throws IOException {
        String key = key(c);
        if (key.isEmpty()) throw new Refused("Chưa có khoá Gemini", false, true, 0);
        JSONArray ms = new JSONArray();
        String page = "";
        for (int round = 0; round < 10; round++) {
            Request req = new Request.Builder()
                    .url(API + "models?pageSize=1000" + (page.isEmpty() ? "" : "&pageToken=" + page))
                    .header("x-goog-api-key", key).build();
            try (Response r = HTTP.newCall(req).execute()) {
                String body = r.body() != null ? r.body().string() : "";
                if (!r.isSuccessful()) throw refused(r.code(), body, r.header("Retry-After"));
                JSONObject j = new JSONObject(body);
                JSONArray part = j.optJSONArray("models");
                for (int i = 0; part != null && i < part.length(); i++) ms.put(part.get(i));
                page = j.optString("nextPageToken", "");
            } catch (IOException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException("Google trả dữ liệu lạ");
            }
            if (page.isEmpty()) break;
        }
        JSONArray chain = new JSONArray();
        StringBuilder names = new StringBuilder();
        try {
            for (Object[] want : PLAN) {
                String best = null, bestLabel = null;
                boolean bestPreview = true;
                for (int i = 0; i < ms.length(); i++) {
                    JSONObject m = ms.optJSONObject(i);
                    if (m == null) continue;
                    String id = m.optString("name", "");
                    String low = id.toLowerCase(Locale.ROOT);
                    if (low.contains("tts") || low.contains("image") || low.contains("audio") || low.contains("live")
                            || low.contains("embedding")) continue;
                    JSONArray how = m.optJSONArray("supportedGenerationMethods");
                    if (how == null || !how.toString().contains("\"generateContent\"")) continue;
                    String disp = m.optString("displayName", "");
                    if (!want[0].equals(core(id)) && !want[0].equals(core("gemini " + disp.replaceFirst("(?i)^gemini\\s*", ""))))
                        continue;
                    boolean preview = low.contains("preview") || low.contains("exp");
                    // a stable name beats a preview of the same model
                    if (best == null || (bestPreview && !preview)) {
                        best = id.startsWith("models/") ? id.substring(7) : id;
                        bestLabel = disp.isEmpty() ? best : disp;
                        bestPreview = preview;
                    }
                }
                if (best == null) continue;
                chain.put(new JSONObject().put("id", best).put("label", bestLabel)
                        .put("rpm", want[1]).put("rpd", want[2]));
                if (names.length() > 0) names.append(" → ");
                names.append(bestLabel);
            }
        } catch (Exception e) {
            throw new IOException("Google trả dữ liệu lạ");
        }
        if (chain.length() == 0) throw new IOException("Khoá này không dùng được mô hình Gemini Flash nào trong danh sách");
        sp(c).edit().putString("chain", chain.toString()).putInt("plan_v", PLAN_V).remove("model").apply();
        return names.toString();
    }

    // ------------------------------------------------------------------ calls today, per model

    private static String day() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("America/Los_Angeles"));
        return f.format(new Date());
    }

    private static int used(Context c, Model m) {
        SharedPreferences p = sp(c);
        return day().equals(p.getString("day", "")) ? p.getInt("n_" + m.id, 0) : 0;
    }

    /** Calls left today on {@code m}: 0 when used up or Google said so. */
    private static int left(Context c, Model m) {
        if (day().equals(sp(c).getString("out_" + m.id, ""))) return 0;
        return Math.max(0, m.perDay - used(c, m));
    }

    private static void count(Context c, Model m) {
        SharedPreferences p = sp(c);
        String d = day();
        SharedPreferences.Editor e = p.edit();
        if (!d.equals(p.getString("day", ""))) {
            // a new day: start every count again
            for (String k : p.getAll().keySet()) if (k.startsWith("n_")) e.remove(k);
            e.putString("day", d);
            e.apply();
            e = p.edit();
        }
        e.putInt("n_" + m.id, (d.equals(p.getString("day", "")) ? p.getInt("n_" + m.id, 0) : 0) + 1).apply();
    }

    /** A call Google could not take is not one of the day's calls (a wrong guess ends in Google's own "used up"). */
    private static void uncount(Context c, Model m) {
        int n = used(c, m);
        if (n > 0) sp(c).edit().putInt("n_" + m.id, n - 1).apply();
    }

    private static void markOut(Context c, Model m) { sp(c).edit().putString("out_" + m.id, day()).apply(); }

    /** Calls made today on all models. */
    static int usedToday(Context c) {
        int n = 0;
        for (Model m : chain(c)) n += used(c, m);
        return n;
    }

    /** Calls a day on all models of the chain together (500 before the chain is known). */
    static int perDayTotal(Context c) {
        int n = 0;
        for (Model m : chain(c)) n += m.perDay;
        return n > 0 ? n : 500;
    }

    /** True when every model's calls for today are used up. */
    static boolean outToday(Context c) {
        List<Model> ch = chain(c);
        if (ch.isEmpty() || oldChain(c)) return false;
        for (Model m : ch) if (left(c, m) > 0) return false;
        return true;
    }

    static String usageText(Context c) {
        List<Model> ch = chain(c);
        if (ch.isEmpty()) return "Chưa thử khoá: bấm Thử khoá để app tìm các mô hình miễn phí";
        StringBuilder sb = new StringBuilder("Hôm nay ");
        for (int i = 0; i < ch.size(); i++) {
            Model m = ch.get(i);
            if (i > 0) sb.append(" · ");
            sb.append(m.label).append(" ").append(used(c, m)).append("/").append(m.perDay);
            if (left(c, m) == 0) sb.append(" (hết)");
        }
        sb.append(". Đoạn dài dùng mô hình dịch tốt trước, câu lẻ dùng bản Lite; hết lượt hay quá tải thì tự đổi.");
        return sb.toString();
    }

    // ------------------------------------------------------------------ translating

    /** A subtitle line to translate, and lines already done for context. */
    static final class Item {
        final String text;
        String done;
        Item(String text, String done) { this.text = text; this.done = done; }
    }

    /**
     * Translates {@code lines} into {@code target} ("vi" or "en"); {@code context} are earlier lines with their
     * translations. Returns one translation per line ("" where Google gave none). Background thread; waits
     * for its turn so calls stay within the model's calls a minute; moves to the next model when one runs out.
     */
    static String[] translate(Context c, List<Item> context, List<String> lines, String target) throws IOException {
        return translate(c, context, lines, target, "");
    }

    /** {@code src}: the film's language as heard ("zh", "yue", "ja", "ko", "en", "" unknown) for how to write names. */
    static String[] translate(Context c, List<Item> context, List<String> lines, String target, String src) throws IOException {
        String key = key(c);
        if (key.isEmpty()) throw new Refused("Chưa có khoá Gemini", false, true, 0);
        if (chain(c).isEmpty()) pickModel(c);
        else if (oldChain(c)) {
            // the app got new models since the key was tried: look them up, or go on with the old ones
            try { pickModel(c); } catch (Refused e) { if (e.badKey) throw e; } catch (IOException ignored) { }
        }
        synchronized (TURN) { return batch(c, key, context, lines, target, src); }
    }

    /**
     * One batch, moved from model to model while they are busy. Lines Gemini refuses to translate are cut in half until
     * the refused one is alone: that one keeps its own words (""), the others are translated. Null: the model left the
     * line out, ask again. Called with {@link #TURN} held.
     */
    private static String[] batch(Context c, String key, List<Item> context, List<String> lines, String target, String src) throws IOException {
        int n = lines.size();
        JSONObject body = request(context, lines, target, src);
        boolean picked = false;
        int moves = 0;
        java.util.Set<String> not = new java.util.HashSet<>();     // models that refused this line
        {
            while (true) {
                Model use = pick(c, n, not);
                if (use == null) throw new Refused("Đã hết lượt gọi Gemini hôm nay (mọi mô hình)", true, false, 0);
                // keep within this model's calls a minute
                long gap = use.gapMs();
                if (gemma(use)) gap = Math.max(gap, tokens(body.toString()) * 60_000L / GEMMA_TPM);
                long wait = lastCall + gap - System.currentTimeMillis();
                if (wait > 0) {
                    try { Thread.sleep(wait); } catch (InterruptedException e) { throw new IOException("Đã dừng"); }
                }
                lastCall = System.currentTimeMillis();
                String out;
                try {
                    out = call(c, key, use, body);
                } catch (Refused e) {
                    if (e.daily) { markOut(c, use); continue; }      // this model is done for today: next one
                    if (e.badKey) throw e;
                    // overloaded or calling too fast: another model takes this batch
                    COOL.put(use.id, System.currentTimeMillis() + Math.max(e.busy ? 5 * 60_000 : 60_000, e.retryMs));
                    if (++moves > 4) throw e;
                    continue;
                } catch (java.io.InterruptedIOException e) {
                    // no answer in time: too slow just now, the next model takes the batch
                    COOL.put(use.id, System.currentTimeMillis() + 10 * 60_000);
                    if (++moves > 4) throw e;
                    continue;
                } catch (NoAnswer e) {
                    if (n > 1) {
                        int half = n / 2;
                        String[] all = new String[n];
                        String[] x = batch(c, key, context, lines.subList(0, half), target, src);
                        System.arraycopy(x, 0, all, 0, half);
                        try {
                            x = batch(c, key, context, lines.subList(half, n), target, src);
                            System.arraycopy(x, 0, all, half, n - half);
                        } catch (IOException later) { /* the first half is worth keeping; the rest is asked again */ }
                        return all;
                    }
                    // one line, refused: another model may take it, two refusals and it stays as it was said
                    not.add(use.id);
                    if (not.size() > 1) return new String[]{""};
                    continue;
                }
                if (out != null) {
                    String[] tr = parse(out, lines.size());
                    int got = 0;
                    for (String t : tr) if (t != null && !t.isEmpty()) got++;
                    if (got * 2 < lines.size() && moves < 4) {
                        // an empty list or half of it (Gemma 26B did so): the lines would be lost, the next model takes them
                        COOL.put(use.id, System.currentTimeMillis() + 10 * 60_000);
                        moves++;
                        continue;
                    }
                    lastLabel = use.label;
                    return tr;
                }
                // the model went away: ask Google for the list again, once
                markOut(c, use);
                if (picked) continue;
                picked = true;
                pickModel(c);
            }
        }
    }

    private static String call(Context c, String key, Model model, JSONObject body) throws IOException {
        JSONObject b = withThinking(body, model.id);
        if (NO_SCHEMA.contains(model.id)) return call1(c, key, model, plain(b));
        try {
            return call1(c, key, model, b);
        } catch (Refused e) {
            String m = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            if (!m.contains("schema") && !m.contains("json mode") && !m.contains("mime")) throw e;
            NO_SCHEMA.add(model.id);
            return call1(c, key, model, plain(withThinking(body, model.id)));
        }
    }

    /** Models that refused the JSON answer form (a 400 about it): the instructions alone ask for JSON then. */
    private static final java.util.Set<String> NO_SCHEMA = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private static JSONObject plain(JSONObject body) {
        try {
            JSONObject b = new JSONObject(body.toString());
            b.getJSONObject("generationConfig").remove("responseSchema");
            b.getJSONObject("generationConfig").remove("responseMimeType");
            return b;
        } catch (Exception e) {
            return body;
        }
    }

    /** Models that took no thinking setting (a 400 about it): sent without one from then on. */
    private static final java.util.Set<String> NO_THINK = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /**
     * Subtitles need no thinking, and thinking costs time and calls (Tamkun, 20/12): 2.x Flash models get a
     * budget of 0 (Pro the least it takes), 3.x and later the lowest level.
     */
    private static JSONObject withThinking(JSONObject body, String id) {
        if (NO_THINK.contains(id)) return body;
        try {
            String m = id.toLowerCase(Locale.ROOT);
            boolean pro = m.contains("pro");
            JSONObject think = new JSONObject();
            if (m.contains("gemini-2.")) think.put("thinkingBudget", pro ? 128 : 0);
            // Gemma 4 knows only on ("high") and off ("minimal"); Helium has "minimal" again
            else if (m.contains("gemma-4") || m.contains("helium")) think.put("thinkingLevel", "minimal");
            // 3.8 Flash refuses "minimal" (seen 24/12/2026)
            else if (m.contains("gemini-3.8")) think.put("thinkingLevel", "low");
            // Gemini 4 has no "minimal": low is its least
            else if (m.matches(".*gemini-[3-9].*")) think.put("thinkingLevel", pro || !m.contains("gemini-3") ? "low" : "minimal");
            else return body;
            JSONObject b = new JSONObject(body.toString());
            b.getJSONObject("generationConfig").put("thinkingConfig", think);
            return b;
        } catch (Exception e) {
            return body;
        }
    }

    private static String call1(Context c, String key, Model model, JSONObject sent) throws IOException {
        try {
            return post(c, key, model, sent);
        } catch (Refused e) {
            String m = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            if (m.contains("thinking") && sent.optJSONObject("generationConfig") != null
                    && sent.optJSONObject("generationConfig").has("thinkingConfig")) {
                NO_THINK.add(model.id);
                JSONObject plain;
                try {
                    plain = new JSONObject(sent.toString());
                    plain.getJSONObject("generationConfig").remove("thinkingConfig");
                } catch (Exception x) { throw e; }
                return post(c, key, model, plain);
            }
            throw e;
        }
    }

    private static String post(Context c, String key, Model model, JSONObject body) throws IOException {
        Request req = new Request.Builder()
                .url(API + "models/" + model.id + ":generateContent")
                .header("x-goog-api-key", key)
                .post(RequestBody.create(body.toString(), JSON))
                .build();
        count(c, model);
        try (Response r = (gemma(model) ? HTTP : QUICK).newCall(req).execute()) {
            String s = r.body() != null ? r.body().string() : "";
            if (r.code() >= 500) uncount(c, model);
            if (r.code() == 404) return null;
            if (!r.isSuccessful()) {
                throw refused(r.code(), s, r.header("Retry-After"));
            }
            JSONObject j = new JSONObject(s);
            JSONArray cand = j.optJSONArray("candidates");
            JSONObject first = cand != null ? cand.optJSONObject(0) : null;
            JSONObject content = first != null ? first.optJSONObject("content") : null;
            JSONArray parts = content != null ? content.optJSONArray("parts") : null;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; parts != null && i < parts.length(); i++) {
                JSONObject p = parts.optJSONObject(i);
                if (p != null && !p.optBoolean("thought", false)) sb.append(p.optString("text", ""));
            }
            if (sb.length() == 0) {
                String why = first != null ? first.optString("finishReason", "") : "";
                throw new NoAnswer("Gemini không trả bản dịch" + (why.isEmpty() ? "" : " (" + why + ")"));
            }
            return sb.toString();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Gemini trả dữ liệu lạ");
        }
    }

    /** The instructions for any model: shared by Gemini and Groq. */
    static String system(String target, String src) {
        String lang = "en".equals(target) ? "English" : "Vietnamese";
        boolean vi = !"en".equals(target);
        String s = src == null ? "" : src;
        String names;
        if (vi && ("zh".equals(s) || "yue".equals(s)))
            // Tamkun's rule: Chinese names read in Sino-Vietnamese, as Vietnamese viewers know them
            names = "write Chinese names of people, places, sects, martial arts moves and treasures in their Sino-Vietnamese "
                    + "(Hán-Việt) reading with capitals, e.g. 李逍遥 -> Lý Tiêu Dao, 峨眉派 -> phái Nga Mi, never in Pinyin; "
                    + "translate idioms and lines of poetry by their meaning (a well-known Hán-Việt idiom may stay as it is)";
        else if ("ja".equals(s))
            names = "write Japanese names in romaji (e.g. Tanaka Yuki), never translate their meaning, and leave out "
                    + "honorifics like -san or -chan unless they matter";
        else names = "keep names as they are";
        return "You translate film subtitles into natural, spoken " + lang + ". "
                + "The input is JSON: \"context\" holds earlier lines with their translations (for reference only, "
                + "do not return them) and \"lines\" holds the lines to translate, each with an index i. "
                + "The lines come from automatic speech recognition and may contain mistakes or cut sentences: "
                + "use the context to guess what was meant. Keep each translation short like a subtitle, "
                + names
                + (vi ? ", and pick Vietnamese pronouns that fit the speakers when the context shows them" : "")
                + ". Return a JSON array with exactly one object {\"i\": index, \"t\": translation} for every input line, "
                + "in the same order, and nothing else.";
    }

    /** The context and lines as the JSON the instructions describe. */
    static String input(List<Item> context, List<String> lines) throws Exception {
        JSONObject in = new JSONObject();
        JSONArray ctx = new JSONArray();
        for (Item it : context) {
            JSONObject o = new JSONObject();
            o.put("text", it.text);
            if (it.done != null) o.put("translation", it.done);
            ctx.put(o);
        }
        JSONArray ls = new JSONArray();
        for (int i = 0; i < lines.size(); i++) ls.put(new JSONObject().put("i", i).put("text", lines.get(i)));
        return in.put("context", ctx).put("lines", ls).toString();
    }

    private static JSONObject request(List<Item> context, List<String> lines, String target, String src) throws IOException {
        try {
            String sys = system(target, src);
            String in = input(context, lines);

            JSONObject item = new JSONObject().put("type", "OBJECT")
                    .put("properties", new JSONObject()
                            .put("i", new JSONObject().put("type", "INTEGER"))
                            .put("t", new JSONObject().put("type", "STRING")))
                    .put("required", new JSONArray().put("i").put("t"));
            JSONObject gen = new JSONObject()
                    .put("temperature", 0.15)
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", new JSONObject().put("type", "ARRAY").put("items", item));
            return new JSONObject()
                    .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys))))
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                            .put("parts", new JSONArray().put(new JSONObject().put("text", in)))))
                    .put("generationConfig", gen);
        } catch (Exception e) {
            throw new IOException("Không tạo được yêu cầu dịch");
        }
    }

    static String[] parse(String out, int n) throws IOException {
        String[] res = new String[n];
        // null: this line did not come back, it is asked again ("" would count as translated)
        try {
            String s = out.trim();
            if (s.startsWith("```")) s = s.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("\\s*```$", "");
            JSONArray a = new JSONArray(s);
            List<String> loose = new ArrayList<>();
            for (int k = 0; k < a.length(); k++) {
                JSONObject o = a.optJSONObject(k);
                if (o == null) continue;
                String t = o.optString("t", "").trim();
                int i = o.optInt("i", -1);
                if (i >= 0 && i < n) res[i] = t; else loose.add(t);
            }
            // no indexes given back: take them in order
            if (!loose.isEmpty() && loose.size() == n) for (int i = 0; i < n; i++) if (res[i] == null) res[i] = loose.get(i);
            return res;
        } catch (Exception e) {
            String[] part = salvage(out, n);
            if (part != null) return part;
            throw new IOException("Bản dịch trả về không đọc được");
        }
    }

    private static final Pattern PAIR = Pattern.compile("\\{\\s*\"i\"\\s*:\\s*(\\d+)\\s*,\\s*\"t\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    /**
     * A reply cut short (or with junk around it): keep the {"i", "t"} pairs that are whole (Tamkun, 20/12). Lines
     * missing from it stay null, so they are asked for again; null when nothing could be read.
     */
    static String[] salvage(String out, int n) {
        if (out == null) return null;
        String[] res = new String[n];
        int got = 0;
        Matcher m = PAIR.matcher(out);
        while (m.find()) {
            try {
                int i = Integer.parseInt(m.group(1));
                if (i < 0 || i >= n || res[i] != null) continue;
                res[i] = new JSONObject("{\"t\":\"" + m.group(2) + "\"}").getString("t").trim();
                got++;
            } catch (Exception ignored) { }
        }
        return got == 0 ? null : res;
    }

    private static Refused refused(int code, String body, String retryAfter) {
        String msg = "";
        String status = "";
        try {
            JSONObject e = new JSONObject(body).optJSONObject("error");
            if (e != null) {
                msg = e.optString("message", "");
                status = e.optString("status", "");
            }
        } catch (Exception ignored) { }
        String low = (msg + " " + body).toLowerCase(Locale.ROOT);
        long retry = 0;
        try { if (retryAfter != null) retry = Long.parseLong(retryAfter.trim()) * 1000; } catch (Exception ignored) { }
        Matcher m = Pattern.compile("retry in ([0-9.]+)s").matcher(low);
        if (retry == 0 && m.find()) retry = (long) (Double.parseDouble(m.group(1)) * 1000);
        if (code == 400 && (low.contains("api key not valid") || low.contains("api_key_invalid")))
            return new Refused("Khoá Gemini không đúng", false, true, 0);
        if (code == 401 || code == 403)
            return new Refused("Google từ chối khoá Gemini (" + code + ")" + (msg.isEmpty() ? "" : ": " + msg), false, true, 0);
        if (code == 429 || "RESOURCE_EXHAUSTED".equals(status)) {
            // per day, or a model this key gets no free calls on at all ("limit: 0")
            boolean daily = low.contains("perday") || low.contains("per day") || low.contains("requests_per_day")
                    || low.contains("daily") || low.matches("(?s).*limit:\\s*0\\b.*");
            return new Refused(daily ? "Đã hết lượt gọi Gemini hôm nay" : "Gemini đang giới hạn tốc độ, chờ chút",
                    daily, false, retry > 0 ? retry : 30_000);
        }
        Refused no = new Refused("Gemini báo lỗi " + code + (msg.isEmpty() ? "" : ": " + msg), false, false, 15_000);
        no.busy = code >= 500;
        return no;
    }
}
