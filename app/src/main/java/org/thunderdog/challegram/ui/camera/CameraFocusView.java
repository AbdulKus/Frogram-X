/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.camera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.core.MathUtils;

import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;

/** Tap-to-focus AF/AE corner reticle with side exposure slider and pinch-to-zoom support. */
public final class CameraFocusView extends View implements FactorAnimator.Target {
  public interface Callback {
    boolean canInteract ();
    void onFocusRequested (float x, float y, int width, int height);
    int getExposureMin ();
    int getExposureMax ();
    int getExposureIndex ();
    void onExposureChanged (int index);
    float getEffectiveMinZoom ();
    float getEffectiveMaxZoom ();
    float getCurrentZoom ();
    void onPinchZoom (float zoom);
  }

  private static final int ANIMATOR_ALPHA = 0;
  private static final int ANIMATOR_SCALE = 1;
  private static final long DIM_DELAY_MS = 1800L;
  private static final long HIDE_DELAY_MS = 3500L;

  private final Callback callback;
  private final GestureDetector tapDetector;
  private final ScaleGestureDetector scaleDetector;
  private final Paint bracketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint sunPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF arcRect = new RectF();
  private final float touchSlop;

  private final FactorAnimator alphaAnimator = new FactorAnimator(ANIMATOR_ALPHA, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180L, 0f);
  private final FactorAnimator scaleAnimator = new FactorAnimator(ANIMATOR_SCALE, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180L, 1f);

  private float focusX, focusY;
  private float alphaFactor;
  private float reticleScale = 1f;
  private boolean visible;
  private boolean showExposure;
  private boolean exposureLeft;
  private int exposureMin, exposureMax, exposureIndex;
  private boolean draggingExposure;
  private float exposureDragStartY;
  private int exposureDragStartIndex;
  private boolean pinching;

  private final Runnable dimRunnable = () -> {
    if (visible && !draggingExposure) {
      alphaAnimator.setDuration(260L);
      alphaAnimator.animateTo(.52f);
    }
  };

  private final Runnable hideRunnable = () -> {
    if (visible && !draggingExposure) {
      visible = false;
      alphaAnimator.setDuration(260L);
      alphaAnimator.animateTo(0f);
    }
  };

