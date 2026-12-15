package com.fanpilot.control;

import android.view.*;
import android.widget.FrameLayout;
import java.util.function.IntConsumer;

// Keep horizontal paging separate from vertical scrolling and circular dial gestures.
final class RoomHeader extends FrameLayout {
  final int slop;
  final float dp;
  float x, y;
  boolean paging, ignore;
  IntConsumer page;

  RoomHeader(MainActivity a) {
    super(a);
    slop = ViewConfiguration.get(a).getScaledTouchSlop();
    dp = getResources().getDisplayMetrics().density;
  }

  boolean horizontal(MotionEvent e) {
    float dx = Math.abs(e.getX() - x), dy = Math.abs(e.getY() - y);
    return dx > slop && dx > dy * 1.45f;
  }

  @Override
  public boolean onInterceptTouchEvent(MotionEvent e) {
    if (page == null) return false;
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        x = e.getX();
        y = e.getY();
        paging = ignore = false;
        break;
      case MotionEvent.ACTION_MOVE:
        if (!ignore && horizontal(e)) return true;
        break;
      case MotionEvent.ACTION_POINTER_DOWN:
        ignore = true;
        break;
    }
    return false;
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (page == null) return false;
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_POINTER_DOWN:
        ignore = true;
        break;
      case MotionEvent.ACTION_MOVE:
        if (!ignore && (paging || horizontal(e))) {
          paging = true;
          getParent().requestDisallowInterceptTouchEvent(true);
          getChildAt(0).setTranslationX((e.getX() - x) * .24f);
        }
        break;
      case MotionEvent.ACTION_CANCEL:
      case MotionEvent.ACTION_UP:
        View photo = getChildAt(0);
        if (!ignore
            && e.getActionMasked() == MotionEvent.ACTION_UP
            && horizontal(e)
            && Math.abs(e.getX() - x) > 44 * dp) {
          int dir = e.getX() < x ? 1 : -1;
          post(
              () -> {
                if (isAttachedToWindow()) page.accept(dir);
              });
        } else photo.animate().translationX(0).setDuration(160).start();
        paging = false;
        break;
    }
    return true;
  }
}
