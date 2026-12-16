package com.fanpilot.control;

import android.Manifest.permission;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.os.*;
import java.security.SecureRandom;
import java.util.*;

class Radio {
  final MainActivity app;
  final android.content.Context context;
  final HomeState state;

  void notice(String text) {
    if (app != null) app.note(text);
    else state.prefs.edit().putString("lastError", text).apply();
  }

  final Handler h = new Handler(Looper.getMainLooper());
  final SecureRandom rng = new SecureRandom();

  static final class Frame {
    final byte[] bytes;
    final boolean service;

    final String target;
    final int command;
    int a, x, y;
    boolean track = true, preview;

    Frame(String key, byte[] bytes, String target, int command) {
      this.target = target;
      this.command = command;
      this.bytes = bytes;
      service = key.startsWith("S:");
    }
  }

  final ArrayDeque<Frame> queue = new ArrayDeque<>();
  BluetoothLeAdvertiser advertiser;
  AdvertiseCallback current;
  BluetoothLeScanner scanner;
  ScanCallback scan;
  int tx = rng.nextInt(256);

  Radio(android.content.Context c) {
    context = c;
    app = c instanceof MainActivity ? (MainActivity) c : null;
    state = new HomeState(c);
  }

  boolean ready(boolean listen) {
    String[] permissions = {
      permission.BLUETOOTH_CONNECT,
      listen ? permission.BLUETOOTH_SCAN : permission.BLUETOOTH_ADVERTISE
    };
    for (String p : permissions)
      if (context.checkSelfPermission(p) != 0) {
        if (app != null) app.requestPermissions(permissions, 1);
        return false;
      }
    BluetoothAdapter adapter = context.getSystemService(BluetoothManager.class).getAdapter();
    if (adapter == null || !adapter.isEnabled()) {
      notice("Turn on Bluetooth first");
      return false;
    }
    if (listen) scanner = adapter.getBluetoothLeScanner();
    else advertiser = adapter.getBluetoothLeAdvertiser();
    if (listen ? scanner == null : advertiser == null) {
      notice("Bluetooth feature unavailable");
      return false;
    }
    return true;
  }

  android.app.AlertDialog pairing;
  Runnable pairDone;
  boolean pairedBroadcast;

  void pair(String key, Runnable done) {
    pairing =
        new android.app.AlertDialog.Builder(app)
            .setTitle("Sending pairing signals…")
            .setMessage("Keep FanPilot open and watch the fixture.")
            .setCancelable(false)
            .show();
    pairedBroadcast = false;
    pairDone = done;
    send(key, 40, 0, 0, 0);
    if (current == null && queue.isEmpty()) clearPairing();
  }

  void clearPairing() {
    if (pairing != null) pairing.dismiss();
    pairing = null;
    pairDone = null;
  }

  void send(String key, int cmd, int a, int x, int y) {
    if (cmd == 9
        || cmd == 16
        || cmd == 17
        || cmd == 33
        || cmd == 35
        || cmd == 111
        || cmd >= 4 && cmd <= 7) LightFade.cancel(key);
    sendAs(key, key, cmd, a, x, y);
  }

  boolean previewIdle() {
    return current == null && queue.isEmpty() && testResult == null && pairDone == null;
  }

  boolean preview(String id, int pass, int x, int y) {
    if (!previewIdle()
        || context.checkSelfPermission(permission.BLUETOOTH_ADVERTISE) != 0
        || context.checkSelfPermission(permission.BLUETOOTH_CONNECT) != 0) return false;
    try {
      BluetoothAdapter adapter = context.getSystemService(BluetoothManager.class).getAdapter();
      if (adapter == null || !adapter.isEnabled()) return false;
      advertiser = adapter.getBluetoothLeAdvertiser();
      if (advertiser == null) return false;
      List<String> formats = Protocol.formats(id);
      String format = formats.get(pass % formats.size());
      Frame f =
          new Frame(format, Protocol.packet(format, ++tx, rng.nextInt(65526), 33, 0, x, y), id, 33);
      f.x = x;
      f.y = y;
      f.track = false;
      f.preview = true;
      transmit(f, f.bytes.length == 26);
      return true;
    } catch (Exception ignored) {
      // A preview is optional. The final send handles permissions and errors.
      return false;
    }
  }

  boolean hasCapacity(int frames) {
    return queue.size() + frames <= Math.max(18, state.names.getAll().size() * 12);
  }

  void sendAs(String key, String target, int cmd, int a, int x, int y) {
    try {
      if (!ready(false)) return;
      if (!hasCapacity(Protocol.formats(key).size())) {
        notice("Wait for pending commands");
        return;
      }
      List<Frame> packets = new ArrayList<>();
      for (String format : Protocol.formats(key)) {
        Frame f =
            new Frame(
                format,
                Protocol.packet(format, ++tx, rng.nextInt(65526), cmd, a, x, y),
                target,
                cmd);
        f.a = a;
        f.x = x;
        f.y = y;
        f.track = packets.isEmpty();
        packets.add(f);
      }
      queue.addAll(packets);
      next();
    } catch (Exception e) {
      notice("Unable to prepare Bluetooth command");
    }
  }

