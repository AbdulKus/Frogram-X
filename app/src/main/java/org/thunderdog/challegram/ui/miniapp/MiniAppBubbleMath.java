/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.miniapp;

/** Pure geometry and animation-phase helpers for floating mini-app bubbles and header morphs. */
public final class MiniAppBubbleMath {
  public static final float BUBBLE_SIZE_DP = 52f;
  public static final float EDGE_MARGIN_DP = 10f;
  public static final float STACK_GAP_DP = 8f;
  public static final float DISMISS_SIZE_DP = 56f;
  public static final float DISMISS_BOTTOM_MARGIN_DP = 24f;
  public static final float DISMISS_CAPTURE_RADIUS_DP = 76f;
  public static final float DEFAULT_VERTICAL_FRACTION = 0.38f;
  public static final int MAX_MINIMIZED_APPS = 4;

  private MiniAppBubbleMath () { }

  public static float clamp (float value, float min, float max) {
    return max <= min ? min : Math.max(min, Math.min(max, value));
  }

  public static float smooth (float t) {
    float x = clamp(t, 0f, 1f);
    return x * x * (3f - 2f * x);
  }

  public static float lerp (float from, float to, float t) {
    return from + (to - from) * t;
  }

  public static float easeOutCubic (float t) {
    float inv = 1f - clamp(t, 0f, 1f);
    return 1f - inv * inv * inv;
  }

  public static float easeInOutCubic (float t) {
    float x = clamp(t, 0f, 1f);
    return x < 0.5f ? 4f * x * x * x : 1f - (float) Math.pow(-2f * x + 2f, 3) / 2f;
  }

  /**
   * Computes the vertical top position for a bubble slot in the stack.
   * When there is room below the anchor bubble, subsequent bubbles stack downward;
   * otherwise they flip upward so every bubble stays strictly inside [minY, maxY].
   */
  public static float stackBubbleY (float anchorY, int slotIndex, int bubbleSize, int gap, float minY, float maxY, int totalCount) {
    if (slotIndex <= 0 || totalCount <= 1) {
      return clamp(anchorY, minY, maxY);
    }
    int step = bubbleSize + gap;
    float totalExtra = (totalCount - 1) * step;
    boolean stackUp = anchorY + totalExtra > maxY && anchorY - totalExtra >= minY;
    float y = stackUp ? anchorY - slotIndex * step : anchorY + slotIndex * step;
    return clamp(y, minY, maxY);
  }

  /** Returns true if the bubble center is within the bottom dismiss target's capture radius. */
  public static boolean isInDismissZone (float bubbleCenterX, float bubbleCenterY,
                                         float dismissCenterX, float dismissCenterY,
                                         float captureRadius) {
    float dx = bubbleCenterX - dismissCenterX;
    float dy = bubbleCenterY - dismissCenterY;
    return dx * dx + dy * dy <= captureRadius * captureRadius;
  }

  /** Morph progress for header shell width/position when opening (0..1) or closing (1..0). */
  public static float openShellScaleX (float openFactor) {
    return lerp(0.90f, 1f, easeOutCubic(openFactor));
  }

  /** Corner radius of the full-screen mini-app card as it morphs between full screen and bubble. */
  public static float morphCornerRadius (float minimizeFactor, float fullRadiusPx, float bubbleSizePx) {
    float endRadius = bubbleSizePx * 0.5f;
    float e = smooth(minimizeFactor / 0.65f);
    return lerp(fullRadiusPx, endRadius, e);
  }

  /** Opacity of the mini-app header inner controls (Close, Back, Title) during minimize (0..1). */
  public static float headerControlsAlpha (float minimizeFactor) {
    return 1f - smooth(minimizeFactor / 0.34f);
  }

  /** Opacity of the minimize chevron during minimize (lingers slightly longer than title). */
  public static float headerChevronAlpha (float minimizeFactor) {
    return 1f - smooth((minimizeFactor - 0.08f) / 0.44f);
  }

  /** Opacity of the floating glass header shell itself during minimize (0..1). */
  public static float headerShellAlpha (float minimizeFactor) {
    return 1f - smooth((minimizeFactor - 0.12f) / 0.42f);
  }

