package com.fanpilot.hatch;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.function.IntConsumer;

final class ColorWheel extends View {
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final float dp = getResources().getDisplayMetrics().density;
  private final IntConsumer pick;
  private final float[] hsv = new float[3];
  private float radius, cx, cy;
  private Shader hues, white;
  private int saved;
  private boolean dragging;

  ColorWheel(Context context, int initial, IntConsumer pick) {
    super(context);
    this.pick = pick;
    setFocusable(true);
    setClickable(true);
    select(initial);
  }

  private void select(int rgb) {
    Color.colorToHSV(rgb | 0xff000000, hsv);
    hsv[2] = 1;
    invalidate();
  }

  int rgb() {
    return Color.HSVToColor(hsv) & 0xffffff;
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldW, int oldH) {
    cx = w / 2f;
    cy = h / 2f;
    radius = Math.max(1, Math.min(cx, cy) - 14 * dp);
    hues =
        new SweepGradient(
            cx,
            cy,
            new int[] {
              Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED
            },
            null);
    white = new RadialGradient(cx, cy, radius, Color.WHITE, 0x00ffffff, Shader.TileMode.CLAMP);
  }

  @Override
  protected void onDraw(Canvas canvas) {
    paint.setStyle(Paint.Style.FILL);
    paint.setShader(hues);
    canvas.drawCircle(cx, cy, radius, paint);
    paint.setShader(white);
    canvas.drawCircle(cx, cy, radius, paint);
    paint.setShader(null);
    double angle = Math.toRadians(hsv[0]);
    float x = cx + radius * hsv[1] * (float) Math.cos(angle),
        y = cy + radius * hsv[1] * (float) Math.sin(angle);
    paint.setColor(0x77000000);
    canvas.drawCircle(x, y, 13 * dp, paint);
    paint.setColor(Color.WHITE);
    canvas.drawCircle(x, y, 11 * dp, paint);
    paint.setColor(0xff000000 | rgb());
    canvas.drawCircle(x, y, 8 * dp, paint);
  }

  @Override
  public boolean onTouchEvent(MotionEvent event) {
    if (!isEnabled() || radius <= 0) return false;
    float x = event.getX() - cx, y = event.getY() - cy;
    float d = (float) Math.hypot(x, y);
    int action = event.getActionMasked();
    if (action == MotionEvent.ACTION_DOWN) {
      if (d > radius + 12 * dp) return false;
      saved = rgb();
      dragging = true;
      getParent().requestDisallowInterceptTouchEvent(true);
    }
    if (!dragging) return false;
    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
      dragging = false;
      getParent().requestDisallowInterceptTouchEvent(false);
      if (action == MotionEvent.ACTION_CANCEL) {
        select(saved);
        return true;
      }
    }
    if (action == MotionEvent.ACTION_MOVE
        || action == MotionEvent.ACTION_DOWN
        || action == MotionEvent.ACTION_UP) {
      hsv[0] = (float) ((Math.toDegrees(Math.atan2(y, x)) + 360) % 360);
      hsv[1] = d < 5 * dp ? 0 : Math.min(1, d / radius);
      invalidate();
      if (action == MotionEvent.ACTION_UP) performClick();
    }
    return true;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    pick.accept(rgb());
    return true;
  }

  @Override
  public boolean onKeyDown(int key, KeyEvent e) {
    switch (key) {
      case KeyEvent.KEYCODE_DPAD_LEFT:
        hsv[0] = (hsv[0] + 355) % 360;
        break;
      case KeyEvent.KEYCODE_DPAD_RIGHT:
        hsv[0] = (hsv[0] + 5) % 360;
        break;
      case KeyEvent.KEYCODE_DPAD_UP:
        hsv[1] = Math.min(1, hsv[1] + .05f);
        break;
      case KeyEvent.KEYCODE_DPAD_DOWN:
        hsv[1] = Math.max(0, hsv[1] - .05f);
        break;
      default:
        return super.onKeyDown(key, e);
    }
    invalidate();
    return true;
  }
}
