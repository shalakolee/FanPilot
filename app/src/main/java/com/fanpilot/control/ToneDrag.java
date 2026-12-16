package com.fanpilot.control;

import java.util.*;

// One in-flight preview, no pending trail. Release uses the normal full broadcast.
final class ToneDrag {
  private final MainActivity app;
  private final String key;
  private final boolean brightness;
  private final Set<String> touched = new LinkedHashSet<>();
  private int cursor, last = -1;

  ToneDrag(MainActivity app, String key, boolean brightness) {
    this.app = app;
    this.key = key;
    this.brightness = brightness;
  }

  static int channel(int level, int share) {
    return Math.round(2.55f * level * share / 100);
  }

  // If motion pauses mid-broadcast, catch up to the latest position once.
  private int pending;
  private final Runnable catchUp = () -> move(pending);

  void move(int value) {
    app.radio.h.removeCallbacks(catchUp);
    if (last == value) return;
    if (!app.radio.previewIdle()) {
      pending = value;
      app.radio.h.postDelayed(catchUp, 35);
      return;
    }
    int b = brightness ? value : app.prefs.getInt(key + "Brightness", 85);
    int w = brightness ? app.prefs.getInt(key + "Warmth", 50) : value;
    List<String> ids = app.targets(key);
    if (ids.isEmpty()) return;
    String id = ids.get(cursor % ids.size());
    if (app.radio.preview(id, cursor / ids.size(), channel(b, 100 - w), channel(b, w))) {
      touched.add(id);
      cursor++;
      last = value;
    }
  }

  boolean finish() {
    app.radio.h.removeCallbacks(catchUp);
    boolean sent = !touched.isEmpty();
    touched.clear();
    last = -1;
    cursor = 0;
    return sent;
  }

  void cancel() {
    for (String id : touched) {
      int b = app.prefs.getInt(id + "Brightness", 85);
      int w = app.prefs.getInt(id + "Warmth", 50);
      app.radio.send(id, 33, 0, channel(b, 100 - w), channel(b, w));
    }
    finish();
  }
}
