package com.fanpilot.control;

import android.Manifest.permission;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.os.*;
import java.security.SecureRandom;
import java.util.*;

class Radio {
  final MainActivity app;
  final Handler h = new Handler(Looper.getMainLooper());
  final SecureRandom rng = new SecureRandom();
  final ArrayDeque<byte[]> queue = new ArrayDeque<>();
  BluetoothLeAdvertiser advertiser;
  AdvertiseCallback current;
  BluetoothLeScanner scanner;
  ScanCallback scan;
  int tx = rng.nextInt(256);

  Radio(MainActivity app) {
    this.app = app;
  }

  boolean ready(boolean listen) {
    String[] permissions = {
      permission.BLUETOOTH_CONNECT,
      listen ? permission.BLUETOOTH_SCAN : permission.BLUETOOTH_ADVERTISE
    };
    for (String p : permissions)
      if (app.checkSelfPermission(p) != 0) {
        app.requestPermissions(permissions, 1);
        return false;
      }
    BluetoothAdapter adapter = app.getSystemService(BluetoothManager.class).getAdapter();
    if (adapter == null || !adapter.isEnabled()) {
      app.note("Turn on Bluetooth first");
      return false;
    }
    if (listen) scanner = adapter.getBluetoothLeScanner();
    else advertiser = adapter.getBluetoothLeAdvertiser();
    if (listen ? scanner == null : advertiser == null) {
      app.note("Bluetooth feature unavailable");
      return false;
    }
    return true;
  }

  void send(String key, int cmd, int a, int x, int y) {
    try {
      if (!ready(false)) return;
      if (queue.size() >= Math.max(16, app.names.getAll().size() * 6)) {
        app.note("Wait for pending commands");
        return;
      }
      queue.add(Protocol.packet(key, ++tx, rng.nextInt(65526), cmd, a, x, y));
      next();
    } catch (Exception e) {
      app.note("Unable to prepare Bluetooth command");
    }
  }

  void next() {
    if (current != null || queue.isEmpty()) return;
    byte[] b = queue.remove();
    AdvertiseData.Builder data = new AdvertiseData.Builder();
    for (int i = 0; i < 26; i += 2)
      data.addServiceUuid(
          ParcelUuid.fromString(
              String.format(
                  Locale.ROOT, "0000%02x%02x-0000-1000-8000-00805f9b34fb", b[i + 1], b[i])));
    AdvertiseSettings s =
        new AdvertiseSettings.Builder()
            .setAdvertiseMode(2)
            .setTxPowerLevel(3)
            .setConnectable(false)
            .setTimeout(1000)
            .build();
    current =
        new AdvertiseCallback() {
          public void onStartSuccess(AdvertiseSettings settings) {
            if (this != current) return;
            app.status.setText(
                queue.isEmpty()
                    ? "Broadcast sent  ·  No live feedback"
                    : "Sending  ·  " + queue.size() + " commands left");
            h.postDelayed(() -> finish(this), 420);
          }

          public void onStartFailure(int code) {
            if (this == current) {
              app.note("Broadcast failed (" + code + ")");
              finish(this);
            }
          }
        };
    AdvertiseCallback pending = current;
    h.postDelayed(
        () -> {
          if (current == pending) {
            app.note("Bluetooth timed out");
            finish(pending);
          }
        },
        2500);
    try {
      advertiser.startAdvertising(s, data.build(), current);
    } catch (Exception e) {
      app.note("Check Bluetooth permissions");
      finish(pending);
    }
  }

  void finish(AdvertiseCallback cb) {
    if (cb != current) return;
    try {
      advertiser.stopAdvertising(cb);
    } catch (Exception ignored) {
    }
    current = null;
    next();
  }

  void listen() {
    if (!ready(true)) return;
    stopScan();
    app.status.setText("Listening for FanLamp Pro for 30 seconds…");
    scan =
        new ScanCallback() {
          public void onScanResult(int type, ScanResult result) {
            if (this != scan || result.getScanRecord() == null) return;
            try {
              Set<String> found =
                  Importer.read(
                      new java.io.ByteArrayInputStream(result.getScanRecord().getBytes()));
              if (!found.isEmpty()) {
                stopScan();
                app.choose(found);
              }
            } catch (Exception ignored) {
            }
          }

          public void onScanFailed(int error) {
            if (scan == this) {
              stopScan();
              app.note("Scan failed (" + error + ")");
            }
          }
        };
    ScanCallback pending = scan;
    try {
      scanner.startScan(null, new ScanSettings.Builder().setScanMode(2).build(), scan);
    } catch (Exception e) {
      stopScan();
      app.note("Couldn’t start Bluetooth scan");
    }
    h.postDelayed(
        () -> {
          if (scan == pending) {
            stopScan();
            app.note("No compatible signal heard. Try again nearby.");
          }
        },
        30000);
  }

  void stopScan() {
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
    stopScan();
    queue.clear();
    if (current != null) finish(current);
    h.removeCallbacksAndMessages(null);
  }
}
