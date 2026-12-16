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

  // If motion pauses mid-broadcast, catch up to the latest position once.
  private int pending;
  private final Runnable catchUp = () -> move(pending);

  void move(int value) {
    app.radio.h.removeCallbacks(catchUp);
    if (last == value || brightness && value == 0) return;
    if (!app.radio.previewIdle()) {
      pending = value;
      app.radio.h.postDelayed(catchUp, 35);
      return;
    }
    Tone old = Tone.read(app.prefs, key);
    Tone t = brightness ? new Tone(value, old.w) : new Tone(old.b, value);
    List<String> ids = app.targets(key);
    if (ids.isEmpty()) return;
    String id = ids.get(cursor % ids.size());
    LightFade.cancel(id);
    if (app.radio.preview(id, cursor / ids.size(), t.cool(), t.warm())) {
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
      Tone.read(app.prefs, id).send(app.radio, id);
    }
    finish();
  }
}
