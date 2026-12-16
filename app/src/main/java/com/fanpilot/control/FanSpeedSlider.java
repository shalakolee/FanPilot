package com.fanpilot.control;

import android.animation.*;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;
import java.util.function.IntConsumer;

/** Continuous visual position, discrete command on release. -1 means no known speed. */
final class FanSpeedSlider extends View {
  final int max;
  final boolean dark;
  final int accent, track, ink;
  final ControlLift incoming;

  void follow(float from) {
    if (level < 0) return;
    incoming.follow(
        from,
        level,
        v -> {
          position = v;
          lift = incoming.amount;
        });
  }

  final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  final float dp;
  final IntConsumer preview, commit;
  int level, pointer = -1;
  float position, offset, lift;
  ValueAnimator motion;
  LinearGradient glass;

  boolean busy() {
    return pointer != -1 || motion != null;
  }

  FanSpeedSlider(MainActivity a, int max, int initial, IntConsumer preview, IntConsumer commit) {
    super(a);
    incoming = new ControlLift(a, this);
    this.max = max;
    dark = a.dark;
    accent = a.GOLD;
    track = a.CHIP;
    ink = a.INK;
    this.preview = preview;
    this.commit = commit;
    dp = getResources().getDisplayMetrics().density;
    position = level = initial >= 0 && initial <= max ? initial : -1;
    setFocusable(true);
    setContentDescription("Fan speed slider");
    describe();
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    setClickable(true);
  }

  String text(int n) {
    return n == 0 ? "Off" : Integer.toString(n);
  }

  void describe() {
    setStateDescription(
        level < 0 ? "No fixed speed" : level == 0 ? "Off" : "Speed " + level + " of " + max);
  }

  float clamp(float x) {
    return Math.max(0, Math.min(max, x));
  }

  float at(float x) {
    return x * (max + 1) / Math.max(1, getWidth()) - .5f;
  }

  @Override
  protected void onSizeChanged(int w, int h, int ow, int oh) {
    glass =
        new LinearGradient(
            0,
            -h * .43f,
            0,
            h * .43f,
            !dark
                ? new int[] {0xff15837b, accent, 0xff005e59}
                : new int[] {0xfff7e5ff, 0xffe2c4ed, 0xffc99ed9},
            null,
            Shader.TileMode.CLAMP);
  }

  void number(Canvas c, int n, float x, float y, boolean active, float alpha) {
    paint.setTextSize((active ? 17 + lift : 15) * dp);
    paint.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    paint.setColor(dark ? (active ? 0xff301833 : ink) : (active ? Color.WHITE : ink));
    paint.setAlpha(Math.round(255 * alpha));
    c.drawText(text(n), x, y - (paint.ascent() + paint.descent()) * .5f, paint);
  }

  @Override
  protected void onDraw(Canvas c) {
    float w = getWidth(), h = getHeight(), step = w / (max + 1);
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(dark ? 0x18ffffff : track);
    c.drawRoundRect(0, 0, w, h, 15 * dp, 15 * dp, paint);
    paint.setTextAlign(Paint.Align.CENTER);
    for (int i = 0; i <= max; i++) {
      float fade = Math.min(1, Math.max(0, (Math.abs(i - position) - .64f) * 3.3f));
      number(c, i, step * (i + .5f), h / 2, false, fade);
    }
    if (position < 0) return;
    c.save();
    c.translate(step * (position + .5f), h * .5f - 2 * dp * lift);
    float half = step * (.45f + .04f * lift), height = h * (.425f + .03f * lift);
    paint.setColor(Color.WHITE);
    paint.setShader(glass);
    c.drawRoundRect(-half, -height, half, height, 14 * dp, 14 * dp, paint);
    paint.setShader(null);
    paint.setColor(dark ? 0xfffbefff : accent);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(dp * .8f);
    c.drawRoundRect(-half, -height, half, height, 14 * dp, 14 * dp, paint);
    paint.setStyle(Paint.Style.FILL);
    number(c, Math.round(position), 0, 0, true, 1);
    c.restore();
  }