  public CameraFocusView (Context context, Callback callback) {
    super(context);
    this.callback = callback;
    this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

    bracketPaint.setColor(Color.WHITE);
    bracketPaint.setStyle(Paint.Style.STROKE);
    bracketPaint.setStrokeCap(Paint.Cap.ROUND);
    bracketPaint.setStrokeJoin(Paint.Join.ROUND);
    bracketPaint.setStrokeWidth(Screen.dp(1.5f));

    shadowPaint.setColor(0x66000000);
    shadowPaint.setStyle(Paint.Style.STROKE);
    shadowPaint.setStrokeCap(Paint.Cap.ROUND);
    shadowPaint.setStrokeJoin(Paint.Join.ROUND);
    shadowPaint.setStrokeWidth(Screen.dp(3f));

    linePaint.setColor(0xb8ffffff);
    linePaint.setStyle(Paint.Style.STROKE);
    linePaint.setStrokeCap(Paint.Cap.ROUND);
    linePaint.setStrokeWidth(Screen.dp(1.25f));

    sunPaint.setColor(Color.WHITE);
    sunPaint.setStyle(Paint.Style.STROKE);
    sunPaint.setStrokeCap(Paint.Cap.ROUND);
    sunPaint.setStrokeWidth(Screen.dp(1.4f));

    tapDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
      @Override
      public boolean onSingleTapUp (MotionEvent e) {
        if (!callback.canInteract()) return false;
        showAt(e.getX(), e.getY());
        return true;
      }
    });

    scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
      @Override
      public boolean onScaleBegin (ScaleGestureDetector detector) {
        if (!callback.canInteract()) return false;
        float min = callback.getEffectiveMinZoom();
        float max = callback.getEffectiveMaxZoom();
        if (max <= min + .01f) return false;
        pinching = true;
        return true;
      }

      @Override
      public boolean onScale (ScaleGestureDetector detector) {
        if (!pinching || !callback.canInteract()) return false;
        float min = callback.getEffectiveMinZoom();
        float max = callback.getEffectiveMaxZoom();
        float next = MathUtils.clamp(callback.getCurrentZoom() * detector.getScaleFactor(), min, max);
        callback.onPinchZoom(next);
        return true;
      }

      @Override
      public void onScaleEnd (ScaleGestureDetector detector) {
        pinching = false;
      }
    });
  }

  private void showAt (float x, float y) {
    int w = getWidth(), h = getHeight();
    if (w <= 0 || h <= 0) return;
    float margin = Screen.dp(38f);
    focusX = MathUtils.clamp(x, margin, w - margin);
    focusY = MathUtils.clamp(y, margin, h - margin);
    callback.onFocusRequested(x, y, w, h);
    exposureMin = callback.getExposureMin();
    exposureMax = callback.getExposureMax();
    exposureIndex = Math.max(exposureMin, Math.min(exposureMax, 0));
    showExposure = exposureMax > exposureMin;
    exposureLeft = focusX + Screen.dp(34f) + Screen.dp(20f) + Screen.dp(20f) > w;
    visible = true;
    alphaAnimator.setDuration(140L);
    alphaAnimator.animateTo(1f);
    scaleAnimator.forceFactor(1.24f);
    scaleAnimator.animateTo(1f);
    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    scheduleAutoHide();
    invalidate();
  }

  public void clear () {
    removeCallbacks(dimRunnable);
    removeCallbacks(hideRunnable);
    visible = false;
    draggingExposure = false;
    pinching = false;
    alphaAnimator.forceFactor(0f);
    alphaFactor = 0f;
    invalidate();
  }

  private void scheduleAutoHide () {
    removeCallbacks(dimRunnable);
    removeCallbacks(hideRunnable);
    postDelayed(dimRunnable, DIM_DELAY_MS);
    postDelayed(hideRunnable, HIDE_DELAY_MS);
  }

  private float sliderX () {
    return focusX + (exposureLeft ? -Screen.dp(50f) : Screen.dp(50f));
  }

  private float sliderHalfHeight () {
    return Screen.dp(52f);
  }

  private float exposureSunY () {
    if (exposureMax <= exposureMin) return focusY;
    float norm = (exposureIndex - exposureMin) / (float) (exposureMax - exposureMin);
    return focusY + sliderHalfHeight() * (1f - 2f * norm);
  }

  private boolean hitExposureSlider (float x, float y) {
    if (!visible || !showExposure || alphaFactor <= .05f) return false;
    float sx = sliderX();
    float hh = sliderHalfHeight() + Screen.dp(22f);
    return Math.abs(x - sx) <= Screen.dp(34f) && Math.abs(y - focusY) <= hh;
  }

  @Override
  public boolean onTouchEvent (MotionEvent event) {
    if (!callback.canInteract()) return false;
    int action = event.getActionMasked();
    scaleDetector.onTouchEvent(event);
    if (event.getPointerCount() > 1 || pinching) {
      draggingExposure = false;
      getParent().requestDisallowInterceptTouchEvent(true);
      return true;
    }

    if (action == MotionEvent.ACTION_DOWN) {
      draggingExposure = false;
      if (hitExposureSlider(event.getX(), event.getY())) {
        draggingExposure = true;
        exposureDragStartY = event.getY();
        exposureDragStartIndex = exposureIndex;
        removeCallbacks(dimRunnable);
        removeCallbacks(hideRunnable);
        alphaAnimator.setDuration(120L);
        alphaAnimator.animateTo(1f);
        getParent().requestDisallowInterceptTouchEvent(true);
        return true;
      }
      UI.getContext(getContext()).prepareCameraDragCloseByTouchDown();
      tapDetector.onTouchEvent(event);
      return true;
    }

    if (draggingExposure) {
      if (action == MotionEvent.ACTION_MOVE) {
        float dy = exposureDragStartY - event.getY();
        if (Math.abs(dy) >= touchSlop * .4f && exposureMax > exposureMin) {
          float range = exposureMax - exposureMin;
          float deltaSteps = dy / (sliderHalfHeight() * 2f) * range;
          int next = Math.max(exposureMin, Math.min(exposureMax, Math.round(exposureDragStartIndex + deltaSteps)));
          if (next != exposureIndex) {
            exposureIndex = next;
            callback.onExposureChanged(next);
            invalidate();
          }
        }
        return true;
      }
      if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        draggingExposure = false;
        getParent().requestDisallowInterceptTouchEvent(false);
        scheduleAutoHide();
        return true;
      }
    }

    return tapDetector.onTouchEvent(event);
  }

  @Override
  protected void onDraw (Canvas c) {
    if (alphaFactor <= .005f) return;
    int a = Math.round(255f * alphaFactor);
    float half = Screen.dp(32f) * reticleScale;
    float arm = Screen.dp(13f) * reticleScale;
    float corner = Screen.dp(5f) * reticleScale;
    float left = focusX - half, right = focusX + half, top = focusY - half, bottom = focusY + half;

    shadowPaint.setAlpha(Math.round(0x66 * alphaFactor));
    bracketPaint.setAlpha(a);
    drawBrackets(c, arcRect, left, top, right, bottom, arm, corner, shadowPaint);
    drawBrackets(c, arcRect, left, top, right, bottom, arm, corner, bracketPaint);

    if (showExposure && exposureMax > exposureMin) {
      float sx = sliderX();
      float topY = focusY - sliderHalfHeight();
      float bottomY = focusY + sliderHalfHeight();
      float sunY = exposureSunY();
      float sunGap = Screen.dp(12f);

      linePaint.setAlpha(Math.round(0xb8 * alphaFactor));
      shadowPaint.setAlpha(Math.round(0x55 * alphaFactor));
      if (sunY - sunGap > topY) {
        c.drawLine(sx, topY, sx, sunY - sunGap, shadowPaint);
        c.drawLine(sx, topY, sx, sunY - sunGap, linePaint);
      }
      if (sunY + sunGap < bottomY) {
        c.drawLine(sx, sunY + sunGap, sx, bottomY, shadowPaint);
        c.drawLine(sx, sunY + sunGap, sx, bottomY, linePaint);
      }
      drawSun(c, sx, sunY, Screen.dp(4.2f), Screen.dp(7.6f), a);
    }
  }

  private static void drawBrackets (Canvas c, RectF arcRect, float l, float t, float r, float b, float arm, float cr, Paint p) {
    // Top-left
    c.drawLine(l + cr, t, l + arm, t, p);
    c.drawLine(l, t + cr, l, t + arm, p);
    arcRect.set(l, t, l + cr * 2f, t + cr * 2f);
    c.drawArc(arcRect, 180f, 90f, false, p);
    // Top-right
    c.drawLine(r - arm, t, r - cr, t, p);
    c.drawLine(r, t + cr, r, t + arm, p);
    arcRect.set(r - cr * 2f, t, r, t + cr * 2f);
    c.drawArc(arcRect, 270f, 90f, false, p);
    // Bottom-left
    c.drawLine(l, b - arm, l, b - cr, p);
    c.drawLine(l + cr, b, l + arm, b, p);
    arcRect.set(l, b - cr * 2f, l + cr * 2f, b);
    c.drawArc(arcRect, 90f, 90f, false, p);
    // Bottom-right
    c.drawLine(r, b - arm, r, b - cr, p);
    c.drawLine(r - arm, b, r - cr, b, p);
    arcRect.set(r - cr * 2f, b - cr * 2f, r, b);
    c.drawArc(arcRect, 0f, 90f, false, p);
  }

  private void drawSun (Canvas c, float cx, float cy, float innerR, float outerR, int alpha) {
    sunPaint.setStyle(Paint.Style.STROKE);
    sunPaint.setAlpha(alpha);
    shadowPaint.setAlpha(Math.round(0x55 * (alpha / 255f)));
    c.drawCircle(cx, cy, innerR, shadowPaint);
    c.drawCircle(cx, cy, innerR, sunPaint);
    for (int i = 0; i < 8; i++) {
      double angle = i * Math.PI / 4.0;
      float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
      float x0 = cx + cos * (innerR + Screen.dp(1.6f));
      float y0 = cy + sin * (innerR + Screen.dp(1.6f));
      float x1 = cx + cos * outerR;
      float y1 = cy + sin * outerR;
      c.drawLine(x0, y0, x1, y1, sunPaint);
    }
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    if (id == ANIMATOR_ALPHA) alphaFactor = factor;
    else if (id == ANIMATOR_SCALE) reticleScale = factor;
    invalidate();
  }

  @Override
  public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
    if (id == ANIMATOR_ALPHA) alphaFactor = finalFactor;
    else if (id == ANIMATOR_SCALE) reticleScale = finalFactor;
    invalidate();
  }
}
