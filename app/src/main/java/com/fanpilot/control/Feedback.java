package com.fanpilot.control;

import static com.fanpilot.control.MainActivity.*;

import android.bluetooth.BluetoothManager;
import android.bluetooth.le.*;
import android.content.*;
import android.os.*;
import android.widget.*;

final class Feedback {
  final MainActivity ui;
  final String key;
  final Handler h = new Handler(Looper.getMainLooper());
  final String[] modes = {
    "Light · Off / On", "Brightness · 25% / 75%", "Fan · Speed 1 / Off", "Wall power"
  };
  FeedbackStudy study;
  final RestartComparison restarts = new RestartComparison();
  BluetoothLeScanner scanner;
  ScanCallback callback;
  Radio tx;
  int mode, trial;
  boolean waiting;
  String result, phase;
  long deadline;

  Feedback(MainActivity ui, String key) {
    this.ui = ui;
    this.key = key;
  }

  long now() {
    return SystemClock.elapsedRealtime();
  }

  void refresh() {
    ui.render();
    ui.scroll.scrollTo(0, 0);
  }

  void show() {
    ui.pageTitle("Device feedback", ui.title(key));
    LinearLayout card = ui.panel();
    if (study != null) {
      ui.section(card, modes[mode]);
      ui.status = ui.hint(card, "");
      update();
      if (waiting)
        ui.action(
            card,
            "Ready to switch on",
            ui.GOLD,
            () -> {
              if (!waiting || study == null) return;
              waiting = false;
              study.events[0] = now();
              stage("Switch on at the wall now", 10000, () -> complete());
              refresh();
            });
      ui.action(card, "Stop test", ui.CHIP, this::cancel);
      ui.hint(
          card,
          "Keep FanPilot open. Stopping leaves the last setting in place. Check the fixture when"
              + " done.");
    } else if (result != null) {
      ui.section(card, modes[mode]);
      ui.status = ui.hint(card, result);
      ui.status.setTextIsSelectable(true);
      if (mode == 3) {
        ui.hint(
            card,
            "Switch off at the wall before repeating. Only the last three completed runs count.");
        ui.action(card, "Repeat power-up", ui.CHIP, () -> request(3));
      }
      ui.action(
          card,
          "Copy report",
          ui.GOLD,
          () -> {
            ui.getSystemService(ClipboardManager.class)
                .setPrimaryClip(
                    ClipData.newPlainText(
                        "FanPilot", "FanPilot 2.17 · " + modes[mode] + "\n" + result));
            Toast.makeText(ui, "Report copied", Toast.LENGTH_SHORT).show();
          });
      ui.small(
          card,
          "Choose another test",
          () -> {
            result = null;
            refresh();
          });
    } else {
      ui.section(card, "Listen for Bluetooth replies");
      ui.status =
          ui.hint(
              card,
              "Stay near the fixture. Leave remotes idle and avoid scheduled changes. Each test"
                  + " starts with 15 seconds of quiet listening.");
      ui.section(card, "Run two cycles");
      ui.hint(
          card,
          "Each button starts a 30-second test. The final setting stays in place. Turn the light on"
              + " before testing brightness.");
      for (int i = 0; i < 3; i++) {
        int m = i;
        ui.action(card, modes[i], i == 0 ? ui.GOLD : ui.CHIP, () -> request(m));
      }
      ui.hint(card, "The fan test starts the blades twice. Check that they stop afterward.");
      card = ui.panel();
      ui.section(card, "Wall power");
      ui.hint(
          card,
          "Switch off at the wall. Keep it off through 15 seconds of listening and a 10-second"
              + " control. Wait for the prompt to restore power. This test sends no commands.");
      ui.action(card, "Listen for power-up", ui.CHIP, () -> request(3));
      ui.hint(
          card,
          "Repeat three times here. Leaving diagnostics clears the comparison. Reports omit device"
              + " addresses and raw signals.");
    }
    if (study == null) ui.small(ui.root, "Back to settings", () -> ui.go(SETTINGS));
  }

  void request(int m) {
    ui.withBluetooth(
        true,
        () -> {
          if (m == 3) start(m);
          else ui.withBluetooth(false, () -> start(m));
        });
  }

