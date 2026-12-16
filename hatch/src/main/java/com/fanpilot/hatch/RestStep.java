package com.fanpilot.hatch;

import static com.fanpilot.hatch.RestReports.value;

import org.json.*;

// One self-contained report. Never fill missing fields with phone estimates.
final class RestStep {
  final long id;
  final int step;
  final RestPreset mix;
  final long received;

  private RestStep(long id, int step, RestPreset mix) {
    this.id = id;
    this.step = step;
    this.mix = mix;
    received = android.os.SystemClock.elapsedRealtime();
  }

  static RestStep read(JSONObject current, long id) {
    int step = value(current, "step", Integer.MAX_VALUE);
    if (id <= 0
        || step < 1
        || !"routine".equals(current.opt("playing"))
        || current.optBoolean("paused")) return null;
    JSONObject color = current.optJSONObject("color"), sound = current.optJSONObject("sound");
    int r = value(color, "r", 65535), g = value(color, "g", 65535), b = value(color, "b", 65535);
    int level = value(color, "i", 65535), v = value(sound, "v", 65535);
    int sid = value(sound, "id", Integer.MAX_VALUE), track = -1;
    for (int i = 0; i < Rest2.IDS.length; i++) if (Rest2.IDS[i] == sid) track = Rest2.trackAt(i);
    if (track < 0 || v < 0 || sound.optBoolean("mute") || color == null) return null;
    if (value(color, "id", Integer.MAX_VALUE) == 9998) level = 0;
    if (level < 0 || r < 0 || g < 0 || b < 0 || value(color, "w", 65535) > 0) return null;
    int rgb = (scale(r) << 16) | (scale(g) << 8) | scale(b);
    return new RestStep(
        id, step, new RestPreset("Routine " + id, rgb, scale(level), track, scale(v)));
  }

  static int scale(int v) {
    return (v + 128) / 257;
  }

  boolean same(RestStep other) {
    return other != null
        && id == other.id
        && step == other.step
        && mix.color == other.mix.color
        && mix.level == other.mix.level
        && mix.track == other.mix.track
        && mix.volume == other.mix.volume;
  }

  JSONObject changes(RestPreset edit, boolean links) throws JSONException {
    JSONObject delta = new JSONObject();
    if (mix.color != edit.color || mix.level != edit.level) {
      JSONObject c = new JSONObject();
      if (mix.color != edit.color || mix.level == 0 || edit.level == 0) {
        c = Rest2.color(edit.color, edit.level);
        c.remove("until");
        if (edit.level == mix.level) c.remove("i");
      } else c.put("i", edit.level * 257);
      delta.put("color", c);
    }
    if (mix.track != edit.track || mix.volume != edit.volume) {
      JSONObject sound = new JSONObject();
      if (mix.track != edit.track) {
        int sid = Rest2.soundId(edit.track);
        sound.put("id", sid).put("mute", false);
        if (links && edit.track != 0) sound.put("url", RestAudio.url(sid));
      }
      if (mix.volume != edit.volume || mix.track == 0 && edit.track != 0)
        sound.put("v", edit.volume * 257);
      delta.put("sound", sound);
    }
    if (delta.length() == 0) throw new IllegalArgumentException("No changes");
    return new JSONObject().put("state", new JSONObject().put("current", delta));
  }
}
