package org.thunderdog.challegram.widget;

import android.graphics.Color;
import android.graphics.drawable.Drawable;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeDelegate;
import org.thunderdog.challegram.tool.Screen;

import me.vkryl.core.ColorUtils;

/** Shared spacing and row feedback for the floating filter and chat menus. */
public final class GlassMenuStyle {
  public static final float PADDING_DP = 6f, RADIUS_DP = 26f, GAP_DP = 8f;
  private GlassMenuStyle () { }

  public static int bottomMargin () {
    return Math.max(0, Screen.dp(GlassStyle.FLOATING_MENU_BOTTOM_DP) - 2);
  }

  public static Drawable rowBackground (boolean selected) {
    return rowBackground(selected, null);
  }

  public static Drawable rowBackground (boolean selected, @Nullable ThemeDelegate forcedTheme) {
    int accent = forcedTheme != null ? forcedTheme.getColor(ColorId.glassActive) : Theme.getColor(ColorId.glassActive);
    return Theme.createSimpleSelectorRoundRectDrawable(Screen.dp(16f),
      selected ? ColorUtils.alphaColor(.12f, accent) : Color.TRANSPARENT,
      ColorUtils.alphaColor(.14f, accent), Color.WHITE);
  }
}
