package com.fanpilot.hatch;

import java.util.*;
import org.json.*;

// Stored routine definitions are distinct from live playback and never authorize a live edit.
final class RestLibrary {
  final Map<Long, List<RestPreset>> routines = new LinkedHashMap<>();
  int steps, readable;

  boolean replace(JSONArray list) {
    if (list == null || list.length() > 64) return false;
    Map<Long, List<RestPreset>> fresh = new LinkedHashMap<>();
    int total = 0, valid = 0;
    for (int i = 0; i < list.length(); i++) {
      JSONObject entry = list.optJSONObject(i);
      Object id = entry == null ? null : entry.opt("id");
      if (!(id instanceof Long || id instanceof Integer)) return false;
      long key = ((Number) id).longValue();
      JSONArray items = entry.optJSONArray("steps");
      if (key <= 0
          || fresh.containsKey(key)
          || items == null
          || items.length() == 0
          || total + items.length() > 128) return false;
      List<RestPreset> copies = new ArrayList<>();
      for (int n = 0; n < items.length(); n++) {
        JSONObject item = items.optJSONObject(n);
        if (item == null) return false;
        RestPreset preset = decode(key, n + 1, item);
        copies.add(preset);
        total++;
        if (preset != null) valid++;
      }
      fresh.put(key, copies);
    }
    routines.clear();
    routines.putAll(fresh);
    steps = total;
    readable = valid;
    return true;
  }

  private RestPreset decode(long id, int step, JSONObject item) {
    JSONObject color = item.optJSONObject("color"), sound = item.optJSONObject("sound");
    if (color == null || sound == null || sound.optBoolean("mute")) return null;
    JSONArray series = color.optJSONArray("series");
    if (series == null || series.length() != 1) return null;
    JSONObject rgb = series.optJSONObject(0);
    int r = RestReports.value(rgb, "r", 65535),
        g = RestReports.value(rgb, "g", 65535),
        b = RestReports.value(rgb, "b", 65535);
    int level = RestReports.value(color, "i", 32767), volume = RestReports.value(sound, "v", 32767);
    if (r < 0
        || g < 0
        || b < 0
        || level < 0
        || volume < 0
        || RestReports.value(rgb, "w", 65535) > 0) return null;
    int sid = RestReports.value(sound, "id", Integer.MAX_VALUE);
    for (int i = 0; i < Rest2.IDS.length; i++)
      if (Rest2.IDS[i] == sid) {
        int packed = RestStep.scale(r) << 16 | RestStep.scale(g) << 8 | RestStep.scale(b);
        return new RestPreset(
            "Rest " + id + " / " + step,
            packed,
            Math.round(level * 255f / 32767),
            Rest2.trackAt(i),
            Math.round(volume * 255f / 32767));
      }
    return null;
  }
}
