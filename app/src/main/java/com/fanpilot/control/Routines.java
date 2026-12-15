package com.fanpilot.control;

import android.app.*;
import android.content.*;
import android.widget.*;
import java.util.*;

final class Routines {
  // Approximate solar noon and sunrise/sunset using NOAA's fractional-year equations.
  static int solar(Calendar day, double lat, double lon, boolean sunset) {
    double g = 2 * Math.PI * (day.get(Calendar.DAY_OF_YEAR) - 1) / 365;
    double eq =
        229.18
            * (.000075
                + .001868 * Math.cos(g)
                - .032077 * Math.sin(g)
                - .014615 * Math.cos(2 * g)
                - .040849 * Math.sin(2 * g));
    double dec =
        .006918
            - .399912 * Math.cos(g)
            + .070257 * Math.sin(g)
            - .006758 * Math.cos(2 * g)
            + .000907 * Math.sin(2 * g)
            - .002697 * Math.cos(3 * g)
            + .00148 * Math.sin(3 * g);
    double l = Math.toRadians(lat),
        ha =
            Math.acos(
                Math.cos(Math.toRadians(90.833)) / (Math.cos(l) * Math.cos(dec))
                    - Math.tan(l) * Math.tan(dec));
    if (Double.isNaN(ha)) return -1;
    int offset = day.getTimeZone().getOffset(day.getTimeInMillis()) / 60000;
    return Math.floorMod(
        (int) Math.round(720 - 4 * lon - eq + offset + (sunset ? 4 : -4) * Math.toDegrees(ha)),
        1440);
  }

  static final String[] ACTIONS = {
    "Light on", "Light off", "Night light", "All off", "Sleep breeze"
  };

  static void tick(Radio r, long now) {
    SharedPreferences p = r.state.prefs;
    Calendar day = Calendar.getInstance();
    day.setTimeInMillis(now);
    int minute = day.get(Calendar.HOUR_OF_DAY) * 60 + day.get(Calendar.MINUTE);
    String stamp = day.get(Calendar.YEAR) + "-" + day.get(Calendar.DAY_OF_YEAR);
    for (String id : r.state.names.getAll().keySet()) {
      if (id.startsWith("@")) continue;
      long end = p.getLong(id + "phoneTimer", 0);
      if (end > 0 && now >= end) {
        p.edit().remove(id + "phoneTimer").apply();
        if (now - end < 900000) {
          p.edit().remove(id + "ramp").apply();
          r.send(id, 111, 0, 0, 0);
          continue;
        } else r.notice("A timer expired while sync was unavailable.");
      }
      long next = p.getLong(id + "ramp", 0);
      if (next > 0 && now >= next) {
        int speed = p.getInt(id + "speed", 0);
        if (speed <= 1 || now - next > 900000) p.edit().remove(id + "ramp").apply();
        else {
          p.edit().putLong(id + "ramp", speed > 2 ? now + 900000 : 0).apply();
          r.send(id, 49, p.getInt(id + "max", 6) == 6 ? 32 : 0, speed - 1, 0);
        }
      }
      for (String rule : p.getStringSet(id + "rules", Collections.emptySet())) {
        String[] fields = rule.split("/");
        int t = Integer.parseInt(fields[0]), a = Integer.parseInt(fields[1]);
        if (t < 0) t = solar(day, p.getFloat("latitude", 0), p.getFloat("longitude", 0), t == -2);
        String key = id + "ran" + rule;
        if (t < 0 || minute < t || minute - t >= 10 || stamp.equals(p.getString(key, ""))) continue;
        p.edit().putString(key, stamp).apply();
        r.send(id, new int[] {16, 17, 35, 111, 51}[a], a == 4 ? 1 : 0, 0, 0);
      }
    }
  }

  static String time(int t) {
    return t == -1
        ? "Sunrise"
        : t == -2 ? "Sunset" : String.format(Locale.ROOT, "%02d:%02d", t / 60, t % 60);
  }

