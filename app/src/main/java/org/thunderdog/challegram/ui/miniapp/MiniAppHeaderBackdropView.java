/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.miniapp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.util.GlassPalette;

/**
 * Real-time pixel-continuous ambient backdrop extending the WebView's live top edge behind
 * the floating glass header and status bar: exact 1:1 color match at the seam fading upward
 * through progressive horizontal blur into a single calm dominant tone.
 */
public final class MiniAppHeaderBackdropView extends View {
  private static final int FIELD_W = 192;
  private static final int FIELD_H = 24;
  private static final int SAMPLE_H = 3;
  private static final long MIN_SAMPLE_INTERVAL_MS = 16L;

  private final Paint fieldPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final Rect dstRect = new Rect();

  private @Nullable Bitmap sampleBuffer;
  private @Nullable Canvas sampleCanvas;
  private @Nullable Bitmap fieldBitmap;
  private final int[] rawPixels = new int[FIELD_W * SAMPLE_H];
  private final int[] sharpRow = new int[FIELD_W];
  private final int[] fieldPixels = new int[FIELD_W * FIELD_H];

  private boolean hasSample;
  private int explicitHeaderColor;
  private boolean hasExplicitHeaderColor;
  private int dominantColor;
  private long lastSampleTime;
  private boolean sampling;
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

  /** Samples the live top pixels of the WebView and rebuilds the continuous blur extension field. */
  public void sampleFromWebView (@Nullable WebView webView, boolean force) {
    if (sampling || webView == null || webView.getWidth() <= 0 || webView.getHeight() <= 0) {
      return;
    }
    long now = SystemClock.uptimeMillis();
    if (!force && now - lastSampleTime < MIN_SAMPLE_INTERVAL_MS) {
      return;
    }
    lastSampleTime = now;
    sampling = true;
    try {
      if (sampleBuffer == null) {
        sampleBuffer = Bitmap.createBitmap(FIELD_W, SAMPLE_H, Bitmap.Config.ARGB_8888);
        sampleCanvas = new Canvas(sampleBuffer);
      }
      int fallback = hasExplicitHeaderColor ? explicitHeaderColor : Theme.getColor(ColorId.filling);
      sampleBuffer.eraseColor(fallback | 0xff000000);
      int save = sampleCanvas.save();
      float scale = FIELD_W / (float) webView.getWidth();
      // WebView.draw() already renders at its current scroll offset.
      sampleCanvas.scale(scale, scale);
      webView.draw(sampleCanvas);
      sampleCanvas.restoreToCount(save);

      sampleBuffer.getPixels(rawPixels, 0, FIELD_W, 0, 0, FIELD_W, SAMPLE_H);
      boolean anyOpaque = false;
      for (int x = 0; x < FIELD_W; x++) {
        // Take the exact topmost visible pixel row averaged subtly with row 1 to suppress 1px aliasing.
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

      int nextDominant = MiniAppBubbleMath.blendDominantColor(sharpRow, fallback);
      MiniAppBubbleMath.buildVerticalExtensionField(sharpRow, FIELD_W, FIELD_H, nextDominant, fieldPixels);
      if (fieldBitmap == null) {
        fieldBitmap = Bitmap.createBitmap(FIELD_W, FIELD_H, Bitmap.Config.ARGB_8888);
      }
      fieldBitmap.setPixels(fieldPixels, 0, FIELD_W, 0, 0, FIELD_W, FIELD_H);

      hasSample = true;
      dominantColor = nextDominant;
      invalidate();
      notifyUpdated();
    } catch (Throwable ignored) {
      // Fall back to explicit header color or theme fill if WebView cannot draw right now.
    } finally {
      sampling = false;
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
    onUpdatedListener = null;
    if (fieldBitmap != null) {
      fieldBitmap.recycle();
      fieldBitmap = null;
    }
    if (sampleBuffer != null) {
      sampleBuffer.recycle();
      sampleBuffer = null;
      sampleCanvas = null;
    }
  }
}
