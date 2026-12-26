/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.miniapp;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.util.GlassPalette;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.core.ColorUtils;

/**
 * Calm, 120fps-friendly ambient header backdrop behind the floating Mini App glass pill.
 * Prefers the bot's explicit {@code web_app_set_header_color}; otherwise performs a single
 * one-shot GPU {@link PixelCopy} on page load / screen change (never during scrolling) and
 * smoothly cross-fades to a velvety vertical gradient of that single detected tone.
 */
public final class MiniAppHeaderBackdropView extends View {
  private static final int SAMPLE_W = 24;
  private static final int SAMPLE_H = 4;
  private static final long COLOR_TRANSITION_MS = 260L;

  private final Paint gradientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Rect srcRect = new Rect();
  private final int[] winPos = new int[2];
  private final Handler mainHandler = new Handler(Looper.getMainLooper());

  private @Nullable Bitmap sampleBuffer;
  private final int[] rawPixels = new int[SAMPLE_W * SAMPLE_H];
  private final int[] rowColors = new int[SAMPLE_W];

  private int explicitHeaderColor;
  private boolean hasExplicitHeaderColor;
  private boolean hasSample;
  private int currentColor;
  private int targetColor;
  private int lastGradientHeight = -1;
  private int lastGradientColor;
  private @Nullable ValueAnimator colorAnimator;
  private boolean copyInFlight;
  private boolean released;
  private @Nullable Runnable onUpdatedListener;

  public MiniAppHeaderBackdropView (@NonNull Context context) {
    super(context);
    setClickable(false);
    setFocusable(false);
    currentColor = targetColor = Theme.getColor(ColorId.filling);
    dividerPaint.setStrokeWidth(Math.max(1f, Screen.dp(0.5f)));
  }

  public void setOnUpdatedListener (@Nullable Runnable listener) {
    this.onUpdatedListener = listener;
  }

  /** Uses the official Telegram Mini App {@code header_bg_color} with a smooth cross-fade. */
  public void setExplicitHeaderColor (int color) {
    int opaque = color | 0xff000000;
    hasExplicitHeaderColor = true;
    explicitHeaderColor = opaque;
    animateToColor(opaque);
  }

  public void applyTheme () {
    if (!hasExplicitHeaderColor && !hasSample) {
      animateToColor(Theme.getColor(ColorId.filling));
    }
  }

  public float getDominantLuminance () {
    return (float) GlassPalette.luminance(currentColor);
  }

  public int getDominantColor () {
    return currentColor;
  }

  /**
   * Performs a one-shot asynchronous GPU {@link PixelCopy} of a thin strip along the top edge
   * of {@code targetView} to detect its calm dominant color. Never called per scroll frame.
   */
  public void sampleFromWindow (@Nullable Activity activity, @Nullable View targetView) {
    if (released || copyInFlight || hasExplicitHeaderColor || activity == null || targetView == null) {
      return;
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      return;
    }
    if (targetView.getWidth() <= 0 || targetView.getHeight() < SAMPLE_H || !targetView.isShown()) {
      return;
    }
    Window window = activity.getWindow();
    if (window == null || window.getDecorView() == null) {
      return;
    }
    View decor = window.getDecorView();
    targetView.getLocationInWindow(winPos);
    int left = Math.max(0, winPos[0]);
    int top = Math.max(0, winPos[1] + 2);
    int right = Math.min(decor.getWidth(), winPos[0] + targetView.getWidth());
    int bottom = Math.min(decor.getHeight(), top + Math.max(SAMPLE_H, 6));
    if (right - left < 8 || bottom - top < 2) {
      return;
    }
    if (sampleBuffer == null) {
      sampleBuffer = Bitmap.createBitmap(SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888);
    }
    srcRect.set(left, top, right, bottom);
    copyInFlight = true;
    try {
      PixelCopy.request(window, srcRect, sampleBuffer, copyResult -> {
        copyInFlight = false;
        if (released || hasExplicitHeaderColor || copyResult != PixelCopy.SUCCESS || sampleBuffer == null || sampleBuffer.isRecycled()) {
          return;
        }
        processSampleBuffer();
      }, mainHandler);
    } catch (Throwable ignored) {
      copyInFlight = false;
    }
  }

