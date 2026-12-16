package com.fanpilot.control;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

// One local trigger, with independently optional light and fan settings per target.
final class Routine {
  static final String INDEX = "!routineIds";
  static final String[] LIGHT = {"Keep", "On", "Off", "Night"};
  static final int[] COMMAND = {0, 16, 17, 35};
  static final int KEEP = -1, SLEEP = -2, BREEZE = -3;
  String id = UUID.randomUUID().toString(), name = "";
  int minute = 1200, days = 127, fadeSeconds;
  boolean enabled = true, advanced;
  final List<Step> steps = new ArrayList<>();

  static final class Step {
    String target;
    int light, fan = KEEP;

    Step(String key) {
      target = key;
    }

    String summary() {
      String fanText =
          fan == KEEP
              ? ""
              : fan == SLEEP
                  ? "Sleep"
                  : fan == BREEZE ? "Breeze" : fan == 0 ? "Fan off" : "Fan " + fan;
      String lightText =
          light == 0
              ? ""
              : light == 3 ? "Night light" : "Light " + LIGHT[light].toLowerCase(Locale.ROOT);
      return lightText + (light != 0 && fan != KEEP ? " · " : "") + fanText;
    }
  }

  String key() {
    return "!routine:" + id;
  }

  String encode() {
    JSONArray actions = new JSONArray();
    for (Step s : steps) actions.put(new JSONArray().put(s.target).put(s.light).put(s.fan));
    return new JSONArray()
        .put(id)
        .put(name)
        .put(minute)
        .put(days)
        .put(enabled)
        .put(advanced)
        .put(actions)
        .put(fadeSeconds)
        .toString();
  }

  static Routine decode(String data) {
    if (data == null) return null;
    try {
      JSONArray json = new JSONArray(data);
      Routine r = new Routine();
      r.id = json.getString(0);
      r.name = json.getString(1);
      r.minute = json.getInt(2);
      r.days = json.getInt(3);
      r.enabled = json.getBoolean(4);
      r.advanced = json.getBoolean(5);
      r.fadeSeconds = Math.max(0, Math.min(60, json.optInt(7, 0)));
      if (r.minute < -2 || r.minute >= 1440 || r.days < 0 || r.days > 127) return null;
      JSONArray actions = json.getJSONArray(6);
      for (int i = 0; i < actions.length(); i++) {
        JSONArray item = actions.getJSONArray(i);
        Step s = new Step(item.getString(0));
        s.light = item.getInt(1);
        s.fan = item.getInt(2);
        if (s.light < 0 || s.light >= LIGHT.length || s.fan < BREEZE || s.fan > 6) return null;
        r.steps.add(s);
      }
      return r;
    } catch (JSONException invalid) {
      return null;
    }
  }

  static List<Routine> all(SharedPreferences p) {
    List<Routine> list = new ArrayList<>();
    for (String id : p.getStringSet(INDEX, Collections.emptySet())) {
      Routine r = decode(p.getString("!routine:" + id, null));
      if (r != null && id.equals(r.id)) list.add(r);
    }
    list.sort(
        Comparator.comparingInt((Routine r) -> r.minute)
            .thenComparing(r -> r.name)
            .thenComparing(r -> r.id));
    return list;
  }

  void save(SharedPreferences p, long now) {
    Set<String> ids = new HashSet<>(p.getStringSet(INDEX, Collections.emptySet()));
    ids.add(id);
    Routine old = decode(p.getString(key(), null));
    SharedPreferences.Editor edit =
        p.edit().putStringSet(INDEX, ids).putString(key(), encode()).putLong(key() + ".since", now);
    if (old != null && old.minute != minute) edit.remove(key() + ".ran");
    edit.apply();
  }

  void delete(SharedPreferences p) {
    Set<String> ids = new HashSet<>(p.getStringSet(INDEX, Collections.emptySet()));
    ids.remove(id);
    p.edit()
        .putStringSet(INDEX, ids)
        .remove(key())
        .remove(key() + ".ran")
        .remove(key() + ".since")
        .apply();
  }

