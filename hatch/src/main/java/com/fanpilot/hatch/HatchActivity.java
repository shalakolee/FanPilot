package com.fanpilot.hatch;

import android.app.Activity;
import android.bluetooth.*;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class HatchActivity extends Activity {
  final HatchActivity a = this;
  RestLink rest;
  LanPage lan;
  String pendingAddress;
  boolean freshLaunch;

  boolean wide;
  LinearLayout root, panelParent;
  int INK = 0xfff6fbfa,
      BG = 0xff0b1a20,
      PANEL = 0xff152c34,
      CHIP = 0xff24434c,
      MUTED = 0xffaec5ca,
      GOLD = 0xffffbf8e,
      MINT = 0xff9be3d1;

  public void onCreate(Bundle saved) {
    super.onCreate(saved);
    if ((getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
        != Configuration.UI_MODE_NIGHT_YES) {
      INK = 0xff17373a;
      BG = 0xffeff5f4;
      PANEL = Color.WHITE;
      CHIP = 0xffe3efee;
      MUTED = 0xff446763;
      GOLD = 0xff934320;
      MINT = 0xff076860;
    }
    getWindow().setStatusBarColor(BG);
    getWindow().setNavigationBarColor(BG);
    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(BG);
    scroll.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          Insets bars =
              insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
          return insets;
        });
    root = box(null, false);
    scroll.addView(root);
    setContentView(scroll);
    if (BG == 0xffeff5f4 && getWindow().getInsetsController() != null)
      getWindow().getInsetsController().setSystemBarsAppearance(24, 24);
    rest = RestSession.current != null ? RestSession.current : new RestLink(this);
    lan = new LanPage(this);
    freshLaunch = saved == null && !rest.staying() && !lan.active;
    BluetoothDevice previous = (BluetoothDevice) getLastNonConfigurationInstance();
    if (previous != null && !rest.staying()) {
      rest.target = previous;
      rest.retrying = true;
    }
  }

  public void onStart() {
    super.onStart();
    if (RestSession.current != null && rest != RestSession.current) {
      rest.close();
      rest = RestSession.current;
      draft = null;
      editingStep = null;
      editingSession = null;
    }
    rest.screen = this;
    rest.resume();
    lan.resume();
    if (freshLaunch) {
      freshLaunch = false;
      String address = rest.preferred();
      if (address != null
          && rest.target == null
          && !rest.staying()
          && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == 0)
        reconnect(address);
    }
    render();
  }

  public void onStop() {
    lan.stop();
    revealMessages = false;
    root.removeCallbacks(tick);
    if (rest.screen == this) {
      rest.screen = null;
      if (isFinishing() && !rest.staying()) rest.close();
      else rest.pause();
    }
    super.onStop();
  }

  @Override
  public Object onRetainNonConfigurationInstance() {
    return rest.staying() ? null : rest.target;
  }

  @Override
  public void onDestroy() {
    lan.io.shutdownNow();
    if (rest.screen == this) rest.screen = null;
    if (rest.screen == null && !rest.staying()) rest.close();
    super.onDestroy();
  }

  void toggleReturn() {
    if (rest.staying()) {
      RestSession.disable(rest);
      render();
      return;
    }
    RestSession.enable(rest);
    if (rest.staying()
        && android.os.Build.VERSION.SDK_INT >= 33
        && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0)
      requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 12);
  }

  void reconnect(String address) {
    rest.log.add("Reconnect saved Rest");
    if (!rest.savedDevices().contains(address)
        || rest.gatt != null
        || rest.retrying
        || rest.scan != null) return;
    if (checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != 0) {
      pendingAddress = address;
      requestPermissions(new String[] {android.Manifest.permission.BLUETOOTH_CONNECT}, 11);
      return;
    }
    try {
      BluetoothAdapter adapter = getSystemService(BluetoothManager.class).getAdapter();
      if (adapter == null || !adapter.isEnabled()) {
        rest.error("Turn on Bluetooth and retry.");
        return;
      }
      rest.connect(adapter.getRemoteDevice(address));
    } catch (RuntimeException e) {
      rest.error("Could not reconnect. Try Find nearby Rest.");
    }
  }

  void scan() {
    String[] perms = {
      android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT
    };
    if (checkSelfPermission(perms[0]) != 0 || checkSelfPermission(perms[1]) != 0) {
      requestPermissions(perms, 10);
      return;
    }
    try {
      BluetoothAdapter adapter = getSystemService(BluetoothManager.class).getAdapter();
      rest.scanner = adapter == null ? null : adapter.getBluetoothLeScanner();
      if (rest.scanner == null) {
        rest.error("Turn on Bluetooth and retry.");
        return;
      }
      rest.scan();
    } catch (RuntimeException e) {
      rest.error("Check Bluetooth permissions.");
    }
  }

  public void onRequestPermissionsResult(int request, String[] p, int[] results) {
    super.onRequestPermissionsResult(request, p, results);
    if (request == 12) return;
    if (request == 11) {
      String selected = pendingAddress;
      pendingAddress = null;
      if (results.length == 1 && results[0] == 0) reconnect(selected);
      else rest.error("Allow Nearby devices to reconnect.");
      return;
    }
    if (request == 10 && results.length == 2 && results[0] == 0 && results[1] == 0) scan();
    else rest.error("Allow Nearby devices to find your Rest.");
  }

  TextView report;
  final Runnable tick =
      new Runnable() {
        public void run() {
          LightTrial t = rest.trial;
          if (t == null || report == null) return;
          long now = android.os.SystemClock.elapsedRealtime();
          if (t.ended.isEmpty() && t.seconds(now) >= 125) {
            t.ended = "Observation finished";
            render();
            return;
          }
          report.setText(t.summary(now));
          report.setKeepScreenOn(t.ended.isEmpty());
          if (t.ended.isEmpty()) root.postDelayed(this, 500);
        }
      };

  public boolean dispatchTouchEvent(MotionEvent e) {
    if (lan != null && lan.active) {
      if (e.getActionMasked() == MotionEvent.ACTION_DOWN) lan.touch = true;
      if (e.getActionMasked() == MotionEvent.ACTION_UP
          || e.getActionMasked() == MotionEvent.ACTION_CANCEL) lan.touch = false;
    }
    return super.dispatchTouchEvent(e);
  }

  TextView connectionCounts;

  void updateCounts() {
    if (connectionCounts != null) connectionCounts.setText(rest.presetCounts());
  }

  void render() {
    connectionCounts = null;
    root.removeCallbacks(tick);
    report = null;
    wide = getResources().getConfiguration().screenWidthDp >= 640;
    root.removeAllViews();
    panelParent = root;
    int gutter = dp(Math.max(16, (getResources().getConfiguration().screenWidthDp - 900) / 2));
    root.setPadding(gutter, dp(12), gutter, dp(32));
    label(root, "Rest Remote", 30, INK);
    hint(root, "v0.25  ·  Hatch Rest  ·  " + (lan.active ? "Local Wi-Fi" : "Local Bluetooth"));
    if (draft == null) {
      LinearLayout modes = box(root, true);
      action(modes, "Bluetooth", lan.active ? CHIP : MINT, () -> lan.select(false));
      action(modes, "Community Wi-Fi", lan.active ? MINT : CHIP, () -> lan.select(true))
          .setTag("Community Wi-Fi");
    }
    if (draft == null) logControls();
    if (draft != null) editor();
    else if (lan.active) lan.page();
    else restPage();
    small(root, "Back to FanPilot", this::finish);
  }

  boolean showLog, revealMessages;

  void logControls() {
    LinearLayout row = box(root, true);
    action(
            row,
            "Copy log",
            MINT,
            () -> {
              getSystemService(android.content.ClipboardManager.class)
                  .setPrimaryClip(
                      android.content.ClipData.newPlainText(
                          "Rest Remote log", lan.active ? lan.report() : rest.logReport()));
              Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show();
            })
        .setTag("Copy log");
    action(
            row,
            showLog ? "Hide log" : "View log",
            CHIP,
            () -> {
              showLog = !showLog;
              render();
            })
        .setTag("View log");
    if (!showLog) {
      revealMessages = false;
      return;
    }
    LinearLayout card = panel();
    hint(card, "Last 100 events on this phone. Addresses, room names and track links are omitted.");
    connectionSwitch(
        card,
        "Record diagnostics",
        rest.log.enabled(),
        () -> {
          rest.log.enable(!rest.log.enabled());
          if (!rest.log.enabled()) {
            rest.messages.clear();
            revealMessages = false;
          }
          render();
        });
    LinearLayout buttons = box(card, true);
    action(buttons, "Refresh", CHIP, this::render);
    action(
        buttons,
        "Clear log",
        CHIP,
        () -> {
          rest.log.clear();
          rest.messages.clear();
          revealMessages = false;
          render();
        });
    a.section(card, "Other messages");
    hint(
        card,
        "Last 30 in memory, newest first. Original messages may contain private data. Copy log only"
            + " includes summaries.");
    action(
            card,
            revealMessages ? "Hide messages" : "Show messages",
            CHIP,
            () -> {
              revealMessages = !revealMessages;
              render();
            })
        .setTag("Other messages");
    if (revealMessages) {
      if (rest.messages.recent.isEmpty())
        hint(card, "No other messages captured yet. Try a control, then tap Refresh.");
      else {
        TextView raw = label(card, String.join("\n\n", rest.messages.recent), 12, INK);
        raw.setTypeface(Typeface.MONOSPACE);
        raw.setTag("Message preview");
      }
    }
    a.section(card, "Shareable log");
    TextView preview = label(card, lan.active ? lan.report() : rest.logReport(), 12, INK);
    preview.setTypeface(Typeface.MONOSPACE);
    preview.setTextIsSelectable(true);
  }

  void section(LinearLayout card, String text) {
    label(card, text, 19, INK).setTypeface(Typeface.DEFAULT_BOLD);
  }

  void hint(LinearLayout card, String text) {
    label(card, text, 14, MUTED);
  }

  void small(LinearLayout card, String text, Runnable run) {
    TextView t = action(card, text, CHIP, run);
    t.setBackgroundColor(0);
    t.setTextColor(MINT);
  }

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
    l.setBaselineAligned(false);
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
    t.setGravity(Gravity.CENTER);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setMinHeight(dp(48));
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

  LinearLayout columns() {
    if (!wide) return root;
    LinearLayout row = box(root, true);
    row.setGravity(Gravity.TOP);
    for (int i = 0; i < 2; i++) {
      LinearLayout col = box(null, false);
      col.setGravity(Gravity.TOP);
      LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
      if (i == 0) params.setMarginEnd(dp(8));
      else params.setMarginStart(dp(8));
      row.addView(col, params);
    }
    panelParent = (LinearLayout) row.getChildAt(0);
    return (LinearLayout) row.getChildAt(1);
  }

  LinearLayout panel() {
    LinearLayout l = box(panelParent, false);
    l.setPadding(dp(12), dp(12), dp(12), dp(14));
    l.setBackground(fill(PANEL, 26));
    ((LinearLayout.LayoutParams) l.getLayoutParams()).topMargin = dp(14);
    return l;
  }

  RestState draft;
  RestStep editingStep;
  RestReports editingSession;
  int slot, lightMinutes, soundMinutes;
  String draftName;

  android.content.SharedPreferences mixes() {
    return getSharedPreferences("localMixes", 0);
  }

  void presets(LinearLayout card) {
    section(card, "My presets");
    hint(card, "Saved on this phone · Tap a name to play light and sound together.");
    LinearLayout list = box(card, false);
    int free = RestPreset.freeSlot(mixes());
    for (int i = 0; i < RestPreset.SLOTS; i++) {
      int index = i;
      RestPreset preset = RestPreset.load(mixes(), i);
      if (preset == null) continue;
      LinearLayout row = box(list, true);
      Runnable edit = () -> editMix(index, preset);
      TextView play = action(row, preset.name + "\n" + preset.summary(), MINT, () -> play(preset));
      play.setTextSize(14);
      ((LinearLayout.LayoutParams) play.getLayoutParams()).weight = 3;
      action(row, "Edit", CHIP, edit);
    }
    if (free >= 0) small(list, "+ Create from current settings", () -> editMix(free, null));
    if (rest.busy) disable(list);
  }

  void editMix(int index, RestPreset preset) {
    rest.exitSolo();
    slot = index;
    draftName = preset == null ? "Preset " + (index + 1) : preset.name;
    lightMinutes = preset == null ? 0 : preset.lightMinutes;
    soundMinutes = preset == null ? 0 : preset.soundMinutes;
    if (preset != null) draft = preset.state();
    else {
      RestState live = rest.state;
      draft =
          new RestPreset(draftName, live.color, live.level, Math.max(0, live.track), live.volume)
              .state();
    }
    render();
    top();
  }

  void timer(LinearLayout card, boolean light) {
    int selected = light ? lightMinutes : soundMinutes;
    label(card, light ? "Light timer" : "Sound timer", 16, INK);
    LinearLayout row = box(card, true);
    for (int m : new int[] {0, 15, 30, 60, 120}) {
      TextView b =
          action(
              row,
              m == 0 ? "None" : m + "m",
              selected == m ? MINT : CHIP,
              () -> {
                if (light) lightMinutes = m;
                else soundMinutes = m;
                render();
              });
      b.setTextSize(13);
      b.setMinWidth(0);
    }
  }

  void top() {
    root.post(() -> ((ScrollView) root.getParent()).scrollTo(0, 0));
  }

  void play(RestPreset preset) {
    if (preset.track != 0 && preset.volume > 128) {
      android.bluetooth.BluetoothGatt link = rest.gatt;
      new android.app.AlertDialog.Builder(this)
          .setTitle("Play at " + Math.round(preset.volume / 2.55f) + "% volume?")
          .setMessage("High volume can be loud near a bed.")
          .setPositiveButton(
              "Play",
              (d, w) -> {
                if (rest.gatt == link) rest.applyPreset(preset);
              })
          .setNegativeButton("Cancel", null)
          .show();
    } else rest.applyPreset(preset);
  }

  void exitEditor() {
    editingStep = null;
    editingSession = null;
    draft = null;
    render();
    top();
  }

  @Override
  public void onBackPressed() {
    if (draft != null) exitEditor();
    else super.onBackPressed();
  }

  void editReported(RestStep step) {
    rest.exitSolo();
    editingStep = step;
    editingSession = rest.reports;
    draft = step.mix.state();
    render();
    top();
  }

  void applyReported() {
    RestStep base = editingStep;
    RestReports session = editingSession;
    RestPreset edited = RestPreset.from(base.mix.name, draft);
    RestPreset original = base.mix;
    if (original.color == edited.color
        && original.level == edited.level
        && original.track == edited.track
        && original.volume == edited.volume) {
      Toast.makeText(this, "Change a setting first", Toast.LENGTH_SHORT).show();
      return;
    }
    Runnable send =
        () -> {
          if (editingStep != base || !rest.editCurrent(session, base, edited)) {
            Toast.makeText(
                    this,
                    "Playback changed or the reading expired. Read the Rest again.",
                    Toast.LENGTH_LONG)
                .show();
            render();
            return;
          }
          exitEditor();
        };
    if (edited.track != 0 && edited.volume > 128) {
      new android.app.AlertDialog.Builder(this)
          .setTitle("Apply at high volume?")
          .setMessage("Audio may play at " + Math.round(edited.volume / 2.55f) + "%.")
          .setPositiveButton("Apply", (d, w) -> send.run())
          .setNegativeButton("Cancel", null)
          .show();
    } else send.run();
  }

  void editor() {
    LinearLayout other = columns(), card = panel();
    if (editingStep != null) {
      section(card, "Routine " + editingStep.id + " · Step " + editingStep.step);
      hint(card, "Last read · " + editingStep.mix.summary());
      boolean live = rest.canEdit(editingSession, editingStep);
      hint(
          card,
          live
              ? "Apply changes to current playback only. The saved touch-ring favorite stays"
                  + " unchanged."
              : "This reading is no longer current. Recheck the Rest to apply changes.");
      if (live) action(card, "Apply to playback", MINT, this::applyReported);
      int free = RestPreset.freeSlot(mixes());
      if (free >= 0)
        action(
            card,
            "Edit a phone copy",
            CHIP,
            () -> {
              RestPreset copy = RestPreset.from(editingStep.mix.name, draft);
              editingStep = null;
              editingSession = null;
              editMix(free, copy);
            });
      else hint(card, "No free phone preset slots.");
      small(card, "Cancel", this::exitEditor);
      panelParent = other;
      controls(panel(), draft, true);
      return;
    }
    section(card, "Edit preset");
    hint(card, "Changes stay on this phone until you tap the saved preset.");
    EditText name = new EditText(this);
    name.setSingleLine(true);
    name.setTextColor(INK);
    name.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(32)});
    name.setText(draftName);
    name.setContentDescription("Preset name");
    name.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            draftName = s.toString();
          }

          public void afterTextChanged(android.text.Editable e) {}
        });
    card.addView(name, -1, dp(54));
    LinearLayout row = box(card, true);
    action(row, "Cancel", CHIP, this::exitEditor);
    action(
        row,
        "Save preset",
        GOLD,
        () -> {
          if (draftName.trim().isEmpty()) {
            name.setError("Enter a name");
            return;
          }
          RestPreset.save(
              mixes(),
              slot,
              new RestPreset(
                  draftName,
                  draft.color,
                  draft.level,
                  draft.track,
                  draft.volume,
                  lightMinutes,
                  soundMinutes));
          exitEditor();
        });
    if (RestPreset.load(mixes(), slot) != null)
      small(
          card,
          "Remove preset",
          () -> {
            RestPreset.save(mixes(), slot, null);
            exitEditor();
          });
    timer(card, true);
    timer(card, false);
    hint(
        card,
        "Timers run on supported devices. A timer is skipped when its light or sound is off.");
    panelParent = other;
    controls(panel(), draft, true);
  }

  void storedSteps(LinearLayout card, List<RestPreset> steps) {
    if (steps == null) return;
    for (int i = 0; i < steps.size(); i++) {
      RestPreset copy = steps.get(i);
      if (copy == null) {
        hint(card, "Step " + (i + 1) + " · Unsupported mix");
        continue;
      }
      hint(card, "Step " + (i + 1) + " · " + copy.summary());
      int free = RestPreset.freeSlot(mixes());
      if (free >= 0)
        action(card, "Edit a phone copy", CHIP, () -> editMix(free, copy)).setEnabled(!rest.busy);
      else hint(card, "No free phone preset slots.");
    }
  }

  void connectionSwitch(LinearLayout parent, String title, boolean checked, Runnable toggle) {
    android.widget.Switch control = new android.widget.Switch(this);
    control.setText(title);
    control.setTag(title);
    control.setTextSize(15);
    control.setTextColor(INK);
    control.setChecked(checked);
    control.setShowText(false);
    control.setSwitchPadding(dp(12));
    control.setMinHeight(dp(48));
    control.setPadding(dp(6), dp(4), dp(6), dp(4));
    control.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
    control.setTrackTintList(
        new ColorStateList(
            new int[][] {{android.R.attr.state_checked}, {}}, new int[] {MINT, 0xff829292}));
    control.setOnCheckedChangeListener((v, on) -> toggle.run());
    parent.addView(control, -1, -2);
  }

  void startupSwitch(LinearLayout parent, String address) {
    connectionSwitch(
        parent,
        "Connect when plugin opens",
        address.equals(rest.preferred()),
        () -> rest.setPreferred(address, !address.equals(rest.preferred())));
  }

  void savedRows(LinearLayout card) {
    List<String> saved = rest.savedDevices();
    if (saved.isEmpty()) return;
    section(card, "Saved devices");
    for (String address : saved) {

      LinearLayout row = box(card, true);
      TextView connect = action(row, rest.deviceLabel(address), MINT, () -> reconnect(address));
      ((LinearLayout.LayoutParams) connect.getLayoutParams()).weight = 3;
      startupSwitch(card, address);
      LinearLayout editor = box(card, false);
      editor.setVisibility(View.GONE);
      action(
          row,
          "Edit",
          CHIP,
          () ->
              editor.setVisibility(
                  editor.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
      hint(editor, "Bluetooth · " + address.substring(address.length() - 8));
      EditText name = new EditText(this);
      name.setSingleLine(true);
      name.setFilters(
          new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(32)});
      name.setTextColor(INK);
      name.setHintTextColor(MUTED);
      name.setHint("Room name");
      name.setContentDescription("Device name");
      name.setText(rest.deviceLabel(address));
      name.setSelectAllOnFocus(true);
      editor.addView(name, -1, dp(52));
      LinearLayout controls = box(editor, true);
      action(
          controls,
          "Save",
          MINT,
          () ->
              rest.configure(address, name.getText().toString(), address.equals(rest.preferred())));
      TextView forget = action(controls, "Forget", CHIP, () -> {});
      forget.setOnClickListener(
          v -> {
            forget.setText("Tap to forget");
            forget.setOnClickListener(again -> rest.forget(address));
          });
    }
    hint(card, "Tap a device to connect. Only one device can connect automatically on launch.");
  }

  void restPage() {
    LinearLayout other = a.columns(), card = a.panel();
    RestState s = rest.state;
    if (rest.savedDevices().isEmpty()
        || (!rest.message.equals("Find your Rest nearby") && !rest.message.equals("Disconnected")))
      a.section(
          card,
          rest.state != null && rest.trial != null && rest.trial.markedOff
              ? "Light marked off"
              : rest.message);
    if (rest.target != null && rest.savedDevices().contains(rest.target.getAddress()))
      hint(card, rest.deviceLabel(rest.target.getAddress()));
    if (rest.staying() && (rest.retrying || rest.awaitingRange)) {
      hint(
          card,
          "Android will try the same Rest when it becomes available. If you’re nearby and it stays"
              + " here, hold the two-arrow button for 2 seconds.");
      disconnectRow(card);
      return;
    }
    if (rest.retrying) {
      action(
          card,
          "Cancel reconnect",
          CHIP,
          () -> {
            rest.close();
            render();
          });
      return;
    }
    if (s != null
        && rest.target != null
        && rest.savedDevices().contains(rest.target.getAddress())) {
      startupSwitch(card, rest.target.getAddress());
    }
    if (s != null && rest.second != null) {
      connectionSwitch(
          card,
          "Reconnect on return",
          rest.staying(),
          () -> {
            if (rest.busy) {
              Toast.makeText(this, "Wait for the current request to finish", Toast.LENGTH_SHORT)
                  .show();
              render();
            } else toggleReturn();
          });
      hint(
          card,
          rest.staying()
              ? "Bluetooth stays active after you leave. Disconnect to stop."
              : "Keep the link in the background and reconnect when you come home. Uses extra"
                  + " battery.");
      TextView source =
          action(
              card,
              rest.adjust ? "Adjust current routine · On" : "Adjust current routine · Off",
              rest.adjust ? MINT : CHIP,
              () -> {
                rest.exitSolo();
                rest.adjust = !rest.adjust;
                rest.log.add("Routine adjustment=" + rest.adjust);
                render();
              });
      source.setEnabled(!rest.busy);
      if (rest.adjust)
        hint(
            card,
            "Color and sound changes leave the routine, brightness and volume settings alone."
                + " Presets start manual playback.");
      section(card, "On this Rest");
      hint(
          card,
          rest.reports.inventorySeen
              ? "Listed routines · " + rest.reports.listed()
              : rest.inventoryStatus);
      if (rest.feedback != null
          && !rest.skipInventory
          && (rest.feedback.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0)
        small(card, "Read preset list", rest::readInventory);
      if (rest.reports.inventorySeen || !rest.reports.routines.isEmpty()) {
        hint(
            card,
            "Live settings received for "
                + rest.reports.snapshots.size()
                + " routines · IDs alone contain no light or sound settings.");
      }
      if (!rest.reports.routines.isEmpty()) {
        hint(card, "Pin a routine to keep its ID on this phone. Earlier pins may be out of date.");
        for (long id : rest.reports.routines) {
          LinearLayout row = box(card, true);
          RestReports session = rest.reports;
          TextView play =
              action(
                  row,
                  rest.reports.label(id),
                  CHIP,
                  () -> {
                    BluetoothGatt link = rest.gatt;
                    new android.app.AlertDialog.Builder(this)
                        .setTitle("Start routine " + id + "?")
                        .setMessage(
                            "This may change the light and play audio at the routine’s saved"
                                + " volume.")
                        .setPositiveButton(
                            "Start",
                            (d, w) -> {
                              if (link == rest.gatt) rest.playRoutine(id);
                            })
                        .setNegativeButton("Cancel", null)
                        .show();
                  });
          ((LinearLayout.LayoutParams) play.getLayoutParams()).weight = 3;
          play.setEnabled(!rest.busy);
          boolean pinned = session.pins.contains(id);
          action(
                  row,
                  pinned ? "Unpin" : "Pin",
                  pinned ? MINT : CHIP,
                  () -> {
                    if (session == rest.reports) {
                      session.togglePin(id);
                      render();
                    }
                  })
              .setEnabled(!rest.busy);
          storedSteps(card, session.library.routines.get(id));
          RestStep step = session.snapshots.get(id);
          if (step != null) {
            hint(card, "Last step " + step.step + " · " + step.mix.summary());
            action(
                    card,
                    rest.canEdit(session, step) ? "Edit current playback" : "View last settings",
                    CHIP,
                    () -> editReported(step))
                .setEnabled(!rest.busy);
          }
        }
      }
    }
    if (s != null && rest.lastPlayback != null) hint(card, rest.lastPlayback);
    if (s != null && !rest.lastDrop.isEmpty())
      hint(card, "Reconnected · " + rest.lastDrop + ". Check the Rest before repeating a command.");

    if (rest.trial != null) {
      report = label(card, "", 15, INK);
      tick.run();
    }
    boolean activeTrial = rest.trial != null && rest.trial.ended.isEmpty();
    if (activeTrial || (s == null && rest.gatt != null)) checks(card, s);
    if (rest.gatt == null) {
      if (rest.scan == null) savedRows(card);
      if (rest.savedDevices().isEmpty())
        hint(card, "For Rest 2nd Gen and original Rest. Close Hatch Sleep and stay nearby.");
      a.action(
          card,
          rest.scan == null
              ? (rest.savedDevices().isEmpty() ? "Find nearby Rest" : "Add another Rest")
              : "Stop scan",
          a.GOLD,
          () -> {
            if (rest.scan != null) {
              rest.stopScan();
              rest.message = "Scan stopped";
              a.render();
            } else scan();
          });
      if (rest.found.isEmpty()
          && (rest.savedDevices().isEmpty()
              || rest.message.contains("failed")
              || rest.message.contains("Try a saved")))
        hint(
            card,
            "Rest 2nd Gen · If reconnecting fails, hold the two-arrow button underneath for 2"
                + " seconds, then scan again.");
      for (BluetoothDevice d : rest.found.values()) {
        if (rest.scan == null && rest.savedDevices().contains(d.getAddress())) continue;
        String address = d.getAddress();
        a.action(
            card,
            "Connect · " + address.substring(address.length() - 8),
            a.CHIP,
            () -> rest.connect(d));
      }
      if (!activeTrial) checks(panel(), s);
      return;
    }
    if (s == null) {
      disconnectRow(card);
      return;
    }

    boolean gen2 = rest.second != null;
    if (gen2) hint(card, "Estimates start at defaults. Some sounds may be unavailable offline.");
    LinearLayout left = panelParent;
    a.panelParent = other;
    if (gen2) {
      LinearLayout power = box(card, true);
      action(
          power,
          rest.adjust ? "Warm color" : "Soft light",
          GOLD,
          () -> {
            rest.log.add(rest.adjust ? "Warm color" : "Soft light");
            set("color", 0xffaa55);
          });
      action(
          power,
          "All off",
          CHIP,
          () -> {
            rest.log.add("All off");
            set("power", 0);
          });
      if (rest.busy) disable(power);
    } else
      a.action(
          card,
          s.on ? "Power · On" : "Power · Off",
          s.on ? a.GOLD : a.CHIP,
          () -> set("power", s.on ? 0 : 1));
    if (gen2 && !activeTrial) presets(wide ? card : panel());
    LinearLayout controls = a.panel();
    RestPreset preview =
        rest.queuedLight != null ? rest.queuedLight : rest.soloMode ? rest.pendingPreset : null;
    controls(controls, preview == null ? s : preview.state(), gen2);
    panelParent = left;
    LinearLayout tools = panel();
    if (!activeTrial) checks(tools, s);
    if (gen2) {
      section(tools, "Bluetooth feedback");
      section(tools, "Device software");
      hint(tools, rest.versionReport(true));
      hint(tools, "Version values stay on this phone. Copy log includes only availability.");
      section(tools, "Connection report");
      hint(
          tools,
          "OK means the Rest acknowledged a request. Only playback reports describe device"
              + " settings.");
      connectionCounts = label(tools, rest.presetCounts(), 14, MUTED);
      hint(tools, "Counts reset on disconnect. Copy includes counts only.");
      LinearLayout actions = box(tools, true);
      action(actions, "Refresh", CHIP, this::render);
      action(
          actions,
          "Copy counts",
          MINT,
          () -> {
            getSystemService(android.content.ClipboardManager.class)
                .setPrimaryClip(
                    android.content.ClipData.newPlainText("Preset check", rest.presetReport()));
            Toast.makeText(this, "Report copied", Toast.LENGTH_SHORT).show();
          });
    }
    if (gen2 && !rest.staying())
      hint(
          tools,
          "Switch apps or lock your phone to keep this connection for up to 15 minutes. Back and"
              + " Disconnect close it.");
    disconnectRow(tools);
  }

  void disconnectRow(LinearLayout card) {
    LinearLayout row = a.box(card, true);
    if (!rest.busy && rest.second == null) a.action(row, "Refresh", a.CHIP, rest::read);
    a.action(
        row,
        rest.state == null ? "Cancel connection" : "Disconnect & manage devices",
        a.CHIP,
        () -> {
          rest.close();
          a.render();
          top();
        });
  }

  void checks(LinearLayout card, RestState s) {
    if (rest.trial == null || !rest.trial.ended.isEmpty()) {
      if (rest.second != null && s != null) {
        TextView solo =
            action(
                card,
                "Light only",
                GOLD,
                () -> {
                  rest.log.add("Light only");
                  set("power", 1);
                });
        solo.setEnabled(!rest.busy);
        hint(card, "Stops sound and requests warm light at 19% with no timer.");
      }
      TextView test = action(card, "Test light for 2 minutes", MINT, () -> set("timed", 48));
      test.setTag(test.getText().toString());
      test.setEnabled(s != null && !rest.busy);
      if (!test.isEnabled()) test.setAlpha(0.65f);
      if (s == null) hint(card, "Connect to your Rest to enable the test.");
      else
        hint(
            card,
            rest.second != null
                ? "Rest 2nd Gen · Requests 120 seconds of warm light."
                : "Original protocol · Watches warm light for 2 minutes. No automatic shutoff.");
    } else {
      action(
          card,
          "Light went out",
          CHIP,
          () -> {
            LightTrial t = rest.trial;
            if (t == null) return;
            rest.markOff(android.os.SystemClock.elapsedRealtime());
            if (rest.second == null && !rest.busy) rest.read();
            else render();
          });
      hint(card, "Tap when the light goes out. Other controls end the test.");
    }
  }

  void controls(LinearLayout controls, RestState s, boolean gen2) {
    for (String c : Arrays.asList("light", "color", "volume", "sound")) {
      if (c.equals("light"))
        slider(controls, c, gen2 && draft == null ? "Estimated brightness" : "Brightness", s.level);
      if (c.equals("volume")) slider(controls, c, "Volume", s.volume);
      if (c.equals("color")) {
        a.section(controls, "Light color");
        ColorWheel wheel = new ColorWheel(this, s.color, rgb -> set("color", rgb));
        wheel.setContentDescription(
            "Color wheel. Center for white, edge for full color. Arrow keys adjust, Enter"
                + " applies.");
        controls.addView(wheel, -1, dp(244));
        if (gen2 && draft == null && !rest.adjust) {
          RestPreset solo = RestPreset.lightOnly(s);
          if (rest.soloMode) {
            a.section(controls, "Light-only mode");
            hint(
                controls,
                String.format(
                    Locale.ROOT,
                    "%s · #%06X at %d%%. Each change restarts light playback with sound off.",
                    rest.queuedLight != null ? "Queued" : rest.busy ? "Sending" : "Selected",
                    solo.color,
                    Math.round(solo.level / 2.55f)));
            LinearLayout row = box(controls, true);
            action(row, "Reapply", MINT, rest::startSolo);
            action(
                row,
                "Exit mode",
                CHIP,
                () -> {
                  rest.exitSolo();
                  render();
                });
          } else {
            hint(
                controls,
                String.format(
                    Locale.ROOT,
                    "Start #%06X at %d%%. Stops sound and replaces playback. Color and brightness"
                        + " changes will restart the light.",
                    solo.color,
                    Math.round(solo.level / 2.55f)));
            action(controls, "Start light without sound", CHIP, rest::startSolo);
          }
        }
        if (!gen2)
          a.action(
              controls, "Rainbow", s.color == 0xfefefe ? a.MINT : a.CHIP, () -> set(c, 0xfefefe));
      }
      if (c.equals("sound")) {
        a.section(controls, "Sound");
        if (gen2 && draft == null) {
          audioSource(controls);
          if (s.volume == 0) hint(controls, "Volume is at zero. Raise it before playing sound.");
        }
        LinearLayout sounds = null;
        for (int i = 0; i < (gen2 ? Rest2.IDS.length : RestState.TRACK.length); i++) {
          if (i % 3 == 0) sounds = a.box(controls, true);
          int n = Rest2.trackAt(i);
          TextView b =
              a.action(sounds, Rest2.soundName(n), s.track == n ? a.MINT : a.CHIP, () -> set(c, n));
          b.setTextSize(14);
          b.setMinWidth(0);
        }
      }
    }
    if (draft == null && rest.busy) disable(controls);
  }

  boolean audioLinks() {
    return mixes().getBoolean("audioLinks", true);
  }

  void audioSource(LinearLayout parent) {
    boolean links = audioLinks();
    LinearLayout row = box(parent, true);
    for (boolean enabled : new boolean[] {true, false}) {
      action(
          row,
          enabled ? "Track links" : "Device only",
          enabled == links ? MINT : CHIP,
          () -> {
            rest.log.add(enabled ? "Track links enabled" : "Device-only sound");
            mixes().edit().putBoolean("audioLinks", enabled).apply();
            render();
          });
    }
    hint(
        parent,
        links
            ? "Rest may use Wi-Fi to fetch a missing track."
            : "Uses sounds already available on your Rest.");
  }

  void disable(android.view.View view) {
    view.setEnabled(false);
    if (view instanceof LinearLayout)
      for (int i = 0; i < ((LinearLayout) view).getChildCount(); i++)
        disable(((LinearLayout) view).getChildAt(i));
  }

  void slider(LinearLayout l, String c, String label, int value) {
    TextView title = a.label(l, label + " · " + Math.round(value / 2.55f) + "%", 16, a.INK);
    SeekBar bar = new SeekBar(a);
    bar.setMax(255);
    bar.setProgress(value);
    bar.setContentDescription(label);
    bar.setProgressTintList(ColorStateList.valueOf(a.GOLD));
    bar.setThumbTintList(ColorStateList.valueOf(a.MINT));
    l.addView(bar, -1, a.dp(52));
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          boolean moving;

          public void onStartTrackingTouch(SeekBar b) {
            moving = true;
          }

          public void onProgressChanged(SeekBar b, int n, boolean user) {
            title.setText(label + " · " + Math.round(n / 2.55f) + "%");
            if (user && draft != null) draft.change(c, n);
            else if (user && !moving) set(c, n);
          }

          public void onStopTrackingTouch(SeekBar b) {
            moving = false;
            if (draft == null) set(c, b.getProgress());
          }
        });
  }

  void set(String c, int n) {
    if (draft != null) {
      rest.log.add("Draft only · " + RestLog.action(c, n));
      draft.change(c, n);
      render();
      return;
    }
    if (rest.busy) {
      rest.log.add("Busy · skipped " + RestLog.action(c, n));
      return;
    }
    if (c.equals("sound")
        && n != 0
        && rest.second != null
        && rest.state != null
        && rest.state.volume > 128) {
      BluetoothGatt link = rest.gatt;
      rest.log.add("Confirm high volume · " + RestLog.action(c, n));
      new android.app.AlertDialog.Builder(this)
          .setTitle("Play at high volume?")
          .setMessage("Lower the volume first if the Rest is near a bed.")
          .setPositiveButton(
              "Play",
              (d, w) -> {
                if (link == rest.gatt) rest.write(c, n);
              })
          .setNegativeButton("Cancel", (d, w) -> rest.log.add("Playback cancelled"))
          .setOnCancelListener(d -> rest.log.add("Playback cancelled"))
          .show();
      return;
    }
    if (c.equals("volume") && n > 128) {
      rest.log.add("Confirm high volume · " + RestLog.action(c, n));
      new android.app.AlertDialog.Builder(this)
          .setTitle("Set volume to " + Math.round(n / 2.55f) + "%?")
          .setMessage("High volume can be loud near a bed.")
          .setPositiveButton("Set volume", (d, w) -> rest.write(c, n))
          .setNegativeButton(
              "Cancel",
              (d, w) -> {
                rest.log.add("Volume cancelled");
                render();
              })
          .setOnCancelListener(
              d -> {
                rest.log.add("Volume cancelled");
                render();
              })
          .show();
      return;
    }
    rest.write(c, n);
  }
}