  void start(int m) {
    if (ui.feedback != this || study != null || ui.isFinishing() || !ui.isStarted) return;
    if (ui.radio.current != null || ui.radio.scan != null || !ui.radio.queue.isEmpty()) {
      ui.note("Wait for Bluetooth to finish and retry.");
      return;
    }
    mode = m;
    trial = 0;
    waiting = false;
    study = new FeedbackStudy(now(), m == 3);
    study.compareRestarts = m == 3;
    scanner = ui.radio.scanner;
    callback =
        new ScanCallback() {
          public void onScanFailed(int code) {
            if (callback == this) finish("Scan failed (" + code + "). Wait a minute and retry.");
          }

          public void onScanResult(int type, ScanResult r) {
            if (callback != this || r.getScanRecord() == null) return;
            try {
              study.accept(
                  r.getTimestampNanos() / 1000000L,
                  r.getDevice().getAddress(),
                  r.getScanRecord().getBytes(),
                  r.isConnectable(),
                  r.getRssi());
            } catch (SecurityException e) {
              finish("Bluetooth permission lost.");
            }
          }
        };
    tx =
        new Radio(ui.getApplicationContext()) {
          @Override
          void notice(String error) {
            if (Feedback.this.tx == this) Feedback.this.finish("Test interrupted · " + error);
          }

          @Override
          void transmit(Frame b, boolean flags) {
            study.sent.add(b.bytes);
            super.transmit(b, flags);
          }

          @Override
          void started(Frame b) {
            if (!b.track || Feedback.this.tx != this) return;
            study.events[trial] = now();
            if (mode == 1)
              ui.prefs
                  .edit()
                  .remove(key + "Brightness8")
                  .putInt(key + "Brightness", trial % 2 == 0 ? 25 : 75)
                  .remove(key + "scene")
                  .apply();
            stage(
                "Listening · " + (trial + 1) + " of 4",
                trial == 3 ? 3500 : trial % 2 == 0 ? 4200 : 4900,
                () -> {
                  if (current != null || !queue.isEmpty()) {
                    Feedback.this.finish("Broadcast took too long. Retry.");
                    return;
                  }
                  if (++trial == 4) complete();
                  else sendTrial();
                });
          }
        };
    try {
      scanner.startScan(
          null,
          new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
          callback);
    } catch (RuntimeException e) {
      finish("Could not start Bluetooth scan.");
      return;
    }
    ui.scroll.setKeepScreenOn(true);
    stage(
        "Quiet listening",
        FeedbackStudy.BASELINE,
        () -> {
          if (mode != 3) {
            sendTrial();
            return;
          }
          stage(
              "Keep power off · control",
              10000,
              () -> {
                waiting = true;
                stage("Tap just before switching on", 60000, this::cancel);
                refresh();
              });
        });
    refresh();
    tick();
  }

  void sendTrial() {
    boolean a = trial % 2 == 0;
    phase = "Sending · " + (trial + 1) + " of 4";
    deadline = now() + 5000;
    if (mode == 0) tx.send(key, a ? 17 : 16, 0, 0, 0);
    else if (mode == 1) {
      int w = ui.prefs.getInt(key + "Warmth", 50);
      float b = 2.55f * (a ? 25 : 75);
      tx.send(key, 33, 0, Math.round(b * (100 - w) / 100), Math.round(b * w / 100));
    } else tx.send(key, 49, ui.maxSpeed(key) == 6 ? 32 : 0, a ? 1 : 0, 0);
    if (tx != null && tx.current == null) finish("Could not send the test.");
  }

  Runnable next;

  void stage(String name, int duration, Runnable action) {
    if (next != null) h.removeCallbacks(next);
    phase = name;
    deadline = now() + duration;
    next = action;
    h.postDelayed(next, duration);
  }

  void update() {
    ui.status.setText(
        phase
            + " · "
            + Math.max(0, (deadline - now() + 999) / 1000)
            + "s\n"
            + study.packets
            + " packets compared");
  }

  boolean enabled() {
    try {
      return ui.getSystemService(BluetoothManager.class).getAdapter().isEnabled();
    } catch (RuntimeException e) {
      return false;
    }
  }

  void tick() {
    if (study == null) return;
    if (!enabled()) {
      finish("Bluetooth unavailable. Test interrupted.");
      return;
    }
    update();
    h.postDelayed(this::tick, 250);
  }

  void complete() {
    if (!enabled()) {
      finish("Bluetooth unavailable. Test interrupted.");
      return;
    }
    String summary = mode == 3 ? restarts.add(study) + "\n\n" : restarts.compareCommand(study);
    finish(summary + study.report());
  }

  void cancel() {
    if (study != null) finish("Test stopped. Check the last setting on the fixture.");
  }

  void finish(String message) {
    if (study == null) return;
    h.removeCallbacksAndMessages(null);
    ScanCallback cb = callback;
    callback = null;
    try {
      scanner.stopScan(cb);
    } catch (RuntimeException ignored) {
    }
    Radio old = tx;
    tx = null;
    old.stop();
    study = null;
    waiting = false;
    result = message;
    ui.scroll.setKeepScreenOn(false);
    refresh();
  }
}
