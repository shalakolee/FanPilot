package com.fanpilot.hatch;

import java.util.*;
import org.json.*;

// Per connection. Never treat a desired update, command echo or ACK as playback feedback.
final class RestReports {
  final Set<Long> routines = new LinkedHashSet<>();
  private final Set<Long> ring = new LinkedHashSet<>(),
      saved = new LinkedHashSet<>(),
      heard = new LinkedHashSet<>();
  final Set<Long> pins = new LinkedHashSet<>();
  private android.content.SharedPreferences prefs;
  private String key;

  void loadPins(android.content.SharedPreferences store, String address) {
    prefs = store;
    try {
      key =
          android.util.Base64.encodeToString(
              java.security.MessageDigest.getInstance("SHA-256")
                  .digest(address.getBytes(java.nio.charset.StandardCharsets.US_ASCII)),
              android.util.Base64.NO_WRAP);
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new AssertionError(impossible);
    }
    pins.clear();
    for (String value : store.getStringSet(key, Collections.emptySet())) {
      try {
        long id = Long.parseLong(value);
        if (id > 0) pins.add(id);
      } catch (NumberFormatException ignored) {
      }
    }
    rebuild();
  }

  void togglePin(long id) {
    if (prefs == null || !routines.contains(id)) return;
    if (!pins.remove(id)) pins.add(id);
    Set<String> values = new LinkedHashSet<>();
    for (long n : pins) values.add(Long.toString(n));
    if (values.isEmpty()) prefs.edit().remove(key).apply();
    else prefs.edit().putStringSet(key, values).apply();
    rebuild();
  }

  final RestLibrary library = new RestLibrary();
  int resultReplies, acknowledgments, reported, other, shadowDeltas, lists, definitions, complete;
  boolean inventorySeen;
  int count;

  private boolean replace(JSONArray list, Set<Long> dst) {
    if (list == null || list.length() > 512) return false;
    Set<Long> fresh = new LinkedHashSet<>();
    for (int i = 0; i < list.length(); i++) {
      Object id = list.opt(i);
      if (!(id instanceof Long || id instanceof Integer)) return false;
      long n = ((Number) id).longValue();
      if (n > 0) fresh.add(n);
    }
    dst.clear();
    dst.addAll(fresh);
    return true;
  }

  String label(long id) {
    int pos = 0;
    for (long n : ring) {
      pos++;
      if (n == id) return "Ring " + pos + " · Routine " + id;
    }
    return (saved.contains(id) || library.routines.containsKey(id)
            ? "Saved"
            : heard.contains(id) ? "Observed" : "Pinned earlier")
        + " · Routine "
        + id;
  }

  private void rebuild() {
    routines.clear();
    routines.addAll(ring);
    routines.addAll(saved);
    routines.addAll(library.routines.keySet());
    routines.addAll(heard);
    routines.addAll(pins);
  }

  boolean inventory(JSONObject message) {
    JSONObject envelope = message == null ? null : message.optJSONObject("state");
    JSONObject report = envelope == null ? null : envelope.optJSONObject("reported");
    if (report == null) {
      if (message != null && message.has("result")) {
        resultReplies++;
        if ("OK".equalsIgnoreCase(message.optString("result"))) acknowledgments++;
      } else {
        other++;
        if (message != null && RestMessages.shadowDelta(message)) shadowDeltas++;
      }
      return false;
    }
    reported++;
    boolean changed = replace(report.optJSONArray("button0"), ring);
    JSONObject controls = report.optJSONObject("controls");
    if (!report.has("button0") && controls != null)
      changed = replace(controls.optJSONArray("button_0"), ring);
    changed |= replace(report.optJSONArray("srIds"), saved);
    if (changed) lists++;
    if (library.replace(report.optJSONArray("routines"))) {
      definitions++;
      changed = true;
    }
    if (changed) {
      inventorySeen = true;
      rebuild();
    }
    return changed;
  }

  int listed() {
    Set<Long> ids = new HashSet<>(ring);
    ids.addAll(saved);
    ids.addAll(library.routines.keySet());
    return ids.size();
  }

  RestStep active;
  final LinkedHashMap<Long, RestStep> snapshots = new LinkedHashMap<>();

  void inspect(JSONObject current) {
    RestStep incoming = RestStep.read(current, routine);
    if (incoming != null) {
      complete++;
      if (snapshots.size() >= 32 && !snapshots.containsKey(routine))
        snapshots.remove(snapshots.keySet().iterator().next());
      snapshots.put(routine, incoming);
    }
    active = incoming;
  }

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
    if (current.has("srId") || current.has("step") || current.has("playing")) active = null;
    if (!hasMode && !(current.opt("paused") instanceof Boolean) && sound == null && light == null)
      return false;
    if (hasMode) {
      mode = playing;
      routine = 0;
      if ("routine".equals(mode)) {
        Object id = current.opt("srId");
        if (id instanceof Long || id instanceof Integer) {
          long n = ((Number) id).longValue();
          if (n > 0) {
            routine = n;
            if (heard.size() < 32) heard.add(n);
            rebuild();
          }
        }
      }
      deferred.put("playing", "none".equals(mode) ? 0 : 1);
    }
    inspect(current);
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
