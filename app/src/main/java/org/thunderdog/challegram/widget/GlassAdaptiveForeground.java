package org.thunderdog.challegram.widget;

import android.graphics.PorterDuff;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import org.thunderdog.challegram.navigation.BackHeaderButton;
import org.thunderdog.challegram.navigation.ComplexHeaderView;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;

import java.util.WeakHashMap;

import me.vkryl.core.ColorUtils;

/** Brightens foreground controls over translucent dark glass to pure white on bright backdrops. */
public final class GlassAdaptiveForeground {
  public static final int BRIGHT_INK = 0xffffffff;
  public static final int BRIGHT_INK_SECONDARY = 0xf2ffffff;

  private final WeakHashMap<View, Float> lastFactors = new WeakHashMap<>();

  public void apply (ChatGlassDrawable drawable, View... targets) {
    if (drawable == null || targets == null) return;
    for (View target : targets) {
      applyView(drawable, target, 0);
    }
  }

  private void applyView (ChatGlassDrawable drawable, View view, int depth) {
    if (view == null || view.getVisibility() != View.VISIBLE || depth > 3) return;
    if (view instanceof BackHeaderButton || view instanceof ComplexHeaderView || view instanceof TextView || view instanceof ImageView) {
      float factor = Theme.isDark() ? drawable.darkFactorForView(view) : 0f;
      Float prev = lastFactors.get(view);
      float prevFactor = prev != null ? prev : 0f;
      if (factor <= 0f && prevFactor <= 0f) return;
      if (Math.abs(factor - prevFactor) < .01f && factor > 0f && factor < 1f) return;
      lastFactors.put(view, factor);
      tintLeaf(view, factor);
      return;
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      int count = group.getChildCount();
      for (int i = 0; i < count; i++) {
        applyView(drawable, group.getChildAt(i), depth + 1);
      }
    }
  }

  private static void tintLeaf (View view, float factor) {
    if (view instanceof BackHeaderButton) {
      int base = Theme.getColor(ColorId.glassIcon);
      ((BackHeaderButton) view).setColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : base);
    } else if (view instanceof ComplexHeaderView) {
      int baseText = Theme.getColor(ColorId.glassText);
      int baseSub = Theme.getColor(ColorId.glassTextSecondary);
      ((ComplexHeaderView) view).setTextColors(
        factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK, factor) : baseText,
        factor > 0f ? ColorUtils.fromToArgb(baseSub, BRIGHT_INK_SECONDARY, factor) : baseSub
      );
    } else if (view instanceof TextView) {
      TextView tv = (TextView) view;
      int baseText = Theme.getColor(ColorId.glassText);
      int baseHint = Theme.getColor(ColorId.glassPlaceholder);
      tv.setTextColor(factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK, factor) : baseText);
      tv.setHintTextColor(factor > 0f ? ColorUtils.fromToArgb(baseHint, BRIGHT_INK_SECONDARY, factor) : baseHint);
    } else if (view instanceof ImageView) {
      ImageView iv = (ImageView) view;
      int base = Theme.getColor(ColorId.glassIcon);
      if (factor > 0f) {
        iv.setColorFilter(ColorUtils.fromToArgb(base, BRIGHT_INK, factor), PorterDuff.Mode.SRC_IN);
      } else {
        iv.setColorFilter(base);
      }
    }
  }
}
