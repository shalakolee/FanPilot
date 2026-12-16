package com.fanpilot.hatch;

import java.util.*;
import org.json.*;

// Private, bounded, in-memory preview only. Never append these strings to the export.
final class RestMessages {
  final ArrayDeque<String> recent = new ArrayDeque<>();
  int count;

  static boolean shadowDelta(JSONObject obj) {
    JSONObject status = obj.optJSONObject("iotStatus");
    return status != null && "SHADOW_GOT_DELTA".equals(status.opt("status"));
  }

  static boolean other(JSONObject obj) {
    JSONObject state = obj.optJSONObject("state");
    return !obj.has("result") && (state == null || state.optJSONObject("reported") == null);
  }

  void capture(JSONObject obj, String source) {
    if (!other(obj)) return;
    String body = obj.toString();
    if (body == null) return;
    if (body.length() > 8192) body = body.substring(0, 8192) + "… [truncated]";
    if (recent.size() == 30) recent.removeLast();
    recent.addFirst("#" + (++count) + " · " + source + "\n" + body);
  }

  void clear() {
    recent.clear();
    count = 0;
  }

  // Keep arbitrary keys (which may be names, IDs or addresses) out of the shared log.
  static String shape(JSONObject obj) {
    if (shadowDelta(obj)) return "iotStatus=SHADOW_GOT_DELTA · no playback confirmation";
    List<String> fields = new ArrayList<>();
    for (String key :
        Arrays.asList(
            "state",
            "current",
            "desired",
            "reported",
            "wifiStatus",
            "wifi",
            "bluetooth",
            "device",
            "status",
            "error",
            "version",
            "timestamp",
            "event",
            "type",
            "message",
            "data",
            "payload",
            "color",
            "sound",
            "playing",
            "controls",
            "battery",
            "clock",
            "settings",
            "routines",
            "button0",
            "srIds",
            "volume",
            "brightness",
            "timer",
            "update",
            "response",
            "ack",
            "shadow",
            "delta")) {
      if (!obj.has(key)) continue;
      Object v = obj.opt(key);
      fields.add(
          key
              + "="
              + (v instanceof JSONObject
                  ? "object"
                  : v instanceof JSONArray
                      ? "array"
                      : v instanceof Number
                          ? "number"
                          : v instanceof Boolean
                              ? "boolean"
                              : v == JSONObject.NULL ? "null" : "text"));
    }
    int hidden = obj.length() - fields.size();
    if (hidden > 0) fields.add(hidden + " unknown fields");
    return "Other · " + (fields.isEmpty() ? "empty object" : String.join(", ", fields));
  }
}
