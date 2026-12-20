package org.thunderdog.challegram.player;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.MathUtils;

/** Front light lives below the preview and controls, outside the encoded surface. */
final class RecordScreenFlash extends View {
  private static final float SOLID_EDGE = .76f;
  private static final float FEATHER_DP = 44f;
  private static final long REVEAL_MS = 280L;

  private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
  private final ValueAnimator reveal = ValueAnimator.ofFloat(0f, 1f);
  private final View preview;
  private float progress;
  private boolean lit;
  private boolean brightnessApplied;
  private float originalBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
  private float startBrightness = .5f;
  private float cachedWidth = -1f, cachedHeight = -1f, cachedCx = -1f, cachedCy = -1f, cachedStart = -1f;
  private @Nullable Shader settledShader;

  RecordScreenFlash (Context context, View preview) {
    super(context);
    this.preview = preview;
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    reveal.setDuration(REVEAL_MS);
    reveal.setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR);
    reveal.addUpdateListener(animation -> {
      progress = (float) animation.getAnimatedValue();
      applyBrightness(progress);
      invalidate();
    });
  }

  void setLit (boolean enabled) {
    if (lit == enabled) return;
    lit = enabled;
    if (enabled && !reveal.isStarted() && progress <= 0f) {
      captureStartBrightness();
    }
    if (reveal.isStarted() || !enabled) reveal.reverse();
    else reveal.start();
  }

  void reset () {
    reveal.cancel();
    lit = false;
    progress = 0f;
    restoreBrightness();
    invalidate();
  }

  @Override protected void onDetachedFromWindow () {
    restoreBrightness();
    super.onDetachedFromWindow();
  }

  private @Nullable Window getWindow () {
    Activity activity = UI.getContext(getContext());
    return activity != null ? activity.getWindow() : null;
  }

  private void captureStartBrightness () {
    Window window = getWindow();
    if (window == null) return;
    originalBrightness = window.getAttributes().screenBrightness;
    if (originalBrightness >= 0f) {
      startBrightness = MathUtils.clamp(originalBrightness, .05f, 1f);
    } else {
      int system = Settings.System.getInt(getContext().getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
      startBrightness = MathUtils.clamp(system / 255f, .05f, 1f);
    }
  }

  private void applyBrightness (float value) {
    Window window = getWindow();
    if (window == null) return;
    WindowManager.LayoutParams params = window.getAttributes();
    if (value <= 0f) {
      restoreBrightness();
      return;
    }
    if (!brightnessApplied) {
      captureStartBrightness();
      brightnessApplied = true;
    }
    float target = MathUtils.clamp(startBrightness + (1f - startBrightness) * value, .05f, 1f);
    if (Math.abs(params.screenBrightness - target) > .003f) {
      params.screenBrightness = target;
      window.setAttributes(params);
    }
  }

  private void restoreBrightness () {
    if (!brightnessApplied) return;
    brightnessApplied = false;
    Window window = getWindow();
    if (window == null) return;
    WindowManager.LayoutParams params = window.getAttributes();
    if (params.screenBrightness != originalBrightness) {
      params.screenBrightness = originalBrightness;
      window.setAttributes(params);
    }
  }

  static float radius (float cx, float cy, float start, int width, int height, float progress) {
    float farthest = (float) Math.hypot(Math.max(cx, width - cx), Math.max(cy, height - cy));
    return start + (farthest / SOLID_EDGE - start) * progress;
  }

  @Override protected void onDraw (@NonNull Canvas canvas) {
    if (progress <= 0f) return;
    float cx = preview.getX() + preview.getWidth() * .5f;
    float cy = preview.getY() + preview.getHeight() * .5f;
    float start = preview.getWidth() * preview.getScaleX() * .5f;
    int width = getWidth(), height = getHeight();
    if (width <= 0 || height <= 0 || start <= 0f) return;

    float innerR = start * .94f;
    float feather = Screen.dp(FEATHER_DP);
    float haloEndR = start + feather;
    float outerR = radius(cx, cy, start, width, height, progress);

    if (progress >= 1f) {
      if (settledShader == null || cachedWidth != width || cachedHeight != height ||
          cachedCx != cx || cachedCy != cy || cachedStart != start) {
        cachedWidth = width;
        cachedHeight = height;
        cachedCx = cx;
        cachedCy = cy;
        cachedStart = start;
        float s0 = MathUtils.clamp(innerR / haloEndR);
        float s1 = MathUtils.clamp((innerR + feather * .30f) / haloEndR);
        float s2 = MathUtils.clamp((innerR + feather * .66f) / haloEndR);
        settledShader = new RadialGradient(cx, cy, haloEndR,
          new int[] {0x00ffffff, 0x00ffffff, 0x45ffffff, 0xc4ffffff, Color.WHITE},
          new float[] {0f, s0, s1, s2, 1f}, Shader.TileMode.CLAMP);
      }
      light.setShader(settledShader);
      canvas.drawRect(0, 0, width, height, light);
      return;
    }

    float intensity = MathUtils.clamp(progress / .24f);
    int peak = ColorUtils.alphaColor(intensity, Color.WHITE);
    if (outerR <= haloEndR) {
      float r = Math.max(innerR + 1f, outerR);
      float s0 = MathUtils.clamp(innerR / r);
      float sPeak = MathUtils.clamp((innerR + (r - innerR) * .52f) / r);
      light.setShader(new RadialGradient(cx, cy, r,
        new int[] {0x00ffffff, 0x00ffffff, peak, 0x00ffffff},
        new float[] {0f, s0, sPeak, 1f}, Shader.TileMode.CLAMP));
      canvas.drawCircle(cx, cy, r, light);
      return;
    }

    float s0 = MathUtils.clamp(innerR / outerR);
    float s1 = MathUtils.clamp((innerR + feather * .30f) / outerR);
    float s2 = MathUtils.clamp((innerR + feather * .66f) / outerR);
    float s3 = MathUtils.clamp(haloEndR / outerR);
    float s4 = Math.max(s3, Math.min(.995f, SOLID_EDGE));
    light.setShader(new RadialGradient(cx, cy, outerR,
      new int[] {
        0x00ffffff, 0x00ffffff,
        ColorUtils.alphaColor(.27f * intensity, Color.WHITE),
        ColorUtils.alphaColor(.77f * intensity, Color.WHITE),
        peak, peak, 0x00ffffff
      },
      new float[] {0f, s0, s1, s2, s3, s4, 1f}, Shader.TileMode.CLAMP));
    canvas.drawCircle(cx, cy, outerR, light);
  }
}
