package com.fanpilot.control;

import android.content.Intent;
import android.service.quicksettings.*;

public class HouseTile extends TileService {
  public void onClick() {
    if (android.os.Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(Panel.house(this));
    else
      startActivityAndCollapse(
          new Intent(this, MainActivity.class)
              .setAction("house")
              .addFlags(
                  Intent.FLAG_ACTIVITY_NEW_TASK
                      | Intent.FLAG_ACTIVITY_CLEAR_TOP
                      | Intent.FLAG_ACTIVITY_SINGLE_TOP));
  }
}
