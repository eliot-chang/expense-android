package org.json;

import java.util.LinkedHashMap;
import java.util.Map;

public class JSONObject {
    private final Map<String, Object> map = new LinkedHashMap<>();

    public JSONObject() {}

    public JSONObject(String source) throws JSONException {
        Object parsed = JsonMiniParser.parse(source);
        if (!(parsed instanceof JSONObject)) throw new JSONException("Not a JSONObject");
        this.map.putAll(((JSONObject) parsed).map);
    }

    public JSONObject put(String key, Object value) throws JSONException {
        map.put(key, value);
        return this;
    }

    public JSONObject put(String key, int value) throws JSONException {
        map.put(key, value);
        return this;
    }

    public JSONObject put(String key, boolean value) throws JSONException {
        map.put(key, value);
        return this;
    }

    public String getString(String key) throws JSONException {
        Object v = map.get(key);
        if (v == null) throw new JSONException("Missing " + key);
        return String.valueOf(v);
    }

    public String optString(String key, String fallback) {
        Object v = map.get(key);
        return v == null ? fallback : String.valueOf(v);
    }

    public int optInt(String key, int fallback) {
        Object v = map.get(key);
        if (v instanceof Number) return ((Number) v).intValue();
        return fallback;
    }

    public boolean optBoolean(String key, boolean fallback) {
        Object v = map.get(key);
        if (v instanceof Boolean) return (Boolean) v;
        return fallback;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(JsonMiniParser.quote(e.getKey())).append(':').append(JsonMiniParser.stringify(e.getValue()));
        }
        return sb.append('}').toString();
    }
}
