package com.fanpilot.control;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.os.*;
import android.widget.*;
import java.util.*;

public class Panel extends AppWidgetProvider {
  static int resource(Context c, String type, String name) {
    return c.getResources().getIdentifier(name, type, c.getPackageName());
  }

  static PendingIntent house(Context c) {
    return PendingIntent.getActivity(
        c,
        12,
        new Intent(c, MainActivity.class)
            .setAction("house")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE);
  }

  public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
    update(c);
  }

  static void update(Context c) {
    AppWidgetManager m = AppWidgetManager.getInstance(c);
    if (m == null) return;
    ComponentName panel = new ComponentName(c, Panel.class);
    if (m.getAppWidgetIds(panel).length == 0) return;
    String id = c.getSharedPreferences("settings", 0).getString("widgetTarget", "");
    String room =
        id.equals(MainActivity.ALL)
            ? "All devices"
            : c.getSharedPreferences("names", 0).getString(id, null);
    RemoteViews v = new RemoteViews(c.getPackageName(), resource(c, "layout", "panel"));
    v.setTextViewText(
        resource(c, "id", "room"),
        room == null ? "FanPilot · choose room in More" : "FanPilot · " + room);
    v.setOnClickPendingIntent(resource(c, "id", "room"), house(c));
    for (String cmd : new String[] {"on", "off", "stop"}) {
      Intent intent = new Intent(c, Panel.class).setAction(cmd).putExtra("target", id);
      v.setOnClickPendingIntent(
          resource(c, "id", cmd),
          room == null
              ? house(c)
              : PendingIntent.getBroadcast(
                  c, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }
    m.updateAppWidget(panel, v);
  }

  public void onReceive(Context c, Intent intent) {
    String action = intent.getAction();
    if (!Arrays.asList("on", "off", "stop").contains(action)) {
      super.onReceive(c, intent);
      return;
    }
    Radio radio = new Radio(c.getApplicationContext());
    String k = intent.getStringExtra("target");
    if (k == null || !k.equals(radio.state.prefs.getString("widgetTarget", ""))) return;
    List<String> ids = new ArrayList<>();
    for (String id : radio.state.names.getAll().keySet())
      if (!id.startsWith("@")
          && (id.equals(k)
              || k.equals(MainActivity.ALL)
              || radio
                  .state
                  .prefs
                  .getStringSet(k + "members", Collections.emptySet())
                  .contains(id))) ids.add(id);
    int count = 0;
    for (String id : ids) count += Protocol.formats(id).size();
    if (ids.isEmpty() || !radio.ready(false) || count > 15 && SyncService.active == null) {
      Toast.makeText(c, "Check device, Bluetooth and sync in FanPilot", Toast.LENGTH_LONG).show();
      return;
    }
    Radio tx = SyncService.active == null ? radio : SyncService.active.radio;
    PendingResult result = goAsync();
    for (String id : ids)
      tx.send(
          id,
          action.equals("on") ? 16 : action.equals("off") ? 17 : 49,
          action.equals("stop") && radio.state.prefs.getInt(id + "max", 6) == 6 ? 32 : 0,
          0,
          0);
    if (result != null)
      new Handler(Looper.getMainLooper()).postDelayed(result::finish, tx == radio ? 8000 : 100);
  }
}
