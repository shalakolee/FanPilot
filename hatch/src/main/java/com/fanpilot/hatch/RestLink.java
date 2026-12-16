package com.fanpilot.hatch;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.os.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class RestLink {
  static UUID uuid(String prefix) {
    return UUID.fromString(prefix + "-5efd-47eb-9c1a-de53f7a2b232");
  }

  static final UUID INFO = uuid("02260001"),
      CONTROL = uuid("02240001"),
      FEEDBACK = uuid("02260002"),
      TX = uuid("02240002");
  final android.content.Context app;
  final RestLog log;
  final RestMessages messages = new RestMessages();

  String incoming(org.json.JSONObject obj, String source) {
    if (!log.enabled()) return "";
    messages.capture(obj, source);
    String summary = RestLog.summary(obj);
    if (!RestMessages.other(obj)) return summary;
    return RestMessages.shape(obj) + (summary.startsWith("other JSON") ? "" : " · " + summary);
  }

  int requestNumber, parts;
  String command = "";

  String logReport() {
    return log.report()
        + "\nNow · "
        + (awaitingRange
            ? "waiting for range"
            : retrying
                ? "retry scheduled"
                : state != null ? "connected" : gatt != null ? "connecting" : "disconnected")
        + " · Return mode "
        + (staying() ? "on" : "off")
        + " · "
        + (visible ? "foreground" : "background")
        + "\n"
        + (second == null ? "" : versionReport(false) + "\n")
        + presetCounts();
  }

  HatchActivity screen;
  BluetoothLeScanner scanner;

  boolean staying() {
    return RestSession.current == this;
  }

  void refresh() {
    if (visible && screen != null) screen.render();
  }

  private boolean audioLinks() {
    return app.getSharedPreferences("localMixes", 0).getBoolean("audioLinks", true);
  }

  final Handler h = new Handler(Looper.getMainLooper());
  final Map<String, BluetoothDevice> found = new LinkedHashMap<>();
  BluetoothGatt gatt;
  BluetoothGattCharacteristic feedback, tx, uart;
  boolean adjust, skipVersions, readPending, skipInventory;
  String inventoryStatus = "Listening for a preset list";

  // Read only when the JSON characteristic advertises GATT read access.
  // Keep this snapshot separate from the notification stream and command acknowledgments.
  void readInventory() {
    log.add("Check for preset list");
    if (second == null || gatt == null || feedback == null || busy) return;
    if ((feedback.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) == 0
        || skipInventory) {
      inventoryStatus = "Listening for a list · Direct read unavailable";
      refresh();
      return;
    }
    try {
      if (gatt.readCharacteristic(feedback)) {
        readPending = true;
        inventoryStatus = "Checking for presets…";
        waiting("Reading device presets…");
        return;
      }
    } catch (RuntimeException ignored) {
    }
    inventoryStatus = "Read unavailable · Listening for a list";
    refresh();
  }

  int directReads, unparsedReads;

  String presetReport() {
    return "Rest Remote 0.23 · Preset check\n" + presetCounts();
  }

  String presetCounts() {
    return "Direct reads · "
        + directReads
        + " · Unparsed "
        + unparsedReads
        + "\nJSON replies · "
        + jsonCount
        + " · Text packets "
        + (uartEnabled ? Integer.toString(uartCount) : "Unavailable")
        + "\nResult replies · "
        + reports.acknowledgments
        + " · Other objects "
        + reports.other
        + "\nShadow deltas within other · "
        + reports.shadowDeltas
        + "\nReported state · "
        + reports.reported
        + " · Playback "
        + reports.count
        + "\nID lists · "
        + reports.lists
        + " · Listed IDs "
        + reports.listed()
        + "\nRoutine lists · "
        + reports.definitions
        + " · Readable steps "
        + reports.library.readable
        + "/"
        + reports.library.steps
        + "\nComplete live steps · "
        + reports.complete;
  }

  boolean snapshot(byte[] bytes) {
    directReads++;
    unparsedReads++;
    if (bytes == null || bytes.length == 0 || bytes.length > 65536) return false;
    org.json.JSONObject obj = new Rest2().receive(bytes);
    if (obj == null)
      try {
        String text = new String(bytes, StandardCharsets.UTF_8).trim();
        if (!text.startsWith("{") || !text.endsWith("}")) return false;
        obj = new org.json.JSONObject(text);
      } catch (org.json.JSONException invalid) {
        return false;
      }
    unparsedReads--;
    log.add("Read reply · " + incoming(obj, "Read"));
    return observe(obj);
  }

  BluetoothGattCharacteristic reading;
  static final UUID[] revisionIds = {Rest2.FIRMWARE, Rest2.HARDWARE, Rest2.SOFTWARE};
  static final String[] revisionNames = {"Firmware", "Hardware", "Software"};
  final String[] revisions = new String[3];
  final String[] availability = new String[3];
  int nextRevision;

  String versionReport(boolean local) {
    StringBuilder out = new StringBuilder("Rest 2nd Gen · Bluetooth device information");
    for (int i = 0; i < revisionIds.length; i++) {
      String v = revisions[i];
      String status = availability[i];
      if (v != null) status = local ? v : "Available on phone";
      if (status == null) status = skipVersions ? "Skipped after timeout" : "Not checked";
      out.append("\n").append(revisionNames[i]).append(" · ").append(status);
    }
    return out.toString();
  }

  void prepare(BluetoothGatt g) {
    BluetoothGattService info = g.getService(Rest2.DIS);
    while (nextRevision < revisionIds.length && !skipVersions) {
      int i = nextRevision++;
      BluetoothGattCharacteristic c = info == null ? null : info.getCharacteristic(revisionIds[i]);
      if (c == null) {
        availability[i] = "Not exposed";
        continue;
      }
      if ((c.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) == 0) {
        availability[i] = "Not readable";
        continue;
      }
      try {
        if (g.readCharacteristic(c)) {
          reading = c;
          availability[i] = "Reading";
          return;
        }
      } catch (RuntimeException ignored) {
      }
      availability[i] = "Read unavailable";
    }
    subscribe(g);
  }

  void acceptRevision(UUID id, byte[] bytes, int status) {
    int i = Arrays.asList(revisionIds).indexOf(id);
    if (i < 0) return;
    revisions[i] = status == 0 ? revision(bytes) : null;
    availability[i] =
        status != 0
            ? "Read failed (" + status + ")"
            : revisions[i] == null ? "Unrecognized format" : "Available";
    log.add(revisionNames[i] + " revision · " + availability[i]);
  }

  static String revision(byte[] data) {
    if (data == null || data.length > 64) return null;
    String version = new String(data, StandardCharsets.UTF_8).trim();
    return version.matches("[a-zA-Z0-9 ._+/-]{1,48}") ? version : null;
  }

  boolean uartEnabled, uartPending, skipUart;
  RestText textStream = new RestText();
  int uartCount, jsonCount;
  RestReports reports = new RestReports();

  ScanCallback scan;
  RestState state;
  boolean busy;
  Rest2 second;
  final ArrayDeque<byte[]> writes = new ArrayDeque<>();
  LightTrial trial;
  String lastPlayback;
  RestPreset pendingPreset;
  String pending;
  int pendingValue;
  boolean sentLast;
  String reply;
  final Runnable noReply = () -> complete(null);

  void markOff(long now) {
    if (trial == null || !trial.ended.isEmpty()) return;
    trial.markedOff = true;
    log.add("User marked light off at " + trial.seconds(now) + "s");
    trial.ended = "Off at " + trial.seconds(now) + "s";
    if (state != null && second != null) state.lightWentOut();
  }

  void complete(String result) {
    if (pending == null) return;
    log.add(
        command
            + (result == null
                ? "No reply in 2s"
                : "OK".equalsIgnoreCase(result) ? "Acknowledged" : "Declined"));
    h.removeCallbacks(noReply);
    h.removeCallbacks(timeout);
    if ("OK".equalsIgnoreCase(result)) {
      if ("nightlight".equals(pending)) {
        // A result alone cannot update the independent playback estimate.
        log.add(command + "Nightlight test acknowledged · verify on device");
      } else if (pendingPreset != null) state = pendingPreset.state();
      else if ("routine".equals(pending)) {
        state.on = true;
        adjust = true;
      } else {
        int level = state.level;
        state.change(pending, pendingValue);
        if (!adjust && "light".equals(pending) && pendingValue > 0 && state.color == 0)
          state.color = 0xffaa55;
        if (adjust && "color".equals(pending)) state.level = level;
      }
      if ("liveEdit".equals(pending)) adjust = true;
      else if (pendingPreset != null || "power".equals(pending)) adjust = false;
      if (trial != null && trial.markedOff) state.lightWentOut();
      message = "Request acknowledged · Playback unverified";
    } else if (result == null) {
      message = "Sent · No confirmation from Rest";
    } else {
      message = "Rest declined this request";
    }
    if (trial != null)
      trial.result =
          result == null
              ? "No acknowledgment"
              : "OK".equalsIgnoreCase(result) ? "Acknowledged" : "Declined";
    reports.flush(state);
    if (soloMode && "solo".equals(pending)) {
      if (!"OK".equalsIgnoreCase(result) || state.track != 0 || adjust) exitSolo();
      else soloReady = SystemClock.elapsedRealtime() + 2200;
    }
    pendingPreset = null;
    pending = null;
    busy = false;
    refresh();
  }

  final Runnable timeout = () -> lost("Bluetooth timed out");
  final Handler lifecycle = new Handler(Looper.getMainLooper());
  BluetoothDevice target;
  boolean visible, retrying, awaitingRange;
  int retries;
  String lastDrop = "";
  final Runnable stable = () -> retries = 0;
  final Runnable retry =
      () -> {
        if ((visible || staying()) && target != null && retrying) {
          if (staying()) waitForRange();
          else {
            retries++;
            open();
          }
        }
      };
  final Runnable release = this::releaseWhenAway;

  private void releaseWhenAway() {
    if (!visible && !staying() && target != null) {
      this.log.add("Background hold expired");
      resetLink();
      retrying = true;
      message = "Paused while away";
    }
  }

  void resume() {
    log.add("Plugin visible");
    visible = true;
    lifecycle.removeCallbacks(release);
    if (!staying() && retrying && target != null && gatt == null) {
      lifecycle.removeCallbacks(retry);
      open();
    }
  }

  void pause() {
    exitSolo();
    log.add(staying() ? "Background · return mode on" : "Background · normal hold");
    visible = false;
    if (staying()) return;
    lifecycle.removeCallbacks(retry);
    if (scan != null) {
      stopScan();
      h.removeCallbacksAndMessages(null);
      message = "Scan stopped";
    }
    lifecycle.removeCallbacks(release);
    if (target != null)
      lifecycle.postDelayed(release, second != null && state != null ? HOLD_MS : 60000);
  }

  static final int HOLD_MS = 15 * 60 * 1000;

  private android.content.SharedPreferences remembered() {
    return app.getSharedPreferences("lastRest", 0);
  }

  // The v0.15–16 shortcut remains first until a different device is verified.
  List<String> savedDevices() {
    android.content.SharedPreferences prefs = remembered();
    List<String> devices = new ArrayList<>();
    String recent = prefs.getString("address", null);
    if (recent != null && BluetoothAdapter.checkBluetoothAddress(recent)) devices.add(recent);
    for (String id : prefs.getStringSet("devices", Collections.emptySet()))
      if (id != null && BluetoothAdapter.checkBluetoothAddress(id) && !devices.contains(id))
        devices.add(id);
    return devices;
  }

  String lastAddress() {
    List<String> devices = savedDevices();
    return devices.isEmpty() ? null : devices.get(0);
  }

  String deviceLabel(String address) {
    return remembered()
        .getString("name." + address, "Rest · " + address.substring(address.length() - 8));
  }

  String preferred() {
    String address = remembered().getString("preferred", null);
    return savedDevices().contains(address) ? address : null;
  }

  void setPreferred(String address, boolean enabled) {
    if (!savedDevices().contains(address)) return;
    if (enabled) remembered().edit().putString("preferred", address).apply();
    else if (address.equals(preferred())) remembered().edit().remove("preferred").apply();
    refresh();
  }

  void configure(String address, String label, boolean automatic) {
    if (!savedDevices().contains(address)) return;
    android.content.SharedPreferences.Editor edit = remembered().edit();
    String name = label.trim();
    if (name.isEmpty()) edit.remove("name." + address);
    else edit.putString("name." + address, name);
    if (automatic) edit.putString("preferred", address);
    else if (address.equals(preferred())) edit.remove("preferred");
    edit.apply();
    refresh();
  }

  void forget(String address) {
    List<String> devices = savedDevices();
    if (!devices.remove(address)) return;
    android.content.SharedPreferences.Editor edit =
        remembered()
            .edit()
            .remove("name." + address)
            .putStringSet("devices", new HashSet<>(devices));
    if (devices.isEmpty()) edit.remove("address");
    else edit.putString("address", devices.get(0));
    if (address.equals(preferred())) edit.remove("preferred");
    edit.apply();
    found.remove(address);
    refresh();
  }

  void ready() {
    log.add(second == null ? "Original Rest ready" : "Rest 2 ready · notifications enabled");
    if (target != null && gatt != null && (second != null || state != null)) {
      String address = target.getAddress();
      Set<String> ids = new HashSet<>(savedDevices());
      ids.add(address);
      remembered().edit().putStringSet("devices", ids).putString("address", address).apply();
    }
    if (!lifecycle.hasCallbacks(stable)) lifecycle.postDelayed(stable, 30000);
  }

  void lost(String reason) {
    log.add(
        "Link lost · "
            + (reason.equals("Bluetooth timed out") ? "timeout" : "connection failed")
            + (pending == null ? "" : " · pending command discarded"));
    if (readPending) skipInventory = true;
    if (uartPending) skipUart = true;
    if (reading != null) skipVersions = true;
    lastDrop = reason;
    resetLink();
    if (staying() && target != null) {
      retrying = true;
      message = "Waiting for Rest to come back in range…";
      log.add("Retry in " + (retries == 0 ? "1.5" : "60") + "s");
      lifecycle.postDelayed(retry, retries == 0 ? 1500 : 60000);
      retries = 1;
    } else if (target == null || retries >= 3) {
      RestSession.disable(this);
      target = null;
      message = reason + " · Try a saved device again";
    } else {
      retrying = true;
      message = reason + " · Reconnecting " + (retries + 1) + "/3";
      if (visible) lifecycle.postDelayed(retry, 1500L << retries);
    }
    refresh();
  }

  void nextPart() {
    try {
      byte[] bytes = writes.remove();
      sentLast = writes.isEmpty();
      tx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
      tx.setValue(bytes);
      if (!gatt.writeCharacteristic(tx)) error("Rest did not accept a Bluetooth write.");
    } catch (RuntimeException e) {
      error("Bluetooth unavailable.");
    }
  }

  // Android serializes descriptor writes. The optional text channel is enabled
  // only after the required JSON channel has acknowledged its subscription.
  boolean startUart(BluetoothGatt g) {
    if (skipUart
        || uart == null
        || (uart.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0) return false;
    try {
      BluetoothGattDescriptor d = uart.getDescriptor(Rest2.CCC);
      if (d == null || !g.setCharacteristicNotification(uart, true)) return false;
      d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
      uartPending = g.writeDescriptor(d);
      return uartPending;
    } catch (RuntimeException unavailable) {
      return false;
    }
  }

  void subscribe(BluetoothGatt g) {
    BluetoothGattDescriptor descriptor = feedback.getDescriptor(Rest2.CCC);
    try {
      if (descriptor == null || !g.setCharacteristicNotification(feedback, true)) {
        error("Rest notifications unavailable.");
        return;
      }
      descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
      if (!g.writeDescriptor(descriptor)) error("Could not enable Rest replies.");
    } catch (RuntimeException e) {
      error("Bluetooth unavailable.");
    }
  }

  String message = "Find your Rest nearby";

  RestLink(HatchActivity app) {
    this.app = app.getApplicationContext();
    log = new RestLog(this.app);
    log.add("New plugin session");
  }

  void stopScan() {
    if (scan != null) log.add("Scan ended · matches=" + found.size());
    if (scan != null)
      try {
        scanner.stopScan(scan);
      } catch (RuntimeException ignored) {
      }
    scan = null;
  }

  void close() {
    if (gatt != null || target != null) log.add("Closing session");
    RestSession.disable(this);
    lifecycle.removeCallbacksAndMessages(null);
    target = null;
    retries = 0;
    lastDrop = "";
    skipUart = false;
    skipVersions = false;
    skipInventory = false;
    resetLink();
  }

  void resetLink() {
    exitSolo();
    command = "";
    parts = 0;
    lifecycle.removeCallbacks(stable);
    lifecycle.removeCallbacks(retry);
    retrying = false;
    awaitingRange = false;
    if (trial != null && trial.ended.isEmpty())
      trial.ended = "Link closed at " + trial.seconds(SystemClock.elapsedRealtime()) + "s";
    h.removeCallbacksAndMessages(null);
    stopScan();
    found.clear();
    BluetoothGatt old = gatt;
    gatt = null;
    second = null;
    adjust = false;
    reading = null;
    nextRevision = 0;
    Arrays.fill(revisions, null);
    Arrays.fill(availability, null);
    uart = null;
    textStream = new RestText();
    directReads = unparsedReads = 0;
    uartCount = jsonCount = 0;
    uartPending = uartEnabled = false;
    reports = new RestReports();
    readPending = false;
    inventoryStatus = "Listening for a preset list";
    lastPlayback = null;
    pendingPreset = null;
    pending = null;
    writes.clear();
    reply = null;
    feedback = null;
    tx = null;
    state = null;
    busy = false;
    if (old != null)
      try {
        old.close();
      } catch (RuntimeException ignored) {
      }
    message = "Disconnected";
  }

  void error(String msg) {
    log.add("Error · " + msg);
    close();
    message = msg;
    refresh();
  }

  void scan() {
    log.add("Scan started");
    close();
    scan =
        new ScanCallback() {
          public void onScanResult(int type, ScanResult r) {
            if (scan != this) return;
            BluetoothDevice d = r.getDevice();
            if (found.put(d.getAddress(), d) == null) refresh();
          }

          public void onScanFailed(int code) {
            if (scan == this) error("Scan failed. Check Bluetooth and retry.");
          }
        };
    try {
      message = "Looking for a Rest…";
      scanner.startScan(
          Arrays.asList(
              new ScanFilter.Builder().setServiceUuid(new ParcelUuid(Rest2.SERVICE)).build(),
              new ScanFilter.Builder().setManufacturerData(1076, new byte[0]).build(),
              new ScanFilter.Builder().setServiceUuid(new ParcelUuid(INFO)).build()),
          new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
          scan);
      ScanCallback started = scan;
      h.postDelayed(
          () -> {
            if (scan != started) return;
            stopScan();
            message =
                found.isEmpty()
                    ? "No Rest found. Check that your Rest is available over Bluetooth."
                    : "Select your device.";
            refresh();
          },
          12000);
      refresh();
    } catch (RuntimeException e) {
      error("Could not scan. Check Nearby devices permission.");
    }
  }

  void waiting(String msg) {
    message = msg;
    busy = true;
    h.removeCallbacks(timeout);
    h.postDelayed(timeout, 12000);
    refresh();
  }

  void connect(BluetoothDevice d) {
    close();
    trial = null;
    target = d;
    open();
  }

  void waitForRange() {
    log.add("Android autoConnect requested");
    if (!staying() || target == null || gatt != null) return;
    retrying = false;
    awaitingRange = true;
    busy = true;
    message = "Waiting for Rest to come back in range…";
    try {
      // Android autoConnect waits for this peripheral. No operation timeout until connected.
      gatt = target.connectGatt(app, true, callbacks, BluetoothDevice.TRANSPORT_LE);
      if (gatt == null) lost("Could not wait for Rest");
      else refresh();
    } catch (SecurityException denied) {
      error("Allow Nearby devices and reconnect.");
    } catch (RuntimeException unavailable) {
      lost("Bluetooth unavailable");
    }
  }

  void open() {
    log.add("Direct connection · retry=" + retries);
    retrying = false;
    try {
      gatt = target.connectGatt(app, false, callbacks, BluetoothDevice.TRANSPORT_LE);
      if (gatt == null) lost("Unable to connect");
      else waiting("Connecting and checking device…");
    } catch (RuntimeException e) {
      error("Bluetooth unavailable.");
    }
  }

  void read() {
    if (gatt == null || feedback == null) return;
    waiting("Reading device…");
    try {
      if (!gatt.readCharacteristic(feedback)) error("Could not read device.");
    } catch (RuntimeException e) {
      error("Bluetooth unavailable.");
    }
  }

  boolean soloMode;
  long soloReady;
  RestPreset queuedLight;
  final Runnable applyLight = this::flushLight;

  void exitSolo() {
    if (soloMode) log.add("Light-only mode ended");
    soloMode = false;
    soloReady = 0;
    queuedLight = null;
    h.removeCallbacks(applyLight);
  }

  void startSolo() {
    if (!visible || second == null || state == null || adjust || busy || gatt == null) return;
    soloMode = true;
    queueLight(queuedLight == null ? RestPreset.lightOnly(state) : queuedLight);
  }

  void queueLight(RestPreset next) {
    queuedLight = next;
    h.removeCallbacks(applyLight);
    long wait = soloReady - SystemClock.elapsedRealtime();
    if (wait <= 0) {
      flushLight();
      return;
    }
    log.add("Light-only · latest selection queued for " + wait + " ms");
    h.postDelayed(applyLight, wait);
    refresh();
  }

  void flushLight() {
    RestPreset next = queuedLight;
    queuedLight = null;
    if (next == null
        || !soloMode
        || !visible
        || adjust
        || busy
        || second == null
        || gatt == null
        || state == null) return;
    send("solo", 0, next, 0);
  }

  void applyPreset(RestPreset preset) {
    if (second != null && preset != null) send("preset", 0, preset, 0);
  }

  void write(String control, int value) {
    if (soloMode
        && !adjust
        && !busy
        && state != null
        && second != null
        && gatt != null
        && ("light".equals(control) || "color".equals(control))) {
      log.add("Light-only · " + RestLog.action(control, value));
      RestState next =
          queuedLight == null ? RestPreset.lightOnly(state).state() : queuedLight.state();
      next.change(control, value);
      if (next.level == 0) {
        send("power", 0, null, 0);
      } else queueLight(RestPreset.lightOnly(next));
      return;
    }
    send(control, value, null, 0);
  }

  void playRoutine(long id) {
    if (second != null && reports.routines.contains(id)) send("routine", 0, null, id);
  }

  boolean canEdit(RestReports session, RestStep base) {
    return reports == session
        && base != null
        && base.same(reports.active)
        && SystemClock.elapsedRealtime() - reports.active.received < 120000
        && !busy
        && gatt != null
        && second != null
        && state != null;
  }

  boolean editCurrent(RestReports session, RestStep base, RestPreset edit) {
    if (!canEdit(session, base)) return false;
    if (edit.color == base.mix.color
        && edit.level == base.mix.level
        && edit.track == base.mix.track
        && edit.volume == base.mix.volume) return false;
    send("liveEdit", 0, edit, 0);
    return true;
  }

  private void send(String control, int value, RestPreset preset, long routineId) {
    String tag = "#" + (++requestNumber) + " ";
    log.add(tag + "Action · " + RestLog.action(control, value));
    if (busy || state == null || gatt == null) {
      log.add(tag + (busy ? "Blocked · busy" : "Blocked · disconnected"));
      return;
    }
    if (!"solo".equals(control)) exitSolo();
    command = tag;
    boolean lightOnly = second != null && "power".equals(control) && value == 1;
    trial =
        lightOnly || "timed".equals(control) ? new LightTrial(SystemClock.elapsedRealtime()) : null;
    if (trial != null) trial.lightOnly = lightOnly;
    if (second != null) {
      try {
        org.json.JSONObject request =
            "liveEdit".equals(control)
                ? reports.active.changes(preset, audioLinks())
                : routineId > 0
                    ? reports.play(routineId)
                    : preset == null
                        ? Rest2.change(state, control, value, adjust, audioLinks())
                        : preset.request(audioLinks());
        writes.addAll(Rest2.packets(request));
        parts = writes.size();
        log.add(command + "TX queued · " + parts + " packets · " + RestLog.summary(request));
        reports.active = null;
        pendingPreset = preset;
        pending = control;
        pendingValue = value;
        reply = null;
        sentLast = false;
        waiting("Sending to Rest…");
        nextPart();
      } catch (Exception e) {
        error("Could not prepare Rest settings.");
      }
      return;
    }
    byte[] bytes = state.command(control, value).getBytes(StandardCharsets.US_ASCII);
    log.add(command + "TX original · " + new String(bytes, StandardCharsets.US_ASCII));
    waiting("Sending and checking…");
    try {
      tx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
      tx.setValue(bytes);
      if (!gatt.writeCharacteristic(tx)) error("Write rejected. Reconnect and retry.");
    } catch (RuntimeException e) {
      error("Bluetooth unavailable.");
    }
  }

  // Keep no raw text. A UART line cannot acknowledge a JSON write.
  void receiveText(byte[] data) {
    if (data.length == 0 || data.length > 4096) return;
    uartCount++;
    textStream.feed(
        data,
        SystemClock.elapsedRealtime(),
        obj -> {
          log.add("RX text · " + incoming(obj, "Text"));
          observe(obj);
        });
  }

  boolean observe(org.json.JSONObject obj) {
    if (obj == null) return false;
    if (trial != null) trial.observe(obj, SystemClock.elapsedRealtime());
    boolean list = reports.inventory(obj);
    if (reports.accept(obj, busy ? null : state) || list) {
      String mode = Rest2.playbackReport(obj);
      if (mode != null) {
        lastPlayback = mode;
        String playing =
            obj.optJSONObject("state")
                .optJSONObject("reported")
                .optJSONObject("current")
                .optString("playing");
        if ("routine".equals(playing) || "remote".equals(playing) || "none".equals(playing))
          adjust = "routine".equals(playing);
        if (adjust || "none".equals(playing)) exitSolo();
      }
      if (soloMode && !busy && state != null && state.track != 0) exitSolo();
      if (!busy && screen != null && screen.draft == null) refresh();
    }
    return list;
  }

  void receiveJson(byte[] packet) {
    org.json.JSONObject obj = second.receive(packet);
    if (obj == null) return;
    jsonCount++;
    log.add(
        (pending != null
                    && sentLast
                    && obj.has("result")
                    && !obj.has("wifiStatus")
                    && !obj.has("iotStatus")
                ? command
                : "")
            + "RX JSON · "
            + incoming(obj, "JSON"));
    observe(obj);
    if (pending == null
        || !sentLast
        || !obj.has("result")
        || obj.has("wifiStatus")
        || obj.has("iotStatus")) return;
    reply = obj.optString("result");
    if (h.hasCallbacks(noReply)) complete(reply);
  }

  final BluetoothGattCallback callbacks =
      new BluetoothGattCallback() {
        public void onConnectionStateChange(BluetoothGatt g, int status, int next) {
          h.post(
              () -> {
                if (g != gatt) return;
                log.add("Connection status=" + status + " state=" + next);
                if (status != 0 || next != BluetoothProfile.STATE_CONNECTED) {
                  lost("Bluetooth disconnected · status " + status);
                  return;
                }
                try {
                  if (awaitingRange) {
                    awaitingRange = false;
                    waiting("Rest is nearby · Checking device…");
                  }
                  if (!g.discoverServices()) lost("Could not check services");
                } catch (RuntimeException e) {
                  error("Bluetooth unavailable.");
                }
              });
        }

        public void onServicesDiscovered(BluetoothGatt g, int status) {
          h.post(
              () -> {
                if (g != gatt) return;
                log.add("Service discovery status=" + status);
                if (status != 0) {
                  lost("Service discovery failed · status " + status);
                  return;
                }
                BluetoothGattService riot = g.getService(Rest2.SERVICE);
                if (status == 0 && riot != null) {
                  BluetoothGattService dis = g.getService(Rest2.DIS);
                  BluetoothGattCharacteristic model =
                      dis == null ? null : dis.getCharacteristic(Rest2.MODEL);
                  uart = riot.getCharacteristic(Rest2.UART);
                  tx = riot.getCharacteristic(Rest2.WRITE);
                  feedback = riot.getCharacteristic(Rest2.NOTIFY);
                  if (model == null
                      || tx == null
                      || feedback == null
                      || (tx.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0
                      || (feedback.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY)
                          == 0) {
                    error("Rest 2 controls unavailable on this firmware.");
                    return;
                  }
                  try {
                    if (!g.readCharacteristic(model)) error("Could not verify model.");
                  } catch (RuntimeException e) {
                    error("Bluetooth unavailable.");
                  }
                  return;
                }
                BluetoothGattService info = g.getService(INFO), control = g.getService(CONTROL);
                if (status == 0 && info != null && control != null) {
                  feedback = info.getCharacteristic(FEEDBACK);
                  tx = control.getCharacteristic(TX);
                }
                if (feedback == null
                    || tx == null
                    || (tx.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) == 0
                    || (feedback.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ)
                        == 0) {
                  error("No supported Rest control service found.");
                  return;
                }
                read();
              });
        }

        public void onCharacteristicRead(
            BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
          onCharacteristicRead(g, c, c.getValue(), status);
        }

        public void onCharacteristicRead(
            BluetoothGatt g, BluetoothGattCharacteristic c, byte[] data, int status) {
          byte[] v = data == null ? null : data.clone();
          RestState result = status == 0 ? RestState.read(v) : null;
          h.post(
              () -> {
                if (g != gatt) return;
                if (second != null && c == feedback) {
                  log.add("Preset read status=" + status);
                  if (!readPending) return;
                  readPending = false;
                  h.removeCallbacks(timeout);
                  busy = false;
                  if (status != 0 || !snapshot(v))
                    inventoryStatus =
                        status == 0
                            ? "No preset list in reply · Listening"
                            : "Read unavailable · Listening for a list";
                  reports.flush(state);
                  message = "Rest 2nd Gen · Connected";
                  refresh();
                  return;
                }
                if (c == reading) {
                  reading = null;
                  acceptRevision(c.getUuid(), v, status);
                  prepare(g);
                  return;
                }
                if (c.getUuid().equals(Rest2.MODEL) && second == null) {
                  if (status != 0
                      || v == null
                      || !Rest2.matches(new String(v, StandardCharsets.UTF_8))) {
                    error("This model is not HBREST2.");
                    return;
                  }
                  second = new Rest2();
                  log.add("Model verified · Rest 2");
                  if (target != null)
                    reports.loadPins(
                        app.getSharedPreferences("routinePins", 0), target.getAddress());
                  prepare(g);
                  return;
                }
                if (feedback != c) return;
                if (result == null) {
                  error("Unrecognized Rest status. No controls enabled.");
                  return;
                }
                h.removeCallbacks(timeout);
                state = result;
                log.add(
                    command
                        + "RX original · level="
                        + result.level
                        + " volume="
                        + result.volume
                        + " track="
                        + result.track
                        + " power="
                        + result.on);
                ready();
                if (trial != null) {
                  trial.replies++;
                  trial.result = "Original protocol";
                  trial.last =
                      "Read at "
                          + trial.seconds(SystemClock.elapsedRealtime())
                          + "s · brightness "
                          + Math.round(result.level / 2.55f)
                          + "%";
                }
                busy = false;
                message = "Connected · Last reading from Rest";
                refresh();
              });
        }

        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor desc, int status) {
          h.post(
              () -> {
                if (g != gatt || second == null || !Rest2.CCC.equals(desc.getUuid())) return;
                if (state != null) return;
                if (desc.getCharacteristic() == feedback && !uartPending) {
                  if (status != 0) {
                    error("Rest did not allow notifications.");
                    return;
                  }
                  if (startUart(g)) return;
                } else if (desc.getCharacteristic() == uart && uartPending) {
                  uartPending = false;
                  uartEnabled = status == 0;
                } else return;
                h.removeCallbacks(timeout);
                ready();
                state = new RestState();
                state.level = 48;
                state.color = 0xffaa55;
                state.volume = 26;
                state.track = -1;
                reports.flush(state);
                busy = false;
                message = "Rest 2nd Gen · Connected";
                if (!reports.inventorySeen || reports.listed() == 0) readInventory();
                else refresh();
              });
        }

        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
          onCharacteristicChanged(g, c, c.getValue());
        }

        public void onCharacteristicChanged(
            BluetoothGatt g, BluetoothGattCharacteristic c, byte[] data) {
          if (data == null) return;
          byte[] copy = data.clone();
          h.post(
              () -> {
                if (g != gatt || second == null) return;
                if (c == uart && uartEnabled) receiveText(copy);
                else if (c == feedback) receiveJson(copy);
              });
        }

        public void onCharacteristicWrite(
            BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
          h.post(
              () -> {
                if (g != gatt || c != tx) return;
                if (status != 0 || writes.isEmpty())
                  log.add(
                      command
                          + "Android write status="
                          + status
                          + (second != null
                              ? " packet=" + (parts - writes.size()) + "/" + parts
                              : ""));
                if (status != 0) {
                  error("Bluetooth write failed.");
                  return;
                }
                if (second != null) {
                  if (!writes.isEmpty()) nextPart();
                  else if (reply != null) complete(reply);
                  else h.postDelayed(noReply, 2000);
                  return;
                }
                h.postDelayed(
                    () -> {
                      if (g == gatt) read();
                    },
                    300);
              });
        }
      };
}
