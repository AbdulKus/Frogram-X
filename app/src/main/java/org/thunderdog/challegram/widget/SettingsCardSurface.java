package org.thunderdog.challegram.widget;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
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
    boolean dark = forcedTheme != null ? forcedTheme.isDark() : Theme.isDark();
    if (dark && foreground) return;
    bounds.set(group);
    if (!canvas.isHardwareAccelerated() && canvas.quickReject(bounds, Canvas.EdgeType.AA)) return;
    if (dark) {
      paint.clearShadowLayer();
      paint.setStyle(Paint.Style.FILL);
      paint.setColor(fillingColor(forcedTheme, true));
      canvas.drawRoundRect(bounds, Screen.dp(GlassStyle.RADIUS_DP), Screen.dp(GlassStyle.RADIUS_DP), paint);
    } else {
      paintSurface(canvas, 1f, foreground, Screen.dp(GlassStyle.RADIUS_DP), forcedTheme);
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
      paint.setShadowLayer(Screen.dp(2f), 0, Screen.dp(1f), ColorUtils.alphaColor(.10f * alpha, 0xff000000));
      canvas.drawRoundRect(bounds, radius, radius, paint);
      paint.clearShadowLayer();
    }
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
    return new Drawable() {
      private final SettingsCardSurface surface = new SettingsCardSurface();
      private final RectF rect = new RectF();

      @Override
      public void draw (@NonNull Canvas canvas) {
        rect.set(getBounds());
        surface.drawGroup(canvas, rect, false, forcedTheme);
        surface.drawGroup(canvas, rect, true, forcedTheme);
      }

      @Override public void setAlpha (int alpha) { }
      @Override public void setColorFilter (@Nullable ColorFilter colorFilter) { }
      @Override @SuppressWarnings("deprecation") public int getOpacity () { return PixelFormat.TRANSLUCENT; }
    };
  }
}
