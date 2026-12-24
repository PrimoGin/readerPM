package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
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
 * Groq: the second online translator, used when Gemini has no calls left today or has no key (Sơn 20/12, after
 * reading Tamkun's Gemini → Groq → OpenRouter chain). Groq speaks the OpenAI chat API, so OpenRouter could be added
 * the same way later. The key is Sơn's own free key, typed in the app (kept with {@link Secret}).
 */
final class Groq {

    private Groq() { }

    static final String API = "https://api.groq.com/openai/v1/chat/completions";
    static final String DEFAULT_MODEL = "openai/gpt-oss-120b";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build();
    private static final Object TURN = new Object();
    private static long lastCall;
    /** Free tier since 14/12/2026: 10 calls a minute (100 a day); a little slower keeps clear of it. */
    private static final long GAP_MS = 6_300;
    /** Models a free key may use (24/12/2026); Llama 3.3 70B, Qwen3 32B and Kimi K2 were shut down. */
    static final String[] MODELS = {DEFAULT_MODEL, "qwen/qwen3.8-27b"};

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("groq", Context.MODE_PRIVATE);
    }

    static String key(Context c) {
        String s = sp(c).getString("key", "");
        return s.isEmpty() ? "" : Secret.dec(s);
    }

    static boolean hasKey(Context c) { return !key(c).isEmpty(); }

    static void setKey(Context c, String key) {
        String k = key == null ? "" : key.trim();
        sp(c).edit().putString("key", k.isEmpty() ? "" : Secret.enc(k)).remove("out").apply();
    }

    static String keyHint(Context c) {
        String k = key(c);
        return k.length() < 8 ? "" : "…" + k.substring(k.length() - 4);
    }

    static String model(Context c) {
        String m = sp(c).getString("model", "");
        return java.util.Arrays.asList(MODELS).contains(m) ? m : DEFAULT_MODEL;
    }

    static void setModel(Context c, String m) {
        sp(c).edit().putString("model", m == null ? "" : m.trim()).remove("out").apply();
    }

    private static String day() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    static boolean outToday(Context c) { return day().equals(sp(c).getString("out", "")); }

    static int usedToday(Context c) {
        return day().equals(sp(c).getString("used_day", "")) ? sp(c).getInt("used", 0) : 0;
    }

    private static void count(Context c) {
        SharedPreferences p = sp(c);
        int n = day().equals(p.getString("used_day", "")) ? p.getInt("used", 0) : 0;
        p.edit().putString("used_day", day()).putInt("used", n + 1).apply();
    }

    /** Usable now: has a key and calls left today. */
    static boolean ready(Context c) { return hasKey(c) && !outToday(c); }

    static String[] translate(Context c, List<Gemini.Item> context, List<String> lines, String target, String src) throws IOException {
        String key = key(c);
        if (key.isEmpty()) throw new Gemini.Refused("Chưa có khoá Groq", false, true, 0);
        if (outToday(c)) throw new Gemini.Refused("Đã hết lượt gọi Groq hôm nay", true, false, 0);
        String model = model(c);
        JSONObject body;
        try {
            body = new JSONObject()
                    .put("model", model)
                    .put("temperature", 0.2)
                    .put("messages", new JSONArray()
                            .put(new JSONObject().put("role", "system").put("content", Gemini.system(target, src)
                                    + " Wrap the array as {\"items\": [...]} so the reply is one JSON object."))
                            .put(new JSONObject().put("role", "user").put("content", Gemini.input(context, lines))))
                    .put("response_format", new JSONObject().put("type", "json_object"));
            // gpt-oss and other reasoning models: think as little as they can
            if (model.contains("gpt-oss")) body.put("reasoning_effort", "low");
            else if (model.contains("qwen3")) body.put("reasoning_effort", "none");
        } catch (Exception e) {
            throw new IOException("Không tạo được yêu cầu dịch");
        }
        synchronized (TURN) {
            long wait = lastCall + GAP_MS - System.currentTimeMillis();
            if (wait > 0) {
                try { Thread.sleep(wait); } catch (InterruptedException e) { throw new IOException("Đã dừng"); }
            }
            lastCall = System.currentTimeMillis();
            String out;
            try {
                out = post(c, key, body);
            } catch (Gemini.Refused e) {
                // some models refuse the JSON setting or the reasoning setting: once more without them
                String m = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
                if (!e.daily && !e.badKey && (m.contains("response_format") || m.contains("json") || m.contains("reasoning"))) {
                    body.remove("response_format");
                    body.remove("reasoning_effort");
                    out = post(c, key, body);
                } else throw e;
            }
            return parse(out, lines.size());
        }
    }

    private static String post(Context c, String key, JSONObject body) throws IOException {
        Request req = new Request.Builder()
                .url(API)
                .header("Authorization", "Bearer " + key)
                .post(RequestBody.create(body.toString(), JSON))
                .build();
        count(c);
        try (Response r = HTTP.newCall(req).execute()) {
            String s = r.body() != null ? r.body().string() : "";
            if (!r.isSuccessful()) throw refused(c, r.code(), s, r.header("Retry-After"));
            JSONObject j = new JSONObject(s);
            JSONArray ch = j.optJSONArray("choices");
            JSONObject first = ch != null ? ch.optJSONObject(0) : null;
            JSONObject msg = first != null ? first.optJSONObject("message") : null;
            String text = msg != null ? msg.optString("content", "") : "";
            if (text.isEmpty()) throw new Gemini.NoAnswer("Groq không trả bản dịch", false);
            return text;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Groq trả dữ liệu lạ");
        }
    }

    /** {"items": [...]} (asked for), a bare array, or pieces of either. */
    private static String[] parse(String out, int n) throws IOException {
        String s = out.trim();
        if (s.startsWith("```")) s = s.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("\\s*```$", "");
        try {
            if (s.startsWith("{")) {
                JSONObject o = new JSONObject(s);
                JSONArray a = o.optJSONArray("items");
                if (a == null) for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
                    a = o.optJSONArray(it.next());
                    if (a != null) break;
                }
                if (a != null) return Gemini.parse(a.toString(), n);
            }
        } catch (Exception ignored) { }
        return Gemini.parse(s, n);
    }

    private static Gemini.Refused refused(Context c, int code, String body, String retryAfter) {
        String msg = "";
        try {
            JSONObject e = new JSONObject(body).optJSONObject("error");
            if (e != null) msg = e.optString("message", "");
        } catch (Exception ignored) { }
        String low = (msg + " " + body).toLowerCase(Locale.ROOT);
        long retry = 0;
        try { if (retryAfter != null) retry = (long) (Double.parseDouble(retryAfter.trim()) * 1000); } catch (Exception ignored) { }
        Matcher m = Pattern.compile("try again in (?:(\\d+)m)?([0-9.]+)s").matcher(low);
        if (retry == 0 && m.find())
            retry = (m.group(1) != null ? Long.parseLong(m.group(1)) * 60_000 : 0) + (long) (Double.parseDouble(m.group(2)) * 1000);
        if (code == 401 || code == 403)
            return new Gemini.Refused("Groq từ chối khoá (" + code + ")" + (msg.isEmpty() ? "" : ": " + msg), false, true, 0);
        if (code == 429) {
            boolean daily = low.contains("per day") || low.contains("(rpd)") || low.contains("(tpd)") || retry > 15 * 60_000;
            if (daily) sp(c).edit().putString("out", day()).apply();
            return new Gemini.Refused(daily ? "Đã hết lượt gọi Groq hôm nay" : "Groq đang giới hạn tốc độ, chờ chút",
                    daily, false, retry > 0 ? retry : 20_000);
        }
        return new Gemini.Refused("Groq báo lỗi " + code + (msg.isEmpty() ? "" : ": " + msg), false, false, 15_000);
    }
}
