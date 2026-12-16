package com.fanpilot.hatch;

import android.content.*;
import java.util.*;
import org.json.*;

// Only pass fixed event labels, numeric statuses and allowlisted protocol summaries.
final class RestLog {
  static final int LIMIT = 100;
  private final SharedPreferences prefs;

  RestLog(Context context) {
    prefs = context.getSharedPreferences("connectionHistory", 0);
  }

  boolean enabled() {
    return prefs.getBoolean("enabled", true);
  }

  void enable(boolean on) {
    prefs.edit().putBoolean("enabled", on).apply();
  }

  void clear() {
    prefs.edit().remove("events").apply();
  }

  void add(String event) {
    if (!enabled()) return;
    String old = prefs.getString("events", "");
    String[] rows = old.isEmpty() ? new String[0] : old.split("\n");
    StringBuilder out = new StringBuilder();
    for (int i = Math.max(0, rows.length - LIMIT + 1); i < rows.length; i++)
      out.append(rows[i]).append('\n');
    out.append(System.currentTimeMillis()).append(' ').append(event);
    prefs.edit().putString("events", out.toString()).apply();
  }

  String report() {
    StringBuilder out =
        new StringBuilder(
            "Rest Remote 0.23 · Android API "
                + android.os.Build.VERSION.SDK_INT
                + " · Time before copy");
    long now = System.currentTimeMillis();
    for (String line : prefs.getString("events", "").split("\n")) {
      int sep = line.indexOf(' ');
      if (sep < 1) continue;
      long ms = Math.max(0, now - Long.parseLong(line.substring(0, sep)));
      out.append(
              String.format(
                  Locale.ROOT,
                  "\n-%d:%02d:%02d.%03d ",
                  ms / 3600000,
                  ms / 60000 % 60,
                  ms / 1000 % 60,
                  ms % 1000))
          .append(line.substring(sep + 1));
    }
    return out.toString();
  }

  static String action(String control, int n) {
    switch (control) {
      case "sound":
        try {
          return "Sound " + Rest2.soundName(n);
        } catch (IllegalArgumentException e) {
          return "Unknown sound";
        }
      case "volume":
      case "light":
        return (control.equals("volume") ? "Volume " : "Brightness ") + Math.round(n / 2.55f) + "%";
      case "color":
        return String.format(Locale.ROOT, "Color #%06X", n & 0xffffff);
      case "power":
        return n == 0 ? "Power off" : "Power on";
      case "nightlight":
        return n == 1 ? "Test amber nightlight" : "Test nightlight off";
      case "solo":
        return "Start selected light without sound";
      case "preset":
        return "Play phone preset";
      case "timed":
        return "Test light for 2 minutes";
      case "routine":
        return "Start routine";
      case "liveEdit":
        return "Apply playback changes";
      default:
        return "Other control";
    }
  }

  static String summary(JSONObject obj) {
    JSONObject state = obj.optJSONObject("state");
    JSONObject reported = state == null ? null : state.optJSONObject("reported");
    JSONObject body = reported == null ? state : reported;
    JSONObject current = body == null ? null : body.optJSONObject("current");
    if (current == null) current = body == null ? obj : body;
    List<String> fields = new ArrayList<>();
    values(fields, obj, "", "status", "code", "error");
    if (obj.opt("result") instanceof Boolean || RestReports.value(obj, "result", 86400) >= 0)
      values(fields, obj, "", "result");
    else if (obj.has("result")) {
      Object r = obj.opt("result");
      String result = String.valueOf(r);
      fields.add(
          "result="
              + (Arrays.asList("OK", "ERROR", "FAIL", "BUSY", "INVALID", "FAILED")
                      .contains(result.toUpperCase(Locale.ROOT))
                  ? result
                  : "other"));
    }
    if (obj.has("wifiStatus")) fields.add("Wi-Fi status omitted");
    if (reported != null) fields.add("reported");
    if (body != null) {
      values(fields, body, "", "nightlightOn", "nightlightIntensity");
      JSONObject night = body.optJSONObject("nightlightColor");
      if (night != null) values(fields, night, "nightlightColor.", "id", "r", "g", "b", "w");
    }
    if (body != null)
      for (String k : new String[] {"button0", "srIds", "routines"}) {
        JSONArray ids = body.optJSONArray(k);
        if (ids != null) fields.add(k + " count=" + ids.length());
      }
    if (current != null) {
      values(fields, current, "", "i", "duration");
      String mode = current.optString("playing");
      if (Arrays.asList("remote", "routine", "none").contains(mode)) fields.add("playing=" + mode);
      if (current.has("srId")) fields.add("routine ID omitted");
      values(fields, current, "", "step", "paused");
      for (String k : new String[] {"color", "sound"}) {
        JSONObject ch = current.optJSONObject(k);
        if (ch == null) continue;
        values(
            fields,
            ch,
            k + ".",
            "id",
            "r",
            "g",
            "b",
            "w",
            "i",
            "v",
            "mute",
            "duration",
            "ignoreVolume");
        String until = ch.optString("until");
        if (Arrays.asList("indefinite", "duration").contains(until))
          fields.add(k + ".until=" + until);
        if (ch.has("url")) fields.add("track link included");
      }
    }
    return fields.isEmpty() ? "other JSON · contents omitted" : String.join(" ", fields);
  }

  private static void values(List<String> fields, JSONObject obj, String prefix, String... names) {
    for (String key : names) {
      Object n = obj.opt(key);
      if (n instanceof Boolean || RestReports.value(obj, key, 86400) >= 0)
        fields.add(prefix + key + "=" + n);
    }
  }
}
