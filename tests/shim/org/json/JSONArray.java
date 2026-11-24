package org.json;

import java.util.ArrayList;
import java.util.List;

public class JSONArray {
    private final List<Object> items = new ArrayList<>();

    public JSONArray() {}

    public JSONArray(String source) throws JSONException {
        Object parsed = JsonMiniParser.parse(source);
        if (!(parsed instanceof JSONArray)) throw new JSONException("Not a JSONArray");
        this.items.addAll(((JSONArray) parsed).items);
    }

    public JSONArray put(Object value) {
        items.add(value);
        return this;
    }

    public int length() { return items.size(); }

    public JSONObject getJSONObject(int index) throws JSONException {
        Object v = items.get(index);
        if (!(v instanceof JSONObject)) throw new JSONException("Not a JSONObject at " + index);
        return (JSONObject) v;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(JsonMiniParser.stringify(items.get(i)));
        }
        return sb.append(']').toString();
    }
}
