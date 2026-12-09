package org.thunderdog.challegram.widget;

import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import org.thunderdog.challegram.component.chat.ChatBottomBarView;
import org.thunderdog.challegram.component.chat.InputView;
import org.thunderdog.challegram.component.chat.MessagePreviewView;
import org.thunderdog.challegram.component.chat.PinnedMessagesBar;
import org.thunderdog.challegram.component.chat.VoiceVideoButtonView;
import org.thunderdog.challegram.component.inline.CustomResultView;
import org.thunderdog.challegram.navigation.BackHeaderButton;
import org.thunderdog.challegram.navigation.ComplexHeaderView;
import org.thunderdog.challegram.navigation.HeaderButton;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;

import java.util.WeakHashMap;

import me.vkryl.core.ColorUtils;

/** Brightens foreground controls over translucent dark glass to crisp white on bright backdrops. */
public final class GlassAdaptiveForeground {
  public static final int BRIGHT_INK = 0xffffffff;
  public static final int BRIGHT_INK_DIMMED = 0xccffffff;
  public static final int BRIGHT_INK_SECONDARY = BRIGHT_INK_DIMMED;

  private final WeakHashMap<View, Float> lastFactors = new WeakHashMap<>();
  private final WeakHashMap<View, float[]> multiFactors = new WeakHashMap<>();
  private final WeakHashMap<View, Integer> baseTextColors = new WeakHashMap<>();
  private final Rect tempRectA = new Rect();
  private final Rect tempRectB = new Rect();
  private final Rect tempRectC = new Rect();
  private int lastThemeSignature;

  public void apply (ChatGlassDrawable drawable, View... targets) {
    if (drawable == null || targets == null) return;
    int sig = Theme.getColor(ColorId.glassText) ^ Theme.getColor(ColorId.glassIcon) ^ Theme.getColor(ColorId.glassTextSecondary);
    if (lastThemeSignature != sig) {
      lastThemeSignature = sig;
      lastFactors.clear();
      multiFactors.clear();
      baseTextColors.clear();
    }
    for (View target : targets) {
      applyView(drawable, target, 0);
    }
  }

