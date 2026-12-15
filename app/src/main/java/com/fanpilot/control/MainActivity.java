package com.fanpilot.control;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
  static final int BG = 0xff0c181c,
      PANEL = 0xff16282e,
      CHIP = 0xff243a40,
      INK = 0xfff0f6f5,
      MUTED = 0xffadc3c6,
      MINT = 0xff8ae4cc,
      GOLD = 0xffffcc80;
  SharedPreferences names, prefs;
  LinearLayout root;
  TextView status;
  Radio radio;
  Updater updater;
  String selected;

  int dp(int v) {
    return Math.round(getResources().getDisplayMetrics().density * v);
  }

  GradientDrawable fill(int color, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  LinearLayout box(LinearLayout parent, boolean row) {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(row ? 0 : 1);
    l.setGravity(Gravity.CENTER_VERTICAL);
    if (parent != null) parent.addView(l, new LinearLayout.LayoutParams(-1, -2));
    return l;
  }

  TextView label(LinearLayout parent, String s, int size, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextColor(color);
    t.setTextSize(size);
    t.setPadding(dp(4), dp(6), dp(4), dp(6));
    if (size >= 20) t.setTypeface(Typeface.DEFAULT_BOLD);
    parent.addView(t);
    return t;
  }

  TextView action(LinearLayout parent, String s, int color, Runnable r) {
    TextView t = label(parent, s, 15, color == CHIP ? INK : BG);
    t.setGravity(17);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setMinHeight(dp(49));
    t.setMinWidth(dp(44));
    t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), fill(color, 16), null));
    LinearLayout.LayoutParams p =
        parent.getOrientation() == 0
            ? new LinearLayout.LayoutParams(0, -2, 1)
            : new LinearLayout.LayoutParams(-1, -2);
    p.setMargins(dp(3), dp(4), dp(3), dp(4));
    t.setLayoutParams(p);
    t.setOnClickListener(v -> r.run());
    return t;
  }

  LinearLayout panel() {
    LinearLayout l = box(root, false);
    l.setPadding(dp(12), dp(12), dp(12), dp(14));
    l.setBackground(fill(PANEL, 26));
    ((LinearLayout.LayoutParams) l.getLayoutParams()).topMargin = dp(14);
    return l;
  }

  void note(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  public void onCreate(Bundle state) {
    super.onCreate(state);
    names = getSharedPreferences("names", 0);
    prefs = getSharedPreferences("settings", 0);
    radio = new Radio(this);
    updater = new Updater(this);
    selected = prefs.getString("room", null);
    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(BG);
    scroll.setOnApplyWindowInsetsListener(
        (v, in) -> {
          Insets i =
              in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          v.setPadding(i.left, i.top, i.right, i.bottom);
          return in;
        });
    root = box(null, false);
    root.setPadding(dp(14), dp(12), dp(14), dp(30));
    scroll.addView(root);
    setContentView(scroll);
    render();
    root.postDelayed(() -> updater.check(false), 1200);
  }

  public void onStop() {
    radio.stop();
    super.onStop();
  }

  public void onRequestPermissionsResult(int code, String[] p, int[] results) {
    super.onRequestPermissionsResult(code, p, results);
    for (int result : results)
      if (result != 0) {
        note("Nearby devices permission is required");
        return;
      }
    note("Bluetooth ready. Tap the control again.");
  }

  void render() {
    root.removeAllViews();
    LinearLayout head = box(root, true);
    ImageView mark = new ImageView(this);
    mark.setImageResource(getResources().getIdentifier("icon", "drawable", getPackageName()));
    head.addView(mark, dp(42), dp(42));
    label(head, " FanPilot", 26, INK).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 2));
    action(head, "Updates", CHIP, this::updates);
    status = label(root, "Bluetooth  ·  One-way control", 14, MUTED);
    List<String> keys = new ArrayList<>(names.getAll().keySet());
    keys.sort(Comparator.comparing(k -> names.getString(k, "")));
    if (keys.isEmpty()) {
      LinearLayout l = panel();
      label(l, "YOUR HOME", 12, MINT);
      label(l, "Bring your lights\nand fans together", 28, INK);
      label(
          l,
          "Keep your existing pairings by learning a command from FanLamp Pro. You can also pair a"
              + " fixture directly.",
          16,
          MUTED);
      action(l, "Import from this phone", MINT, this::importLog);
      action(l, "Learn from another phone", CHIP, this::learn);
      action(l, "Pair a new fixture", CHIP, this::add);
      label(
          root, "Lamp profiles stay on this phone. Only the updater uses the internet.", 14, MUTED);
      return;
    }
    if (!keys.contains(selected)) selected = keys.get(0);
    String k = selected;
    prefs.edit().putString("room", k).apply();
    HorizontalScrollView sc = new HorizontalScrollView(this);
    sc.setHorizontalScrollBarEnabled(false);
    root.addView(sc);
    LinearLayout tabs = box(null, true);
    sc.addView(tabs);
    for (String key : keys) {
      TextView tab =
          action(
              tabs,
              "  " + names.getString(key, "") + "  ",
              k.equals(key) ? MINT : CHIP,
              () -> {
                selected = key;
                render();
              });
      tab.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
      if (key.equals(k)) sc.post(() -> sc.scrollTo(tab.getLeft(), 0));
    }
    LinearLayout light = panel();
    label(light, "LIGHT", 13, GOLD);
    LinearLayout row = box(light, true);
    action(row, "On", GOLD, () -> send(k, 16));
    action(row, "Off", CHIP, () -> send(k, 17));
    slider(light, k, "Brightness", 85, 1);
    slider(light, k, "Warmth", 50, 0);
    row = box(light, true);
    action(row, "Night", CHIP, () -> scene(k, 8, 95));
    action(row, "Relax", CHIP, () -> scene(k, 48, 80));
    action(row, "Focus", CHIP, () -> scene(k, 100, 15));
    LinearLayout fan = panel();
    label(fan, "FAN SPEED", 13, MINT);
    int max = prefs.getInt(k + "max", 6);
    for (int i = 1; i <= max; i++) {
      if (i % 3 == 1) row = box(fan, true);
      int n = i;
      action(row, "" + i, MINT, () -> speed(k, n));
    }
    action(fan, "Stop fan", CHIP, () -> speed(k, 0));
    label(root, "Settings reflect your choices. Fixtures don’t report live status.", 13, MUTED);
    row = box(root, true);
    action(row, "Edit fixture", CHIP, () -> edit(k));
    action(
        row,
        "＋ Add",
        CHIP,
        () ->
            menu(
                "Add fixture",
                new String[] {
                  "Import from this phone", "Learn from another phone", "Pair new fixture"
                },
                this::importLog,
                this::learn,
                this::add));
    if (keys.size() > 1)
      action(
          root,
          "Turn off all lights",
          CHIP,
          () -> {
            for (String key : keys) send(key, 17);
          });
  }

  void slider(LinearLayout l, String k, String title, int def, int min) {
    int v = prefs.getInt(k + title, def);
    TextView t = label(l, title + "   " + v + "%", 16, INK);
    SeekBar bar = new SeekBar(this);
    bar.setMin(min);
    bar.setMax(100);
    bar.setProgress(v);
    bar.setProgressTintList(ColorStateList.valueOf(GOLD));
    bar.setThumbTintList(ColorStateList.valueOf(GOLD));
    bar.setContentDescription(title);
    l.addView(bar, -1, dp(48));
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar s) {}

          public void onProgressChanged(SeekBar s, int n, boolean user) {
            t.setText(title + "   " + n + "%");
          }

          public void onStopTrackingTouch(SeekBar s) {
            prefs.edit().putInt(k + title, s.getProgress()).apply();
            tone(k);
          }
        });
  }

  void tone(String k) {
    int b = prefs.getInt(k + "Brightness", 85), w = prefs.getInt(k + "Warmth", 50);
    radio.send(k, 33, 0, Math.round(2.55f * b * (100 - w) / 100), Math.round(2.55f * b * w / 100));
  }

  void scene(String k, int b, int w) {
    prefs.edit().putInt(k + "Brightness", b).putInt(k + "Warmth", w).apply();
    render();
    send(k, 16);
    tone(k);
  }

  void speed(String k, int n) {
    radio.send(k, 49, prefs.getInt(k + "max", 6) == 6 ? 32 : 0, n, 0);
  }

  void send(String k, int cmd) {
    radio.send(k, cmd, 0, 0, 0);
  }

  void menu(String title, String[] labels, Runnable... actions) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setItems(labels, (d, i) -> actions[i].run())
        .show();
  }

  void updates() {
    menu(
        "FanPilot  ·  Updates",
        new String[] {"Set up automatic checks", "Check for updates", "Install downloaded update"},
        updater::configure,
        () -> updater.check(true),
        updater::install);
  }

  void confirm(String title, String body, String ok, Runnable run) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(body)
        .setNegativeButton("Cancel", null)
        .setPositiveButton(ok, (d, i) -> run.run())
        .show();
  }

  void learn() {
    confirm(
        "Learn a fixture",
        "Keep FanPilot open here. On another phone with FanLamp Pro, tap Light on for one lamp"
            + " during the next 30 seconds. Confirm the profile before saving.",
        "Listen",
        radio::listen);
  }

  void importLog() {
    confirm(
        "Import existing controls",
        "In Android Developer options, enable Bluetooth HCI snoop logging (full), then restart"
            + " Bluetooth. Use FanLamp Pro to control each lamp in order. Take a full bug report in"
            + " Developer options, save it locally and turn logging off.\n\n"
            + "Choose the ZIP or btsnoop_hci.log. Some phones omit this data. Logs may contain"
            + " private information. Delete them after import. Names aren’t broadcast.",
        "Choose file",
        () ->
            startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE),
                5));
  }

  protected void onActivityResult(int req, int code, Intent data) {
    super.onActivityResult(req, code, data);
    if (req != 5 || code != RESULT_OK || data == null || data.getData() == null) return;
    status.setText("Reading local Bluetooth log…");
    new Thread(
            () -> {
              try (InputStream in = getContentResolver().openInputStream(data.getData())) {
                Set<String> found = Importer.read(in);
                runOnUiThread(
                    () -> {
                      if (!isDestroyed()) {
                        render();
                        choose(found);
                      }
                    });
              } catch (Exception e) {
                runOnUiThread(
                    () -> {
                      render();
                      note("Couldn’t read log. Try btsnoop_hci.log directly.");
                    });
              }
            })
        .start();
  }

  void choose(Set<String> found) {
    List<String> keys = new ArrayList<>(found);
    keys.removeIf(names::contains);
    if (keys.isEmpty()) {
      note("No new profiles. Try learning or pairing directly.");
      return;
    }
    String[] labels = new String[keys.size()];
    boolean[] chosen = new boolean[keys.size()];
    for (int i = 0; i < labels.length; i++) labels[i] = "V" + keys.get(i).replace("-", "  ·  ");
    new AlertDialog.Builder(this)
        .setTitle("Select profiles you recognize")
        .setMultiChoiceItems(labels, chosen, (d, i, on) -> chosen[i] = on)
        .setPositiveButton(
            "Import",
            (d, w) -> {
              for (int i = 0; i < keys.size(); i++)
                if (chosen[i]) {
                  selected = keys.get(i);
                  names
                      .edit()
                      .putString(selected, "Fixture " + (names.getAll().size() + 1))
                      .apply();
                }
              render();
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  void add() {
    menu(
        "Choose protocol",
        new String[] {"FanLamp Pro v3", "FanLamp Pro v2", "FanLamp Pro v1"},
        () -> create(3),
        () -> create(2),
        () -> create(1));
  }

  void create(int v) {
    name(
        Protocol.profile(
            v,
            radio.rng.nextInt() & (v == 1 ? 0xfff0ff : -1),
            1,
            v == 3 ? 0x208000 : v == 2 ? 0x108000 : 0),
        true);
  }

  void name(String k, boolean fresh) {
    EditText e = new EditText(this);
    e.setSingleLine();
    e.setHint("Living room");
    e.setText(names.getString(k, ""));
    new AlertDialog.Builder(this)
        .setTitle("Fixture name")
        .setView(e)
        .setPositiveButton(
            "Save",
            (d, w) -> {
              String s = e.getText().toString().trim();
              if (s.isEmpty()) {
                note("Enter a name");
                return;
              }
              names.edit().putString(k, s).apply();
              selected = k;
              render();
              if (fresh) pair(k);
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  void pair(String k) {
    if (!radio.ready(false)) return;
    confirm(
        "Pair " + names.getString(k, ""),
        "Only power-cycle the intended fixture. Tap Pair immediately after restoring power. Pairing"
            + " may replace an existing remote. If necessary retry from Edit fixture.",
        "Pair",
        () -> send(k, 40));
  }

  void edit(String k) {
    int max = prefs.getInt(k + "max", 6);
    menu(
        names.getString(k, "") + "  ·  V" + k.charAt(0),
        new String[] {
          "Rename", "Use " + (9 - max) + " speeds", "Pair this fixture", "Remove from phone"
        },
        () -> name(k, false),
        () -> {
          prefs.edit().putInt(k + "max", 9 - max).apply();
          render();
        },
        () -> pair(k),
        () ->
            confirm(
                "Remove fixture?",
                "This deletes the local profile. Your physical fixture stays paired.",
                "Remove",
                () -> {
                  names.edit().remove(k).apply();
                  render();
                }));
  }
}
