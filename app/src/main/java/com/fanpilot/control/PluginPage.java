package com.fanpilot.control;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class PluginPage {
  static final int IMPORT = 61, EXPORT = 62;
  final MainActivity a;
  final SharedPreferences store;

  boolean open, editing;
  Plugin selected, review, draft;
  String name;

  int generation;

  PluginPage(MainActivity a) {
    this.a = a;
    store = a.getSharedPreferences("plugins", 0);
  }

  void save(Bundle out) {
    if (!open) return;
    out.putBoolean("plugins", true);
    if (selected != null) out.putString("pluginSelected", selected.id);
    if (review != null) out.putString("pluginReview", review.encode());
    if (editing) {
      out.putBoolean("pluginType", true);
      out.putString("pluginName", name);
      out.putStringArrayList("pluginControls", new ArrayList<>(draft.controls));
    }
  }

  void restore(Bundle state) {
    open = state.getBoolean("plugins");
    if (!open) return;
    try {
      if (state.containsKey("pluginSelected"))
        selected = Plugin.parse(store.getString(state.getString("pluginSelected"), null));
      if (state.containsKey("pluginReview")) review = Plugin.parse(state.getString("pluginReview"));
      if (state.containsKey("pluginType")) {
        draft = Plugin.template();
        editing = true;
        name = state.getString("pluginName");
        draft.controls.clear();
        draft.controls.addAll(state.getStringArrayList("pluginControls"));
      }
    } catch (Exception ignored) {
      close();
    }
  }

  void close() {
    generation++;

    open = editing = false;
    selected = review = draft = null;
  }

  void show(Plugin p) {
    close();
    open = true;
    selected = p;
    a.house = false;
    a.page = MainActivity.SETTINGS;
    a.render();
    a.scroll.scrollTo(0, 0);
  }

  void back() {
    if (selected != null || review != null || editing) show(null);
    else a.go(MainActivity.SETTINGS);
  }

  List<Plugin> installed() {
    List<Plugin> list = new ArrayList<>();
    for (Map.Entry<String, ?> entry : store.getAll().entrySet()) {
      try {
        Plugin p = Plugin.parse((String) entry.getValue());
        if (p.id.equals(entry.getKey())) list.add(p);
      } catch (Exception ignored) {
      }
    }
    list.sort(Comparator.comparing(p -> p.name));
    return list;
  }

  void shortcuts(LinearLayout parent) {
    external(parent, false);
    for (Plugin p : installed()) a.action(parent, p.name, a.CHIP, () -> show(p));
  }

  void render() {
    a.pageTitle(
        selected != null
            ? selected.name
            : editing ? "Create plugin" : review != null ? "Review plugin" : "Plugins",
        null);
    a.status =
        a.hint(a.root, selected != null ? "FanPilot · Room controls" : "Local plugins · Preview");
    if (editing) editor();
    else if (review != null) reviewPage();
    else if (selected != null) {
      fanPage();
    } else library();
    a.small(
        a.root,
        selected != null || editing || review != null ? "Back to plugins" : "Back to settings",
        this::back);
  }

  void library() {
    LinearLayout other = a.columns();
    LinearLayout card = a.panel();
    a.section(card, "Device plugins");
    external(card, true);
    card = a.panel();
    a.section(card, "Room remotes");
    List<Plugin> list = installed();
    if (list.isEmpty()) a.hint(card, "Install a starter or create your own remote.");
    for (Plugin p : list) {
      a.action(card, p.name, a.GOLD, () -> show(p));
      LinearLayout row = a.box(card, true);
      a.action(row, "Export", a.CHIP, () -> export(p));
      a.action(
          row,
          "Remove",
          a.CHIP,
          () ->
              a.confirm(
                  "Remove " + p.name + "?",
                  "This removes the plugin from this phone.",
                  "Remove",
                  () -> {
                    store.edit().remove(p.id).apply();
                    show(null);
                  }));
    }
    a.panelParent = other;
    card = a.panel();
    a.section(card, "Create a room remote");
    LinearLayout row = a.box(card, true);
    a.action(row, "Create", a.GOLD, this::create);
    a.action(
        row,
        "Import JSON",
        a.CHIP,
        () ->
            pick(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*"),
                IMPORT));
    a.hint(card, "Import a FanPilot JSON file. Review its controls before installing.");
    Plugin starter = Plugin.template();
    if (!store.contains(starter.id))
      a.action(card, "Try room shortcuts", a.CHIP, () -> inspect(starter));
  }

  void external(LinearLayout card, boolean manage) {
    PackageManager pm = a.getPackageManager();
    Intent launch = new Intent("com.fanpilot.plugin.OPEN").addCategory(Intent.CATEGORY_DEFAULT);
    int found = 0;
    for (ResolveInfo r : pm.queryIntentActivities(launch, PackageManager.GET_META_DATA)) {
      ActivityInfo info = r.activityInfo;
      if (!info.exported
          || info.metaData == null
          || info.metaData.getInt("com.fanpilot.plugin.VERSION") != 1) continue;
      found++;
      ComponentName component = new ComponentName(info.packageName, info.name);
      if (manage) {
        a.hint(card, info.metaData.getString("com.fanpilot.plugin.DESCRIPTION", info.packageName));
        a.hint(card, info.packageName);
      }
      a.action(
          card,
          info.loadLabel(pm).toString(),
          a.MINT,
          () -> {
            try {
              a.startActivity(new Intent(launch).setComponent(component));
            } catch (RuntimeException e) {
              a.note("Plugin unavailable. Check its installation.");
            }
          });
      if (manage)
        a.small(
            card,
            "Manage in Android",
            () ->
                a.startActivity(
                    new Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + info.packageName))));
    }
    if (manage && found == 0)
      a.hint(
          card,
          "Install a trusted FanPilot plugin APK using Android, then return here. Each plugin runs"
              + " separately with its own permissions.");
  }

  void create() {
    draft = Plugin.template();
    name = "My room remote";
    editing = true;
    a.render();
  }

  void editor() {
    LinearLayout card = a.panel();
    a.section(card, "Plugin name");
    EditText input = new EditText(a);
    input.setSingleLine();
    input.setTextColor(a.INK);
    input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(40)});
    input.setText(name);
    input.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void afterTextChanged(Editable e) {
            name = e.toString();
          }

          public void onTextChanged(CharSequence s, int start, int before, int count) {}
        });
    card.addView(input, -1, a.dp(52));
    a.section(card, "Controls");
    for (String c : draft.options()) {
      CheckBox choice = new CheckBox(a);
      choice.setText(draft.label(c));
      choice.setTextColor(a.INK);
      choice.setButtonTintList(ColorStateList.valueOf(a.GOLD));
      choice.setChecked(draft.controls.contains(c));
      choice.setOnCheckedChangeListener(
          (v, on) -> {
            if (on) draft.controls.add(c);
            else draft.controls.remove(c);
          });
      card.addView(choice, -1, a.dp(48));
    }
    a.action(
        card,
        "Review plugin",
        a.GOLD,
        () -> {
          try {
            inspect(
                new Plugin(
                    "local." + UUID.randomUUID(), name.trim(), draft.driver, draft.controls));
          } catch (IllegalArgumentException e) {
            a.note("Enter a name and choose at least one control.");
          }
        });
  }

  void inspect(Plugin p) {
    close();
    open = true;
    review = p;
    a.page = MainActivity.SETTINGS;
    a.house = false;
    a.render();
    a.scroll.scrollTo(0, 0);
  }

  void reviewPage() {
    Plugin p = review;
    LinearLayout card = a.panel();
    a.section(card, p.name);
    a.hint(card, p.id);
    a.hint(card, "Controls a FanPilot room or group you select.");
    for (String c : p.controls) a.label(card, "✓  " + p.label(c), 16, a.INK);
    boolean exists = store.contains(p.id);
    if (exists) a.hint(card, "This ID is installed. Replacing it changes the saved controls.");
    a.action(
        card,
        exists ? "Replace plugin" : "Install plugin",
        a.GOLD,
        () -> {
          store.edit().putString(p.id, p.encode()).apply();
          show(p);
        });
  }

  void pick(Intent i, int code) {
    try {
      a.startActivityForResult(i, code);
    } catch (RuntimeException e) {
      a.note("No file picker available.");
    }
  }

  void export(Plugin p) {
    a.prefs.edit().putString("pluginExport", p.encode()).apply();
    pick(
        new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, p.id + ".json"),
        EXPORT);
  }

  static Plugin load(InputStream stream) throws Exception {
    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    byte[] chunk = new byte[1024];
    int n;
    while ((n = stream.read(chunk)) != -1) {
      if (n <= 0 || buffer.size() + n > 4096) throw new IOException();
      buffer.write(chunk, 0, n);
    }
    return Plugin.parse(buffer.toString("UTF-8"));
  }

  void result(int req, int code, Intent data) {
    String json = a.prefs.getString("pluginExport", null);
    a.prefs.edit().remove("pluginExport").apply();
    if (code != Activity.RESULT_OK || data == null || data.getData() == null) return;
    Uri uri = data.getData();
    if (!"content".equals(uri.getScheme())) {
      a.note("Select a document from Files.");
      return;
    }
    show(null);
    int token = generation;
    new Thread(
            () -> {
              try {
                if (req == IMPORT) {
                  try (InputStream in = a.getContentResolver().openInputStream(uri)) {
                    Plugin p = load(in);
                    a.runOnUiThread(
                        () -> {
                          if (!a.isDestroyed() && token == generation) inspect(p);
                        });
                  }
                } else {
                  try (OutputStream out = a.getContentResolver().openOutputStream(uri, "wt")) {
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                  }
                  a.runOnUiThread(() -> a.note("Plugin exported"));
                }
              } catch (Exception e) {
                a.runOnUiThread(
                    () ->
                        a.note(
                            req == IMPORT
                                ? "Unsupported plugin. Choose a FanPilot JSON file up to 4 KB."
                                : "Could not export plugin."));
              }
            })
        .start();
  }

  void fanPage() {
    LinearLayout card = a.panel();
    if (a.selected == null) {
      a.hint(card, "Add a fixture on Remote first.");
      return;
    }
    a.section(card, "Choose a room or group");
    for (String k : a.rooms())
      a.action(
          card,
          a.title(k),
          k.equals(a.selected) ? a.MINT : a.CHIP,
          () -> {
            a.selected = k;
            a.render();
          });
    card = a.panel();
    a.section(card, a.title(a.selected));
    for (String c : selected.controls)
      a.action(
          card,
          selected.label(c),
          a.CHIP,
          () -> {
            String k = a.selected;
            if (c.equals("night")) a.extra(k, 35, 0);
            else if (c.equals("allOff")) a.extra(k, 111, 0);
            else if (c.equals("fanOff")) {
              if (a.radio.ready(false)) a.speed(k, 0);
            } else a.applyScene(k, selected.label(c));
          });
  }
}
