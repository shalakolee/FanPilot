package com.fanpilot.hatch;

import android.content.SharedPreferences;
import org.json.*;

final class RestPreset {
  static final int SLOTS = 12;

  static int freeSlot(SharedPreferences prefs) {
    for (int i = 0; i < SLOTS; i++) if (load(prefs, i) == null) return i;
    return -1;
  }

  final int lightMinutes, soundMinutes;
  final String name;
  final int color, level, track, volume;

  RestPreset(String name, int color, int level, int track, int volume) {
    this(name, color, level, track, volume, 0, 0);
  }

  RestPreset(
      String name,
      int color,
      int level,
      int track,
      int volume,
      int lightMinutes,
      int soundMinutes) {
    if (lightMinutes < 0 || lightMinutes > 120 || soundMinutes < 0 || soundMinutes > 120)
      throw new IllegalArgumentException();
    this.lightMinutes = lightMinutes;
    this.soundMinutes = soundMinutes;
    this.name = name.trim();
    if (this.name.length() < 1
        || this.name.length() > 32
        || color < 0
        || color > 0xffffff
        || level < 0
        || level > 255
        || volume < 0
        || volume > 255) throw new IllegalArgumentException();
    Rest2.soundId(track);
    this.color = color;
    this.level = level;
    this.track = track;
    this.volume = volume;
  }

  static RestPreset lightOnly(RestState s) {
    return new RestPreset(
        "Light only", s.color == 0 ? 0xffaa55 : s.color, s.level == 0 ? 48 : s.level, 0, s.volume);
  }

  static RestPreset from(String name, RestState s) {
    return new RestPreset(name, s.color, s.level, s.track, s.volume);
  }

  RestState state() {
    RestState s = new RestState();
    s.color = color;
    s.level = level;
    s.track = track;
    s.volume = volume;
    s.on = level > 0 || track != 0;
    return s;
  }

  String summary() {
    return (level == 0 ? "Light off" : Math.round(level / 2.55f) + "% light" + length(lightMinutes))
        + " · "
        + Rest2.soundName(track)
        + (track == 0 ? "" : " " + Math.round(volume / 2.55f) + "%" + length(soundMinutes));
  }

  private static String length(int minutes) {
    return minutes == 0 ? "" : " (" + minutes + "m)";
  }

  static RestPreset load(SharedPreferences prefs, int slot) {
    String raw = prefs.getString("mix" + slot, null);
    if (raw == null) {
      if (slot == 0) return new RestPreset("Warm rain", 0xffaa55, 48, 7, 26);
      if (slot == 1) return new RestPreset("Night light", 0xffaa55, 18, 0, 26);
      return null;
    }
    try {
      JSONObject x = new JSONObject(raw);
      return new RestPreset(
          x.getString("name"),
          x.getInt("rgb"),
          x.getInt("level"),
          x.getInt("track"),
          x.getInt("volume"),
          x.optInt("lightMinutes", 0),
          x.optInt("soundMinutes", 0));
    } catch (JSONException | IllegalArgumentException invalid) {
      return null;
    }
  }

  static void save(SharedPreferences prefs, int slot, RestPreset preset) {
    String encoded = "";
    if (preset != null)
      try {
        encoded =
            new JSONObject()
                .put("name", preset.name)
                .put("rgb", preset.color)
                .put("level", preset.level)
                .put("track", preset.track)
                .put("volume", preset.volume)
                .put("lightMinutes", preset.lightMinutes)
                .put("soundMinutes", preset.soundMinutes)
                .toString();
      } catch (JSONException impossible) {
        throw new IllegalStateException(impossible);
      }
    prefs.edit().putString("mix" + slot, encoded).apply();
  }

  JSONObject request() throws JSONException {
    return request(true);
  }

  JSONObject request(boolean links) throws JSONException {
    if (level == 0 && track == 0) return Rest2.change(state(), "power", 0);
    JSONObject light = Rest2.color(level == 0 ? 0 : color, level);
    light.remove("until");
    JSONObject sound =
        new JSONObject()
            .put("id", Rest2.soundId(track))
            .put("until", "indefinite")
            .put("mute", false);
    if (track != 0 && links) sound.put("url", RestAudio.url(Rest2.soundId(track)));
    if (track != 0) sound.put("v", volume * 257);
    if (level > 0 && lightMinutes > 0)
      light.put("until", "duration").put("duration", 60 * lightMinutes);
    if (track != 0 && soundMinutes > 0)
      sound.put("until", "duration").put("duration", 60 * soundMinutes);
    JSONObject current =
        new JSONObject()
            .put("srId", 0)
            .put("playing", "remote")
            .put("paused", false)
            .put("step", 0)
            .put("color", light)
            .put("sound", sound);
    return new JSONObject().put("state", new JSONObject().put("current", current));
  }
}