  static void show(MainActivity a, String k) {
    List<String> items = new ArrayList<>(Arrays.asList("Daily time", "Sunrise", "Sunset"));
    List<String> rules = new ArrayList<>(a.prefs.getStringSet(k + "rules", Collections.emptySet()));
    for (String rule : rules) {
      String[] f = rule.split("/");
      items.add(time(Integer.parseInt(f[0])) + " · " + ACTIONS[Integer.parseInt(f[1])]);
    }
    LinearLayout card = a.panel();
    a.section(card, "Daily routines");
    if (a.ruleTime != -3) {
      a.hint(card, time(a.ruleTime) + " every day");
      for (int n = 0; n < ACTIONS.length; n++) {
        int which = n;
        a.action(
            card,
            ACTIONS[n],
            MainActivity.CHIP,
            () -> change(a, k, a.ruleTime + "/" + which, true));
      }
      a.small(
          card,
          "Cancel",
          () -> {
            a.ruleTime = -3;
            a.render();
          });
      return;
    }
    a.hint(card, "Keep background sync on and your phone nearby.");
    a.action(card, "Choose a time", MainActivity.CHIP, () -> schedule(a, k, 0));
    LinearLayout row = a.box(card, true);
    a.action(row, "Sunrise", MainActivity.CHIP, () -> schedule(a, k, 1));
    a.action(row, "Sunset", MainActivity.CHIP, () -> schedule(a, k, 2));
    for (int i = 0; i < rules.size(); i++) {
      String rule = rules.get(i), label = items.get(i + 3);
      a.small(
          card,
          label + "   ×",
          () -> a.confirm("Delete routine?", label, "Delete", () -> change(a, k, rule, false)));
    }
  }

  static void schedule(MainActivity a, String k, int i) {
    if (i == 0) new TimePickerDialog(a, (v, h, m) -> choose(a, k, h * 60 + m), 22, 0, true).show();
    else if (i < 3) {
      EditText input = new EditText(a);
      input.setHint("Latitude, longitude");
      if (a.prefs.contains("latitude"))
        input.setText(a.prefs.getFloat("latitude", 0) + ", " + a.prefs.getFloat("longitude", 0));
      new AlertDialog.Builder(a)
          .setTitle("Home coordinates")
          .setMessage(
              "Shared by all solar routines. Stored on this phone. Use negative values"
                  + " for south or west.")
          .setView(input)
          .setPositiveButton(
              "Next",
              (dialog, w) -> {
                try {
                  String[] f = input.getText().toString().split(",");
                  float lat = Float.parseFloat(f[0]), lon = Float.parseFloat(f[1]);
                  if (!(Math.abs(lat) <= 90 && Math.abs(lon) <= 180))
                    throw new IllegalArgumentException();
                  a.prefs.edit().putFloat("latitude", lat).putFloat("longitude", lon).apply();
                  choose(a, k, -i);
                } catch (Exception e) {
                  a.ruleTime = -3;
                  a.render();
                  a.note("Enter latitude and longitude separated by a comma.");
                }
              })
          .setNegativeButton("Cancel", null)
          .show();
    }
  }

  static void choose(MainActivity a, String k, int time) {
    a.ruleTime = time;
    a.render();
    a.scroll.post(() -> a.scroll.fullScroll(android.view.View.FOCUS_DOWN));
  }

  static void change(MainActivity a, String k, String rule, boolean add) {
    Set<String> rules = new HashSet<>(a.prefs.getStringSet(k + "rules", Collections.emptySet()));
    if (add) rules.add(rule);
    else rules.remove(rule);

    a.prefs.edit().putStringSet(k + "rules", rules).apply();
    a.ruleTime = -3;
    a.render();
    a.note(
        add
            ? "Saved · keep background sync running. Android may delay routines."
            : "Routine deleted");
    if (add && SyncService.active == null) a.sync();
  }
}
