/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Screen;

import me.vkryl.core.ColorUtils;

/**
 * Floating circular frosted blue glass button anchored above the chat composer's GIF/emoji button
 * for bots that expose a Mini App menu button or main Web App.
 * Reuses {@link ChatGlassDrawable} to blur the live wallpaper and messages underneath.
 */
public final class BotMiniAppButton extends ImageView {
  public static final float SIZE_DP = 44f;

  private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final GlassRippleDrawable ripple;
  private @Nullable ChatGlassDrawable glass;
  private int lastShaderHeight = -1;
  private boolean lastDark;

  public BotMiniAppButton (@NonNull Context context) {
    super(context);
    setScaleType(ScaleType.CENTER);
    Drawable icon = Drawables.get(getResources(), R.drawable.baseline_apps_24);
    if (icon != null) {
      setImageDrawable(icon.mutate());
    }
    setColorFilter(Color.WHITE);
    ripple = new GlassRippleDrawable(ColorUtils.alphaColor(0.28f, Color.WHITE), true);
    setBackground(ripple);
    borderPaint.setStyle(Paint.Style.STROKE);
    borderPaint.setStrokeWidth(Screen.dp(0.85f));
    setWillNotDraw(false);
    setClickable(true);
    setFocusable(true);
  }

  public void setGlassDrawable (@Nullable ChatGlassDrawable glass) {
    if (this.glass != null && this.glass != glass) {
      this.glass.release();
    }
    this.glass = glass;
    if (glass != null) {
      glass.setVeilAlpha(Theme.isDark() ? 0.24f : 0.30f);
      updateGlassBounds(getWidth(), getHeight());
    }
    invalidate();
  }

  public void invalidateBackdrop () {
    if (glass != null) {
      glass.invalidateBackdrop();
    }
  }

  public void release () {
    if (glass != null) {
      glass.release();
      glass = null;
    }
  }

  public void applyTheme () {
    ripple.setColor(ColorStateList.valueOf(ColorUtils.alphaColor(0.28f, Color.WHITE)));
    if (glass != null) {
      glass.setVeilAlpha(Theme.isDark() ? 0.24f : 0.30f);
      glass.invalidateBackdrop();
    }
    lastShaderHeight = -1;
    invalidate();
  }

  private void updateGlassBounds (int w, int h) {
    if (glass != null && w > 0 && h > 0) {
      float pad = Screen.dp(0.5f);
      int l = Math.round(pad);
      int t = Math.round(pad);
      int r = Math.max(l + 1, Math.round(w - pad));
      int b = Math.max(t + 1, Math.round(h - pad));
      glass.setRadius(Math.min(r - l, b - t) * 0.5f);
      glass.setBounds(l, t, r, b);
    }
  }

  @Override
  protected void onSizeChanged (int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    updateGlassBounds(w, h);
    lastShaderHeight = -1;
  }

  @Override
  protected void onDraw (Canvas canvas) {
    int w = getWidth();
    int h = getHeight();
    if (w <= 0 || h <= 0) {
      super.onDraw(canvas);
      return;
    }
    float cx = w * 0.5f;
    float cy = h * 0.5f;
    float r = Math.min(cx, cy) - Screen.dp(0.5f);
    boolean dark = Theme.isDark();

    // 1. Live frosted blur of the chat wallpaper and messages beneath the button.
    if (glass != null) {
      glass.draw(canvas);
    }

    // 2. Translucent Telegram-blue glass tint layered over the blurred backdrop.
    //    On monochrome dark themes (e.g. Night Black) fillingPositive is neutral gray/white,
    //    so fall back to classic Telegram blue.
    int accent = Theme.getColor(ColorId.fillingPositive);
    float[] hsv = new float[3];
    Color.colorToHSV(accent, hsv);
    if (hsv[1] < 0.25f) {
      accent = 0xff3390ec;
    }
    int topBlue = ColorUtils.fromToArgb(accent, Color.WHITE, dark ? 0.14f : 0.16f);
    int botBlue = ColorUtils.fromToArgb(accent, Color.BLACK, dark ? 0.14f : 0.08f);
    float tintAlpha = glass != null ? (dark ? 0.62f : 0.68f) : (dark ? 0.84f : 0.88f);
    if (lastShaderHeight != h || lastDark != dark) {
      lastShaderHeight = h;
      lastDark = dark;
      fillPaint.setShader(new LinearGradient(
        0f, cy - r, 0f, cy + r,
        ColorUtils.alphaColor(tintAlpha, topBlue),
        ColorUtils.alphaColor(tintAlpha, botBlue),
        Shader.TileMode.CLAMP
      ));
      sheenPaint.setShader(new LinearGradient(
        0f, cy - r, 0f, cy + r * 0.35f,
        new int[] { 0x4affffff, 0x12ffffff, 0x00ffffff },
        new float[] { 0f, 0.45f, 1f },
        Shader.TileMode.CLAMP
      ));
    }
    canvas.drawCircle(cx, cy, r, fillPaint);
    canvas.drawCircle(cx, cy, r, sheenPaint);

    // 3. Clean translucent glass rim (no hard offset shadow circle underneath).
    borderPaint.setColor(dark ? 0x58ffffff : 0x72ffffff);
    canvas.drawCircle(cx, cy, r - Screen.dp(0.42f), borderPaint);

    super.onDraw(canvas);
  }
}