  /** Opacity of the live WebView content during minimize (0..1). */
  public static float contentAlpha (float minimizeFactor) {
    return 1f - smooth((minimizeFactor - 0.22f) / 0.48f);
  }

  /** Opacity of the circular bot avatar inside the morphing card / bubble (0..1). */
  public static float avatarOverlayAlpha (float minimizeFactor) {
    return smooth((minimizeFactor - 0.28f) / 0.48f);
  }

  /** Opacity of the backdrop dim scrim during open and minimize transitions. */
  public static float scrimAlpha (float openFactor, float minimizeFactor) {
    return 0.34f * clamp(openFactor, 0f, 1f) * (1f - clamp(minimizeFactor, 0f, 1f));
  }

  /** Interpolates a scalar rect edge smoothly during minimize (0 = full, 1 = bubble). */
  public static float morphEdge (float fullEdge, float bubbleEdge, float minimizeFactor) {
    return lerp(fullEdge, bubbleEdge, easeInOutCubic(minimizeFactor));
  }

  /** Clamps the collapsible header backdrop reveal offset inside [0, maxOffset]. */
  public static float clampRevealOffset (float offset, float maxOffset) {
    return clamp(offset, 0f, Math.max(0f, maxOffset));
  }

  /**
   * Computes a balanced translucent light-theme veil alpha for the floating mini-app glass pill.
   * Bright/colorful web headers stay airy and translucent, while darker web headers get slightly
   * more veil to keep dark glass foreground ink legible.
   */
  public static float miniAppLightVeil (float backdropLuminance) {
    float t = clamp(backdropLuminance / 0.65f, 0f, 1f);
    return lerp(0.62f, 0.38f, t);
  }

  /** Smooths a horizontal row of ARGB colors with a symmetric clamped box blur of the given radius. */
  public static int[] smoothHorizontalColorsRadius (int[] source, int radius, int passes) {
    if (source == null || source.length == 0) {
      return new int[0];
    }
    int n = source.length;
    int rClamped = Math.max(1, Math.min(radius, n));
    int[] cur = new int[n];
    System.arraycopy(source, 0, cur, 0, n);
    int[] next = new int[n];
    for (int p = 0; p < passes; p++) {
      for (int i = 0; i < n; i++) {
        int rSum = 0, gSum = 0, bSum = 0, count = 0;
        int start = Math.max(0, i - rClamped);
        int end = Math.min(n - 1, i + rClamped);
        for (int j = start; j <= end; j++) {
          int c = cur[j];
          rSum += (c >> 16) & 0xff;
          gSum += (c >> 8) & 0xff;
          bSum += c & 0xff;
          count++;
        }
        next[i] = 0xff000000 | ((rSum / count) << 16) | ((gSum / count) << 8) | (bSum / count);
      }
      int[] tmp = cur;
      cur = next;
      next = tmp;
    }
    return cur;
  }

  /** Linearly blends two opaque ARGB colors. */
  public static int lerpColor (int a, int b, float t) {
    float x = clamp(t, 0f, 1f);
    int r = Math.round(((a >> 16) & 0xff) * (1f - x) + ((b >> 16) & 0xff) * x);
    int g = Math.round(((a >> 8) & 0xff) * (1f - x) + ((b >> 8) & 0xff) * x);
    int bl = Math.round((a & 0xff) * (1f - x) + (b & 0xff) * x);
    return 0xff000000 | (r << 16) | (g << 8) | bl;
  }

