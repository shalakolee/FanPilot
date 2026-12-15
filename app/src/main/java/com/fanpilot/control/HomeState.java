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
      Long last = repeats.put(repeat, now);
      if (last != null && now - last < (toggle ? 650 : 240)) continue;
      if (toggle) cmd = 9;
      if (old && cmd != 33) {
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
    switch (cmd) {
      case 9:
        if (prefs.contains(p)) e.putBoolean(p, !prefs.getBoolean(p, false));
        break;
      case 16:
      case 17:
        e.putBoolean(p, cmd == 16);
        break;
      case 111:
        e.putBoolean(p, false)
            .putInt(speed, 0)
            .remove(mode)
            .remove(id + "deadline")
            .remove(id + "ramp")
            .remove(id + "phoneTimer");
        break;
      case 35:
        e.putBoolean(p, true).putInt(id + "Brightness", 10).putInt(id + "Warmth", 50);
        break;
      case 49:
        if (x == 0) e.remove(id + "ramp");
        if (x <= prefs.getInt(id + "max", 6)) e.putInt(speed, x).remove(mode);
        break;
      case 51:
        e.remove(id + "ramp");
        if (a == 0) e.remove(mode);
        else if (a <= 2) e.putString(mode, a == 1 ? "Sleep" : "Breeze").remove(speed);
        break;
      case 21:
        e.putBoolean(id + "reverse", a != 0);
        break;
      case 71:
        if (prefs.contains(id + "reverse"))
          e.putBoolean(id + "reverse", !prefs.getBoolean(id + "reverse", false));
        break;
      case 65:
        int minutes = a + 256 * x;
        if (minutes == 0) e.remove(id + "deadline");
        else e.putLong(id + "deadline", System.currentTimeMillis() + 60000L * minutes);
        break;
      case 33:
      case 4:
      case 5:
      case 6:
      case 7:
        if (cmd == 33 && a == 64) {
          e.putInt(id + "Warmth", x == y ? 50 : x > y ? 0 : 100);
        } else if (cmd == 33 && a == 0) {
          if (!heard) return;
          if (x + y > 0)
            e.putInt(id + "Brightness", Math.min(100, Math.round((x + y) / 2.55f)))
                .putInt(id + "Warmth", Math.round(100f * y / (x + y)));
        } else {
          if (cmd == 33 && a != 20 && a != 40 && a != 24 && a != 36) return;
          boolean brightness = cmd == 4 || cmd == 5 || cmd == 33 && (a == 20 || a == 40);
          boolean increase = cmd == 4 || cmd == 6 || cmd == 33 && (a == 20 || a == 24);
          String key = id + (brightness ? "Brightness" : "Warmth");
          int value = prefs.getInt(key, brightness ? 85 : 50) + (increase ? 10 : -10);
          e.putInt(key, Math.max(brightness ? 1 : 0, Math.min(100, value)));
        }
        break;
      default:
        return;
    }
    if (heard || cmd == 35 || cmd == 111 || cmd == 51 || cmd == 33 || cmd >= 4 && cmd <= 7)
      e.remove(id + "scene");
    e.putLong(id + "changed", System.currentTimeMillis()).putBoolean(id + "heard", heard).apply();
    refresh();
  }
}
