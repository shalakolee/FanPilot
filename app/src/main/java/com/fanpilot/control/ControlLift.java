package com.fanpilot.control;

import android.animation.*;
import android.view.*;
import android.view.animation.*;

final class ControlLift {
  final MainActivity owner;
  final View view;
  ValueAnimator animation;
  float amount;
  boolean active, following;

  ControlLift(MainActivity owner, View view) {
    this.owner = owner;
    this.view = view;
  }

  void begin() {
    active = true;
    animate(1, 110);
  }

  void end() {
    active = false;
    animate(0, 240);
  }

  void stop() {
    following = false;
    if (animation != null) {
      animation.removeAllListeners();
      animation.cancel();
      animation = null;
    }
  }

  void animate(float target, int duration) {
    stop();
    animation = ValueAnimator.ofFloat(amount, target);
    animation.setDuration(duration);
    animation.setInterpolator(
        active ? new DecelerateInterpolator() : new OvershootInterpolator(1.8f));
    animation.addUpdateListener(
        a -> {
          amount = (float) a.getAnimatedValue();
          view.invalidate();
        });
    animation.addListener(
        new AnimatorListenerAdapter() {
          @Override
          public void onAnimationEnd(Animator a) {
            animation = null;
            if (!active) owner.finishSlide();
          }
        });
    animation.start();
  }

  // Incoming changes update only the display. A later signal can retarget the animation.
  void follow(float from, float to, java.util.function.Consumer<Float> display) {
    if (from == to) return;
    stop();
    following = true;
    if (from < 0) from = to;
    float start = from;
    animation = ValueAnimator.ofFloat(0, 1);
    animation.setDuration(400);
    animation.setInterpolator(null);
    animation.addUpdateListener(
        a -> {
          float t = a.getAnimatedFraction(), u = Math.min(1, t / .84f);
          float q = u * u * (3 - 2 * u);
          amount = (float) Math.sin(Math.PI * t);
          display.accept(start + (to - start) * q);
          view.invalidate();
        });
    animation.addListener(
        new AnimatorListenerAdapter() {
          @Override
          public void onAnimationEnd(Animator a) {
            amount = 0;
            animation = null;
            following = false;
            display.accept(to);
            view.invalidate();
          }
        });
    animation.start();
  }

  boolean busy() {
    return active || animation != null && !following;
  }
}
