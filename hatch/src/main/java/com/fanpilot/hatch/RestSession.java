package com.fanpilot.hatch;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

// Main thread only. A service can retain an existing link, never initiate pairing.
public final class RestSession extends Service {
  private static final String CHANNEL = "rest_connection", STOP = "com.fanpilot.hatch.DISCONNECT";
  static RestLink current;
  private static RestSession owner;

  static void enable(RestLink link) {
    if (current != null
        || !link.visible
        || link.target == null
        || link.second == null
        || link.gatt == null
        || link.state == null
        || link.busy) return;
    current = link;
    link.log.add("Return mode enabled");
    try {
      // Only started by the visible activity, promoted immediately in onStartCommand.
      if (link.app.startService(new Intent(link.app, RestSession.class)) == null) failed(link);
    } catch (RuntimeException e) {
      failed(link);
    }
    link.refresh();
  }

  static void disable(RestLink link) {
    if (current != link) return;
    link.log.add("Return mode off");
    current = null;
    if (owner != null) {
      owner.stopForeground(STOP_FOREGROUND_REMOVE);
      owner.stopSelf();
      owner = null;
    }
  }

  private static void failed(RestLink link) {
    disable(link);
    link.message = "Could not stay connected in the background.";
    if (!link.visible) link.close();
    link.refresh();
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {
    RestLink link = current;
    if (link == null) {
      stopSelf(startId);
      return START_NOT_STICKY;
    }
    owner = this;
    if (intent != null && STOP.equals(intent.getAction())) {
      link.close();
      link.refresh();
      return START_NOT_STICKY;
    }
    try {
      getSystemService(NotificationManager.class)
          .createNotificationChannel(
              new NotificationChannel(
                  CHANNEL, "Rest Bluetooth", NotificationManager.IMPORTANCE_LOW));
      int options = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
      PendingIntent disconnect =
          PendingIntent.getService(
              this, 1, new Intent(this, RestSession.class).setAction(STOP), options);
      PendingIntent open =
          PendingIntent.getActivity(
              this,
              2,
              new Intent(this, HatchActivity.class)
                  .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
              options);
      Notification notification =
          new Notification.Builder(this, CHANNEL)
              .setSmallIcon(android.R.drawable.stat_notify_sync)
              .setContentTitle("Rest Remote · Reconnect on return")
              .setContentText("Connected or waiting for your Rest over Bluetooth")
              .setContentIntent(open)
              .setOnlyAlertOnce(true)
              .setOngoing(true)
              .addAction(
                  new Notification.Action.Builder(
                          (android.graphics.drawable.Icon) null, "Disconnect", disconnect)
                      .build())
              .build();
      startForeground(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
      link.log.add("Foreground service active");
    } catch (RuntimeException e) {
      failed(link);
    }
    return START_NOT_STICKY;
  }

  @Override
  public void onDestroy() {
    if (owner == this) {
      owner = null;
      RestLink link = current;
      current = null;
      if (link != null) {
        if (!link.visible) link.close();
        link.refresh();
      }
    }
    super.onDestroy();
  }

  @Override
  public IBinder onBind(Intent intent) {
    return null;
  }
}
