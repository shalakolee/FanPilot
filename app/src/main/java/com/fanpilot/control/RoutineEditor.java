package com.fanpilot.control;

import static com.fanpilot.control.Routine.*;

import android.app.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class RoutineEditor {
  static final String[] DAYS = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};

  static String days(int mask) {
    if (mask == 127) return "Every day";
    if (mask == 31) return "Weekdays";
    if (mask == 96) return "Weekends";
    List<String> names = new ArrayList<>();
    for (int i = 0; i < 7; i++) if ((mask & (1 << i)) != 0) names.add(DAYS[i]);
    return names.isEmpty() ? "Select days" : String.join(", ", names);
  }

  static String time(MainActivity a, int minute) {
    if (minute < 0) return Routines.time(minute);
    Calendar c = Calendar.getInstance();
    c.set(Calendar.HOUR_OF_DAY, minute / 60);
    c.set(Calendar.MINUTE, minute % 60);
    return android.text.format.DateFormat.getTimeFormat(a).format(c.getTime());
  }

  static void open(MainActivity a, Routine r) {
    a.draft = r;
    a.picking = -1;
    a.render();
    a.scroll.scrollTo(0, 0);
  }

  static void create(MainActivity a, String k, boolean advanced) {
    Routine r = new Routine();
    r.advanced = advanced;
    r.steps.add(new Step(k));
    open(a, r);
  }

  static void show(MainActivity a, String k) {
    LinearLayout card = a.panel();
    a.section(card, "Daily routines");
    a.hint(
        card,
        "Basic controls one room or group. Advanced lets you set different actions for several"
            + " rooms.");
    LinearLayout row = a.box(card, true);
    a.action(row, "Basic", a.GOLD, () -> create(a, k, false));
    a.action(row, "Advanced", a.CHIP, () -> create(a, k, true));
    if (SyncService.active == null) a.small(card, "Enable background sync", a::sync);
    else a.hint(card, "Sync on · Keep this phone in Bluetooth range.");
    for (Routine r : all(a.prefs)) {
      LinearLayout saved = a.panel();
      a.section(saved, r.name);
      a.label(
          saved,
          time(a, r.minute)
              + " · "
              + days(r.days)
              + (r.fadeSeconds > 0 ? " · " + r.fadeSeconds + " s fade" : "")
              + (r.enabled ? "" : " · Paused"),
          16,
          r.enabled ? a.GOLD : a.MUTED);
      for (Step s : r.steps) a.hint(saved, a.title(s.target) + " · " + s.summary());
      LinearLayout buttons = a.box(saved, true);
      a.action(buttons, "Edit", a.CHIP, () -> open(a, r));
      a.action(
          buttons,
          r.enabled ? "Pause" : "Resume",
          a.CHIP,
          () -> {
            r.enabled = !r.enabled;
            r.save(a.prefs, System.currentTimeMillis());
            a.render();
            if (r.enabled && SyncService.active == null) a.sync();
          });
      a.action(
          buttons,
          "Run now",
          a.CHIP,
          () -> {
            if (r.run(SyncService.active == null ? a.radio : SyncService.active.radio))
              a.note("Sending " + r.name);
          });
    }
    Routines.legacy(a, k);
  }

  static void edit(MainActivity a) {
    Routine r = a.draft;
    a.pageTitle(r.advanced ? "Advanced routine" : "Basic routine", null);
    LinearLayout other = a.columns();
    LinearLayout schedule = a.panel();
    EditText name = new EditText(a);
    name.setHint("Routine name");
    name.setContentDescription("Routine name");
    name.setSingleLine();
    name.setFilters(new InputFilter[] {new InputFilter.LengthFilter(60)});
    name.setText(r.name);
    name.setTextColor(a.INK);
    name.setHintTextColor(a.MUTED);
    name.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int i, int n, int m) {}

          public void onTextChanged(CharSequence s, int i, int n, int m) {
            r.name = s.toString();
          }

          public void afterTextChanged(Editable e) {}
        });
    schedule.addView(name, -1, a.dp(52));
    a.section(schedule, "Start time");
    a.action(
        schedule,
        r.minute < 0 ? "Choose a time" : time(a, r.minute),
        r.minute < 0 ? a.CHIP : a.MINT,
        () -> {
          int t = r.minute < 0 ? 1200 : r.minute;
          new TimePickerDialog(
                  a,
                  (picker, h, m) -> {
                    r.minute = h * 60 + m;
                    a.render();
                  },
                  t / 60,
                  t % 60,
                  android.text.format.DateFormat.is24HourFormat(a))
              .show();
        });
    LinearLayout solar = a.box(schedule, true);
    for (int i = 1; i <= 2; i++) {
      int event = -i;
      a.action(
          solar,
          Routines.time(event),
          r.minute == event ? a.MINT : a.CHIP,
          () -> solar(a, r, event));
    }
    a.section(schedule, "Repeat · " + days(r.days));
    LinearLayout presets = a.box(schedule, true);
    for (int mask : new int[] {127, 31, 96})
      a.action(
          presets,
          days(mask),
          r.days == mask ? a.MINT : a.CHIP,
          () -> {
            r.days = mask;
            a.render();
          });
    LinearLayout week = a.box(schedule, true);
    for (int i = 0; i < 7; i++) {
      int bit = 1 << i;
      TextView day =
          a.action(
              week,
              DAYS[i].substring(0, 1),
              (r.days & bit) != 0 ? a.MINT : a.CHIP,
              () -> {
                r.days ^= bit;
                a.render();
              });
      day.setMinWidth(0);
      day.setContentDescription(DAYS[i]);
      day.setSelected((r.days & bit) != 0);
    }
    a.section(schedule, "Light fade");
    LinearLayout fades = a.box(schedule, true);
    for (int seconds : new int[] {0, 2, 10, 30}) {
      a.action(
              fades,
              seconds == 0 ? "Instant" : seconds + " s",
              r.fadeSeconds == seconds ? a.MINT : a.CHIP,
              () -> {
                r.fadeSeconds = seconds;
                a.render();
              })
          .setSelected(r.fadeSeconds == seconds);
    }
    a.hint(
        schedule,
        "Keep leaves that setting unchanged. Use this phone’s local time and keep background sync"
            + " on.");
    LinearLayout buttons = a.wide ? a.panelParent : other;
    a.panelParent = other;
    for (int i = 0; i < r.steps.size(); i++) step(a, r, i);
    if (r.advanced) {
      if (a.picking == r.steps.size()) picker(a, r, a.panel(), a.picking);
      else if (r.steps.size() < a.rooms().size())
        a.action(
            buttons,
            "+ Add room or group",
            a.CHIP,
            () -> {
              a.picking = r.steps.size();
              a.render();
              a.scroll.post(() -> a.scroll.fullScroll(View.FOCUS_DOWN));
            });
      if (r.steps.size() > 1 && r.steps.stream().anyMatch(s -> a.group(s.target)))
        a.hint(
            buttons,
            "Individual room settings take priority over groups. Later groups override earlier"
                + " groups.");
    } else
      a.small(
          buttons,
          "Switch to advanced",
          () -> {
            r.advanced = true;
            a.render();
          });
    LinearLayout controls = a.box(buttons, true);
    a.action(controls, "Cancel", a.CHIP, () -> a.go(MainActivity.SCENES));
    a.action(controls, "Save routine", a.GOLD, () -> save(a, r));
    if (a.prefs.contains(r.key()))
      a.small(
          buttons,
          "Delete routine",
          () ->
              a.confirm(
                  "Delete routine?",
                  r.name,
                  "Delete",
                  () -> {
                    r.delete(a.prefs);
                    a.go(MainActivity.SCENES);
                  }));
    a.status = a.hint(other, "");
  }

  static void solar(MainActivity a, Routine r, int event) {
    EditText field = new EditText(a);
    field.setHint("Latitude, longitude");
    if (a.prefs.contains("latitude"))
      field.setText(a.prefs.getFloat("latitude", 0) + ", " + a.prefs.getFloat("longitude", 0));
    new AlertDialog.Builder(a)
        .setTitle("Home coordinates")
        .setMessage(
            "Shared by solar routines on this phone. Use negative values for south or west.")
        .setView(field)
        .setPositiveButton(
            "Set location",
            (dialog, w) -> {
              try {
                String[] parts = field.getText().toString().split(",");
                float lat = Float.parseFloat(parts[0]), lon = Float.parseFloat(parts[1]);
                if (parts.length != 2 || !(Math.abs(lat) <= 90 && Math.abs(lon) <= 180))
                  throw new IllegalArgumentException();
                a.prefs.edit().putFloat("latitude", lat).putFloat("longitude", lon).apply();
                r.minute = event;
                a.render();
              } catch (RuntimeException e) {
                a.note("Enter latitude and longitude separated by a comma.");
              }
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  static void picker(MainActivity a, Routine r, LinearLayout card, int index) {
    a.section(card, "Choose room or group");
    for (String key : a.rooms()) {
      if (r.steps.stream().anyMatch(s -> key.equals(s.target))) continue;
      a.action(
          card,
          a.title(key) + (a.group(key) ? " · Group" : ""),
          a.CHIP,
          () -> {
            if (index == r.steps.size()) r.steps.add(new Step(key));
            else {
              Step s = r.steps.get(index);
              s.target = key;
              if (s.fan > a.maxSpeed(key)) s.fan = KEEP;
            }
            a.picking = -1;
            a.render();
          });
    }
    a.small(
        card,
        "Cancel selection",
        () -> {
          a.picking = -1;
          a.render();
        });
  }

  static void step(MainActivity a, Routine r, int index) {
    Step s = r.steps.get(index);
    LinearLayout card = a.panel();
    if (a.picking == index) {
      picker(a, r, card, index);
      return;
    }
    LinearLayout heading = a.box(card, true);
    a.section(heading, a.title(s.target)).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    if (r.steps.size() < a.rooms().size() || !a.rooms().contains(s.target))
      a.small(
          heading,
          "Change",
          () -> {
            a.picking = index;
            a.render();
          });
    a.hint(card, "Light");
    LinearLayout light = a.box(card, true);
    for (int i = 0; i < LIGHT.length; i++) {
      int v = i;
      a.action(
              light,
              LIGHT[v],
              s.light == v ? a.MINT : a.CHIP,
              () -> {
                s.light = v;
                a.render();
              })
          .setSelected(s.light == v);
    }
    a.hint(card, "Fan speed");
    LinearLayout speeds = a.box(card, true);
    for (int i = 0; i <= a.maxSpeed(s.target); i++) {
      int v = i;
      TextView btn =
          a.action(
              speeds,
              v == 0 ? "Off" : String.valueOf(v),
              s.fan == v ? a.MINT : a.CHIP,
              () -> {
                s.fan = v;
                a.render();
              });
      btn.setMinWidth(0);
      btn.setPadding(0, 0, 0, 0);
      btn.setSelected(s.fan == v);
    }
    LinearLayout modes = a.box(card, true);
    for (int v : new int[] {KEEP, SLEEP, BREEZE})
      a.action(
              modes,
              v == KEEP ? "Keep" : v == SLEEP ? "Sleep" : "Breeze",
              s.fan == v ? a.MINT : a.CHIP,
              () -> {
                s.fan = v;
                a.render();
              })
          .setSelected(s.fan == v);
    if (r.steps.size() > 1)
      a.small(
          card,
          "Remove from routine",
          () -> {
            r.steps.remove(index);
            a.picking = -1;
            a.render();
          });
  }

  static void save(MainActivity a, Routine r) {
    if (a.picking >= 0) {
      a.note("Finish selecting a room first.");
      return;
    }
    if (r.days == 0) {
      a.note("Choose at least one day.");
      return;
    }
    for (Step s : r.steps) {
      if (a.targets(s.target).isEmpty()
          || (!MainActivity.ALL.equals(s.target) && !a.names.contains(s.target))) {
        a.note("Choose an available room or group.");
        return;
      }
      if (s.light == 0 && s.fan == KEEP) {
        a.note("Choose a light or fan action for " + a.title(s.target));
        return;
      }
    }
    r.name = r.name.trim();
    if (r.name.isEmpty()) r.name = a.title(r.steps.get(0).target) + " · " + time(a, r.minute);
    r.save(a.prefs, System.currentTimeMillis());
    a.go(MainActivity.SCENES);
    a.note(r.enabled ? "Routine saved" : "Saved · still paused");
    if (r.enabled && SyncService.active == null) a.sync();
  }
}
