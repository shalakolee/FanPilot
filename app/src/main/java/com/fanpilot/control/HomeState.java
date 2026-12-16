package com.fanpilot.control;

import android.content.*;
import java.util.*;

final class HomeState {
  static Runnable listener;

  static void refresh() {
    if (listener != null) listener.run();
  }

  static boolean matches(SharedPreferences prefs, String id, String source) {
    return prefs.getStringSet(id + "handsets", Collections.emptySet()).contains(source)
        || Remote.learned(id)
            && Remote.guided(Collections.singleton(source), null, Remote.style(id)).contains(id);
  }

  final SharedPreferences prefs, names;
  final Map<String, Long> repeats = new HashMap<>();

  HomeState(Context c) {
    prefs = c.getSharedPreferences("settings", 0);
    names = c.getSharedPreferences("names", 0);
  }

  void observe(String source, int button, long now) {
    for (String id : names.getAll().keySet()) {
      if (id.startsWith("@") || !matches(prefs, id, source)) continue;
      int cmd = button >>> 24,
          a = (button >>> 16) & 255,
          x = (button >>> 8) & 255,
          y = button & 255;
      boolean old = source.startsWith("R:1-");
      boolean shortFrame = source.endsWith("FFF000") || source.endsWith("FFF001");
      boolean toggle = cmd == 9 || ((cmd == 16 || cmd == 17) && !shortFrame);
      String repeat = id + "/" + (toggle ? 9 : button);
      if (repeats.size() > 256) repeats.clear();
      Long last = repeats.get(repeat);
      if (last != null && now <= last) continue;
      repeats.put(repeat, now);
      if (last != null && now - last < (toggle ? 650 : 240)) continue;
      if (toggle) cmd = 9;
      if (old && cmd != 33 && !Protocol.rgbCommand(cmd)) {
        a = x;
        x = y;
        if (cmd == 49 || cmd == 50) x = a;
      }
      if (cmd == 50) cmd = 49;
      if (cmd == 81) cmd = 65;
      apply(id, cmd, a, x, y, true);
    }
  }