  static void prune(HomeState state) {
    for (Routine r : all(state.prefs)) {
      if (state.names.getAll().isEmpty()) {
        r.delete(state.prefs);
        continue;
      }
      if (!r.steps.removeIf(
          s -> !MainActivity.ALL.equals(s.target) && !state.names.contains(s.target))) continue;
      if (r.steps.isEmpty()) r.delete(state.prefs);
      else state.prefs.edit().putString(r.key(), r.encode()).apply();
    }
  }

  // Resolve current membership at execution. Apply broad defaults first, then
  // named groups in list order and finally room overrides, one channel at a time.
  Map<String, Step> resolve(HomeState state) {
    Map<String, Step> result = new LinkedHashMap<>();
    List<String> devices = new ArrayList<>(state.names.getAll().keySet());
    devices.removeIf(k -> k.startsWith("@"));
    Collections.sort(devices);
    for (int priority = 0; priority < 3; priority++)
      for (Step s : steps) {
        boolean group = s.target.startsWith("@"), all = MainActivity.ALL.equals(s.target);
        if ((all ? 0 : group ? 1 : 2) != priority || (!all && !state.names.contains(s.target)))
          continue;
        Set<String> members =
            state.prefs.getStringSet(s.target + "members", Collections.emptySet());
        for (String k : devices) {
          if (!all && !(group ? members.contains(k) : k.equals(s.target))) continue;
          Step out = result.computeIfAbsent(k, Step::new);
          if (s.light != 0) out.light = s.light;
          if (s.fan != KEEP) {
            boolean three = state.prefs.getInt(k + "max", 6) == 3;
            out.fan = three && s.fan > 0 ? (group ? (s.fan + 1) / 2 : Math.min(s.fan, 3)) : s.fan;
          }
        }
      }
    return result;
  }

  boolean run(Radio radio) {
    Map<String, Step> commands = resolve(radio.state);
    if (commands.isEmpty() || !radio.ready(false)) return false;
    // Avoid starting only part of a multi-room routine when the queue is busy.
    int frames = 0;
    for (Step s : commands.values())
      frames +=
          Protocol.formats(s.target).size() * ((s.light == 0 ? 0 : 1) + (s.fan == KEEP ? 0 : 1));
    if (!radio.hasCapacity(frames)) {
      radio.notice("Waiting for pending Bluetooth commands");
      return false;
    }
    for (Step s : commands.values()) {
      String k = s.target;
      if (s.light != 0) LightFade.routine(radio, k, COMMAND[s.light], fadeSeconds);
      if (s.fan != KEEP) {
        radio.state.prefs.edit().remove(k + "ramp").apply();
        if (s.fan < 0) radio.send(k, 51, s.fan == SLEEP ? 1 : 2, 0, 0);
        else radio.send(k, 49, radio.state.prefs.getInt(k + "max", 6) == 3 ? 0 : 32, s.fan, 0);
      }
    }
    return true;
  }

  static void tick(Radio radio, Calendar now) {
    SharedPreferences p = radio.state.prefs;
    for (Routine r : all(p)) {
      if (!r.enabled) continue;
      // A delayed tick just after midnight may still belong to yesterday.
      Calendar due = (Calendar) now.clone();
      for (int offset = 0; offset < 2; offset++) {
        if (offset == 1) due.add(Calendar.DAY_OF_YEAR, -1);
        int bit = 1 << ((due.get(Calendar.DAY_OF_WEEK) + 5) % 7);
        if ((r.days & bit) == 0) continue;
        int t = r.minute;
        if (t < 0)
          t = Routines.solar(due, p.getFloat("latitude", 0), p.getFloat("longitude", 0), t == -2);
        if (t < 0) continue;
        String date = due.get(Calendar.YEAR) + "-" + due.get(Calendar.DAY_OF_YEAR);
        String marker = r.key() + ".ran";
        if (date.equals(p.getString(marker, ""))) continue;
        Calendar at = (Calendar) due.clone();
        at.set(Calendar.HOUR_OF_DAY, t / 60);
        at.set(Calendar.MINUTE, t % 60);
        at.set(Calendar.SECOND, 0);
        at.set(Calendar.MILLISECOND, 0);
        long time = at.getTimeInMillis(), late = now.getTimeInMillis() - time;
        if (late < 0 || late >= 600000 || time + 59999 < p.getLong(r.key() + ".since", 0)) continue;
        if (r.run(radio)) p.edit().putString(marker, date).apply();
        break;
      }
    }
  }
}
