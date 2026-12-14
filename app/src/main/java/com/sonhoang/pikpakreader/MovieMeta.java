package com.sonhoang.pikpakreader;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Metadata of one movie code, stored as JSON in the app's cache. */
public class MovieMeta implements java.io.Serializable {

    public static class Actor implements java.io.Serializable {
        public String name = "", nameJa = "", photo = "";
    }

    public String code = "", title = "", titleJa = "", titleVi = "", plot = "", plotVi = "";
    public String cover = "", releaseDate = "", maker = "", label = "", series = "", director = "";
    public String trailer = "", source = "";
    public int runtimeMin;
    public List<String> tags = new ArrayList<>();
    public List<String> tagsVi = new ArrayList<>();
    public List<Actor> actors = new ArrayList<>();
    public List<String> gallery = new ArrayList<>();

    /** Title to show: Vietnamese if translated, else English, else Japanese. */
    public String displayTitle() {
        if (!titleVi.isEmpty()) return titleVi;
        if (!title.isEmpty()) return title;
        return titleJa;
    }

    public List<String> displayTags() {
        return tagsVi.size() == tags.size() && !tagsVi.isEmpty() ? tagsVi : tags;
    }

    public String displayPlot() {
        return plotVi.isEmpty() ? plot : plotVi;
    }

    public String actorNames() {
        StringBuilder sb = new StringBuilder();
        for (Actor a : actors) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(a.name.isEmpty() ? a.nameJa : a.name);
        }
        return sb.toString();
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("code", code);
            o.put("title", title);
            o.put("titleJa", titleJa);
            o.put("titleVi", titleVi);
            o.put("plot", plot);
            o.put("plotVi", plotVi);
            o.put("cover", cover);
            o.put("releaseDate", releaseDate);
            o.put("maker", maker);
            o.put("label", label);
            o.put("series", series);
            o.put("director", director);
            o.put("trailer", trailer);
            o.put("source", source);
            o.put("runtimeMin", runtimeMin);
            o.put("tags", new JSONArray(tags));
            o.put("tagsVi", new JSONArray(tagsVi));
            o.put("gallery", new JSONArray(gallery));
            JSONArray ac = new JSONArray();
            for (Actor a : actors) {
                JSONObject x = new JSONObject();
                x.put("name", a.name);
                x.put("nameJa", a.nameJa);
                x.put("photo", a.photo);
                ac.put(x);
            }
            o.put("actors", ac);
        } catch (JSONException ignored) { }
        return o;
    }

    public static MovieMeta fromJson(JSONObject o) {
        MovieMeta m = new MovieMeta();
        m.code = o.optString("code", "");
        m.title = o.optString("title", "");
        m.titleJa = o.optString("titleJa", "");
        m.titleVi = o.optString("titleVi", "");
        m.plot = o.optString("plot", "");
        m.plotVi = o.optString("plotVi", "");
        m.cover = o.optString("cover", "");
        m.releaseDate = o.optString("releaseDate", "");
        m.maker = o.optString("maker", "");
        m.label = o.optString("label", "");
        m.series = o.optString("series", "");
        m.director = o.optString("director", "");
        m.trailer = o.optString("trailer", "");
        m.source = o.optString("source", "");
        m.runtimeMin = o.optInt("runtimeMin", 0);
        m.tags = strings(o.optJSONArray("tags"));
        m.tagsVi = strings(o.optJSONArray("tagsVi"));
        m.gallery = strings(o.optJSONArray("gallery"));
        JSONArray ac = o.optJSONArray("actors");
        if (ac != null) {
            for (int i = 0; i < ac.length(); i++) {
                JSONObject x = ac.optJSONObject(i);
                if (x == null) continue;
                Actor a = new Actor();
                a.name = x.optString("name", "");
                a.nameJa = x.optString("nameJa", "");
                a.photo = x.optString("photo", "");
                m.actors.add(a);
            }
        }
        return m;
    }

    static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            String s = a.optString(i, "");
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }
}
