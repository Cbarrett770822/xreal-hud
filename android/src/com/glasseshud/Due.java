package com.glasseshud;

import java.util.ArrayList;
import java.util.List;
import org.json.*;

/** Finds which calendar entries are due. The page sets "ring", the time of the alert, or 0 for none. */
final class Due {
    /** The first alert after a time, or 0. */
    static long next(String calendar, long after) {
        long best = 0;
        for (JSONObject e : all(calendar)) {
            long ring = e.optLong("ring");
            if (ring > after && (best == 0 || ring < best)) best = ring;
        }
        return best;
    }

    static List<JSONObject> between(String calendar, long after, long until) {
        List<JSONObject> due = new ArrayList<>();
        for (JSONObject e : all(calendar)) if (e.optLong("ring") > after && e.optLong("ring") <= until && e.optLong("seen") != e.optLong("ring")) due.add(e);
        return due;
    }

    private static List<JSONObject> all(String calendar) {
        List<JSONObject> open = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(calendar);
            for (int i = 0; i < a.length(); i++) { JSONObject e = a.optJSONObject(i); if (e != null && e.optLong("done") == 0) open.add(e); }
        } catch (JSONException ignored) { }
        return open;
    }
}
