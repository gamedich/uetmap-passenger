package ru.uetmap.passenger.beta;

import android.util.JsonReader;
import android.util.JsonToken;
import java.io.IOException;
import java.io.StringReader;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.util.LinkedHashMap;
import java.util.Map;

final class ClosureSnapshot {
    private ClosureSnapshot() {}

    static Map<String, String> parse(String json) throws JSONException, IOException {
        // Android org.json accepts some nonstandard JSON syntax. Reject it before reading IDs.
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            if (reader.peek() != JsonToken.BEGIN_ARRAY) throw new JSONException("Expected snapshot array");
            reader.skipValue();
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new JSONException("Trailing snapshot data");
        }
        JSONTokener tokener = new JSONTokener(json);
        Object value = tokener.nextValue();
        if (!(value instanceof JSONArray) || tokener.nextClean() != 0) throw new JSONException("Invalid snapshot");
        JSONArray array = (JSONArray) value;
        if (array.length() > 200) throw new JSONException("Too many closures");
        Map<String, String> entries = new LinkedHashMap<>();
        for (int i = 0; i < array.length(); ++i) {
            JSONObject item = array.getJSONObject(i);
            Object key = item.get("closure_id");
            if (!(key instanceof String || key instanceof Integer || key instanceof Long))
                throw new JSONException("Invalid closure ID");
            String id = key.toString().trim();
            if (id.isEmpty() || id.length() > 128 || entries.containsKey(id))
                throw new JSONException("Missing or repeated closure ID");
            JSONObject alert = item.optJSONObject("passenger_alert");
            JSONObject section = item.optJSONObject("blocked_segment");
            String title = label(alert, "title");
            if (title.isEmpty()) title = label(section, "title");
            JSONArray affected = item.optJSONArray("affected_routes");
            if (affected != null) {
                StringBuilder routes = new StringBuilder();
                for (int n = 0; n < Math.min(20, affected.length()); ++n) {
                    Object route = affected.opt(n);
                    if (!(route instanceof String || route instanceof Number)) continue;
                    String number = route.toString().trim();
                    if (number.isEmpty() || number.length() > 12) continue;
                    if (routes.length() > 0) routes.append(", ");
                    routes.append(number);
                }
                if (routes.length() > 0) title += (title.isEmpty() ? "" : " · ") + "Маршруты: " + routes;
            }
            entries.put(id, title.isEmpty() ? "Подробности на карте" : title);
        }
        return entries;
    }

    private static String label(JSONObject source, String field) {
        Object value = source == null ? null : source.opt(field);
        if (!(value instanceof String)) return "";
        String text = ((String) value).replaceAll("[\\p{Cntrl}]+", " ").trim();
        return text.length() <= 150 ? text : text.substring(0, 149) + "…";
    }
}
