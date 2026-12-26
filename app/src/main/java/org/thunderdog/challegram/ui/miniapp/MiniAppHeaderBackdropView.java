/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.miniapp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.View;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.util.GlassPalette;

/**
 * Hardware-friendly ambient backdrop extending the Mini App's top edge behind the floating
 * glass header and status bar. Uses asynchronous {@link PixelCopy} on Android 8+ so it never
 * calls software {@code WebView.draw()} on the UI thread, preventing Chromium tile glitches
 * and WebGL/game frame drops.
 */
public final class MiniAppHeaderBackdropView extends View {
  private static final int FIELD_W = 192;
  private static final int FIELD_H = 24;
  private static final int SAMPLE_H = 4;
  private static final long MIN_COPY_INTERVAL_MS = 180L;

  private final Paint fieldPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final Rect dstRect = new Rect();
  private final Rect srcRect = new Rect();
  private final int[] winPos = new int[2];
  private final Handler mainHandler = new Handler(Looper.getMainLooper());

  private @Nullable Bitmap sampleBuffer;
  private @Nullable Bitmap fieldBitmap;
  private final int[] rawPixels = new int[FIELD_W * SAMPLE_H];
  private final int[] sharpRow = new int[FIELD_W];
  private final int[] fieldPixels = new int[FIELD_W * FIELD_H];

  private boolean hasSample;
  private int explicitHeaderColor;
  private boolean hasExplicitHeaderColor;
  private int dominantColor;
  private long lastCopyTime;
  private boolean copyInFlight;
  private boolean released;
  private @Nullable Runnable onUpdatedListener;

  public MiniAppHeaderBackdropView (@NonNull Context context) {
    super(context);
    setClickable(false);
    setFocusable(false);
    dominantColor = Theme.getColor(ColorId.filling);
  }

  public void setOnUpdatedListener (@Nullable Runnable listener) {
    this.onUpdatedListener = listener;
  }

  public void setExplicitHeaderColor (int color) {
    int opaque = color | 0xff000000;
    if (!hasExplicitHeaderColor || explicitHeaderColor != opaque) {
      hasExplicitHeaderColor = true;
      explicitHeaderColor = opaque;
      if (!hasSample) {
        dominantColor = opaque;
        invalidate();
        notifyUpdated();
      }
    }
  }

  public void applyTheme () {
    if (!hasSample && !hasExplicitHeaderColor) {
      dominantColor = Theme.getColor(ColorId.filling);
      invalidate();
      notifyUpdated();
    }
  }

  public float getDominantLuminance () {
    return (float) GlassPalette.luminance(dominantColor);
  }

  public int getDominantColor () {
    return dominantColor;
  }

  /**
   * Asynchronously copies a thin strip from the top visible edge of {@code targetView} via GPU
   * {@link PixelCopy} without touching Chromium's software rendering path or blocking the UI thread.
   */
  public void sampleFromWindow (@Nullable Activity activity, @Nullable View targetView, boolean force) {
    if (released || copyInFlight || activity == null || targetView == null) {
      return;
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
      return;
    }
    if (targetView.getWidth() <= 0 || targetView.getHeight() < SAMPLE_H || !targetView.isShown()) {
      return;
    }
    long now = SystemClock.uptimeMillis();
    if (!force && now - lastCopyTime < MIN_COPY_INTERVAL_MS) {
      return;
    }
    Window window = activity.getWindow();
    if (window == null || window.getDecorView() == null) {
      return;
    }
    View decor = window.getDecorView();
    targetView.getLocationInWindow(winPos);
    int left = Math.max(0, winPos[0]);
    int top = Math.max(0, winPos[1] + 1);
    int right = Math.min(decor.getWidth(), winPos[0] + targetView.getWidth());
    int bottom = Math.min(decor.getHeight(), top + Math.max(SAMPLE_H, 6));
    if (right - left < 8 || bottom - top < 2) {
      return;
    }
    if (sampleBuffer == null) {
      sampleBuffer = Bitmap.createBitmap(FIELD_W, SAMPLE_H, Bitmap.Config.ARGB_8888);
    }
    srcRect.set(left, top, right, bottom);
    lastCopyTime = now;
    copyInFlight = true;
    try {
      PixelCopy.request(window, srcRect, sampleBuffer, copyResult -> {
        copyInFlight = false;
        if (released || copyResult != PixelCopy.SUCCESS || sampleBuffer == null || sampleBuffer.isRecycled()) {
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
    sampleBuffer.getPixels(rawPixels, 0, FIELD_W, 0, 0, FIELD_W, SAMPLE_H);
    boolean anyOpaque = false;
    for (int x = 0; x < FIELD_W; x++) {
      // Blend row 0 & row 1 lightly to keep exact seam color while suppressing 1px aliasing.
      int c0 = rawPixels[x];
      int c1 = rawPixels[FIELD_W + x];
      if (Color.alpha(c0) > 0 || Color.alpha(c1) > 0) {
        anyOpaque = true;
      }
      int r = ((((c0 >> 16) & 0xff) * 3) + ((c1 >> 16) & 0xff) + 2) >> 2;
      int g = ((((c0 >> 8) & 0xff) * 3) + ((c1 >> 8) & 0xff) + 2) >> 2;
      int b = (((c0 & 0xff) * 3) + (c1 & 0xff) + 2) >> 2;
      sharpRow[x] = 0xff000000 | (r << 16) | (g << 8) | b;
    }
    if (!anyOpaque) {
      return;
    }
    int fallback = hasExplicitHeaderColor ? explicitHeaderColor : Theme.getColor(ColorId.filling);
    int nextDominant = MiniAppBubbleMath.blendDominantColor(sharpRow, fallback);
    MiniAppBubbleMath.buildVerticalExtensionField(sharpRow, FIELD_W, FIELD_H, nextDominant, fieldPixels);
    if (fieldBitmap == null || fieldBitmap.isRecycled()) {
      fieldBitmap = Bitmap.createBitmap(FIELD_W, FIELD_H, Bitmap.Config.ARGB_8888);
    }
    fieldBitmap.setPixels(fieldPixels, 0, FIELD_W, 0, 0, FIELD_W, FIELD_H);
    hasSample = true;
    dominantColor = nextDominant;
    invalidate();
    notifyUpdated();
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

  /** Draws the continuous pixel-to-dominant gradient without allocating a saveLayer. */
  public void drawContent (Canvas canvas, float opacity) {
    int w = getWidth();
    int h = getHeight();
    if (w <= 0 || h <= 0 || opacity <= 0.005f) {
      return;
    }
    if (hasSample && fieldBitmap != null && !fieldBitmap.isRecycled()) {
      dstRect.set(0, 0, w, h);
      fieldPaint.setAlpha(Math.round(255f * opacity));
      canvas.drawBitmap(fieldBitmap, null, dstRect, fieldPaint);
      fieldPaint.setAlpha(255);
    } else {
      fieldPaint.setColor(dominantColor | 0xff000000);
      fieldPaint.setAlpha(Math.round(255f * opacity));
      canvas.drawRect(0f, 0f, w, h, fieldPaint);
      fieldPaint.setAlpha(255);
    }
  }

  public void release () {
    released = true;
    onUpdatedListener = null;
    if (fieldBitmap != null) {
      fieldBitmap.recycle();
      fieldBitmap = null;
    }
    if (sampleBuffer != null) {
      sampleBuffer.recycle();
      sampleBuffer = null;
    }
  }
}
