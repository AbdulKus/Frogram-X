package org.thunderdog.challegram.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeDelegate;
import org.thunderdog.challegram.tool.Screen;

import me.vkryl.core.ColorUtils;

/** The same restrained light-theme separation for profile and settings groups. */
public final class SettingsCardSurface {
  private final RectF bounds = new RectF();
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

  public void draw (Canvas canvas, View row, boolean first, boolean last, boolean foreground) {
    drawRows(canvas, row, row, first, last, foreground);
  }

  public void drawRows (Canvas canvas, View row, View lastRow, boolean first, boolean last, boolean foreground) {
    if (Theme.isDark() || row.getAlpha() <= 0f) return;
    float radius = Screen.dp(GlassStyle.RADIUS_DP);
    float top = row.getY(), bottom = lastRow.getY() + lastRow.getHeight();
    bounds.set(row.getX(), top - (first ? 0 : radius), row.getX() + row.getWidth(), bottom + (last ? 0 : radius));
    int save = canvas.save();
    // Joined rows expose only the group's outer sides, never a shadow/border seam.
    canvas.clipRect(bounds.left - Screen.dp(5f), top - (first ? Screen.dp(5f) : 0),
      bounds.right + Screen.dp(5f), bottom + (last ? Screen.dp(6f) : 0));
    paintSurface(canvas, row.getAlpha(), foreground, radius);
    canvas.restoreToCount(save);
  }

  public void drawGroup (Canvas canvas, RectF group, boolean foreground) {
    drawGroup(canvas, group, foreground, null);
  }

  public void drawGroup (Canvas canvas, RectF group, boolean foreground, @Nullable ThemeDelegate forcedTheme) {
    drawGroup(canvas, group, foreground, forcedTheme, GlassStyle.RADIUS_DP);
  }

  public void drawGroup (Canvas canvas, RectF group, boolean foreground, @Nullable ThemeDelegate forcedTheme, float radiusDp) {
    boolean dark = forcedTheme != null ? forcedTheme.isDark() : Theme.isDark();
    if (dark && foreground) return;
    bounds.set(group);
    if (!canvas.isHardwareAccelerated() && canvas.quickReject(bounds, Canvas.EdgeType.AA)) return;
    float radius = Screen.dp(radiusDp);
    if (dark) {
      paint.clearShadowLayer();
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(fillingColor(forcedTheme, true));
      canvas.drawRoundRect(bounds, radius, radius, paint);
    } else {
      paintSurface(canvas, 1f, foreground, radius, forcedTheme);
    }
  }

  private void paintSurface (Canvas canvas, float alpha, boolean foreground, float radius) {
    paintSurface(canvas, alpha, foreground, radius, null);
  }

  private void paintSurface (Canvas canvas, float alpha, boolean foreground, float radius, @Nullable ThemeDelegate forcedTheme) {
    paint.setAlpha(Math.round(255 * alpha));
    if (foreground) {
      paint.clearShadowLayer();
      paint.setStyle(Paint.Style.STROKE);
      paint.setStrokeWidth(Screen.dp(.75f));
      paint.setColor(ColorUtils.alphaColor(.09f * alpha, forcedTheme != null ? forcedTheme.getColor(ColorId.glassText) : Theme.getColor(ColorId.glassText)));
      canvas.drawRoundRect(bounds, radius, radius, paint);
    } else {
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(fillingColor(forcedTheme, false));
      paint.setAlpha(Math.round(255 * alpha));
      if (!drawCachedShadow(canvas, bounds, radius, alpha)) {
        paint.setShadowLayer(Screen.dp(2f), 0, Screen.dp(1f), ColorUtils.alphaColor(.10f * alpha, 0xff000000));
        canvas.drawRoundRect(bounds, radius, radius, paint);
        paint.clearShadowLayer();
      } else {
        paint.clearShadowLayer();
        canvas.drawRoundRect(bounds, radius, radius, paint);
      }
    }
  }

  private static Bitmap shadowBitmap;
  private static int shadowRadiusPx, shadowPadPx;
  private final Rect shadowSrc = new Rect();
  private final RectF shadowDst = new RectF();
  private final Paint shadowBitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

