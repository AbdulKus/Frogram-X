package org.thunderdog.challegram.player;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import androidx.annotation.NonNull;

/** Front light lives below the preview and controls, outside the encoded surface. */
final class RecordScreenFlash extends View {
  private static final float SOLID_EDGE = .90f;
  private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final ValueAnimator reveal = ValueAnimator.ofFloat(0f, 1f);
  private final View preview;
  private float progress;
  private boolean lit;

  RecordScreenFlash (Context context, View preview) {
    super(context);
    this.preview = preview;
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    light.setShader(new RadialGradient(0, 0, 1f,
      new int[] {Color.WHITE, Color.WHITE, 0x00ffffff},
      new float[] {0f, SOLID_EDGE, 1f}, Shader.TileMode.CLAMP));
    reveal.setDuration(220L);
    reveal.addUpdateListener(animation -> {
      progress = (float) animation.getAnimatedValue();
      invalidate();
    });
  }

  void setLit (boolean enabled) {
    if (lit == enabled) return;
    lit = enabled;
    if (reveal.isStarted() || !enabled) reveal.reverse();
    else reveal.start();
  }

  void reset () {
    reveal.cancel();
    lit = false;
    progress = 0f;
    invalidate();
  }

  static float radius (float cx, float cy, float start, int width, int height, float progress) {
    float farthest = (float) Math.hypot(Math.max(cx, width - cx), Math.max(cy, height - cy));
    return start + (farthest / SOLID_EDGE - start) * progress;
  }

  @Override protected void onDraw (@NonNull Canvas canvas) {
    if (progress <= 0f) return;
    if (progress >= 1f) {
      canvas.drawColor(Color.WHITE);
      return;
    }
    float cx = preview.getX() + preview.getWidth() * .5f;
    float cy = preview.getY() + preview.getHeight() * .5f;
    float radius = radius(cx, cy, preview.getWidth() * preview.getScaleX() * .5f,
      getWidth(), getHeight(), progress);
    int save = canvas.save();
    canvas.translate(cx, cy);
    canvas.scale(radius, radius);
    canvas.drawCircle(0, 0, 1f, light);
    canvas.restoreToCount(save);
  }
}