  private void processSampleBuffer () {
    if (sampleBuffer == null || sampleBuffer.isRecycled()) {
      return;
    }
    sampleBuffer.getPixels(rawPixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H);
    boolean anyOpaque = false;
    for (int x = 0; x < SAMPLE_W; x++) {
      long rSum = 0, gSum = 0, bSum = 0;
      for (int y = 0; y < SAMPLE_H; y++) {
        int c = rawPixels[y * SAMPLE_W + x];
        if (Color.alpha(c) > 0) {
          anyOpaque = true;
        }
        rSum += (c >> 16) & 0xff;
        gSum += (c >> 8) & 0xff;
        bSum += c & 0xff;
      }
      rowColors[x] = 0xff000000
        | (((int) ((rSum + SAMPLE_H / 2) / SAMPLE_H)) << 16)
        | (((int) ((gSum + SAMPLE_H / 2) / SAMPLE_H)) << 8)
        | ((int) ((bSum + SAMPLE_H / 2) / SAMPLE_H));
    }
    if (!anyOpaque) {
      return;
    }
    int fallback = hasExplicitHeaderColor ? explicitHeaderColor : Theme.getColor(ColorId.filling);
    int detected = MiniAppBubbleMath.blendDominantColor(rowColors, fallback);
    boolean firstSample = !hasSample;
    hasSample = true;
    if (firstSample) {
      cancelColorAnimator();
      currentColor = targetColor = detected;
      lastGradientHeight = -1;
      invalidate();
      notifyUpdated();
    } else if (colorDistance(detected, targetColor) > 10) {
      animateToColor(detected);
    }
  }

  private static int colorDistance (int a, int b) {
    return Math.abs(((a >> 16) & 0xff) - ((b >> 16) & 0xff))
      + Math.abs(((a >> 8) & 0xff) - ((b >> 8) & 0xff))
      + Math.abs((a & 0xff) - (b & 0xff));
  }

  private void animateToColor (int newTarget) {
    if (newTarget == targetColor) {
      return;
    }
    targetColor = newTarget;
    cancelColorAnimator();
    final int start = currentColor;
    ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
    anim.setDuration(COLOR_TRANSITION_MS);
    anim.setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR);
    anim.addUpdateListener(a -> {
      float t = (Float) a.getAnimatedValue();
      currentColor = MiniAppBubbleMath.lerpColor(start, newTarget, t);
      lastGradientHeight = -1;
      invalidate();
      notifyUpdated();
    });
    colorAnimator = anim;
    anim.start();
  }

  private void cancelColorAnimator () {
    if (colorAnimator != null) {
      colorAnimator.cancel();
      colorAnimator = null;
    }
  }

  private void notifyUpdated () {
    if (onUpdatedListener != null) {
      onUpdatedListener.run();
    }
  }

  @Override
  protected void onDraw (Canvas canvas) {
    drawContent(canvas, 1f);
  }

  /** Draws the smooth velvety vertical gradient of {@code currentColor} + subtle bottom hairline. */
  public void drawContent (Canvas canvas, float opacity) {
    int w = getWidth();
    int h = getHeight();
    if (w <= 0 || h <= 0 || opacity <= 0.005f) {
      return;
    }
    int base = currentColor | 0xff000000;
    boolean isDarkSurface = GlassPalette.luminance(base) < 0.35;
    int topTone = isDarkSurface
      ? MiniAppBubbleMath.lerpColor(base, Color.BLACK, 0.14f)
      : MiniAppBubbleMath.lerpColor(base, Color.BLACK, 0.04f);

    if (lastGradientHeight != h || lastGradientColor != base) {
      lastGradientHeight = h;
      lastGradientColor = base;
      gradientPaint.setShader(new LinearGradient(
        0f, 0f, 0f, h,
        topTone,
        base,
        Shader.TileMode.CLAMP
      ));
    }
    gradientPaint.setAlpha(Math.round(255f * opacity));
    canvas.drawRect(0f, 0f, w, h, gradientPaint);
    gradientPaint.setAlpha(255);

    // Subtle hairline at the WebView seam so scrolling content always terminates cleanly.
    int hairline = isDarkSurface ? 0x1cffffff : 0x14000000;
    dividerPaint.setColor(ColorUtils.alphaColor(opacity, hairline));
    float y = h - dividerPaint.getStrokeWidth() * 0.5f;
    canvas.drawLine(0f, y, w, y, dividerPaint);
  }

  public void release () {
    released = true;
    onUpdatedListener = null;
    cancelColorAnimator();
    if (sampleBuffer != null) {
      sampleBuffer.recycle();
      sampleBuffer = null;
    }
  }
}
