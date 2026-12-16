package com.fanpilot.control;

import android.content.SharedPreferences;

// Percentage keys stay readable by older builds and linked phones.
final class Tone {
  final int b, w;

  Tone(int level, int warmth) {
    b = level;
    w = warmth;
  }

  static int raw(int percent) {
    return (percent * 255 + 50) / 100;
  }

  static int percent(int value) {
    return (value * 100 + 127) / 255;
  }

  static int brightness(int value) {
    return value == 0 ? 0 : Math.max(1, percent(value));
  }

  int warm() {
    return (b * w + 127) / 255;
  }

  int cool() {
    return b - warm();
  }

  static Tone read(SharedPreferences p, String key) {
    return read(p, key + "Brightness", key + "Warmth", 85, 50);
  }

  static Tone read(SharedPreferences p, String level, String warmth, int b, int w) {
    return new Tone(
        p.getInt(level + "8", raw(p.getInt(level, b))),
        p.getInt(warmth + "8", raw(p.getInt(warmth, w))));
  }

  SharedPreferences.Editor save(SharedPreferences.Editor e, String level, String warmth) {
    return e.putInt(level, brightness(b))
        .putInt(warmth, percent(w))
        .putInt(level + "8", b)
        .putInt(warmth + "8", w);
  }

  void store(SharedPreferences p, String key) {
    save(p.edit(), key + "Brightness", key + "Warmth").apply();
  }

  void send(Radio r, String id) {
    r.send(id, 33, 0, cool(), warm());
  }

  Tone blend(Tone end, float fraction) {
    float t = fraction * fraction * (3 - 2 * fraction);
    return new Tone(Math.round(b + (end.b - b) * t), Math.round(w + (end.w - w) * t));
  }
}
