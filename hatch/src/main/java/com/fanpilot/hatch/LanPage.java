package com.fanpilot.hatch;

import static com.fanpilot.hatch.HatchLan.json;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class LanPage {
  final HatchActivity a;
  final Handler ui = new Handler(Looper.getMainLooper());
  final ExecutorService io = Executors.newSingleThreadExecutor();
  final SharedPreferences prefs;
  boolean active, running, editing, touch;
  volatile int generation;
  String address, password = "", error = "", folder = "";
  int offset;
  HatchLan api;
  JSONObject state, items, files;
  final ArrayDeque<JSONObject> pending = new ArrayDeque<>();
  boolean posting;

  String report() {
    return a.rest.log.report()
        + "\nNow · Community Wi-Fi · "
        + (state == null ? "Disconnected" : "Connected");
  }

  TextView status;
  final Runnable poll = () -> load(null);

  LanPage(HatchActivity activity) {
    a = activity;
    prefs = a.getSharedPreferences("community", 0);
    active = prefs.getBoolean("active", false);
    address = prefs.getString("address", "");
  }

  void select(boolean wifi) {
    if (active == wifi) return;
    stop();
    active = wifi;
    password = "";
    prefs.edit().putBoolean("active", wifi).apply();
    if (wifi) {
      a.rest.close();
      resume();
    } else if (a.rest.preferred() != null) a.reconnect(a.rest.preferred());
    a.render();
    a.top();
  }

  void stop() {
    generation++;
    ui.removeCallbacksAndMessages(null);
    pending.clear();
    posting = false;
    running = false;
    touch = false;
    api = null;
    state = null;
    items = null;
    files = null;
    folder = "";
    offset = 0;
    error = "";
    status = null;
  }

  void resume() {
    if (active && !address.isEmpty() && !editing) load(null);
  }

  void forget() {
    stop();
    address = password = "";
    prefs.edit().remove("address").apply();
    a.render();
    a.top();
  }

  void say(String s) {
    if (status != null) status.setText(s);
  }

  String signature() {
    if (state == null) return "";
    JSONObject sound = state.optJSONObject("sound");
    return state.optString("label")
        + state.optString("fw")
        + state.optString("light")
        + state.optString("rev")
        + state.optString("fav")
        + sound.optString("state")
        + sound.optString("vol")
        + sound.optString("uri")
        + sound.optString("muted")
        + sound.optString("loop")
        + sound.optString("title");
  }

  void send(JSONObject command) {
    if (!active || state == null || editing) return;
    if (!running) {
      load(command);
      return;
    }
    String op = command.optString("op");
    if ("off".equals(op)) pending.clear();
    if (pending.size() >= 4) {
      Toast.makeText(a, "Wait for the pending changes", Toast.LENGTH_SHORT).show();
      return;
    }
    pending.addLast(command);
    say("Waiting to send…");
  }

  void load(JSONObject command) {
    if (!active || running || address.isEmpty() || editing) return;
    ui.removeCallbacks(poll);
    if (touch && command == null) {
      ui.postDelayed(poll, 400);
      return;
    }
    running = true;
    int epoch = generation;
    String addr = address, pass = password, dir = folder;
    int page = offset;
    HatchLan previous = api;
    JSONObject oldItems = items, oldFiles = files;
    boolean writing = command != null;
    posting = writing;
    if (writing) {
      say("Sending…");
      a.rest.log.add("Wi-Fi request · " + command.optString("op"));
    } else if (state == null) say("Connecting over Wi-Fi…");
    io.execute(
        () -> {
          try {
            if (epoch != generation) return;
            HatchLan client =
                previous != null
                    ? previous
                    : HatchLan.connect(a.getApplicationContext(), addr, pass);
            if (writing) {
              if (previous == null || epoch != generation) return;
              client.call("/api/do", command);
            }
            JSONObject next = client.state();
            JSONObject ring = oldItems, library = oldFiles;
            String warning = "";
            if (ring == null
                || ring.optLong("rev", -1) != next.getLong("rev")
                || (writing && "ring_save".equals(command.optString("op")))) {
              try {
                ring = client.call("/api/items", null);
                ring.getJSONArray("ring");
              } catch (Exception e) {
                ring = null;
                warning = "Favorites unavailable";
              }
            }
            if (!dir.isEmpty() && library == null) {
              try {
                library =
                    client.call("/api/library?dir=" + Uri.encode(dir) + "&offset=" + page, null);
                library.getJSONArray("entries");
              } catch (Exception e) {
                library = null;
                warning = "Sound folder unavailable";
              }
            }
            JSONObject finalItems = ring, finalFiles = library;
            String notice = warning;
            ui.post(
                () -> {
                  if (epoch != generation) return;
                  running = false;
                  posting = false;
                  if (!pending.isEmpty()) {
                    if (writing) a.rest.log.add("Wi-Fi request accepted");
                    load(pending.removeFirst());
                    return;
                  }
                  if (touch && !writing) {
                    ui.postDelayed(poll, 400);
                    return;
                  }
                  boolean redraw =
                      writing
                          || state == null
                          || ringChanged(finalItems, finalFiles)
                          || !error.equals(notice);
                  String before = signature();
                  if (api == null) a.rest.log.add("Wi-Fi connected · state received");
                  api = client;
                  state = next;
                  items = finalItems;
                  files = finalFiles;
                  error = notice;
                  if (!addr.equals(prefs.getString("address", "")))
                    prefs.edit().putString("address", addr).apply();
                  if (writing) a.rest.log.add("Wi-Fi request accepted · state refreshed");
                  if (!editing && (redraw || !before.equals(signature()))) a.render();
                  ui.postDelayed(poll, writing ? 500 : 2000);
                });
          } catch (Exception ex) {
            String msg =
                ex instanceof HatchLan.Failure
                    ? ex.getMessage()
                    : ex instanceof JSONException
                        ? "This address did not return community firmware data."
                        : "Unable to reach the Rest. Check Wi-Fi and its address.";
            ui.post(
                () -> {
                  if (epoch != generation) return;
                  running = false;
                  pending.clear();
                  posting = false;
                  api = null;
                  state = items = files = null;
                  error = msg;
                  a.rest.log.add(
                      writing
                          ? "Wi-Fi change unconfirmed · no retry"
                          : "Wi-Fi connection unavailable");
                  if (writing) error += " Check the device before repeating.";
                  a.render();
                });
          }
        });
  }

  boolean ringChanged(JSONObject r, JSONObject f) {
    return items != r || files != f;
  }

  void browser(String value) {
    String host = HatchLan.host(value);
    if (host == null) {
      say("Use a private IPv4 address or .local name.");
      return;
    }
    try {
      a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("http://" + host + "/")));
    } catch (ActivityNotFoundException e) {
      say("No browser available.");
    }
  }

  EditText field(LinearLayout card, String hint, String value, boolean secret) {
    EditText e = new EditText(a);
    e.setSingleLine(true);
    e.setHint(hint);
    e.setContentDescription(hint);
    e.setTextColor(a.INK);
    e.setHintTextColor(a.MUTED);
    e.setInputType(secret ? 129 : 17);
    e.setSaveEnabled(false);
    e.setText(value);
    if (secret) e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    card.addView(e, -1, a.dp(54));
    return e;
  }

  void page() {
    if (state == null) {
      LinearLayout card = a.panel();
      a.section(card, "Connect a community Rest");
      a.hint(
          card,
          "For a Rest running the community firmware. Use the address shown by its installer. Stock"
              + " Hatch devices use Bluetooth.");
      EditText host = field(card, "192.168.1.42 or hatch-xxxxxx.local", address, false);
      EditText pass = field(card, "Device password, if set", password, true);
      status = a.label(card, running ? "Connecting over Wi-Fi…" : error, 14, a.MUTED);
      a.action(
              card,
              "Connect",
              a.MINT,
              () -> {
                String h = HatchLan.host(host.getText().toString());
                if (h == null) {
                  say("Enter a private IPv4 address or .local name.");
                  return;
                }
                stop();
                address = h;
                password = pass.getText().toString();
                load(null);
                a.render();
              })
          .setEnabled(!running);
      a.small(card, "Open device setup", () -> browser(host.getText().toString()));
      if (!address.isEmpty()) a.small(card, "Forget address", this::forget);
      a.hint(
          card,
          "Use trusted Wi-Fi. The device uses unencrypted HTTP. Only the address is saved. Use a"
              + " unique local password.");
      return;
    }
    JSONObject light = state.optJSONObject("light"), sound = state.optJSONObject("sound");
    LinearLayout head = a.panel();
    String name = state.optString("label");
    a.section(head, name.isEmpty() ? state.optString("name") : name);
    status =
        a.label(
            head,
            error.isEmpty() ? "Live · " + address + " · " + state.optString("fw") : error,
            14,
            a.MUTED);
    LinearLayout row = a.box(head, true);
    action(row, "All off", json("op", "off"));
    a.action(row, "Device page", a.CHIP, () -> browser(address));
    LinearLayout left = a.panelParent, right = a.columns();
    LinearLayout l = a.panel();
    boolean on = light.optBoolean("on");
    a.section(l, on ? "Light on" : "Light off");
    slider(l, "Brightness", on ? light.optInt("b") : 0, true);
    JSONArray c = light.optJSONArray("rgbw");
    int rgb = (c.optInt(0) << 16) | (c.optInt(1) << 8) | c.optInt(2);
    ColorWheel wheel = new ColorWheel(a, rgb, v -> send(HatchLan.light(v, false)));
    wheel.setContentDescription("Light color");
    l.addView(wheel, -1, a.dp(232));
    row = a.box(l, true);
    action(row, on ? "Light off" : "Light on", json("op", "light", "on", !on));
    action(row, "White", HatchLan.light(0, true));
    action(row, "Warm", HatchLan.light(0xff9933, false));
    JSONArray effects = light.optJSONArray("effects");
    if (effects != null && effects.length() > 0) {
      a.section(l, "Light effects");
      LinearLayout buttons = null;
      for (int i = -1; i < Math.min(12, effects.length()); i++) {
        if ((i + 1) % 2 == 0) buttons = a.box(l, true);
        String fx = i < 0 ? "none" : effects.optString(i);
        if (!fx.matches("[a-z_]{1,32}")) continue;
        String caption =
            i < 0
                ? "Steady"
                : Character.toUpperCase(fx.charAt(0)) + fx.substring(1).replace('_', ' ');
        a.action(
            buttons,
            caption,
            fx.equals(light.optString("effect")) ? a.MINT : a.CHIP,
            () -> send(json("op", "light", "on", true, "effect", fx)));
      }
    }
    a.panelParent = right;
    LinearLayout s = a.panel();
    String play = sound.optString("state");
    a.section(s, "Sound · " + play);
    String uri = sound.optString("uri");
    String title = sound.optString("title");
    if (!"idle".equals(play)) a.hint(s, title.isEmpty() ? pretty(uri) : title);
    slider(s, "Volume", sound.optInt("vol"), false);
    row = a.box(s, true);
    if (!"idle".equals(play)) {
      boolean paused = "paused".equals(play);
      action(row, paused ? "Resume" : "Pause", json("op", paused ? "resume" : "pause"));
      action(row, "Stop", json("op", "stop"));
    }
    action(
        row,
        sound.optBoolean("muted") ? "Unmute" : "Mute",
        json("op", "mute", "on", !sound.optBoolean("muted")));
    action(
        row,
        sound.optBoolean("loop") ? "Loop on" : "Loop off",
        json("op", "loop", "on", !sound.optBoolean("loop")));
    sounds(s);
    a.panelParent = left;
    favorites(a.panel());
    a.small(a.root, "Disconnect & forget address", this::forget);
  }

  static String pretty(String uri) {
    return uri.substring(uri.lastIndexOf('/') + 1)
        .replace('_', ' ')
        .replaceFirst("(?i)\\.(wav|mp3|flac)$", "");
  }

  void action(LinearLayout parent, String title, JSONObject cmd) {
    a.action(parent, title, a.CHIP, () -> send(cmd));
  }

  void slider(LinearLayout parent, String title, int level, boolean light) {
    TextView text = a.label(parent, title + " · " + level + "%", 16, a.INK);
    SeekBar bar = new SeekBar(a);
    bar.setMax(100);
    bar.setProgress(level);
    bar.setContentDescription(title);
    bar.setProgressTintList(android.content.res.ColorStateList.valueOf(a.MINT));
    bar.setThumbTintList(android.content.res.ColorStateList.valueOf(a.MINT));
    parent.addView(bar, -1, a.dp(50));
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          boolean moving;

          public void onStartTrackingTouch(SeekBar b) {
            moving = true;
          }

          public void onProgressChanged(SeekBar b, int n, boolean user) {
            text.setText(title + " · " + n + "%");
            if (user && !moving) apply(n);
          }

          public void onStopTrackingTouch(SeekBar b) {
            moving = false;
            apply(b.getProgress());
          }

          void apply(int n) {
            JSONObject cmd =
                light
                    ? (n == 0
                        ? json("op", "light", "on", false)
                        : json("op", "light", "on", true, "b", n))
                    : json("op", "vol", "v", n);
            if (!light && n > 50) confirm("Set volume to " + n + "%?", cmd);
            else send(cmd);
          }
        });
  }

  void confirm(String title, JSONObject cmd) {
    if (running && (posting || !pending.isEmpty())) {
      Toast.makeText(a, "Finishing the previous change", Toast.LENGTH_SHORT).show();
      return;
    }
    if (running) {
      generation++;
      running = false;
    }
    editing = true;
    new android.app.AlertDialog.Builder(a)
        .setTitle(title)
        .setNegativeButton(
            "Cancel",
            (d, w) -> {
              editing = false;
              a.render();
              resume();
            })
        .setOnCancelListener(
            d -> {
              editing = false;
              a.render();
              resume();
            })
        .setPositiveButton(
            "Continue",
            (d, w) -> {
              editing = false;
              if (state != null) send(cmd);
              else resume();
            })
        .show();
  }

  void sounds(LinearLayout card) {
    a.section(card, "On this Rest");
    String[] names = {"Sleep", "Classic", "Recordings", "Downloads", "Mini", "Restore"};
    String[] paths = {
      "/Sleep_Sounds",
      "/Rest_Sounds/wav",
      "/Recordings",
      "/Downloaded",
      "/RestMini_Sounds",
      "/Restore_Sounds"
    };
    LinearLayout row = null;
    for (int i = 0; i < paths.length; i++) {
      if (i % 2 == 0) row = a.box(card, true);
      String dir = paths[i];
      boolean selected = dir.equals(folder);
      a.action(row, names[i], selected ? a.MINT : a.CHIP, () -> browse(selected ? "" : dir, 0));
    }
    if (folder.isEmpty()) return;
    if (files == null) {
      a.hint(card, "No sounds loaded. Try another folder.");
      return;
    }
    JSONArray entries = files.optJSONArray("entries");
    int visible = 0;
    for (int i = 0; i < entries.length(); i++) {
      JSONObject file = entries.optJSONObject(i);
      if (file == null || file.optBoolean("d") || file.optLong("s", 1) == 0) continue;
      String uri = file.optString("u");
      if (!uri.startsWith("hatch-library:///")) continue;
      visible++;
      a.action(
          card,
          pretty(file.optString("n", uri)),
          a.CHIP,
          () -> {
            int vol = state.optJSONObject("sound").optInt("vol");
            JSONObject cmd = json("op", "sound", "uri", uri, "vol", vol, "loop", true);
            if (vol > 50) confirm("Play at " + vol + "% volume?", cmd);
            else send(cmd);
          });
    }
    if (visible == 0) a.hint(card, "No playable sounds in this folder.");
    if (offset != 0) a.small(card, "First page", () -> browse(folder, 0));
    if (files.optBoolean("more") && files.optInt("next") > offset)
      a.small(card, "More sounds", () -> browse(folder, files.optInt("next")));
  }

  void browse(String dir, int pos) {
    if (running) {
      if (posting || !pending.isEmpty()) {
        Toast.makeText(a, "Finishing the previous change", Toast.LENGTH_SHORT).show();
        return;
      }
      generation++;
      running = false;
    }
    folder = dir;
    offset = pos;
    files = null;
    error = "";
    a.render();
    load(null);
  }

  void favorites(LinearLayout card) {
    a.section(card, "Touch ring");
    if (items == null) {
      a.hint(card, "Waiting for the device list.");
      return;
    }
    JSONArray list = items.optJSONArray("ring");
    if (list.length() == 0)
      a.hint(card, "No favorites yet. Set the light and sound, then save the current mix.");
    for (int i = 0; i < list.length(); i++) {
      final int index = i;
      JSONObject f = list.optJSONObject(i);
      if (f == null || !f.optBoolean("used", true)) continue;
      String name = f.optString("name", "Favorite " + (i + 1));
      a.label(
          card,
          (i + 1) + "  " + name + (state.optInt("fav", -1) == i ? " · Active" : ""),
          17,
          a.INK);
      a.hint(
          card,
          (f.optBoolean("on") ? f.optInt("b") + "% light" : "Light off")
              + " · "
              + (f.optString("uri").isEmpty()
                  ? "Quiet"
                  : pretty(f.optString("uri")) + " · " + f.optInt("vol") + "%"));
      LinearLayout row = a.box(card, true);
      a.action(
          row,
          "Play",
          a.CHIP,
          () -> {
            JSONObject cmd = json("op", "play", "i", index, "rev", items.optLong("rev"));
            if (f.has("plan") || f.optInt("vol") > 50)
              confirm("Play this favorite at its saved volume?", cmd);
            else send(cmd);
          });
      if (f.has("plan")) a.action(row, "Edit on device", a.CHIP, () -> browser(address));
      else a.action(row, "Edit", a.CHIP, () -> edit(index, name));
    }
    if (list.length() < 10) a.action(card, "Save current mix", a.MINT, () -> edit(-1, ""));
    a.hint(card, "Edit single steps here. Use Device page for schedules and multi-step routines.");
  }

  SeekBar draftSlider(LinearLayout form, String name, int initial) {
    TextView t = a.label(form, name + " · " + initial + "%", 15, a.INK);
    SeekBar bar = new SeekBar(a);
    bar.setMax(100);
    bar.setProgress(initial);
    bar.setContentDescription(name);
    bar.setProgressTintList(android.content.res.ColorStateList.valueOf(a.MINT));
    bar.setThumbTintList(android.content.res.ColorStateList.valueOf(a.MINT));
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar b) {}

          public void onStopTrackingTouch(SeekBar b) {}

          public void onProgressChanged(SeekBar b, int n, boolean user) {
            t.setText(name + " · " + n + "%");
          }
        });
    form.addView(bar, -1, a.dp(44));
    return bar;
  }

  void edit(int index, String name) {
    if (running) {
      if (posting || !pending.isEmpty()) {
        Toast.makeText(a, "Finishing the previous change", Toast.LENGTH_SHORT).show();
        return;
      }
      generation++;
      running = false;
    }
    editing = true;
    JSONObject snapshot = state, ring = items;
    LinearLayout form = a.box(null, false);
    form.setBackgroundColor(a.PANEL);
    form.setPadding(a.dp(20), a.dp(18), a.dp(20), a.dp(18));
    a.section(form, index < 0 ? "Save current mix" : "Edit favorite " + (index + 1));
    EditText input = field(form, "Favorite name", name, false);
    input.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
    JSONObject existing = index < 0 ? null : ring.optJSONArray("ring").optJSONObject(index);
    JSONObject light = existing == null ? snapshot.optJSONObject("light") : existing;
    JSONObject audio = existing == null ? snapshot.optJSONObject("sound") : existing;
    String soundUri =
        existing == null && !"playing".equals(audio.optString("state"))
            ? ""
            : audio.optString("uri");
    JSONArray rgb = light.optJSONArray("rgbw");
    int channels = rgb == null ? 0 : (rgb.optInt(0) << 16) | (rgb.optInt(1) << 8) | rgb.optInt(2);
    int[] picked = {-1};
    ColorWheel wheel = new ColorWheel(a, channels, value -> picked[0] = value);
    wheel.setContentDescription("Favorite color");
    form.addView(wheel, -1, a.dp(158));
    SeekBar level = draftSlider(form, "Brightness", light.optBoolean("on") ? light.optInt("b") : 0);
    String current =
        "playing".equals(snapshot.optJSONObject("sound").optString("state"))
            ? snapshot.optJSONObject("sound").optString("uri")
            : "";
    String[] selection = {soundUri};
    TextView soundLabel =
        a.label(form, soundUri.isEmpty() ? "Silence" : pretty(soundUri), 15, a.INK);
    LinearLayout choices = a.box(form, true);
    if (!current.isEmpty() && current.startsWith("hatch-library:///") && !current.equals(soundUri))
      a.action(
          choices,
          "Use playing sound",
          a.CHIP,
          () -> {
            selection[0] = current;
            soundLabel.setText(pretty(current));
          });
    a.action(
        choices,
        "Silence",
        a.CHIP,
        () -> {
          selection[0] = "";
          soundLabel.setText("Silence");
        });
    SeekBar volume = draftSlider(form, "Volume", audio.optInt("vol"));
    TextView problem = a.label(form, "", 14, a.GOLD);
    ScrollView scroll = new ScrollView(a);
    scroll.addView(form);
    android.app.AlertDialog d = new android.app.AlertDialog.Builder(a).setView(scroll).create();
    LinearLayout row = a.box(form, true);
    a.action(row, "Cancel", a.CHIP, d::cancel);
    a.action(
        row,
        "Save",
        a.MINT,
        () -> {
          String value = input.getText().toString().trim();
          if (value.isEmpty()) {
            problem.setText("Enter a name.");
            return;
          }
          try {
            JSONObject mix =
                HatchLan.draft(
                    snapshot,
                    existing,
                    picked[0],
                    level.getProgress(),
                    selection[0],
                    volume.getProgress());
            JSONObject cmd = HatchLan.save(mix, ring, index, value);
            editing = false;
            d.dismiss();
            if (state == snapshot) send(cmd);
            else resume();
          } catch (JSONException e) {
            problem.setText(
                "Turn on a light or play a sound from the device library. Check the favorite is"
                    + " still current.");
          }
        });
    d.setOnCancelListener(
        v -> {
          editing = false;
          resume();
        });
    d.show();
  }
}
