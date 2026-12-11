package ch.oetiker.zimbra.personaooo.core;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Parses the per-persona configuration JSON written by the UI zimlets. */
public final class PersonaConfig {

    private PersonaConfig() {}

    /**
     * Parses the configuration keyed by identity id. Never throws: invalid or empty input
     * yields an empty map, and entries that are incomplete or malformed, or enabled with a blank text, are skipped.
     */
    public static Map<String, PersonaEntry> parse(String json) {
        Map<String, PersonaEntry> result = new LinkedHashMap<>();
        if (json == null || json.trim().isEmpty()) {
            return result;
        }
        JSONObject root;
        try {
            root = new JSONObject(json);
        } catch (JSONException e) {
            return result;
        }
        Iterator<?> keys = root.keys();
        while (keys.hasNext()) {
            String id = String.valueOf(keys.next());
            JSONObject o = root.optJSONObject(id);
            if (o == null) {
                continue;
            }
            try {
                PersonaEntry entry = parseEntry(id, o);
                if (entry != null) {
                    result.put(id, entry);
                }
            } catch (JSONException | java.time.format.DateTimeParseException e) {
                // skip malformed entry
            }
        }
        return result;
    }

    private static PersonaEntry parseEntry(String id, JSONObject o) throws JSONException {
        JSONArray arr = o.optJSONArray("addresses");
        if (arr == null || !o.has("text") || o.isNull("text")) {
            return null;
        }
        boolean enabled = o.optBoolean("enabled", false);
        String text = o.getString("text");
        if (enabled && text.trim().isEmpty()) {
            // Both UIs refuse this; never send an empty reply if the property was written otherwise.
            return null;
        }
        List<String> addresses = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            addresses.add(arr.getString(i).trim().toLowerCase(Locale.ROOT));
        }
        return new PersonaEntry(
                id,
                List.copyOf(addresses),
                enabled,
                text,
                parseInstant(o, "from"),
                parseInstant(o, "until"),
                o.optLong("rev", 0L));
    }

    private static Instant parseInstant(JSONObject o, String key) throws JSONException {
        if (!o.has(key) || o.isNull(key)) {
            return null;
        }
        return OffsetDateTime.parse(o.getString(key)).toInstant();
    }
}