  private boolean drawCachedShadow (Canvas canvas, RectF rect, float radius, float alpha) {
    if (!canvas.isHardwareAccelerated() || alpha <= 0f) return false;
    int rPx = Math.round(radius);
    if (rPx <= 0 || rect.width() < rPx * 2f || rect.height() < rPx * 2f) return false;
    float blur = Screen.dp(2f);
    float dy = Screen.dp(1f);
    int padPx = Math.max(1, (int) Math.ceil(blur * 2f + dy));
    if (shadowBitmap == null || shadowRadiusPx != rPx || shadowPadPx != padPx) {
      int inner = rPx * 2 + 4;
      int size = inner + padPx * 2;
      Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
      Canvas sc = new Canvas(bmp);
      Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
      sp.setStyle(Paint.Style.FILL);
      sp.setColor(0xffffffff);
      sp.setShadowLayer(blur, 0f, dy, ColorUtils.alphaColor(.10f, 0xff000000));
      sc.drawRoundRect(padPx, padPx, padPx + inner, padPx + inner, rPx, rPx, sp);
      sp.clearShadowLayer();
      sp.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
      sc.drawRoundRect(padPx, padPx, padPx + inner, padPx + inner, rPx, rPx, sp);
      shadowBitmap = bmp;
      shadowRadiusPx = rPx;
      shadowPadPx = padPx;
    }
    int c = padPx + rPx;
    int cEnd = c + 4;
    int sz = shadowBitmap.getWidth();
    shadowBitmapPaint.setAlpha(Math.round(255f * alpha));
    float dx0 = rect.left - padPx, dx1 = rect.left + rPx, dx2 = rect.right - rPx, dx3 = rect.right + padPx;
    float dy0 = rect.top - padPx, dy1 = rect.top + rPx, dy2 = rect.bottom - rPx, dy3 = rect.bottom + padPx;
    for (int row = 0; row < 3; row++) {
      int sy0 = row == 0 ? 0 : row == 1 ? c : cEnd;
      int sy1 = row == 0 ? c : row == 1 ? cEnd : sz;
      float top = row == 0 ? dy0 : row == 1 ? dy1 : dy2;
      float bottom = row == 0 ? dy1 : row == 1 ? dy2 : dy3;
      for (int col = 0; col < 3; col++) {
        if (row == 1 && col == 1) continue;
        int sx0 = col == 0 ? 0 : col == 1 ? c : cEnd;
        int sx1 = col == 0 ? c : col == 1 ? cEnd : sz;
        float left = col == 0 ? dx0 : col == 1 ? dx1 : dx2;
        float right = col == 0 ? dx1 : col == 1 ? dx2 : dx3;
        shadowSrc.set(sx0, sy0, sx1, sy1);
        shadowDst.set(left, top, right, bottom);
        canvas.drawBitmap(shadowBitmap, shadowSrc, shadowDst, shadowBitmapPaint);
      }
    }
    return true;
  }

  private static int fillingColor (@Nullable ThemeDelegate forcedTheme, boolean dark) {
    if (forcedTheme == null) {
      return ProfileCardBackground.fillingColor();
    }
    return ColorUtils.fromToArgb(forcedTheme.getColor(ColorId.filling), forcedTheme.getColor(ColorId.glassActive), dark ? .035f : .045f);
  }

  /** Rounded card background reusing the shared SettingsCardSurface theme colors and border. */
  public static Drawable newCardDrawable () {
    return newCardDrawable(null);
  }

  /** Rounded card background respecting an optional forced popup theme. */
  public static Drawable newCardDrawable (@Nullable ThemeDelegate forcedTheme) {
    return newCardDrawable(forcedTheme, GlassStyle.RADIUS_DP);
  }

  /** Rounded card background with a custom corner radius. */
  public static Drawable newCardDrawable (@Nullable ThemeDelegate forcedTheme, float radiusDp) {
    return new Drawable() {
      private final SettingsCardSurface surface = new SettingsCardSurface();
      private final RectF rect = new RectF();

      @Override
      public void draw (@NonNull Canvas canvas) {
        rect.set(getBounds());
        surface.drawGroup(canvas, rect, false, forcedTheme, radiusDp);
        surface.drawGroup(canvas, rect, true, forcedTheme, radiusDp);
      }

      @Override public void setAlpha (int alpha) { }
      @Override public void setColorFilter (@Nullable ColorFilter colorFilter) { }
      @Override @SuppressWarnings("deprecation") public int getOpacity () { return PixelFormat.TRANSLUCENT; }
    };
  }
}