  private void applyView (ChatGlassDrawable drawable, View view, int depth) {
    if (view == null || view.getVisibility() != View.VISIBLE || depth > 5) return;
    if (view instanceof PinnedMessagesBar) {
      PinnedMessagesBar bar = (PinnedMessagesBar) view;
      View collapseView = bar.getCollapseButtonView();
      if (collapseView != null) {
        float factor = Theme.isDark() ? drawable.darkFactorForViewRegion(collapseView, .2f, .2f, .8f, .8f) : 0f;
        if (shouldUpdate(collapseView, factor)) {
          lastFactors.put(collapseView, factor);
          int base = Theme.getColor(ColorId.glassIcon);
          bar.setAdaptiveIconColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : 0);
        }
      }
    }
    if (view instanceof ComplexHeaderView) {
      applyComplexHeader(drawable, (ComplexHeaderView) view);
      return;
    }
    if (view instanceof MessagePreviewView) {
      applyMessagePreview(drawable, (MessagePreviewView) view);
      return;
    }
    if (isLeafTarget(view)) {
      float factor = sampleFactorForView(drawable, view);
      if (!shouldUpdate(view, factor)) return;
      Float prev = lastFactors.get(view);
      float prevFactor = prev != null ? prev : 0f;
      if (view instanceof TextView && !(view instanceof InputView)) {
        if (factor > 0f && prevFactor <= 0f) {
          baseTextColors.put(view, ((TextView) view).getCurrentTextColor());
        }
      }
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

  private boolean shouldUpdate (View view, float factor) {
    Float prev = lastFactors.get(view);
    float prevFactor = prev != null ? prev : 0f;
    if (factor <= 0f && prevFactor <= 0f) return false;
    return factor <= 0f || factor >= 1f || Math.abs(factor - prevFactor) >= .01f;
  }

  private static boolean factorChanged (float next, float prev) {
    if (next <= 0f && prev <= 0f) return false;
    return next <= 0f || next >= 1f || Math.abs(next - prev) >= .01f;
  }

  private static float sampleFactorForView (ChatGlassDrawable drawable, View view) {
    if (!Theme.isDark()) return 0f;
    if (view instanceof HeaderButton || view instanceof VoiceVideoButtonView
        || view instanceof SendAsFileButton || view instanceof CircleButton || view instanceof ImageView) {
      return drawable.darkFactorForViewRegion(view, .2f, .2f, .8f, .8f);
    }
    return drawable.darkFactorForView(view);
  }

  private void applyComplexHeader (ChatGlassDrawable drawable, ComplexHeaderView header) {
    float titleFactor = 0f, subFactor = 0f, muteFactor = 0f;
    if (Theme.isDark()) {
      boolean hasMute = header.fillAdaptiveBounds(tempRectA, tempRectB, tempRectC);
      titleFactor = tempRectA.isEmpty() ? drawable.darkFactorForView(header) : drawable.darkFactorForViewRegion(header, tempRectA);
      subFactor = tempRectB.isEmpty() ? titleFactor : drawable.darkFactorForViewRegion(header, tempRectB);
      muteFactor = hasMute && !tempRectC.isEmpty() ? drawable.darkFactorForViewRegion(header, tempRectC) : titleFactor;
    }
    float[] prev = multiFactors.get(header);
    if (prev != null && !factorChanged(titleFactor, prev[0]) && !factorChanged(subFactor, prev[1]) && !factorChanged(muteFactor, prev[2])) {
      return;
    }
    if (prev == null) {
      if (titleFactor <= 0f && subFactor <= 0f && muteFactor <= 0f) return;
      prev = new float[3];
      multiFactors.put(header, prev);
    }
    prev[0] = titleFactor;
    prev[1] = subFactor;
    prev[2] = muteFactor;
    int baseText = Theme.getColor(ColorId.glassText);
    int baseSub = Theme.getColor(ColorId.glassTextSecondary);
    int baseIcon = Theme.getColor(ColorId.glassIcon);
    header.setAdaptiveTextColors(
      titleFactor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK, titleFactor) : 0,
      subFactor > 0f ? ColorUtils.fromToArgb(baseSub, BRIGHT_INK_DIMMED, subFactor) : 0,
      muteFactor > 0f ? ColorUtils.fromToArgb(baseIcon, BRIGHT_INK, muteFactor) : 0
    );
  }

