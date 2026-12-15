package com.fanpilot.control;

import static android.Manifest.permission.*;

import android.content.*;
import android.os.Build;

public class SyncRestore extends BroadcastReceiver {
  static final String ENABLED = "backgroundSyncEnabled";

  static boolean enabled(Context c) {
    return c.getSharedPreferences("settings", 0).getBoolean(ENABLED, false);
  }

  static boolean allowed(Context c) {
    return c.checkSelfPermission(BLUETOOTH_SCAN) == 0
        && c.checkSelfPermission(BLUETOOTH_CONNECT) == 0
        && c.checkSelfPermission(BLUETOOTH_ADVERTISE) == 0
        && (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(POST_NOTIFICATIONS) == 0);
  }

  static boolean resume(Context c) {
    if (SyncService.active != null) return true;
    if (!enabled(c) || !allowed(c) || c.getSharedPreferences("names", 0).getAll().isEmpty())
      return false;
    try {
      return c.startForegroundService(new Intent(c, SyncService.class)) != null;
    } catch (IllegalStateException | SecurityException restricted) {
      // Android can restrict background starts. Retry when the user opens the app.
      return false;
    }
  }

  @Override
  public void onReceive(Context c, Intent intent) {
    if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
        || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) resume(c);
  }
}
