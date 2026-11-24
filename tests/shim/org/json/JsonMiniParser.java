package org.json;

final class JsonMiniParser {
    private final String src;
    private int pos;

    private JsonMiniParser(String src) { this.src = src; }

    static Object parse(String src) throws JSONException {
        JsonMiniParser p = new JsonMiniParser(src);
        p.skipWs();
        Object val = p.readValue();
        p.skipWs();
        if (p.pos != p.src.length()) throw new JSONException("Trailing characters");
        return val;
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c == '\t') sb.append("\\t");
            else sb.append(c);
        }
        return sb.append('"').toString();
    }

    static String stringify(Object v) {
        if (v == null) return "null";
        if (v instanceof String) return quote((String) v);
        return v.toString();
    }

    private void skipWs() {
        while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) pos++;
    }

    private Object readValue() throws JSONException {
        skipWs();
        if (pos >= src.length()) throw new JSONException("Unexpected EOF");
        char c = src.charAt(pos);
        if (c == '{') return readObject();
        if (c == '[') return readArray();
        if (c == '"') return readString();
        if (src.startsWith("true", pos)) { pos += 4; return Boolean.TRUE; }
        if (src.startsWith("false", pos)) { pos += 5; return Boolean.FALSE; }
        if (src.startsWith("null", pos)) { pos += 4; return null; }
        return readNumber();
    }

    private JSONObject readObject() throws JSONException {
        pos++; // '{'
        JSONObject obj = new JSONObject();
        skipWs();
        if (pos < src.length() && src.charAt(pos) == '}') { pos++; return obj; }
        while (true) {
            skipWs();
            String key = readString();
            skipWs();
            if (pos >= src.length() || src.charAt(pos++) != ':') throw new JSONException("Expected ':'");
            obj.put(key, readValue());
            skipWs();
            if (pos >= src.length()) throw new JSONException("Unterminated object");
            char next = src.charAt(pos++);
            if (next == '}') return obj;
            if (next != ',') throw new JSONException("Expected ',' or '}'");
        }
    }

    private JSONArray readArray() throws JSONException {
        pos++; // '['
        JSONArray arr = new JSONArray();
        skipWs();
        if (pos < src.length() && src.charAt(pos) == ']') { pos++; return arr; }
        while (true) {
            arr.put(readValue());
            skipWs();
            if (pos >= src.length()) throw new JSONException("Unterminated array");
            char next = src.charAt(pos++);
            if (next == ']') return arr;
            if (next != ',') throw new JSONException("Expected ',' or ']'");
        }
    }

    private String readString() throws JSONException {
        if (pos >= src.length() || src.charAt(pos++) != '"') throw new JSONException("Expected '\"'");
        StringBuilder sb = new StringBuilder();
        while (pos < src.length()) {
            char c = src.charAt(pos++);
            if (c == '"') return sb.toString();
            if (c == '\\') {
                if (pos >= src.length()) throw new JSONException("Bad escape");
                char e = src.charAt(pos++);
                switch (e) {
                    case '"': case '\\': case '/': sb.append(e); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
                        pos += 4;
                        break;
                    default: throw new JSONException("Unknown escape: " + e);
                }
            } else {
                sb.append(c);
            }
        }
        throw new JSONException("Unterminated string");
    }

    private Number readNumber() throws JSONException {
        int start = pos;
        if (pos < src.length() && src.charAt(pos) == '-') pos++;
        while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
        boolean decimal = false;
        if (pos < src.length() && src.charAt(pos) == '.') {
            decimal = true;
            pos++;
            while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
        }
        String token = src.substring(start, pos);
        if (token.isEmpty()) throw new JSONException("Expected number at " + start);
        return decimal ? Double.valueOf(token) : Integer.valueOf(token);
    }
}