  void apply(String id, int cmd, int a, int x, int y, boolean heard) {
    if (!names.contains(id)) return;
    SharedPreferences.Editor e = prefs.edit();
    String p = id + "estimate", speed = id + "speed", mode = id + "mode";
    long now = System.currentTimeMillis();
    int[] fields = {};
    if (Protocol.rgbCommand(cmd)) {
      if (!prefs.getBoolean(id + "rgbEnabled", false)) return;
      if (cmd == Protocol.RGB_COLOR) {
        e.putInt(id + "rgb", android.graphics.Color.rgb(a, x, y))
            .putBoolean(id + "rgbCycle", false);
      } else if (cmd == Protocol.RGB_POWER) {
        e.putBoolean(id + "rgbOn", a != 0);
        if (a == 0) e.putBoolean(id + "rgbCycle", false);
      } else e.putBoolean(id + "rgbCycle", cmd == Protocol.RGB_START);
      e.putString(id + "rgbOrigin", heard ? "Remote" : "This phone").apply();
      refresh();
      return;
    }
    if (Protocol.auxiliary(cmd) || cmd == Protocol.OSCILLATE) {
      boolean aux = Protocol.auxiliary(cmd);
      String feature = aux ? "aux" : "osc";
      if (!prefs.getBoolean(id + feature + "Enabled", false) || (!aux && a != 0 && a != 1)) return;
      e.putBoolean(id + feature + "On", aux ? cmd == Protocol.AUX_ON : a == 1).apply();
      refresh();
      return;
    }
    switch (cmd) {
      case 9:
        if (!prefs.contains(p)) return;
        e.putBoolean(p, !prefs.getBoolean(p, false));
        fields = new int[] {0};
        break;
      case 16:
      case 17:
        e.putBoolean(p, cmd == 16);
        fields = new int[] {0};
        break;
      case 111:
        e.putBoolean(id + "auxOn", false).putBoolean(id + "oscOn", false);
        e.putBoolean(id + "rgbOn", false).putBoolean(id + "rgbCycle", false);
        fields = new int[] {0, 3};
        e.putBoolean(p, false)
            .putInt(speed, 0)
            .remove(mode)
            .remove(id + "deadline")
            .remove(id + "ramp")
            .remove(id + "phoneTimer");
        break;
      case 35:
        fields = new int[] {0, 1, 2};
        e.putBoolean(p, true).putInt(id + "Brightness", 10).putInt(id + "Warmth", 50);
        break;
      case 49:
        if (x < 0 || x > prefs.getInt(id + "max", 6)) return;
        fields = new int[] {3};
        if (x == 0) e.putBoolean(id + "oscOn", false);
        if (x == 0 || heard) e.remove(id + "ramp");
        e.putInt(speed, x).remove(mode);
        break;
      case 51:
        if (a > 2) return;
        fields = new int[] {3};
        e.remove(id + "ramp");
        if (a == 0) e.remove(mode);
        else if (a <= 2) e.putString(mode, a == 1 ? "Sleep" : "Breeze").remove(speed);
        break;
      case 21:
        fields = new int[] {4};
        e.putBoolean(id + "reverse", a != 0);
        break;
      case 71:
        if (!prefs.contains(id + "reverse")) return;
        fields = new int[] {4};
        e.putBoolean(id + "reverse", !prefs.getBoolean(id + "reverse", false));
        break;
      case 65:
        int minutes = a + 256 * x;
        if (minutes > 1440) return;
        if (minutes == 0) e.remove(id + "deadline");
        else e.putLong(id + "deadline", System.currentTimeMillis() + 60000L * minutes);
        break;
      case 33:
      case 4:
      case 5:
      case 6:
      case 7:
        if (cmd == 33 && a == 64) {
          fields = new int[] {2};
          e.putInt(id + "Warmth", x == y ? 50 : x > y ? 0 : 100);
        } else if (cmd == 33 && a == 0) {
          if (x + y == 0) return;
          fields = new int[] {1, 2};
        } else {
          if (cmd == 33 && a != 20 && a != 40 && a != 24 && a != 36) return;
          boolean brightness = cmd == 4 || cmd == 5 || cmd == 33 && (a == 20 || a == 40);
          boolean increase = cmd == 4 || cmd == 6 || cmd == 33 && (a == 20 || a == 24);
          fields = new int[] {brightness ? 1 : 2};
          String key = id + (brightness ? "Brightness" : "Warmth");
          int value = prefs.getInt(key, brightness ? 85 : 50) + (increase ? 10 : -10);
          e.putInt(key, Math.max(brightness ? 1 : 0, Math.min(100, value)));
        }
        break;
      default:
        return;
    }
    if (heard
        || cmd == 35
        || cmd == 111
        || cmd == 51
        || cmd == 33 && a != 0
        || cmd >= 4 && cmd <= 7) e.remove(id + "scene");
    for (int field : fields) {
      if (field <= 2 && heard) LightFade.cancel(id);
      if (field == 1 && (heard || cmd == 35)) e.remove(id + "Brightness8");
      if (field == 2 && (heard || cmd == 35 || a == 64)) e.remove(id + "Warmth8");
      if (field <= 2) e.putBoolean(id + "nightActive", cmd == 35);
      if (field == 3) e.putBoolean(id + "normalActive", cmd == 51 && a == 0);
    }
    if (heard && cmd == 33 && a == 0 && x + y > 0)
      new Tone(Math.min(255, x + y), Math.round(255f * y / (x + y)))
          .save(e, id + "Brightness", id + "Warmth");
    PhoneSync.stamp(e, id, now, fields);
    e.putString(id + "origin", heard ? "Remote" : "This phone")
        .putLong(id + "changed", now)
        .putBoolean(id + "heard", heard)
        .apply();
    PhoneSync.freeze(prefs, id, fields);
    publish(heard);
    refresh();
  }

  static void publish(boolean remote) {
    SyncService s = SyncService.active;
    if (s != null && s.phones != null) {
      if (remote) s.handler.postDelayed(() -> s.phones.dirty = true, 1200);
      else s.phones.dirty = true;
    }
  }

  // Hardware timers do not acknowledge what actually turned off.
  boolean expire(long now) {
    boolean any = false;
    for (String id : names.getAll().keySet()) {
      if (id.startsWith("@")) continue;
      long end = prefs.getLong(id + "deadline", 0);
      if (end <= 0 || end > now) continue;
      SharedPreferences.Editor e = prefs.edit().remove(id + "deadline");
      boolean light = prefs.getLong(id + "stamp0", 0) < end,
          fan = prefs.getLong(id + "stamp3", 0) < end;
      if (light) {
        e.remove(id + "nightActive").remove(id + "estimate");
        PhoneSync.stamp(e, id, end, 0);
      }
      if (fan) {
        e.remove(id + "normalActive").remove(id + "mode").remove(id + "speed").remove(id + "ramp");
        PhoneSync.stamp(e, id, end, 3);
      }
      if (light || fan) e.remove(id + "scene");
      if (prefs.getLong(id + "changed", 0) < end)
        e.putLong(id + "changed", end).putString(id + "origin", "Timer elapsed");
      e.apply();
      if (light) PhoneSync.freeze(prefs, id, 0);
      if (fan) PhoneSync.freeze(prefs, id, 3);
      any = true;
    }
    if (any) {
      publish(false);
      refresh();
    }
    return any;
  }
}
