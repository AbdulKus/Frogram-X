/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.miniapp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.util.GlassPalette;

import me.vkryl.core.ColorUtils;

/**
 * Ambient color extension sitting behind the floating mini-app glass header.
 * Samples the top edge of the WebView into a tiny horizontally smoothed strip and blends it
 * upward into a single calm dominant tone so there is never a harsh black/white band behind glass.
 */
public final class MiniAppHeaderBackdropView extends View {
  private static final int SAMPLE_W = 24;
  private static final int SAMPLE_H = 6;
  private static final long MIN_SAMPLE_INTERVAL_MS = 160L;

  private final Paint stripPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final Paint meltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Rect dstRect = new Rect();

  private @Nullable Bitmap sampleBuffer;
  private @Nullable Canvas sampleCanvas;
  private @Nullable Bitmap stripBitmap;
  private final int[] rawPixels = new int[SAMPLE_W * SAMPLE_H];
  private final int[] topRow = new int[SAMPLE_W];

  private boolean hasSample;
  private int explicitHeaderColor;
  private boolean hasExplicitHeaderColor;
  private int dominantColor;
  private int lastGradientHeight = -1;
  private int lastGradientColor;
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
        lastGradientHeight = -1;
        invalidate();
        notifyUpdated();
      }
    }
  }

  public void applyTheme () {
    if (!hasSample && !hasExplicitHeaderColor) {
      dominantColor = Theme.getColor(ColorId.filling);
      lastGradientHeight = -1;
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

  /** Samples the top pixels of the live WebView into a tiny horizontally blurred strip. */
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
        sampleBuffer = Bitmap.createBitmap(SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888);
        sampleCanvas = new Canvas(sampleBuffer);
      }
      int fallback = hasExplicitHeaderColor ? explicitHeaderColor : Theme.getColor(ColorId.filling);
      sampleBuffer.eraseColor(fallback | 0xff000000);
      int save = sampleCanvas.save();
      float scale = SAMPLE_W / (float) webView.getWidth();
      // WebView.draw() already renders at its current scroll offset.
      sampleCanvas.scale(scale, scale);
      webView.draw(sampleCanvas);
      sampleCanvas.restoreToCount(save);

      sampleBuffer.getPixels(rawPixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H);
      boolean anyOpaqueContent = false;
      for (int x = 0; x < SAMPLE_W; x++) {
        long rSum = 0, gSum = 0, bSum = 0;
        for (int y = 0; y < SAMPLE_H; y++) {
          int c = rawPixels[y * SAMPLE_W + x];
          if (Color.alpha(c) > 0) {
            anyOpaqueContent = true;
          }
          rSum += (c >> 16) & 0xff;
          gSum += (c >> 8) & 0xff;
          bSum += c & 0xff;
        }
        topRow[x] = 0xff000000
          | (((int) ((rSum + SAMPLE_H / 2) / SAMPLE_H)) << 16)
          | (((int) ((gSum + SAMPLE_H / 2) / SAMPLE_H)) << 8)
          | ((int) ((bSum + SAMPLE_H / 2) / SAMPLE_H));
      }
      if (!anyOpaqueContent) {
        return;
      }

      int[] smoothed = MiniAppBubbleMath.smoothHorizontalColors(topRow, 3);
      int nextDominant = MiniAppBubbleMath.blendDominantColor(smoothed, fallback);
      if (stripBitmap == null) {
        stripBitmap = Bitmap.createBitmap(SAMPLE_W, 1, Bitmap.Config.ARGB_8888);
      }
      stripBitmap.setPixels(smoothed, 0, SAMPLE_W, 0, 0, SAMPLE_W, 1);

      hasSample = true;
      dominantColor = nextDominant;
      lastGradientHeight = -1;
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

  /** Draws the ambient top gradient with an explicit opacity without allocating a saveLayer. */
  public void drawContent (Canvas canvas, float opacity) {
    int w = getWidth();
    int h = getHeight();
    if (w <= 0 || h <= 0 || opacity <= 0.005f) {
      return;
    }
    int base = ColorUtils.alphaColor(opacity, dominantColor | 0xff000000);
    // 1. Calm solid dominant tone as the base behind the status bar and glass pill.
    meltPaint.setShader(null);
    meltPaint.setColor(base);
    canvas.drawRect(0f, 0f, w, h, meltPaint);

    // 2. If we have a live horizontal sample, seamlessly extend the page's top colors
    //    at the bottom boundary and melt them upward into the single dominant tone.
    if (hasSample && stripBitmap != null && !stripBitmap.isRecycled()) {
      dstRect.set(0, 0, w, h);
      stripPaint.setAlpha(Math.round(255f * opacity));
      canvas.drawBitmap(stripBitmap, null, dstRect, stripPaint);
      int opaqueBase = dominantColor | 0xff000000;
      if (lastGradientHeight != h || lastGradientColor != opaqueBase) {
        lastGradientHeight = h;
        lastGradientColor = opaqueBase;
        meltPaint.setShader(new LinearGradient(
          0f, 0f, 0f, h,
          new int[] {
            opaqueBase,
            ColorUtils.alphaColor(0.86f, opaqueBase),
            ColorUtils.alphaColor(0.32f, opaqueBase),
            ColorUtils.alphaColor(0f, opaqueBase)
          },
          new float[] { 0f, 0.34f, 0.72f, 1f },
          Shader.TileMode.CLAMP
        ));
      }
      meltPaint.setAlpha(Math.round(255f * opacity));
      canvas.drawRect(0f, 0f, w, h, meltPaint);
      meltPaint.setAlpha(255);
    }
  }

  public void release () {
    onUpdatedListener = null;
    if (stripBitmap != null) {
      stripBitmap.recycle();
      stripBitmap = null;
    }
    if (sampleBuffer != null) {
      sampleBuffer.recycle();
      sampleBuffer = null;
      sampleCanvas = null;
    }
  }
}
