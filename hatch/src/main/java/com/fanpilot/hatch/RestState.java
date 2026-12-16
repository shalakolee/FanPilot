package com.fanpilot.hatch;

import java.util.*;

final class RestState {
  static final int[] TRACK = {0, 2, 3, 4, 5, 6, 7, 9, 10, 11, 13, 14};
  static final String[] SOUND = {
    "Silence",
    "Stream",
    "Pink noise",
    "Dryer",
    "Ocean",
    "Wind",
    "Rain",
    "Birds",
    "Crickets",
    "Brahms",
    "Twinkle",
    "Rock-a-bye"
  };
  int color, level, volume, track;
  boolean on;

  void lightWentOut() {
    level = 0;
    on = track > 0;
  }

  void change(String c, int n) {
    switch (c) {
      case "power":
        on = n != 0;
        if (on) {
          color = 0xffaa55;
          level = 48;
          track = 0;
        } else {
          level = 0;
          track = 0;
        }
        break;
      case "timed":
        on = true;
        color = 0xffaa55;
        level = n;
        break;
      case "light":
        level = n;
        if (n > 0) {
          on = true;
        } else if (track == 0) on = false;
        break;
      case "color":
        color = n;
        if (level == 0) level = 48;
        on = true;
        break;
      case "volume":
        volume = n;
        break;
      case "sound":
        track = n;
        if (n != 0) on = true;
        break;
    }
  }

  static RestState read(byte[] d) {
    if (d == null || d.length < 15 || d[0] != 'T' || d[5] != 'C' || d[10] != 'S' || d[13] != 'P')
      return null;
    RestState s = new RestState();
    s.color = (d[6] & 255) << 16 | (d[7] & 255) << 8 | (d[8] & 255);
    s.level = d[9] & 255;
    s.track = d[11] & 255;
    s.volume = d[12] & 255;
    s.on = d[14] != 0 && (d[14] & 192) == 0;
    return s;
  }

  String command(String control, int n) {
    if (control.equals("timed") && n == 48) return "SCFFAA5530";
    if (control.equals("color") && n >= 0 && n <= 0xffffff)
      return String.format(Locale.ROOT, "SC%06X%02X", n, level);
    if (n < 0 || n > 255) throw new IllegalArgumentException();
    if (control.equals("light")) return String.format(Locale.ROOT, "SC%06X%02X", color, n);
    if (control.equals("power") && n <= 1) return "SI0" + n;
    if (control.equals("volume")) return String.format(Locale.ROOT, "SV%02X", n);
    if (control.equals("sound"))
      for (int track : TRACK) if (track == n) return String.format(Locale.ROOT, "SN%02X", n);
    throw new IllegalArgumentException();
  }
}