  // Preserve the handset's advertising data type as well as the packet contents.
  static AdvertiseData advertisement(byte[] b) {
    return advertisement(b, false);
  }

  static AdvertiseData advertisement(byte[] b, boolean service) {
    AdvertiseData.Builder data = new AdvertiseData.Builder();
    if (b.length == 29 || (b[0] == -16 && b[1] == -1)) {
      data.addManufacturerData(
          (b[0] & 255) | ((b[1] & 255) << 8), Arrays.copyOfRange(b, 2, b.length));
    } else if (service || (b[0] == -16 && b[1] == 8 && b[2] == 16 && b[3] == 0)) {
      data.addServiceData(
          ParcelUuid.fromString("000008f0-0000-1000-8000-00805f9b34fb"),
          Arrays.copyOfRange(b, 2, b.length));
    } else {
      for (int i = 0; i < 26; i += 2)
        data.addServiceUuid(
            ParcelUuid.fromString(
                String.format(
                    Locale.ROOT, "0000%02x%02x-0000-1000-8000-00805f9b34fb", b[i + 1], b[i])));
    }
    return data.build();
  }

  // Only one test packet can be in flight. Report the result of Android's
  // advertising callback, independently of the user's check of the lamp.
  java.util.function.Consumer<String> testResult;

  void test(String key, int direction, java.util.function.Consumer<String> result) {
    if (current != null || !queue.isEmpty() || testResult != null) {
      result.accept("Wait for the current broadcast to finish.");
      return;
    }
    try {
      if (!ready(false)) {
        result.accept("Check Bluetooth and Nearby devices permission.");
        return;
      }
      byte[] b = Remote.testPacket(key, ++tx, rng.nextInt(65526), direction);
      testResult = result;
      queue.add(new Frame(key, b, null, 0));
      next();
    } catch (Exception e) {
      testResult = null;
      result.accept("Could not prepare the Bluetooth test.");
    }
  }

  static String failure(int code) {
    switch (code) {
      case AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE:
        return "This signal is too large for this phone. Try the next format.";
      case AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED:
        return "Bluetooth advertising is unsupported on this phone.";
      case AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS:
        return "Bluetooth is busy. Wait and retry.";
      default:
        return "Android rejected the broadcast (" + code + ").";
    }
  }

  void next() {
    if (current != null || queue.isEmpty()) return;
    Frame b = queue.remove();
    transmit(b, b.bytes.length == 26);
  }

  // The reference 26-byte payload has three bytes of Flags before its AD field.
  // Android manages these flags for connectable advertising. A 29-byte handset
  // payload already fills the 31-byte legacy limit and has no flags.
  void started(Frame b) {}

  void transmit(Frame b, boolean flags) {
    AdvertiseData data = advertisement(b.bytes, b.service);
    AdvertiseSettings s =
        new AdvertiseSettings.Builder()
            .setAdvertiseMode(2)
            .setTxPowerLevel(3)
            .setConnectable(flags)
            .setTimeout(1000)
            .build();
    current =
        new AdvertiseCallback() {
          public void onStartSuccess(AdvertiseSettings settings) {
            if (this != current) return;
            started(b);
            if (b.target != null && b.track) state.apply(b.target, b.command, b.a, b.x, b.y, false);
            if (pairDone != null) pairedBroadcast = true;
            if (!b.preview && app != null)
              app.status.setText(
                  queue.isEmpty()
                      ? "Broadcast sent  ·  No live feedback"
                      : "Sending  ·  " + queue.size() + " commands left");
            h.postDelayed(() -> finish(this, null), b.preview ? 120 : 420);
          }

          public void onStartFailure(int code) {
            if (this == current) {
              if (flags && code == ADVERTISE_FAILED_DATA_TOO_LARGE) {
                current = null;
                transmit(b, false);
                return;
              }
              finish(this, failure(code));
            }
          }
        };
    AdvertiseCallback pending = current;
    h.postDelayed(
        () -> {
          if (current == pending) {
            finish(pending, "Android did not start the broadcast in time.");
          }
        },
        2500);
    try {
      start(s, data, current);
    } catch (Exception e) {
      finish(pending, "Check Bluetooth permissions and retry.");
    }
  }

  void start(AdvertiseSettings settings, AdvertiseData data, AdvertiseCallback callback) {
    advertiser.startAdvertising(settings, data, callback);
  }

  void finish(AdvertiseCallback cb, String error) {
    if (cb != current) return;
    try {
      advertiser.stopAdvertising(cb);
    } catch (Exception ignored) {
    }
    current = null;
    java.util.function.Consumer<String> result = testResult;
    testResult = null;
    if (result != null) result.accept(error);
    else if (error != null) notice(error);
    if (queue.isEmpty() && pairDone != null) {
      Runnable done = pairDone;
      clearPairing();
      if (pairedBroadcast) done.run();
      else notice("Pairing broadcasts failed. Check Bluetooth and retry.");
    }
    next();
  }