  private void applyMessagePreview (ChatGlassDrawable drawable, MessagePreviewView preview) {
    float titleFactor = 0f, contentFactor = 0f;
    if (Theme.isDark()) {
      preview.fillAdaptiveBounds(tempRectA, tempRectB);
      titleFactor = tempRectA.isEmpty() ? drawable.darkFactorForView(preview) : drawable.darkFactorForViewRegion(preview, tempRectA);
      contentFactor = tempRectB.isEmpty() ? titleFactor : drawable.darkFactorForViewRegion(preview, tempRectB);
    }
    float[] prev = multiFactors.get(preview);
    if (prev != null && !factorChanged(titleFactor, prev[0]) && !factorChanged(contentFactor, prev[1])) {
      return;
    }
    if (prev == null) {
      if (titleFactor <= 0f && contentFactor <= 0f) return;
      prev = new float[2];
      multiFactors.put(preview, prev);
    }
    prev[0] = titleFactor;
    prev[1] = contentFactor;
    int baseTitle = Theme.getColor(ColorId.glassActive);
    int baseText = Theme.getColor(ColorId.glassTextSecondary);
    int baseIcon = Theme.getColor(ColorId.glassIcon);
    preview.setAdaptiveColors(
      titleFactor > 0f ? ColorUtils.fromToArgb(baseTitle, BRIGHT_INK, titleFactor) : 0,
      contentFactor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK_DIMMED, contentFactor) : 0,
      contentFactor > 0f ? ColorUtils.fromToArgb(baseIcon, BRIGHT_INK_DIMMED, contentFactor) : 0
    );
  }

  private static boolean isLeafTarget (View view) {
    return view instanceof BackHeaderButton
      || view instanceof HeaderButton
      || view instanceof VoiceVideoButtonView
      || view instanceof SendAsFileButton
      || view instanceof CircleButton
      || view instanceof ChatBottomBarView
      || view instanceof CustomResultView
      || view instanceof TextView
      || view instanceof ImageView;
  }

  private void tintLeaf (View view, float factor) {
    if (view instanceof BackHeaderButton) {
      int base = Theme.getColor(ColorId.glassIcon);
      ((BackHeaderButton) view).setColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : base);
    } else if (view instanceof HeaderButton) {
      HeaderButton btn = (HeaderButton) view;
      int base = btn.getBaseColor(Theme.getColor(ColorId.glassIcon));
      btn.setAdaptiveColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : 0);
    } else if (view instanceof VoiceVideoButtonView) {
      int base = Theme.getColor(ColorId.glassIcon);
      ((VoiceVideoButtonView) view).setAdaptiveColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : 0);
    } else if (view instanceof SendAsFileButton) {
      int base = Theme.getColor(ColorId.glassIcon);
      ((SendAsFileButton) view).setAdaptiveColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : 0);
    } else if (view instanceof CircleButton) {
      int base = Theme.getColor(ColorId.glassIcon);
      ((CircleButton) view).setAdaptiveIconColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : 0);
    } else if (view instanceof ChatBottomBarView) {
      int baseText = Theme.getColor(ColorId.glassText);
      int baseIcon = Theme.getColor(ColorId.glassIcon);
      ((ChatBottomBarView) view).setAdaptiveColors(
        factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK, factor) : 0,
        factor > 0f ? ColorUtils.fromToArgb(baseIcon, BRIGHT_INK, factor) : 0
      );
    } else if (view instanceof CustomResultView) {
      int baseTitle = Theme.getColor(ColorId.glassText);
      int baseText = Theme.getColor(ColorId.glassTextSecondary);
      int baseDuration = Theme.textDecentColor();
      int baseIcon = Theme.getColor(ColorId.glassIcon);
      ((CustomResultView) view).setAdaptiveColors(
        factor > 0f ? ColorUtils.fromToArgb(baseTitle, BRIGHT_INK, factor) : 0,
        factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK_DIMMED, factor) : 0,
        factor > 0f ? ColorUtils.fromToArgb(baseDuration, BRIGHT_INK_DIMMED, factor) : 0,
        factor > 0f ? ColorUtils.fromToArgb(baseIcon, BRIGHT_INK, factor) : 0
      );
    } else if (view instanceof InputView) {
      InputView iv = (InputView) view;
      int baseText = Theme.getColor(ColorId.glassText);
      int baseHint = Theme.getColor(ColorId.glassPlaceholder);
      int baseIcon = Theme.getColor(ColorId.glassIcon);
      iv.setTextColor(factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK, factor) : baseText);
      iv.setAdaptivePlaceholderColors(
        factor > 0f ? ColorUtils.fromToArgb(baseHint, BRIGHT_INK_DIMMED, factor) : 0,
        factor > 0f ? ColorUtils.fromToArgb(baseIcon, BRIGHT_INK_DIMMED, factor) : 0
      );
    } else if (view instanceof TextView) {
      TextView tv = (TextView) view;
      Integer stored = baseTextColors.get(tv);
      int baseText = stored != null ? stored : Theme.getColor(ColorId.glassText);
      int baseHint = Theme.getColor(ColorId.glassPlaceholder);
      tv.setTextColor(factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK, factor) : baseText);
      tv.setHintTextColor(factor > 0f ? ColorUtils.fromToArgb(baseHint, BRIGHT_INK_DIMMED, factor) : baseHint);
      if (factor <= 0f) baseTextColors.remove(tv);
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
