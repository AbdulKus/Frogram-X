package org.thunderdog.challegram.widget;

import android.graphics.Color;
import android.view.Gravity;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.util.text.Counter;
import org.thunderdog.challegram.util.text.TextColorSet;

import me.vkryl.core.ColorUtils;

/** Shared semantic glass badge palette for drawer and card rows. */
public final class GlassCounterColorSet implements TextColorSet {
  private @Nullable Counter counter;

  private GlassCounterColorSet () { }

  public static Counter build (@Nullable android.view.View view) {
    return build(view != null ? Counter.newCallback(view) : (Counter.Callback) null);
  }

  public static Counter build (@Nullable Counter.Callback callback) {
    GlassCounterColorSet colorSet = new GlassCounterColorSet();
    Counter counter = new Counter.Builder()
      .textSize(12f)
      .backgroundPadding(4f)
      .outlineAffectsBackgroundSize(false)
      .colorSet(colorSet)
      .callback(callback)
      .build();
    colorSet.counter = counter;
    return counter;
  }

  public static Counter buildIcon (@DrawableRes int drawableRes, @Nullable Counter.Callback callback) {
    GlassCounterColorSet colorSet = new GlassCounterColorSet();
    Counter counter = new Counter.Builder()
      .textSize(12f)
      .backgroundPadding(4f)
      .outlineAffectsBackgroundSize(false)
      .drawable(drawableRes, 14f, 0, Lang.rtl() ? Gravity.LEFT : Gravity.RIGHT)
      .colorSet(colorSet)
      .callback(callback)
      .build();
    colorSet.counter = counter;
    return counter;
  }

  @ColorInt
  private static int activeFill () {
    if (Theme.isDark()) {
      int surface = Theme.getColor(ColorId.filling);
      // Neutral black themes invert folder badges to light foreground pills rather than muted grey links.
      if (((surface >> 16) & 255) == ((surface >> 8) & 255) && ((surface >> 8) & 255) == (surface & 255)) {
        return Theme.getColor(ColorId.glassText);
      }
    }
    return Theme.getColor(ColorId.glassActive);
  }

  @ColorInt
  private static int activeDigit () {
    return Theme.getColor(ColorId.filling);
  }

  @ColorInt
  private static int mutedFill () {
    return ColorUtils.alphaColor(Theme.isDark() ? .16f : .12f, Theme.getColor(ColorId.glassText));
  }

  @ColorInt
  private static int mutedDigit () {
    return Theme.getColor(ColorId.glassTextSecondary);
  }

  private float muteFactor () {
    return counter != null ? counter.getMuteFactor() : 0f;
  }

  private float failedFactor () {
    return counter != null ? counter.getFailedFactor() : 0f;
  }

  @Override
  public int defaultTextColor () {
    int base = ColorUtils.fromToArgb(activeDigit(), mutedDigit(), muteFactor());
    return ColorUtils.fromToArgb(base, Theme.getColor(ColorId.badgeFailedText), failedFactor());
  }

  @Override
  public int backgroundColor (boolean isPressed) {
    int base = ColorUtils.fromToArgb(activeFill(), mutedFill(), muteFactor());
    return ColorUtils.fromToArgb(base, Theme.getColor(ColorId.badgeFailed), failedFactor());
  }

  @Override
  public int outlineColor (boolean isPressed) {
    return Color.TRANSPARENT;
  }
}
