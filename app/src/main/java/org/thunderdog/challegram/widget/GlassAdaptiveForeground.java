package org.thunderdog.challegram.widget;

import android.graphics.PorterDuff;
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

/** Brightens foreground controls over translucent dark glass to pure white on bright backdrops. */
public final class GlassAdaptiveForeground {
  public static final int BRIGHT_INK = 0xffffffff;
  public static final int BRIGHT_INK_DIMMED = 0xccffffff;
  public static final int BRIGHT_INK_SECONDARY = BRIGHT_INK_DIMMED;

  private final WeakHashMap<View, Float> lastFactors = new WeakHashMap<>();

  public void apply (ChatGlassDrawable drawable, View... targets) {
    if (drawable == null || targets == null) return;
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
        float factor = Theme.isDark() ? drawable.darkFactorForView(collapseView) : 0f;
        Float prev = lastFactors.get(collapseView);
        float prevFactor = prev != null ? prev : 0f;
        if (factor > 0f || prevFactor > 0f) {
          if (factor <= 0f || factor >= 1f || Math.abs(factor - prevFactor) >= .01f) {
            lastFactors.put(collapseView, factor);
            int base = Theme.getColor(ColorId.glassIcon);
            bar.setAdaptiveIconColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : 0);
          }
        }
      }
    }
    if (isLeafTarget(view)) {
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

  private static boolean isLeafTarget (View view) {
    return view instanceof BackHeaderButton
      || view instanceof HeaderButton
      || view instanceof ComplexHeaderView
      || view instanceof VoiceVideoButtonView
      || view instanceof SendAsFileButton
      || view instanceof CircleButton
      || view instanceof ChatBottomBarView
      || view instanceof MessagePreviewView
      || view instanceof CustomResultView
      || view instanceof TextView
      || view instanceof ImageView;
  }

  private static void tintLeaf (View view, float factor) {
    if (view instanceof BackHeaderButton) {
      int base = Theme.getColor(ColorId.glassIcon);
      ((BackHeaderButton) view).setColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : base);
    } else if (view instanceof HeaderButton) {
      int base = Theme.getColor(ColorId.glassIcon);
      ((HeaderButton) view).setAdaptiveColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : 0);
    } else if (view instanceof ComplexHeaderView) {
      int baseText = Theme.getColor(ColorId.glassText);
      int baseSub = Theme.getColor(ColorId.glassTextSecondary);
      ((ComplexHeaderView) view).setAdaptiveTextColors(
        factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK, factor) : 0,
        factor > 0f ? ColorUtils.fromToArgb(baseSub, BRIGHT_INK_DIMMED, factor) : 0
      );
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
      int base = Theme.getColor(ColorId.glassIcon);
      ((ChatBottomBarView) view).setAdaptiveColor(factor > 0f ? ColorUtils.fromToArgb(base, BRIGHT_INK, factor) : 0);
    } else if (view instanceof MessagePreviewView) {
      int baseTitle = Theme.getColor(ColorId.glassActive);
      int baseText = Theme.getColor(ColorId.glassTextSecondary);
      ((MessagePreviewView) view).setAdaptiveColors(
        factor > 0f ? ColorUtils.fromToArgb(baseTitle, BRIGHT_INK, factor) : 0,
        factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK_DIMMED, factor) : 0
      );
    } else if (view instanceof CustomResultView) {
      int baseTitle = Theme.getColor(ColorId.glassText);
      int baseText = Theme.getColor(ColorId.glassTextSecondary);
      int baseIcon = Theme.getColor(ColorId.glassIcon);
      ((CustomResultView) view).setAdaptiveColors(
        factor > 0f ? ColorUtils.fromToArgb(baseTitle, BRIGHT_INK, factor) : 0,
        factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK_DIMMED, factor) : 0,
        factor > 0f ? ColorUtils.fromToArgb(baseIcon, BRIGHT_INK, factor) : 0
      );
    } else if (view instanceof InputView) {
      InputView iv = (InputView) view;
      int baseText = Theme.getColor(ColorId.glassText);
      int baseHint = Theme.getColor(ColorId.glassPlaceholder);
      iv.setTextColor(factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK, factor) : baseText);
      iv.setAdaptivePlaceholderColor(factor > 0f ? ColorUtils.fromToArgb(baseHint, BRIGHT_INK_DIMMED, factor) : 0);
    } else if (view instanceof TextView) {
      TextView tv = (TextView) view;
      int baseText = Theme.getColor(ColorId.glassText);
      int baseHint = Theme.getColor(ColorId.glassPlaceholder);
      tv.setTextColor(factor > 0f ? ColorUtils.fromToArgb(baseText, BRIGHT_INK, factor) : baseText);
      tv.setHintTextColor(factor > 0f ? ColorUtils.fromToArgb(baseHint, BRIGHT_INK_DIMMED, factor) : baseHint);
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
