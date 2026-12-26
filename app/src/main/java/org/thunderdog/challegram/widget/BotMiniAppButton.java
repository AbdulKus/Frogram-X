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

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Screen;

import me.vkryl.core.ColorUtils;

/**
 * Floating circular blue glass button anchored above the chat composer's GIF/emoji button
 * for bots that expose a Mini App menu button or main Web App.
 */
public final class BotMiniAppButton extends ImageView {
  public static final float SIZE_DP = 44f;

  private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final GlassRippleDrawable ripple;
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
    borderPaint.setStrokeWidth(Screen.dp(1f));
    setWillNotDraw(false);
    setClickable(true);
    setFocusable(true);
  }

  public void applyTheme () {
    ripple.setColor(ColorStateList.valueOf(ColorUtils.alphaColor(0.28f, Color.WHITE)));
    lastShaderHeight = -1;
    invalidate();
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
    float r = Math.min(cx, cy) - Screen.dp(1f);
    boolean dark = Theme.isDark();

    // Subtle lift shadow matching floating glass controls.
    shadowPaint.setColor(Color.argb(dark ? 96 : 48, 0, 0, 0));
    canvas.drawCircle(cx, cy + Screen.dp(1.5f), r, shadowPaint);

    // Translucent Telegram-blue glass body. On monochrome dark themes (e.g. Night Black)
    // fillingPositive is neutral gray/white, so fall back to classic Telegram blue.
    int accent = Theme.getColor(ColorId.fillingPositive);
    float[] hsv = new float[3];
    Color.colorToHSV(accent, hsv);
    if (hsv[1] < 0.25f) {
      accent = 0xff3390ec;
    }
    int topBlue = ColorUtils.fromToArgb(accent, Color.WHITE, dark ? 0.14f : 0.18f);
    int botBlue = ColorUtils.fromToArgb(accent, Color.BLACK, dark ? 0.12f : 0.06f);
    float bodyAlpha = dark ? 0.84f : 0.88f;
    if (lastShaderHeight != h || lastDark != dark) {
      lastShaderHeight = h;
      lastDark = dark;
      fillPaint.setShader(new LinearGradient(
        0f, cy - r, 0f, cy + r,
        ColorUtils.alphaColor(bodyAlpha, topBlue),
        ColorUtils.alphaColor(bodyAlpha, botBlue),
        Shader.TileMode.CLAMP
      ));
      sheenPaint.setShader(new LinearGradient(
        0f, cy - r, 0f, cy + r * 0.3f,
        new int[] { 0x48ffffff, 0x10ffffff, 0x00ffffff },
        new float[] { 0f, 0.45f, 1f },
        Shader.TileMode.CLAMP
      ));
    }
    canvas.drawCircle(cx, cy, r, fillPaint);
    canvas.drawCircle(cx, cy, r, sheenPaint);

    // Crisp translucent glass rim.
    borderPaint.setColor(dark ? 0x58ffffff : 0x70ffffff);
    canvas.drawCircle(cx, cy, r - Screen.dp(0.5f), borderPaint);

    super.onDraw(canvas);
  }
}
