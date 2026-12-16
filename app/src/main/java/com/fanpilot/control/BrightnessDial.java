package com.fanpilot.control;

import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.view.accessibility.*;
import java.util.function.IntConsumer;

final class BrightnessDial extends View {
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Shader tint =
      new RadialGradient(
          0,
          0,
          115,
          new int[] {0x8016061b, 0x58160918, 0x27160b23, 0x49ffe8da},
          new float[] {0, .49f, .94f, 1},
          Shader.TileMode.CLAMP);
  private final Shader shine =
      new LinearGradient(
          -64,
          -100,
          45,
          80,
          new int[] {0x80fffaff, 0x23fcf5ff, 0x00ffffff, 0x08ffe8ff},
          new float[] {0, .19f, .47f, 1},
          Shader.TileMode.CLAMP);
  private final Shader edge =
      new LinearGradient(
          -70,
          -100,
          65,
          100,
          new int[] {0xeaffffff, 0x33ffffff, 0x18ffffff, 0xacfce5dd},
          null,
          Shader.TileMode.CLAMP);
  private final IntConsumer change;
  private int value, initial;
  ToneDrag drag;
  final ControlLift lift;
  private final boolean dark;

  BrightnessDial(MainActivity a, int start, IntConsumer action) {
    super(a);
    dark = a.dark;
    lift = new ControlLift(a, this);
    value = start;
    change = action;
    setFocusable(true);
    setContentDescription("Brightness");
    setStateDescription(displayed() + "%");
  }

  @Override
  protected void onDraw(Canvas c) {
    float r = Math.min(getWidth(), getHeight()) / 2f;
    c.translate(getWidth() / 2f, getHeight() / 2f);
    c.scale(r / 120, r / 120);
    p.setStyle(Paint.Style.FILL);
    p.setColor(Color.WHITE);
    p.setShader(tint);
    c.drawCircle(0, 0, 115, p);
    p.setShader(shine);
    c.drawCircle(0, 0, 115, p);
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(1.25f);
    p.setShader(edge);
    c.drawCircle(0, 0, 115, p);
    p.setShader(null);
    float arc = 280f * value / 255;
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeWidth(1.6f);
    for (int i = 0; i <= 56; i++) {
      c.save();
      c.rotate(130 + 5 * i);
      p.setColor(
          i * 5 <= arc ? (dark ? 0xffffd394 : 0xffb7fff5) : (dark ? 0x99d4c7ce : 0x99c4d9d7));
      c.drawLine(101, 0, i % 4 == 0 ? 110 : 106, 0, p);
      c.restore();
    }
    p.setStyle(Paint.Style.STROKE);
    p.setStrokeWidth(7 + lift.amount * 2);
    p.setColor((dark ? 0x55dfccdb : 0x55c8e1df));
    c.drawArc(-91, -91, 91, 91, 130, 280, false, p);
    p.setColor((dark ? 0xffffb564 : 0xff61e6d6));
    p.setShadowLayer(12, 0, 0, (dark ? 0xffff9444 : 0xff079d96));
    c.drawArc(-91, -91, 91, 91, 130, arc, false, p);
    p.clearShadowLayer();
    p.setStyle(Paint.Style.FILL);
    p.setColor((dark ? 0xfffff7ed : 0xfff5fffe));
    c.save();
    c.rotate(130 + arc);
    c.drawCircle(91, 0, 9, p);
    c.restore();
    p.setShadowLayer(6, 0, 2, 0xcc140516);
    p.setTextAlign(Paint.Align.CENTER);
    p.setTypeface(Typeface.DEFAULT_BOLD);
    p.setTextSize(47 + lift.amount * 3);
    c.drawText(displayed() + "%", 0, 6, p);
    p.setTypeface(Typeface.DEFAULT);
    p.setTextSize(16);
    p.setColor(Color.WHITE);
    c.drawText("Brightness", 0, 31, p);
    p.clearShadowLayer();
    p.setColor((dark ? 0xffffc587 : 0xffadfff3));
    p.setStrokeWidth(3);
    c.drawCircle(0, 82, 7, p);
    for (int i = 0; i < 8; i++) {
      c.drawLine(0, 70, 0, 66, p);
      c.rotate(45, 0, 82);
    }
  }

  static int position(float x, float y) {
    double degrees = (Math.toDegrees(Math.atan2(y, x)) + 230) % 360;
    return degrees > 320 ? 0 : Math.min(255, (int) Math.round(degrees * 255 / 280));
  }

  int displayed() {
    return Tone.brightness(value);
  }

  int raw() {
    return value;
  }

  void follow(int from) {
    lift.follow(from, value, v -> set(Math.round(v)));
  }

  void set(int n) {
    value = Math.max(0, Math.min(n, 255));
    setStateDescription(displayed() + "%");
    invalidate();
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    float x = e.getX() - getWidth() / 2f, y = e.getY() - getHeight() / 2f;
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        double radius = Math.hypot(x, y);
        if (radius > getWidth() / 2f
            || radius < getWidth() * .29f
            || (y > 0 && Math.abs(x) < .8 * y)) return false;
        lift.begin();
        initial = value;
        getParent().requestDisallowInterceptTouchEvent(true);
        break;
      case MotionEvent.ACTION_CANCEL:
        drag.cancel();
        set(initial);
        lift.end();
        getParent().requestDisallowInterceptTouchEvent(false);
        return true;
      case MotionEvent.ACTION_MOVE:
      case MotionEvent.ACTION_UP:
        break;
      default:
        return true;
    }
    if (Math.hypot(x, y) > getWidth() * .21f && !(y > 0 && Math.abs(x) < 0.8 * y))
      set(position(x, y));
    if (e.getActionMasked() == MotionEvent.ACTION_MOVE) drag.move(value);
    if (e.getActionMasked() == MotionEvent.ACTION_UP) {
      getParent().requestDisallowInterceptTouchEvent(false);
      performClick();
      if (drag.finish() || initial != value) change.accept(value);
      lift.end();
    }
    return true;
  }

  @Override
  protected void onDetachedFromWindow() {
    drag.cancel();
    lift.stop();
    super.onDetachedFromWindow();
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }

  @Override
  public boolean onKeyDown(int key, KeyEvent e) {
    if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
      lift.stop();
      lift.amount = 0;
      set(value + (key == KeyEvent.KEYCODE_DPAD_LEFT ? -13 : 13));
      change.accept(value);
      return true;
    }
    return super.onKeyDown(key, e);
  }

  @Override
  public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo n) {
    super.onInitializeAccessibilityNodeInfo(n);
    n.setClassName("android.widget.SeekBar");
    n.setScrollable(true);
    n.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(0, 0, 100, displayed()));
    n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
    n.addAction(4096);
    n.addAction(8192);
  }

  @Override
  public boolean performAccessibilityAction(int action, Bundle args) {
    if (lift.following) {
      lift.stop();
      lift.amount = 0;
    }
    if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) set(value + 13);
    else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) set(value - 13);
    else if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()
        && args != null)
      set(Math.round(2.55f * args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)));
    else return super.performAccessibilityAction(action, args);
    change.accept(value);
    return true;
  }
}
