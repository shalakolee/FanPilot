package com.fanpilot.control;

import java.util.*;
import org.json.*;

// Files can only compose controls already implemented by the host.
final class Plugin {
  static final String FAN = "fanpilot";

  static final List<String> ROOM = Arrays.asList("night", "relax", "focus", "fanOff", "allOff");
  static final String[] LABELS = {"Night light", "Relax", "Focus", "Fan off", "Fan + light off"};
  final String id, name, driver;
  final List<String> controls;

  Plugin(String id, String name, String driver, List<String> controls) {
    this.id = id;
    this.name = name;
    this.driver = driver;
    this.controls = new ArrayList<>(controls);
    if (!id.matches("[a-z][a-z0-9.-]{2,47}")
        || !name.equals(name.trim())
        || name.isEmpty()
        || name.length() > 40
        || name.matches("(?s).*\\p{C}.*")
        || !FAN.equals(driver)
        || controls.isEmpty()
        || !options().containsAll(controls)
        || new HashSet<>(controls).size() != controls.size()) throw new IllegalArgumentException();
  }

  static Plugin template() {
    return new Plugin("fan.shortcuts", "Room shortcuts", FAN, ROOM);
  }

  List<String> options() {
    return ROOM;
  }

  String label(String c) {
    return LABELS[ROOM.indexOf(c)];
  }

  String encode() {
    try {
      return new JSONObject()
          .put("schema", 1)
          .put("id", id)
          .put("name", name)
          .put("driver", driver)
          .put("controls", new JSONArray(controls))
          .toString(2);
    } catch (JSONException e) {
      throw new IllegalStateException(e);
    }
  }

  static Plugin parse(String text) throws JSONException {
    if (text == null || text.length() > 4096) throw new IllegalArgumentException();
    if (text.chars().filter(c -> c == 123 || c == 91).count() > 8)
      throw new IllegalArgumentException();
    JSONTokener reader = new JSONTokener(text);
    JSONObject obj = (JSONObject) reader.nextValue();
    if (reader.nextClean() != 0
        || obj.length() != 5
        || !Integer.valueOf(1).equals(obj.get("schema"))) throw new IllegalArgumentException();
    JSONArray list = obj.getJSONArray("controls");
    List<String> controls = new ArrayList<>();
    for (int i = 0; i < list.length(); i++) controls.add((String) list.get(i));
    return new Plugin(
        (String) obj.get("id"), (String) obj.get("name"), (String) obj.get("driver"), controls);
  }
}
