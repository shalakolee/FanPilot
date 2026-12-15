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
  static final int BG = 0xff1c0e19,
      PANEL = 0xff361e2f,
      CHIP = 0xff51374f,
      INK = 0xfffffbff,
      MUTED = 0xffd2bdd0,
      MINT = 0xffd7b8e3,
      GOLD = 0xffffb68f;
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
    house = "house".equals(getIntent().getAction());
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
    if (HomeState.listener == refreshHome) HomeState.listener = null;
    SyncService.learning = null;
    holding = false;
    root.removeCallbacks(tick);
    radio.stop();
    lights.clear();
    if (selected != null && estimate != null) estimate.setText(lightSummary(selected));
    super.onStop();
  }

  public void onRequestPermissionsResult(int code, String[] p, int[] results) {
    super.onRequestPermissionsResult(code, p, results);
    if (code == 93) {
      if (results.length > 0 && results[0] == 0) startSync();
      else note("Enable notifications for visible sync controls.");
      return;
    }
    Runnable pending = resumeSetup;
    resumeSetup = null;
    if (results.length == 0) return;
    for (int result : results)
      if (result != 0) {
        note("Nearby devices permission is required");
        return;
      }
    if (code == 2 && pending != null) pending.run();
    else note("Bluetooth ready. Tap the control again.");
  }

  void render() {
    root.removeAllViews();
    root.setPadding(0, 0, 0, dp(20));
    List<String> keys = rooms();
    if (!keys.contains(selected)) selected = keys.isEmpty() ? null : keys.get(0);
    String k = selected;
    boolean empty = k == null;
    if (!empty) prefs.edit().putString("room", k).apply();
    estimate = null;
    countdown = null;
    if (empty) house = false;
    if (house) {
      dashboard();
      return;
    }
    int h =
        Math.min(
            Math.max(dp(340), getResources().getDisplayMetrics().widthPixels),
            Math.max(
                dp(340), getResources().getDisplayMetrics().heightPixels - dp(empty ? 520 : 382)));
    FrameLayout header = new FrameLayout(this);
    root.addView(header, -1, h);
    ImageView photo = new ImageView(this);
    photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
    photo.setImageResource(res("dusk"));
    header.addView(photo, -1, -1);
    if (!empty) loadPhoto(k, photo);
    View shade = new View(this);
    shade.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x660e0510, 0, 0, 0x20210d1b, BG}));
    header.addView(shade, -1, -1);
    LinearLayout top = box(null, true);
    top.setPadding(dp(16), dp(4), dp(10), 0);
    header.addView(top, -1, dp(58));
    TextView brand = label(top, "  FanPilot", 21, INK);
    brand.setTypeface(Typeface.DEFAULT);
    brand.setGravity(16);
    brand.setCompoundDrawables(icon("fan", 24, INK), null, null, null);
    brand.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    TextView settings = label(top, "", 16, INK);
    settings.setCompoundDrawables(icon("gear", 25, INK), null, null, null);
    settings.setPadding(dp(12), dp(12), dp(12), dp(12));
    settings.setContentDescription("Settings");
    settings.setOnClickListener(
        v -> {
          if (empty) updates();
          else options(k, keys);
        });
    if (!empty) {
      TextView groups = label(top, "House", 14, INK);
      groups.setBackground(fill(0x77211321, 20));
      groups.setGravity(17);
      groups.setWidth(dp(74));
      groups.setMinHeight(dp(40));
      groups.setOnClickListener(v -> showHouse(true));
      top.removeView(settings);
      top.addView(settings);
      int size = Math.min(dp(250), h - dp(140));
      BrightnessDial dial =
          new BrightnessDial(this, prefs.getInt(k + "Brightness", 85), n -> dial(k, n));
      FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(size, size, Gravity.CENTER);
      pos.topMargin = -dp(16);
      header.addView(dial, pos);
    }
    LinearLayout bottom = box(null, false);
    header.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    LinearLayout rooms = box(bottom, true);
    int index = keys.indexOf(k);
    if (keys.size() > 1) arrow(rooms, "‹", keys, index, -1);
    TextView name = label(rooms, empty ? "Your home" : title(k), 29, INK);
    name.setTypeface(Typeface.DEFAULT);
    name.setGravity(17);
    name.setMaxLines(1);
    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
    name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    if (!empty) name.setOnClickListener(v -> picker());
    if (keys.size() > 1) {
      arrow(rooms, "›", keys, index, 1);
      LinearLayout dots = box(bottom, true);
      dots.setGravity(17);
      for (int i = 0; i < keys.size() && keys.size() <= 14; i++) {
        View dot = new View(this);
        dot.setBackground(fill(index == i ? GOLD : 0x66ffffff, 4));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(7), dp(7));
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        dots.addView(dot, p);
      }
      header.setOnTouchListener(
          new View.OnTouchListener() {
            float x;

            public boolean onTouch(View v, MotionEvent e) {
              if (e.getAction() == 0) x = e.getX();
              if (e.getAction() == 1 && Math.abs(e.getX() - x) > dp(50))
                changeRoom(keys, index, e.getX() < x ? 1 : -1);
              return true;
            }
          });
    }
    LinearLayout l = box(root, false);
    l.setPadding(dp(16), dp(12), dp(16), dp(14));
    GradientDrawable panel =
        new GradientDrawable(
            GradientDrawable.Orientation.TL_BR, new int[] {PANEL, 0xff23101e, 0xff301927});
    panel.setCornerRadius(dp(30));
    l.setBackground(panel);
    if (empty) {
      label(l, "Add your first fixture", 24, INK);
      label(
          l,
          "Use your handheld remote, or detect signals from another phone. Auto detect also offers"
              + " wall-switch pairing.",
          16,
          MUTED);
      action(l, "Learn from remote", GOLD, this::learnRemote);
      action(l, "Auto detect", CHIP, this::learn);
      status = label(l, "Profiles and room photos stay on this phone.", 14, MUTED);
      return;
    }
    LinearLayout scenes = box(l, true);
    for (String s : new String[] {"Night", "Relax", "Focus"}) {
      boolean on = s.equals(prefs.getString(k + "scene", ""));
      TextView t = action(scenes, s, on ? GOLD : CHIP, () -> applyScene(k, s));
      if (!on) t.setBackgroundColor(0);
      t.setTypeface(Typeface.DEFAULT);
      t.setTextSize(16);
      t.setTextColor(on ? BG : MINT);
      t.setCompoundDrawables(
          null, icon(s.toLowerCase(Locale.ROOT), 29, on ? BG : MINT), null, null);
      t.setOnLongClickListener(
          v -> {
            saveScene(k, s);
            return true;
          });
    }
    LinearLayout light = box(l, true);
    heading(light, "Light", "lamp").setLayoutParams(new LinearLayout.LayoutParams(0, dp(56), 1));
    action(light, "On", CHIP, () -> power(k, true));
    action(light, "Off", CHIP, () -> power(k, false));
    estimate = label(l, lightSummary(k), 14, MINT);
    estimate.setOnClickListener(v -> correct(k));
    LinearLayout quick = box(l, true);
    hold(quick, "Dim", k, 40);
    hold(quick, "Bright", k, 20);
    hold(quick, "K −", k, 24);
    action(quick, "Cycle", CHIP, () -> cycle(k));
    hold(quick, "K +", k, 36);
    slider(l, k, "Warmth", 50, 0);
    View divider = new View(this);
    divider.setBackgroundColor(0x55efdbed);
    l.addView(divider, -1, dp(1));
    heading(l, "Fan speed", "fan").setMinHeight(dp(55));
    LinearLayout speeds = box(l, true);
    speeds.setBackground(fill(0x18ffffff, 15));
    int max = maxSpeed(k);
    for (int i = 0; i <= max; i++) {
      int n = i;
      boolean active = prefs.getInt(k + "speed", -1) == i;
      TextView t =
          action(
              speeds,
              n == 0 ? "Off" : "" + n,
              active ? MINT : CHIP,
              () -> {
                if (!radio.ready(false)) return;
                speed(k, n);
                prefs.edit().putInt(k + "speed", n).remove(k + "scene").apply();
                render();
              });
      if (!active) t.setBackgroundColor(0);
      t.setTypeface(Typeface.DEFAULT);
      t.setMinHeight(dp(38));
      t.setMinWidth(0);
      ((LinearLayout.LayoutParams) t.getLayoutParams()).setMargins(0, 0, 0, 0);
    }
    LinearLayout modes = box(l, true);
    action(
        modes,
        "F / R",
        CHIP,
        () ->
            menu(
                "Wait for blades to stop",
                new String[] {"Forward", "Reverse", "Toggle direction · may start fan"},
                () -> extra(k, 21, 0),
                () -> extra(k, 21, 1),
                () -> extra(k, 71, 0)));
    action(modes, "Breeze", CHIP, () -> extra(k, 51, 2));
    action(modes, "Timer", CHIP, () -> timer(k));
    LinearLayout tools = box(l, true);
    action(tools, "All off", CHIP, () -> extra(k, 111, 0));
    action(tools, "Moon", CHIP, () -> extra(k, 35, 0));
    action(tools, "Modes", CHIP, () -> fanModes(k));
    countdown = label(l, detail(k), 14, MINT);
    LinearLayout features = box(l, true);
    action(features, "My scenes", CHIP, () -> library(k));
    action(features, "More", CHIP, () -> more(k));
    action(l, syncTitle(), SyncService.active == null ? CHIP : MINT, this::sync);
    status = label(l, "Hold Dim, Bright or K to repeat · estimates only", 13, MUTED);
    status.setGravity(17);
    if (!group(k)) {
      TextView remove = label(l, "Remove device", 15, GOLD);
      remove.setGravity(17);
      remove.setMinHeight(dp(48));
      remove.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
      remove.setOnClickListener(v -> removeDevice(k));
    }
  }

  void removeDevice(String k) {
    confirm(
        "Remove " + title(k) + "?",
        "This removes the device from FanPilot and its groups. The physical remote stays paired.",
        "Remove",
        () -> forget(k));
  }

  void cycle(String k) {
    if (!radio.ready(false)) return;
    int w = prefs.getInt(k + "Warmth", 50);
    int next = w < 25 ? 50 : w < 75 ? 100 : 0;
    for (String id : targets(k)) radio.send(id, 33, 64, next == 100 ? 0 : 255, next == 0 ? 0 : 255);
    if (group(k)) prefs.edit().putInt(k + "Warmth", next).apply();
  }

  void extra(String k, int command, int arg) {
    if (!radio.ready(false)) return;
    for (String id : targets(k)) radio.send(id, command, arg, 0, 0);
    if (command == 111 || command == 51) {
      SharedPreferences.Editor e = prefs.edit();
      List<String> ids = new ArrayList<>(targets(k));
      ids.add(k);
      for (String id : ids) {
        e.remove(id + "scene");
        if (command == 111) e.putInt(id + "speed", 0).putBoolean(id + "power", false);
        else e.remove(id + "speed");
      }
      e.apply();
      render();
    }
  }

  TextView estimate;
  final Map<String, Boolean> lights = new HashMap<>();

  String lightSummary(String key) {
    int on = 0, off = 0;
    List<String> ids = targets(key);
    for (String id : ids) {
      Boolean v = lights.get(id);
      if (v != null) {
        if (v) on++;
        else off++;
      }
    }
    return "Estimated light  ·  "
        + (on + off == 0
            ? "Unknown"
            : on == ids.size()
                ? "On"
                : off == ids.size()
                    ? "Off"
                    : on + " on · " + off + " off · " + (ids.size() - on - off) + " unknown");
  }

  void updateLight(String id, Boolean value) {
    if (!names.contains(id)) return;
    if (value == null) prefs.edit().remove(id + "estimate").apply();
    else prefs.edit().putBoolean(id + "estimate", value).apply();
    if (value == null) lights.remove(id);
    else lights.put(id, value);
    if (selected != null && estimate != null) estimate.setText(lightSummary(selected));
  }

  void correct(String key) {
    menu(
        "What do you see? No command is sent.",
        new String[] {"On", "Off", "Unknown"},
        () -> mark(key, true),
        () -> mark(key, false),
        () -> mark(key, null));
  }

  void mark(String key, Boolean value) {
    for (String id : targets(key)) updateLight(id, value);
    if (house) render();
  }

  int res(String id) {
    return getResources().getIdentifier(id, "drawable", getPackageName());
  }

  Drawable icon(String id, int size, int color) {
    Drawable d = getDrawable(res(id)).mutate();
    d.setTint(color);
    d.setBounds(0, 0, dp(size), dp(size));
    return d;
  }

  TextView heading(LinearLayout row, String s, String id) {
    TextView t = label(row, s, 20, INK);
    t.setTypeface(Typeface.DEFAULT);
    t.setGravity(16);
    t.setCompoundDrawables(icon(id, 26, INK), null, null, null);
    t.setCompoundDrawablePadding(dp(12));
    return t;
  }

  void changeRoom(List<String> keys, int i, int dir) {
    selected = keys.get((i + dir + keys.size()) % keys.size());
    render();
  }

  void arrow(LinearLayout row, String s, List<String> keys, int i, int dir) {
    TextView t = label(row, s, 32, INK);
    t.setGravity(17);
    t.setWidth(dp(60));
    t.setContentDescription(dir < 0 ? "Previous room" : "Next room");
    t.setOnClickListener(v -> changeRoom(keys, i, dir));
  }

  void options(String k, List<String> keys) {
    menu(
        "FanPilot",
        new String[] {
          group(k) ? (ALL.equals(k) ? "Create group" : "Edit group") : "Edit fixture",
          "Fixtures & groups",
          "Remove device",
          "Choose room photo",
          "Reset room photo",
          "Customize scenes",
          "Add fixture",
          "Turn off all lights",
          "Updates"
        },
        () -> {
          if (group(k)) groupEditor(ALL.equals(k) ? null : k);
          else edit(k);
        },
        this::picker,
        () -> {
          if (!group(k)) removeDevice(k);
          else {
            List<String> ids = targets(k);
            String[] labels = new String[ids.size()];
            for (int i = 0; i < ids.size(); i++) labels[i] = title(ids.get(i));
            new AlertDialog.Builder(this)
                .setTitle("Remove device from FanPilot")
                .setItems(labels, (d, i) -> removeDevice(ids.get(i)))
                .show();
          }
        },
        () -> {
          prefs.edit().putString("photoTarget", k).apply();
          startActivityForResult(
              new Intent(Intent.ACTION_OPEN_DOCUMENT)
                  .setType("image/*")
                  .addCategory(Intent.CATEGORY_OPENABLE),
              8);
        },
        () -> {
          prefs.edit().remove(k + "photo").apply();
          render();
        },
        () ->
            menu(
                "Save current light settings to…",
                new String[] {"Night", "Relax", "Focus"},
                () -> saveScene(k, "Night"),
                () -> saveScene(k, "Relax"),
                () -> saveScene(k, "Focus")),
        () ->
            menu(
                "Add fixture",
                new String[] {"Auto detect", "Learn from remote"},
                this::learn,
                this::learnRemote),
        () -> {
          if (!radio.ready(false)) return;
          for (String key : keys) {
            if (!group(key)) send(key, 17);
            prefs.edit().putBoolean(key + "power", false).remove(key + "scene").apply();
          }
          render();
        },
        this::updates);
  }

  String cachedUri;
  Bitmap cachedPhoto;

  void loadPhoto(String k, ImageView view) {
    String uri = prefs.getString(k + "photo", null);
    if (uri == null) return;
    if (uri.equals(cachedUri)) {
      view.setImageBitmap(cachedPhoto);
      return;
    }
    new Thread(
            () -> {
              try {
                Bitmap b =
                    ImageDecoder.decodeBitmap(
                        ImageDecoder.createSource(getContentResolver(), android.net.Uri.parse(uri)),
                        (decoder, info, src) -> {
                          int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                          decoder.setTargetSampleSize(Math.max(1, Math.max(w, h) / 1024));
                          decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
                runOnUiThread(
                    () -> {
                      if (isDestroyed()
                          || !k.equals(selected)
                          || !uri.equals(prefs.getString(k + "photo", null))) return;
                      cachedUri = uri;
                      cachedPhoto = b;
                      view.setImageBitmap(b);
                    });
              } catch (Exception e) {
                runOnUiThread(
                    () -> {
                      if (uri.equals(prefs.getString(k + "photo", null))) {
                        prefs.edit().remove(k + "photo").apply();
                        note("Photo unavailable. Choose a local image.");
                      }
                    });
              }
            })
        .start();
  }

  void saveScene(String k, String s) {
    int b = prefs.getInt(k + "Brightness", 85),
        w = prefs.getInt(k + "Warmth", 50),
        max = maxSpeed(k);
    String[] items = new String[max + 2];
    items[0] = "Leave fan unchanged";
    items[1] = "Stop fan";
    for (int i = 1; i <= max; i++) items[i + 1] = "Fan speed " + i;
    new AlertDialog.Builder(this)
        .setTitle(s + "  ·  " + b + "% light, " + w + "% warmth")
        .setItems(
            items,
            (d, i) -> {
              if (s.startsWith("#")) {
                Set<String> list =
                    new HashSet<>(prefs.getStringSet(k + "library", Collections.emptySet()));
                list.add(s.substring(1));
                prefs.edit().putStringSet(k + "library", list).apply();
              }
              prefs
                  .edit()
                  .putInt(k + s + "b", b)
                  .putInt(k + s + "w", w)
                  .putInt(k + s + "f", i - 1)
                  .remove(k + "scene")
                  .apply();
              render();
              note(s + " saved for " + title(k));
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  void applyScene(String k, String s) {
    if (!radio.ready(false)) return;
    int b = prefs.getInt(k + s + "b", s.equals("Night") ? 8 : s.equals("Relax") ? 48 : 100),
        w = prefs.getInt(k + s + "w", s.equals("Night") ? 95 : s.equals("Relax") ? 80 : 15),
        f = prefs.getInt(k + s + "f", -1);
    SharedPreferences.Editor e =
        prefs
            .edit()
            .putString(k + "scene", s)
            .putInt(k + "Brightness", b)
            .putInt(k + "Warmth", w)
            .putBoolean(k + "power", true);
    e.apply();
    send(k, 16);
    tone(k);
    if (f >= 0 && f <= maxSpeed(k)) {
      speed(k, f);
      prefs.edit().putInt(k + "speed", f).apply();
    }
    render();
  }

  void slider(LinearLayout l, String k, String title, int def, int min) {
    int v = prefs.getInt(k + title, def);
    LinearLayout row = box(l, true);
    label(row, title, 16, INK).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    TextView t = label(row, v + "%", 16, INK);
    SeekBar bar = new SeekBar(this);
    bar.setMin(min);
    bar.setMax(100);
    bar.setProgress(v);
    bar.setContentDescription(title);
    bar.setPadding(dp(11), 0, dp(11), 0);
    bar.setSplitTrack(false);
    GradientDrawable track =
        new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            min == 0
                ? new int[] {0xffc5e1ff, 0xffffcd70, 0xff8b6074}
                : new int[] {0xff50394e, 0xff50394e});
    track.setCornerRadius(dp(8));
    LayerDrawable layers =
        new LayerDrawable(
            new Drawable[] {
              track,
              new ClipDrawable(fill(min == 0 ? 0 : GOLD, 6), Gravity.LEFT, ClipDrawable.HORIZONTAL)
            });
    layers.setId(1, android.R.id.progress);
    bar.setProgressDrawable(layers);
    layers.getDrawable(1).setLevel((v - min) * 10000 / (100 - min));
    bar.setMaxHeight(dp(11));
    bar.setMinHeight(dp(11));
    GradientDrawable thumb = fill(Color.WHITE, 10);
    thumb.setSize(dp(20), dp(20));
    bar.setThumb(thumb);
    l.addView(bar, -1, dp(42));
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          boolean dragging;

          public void onStartTrackingTouch(SeekBar s) {
            dragging = true;
          }

          public void onProgressChanged(SeekBar s, int n, boolean user) {
            t.setText(n + "%");
            if (user && !dragging) onStopTrackingTouch(s);
          }

          public void onStopTrackingTouch(SeekBar s) {
            dragging = false;
            if (radio.ready(false)) {
              prefs.edit().putInt(k + title, s.getProgress()).remove(k + "scene").apply();
              tone(k);
            }
            render();
          }
        });
  }

  void tone(String k) {
    int b = prefs.getInt(k + "Brightness", 85), w = prefs.getInt(k + "Warmth", 50);
    for (String id : targets(k)) {
      radio.send(
          id, 33, 0, Math.round(2.55f * b * (100 - w) / 100), Math.round(2.55f * b * w / 100));
      if (!id.equals(k))
        prefs
            .edit()
            .putInt(id + "Brightness", b)
            .putInt(id + "Warmth", w)
            .remove(id + "scene")
            .apply();
    }
  }

  void power(String k, boolean on) {
    if (radio.ready(false)) {
      send(k, on ? 16 : 17);
      prefs.edit().putBoolean(k + "power", on).remove(k + "scene").apply();
    }
    render();
  }

  void speed(String k, int n) {
    for (String id : targets(k)) {
      int max = maxSpeed(id);
      int level = group(k) && max == 3 ? (n + 1) / 2 : n;
      radio.send(id, 49, max == 6 ? 32 : 0, level, 0);
      if (!id.equals(k)) prefs.edit().putInt(id + "speed", level).remove(id + "scene").apply();
    }
  }

  void send(String k, int cmd) {
    for (String id : targets(k)) {
      radio.send(id, cmd, 0, 0, 0);
      if (!id.equals(k))
        prefs.edit().putBoolean(id + "power", cmd == 16).remove(id + "scene").apply();
    }
  }

  static final String ALL = "@all";

  boolean group(String k) {
    return k.startsWith("@");
  }

  List<String> devices() {
    List<String> d = new ArrayList<>(names.getAll().keySet());
    d.removeIf(this::group);
    d.sort(Comparator.comparing(k -> names.getString(k, "")));
    return d;
  }

  List<String> targets(String k) {
    if (!group(k)) return Collections.singletonList(k);
    List<String> d = devices();
    if (!k.equals(ALL)) d.retainAll(prefs.getStringSet(k + "members", Collections.emptySet()));
    return d;
  }

  String title(String k) {
    return ALL.equals(k) ? "All devices" : names.getString(k, "");
  }

  List<String> rooms() {
    List<String> d = devices();
    if (d.isEmpty()) return d;
    List<String> groups = new ArrayList<>();
    for (String k : names.getAll().keySet()) if (group(k) && !targets(k).isEmpty()) groups.add(k);
    groups.sort(Comparator.comparing(this::title));
    d.addAll(groups);
    if (devices().size() > 1) d.add(ALL);
    return d;
  }

  void picker() {
    List<String> keys = rooms();
    List<String> labels = new ArrayList<>();
    for (String key : keys)
      labels.add(title(key) + (group(key) ? "  ·  " + targets(key).size() + " devices" : ""));
    labels.add("＋ Create group");
    new AlertDialog.Builder(this)
        .setTitle("Fixtures & groups")
        .setItems(
            labels.toArray(new String[0]),
            (d, i) -> {
              if (i == keys.size()) groupEditor(null);
              else {
                selected = keys.get(i);
                render();
              }
            })
        .show();
  }

  void groupEditor(String key) {
    List<String> ids = devices();
    String[] labels = new String[ids.size()];
    boolean[] chosen = new boolean[ids.size()];
    List<String> existing = key == null ? Collections.emptyList() : targets(key);
    for (int i = 0; i < ids.size(); i++) {
      labels[i] = title(ids.get(i));
      chosen[i] = existing.contains(ids.get(i));
    }
    EditText input = new EditText(this);
    input.setHint("Group name");
    input.setSingleLine();
    if (key != null) input.setText(title(key));
    AlertDialog.Builder b =
        new AlertDialog.Builder(this)
            .setCustomTitle(input)
            .setMultiChoiceItems(labels, chosen, (d, i, on) -> chosen[i] = on)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null);
    if (key != null)
      b.setNeutralButton(
          "Delete",
          (d, w) ->
              confirm(
                  "Delete group?", "Your fixtures will stay paired.", "Delete", () -> forget(key)));
    AlertDialog dialog = b.show();
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              String label = input.getText().toString().trim();
              Set<String> picked = new HashSet<>();
              for (int i = 0; i < ids.size(); i++) if (chosen[i]) picked.add(ids.get(i));
              if (label.isEmpty() || label.equalsIgnoreCase("All devices") || picked.isEmpty()) {
                note("Name the group and select at least one fixture");
                return;
              }
              String id = key == null ? "@" + UUID.randomUUID() : key;
              names.edit().putString(id, label).apply();
              prefs.edit().putStringSet(id + "members", picked).remove(id + "scene").apply();
              selected = id;
              dialog.dismiss();
              render();
            });
  }

  void forget(String key) {
    lights.remove(key);
    names.edit().remove(key).apply();
    SharedPreferences.Editor e = prefs.edit();
    for (String f : prefs.getAll().keySet()) if (f.startsWith(key)) e.remove(f);
    if (!group(key))
      for (String g : names.getAll().keySet())
        if (group(g)) {
          Set<String> members =
              new HashSet<>(prefs.getStringSet(g + "members", Collections.emptySet()));
          if (members.remove(key)) {
            e.putStringSet(g + "members", members);
            if (members.isEmpty()) {
              names.edit().remove(g).apply();
              for (String f : prefs.getAll().keySet()) if (f.startsWith(g)) e.remove(f);
            }
          }
        }
    e.apply();
    Panel.update(this);
    if (devices().isEmpty() && SyncService.active != null)
      stopService(new Intent(this, SyncService.class));
    render();
  }

  int maxSpeed(String k) {
    return group(k) ? 6 : prefs.getInt(k + "max", 6);
  }

  void dial(String k, int n) {
    if (radio.ready(false)) {
      prefs.edit().putInt(k + "Brightness", n).remove(k + "scene").apply();
      tone(k);
    }
    render();
  }

  void menu(String title, String[] labels, Runnable... actions) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setItems(labels, (d, i) -> actions[i].run())
        .show();
  }

  void updates() {
    menu(
        versionLabel(),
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

  Runnable resumeSetup;

  void withBluetooth(boolean scan, Runnable action) {
    String permission =
        scan
            ? android.Manifest.permission.BLUETOOTH_SCAN
            : android.Manifest.permission.BLUETOOTH_ADVERTISE;
    if (checkSelfPermission(permission) != 0
        || checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != 0) {
      resumeSetup =
          () -> {
            if (radio.ready(scan)) action.run();
          };
      requestPermissions(
          new String[] {android.Manifest.permission.BLUETOOTH_CONNECT, permission}, 2);
    } else if (radio.ready(scan)) action.run();
  }

  void learnRemote() {
    scanRemote(null);
  }

  void calibrate(String key) {
    confirm(
        "Learn with " + title(key),
        "Use this fixture’s own remote. FanPilot will try its saved phone formats with the remote’s"
            + " ID. Confirm only if this light responds. Your saved controls stay unchanged.",
        "Listen",
        () -> scanRemote(key));
  }

  void scanRemote(String reference) {
    withBluetooth(true, () -> radio.listen(true, reference));
  }

  void beginTests(Set<String> heard, String reference) {
    heardKeys = new LinkedHashSet<>(heard);
    remoteTest(Remote.guided(heard, reference, prefs.getString("remoteStyle", "")), 0, reference);
  }

  Set<String> heardKeys = Collections.emptySet();

  void confirmRemote(String key, String reference) {
    Set<String> matched = new HashSet<>();
    for (String h : heardKeys)
      if (Remote.guided(Collections.singleton(h), reference, Remote.style(key)).contains(key))
        matched.add(h);
    if (!matched.isEmpty() && reference != null)
      prefs.edit().putStringSet(reference + "handsets", matched).apply();

    prefs.edit().putString("remoteStyle", Remote.style(key)).apply();
    if (reference == null) name(key, false);
    else
      confirm(
          "Remote format learned",
          "Your controls for "
              + title(reference)
              + " are unchanged. For each new remote, newer versions go first. This format gets"
              + " priority within its version.",
          "Add another",
          this::learnRemote);
  }

  void remoteTest(List<String> candidates, int index, String reference) {
    String k = candidates.get(index);
    if (reference == null && names.contains(k)) {
      selected = k;
      render();
      note("Already saved as " + title(k));
      return;
    }
    boolean more = index + 1 < candidates.size();
    String format = Remote.label(k);
    LinearLayout controls = box(null, false);
    controls.setPadding(dp(18), dp(12), dp(18), 0);
    TextView feedback =
        label(
            controls,
            (reference == null ? "" : "Testing " + title(reference) + ". ")
                + "Newest versions first. Start at half brightness. Try Moon and Warm to check"
                + " extra controls. Use On only with the light off.",
            15,
            INK);
    LinearLayout row = box(controls, true);
    LinearLayout features = box(controls, true);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle("Test " + (index + 1) + " of " + candidates.size() + " · " + format)
            .setView(controls)
            .setPositiveButton("It worked", null)
            .setNegativeButton("Cancel", null)
            .setNeutralButton(
                more ? "Next format" : "Listen again",
                (d, w) -> {
                  if (more) remoteTest(candidates, index + 1, reference);
                  else scanRemote(reference);
                })
            .show();
    dialog.getButton(-1).setEnabled(false);
    for (int step : new int[] {-1, 1, Remote.SET_LOW, 0, Remote.MOON, Remote.WARM}) {
      action(
          step == 0 || step >= Remote.MOON ? features : row,
          step == Remote.MOON
              ? "Moon"
              : step == Remote.WARM
                  ? "Warm"
                  : step == Remote.SET_LOW
                      ? "Set low"
                      : step == 0 ? "On" : step > 0 ? "Up" : "Down",
          CHIP,
          () -> {
            if (radio.testResult != null) return;
            dialog.getButton(-1).setEnabled(false);
            withBluetooth(
                false,
                () -> {
                  if (!dialog.isShowing()) return;
                  dialog.getButton(-3).setEnabled(false);
                  feedback.setText("Waiting for Android to send the test…");
                  radio.test(
                      k,
                      step,
                      error -> {
                        if (!dialog.isShowing()) return;
                        dialog.getButton(-3).setEnabled(true);
                        dialog.getButton(-1).setEnabled(error == null);
                        feedback.setText(
                            error != null
                                ? error
                                : "Phone sent the test. Only tap It worked if the lamp responded. "
                                    + (more
                                        ? "No change? Try Next format."
                                        : "No change? Keep using your original remote."));
                      });
                });
          });
    }
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              dialog.dismiss();
              confirmRemote(k, reference);
            });
  }

  void learn() {
    withBluetooth(true, radio::listen);
  }

  String versionLabel() {
    try {
      android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
      return "FanPilot " + info.versionName + "  ·  Build " + info.getLongVersionCode();
    } catch (android.content.pm.PackageManager.NameNotFoundException e) {
      return "FanPilot";
    }
  }

  protected void onActivityResult(int req, int code, Intent data) {
    super.onActivityResult(req, code, data);
    if (req == 8 && code == RESULT_OK && data != null && data.getData() != null) {
      String key = prefs.getString("photoTarget", null);
      if (key == null || !rooms().contains(key)) return;
      try {
        getContentResolver()
            .takePersistableUriPermission(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        prefs.edit().putString(key + "photo", data.getData().toString()).apply();
        render();
      } catch (SecurityException e) {
        note("Please choose a local image");
      }
      return;
    }
  }

  Set<String> knownSignals() {
    Set<String> known = new HashSet<>();
    for (String k : devices()) known.addAll(Protocol.formats(k));
    return known;
  }

  void choose(Set<String> found) {
    List<String> unseen = new ArrayList<>(found);
    unseen.removeAll(knownSignals());
    List<String> keys = Protocol.discovered(unseen);
    if (keys.isEmpty()) {
      note("No new profiles. Try learning or pairing directly.");
      return;
    }
    String[] labels = new String[keys.size()];
    boolean[] chosen = new boolean[keys.size()];
    for (int i = 0; i < labels.length; i++)
      labels[i] =
          "Signal "
              + (i + 1)
              + "  ·  "
              + Protocol.formats(keys.get(i)).get(0).substring(2, 10)
              + " / "
              + Protocol.formats(keys.get(i)).get(0).substring(11, 13);
    new AlertDialog.Builder(this)
        .setTitle("Select your fixtures in discovery order")
        .setMultiChoiceItems(labels, chosen, (d, i, on) -> chosen[i] = on)
        .setPositiveButton(
            "Add devices",
            (d, w) -> {
              for (int i = 0; i < keys.size(); i++)
                if (chosen[i]) {
                  selected = keys.get(i);
                  names.edit().putString(selected, "Fixture " + (devices().size() + 1)).apply();
                }
              render();
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  void add() {
    withBluetooth(
        false,
        () -> {
          String auto;
          do {
            auto = Protocol.automatic(radio.rng.nextInt());
          } while (names.contains(auto));
          name(auto, true);
        });
  }

  void name(String k, boolean fresh) {
    EditText e = new EditText(this);
    e.setSingleLine();
    e.setHint("Living room");
    e.setText(names.getString(k, ""));
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(fresh ? "Automatic pairing" : "Fixture name")
            .setView(e)
            .setNegativeButton("Cancel", null)
            .setPositiveButton(fresh ? "Next" : "Save", null)
            .show();
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              String s = e.getText().toString().trim();
              if (s.isEmpty()) {
                e.setError("Enter a name");
                return;
              }
              dialog.dismiss();
              if (fresh) pairPrompt(k, s);
              else saveFixture(k, s);
            });
  }

  void saveFixture(String k, String s) {
    names.edit().putString(k, s).apply();
    selected = k;
    render();
  }

  void pair(String k) {
    withBluetooth(false, () -> pairPrompt(k, title(k)));
  }

  void pairPrompt(String k, String label) {
    String message =
        (k.startsWith("A-") ? "FanPilot will try all three formats automatically.\n\n" : "")
            + "Switch off power to just this fixture, then switch it back on. Tap Pair within 5"
            + " seconds. Pairing may replace an existing remote.";
    confirm(
        "Pair " + label,
        message,
        "Pair",
        () -> {
          if (!radio.ready(false)) return;
          if (radio.current != null || !radio.queue.isEmpty()) {
            note("Wait for pending commands and try again.");
            return;
          }
          radio.pair(
              k,
              () -> {
                new AlertDialog.Builder(this)
                    .setTitle("Did " + label + " respond?")
                    .setMessage(
                        "Look for a flash or listen for a beep. If the fixture gives no signal,"
                            + " save and try the light controls. You can retry pairing from Edit"
                            + " fixture.")
                    .setPositiveButton("Save & test", (d, w) -> saveFixture(k, label))
                    .setNeutralButton("Retry", (d, w) -> pairPrompt(k, label))
                    .setNegativeButton("Cancel", null)
                    .show();
              });
        });
  }

  void edit(String k) {
    int max = maxSpeed(k);
    boolean remote = Remote.learned(k);
    menu(
        title(k)
            + (remote
                ? "  ·  Remote"
                : (k.startsWith("A-") || k.startsWith("M:"))
                    ? "  ·  Auto"
                    : "  ·  V" + k.charAt(0)),
        new String[] {
          "Learn with this fixture",
          "Rename",
          "Use " + (9 - max) + " speeds",
          remote ? "Learn another remote" : "Pair this fixture",
          "Remove from phone"
        },
        () -> calibrate(k),
        () -> name(k, false),
        () -> {
          prefs.edit().putInt(k + "max", 9 - max).apply();
          render();
        },
        () -> {
          if (remote) learnRemote();
          else pair(k);
        },
        () ->
            confirm(
                "Remove fixture?",
                "This deletes the local profile. Your physical fixture stays paired.",
                "Remove",
                () -> forget(k)));
  }

  boolean house, holding;
  final Runnable refreshHome =
      () -> {
        readEstimates();
        if (!holding) render();
      };

  void readEstimates() {
    lights.clear();
    for (String id : devices())
      if (prefs.contains(id + "estimate")) lights.put(id, prefs.getBoolean(id + "estimate", false));
  }

  final Runnable tick =
      new Runnable() {
        public void run() {
          if (house) render();
          else if (countdown != null && selected != null) countdown.setText(detail(selected));
          root.postDelayed(this, 15000);
        }
      };
  TextView countdown;

  public void onStart() {
    super.onStart();
    HomeState.listener = refreshHome;
    refreshHome.run();
    root.postDelayed(tick, 15000);
  }

  public void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if ("house".equals(i.getAction())) showHouse(true);
  }

  public void onBackPressed() {
    if (house) showHouse(false);
    else super.onBackPressed();
  }

  void showHouse(boolean enabled) {
    house = enabled;
    render();
    ((ScrollView) root.getParent()).scrollTo(0, 0);
  }

  String syncTitle() {
    return SyncService.active == null
        ? "Enable background sync"
        : SyncService.active.scan == null ? "Sync · reconnecting" : "Sync · listening";
  }

  void sync() {
    if (SyncService.active != null) {
      confirm(
          "Stop remote sync?",
          "Listening, phone timers, sleep ramps and routines will pause. Fixture timers run"
              + " independently.",
          "Stop",
          () -> stopService(new Intent(this, SyncService.class)));
      return;
    }
    confirm(
        "Background sync",
        "Keep listening for your saved remotes and run routines while FanPilot is closed. This uses"
            + " Bluetooth and battery. Android may delay or stop the service. Stop it here or from"
            + " the notification.",
        "Enable",
        () ->
            withBluetooth(
                false,
                () ->
                    withBluetooth(
                        true,
                        () -> {
                          if (Build.VERSION.SDK_INT >= 33
                              && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                                  != 0)
                            requestPermissions(
                                new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 93);
                          else startSync();
                        })));
  }

  void startSync() {
    try {
      startForegroundService(new Intent(this, SyncService.class));
    } catch (Exception e) {
      note("Open FanPilot and check Nearby devices permission.");
    }
  }

  String detail(String id) {
    if (group(id)) {
      int timers = 0;
      long soon = Long.MAX_VALUE;
      for (String member : targets(id)) {
        long end =
            Math.max(
                prefs.getLong(member + "deadline", 0), prefs.getLong(member + "phoneTimer", 0));
        if (end > System.currentTimeMillis()) {
          timers++;
          soon = Math.min(end, soon);
        }
      }
      if (timers > 0)
        return timers
            + " timers · next in "
            + ((soon - System.currentTimeMillis() + 59999) / 60000)
            + " min";
    }

    int speed = prefs.getInt(id + "speed", -1);
    String label =
        prefs.getString(
            id + "mode", speed < 0 ? "Fan unknown" : speed == 0 ? "Fan off" : "Fan " + speed);
    if (prefs.contains(id + "reverse"))
      label += prefs.getBoolean(id + "reverse", false) ? " · Reverse" : " · Forward";
    long end = Math.max(prefs.getLong(id + "deadline", 0), prefs.getLong(id + "phoneTimer", 0));
    if (end > 0)
      label +=
          end <= System.currentTimeMillis()
              ? " · Timer elapsed"
              : " · " + ((end - System.currentTimeMillis() + 59999) / 60000) + " min left";
    if (prefs.getLong(id + "ramp", 0) > 0) label += " · Slowing";
    return label;
  }

  void dashboard() {
    root.setPadding(dp(16), dp(16), dp(16), dp(30));
    LinearLayout bar = box(root, true);
    TextView title = label(bar, "Whole house", 27, INK);
    title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    TextView back = label(bar, "Remote  ›", 16, GOLD);
    back.setMinHeight(dp(48));
    back.setGravity(17);
    back.setOnClickListener(v -> showHouse(false));
    label(root, devices().size() + " devices  ·  " + lightSummary(ALL), 14, MUTED);
    LinearLayout actions = box(root, true);
    action(
        actions,
        SyncService.active == null ? "Enable sync" : syncTitle(),
        SyncService.active == null ? GOLD : MINT,
        this::sync);
    action(
        actions,
        "All off",
        CHIP,
        () ->
            confirm(
                "All devices",
                "Turn off every saved light and fan?",
                "All off",
                () -> extra(ALL, 111, 0)));
    status = label(root, "Last commands only · tap a room for controls", 13, MUTED);
    if (prefs.contains("lastError")) {
      TextView warning = label(root, prefs.getString("lastError", "") + " · Dismiss", 14, GOLD);
      warning.setOnClickListener(
          v -> {
            prefs.edit().remove("lastError").apply();
            render();
          });
    }
    for (String id : devices()) {
      LinearLayout card = panel(), row = box(card, true);
      TextView name = heading(row, title(id), "lamp");
      name.setLayoutParams(new LinearLayout.LayoutParams(0, dp(50), 1));
      Boolean light = lights.get(id);
      TextView badge =
          label(
              row,
              light == null ? "Unknown" : light ? "On" : "Off",
              15,
              light == null ? MUTED : light ? GOLD : MINT);
      badge.setBackground(fill(CHIP, 12));
      badge.setPadding(dp(15), dp(7), dp(15), dp(7));
      badge.setOnClickListener(v -> correct(id));
      String bright =
          prefs.contains(id + "Brightness")
              ? prefs.getInt(id + "Brightness", 0) + "% light · "
              : "";
      label(card, bright + detail(id), 15, INK);
      long changed = prefs.getLong(id + "changed", 0);
      if (changed != 0)
        label(
            card,
            (prefs.getBoolean(id + "heard", false) ? "Remote" : "Phone")
                + " · "
                + android.text.format.DateUtils.getRelativeTimeSpanString(
                    changed, System.currentTimeMillis(), 60000),
            13,
            MUTED);
      card.setOnClickListener(
          v -> {
            selected = id;
            showHouse(false);
          });
      LinearLayout buttons = box(card, true);
      action(buttons, "Light on", CHIP, () -> power(id, true));
      action(buttons, "Light off", CHIP, () -> power(id, false));
      action(
          buttons,
          "Fan off",
          CHIP,
          () -> {
            if (radio.ready(false)) speed(id, 0);
          });
    }
    action(
        root,
        "Fixtures & groups",
        CHIP,
        () -> {
          house = false;
          render();
          picker();
        });
  }

  void hold(LinearLayout row, String text, String k, int direction) {
    Runnable step =
        () -> {
          if (!radio.ready(false) || radio.current != null || !radio.queue.isEmpty()) return;
          for (String id : targets(k)) {
            boolean old = id.endsWith("-FFF000") || id.endsWith("-FFF001");
            int cmd = direction == 20 ? 4 : direction == 40 ? 5 : direction == 24 ? 6 : 7;
            radio.send(id, old ? cmd : 33, old ? 0 : direction, 0, 0);
          }
        };
    TextView b = action(row, text, CHIP, step);
    Runnable repeat =
        new Runnable() {
          public void run() {
            if (holding && b.isAttachedToWindow()) {
              step.run();
              b.postDelayed(this, 480);
            }
          }
        };
    b.setOnLongClickListener(
        v -> {
          holding = true;
          repeat.run();
          return true;
        });
    b.setOnTouchListener(
        (v, e) -> {
          if (e.getActionMasked() == MotionEvent.ACTION_UP
              || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            if (holding) {
              holding = false;
              b.removeCallbacks(repeat);
              root.post(refreshHome);
            }
          }
          return false;
        });
  }

  void timer(String k) {
    String[] choices = {
      "15 min",
      "30 min",
      "1 hour",
      "2 hours",
      "3 hours",
      "4 hours",
      "6 hours · phone",
      "8 hours · phone",
      "Custom · phone",
      "Cancel timer"
    };
    new AlertDialog.Builder(this)
        .setTitle("Off timer · " + title(k))
        .setItems(
            choices,
            (d, i) -> {
              if (i == 8) {
                NumberPicker n = new NumberPicker(this);
                n.setMinValue(15);
                n.setMaxValue(480);
                n.setValue(90);
                new AlertDialog.Builder(this)
                    .setTitle("Minutes · phone timer")
                    .setView(n)
                    .setPositiveButton("Start", (v, w) -> setTimer(k, n.getValue(), true))
                    .setNegativeButton("Cancel", null)
                    .show();
              } else
                setTimer(
                    k, new int[] {15, 30, 60, 120, 180, 240, 360, 480, 0, 0}[i], i == 6 || i == 7);
            })
        .show();
  }

  void setTimer(String k, int minutes, boolean phone) {
    if (phone && SyncService.active == null) {
      note("Enable sync first, then choose your timer again.");
      sync();
      return;
    }
    if (minutes == 0) {
      for (String id : targets(k)) prefs.edit().remove(id + "phoneTimer").apply();
      render();
    }
    if (!radio.ready(false)) return;
    for (String id : targets(k)) {
      if (phone && prefs.getLong(id + "deadline", 0) > System.currentTimeMillis()) {
        note("Cancel the fixture timer first.");
        return;
      }
    }
    for (String id : targets(k)) {
      if (phone)
        prefs
            .edit()
            .putLong(id + "phoneTimer", System.currentTimeMillis() + minutes * 60000L)
            .apply();
      else {
        prefs.edit().remove(id + "phoneTimer").apply();
        radio.send(id, 65, minutes, 0, 0);
      }
    }
    render();
    note(
        phone
            ? "Phone will request All off. Keep sync on."
            : minutes == 0
                ? "Cancel requested · verify on fixture"
                : "Timer requested · verify on fixture");
  }

  void fanModes(String k) {
    menu(
        "Fan modes",
        new String[] {
          "Natural breeze",
          "Sleep mode",
          "Slow down every 15 min",
          "Normal · stop slowing down",
          "Toggle beep · experimental"
        },
        () -> extra(k, 51, 2),
        () -> extra(k, 51, 1),
        () -> {
          if (SyncService.active == null) {
            note("Enable sync first, then choose slow down.");
            sync();
            return;
          }
          boolean any = false;
          for (String id : targets(k))
            if (prefs.getInt(id + "speed", 0) > 1) {
              prefs.edit().putLong(id + "ramp", System.currentTimeMillis() + 900000).apply();
              any = true;
            }
          note(any ? "Slowing to speed 1 · keep sync on" : "Select speed 2 or higher first.");
          render();
        },
        () -> {
          for (String id : targets(k)) prefs.edit().remove(id + "ramp").apply();
          extra(k, 51, 0);
        },
        () ->
            confirm(
                "Toggle fixture beep?",
                "Only some receivers support this command. It can turn sound on or off.",
                "Send",
                () -> extra(k, 72, 0)));
  }

  void library(String k) {
    List<String> names = new ArrayList<>(prefs.getStringSet(k + "library", Collections.emptySet()));
    Collections.sort(names);
    names.add(0, "Save current settings…");
    new AlertDialog.Builder(this)
        .setTitle("My scenes")
        .setItems(
            names.toArray(new String[0]),
            (d, i) -> {
              if (i == 0) {
                EditText input = new EditText(this);
                input.setHint("Scene name");
                input.setSingleLine();
                new AlertDialog.Builder(this)
                    .setTitle("New scene")
                    .setView(input)
                    .setPositiveButton(
                        "Next",
                        (v, w) -> {
                          String n = input.getText().toString().trim();
                          if (n.isEmpty() || names.contains(n)) {
                            note("Choose a new name");
                            return;
                          }
                          saveScene(k, "#" + n);
                        })
                    .setNegativeButton("Cancel", null)
                    .show();
              } else {
                String n = names.get(i);
                menu(
                    n,
                    new String[] {"Apply", "Replace with current settings", "Delete"},
                    () -> applyScene(k, "#" + n),
                    () -> saveScene(k, "#" + n),
                    () ->
                        confirm(
                            "Delete scene?",
                            n,
                            "Delete",
                            () -> {
                              Set<String> list =
                                  new HashSet<>(
                                      prefs.getStringSet(k + "library", Collections.emptySet()));
                              list.remove(n);
                              String s = k + "#" + n;
                              prefs
                                  .edit()
                                  .putStringSet(k + "library", list)
                                  .remove(s + "b")
                                  .remove(s + "w")
                                  .remove(s + "f")
                                  .apply();
                            }));
              }
            })
        .show();
  }

  void more(String k) {
    if (group(k)) {
      menu(
          "Group",
          new String[] {"Edit group", "Choose widget target"},
          () -> groupEditor(ALL.equals(k) ? null : k),
          () -> pin(k));
      return;
    }
    menu(
        title(k),
        new String[] {
          "Routines",
          "Learn a button",
          "Saved buttons",
          "Choose widget target",
          "Setup · edit fixture"
        },
        () -> Routines.show(this, k),
        () -> learnButton(k),
        () -> buttons(k),
        () -> pin(k),
        () -> edit(k));
  }

  void pin(String k) {
    prefs.edit().putString("widgetTarget", k).apply();
    Panel.update(this);
    note("Widget controls " + title(k));
  }

  void learnButton(String k) {
    if (SyncService.active == null) {
      note("Enable sync, then choose Learn a button again.");
      sync();
      return;
    }
    AlertDialog listen =
        new AlertDialog.Builder(this)
            .setTitle("Press one button")
            .setMessage(
                "Use the remote linked to "
                    + title(k)
                    + ". Setup and unpair commands are excluded.")
            .setNegativeButton("Cancel", null)
            .show();
    listen.setOnDismissListener(d -> SyncService.learning = null);
    SyncService.learning =
        (source, b) -> {
          if (!listen.isShowing() || !HomeState.matches(prefs, k, source)) return;
          int c = b >>> 24;
          if (!Arrays.asList(
                  4, 5, 6, 7, 9, 16, 17, 18, 19, 21, 22, 33, 35, 49, 50, 51, 65, 71, 72, 81, 111)
              .contains(c)) {
            note("Unsupported button");
            return;
          }
          listen.dismiss();
          EditText input = new EditText(this);
          input.setHint("Button name");
          input.setSingleLine();
          new AlertDialog.Builder(this)
              .setTitle("Save remote button")
              .setView(input)
              .setPositiveButton(
                  "Save",
                  (d, w) -> {
                    String n = input.getText().toString().trim();
                    if (n.isEmpty()) return;
                    Set<String> list =
                        new HashSet<>(prefs.getStringSet(k + "buttons", Collections.emptySet()));
                    list.add(n);
                    prefs
                        .edit()
                        .putStringSet(k + "buttons", list)
                        .putString(k + "btn/" + n, source + "/" + b)
                        .apply();
                    note("Available under Saved buttons");
                  })
              .setNegativeButton("Cancel", null)
              .show();
        };
    root.postDelayed(
        () -> {
          if (listen.isShowing()) listen.dismiss();
        },
        30000);
  }

  void buttons(String k) {
    List<String> list = new ArrayList<>(prefs.getStringSet(k + "buttons", Collections.emptySet()));
    if (list.isEmpty()) {
      learnButton(k);
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("Saved buttons")
        .setItems(
            list.toArray(new String[0]),
            (d, i) -> {
              String n = list.get(i), key = k + "btn/" + n;
              menu(
                  n,
                  new String[] {"Send", "Delete"},
                  () -> {
                    String[] parts = prefs.getString(key, "").split("/");
                    String source = parts[0];
                    int b = Integer.parseInt(parts[1]);
                    int c = b >>> 24, a = (b >>> 16) & 255, x = (b >>> 8) & 255, y = b & 255;
                    if (source.startsWith("R:1-") && c != 33) {
                      if (c == 49 || c == 50) {
                        a = c == 50 ? 32 : 0;
                        c = 49;
                      } else if (c == 21 || c == 51 || c == 65 || c == 81) {
                        a = x;
                        if (c == 81) c = 65;
                      }
                    }
                    if (radio.ready(false)) radio.sendAs(source, k, c, a, x, y);
                  },
                  () -> {
                    list.remove(n);
                    prefs
                        .edit()
                        .putStringSet(k + "buttons", new HashSet<>(list))
                        .remove(key)
                        .apply();
                  });
            })
        .show();
  }
}