  void stopMotion() {
    incoming.stop();
    if (motion != null) {
      motion.removeAllListeners();
      motion.cancel();
      motion = null;
    }
  }

  void move(float x) {
    position = clamp(at(x) - offset);
    lift = 1;
    preview.accept(Math.round(position));
    invalidate();
  }

  void release(int n) {
    stopMotion();
    pointer = -1;
    float from = position < 0 ? n : position;
    level = n;
    describe();
    motion = ValueAnimator.ofFloat(0, 1);
    motion.setDuration(245);
    motion.setInterpolator(null);
    motion.addUpdateListener(
        v -> {
          float t = v.getAnimatedFraction(), u = 1 - t;
          position = clamp(n + (from - n) * u * u * u * (float) Math.cos(5 * t));
          lift = u * u;
          invalidate();
        });
    motion.addListener(
        new AnimatorListenerAdapter() {
          public void onAnimationEnd(Animator a) {
            motion = null;
            position = n;
            lift = 0;
            invalidate();
            preview.accept(-1);
          }
        });
    preview.accept(n);
    commit.accept(n);
    if (motion != null) motion.start();
  }

  void cancelTouch() {
    pointer = -1;
    position = level;
    lift = 0;
    invalidate();
    preview.accept(-1);
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        stopMotion();
        pointer = e.getPointerId(0);
        float delta = at(e.getX()) - position;
        offset = position >= 0 && Math.abs(delta) < .46f ? delta : 0;
        move(e.getX());
        return true;
      case MotionEvent.ACTION_MOVE:
        int i = e.findPointerIndex(pointer);
        if (i >= 0) {
          if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
          move(e.getX(i));
        }
        return true;
      case MotionEvent.ACTION_UP:
        if (pointer == e.getPointerId(0)) {
          move(e.getX());
          release(Math.round(position));
          performClick();
        }
        return true;
      case MotionEvent.ACTION_POINTER_UP:
        if (e.getPointerId(e.getActionIndex()) == pointer) cancelTouch();
        return true;
      case MotionEvent.ACTION_CANCEL:
        cancelTouch();
        return true;
      default:
        return true;
    }
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }

  @Override
  protected void onDetachedFromWindow() {
    stopMotion();
    pointer = -1;
    super.onDetachedFromWindow();
  }

  @Override
  public boolean onKeyDown(int code, KeyEvent event) {
    switch (code) {
      case KeyEvent.KEYCODE_DPAD_LEFT:
        release(Math.max(0, level - 1));
        return true;
      case KeyEvent.KEYCODE_DPAD_RIGHT:
        release(Math.min(max, Math.max(0, level) + 1));
        return true;
      case KeyEvent.KEYCODE_MOVE_HOME:
        release(0);
        return true;
      case KeyEvent.KEYCODE_MOVE_END:
        release(max);
        return true;
      default:
        return super.onKeyDown(code, event);
    }
  }

  @Override
  public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
    super.onInitializeAccessibilityNodeInfo(info);
    info.setClassName(SeekBar.class.getName());
    info.setRangeInfo(
        new AccessibilityNodeInfo.RangeInfo(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0, max, Math.max(0, level)));
    info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
    if (level < max) info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
    if (level != 0) info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
  }

  @Override
  public boolean performAccessibilityAction(int action, Bundle args) {
    if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()
        && args != null) {
      float target = args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, Float.NaN);
      if (!Float.isFinite(target)) return false;
      release(Math.round(clamp(target)));
      return true;
    }
    if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && level < max) {
      release(Math.max(0, level) + 1);
      return true;
    }
    if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD && level != 0) {
      release(Math.max(0, level - 1));
      return true;
    }
    return super.performAccessibilityAction(action, args);
  }
}
