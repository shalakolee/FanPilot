package com.fanpilot.control;

import android.content.SharedPreferences;
import android.os.SystemClock;
import java.util.*;

// All senders, including the sync service, run on the main looper.
// A newer light action takes ownership, even across different Radio instances.
final class LightFade implements Runnable {
  private static final Map<String, LightFade> active = new LinkedHashMap<>();
  final Radio radio;
  final String id;
  final Tone from, to;
  final int duration, terminal;
  long start = -1;
  int pass;

  LightFade(Radio radio, String id, Tone from, Tone to, int ms, int terminal) {
    this.radio = radio;
    this.id = id;
    this.from = from;
    this.to = to;
    this.duration = ms;
    this.terminal = terminal;
  }

  static void cancel(String id) {
    LightFade old = active.remove(id);
    if (old != null) old.radio.h.removeCallbacks(old);
  }

  static void stop(Radio r) {
    for (LightFade f : new ArrayList<>(active.values())) if (f.radio == r) cancel(f.id);
  }

  static void start(Radio r, String id, Tone from, Tone to, int ms, int terminal) {
    cancel(id);
    LightFade fade = new LightFade(r, id, from, to, ms, terminal);
    active.put(id, fade);
    r.h.post(fade);
  }

  static void routine(Radio r, String id, int command, int seconds) {
    SharedPreferences p = r.state.prefs;
    Tone base = Tone.read(p, id);
    boolean off = !p.getBoolean(id + "estimate", true);
    if (seconds == 0
        || command == 17 && off
        || command == 16 && p.getBoolean(id + "estimate", false)) {
      r.send(id, command, 0, 0, 0);
      return;
    }
    Tone low = new Tone(1, base.w);
    if (command == 16) r.send(id, 16, 0, 0, 0);
    Tone target = command == 35 ? new Tone(Tone.raw(10), Tone.raw(50)) : command == 17 ? low : base;
    start(
        r,
        id,
        command == 16 || off ? low : base,
        target,
        seconds * 1000,
        command == 16 ? 33 : command);
  }

  public void run() {
    if (active.get(id) != this) return;
    if (!radio.state.names.contains(id)) {
      cancel(id);
      return;
    }
    if (!radio.previewIdle()) {
      radio.h.postDelayed(this, 35);
      return;
    }
    long now = SystemClock.uptimeMillis();
    // Share a start time and rotate scarce advertising slots across group members.
    for (LightFade f : active.values()) if (f.radio == radio && f.start < 0) f.start = now;
    if (now - start >= duration) {
      cancel(id);
      if (terminal == 33) to.send(radio, id);
      else radio.send(id, terminal, 0, 0, 0);
      return;
    }
    for (LightFade f : active.values()) {
      if (f.radio == radio && f.start == start && f.pass < pass) {
        radio.h.postDelayed(this, 35);
        return;
      }
    }
    Tone t = from.blend(to, (now - start) / (float) duration);
    radio.preview(id, pass++, t.cool(), t.warm());
    radio.h.postDelayed(this, Math.min(135, duration - (now - start)));
  }
}
