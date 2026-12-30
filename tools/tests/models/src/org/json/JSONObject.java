package org.json; import com.google.gson.*;
public class JSONObject { JsonObject o; public JSONObject(){o=new JsonObject();} JSONObject(JsonObject x){o=x;}
 public JSONObject(String s) throws JSONException { try{ o=JsonParser.parseString(s).getAsJsonObject(); }catch(RuntimeException e){ throw new JSONException(""+e);} }
 JsonElement g(String k) throws JSONException { JsonElement e=o.get(k); if(e==null) throw new JSONException("no "+k); return e; }
 public JSONObject optJSONObject(String k){ JsonElement e=o.get(k); return e!=null&&e.isJsonObject()?new JSONObject(e.getAsJsonObject()):null; }
 public JSONArray getJSONArray(String k) throws JSONException { return new JSONArray(g(k).getAsJsonArray()); }
 public String getString(String k) throws JSONException { return g(k).getAsString(); } public int getInt(String k) throws JSONException { return g(k).getAsInt(); } public long getLong(String k) throws JSONException { return g(k).getAsLong(); }
 public String optString(String k,String d){ return o.has(k)?o.get(k).getAsString():d; } public long optLong(String k,long d){ return o.has(k)?o.get(k).getAsLong():d; } public boolean optBoolean(String k){ return o.has(k)&&o.get(k).getAsBoolean(); }
 public JSONObject put(String k,Object v) throws JSONException { o.add(k, v instanceof JSONArray?((JSONArray)v).a: new Gson().toJsonTree(v)); return this; } public String toString(){return o.toString();} }