  /**
   * Builds a seamless vertical color-extension field from a real-time top-edge pixel row:
   * - bottom row (adjacent to the WebView) matches the page pixel-for-pixel (no hard seam),
   * - lower/middle rows progressively blur horizontally (soft -> wide),
   * - top row (behind the status bar) melts smoothly into the calm dominant average tone.
   */
  public static void buildVerticalExtensionField (int[] sharpRow, int fieldW, int fieldH, int dominantColor, int[] outPixels) {
    if (sharpRow == null || sharpRow.length < fieldW || fieldW <= 0 || fieldH <= 0 || outPixels.length < fieldW * fieldH) {
      return;
    }
    int softRadius = Math.max(2, fieldW / 28);
    int wideRadius = Math.max(6, fieldW / 8);
    int[] softRow = smoothHorizontalColorsRadius(sharpRow, softRadius, 2);
    int[] wideRow = smoothHorizontalColorsRadius(softRow, wideRadius, 2);
    int dom = dominantColor | 0xff000000;
    float denom = Math.max(1f, fieldH - 1f);
    for (int y = 0; y < fieldH; y++) {
      // u = 0 at the very top (status bar), u = 1 at the exact WebView top boundary.
      float u = y / denom;
      int rowOffset = y * fieldW;
      if (u >= 0.72f) {
        // Bottom 28%: exact pixel-for-pixel match melting quickly into soft horizontal blur.
        float t = smooth((1f - u) / 0.28f);
        for (int x = 0; x < fieldW; x++) {
          outPixels[rowOffset + x] = lerpColor(sharpRow[x] | 0xff000000, softRow[x], t);
        }
      } else if (u >= 0.34f) {
        // Middle 38%: soft blur melting into wide ambient blur.
        float t = smooth((0.72f - u) / 0.38f);
        for (int x = 0; x < fieldW; x++) {
          outPixels[rowOffset + x] = lerpColor(softRow[x], wideRow[x], t);
        }
      } else {
        // Top 34%: wide ambient blur melting into the single calm dominant color.
        float t = smooth((0.34f - u) / 0.34f);
        for (int x = 0; x < fieldW; x++) {
          outPixels[rowOffset + x] = lerpColor(wideRow[x], dom, t);
        }
      }
    }
  }

  /** Smooths a horizontal row of ARGB colors with clamped edges so colors blend seamlessly. */
  public static int[] smoothHorizontalColors (int[] source, int passes) {
    if (source == null || source.length == 0) {
      return new int[0];
    }
    int n = source.length;
    int[] cur = new int[n];
    System.arraycopy(source, 0, cur, 0, n);
    int[] next = new int[n];
    for (int p = 0; p < passes; p++) {
      for (int i = 0; i < n; i++) {
        int left = cur[Math.max(0, i - 1)];
        int mid = cur[i];
        int right = cur[Math.min(n - 1, i + 1)];
        int r = (((left >> 16) & 0xff) + ((mid >> 16) & 0xff) * 2 + ((right >> 16) & 0xff) + 2) >> 2;
        int g = (((left >> 8) & 0xff) + ((mid >> 8) & 0xff) * 2 + ((right >> 8) & 0xff) + 2) >> 2;
        int b = ((left & 0xff) + (mid & 0xff) * 2 + (right & 0xff) + 2) >> 2;
        next[i] = 0xff000000 | (r << 16) | (g << 8) | b;
      }
      int[] tmp = cur;
      cur = next;
      next = tmp;
    }
    return cur;
  }

  /** Computes the single opaque dominant top color to melt the horizontal gradient into. */
  public static int blendDominantColor (int[] colors, int fallback) {
    if (colors == null || colors.length == 0) {
      return fallback | 0xff000000;
    }
    long rSum = 0, gSum = 0, bSum = 0;
    for (int c : colors) {
      rSum += (c >> 16) & 0xff;
      gSum += (c >> 8) & 0xff;
      bSum += c & 0xff;
    }
    int n = colors.length;
    int r = (int) ((rSum + n / 2) / n);
    int g = (int) ((gSum + n / 2) / n);
    int b = (int) ((bSum + n / 2) / n);
    return 0xff000000 | (r << 16) | (g << 8) | b;
  }

  /**
   * Returns the index of the least-recently-used minimized session so eviction can keep
   * the visual bubble stack order completely stable when tapping/minimizing bubbles.
   */
  public static int pickOldestMinimizedIndex (boolean[] minimized, long[] lastUsedAt) {
    int count = Math.min(minimized.length, lastUsedAt.length);
    int oldestIndex = -1;
    long oldestTime = Long.MAX_VALUE;
    for (int i = 0; i < count; i++) {
      if (minimized[i] && lastUsedAt[i] < oldestTime) {
        oldestTime = lastUsedAt[i];
        oldestIndex = i;
      }
    }
    return oldestIndex;
  }
}
