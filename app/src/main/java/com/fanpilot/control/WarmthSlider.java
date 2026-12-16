package com.fanpilot.control;

import android.graphics.*;
import android.view.*;
import android.widget.SeekBar;

final class WarmthSlider extends SeekBar {
  final ControlLift lift;
  final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  final float dp;
  final int outline, accent;
  boolean cancelled;
  ToneDrag drag;

  void follow(int from) {
    lift.follow(from, getProgress(), v -> setProgress(Math.round(v)));
  }

  int original;

  WarmthSlider(MainActivity a) {
    super(a);
    dp = getResources().getDisplayMetrics().density;
    lift = new ControlLift(a, this);
    outline = a.dark ? 0x88311d2a : a.GOLD;
    accent = a.GOLD;
  }

  @Override
  protected synchronized void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    Rect thumb = getThumb().getBounds();
    float x = thumb.exactCenterX() + getPaddingLeft() - getThumbOffset();
    if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) x = getWidth() - x;
    float t = lift.amount, y = getHeight() / 2f - 3 * dp * t, r = (10 + 4 * t) * dp;
    paint.setColor(0x40000000);
    canvas.drawCircle(x, y + dp, r + dp, paint);
    paint.setColor(outline);
    canvas.drawCircle(x, y, r + 1.5f * dp, paint);
    paint.setColor(Color.WHITE);
    canvas.drawCircle(x, y, r, paint);
    if (t > 0) {
      paint.setColor(accent);
      paint.setAlpha((int) (220 * t));
      canvas.drawCircle(x, y, 7 * t * dp, paint);
    }
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    int action = e.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN) {
      original = getProgress();
      cancelled = false;
      lift.begin();
    }
    if (action == MotionEvent.ACTION_CANCEL) cancelled = true;
    boolean consumed = super.onTouchEvent(e);
    if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
      if (cancelled) setProgress(original);
      lift.end();
    }
    return consumed;
  }

  @Override
  protected void onDetachedFromWindow() {
    if (drag != null) drag.cancel();
    lift.stop();
    super.onDetachedFromWindow();
  }
}