  android.app.AlertDialog discovery;
  final Set<String> detected = new LinkedHashSet<>();

  void listen() {
    listen(false, null);
  }

  void listen(boolean handset, String reference) {
    if (!ready(true)) return;
    stopScan();
    detected.clear();
    Remote remote = new Remote();
    discovery =
        new android.app.AlertDialog.Builder(app)
            .setTitle(handset ? "Learn from remote" : "Discover fixtures")
            .setMessage(
                handset
                    ? "Hold the remote near your phone. Press brightness up, release, then press"
                        + " brightness down. You can also use two different light buttons."
                        + " Listening for 30 seconds…"
                    : "On another phone, use FanLamp Pro to turn on each light. FanPilot will"
                        + " identify the commands automatically for 30 seconds. Idle lamps don’t"
                        + " broadcast.")
            .setNeutralButton(
                handset ? null : "Wall switch",
                (d, w) -> {
                  stopScan();
                  app.add();
                })
            .setPositiveButton(handset ? null : "Finish", (d, w) -> finishScan())
            .setNegativeButton("Cancel", (d, w) -> stopScan())
            .setOnCancelListener(d -> stopScan())
            .show();
    scan =
        new ScanCallback() {
          public void onScanResult(int type, ScanResult result) {
            if (this != scan || result.getScanRecord() == null) return;
            try {
              if (handset) {
                boolean waiting = remote.confirmed.isEmpty();
                remote.accept(result.getScanRecord().getBytes());
                if (waiting && !remote.confirmed.isEmpty()) {
                  discovery.setMessage("Two buttons detected. Checking for other formats…");
                  h.postDelayed(
                      () -> {
                        if (scan == this) {
                          stopScan();
                          app.beginTests(remote.confirmed, reference);
                        }
                      },
                      1100);
                } else if (waiting && !remote.first.isEmpty())
                  discovery.setMessage(
                      "First button detected. Press a different button on the same remote.");
                return;
              }
              if (collect(result.getScanRecord().getBytes())) {
                discovery.setMessage(
                    "Found "
                        + Protocol.discovered(detected).size()
                        + " new control signals. Use the other phone for any remaining lights, then"
                        + " tap Finish.");
              }
            } catch (Exception ignored) {
            }
          }

          public void onScanFailed(int error) {
            if (scan == this) {
              stopScan();
              notice("Scan failed (" + error + ")");
            }
          }
        };
    ScanCallback pending = scan;
    try {
      scanner.startScan(null, new ScanSettings.Builder().setScanMode(2).build(), scan);
    } catch (Exception e) {
      stopScan();
      notice("Couldn’t start Bluetooth scan");
      return;
    }
    h.postDelayed(
        () -> {
          if (scan != pending) return;
          if (!handset) {
            finishScan();
            return;
          }
          stopScan();
          if (!remote.confirmed.isEmpty()) app.beginTests(remote.confirmed, reference);
          else
            app.confirm(
                remote.first.isEmpty() ? "No compatible remote heard" : "Only one button detected",
                "Try two different buttons close to the phone. Infrared and non-Bluetooth remotes"
                    + " cannot be heard. You can still use automatic fixture pairing.",
                "Listen again",
                app::learnRemote);
        },
        30000);
  }

  boolean collect(byte[] bytes) throws Exception {
    Set<String> found = new LinkedHashSet<>();
    for (int i = 0; i + 26 <= bytes.length; i++) {
      if ((bytes[i] == -16 && bytes[i + 1] == 8) || (bytes[i] == 119 && bytes[i + 1] == -8)) {
        String k = Protocol.decode(Arrays.copyOfRange(bytes, i, i + 26));
        if (k != null && Remote.appFormat(k)) found.add(k);
      }
    }
    if (found.isEmpty() || detected.size() >= 128) return false;
    found.removeAll(app.knownSignals());
    return detected.addAll(found);
  }

  void finishScan() {
    stopScan();
    if (detected.isEmpty()) {
      app.confirm(
          "No new signals",
          "Idle lamps do not broadcast. You can pair automatically using the wall switch.",
          "Pair automatically",
          app::add);
    } else app.choose(detected);
  }

  void observe(String source, int button, long now) {
    state.observe(source, button, now);
    if (app != null) app.readEstimates();
  }

  void stopScan() {
    if (discovery != null) {
      discovery.dismiss();
      discovery = null;
    }
    if (scan != null) {
      try {
        scanner.stopScan(scan);
      } catch (Exception ignored) {
      }
      scan = null;
      app.status.setText("Bluetooth  ·  One-way control");
    }
  }

  void stop() {
    LightFade.stop(this);
    stopScan();
    clearPairing();
    queue.clear();
    if (current != null) finish(current, "Test interrupted. Keep FanPilot open and retry.");
    h.removeCallbacksAndMessages(null);
  }
}
