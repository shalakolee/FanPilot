package com.fanpilot.hatch;

import java.util.*;
import org.json.*;

// Per connection. Never treat a desired update, command echo or ACK as playback feedback.
final class RestReports {
  final Set<Long> routines = new LinkedHashSet<>();
  int count;
  String mode;
  long routine;
  private final Map<String, Integer> deferred = new HashMap<>();

  static int value(JSONObject obj, String key, int max) {
    Object v = obj == null ? null : obj.opt(key);
    if (!(v instanceof Integer || v instanceof Long)) return -1;
    long n = ((Number) v).longValue();
    return n >= 0 && n <= max ? (int) n : -1;
  }

  private void capture(JSONObject field, String name, int max) {
    int n = value(field, name, max);
    if (n >= 0) deferred.put(name, n);
  }

  boolean accept(JSONObject message, RestState state) {
    JSONObject envelope = message == null ? null : message.optJSONObject("state");
    JSONObject report = envelope == null ? null : envelope.optJSONObject("reported");
    JSONObject current = report == null ? null : report.optJSONObject("current");
    if (current == null) return false;
    JSONObject light = current.optJSONObject("color"), sound = current.optJSONObject("sound");
    String playing = current.optString("playing");
    boolean hasMode =
        "routine".equals(playing) || "remote".equals(playing) || "none".equals(playing);
    if (!hasMode && sound == null && light == null) return false;
    if (hasMode) {
      mode = playing;
      routine = 0;
      if ("routine".equals(mode)) {
        Object id = current.opt("srId");
        if (id instanceof Long || id instanceof Integer) {
          long n = ((Number) id).longValue();
          if (n > 0) {
            routine = n;
            if (routines.size() < 32) routines.add(n);
          }
        }
      }
      deferred.put("playing", "none".equals(mode) ? 0 : 1);
    }
    for (String key : new String[] {"i", "r", "g", "b"}) capture(light, key, 65535);
    capture(sound, "v", 65535);
    capture(sound, "id", Integer.MAX_VALUE);
    if (value(light, "id", Integer.MAX_VALUE) == 9998) deferred.put("i", 0);
    if ("none".equals(playing)) {
      deferred.put("i", 0);
      deferred.put("id", 19998);
    }
    count++;
    if (state != null) flush(state);
    return true;
  }

  void flush(RestState state) {
    if (state == null) return;
    if (deferred.containsKey("playing")) state.on = deferred.get("playing") == 1;
    if (deferred.containsKey("i")) state.level = (deferred.get("i") + 128) / 257;
    if (deferred.containsKey("v")) state.volume = (deferred.get("v") + 128) / 257;
    if (deferred.containsKey("id")) {
      state.track = -1;
      for (int i = 0; i < Rest2.IDS.length; i++)
        if (Rest2.IDS[i] == deferred.get("id")) state.track = Rest2.trackAt(i);
    }
    int shift = 16;
    for (String key : new String[] {"r", "g", "b"}) {
      if (deferred.containsKey(key))
        state.color =
            (state.color & ~(255 << shift)) | (((deferred.get(key) + 128) / 257) << shift);
      shift -= 8;
    }
    deferred.clear();
  }

  JSONObject play(long id) throws JSONException {
    if (!routines.contains(id)) throw new IllegalArgumentException("Unknown routine");
    JSONObject current = new JSONObject().put("srId", id).put("playing", "routine").put("step", 1);
    return new JSONObject().put("state", new JSONObject().put("current", current));
  }
}
