package com.fanpilot.hatch;

import org.json.JSONObject;

// Keep only timing and light fields in memory. Never store raw Bluetooth data.
final class LightTrial {
  final long start;
  boolean markedOff;
  boolean lightOnly;
  int replies;
  String last = "No light data";
  String ended = "";
  String result = "Sending";

  LightTrial(long start) {
    this.start = start;
  }

  long seconds(long now) {
    return Math.max(0, now - start) / 1000;
  }

  void observe(JSONObject root, long now) {
    if (!ended.isEmpty()) return;
    replies++;
    JSONObject obj = root;
    for (String key : new String[] {"state", "reported", "current", "color"}) {
      JSONObject child = obj.optJSONObject(key);
      if (child != null) obj = child;
    }
    int intensity = obj.optInt("i", -1);
    int duration = obj.optInt("duration", -1);
    if (intensity < 0 && duration < 0) return;
    last = "Reply at " + seconds(now) + "s";
    if (intensity >= 0 && intensity <= 65535)
      last += " · brightness " + Math.round(intensity / 655.35) + "%";
    if (duration >= 0) last += " · duration " + duration + "s";
  }

  String summary(long now) {
    return (lightOnly ? "Light only · " : "2 min light test · ")
        + (ended.isEmpty() ? seconds(now) + "s elapsed" : ended)
        + "\n"
        + result
        + " · Replies "
        + replies
        + "\n"
        + last;
  }
}
