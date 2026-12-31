package com.sonhoang.pikpakreader;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * "Có bản mới" for the on-device models without a new build (Sơn 30/12/2026): models.json on the release that holds
 * them lists newer editions, written by the CI from ci/models.json after an edition was tried. As on the iPhone: asked
 * for when the app opens (at most twice a day, a toast tells) and each time the page of the models opens. Nothing is
 * downloaded until Sơn presses "Cập nhật".
 */
final class ModelNews {

    private static final String AT = "https://github.com/PrimoGin/readerPM-Public-APK/releases/download/asr-models/models.json";
    private static final long EVERY = 12 * 3_600_000L;
    private static volatile boolean loaded, asking;

    private ModelNews() { }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("model_news", Context.MODE_PRIVATE);
    }

    /** What was read last time; cheap after the first call. */
    static void load(Context c) {
        if (loaded) return;
        loaded = true;
        apply(sp(c).getString("json", ""), Updater.current(c));
    }

    /** Asks for the list when it is old. {@code changed}: main thread, only when it says something new. */
    static void check(Context ctx, Runnable changed) {
        load(ctx.getApplicationContext());
        long at = sp(ctx).getLong("at", 0), now = System.currentTimeMillis();
        if (now >= at && now - at < EVERY) return;
        ask(ctx, (ok, news) -> { if (news && changed != null) changed.run(); });
    }

    /** When the app opens: what to say about a new edition, once for each; null when there is nothing to say. */
    static String tell(Context c) {
        String w = waiting(c);
        if (w.isEmpty() || w.equals(sp(c).getString("told", ""))) return null;
        sp(c).edit().putString("told", w).apply();
        return "Mô hình nghe có bản mới: " + w + ". Vào Cài đặt › Phụ đề › Phụ đề AI trên máy để cập nhật.";
    }

    interface Answer {
        /** Main thread. {@code ok}: the list was read; {@code news}: it says something else than last time. */
        void on(boolean ok, boolean news);
    }

    private static final java.util.List<Answer> WAITS = new java.util.ArrayList<>();

    /** Asks now. Asked again while it is asking: both get the answer. Main thread. */
    static void ask(Context ctx, Answer done) {
        Context c = ctx.getApplicationContext();
        load(c);
        WAITS.add(done);
        if (asking) return;
        asking = true;
        App.bg(() -> {
            OkHttpClient http = new OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build();
            try (Response r = http.newCall(new Request.Builder().url(AT).header("User-Agent", "readerPM")
                    .cacheControl(okhttp3.CacheControl.FORCE_NETWORK).build()).execute()) {
                if (r.code() == 404) return "";
                if (!r.isSuccessful() || r.body() == null) throw new java.io.IOException("HTTP " + r.code());
                String s = r.body().string();
                new JSONObject(s);
                return s;
            }
        }, s -> {
            boolean same = s.equals(sp(c).getString("json", ""));
            sp(c).edit().putLong("at", System.currentTimeMillis()).putString("json", s).apply();
            if (!same) apply(s, Updater.current(c));
            answer(true, !same);
        }, e -> answer(false, false));
    }

    private static void answer(boolean ok, boolean news) {
        asking = false;
        java.util.List<Answer> to = new java.util.ArrayList<>(WAITS);
        WAITS.clear();
        for (Answer a : to) a.on(ok, news);
    }

    private static void apply(String json, long app) {
        JSONObject packs = null;
        try {
            packs = json.isEmpty() ? null : new JSONObject(json).optJSONObject("packs");
        } catch (Exception ignored) { }
        for (ModelPack m : ModelPack.ALL) {
            JSONObject o = packs == null ? null : packs.optJSONObject(m.id);
            // an edition that needs a newer app comes with that app
            m.offer(o == null || o.optLong("app", 0) > app ? null : edition(o));
        }
    }

    /** One edition from the list, or null when anything in it is not as it should be. */
    static ModelPack.Edition edition(JSONObject o) {
        try {
            JSONArray a = o.getJSONArray("parts");
            ModelPack.Part[] parts = new ModelPack.Part[a.length()];
            for (int i = 0; i < parts.length; i++) {
                JSONObject p = a.getJSONObject(i);
                String asset = p.getString("asset"), local = p.optString("local", asset), sha = p.getString("sha256");
                long size = p.getLong("size");
                if (!asset.matches("[A-Za-z0-9][A-Za-z0-9._-]*") || !local.matches("[A-Za-z0-9][A-Za-z0-9._-]*(/[A-Za-z0-9][A-Za-z0-9._-]*)?")
                        || !sha.matches("[0-9a-f]{64}") || size <= 0) return null;
                parts[i] = new ModelPack.Part(asset, local, size, sha, p.optBoolean("gz"), p.optLong("transfer", size));
            }
            String name = o.getString("name");
            if (parts.length == 0 || !name.matches("[A-Za-z0-9][A-Za-z0-9._-]*")) return null;
            return new ModelPack.Edition(o.getInt("n"), name, name, o.optString("size", ""), o.optString("note", ""), parts);
        } catch (Exception e) {
            return null;
        }
    }

    /** How many downloaded models have a newer edition, by name ("Haas-ja v1.5"); "" when none. */
    static String waiting(Context c) {
        load(c);
        StringBuilder b = new StringBuilder();
        for (ModelPack m : ModelPack.ALL) {
            ModelPack.Edition e = m.update(c);
            if (e != null) b.append(b.length() == 0 ? "" : ", ").append(m.shortTitle()).append(' ').append(e.name);
        }
        return b.toString();
    }
}
