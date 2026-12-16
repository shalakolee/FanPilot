package com.fanpilot.control;

import static com.fanpilot.control.MainActivity.*;
import static com.fanpilot.control.Protocol.*;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.*;
import java.util.Locale;

final class RgbControls {
  final MainActivity a;
  final String key;
  final WarmthSlider[] bars = new WarmthSlider[3];
  final TextView[] values = new TextView[3];
  final TextView hex;
  final View preview;
  final GradientDrawable[] tracks = new GradientDrawable[3];

  RgbControls(MainActivity activity, LinearLayout parent, String id) {
    a = activity;
    key = id;
    float[] hsv = new float[3];
    int color = a.prefs.getInt(key + "rgb", a.dark ? 0xffa855ff : 0xff00d6c1);
    Color.colorToHSV(color, hsv);
    // Black and grey cannot encode the hue the user chose. Keep the exact
    // slider positions when the last broadcast matches our local selection.
    if (a.prefs.getInt(key + "rgbChoice", 0) == color) {
      hsv[0] = a.prefs.getInt(key + "rgbHue", 0);
      hsv[1] = a.prefs.getInt(key + "rgbSaturation", 0) / 100f;
    }
    LinearLayout header = a.box(parent, true);
    a.section(header, "RGB light").setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
    hex = a.label(header, "", 14, a.MUTED);
    preview = new View(a);
    header.addView(preview, a.dp(28), a.dp(28));
    LinearLayout buttons = a.box(parent, true);
    boolean known = a.prefs.contains(key + "rgbOn"), on = a.prefs.getBoolean(key + "rgbOn", false);
    a.action(buttons, "On", known && on ? a.MINT : a.CHIP, () -> send(RGB_POWER, 1));
    a.action(buttons, "Off", known && !on ? a.MINT : a.CHIP, () -> send(RGB_POWER, 0));
    boolean cycle = a.prefs.getBoolean(key + "rgbCycle", false);
    a.action(
        buttons,
        cycle ? "Stop cycle" : "Cycle",
        cycle ? a.MINT : a.CHIP,
        () -> send(cycle ? RGB_STOP : RGB_START, 0));
    add(parent, 0, "Hue", Math.round(hsv[0]) % 360);
    add(parent, 1, "Saturation", Math.round(hsv[1] * 100));
    add(parent, 2, "Intensity", Math.round(hsv[2] * 100));
    update();
  }

  void send(int cmd, int value) {
    a.radio.send(key, cmd, value, 0, 0);
  }

  void add(LinearLayout parent, int i, String name, int progress) {
    LinearLayout row = a.box(parent, true);
    TextView title = a.label(row, name, 13, a.INK);
    title.setMinWidth(a.dp(82));
    WarmthSlider bar = bars[i] = new WarmthSlider(a);
    row.addView(bar, new LinearLayout.LayoutParams(0, a.dp(48), 1));
    values[i] = a.label(row, "", 13, a.MUTED);
    values[i].setWidth(a.dp(52));
    values[i].setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
    bar.setContentDescription("RGB " + name);
    bar.setMax(i == 0 ? 359 : 100);
    bar.setPadding(a.dp(15), 0, a.dp(15), 0);
    GradientDrawable track =
        tracks[i] =
            new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {
                  Color.RED,
                  Color.YELLOW,
                  Color.GREEN,
                  Color.CYAN,
                  Color.BLUE,
                  Color.MAGENTA,
                  Color.RED
                });
    track.setCornerRadius(a.dp(8));
    bar.setProgressDrawable(track);
    bar.setMinHeight(a.dp(12));
    bar.setMaxHeight(a.dp(12));
    GradientDrawable thumb = a.fill(Color.TRANSPARENT, 10);
    thumb.setSize(a.dp(20), a.dp(20));
    bar.setThumb(thumb);
    bar.setSplitTrack(false);
    bar.setProgress(progress);
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          boolean dragging;

          public void onStartTrackingTouch(SeekBar s) {
            dragging = true;
          }

          public void onProgressChanged(SeekBar s, int n, boolean user) {
            update();
            if (user && !dragging) commit();
          }

          public void onStopTrackingTouch(SeekBar s) {
            dragging = false;
            if (!bar.cancelled) commit();
          }
        });
  }

  int update() {
    int h = bars[0].getProgress(), s = bars[1].getProgress(), v = bars[2].getProgress();
    int color = Color.HSVToColor(new float[] {h, s / 100f, v / 100f});
    tracks[1].setColors(new int[] {Color.WHITE, Color.HSVToColor(new float[] {h, 1, 1})});
    tracks[2].setColors(new int[] {Color.BLACK, Color.HSVToColor(new float[] {h, s / 100f, 1})});
    values[0].setText(h + "°");
    values[1].setText(s + "%");
    values[2].setText(v + "%");
    hex.setText(String.format(Locale.ROOT, "#%06X", color & 0xffffff));
    GradientDrawable swatch = a.fill(color, 14);
    swatch.setStroke(a.dp(1), a.dark ? 0x66ffffff : 0x55162c2e);
    preview.setBackground(swatch);
    return color;
  }

  void commit() {
    int color = update();
    a.prefs
        .edit()
        .putInt(key + "rgbChoice", color)
        .putInt(key + "rgbHue", bars[0].getProgress())
        .putInt(key + "rgbSaturation", bars[1].getProgress())
        .apply();
    if (a.prefs.getBoolean(key + "rgbCycle", false)) send(RGB_STOP, 0);
    a.radio.send(key, RGB_COLOR, Color.red(color), Color.green(color), Color.blue(color));
  }

  boolean busy() {
    for (WarmthSlider bar : bars) if (bar.lift.busy()) return true;
    return false;
  }

  void follow(RgbControls from) {
    for (int i = 0; i < 3; i++) bars[i].follow(from.bars[i].getProgress());
  }
}
