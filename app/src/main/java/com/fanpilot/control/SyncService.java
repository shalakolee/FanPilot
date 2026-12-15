package com.fanpilot.control;

import android.app.*;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.os.*;
import java.util.*;

public class SyncService extends Service {
  static SyncService active;
  final Handler handler = new Handler(Looper.getMainLooper());
  Radio radio;
  BluetoothLeScanner scanner;
  ScanCallback scan;
  static java.util.function.BiConsumer<String, Integer> learning;

  public IBinder onBind(Intent i) {
    return null;
  }

  public void onCreate() {
    super.onCreate();
    radio = new Radio(this);
  }

  public int onStartCommand(Intent intent, int flags, int startId) {
    if (intent != null && "stop".equals(intent.getAction())) {
      stopSelf();
      return START_NOT_STICKY;
    }
    NotificationManager manager = getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel("remote", "Remote sync", NotificationManager.IMPORTANCE_LOW));
    PendingIntent stop =
        PendingIntent.getService(
            this,
            0,
            new Intent(this, SyncService.class).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE);
    PendingIntent home = Panel.house(this);
    Notification n =
        new Notification.Builder(this, "remote")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("FanPilot · Remote sync")
            .setContentText("Listening for your remotes and running routines")
            .setOngoing(true)
            .setContentIntent(home)
            .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
            .build();
    try {
      startForeground(92, n);
    } catch (Exception e) {
      stopSelf();
      return START_NOT_STICKY;
    }
    if (active != this) {
      active = this;
      radio.state.prefs.edit().remove("lastError").apply();
      connect();
      runTasks();
    }
    return START_STICKY;
  }

  void connect() {
    if (active != this || scan != null) return;
    try {
      scanner = getSystemService(BluetoothManager.class).getAdapter().getBluetoothLeScanner();
      if (scanner == null) throw new IllegalStateException();
      List<ScanFilter> filters = new ArrayList<>();
      for (int id : new int[] {0x5556, 0x5555, 0xfff0})
        filters.add(new ScanFilter.Builder().setManufacturerData(id, new byte[0]).build());
      filters.add(
          new ScanFilter.Builder()
              .setServiceData(
                  ParcelUuid.fromString("000008f0-0000-1000-8000-00805f9b34fb"), new byte[0])
              .build());
      scan =
          new ScanCallback() {
            public void onScanFailed(int code) {
              if (this == scan) retry();
            }

            public void onScanResult(int type, ScanResult r) {
              if (this != scan || r.getScanRecord() == null) return;
              try {
                Remote remote = new Remote();
                remote.accept(r.getScanRecord().getBytes());
                for (Map.Entry<String, Integer> e : remote.first.entrySet()) {
                  if (learning != null) learning.accept(e.getKey(), e.getValue());
                  radio.observe(e.getKey(), e.getValue(), SystemClock.elapsedRealtime());
                }
              } catch (Exception ignored) {
              }
            }
          };
      scanner.startScan(
          filters,
          new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build(),
          scan);
      HomeState.refresh();
    } catch (Exception e) {
      retry();
    }
  }

  void retry() {
    disconnect();
    HomeState.refresh();
    handler.removeCallbacks(reconnect);
    handler.postDelayed(reconnect, 30000);
  }

  final Runnable reconnect = this::connect;

  void disconnect() {
    try {
      if (scan != null) scanner.stopScan(scan);
    } catch (Exception ignored) {
    }
    scan = null;
  }

  void runTasks() {
    if (active != this) return;
    try {
      if (scanner != null
          && scan != null
          && !getSystemService(BluetoothManager.class).getAdapter().isEnabled()) retry();
      Routines.tick(radio, System.currentTimeMillis());
    } catch (Exception e) {
      radio.notice("Check Bluetooth and routine settings");
    }
    handler.postDelayed(this::runTasks, 15000);
  }

  public void onDestroy() {
    active = null;
    learning = null;
    disconnect();
    handler.removeCallbacksAndMessages(null);
    radio.stop();
    HomeState.refresh();
    super.onDestroy();
  }
}
