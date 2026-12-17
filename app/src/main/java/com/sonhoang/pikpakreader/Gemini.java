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
 * {@link Secret}). Picks the newest "Flash-Lite" model the key can use, and keeps within the free tier:
 * one call at a time, at least {@link #GAP_MS} apart (15 calls a minute), counted per day
 * (Google's day ends at midnight Pacific time).
 */
final class Gemini {

    private Gemini() { }

    private static final String API = "https://generativelanguage.googleapis.com/v1beta/";
    /** 15 calls a minute on the free tier, with a little room. */
    static final long GAP_MS = 4200;
    /** Calls a day on the free tier of Flash-Lite. */
    static final int FREE_PER_DAY = 500;

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build();
    private static final Object TURN = new Object();
    private static long lastCall;

    /** What Google said no to. {@link #daily}: no more calls until tomorrow; {@link #badKey}: the key is wrong. */
    static final class Refused extends IOException {
        final boolean daily, badKey;
        final long retryMs;
        Refused(String m, boolean daily, boolean badKey, long retryMs) {
            super(m);
            this.daily = daily;
            this.badKey = badKey;
            this.retryMs = retryMs;
        }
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
        sp(c).edit().putString("key", k.isEmpty() ? "" : Secret.enc(k)).remove("model").apply();
    }

    /** "…a1b2" for the settings row. */
    static String keyHint(Context c) {
        String k = key(c);
        return k.length() < 8 ? "" : "…" + k.substring(k.length() - 4);
    }

    static String model(Context c) { return sp(c).getString("model", ""); }

    /** Asks Google which models the key may use and keeps the newest Flash-Lite. Background thread. */
    static String pickModel(Context c) throws IOException {
        String key = key(c);
        if (key.isEmpty()) throw new Refused("Chưa có khoá Gemini", false, true, 0);
        Request req = new Request.Builder().url(API + "models?pageSize=1000").header("x-goog-api-key", key).build();
        JSONObject j;
        try (Response r = HTTP.newCall(req).execute()) {
            String body = r.body() != null ? r.body().string() : "";
            if (!r.isSuccessful()) throw refused(r.code(), body, r.header("Retry-After"));
            j = new JSONObject(body);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Google trả dữ liệu lạ");
        }
        JSONArray ms = j.optJSONArray("models");
        String best = "";
        double bestV = -1;
        boolean bestPreview = true;
        Pattern ver = Pattern.compile("gemini-(\\d+(?:\\.\\d+)?)");
        for (int i = 0; ms != null && i < ms.length(); i++) {
            JSONObject m = ms.optJSONObject(i);
            if (m == null) continue;
            String name = m.optString("name", "");
            String low = name.toLowerCase(Locale.ROOT);
            if (!low.contains("flash-lite")) continue;
            if (low.contains("tts") || low.contains("image") || low.contains("audio") || low.contains("live")) continue;
            JSONArray how = m.optJSONArray("supportedGenerationMethods");
            if (how == null || !how.toString().contains("\"generateContent\"")) continue;
            Matcher mm = ver.matcher(low);
            double v = mm.find() ? Double.parseDouble(mm.group(1)) : 0;
            boolean preview = low.contains("preview") || low.contains("exp");
            // prefer a newer version; at the same version prefer a stable name
            if (v > bestV || (v == bestV && bestPreview && !preview)) {
                best = name;
                bestV = v;
                bestPreview = preview;
            }
        }
        if (best.isEmpty()) throw new IOException("Khoá này không dùng được mẫu Flash-Lite nào");
        if (best.startsWith("models/")) best = best.substring(7);
        sp(c).edit().putString("model", best).apply();
        return best;
    }

    // ------------------------------------------------------------------ calls today

    private static String day() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("America/Los_Angeles"));
        return f.format(new Date());
    }

    static int usedToday(Context c) {
        SharedPreferences p = sp(c);
        return day().equals(p.getString("day", "")) ? p.getInt("count", 0) : 0;
    }

    /** True when Google said today's calls are used up. */
    static boolean outToday(Context c) { return day().equals(sp(c).getString("out", "")); }

    private static void count(Context c) {
        SharedPreferences p = sp(c);
        String d = day();
        int n = d.equals(p.getString("day", "")) ? p.getInt("count", 0) : 0;
        p.edit().putString("day", d).putInt("count", n + 1).apply();
    }

    static String usageText(Context c) {
        return "Hôm nay đã gọi " + usedToday(c) + " lần (gói miễn phí: " + FREE_PER_DAY + " lần một ngày)"
                + (outToday(c) ? " · Google báo đã hết lượt hôm nay" : "");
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
     * for its turn so calls stay {@link #GAP_MS} apart.
     */
    static String[] translate(Context c, List<Item> context, List<String> lines, String target) throws IOException {
        String key = key(c);
        if (key.isEmpty()) throw new Refused("Chưa có khoá Gemini", false, true, 0);
        String model = model(c);
        if (model.isEmpty()) model = pickModel(c);
        JSONObject body = request(context, lines, target);
        String out;
        synchronized (TURN) {
            long wait = lastCall + GAP_MS - System.currentTimeMillis();
            if (wait > 0) {
                try { Thread.sleep(wait); } catch (InterruptedException e) { throw new IOException("Đã dừng"); }
            }
            lastCall = System.currentTimeMillis();
            out = call(c, key, model, body);
            if (out == null) {
                // the model went away: pick again once
                model = pickModel(c);
                out = call(c, key, model, body);
                if (out == null) throw new IOException("Không gọi được mẫu " + model);
            }
        }
        return parse(out, lines.size());
    }

    private static String call(Context c, String key, String model, JSONObject body) throws IOException {
        Request req = new Request.Builder()
                .url(API + "models/" + model + ":generateContent")
                .header("x-goog-api-key", key)
                .post(RequestBody.create(body.toString(), JSON))
                .build();
        count(c);
        try (Response r = HTTP.newCall(req).execute()) {
            String s = r.body() != null ? r.body().string() : "";
            if (r.code() == 404) return null;
            if (!r.isSuccessful()) {
                Refused e = refused(r.code(), s, r.header("Retry-After"));
                if (e.daily) sp(c).edit().putString("out", day()).apply();
                throw e;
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
                throw new IOException("Gemini không trả bản dịch" + (why.isEmpty() ? "" : " (" + why + ")"));
            }
            return sb.toString();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Gemini trả dữ liệu lạ");
        }
    }

    private static JSONObject request(List<Item> context, List<String> lines, String target) throws IOException {
        try {
            String lang = "en".equals(target) ? "English" : "Vietnamese";
            String sys = "You translate film subtitles into natural, spoken " + lang + ". "
                    + "The input is JSON: \"context\" holds earlier lines with their translations (for reference only, "
                    + "do not return them) and \"lines\" holds the lines to translate, each with an index i. "
                    + "The lines come from automatic speech recognition and may contain mistakes or cut sentences: "
                    + "use the context to guess what was meant. Keep each translation short like a subtitle, "
                    + "keep names as they are"
                    + ("vi".equals(target) ? ", and pick Vietnamese pronouns that fit the speakers when the context shows them" : "")
                    + ". Return a JSON array with exactly one object {\"i\": index, \"t\": translation} for every input line, "
                    + "in the same order, and nothing else.";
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
            in.put("context", ctx).put("lines", ls);

            JSONObject item = new JSONObject().put("type", "OBJECT")
                    .put("properties", new JSONObject()
                            .put("i", new JSONObject().put("type", "INTEGER"))
                            .put("t", new JSONObject().put("type", "STRING")))
                    .put("required", new JSONArray().put("i").put("t"));
            JSONObject gen = new JSONObject()
                    .put("temperature", 0.3)
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", new JSONObject().put("type", "ARRAY").put("items", item));
            return new JSONObject()
                    .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", sys))))
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                            .put("parts", new JSONArray().put(new JSONObject().put("text", in.toString())))))
                    .put("generationConfig", gen);
        } catch (Exception e) {
            throw new IOException("Không tạo được yêu cầu dịch");
        }
    }

    private static String[] parse(String out, int n) throws IOException {
        String[] res = new String[n];
        for (int i = 0; i < n; i++) res[i] = "";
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
            if (!loose.isEmpty() && loose.size() == n) for (int i = 0; i < n; i++) if (res[i].isEmpty()) res[i] = loose.get(i);
            return res;
        } catch (Exception e) {
            throw new IOException("Gemini trả bản dịch không đọc được");
        }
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
            boolean daily = low.contains("perday") || low.contains("per day") || low.contains("requests_per_day")
                    || low.contains("daily");
            return new Refused(daily ? "Đã hết lượt gọi Gemini hôm nay" : "Gemini đang giới hạn tốc độ, chờ chút",
                    daily, false, retry > 0 ? retry : 30_000);
        }
        return new Refused("Gemini báo lỗi " + code + (msg.isEmpty() ? "" : ": " + msg), false, false, 15_000);
    }
}
