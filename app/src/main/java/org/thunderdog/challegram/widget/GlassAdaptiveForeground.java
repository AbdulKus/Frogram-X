package org.thunderdog.challegram.widget;

import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;

import org.thunderdog.challegram.component.chat.MessageSenderButton;
import org.thunderdog.challegram.component.chat.ChatBottomBarView;
import org.thunderdog.challegram.component.chat.InputView;
import org.thunderdog.challegram.component.chat.MessagePreviewView;
import org.thunderdog.challegram.component.chat.PinnedMessagesBar;
import org.thunderdog.challegram.component.chat.TopBarView;
import org.thunderdog.challegram.component.chat.VoiceVideoButtonView;
import org.thunderdog.challegram.component.inline.CustomResultView;
import org.thunderdog.challegram.navigation.BackHeaderButton;
import org.thunderdog.challegram.navigation.ComplexHeaderView;
import org.thunderdog.challegram.navigation.CounterHeaderView;
import org.thunderdog.challegram.navigation.HeaderButton;
import org.thunderdog.challegram.navigation.ViewPagerTopView;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;

import java.util.WeakHashMap;

import me.vkryl.core.ColorUtils;

/** Brightens foreground controls over translucent dark glass to crisp white on bright backdrops. */
public final class GlassAdaptiveForeground {
  public static final int BRIGHT_INK = 0xffffffff;
  public static final int BRIGHT_INK_DIMMED = 0xccffffff;
  public static final int BRIGHT_INK_SECONDARY = BRIGHT_INK_DIMMED;

  public static int tint (int baseColor, int brightColor, float factor) {
    return factor > 0f ? ColorUtils.fromToArgb(baseColor, brightColor, factor) : baseColor;
  }

  public static void applyLabel (ChatGlassDrawable glass, TextView label, int baseColor, int brightColor) {
    float factor = glass.darkFactorForViewRegion(label, .15f, .22f, .85f, .78f);
    int color = tint(baseColor, brightColor, factor);
    if (label.getCurrentTextColor() != color) label.setTextColor(color);
  }

  public static void applyMenuRow (ChatGlassDrawable glass, TextView row, int baseColor, int iconColor) {
    applyLabel(glass, row, baseColor, BRIGHT_INK);
    // The icon occupies the start gutter; don't derive its tint from the label.
    boolean rtl = org.thunderdog.challegram.core.Lang.rtl();
    float factor = glass.darkFactorForViewRegion(row, rtl ? .72f : .03f, .24f, rtl ? .97f : .28f, .76f);
    int color = tint(iconColor, BRIGHT_INK, factor);
    ColorStateList current = TextViewCompat.getCompoundDrawableTintList(row);
    if (current == null || current.getDefaultColor() != color) {
      TextViewCompat.setCompoundDrawableTintList(row, ColorStateList.valueOf(color));
    }
  }


  private final WeakHashMap<View, Float> lastFactors = new WeakHashMap<>();
  private final WeakHashMap<View, float[]> multiFactors = new WeakHashMap<>();
  private final WeakHashMap<TextView, LabelColors> labelColors = new WeakHashMap<>();
  private final Rect tempRectA = new Rect();
  private final Rect tempRectB = new Rect();
  private final Rect tempRectC = new Rect();
  private int lastThemeSignature;

  public void resetTargets () {
    lastFactors.clear();
    multiFactors.clear();
  }

  public void resetTarget (@Nullable View view) {
    if (view == null) return;
    lastFactors.remove(view);
    multiFactors.remove(view);
  }

  public void apply (ChatGlassDrawable drawable, View... targets) {
    if (drawable == null || targets == null) return;
    if (drawable.consumeForegroundReset()) {
      resetTargets();
    }
    int sig = Theme.getColor(ColorId.glassText) ^ Theme.getColor(ColorId.glassIcon) ^ Theme.getColor(ColorId.glassTextSecondary);
    boolean themeChanged = lastThemeSignature != sig;
    lastThemeSignature = sig;
    for (View target : targets) {
      applyView(drawable, target, 0, themeChanged);
    }
  }

  private void applyView (ChatGlassDrawable drawable, View view, int depth, boolean themeChanged) {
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
    if (view instanceof ViewPagerTopView) {
      ((ViewPagerTopView) view).setAdaptiveBackdrop(drawable);
      return;
    }
    if (view instanceof ComplexHeaderView) {
      applyComplexHeader(drawable, (ComplexHeaderView) view, themeChanged);
      return;
    }
    if (view instanceof MessagePreviewView) {
      applyMessagePreview(drawable, (MessagePreviewView) view, themeChanged);
      return;
    }
    if (isLeafTarget(view)) {
      if (view instanceof TopBarView.ActionButton && ((TopBarView.ActionButton) view).preservesSemanticColor()) {
        return;
      }
      float factor = sampleFactorForView(drawable, view);
      if (view instanceof TextView && !(view instanceof InputView)) {
        applyTextView((TextView) view, factor);
        return;
      }
      if (!shouldUpdate(view, factor) && !(themeChanged && factor > 0f)) return;
      lastFactors.put(view, factor);
      tintLeaf(view, factor);
      return;
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      int count = group.getChildCount();
      for (int i = 0; i < count; i++) {
        applyView(drawable, group.getChildAt(i), depth + 1, themeChanged);
      }
    }
  }

  private static final class LabelColors {
    ColorStateList text, hint, appliedText, appliedHint;
  }

  private void applyTextView (TextView view, float factor) {
    LabelColors state = labelColors.get(view);
    if (state == null) {
      if (factor <= 0f) return;
      state = new LabelColors();
      labelColors.put(view, state);
    }
    // A theme change or rebinding can supply a new base colour while the view
    // is still tinted. Keep that colour and its original state list.
    ColorStateList text = view.getTextColors(), hint = view.getHintTextColors();
    if (text != state.appliedText) state.text = text;
    if (hint != state.appliedHint) state.hint = hint;
    if (factor <= 0f) {
      if (state.text != null && text != state.text) view.setTextColor(state.text);
      if (state.hint != null && hint != state.hint) view.setHintTextColor(state.hint);
      labelColors.remove(view);
      return;
    }
    int color = tint(state.text.getColorForState(view.getDrawableState(), state.text.getDefaultColor()), BRIGHT_INK, factor);
    if (view.getCurrentTextColor() != color) {
      view.setTextColor(color);
      state.appliedText = view.getTextColors();
    }
    if (state.hint != null) {
      int hintColor = tint(state.hint.getColorForState(view.getDrawableState(), state.hint.getDefaultColor()), BRIGHT_INK_DIMMED, factor);
      if (view.getCurrentHintTextColor() != hintColor) {
        view.setHintTextColor(hintColor);
        state.appliedHint = view.getHintTextColors();
      }
    }
  }

  private boolean shouldUpdate (View view, float factor) {
    Float prev = lastFactors.get(view);
    float prevFactor = prev != null ? prev : 0f;
    return factorChanged(factor, prevFactor);
  }

  private static boolean factorChanged (float next, float prev) {
    if (next == prev) return false;
    return next <= 0f || next >= 1f || Math.abs(next - prev) >= .01f;
  }

  private static float sampleFactorForView (ChatGlassDrawable drawable, View view) {
    if (!Theme.isDark()) return 0f;
    if (view instanceof MessageSenderButton) {
      View buttonView = ((MessageSenderButton) view).getButtonView();
      if (buttonView != null && buttonView.getWidth() > 0 && buttonView.getHeight() > 0 && buttonView.getWindowToken() != null) {
        view = buttonView;
      }
    }
    if (view instanceof HeaderButton || view instanceof VoiceVideoButtonView
        || view instanceof SendButton
      || view instanceof MessageSenderButton
      || view instanceof SendAsFileButton || view instanceof CircleButton || view instanceof ImageView) {
      return drawable.darkFactorForViewRegion(view, .2f, .2f, .8f, .8f);
    }
    return drawable.darkFactorForView(view);
  }

  private void applyComplexHeader (ChatGlassDrawable drawable, ComplexHeaderView header, boolean themeChanged) {
    float titleFactor = 0f, subFactor = 0f, muteFactor = 0f;
    if (Theme.isDark()) {
      boolean hasMute = header.fillAdaptiveBounds(tempRectA, tempRectB, tempRectC);
      titleFactor = tempRectA.isEmpty() ? drawable.darkFactorForView(header) : drawable.darkFactorForViewRegion(header, tempRectA);
      subFactor = tempRectB.isEmpty() ? titleFactor : drawable.darkFactorForViewRegion(header, tempRectB);
      muteFactor = hasMute && !tempRectC.isEmpty() ? drawable.darkFactorForViewRegion(header, tempRectC) : titleFactor;
    }
    float[] prev = multiFactors.get(header);
    if (!themeChanged && prev != null && !factorChanged(titleFactor, prev[0]) && !factorChanged(subFactor, prev[1]) && !factorChanged(muteFactor, prev[2])) {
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

  private void applyMessagePreview (ChatGlassDrawable drawable, MessagePreviewView preview, boolean themeChanged) {
    float titleFactor = 0f, contentFactor = 0f;
    if (Theme.isDark()) {
      preview.fillAdaptiveBounds(tempRectA, tempRectB);
      titleFactor = tempRectA.isEmpty() ? drawable.darkFactorForView(preview) : drawable.darkFactorForViewRegion(preview, tempRectA);
      contentFactor = tempRectB.isEmpty() ? titleFactor : drawable.darkFactorForViewRegion(preview, tempRectB);
    }
    float[] prev = multiFactors.get(preview);
    if (!themeChanged && prev != null && !factorChanged(titleFactor, prev[0]) && !factorChanged(contentFactor, prev[1])) {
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
      || view instanceof CounterHeaderView
      || view instanceof VoiceVideoButtonView
      || view instanceof SendButton
      || view instanceof MessageSenderButton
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
    } else if (view instanceof CounterHeaderView) {
      ((CounterHeaderView) view).setAdaptiveInkFactor(factor);
    } else if (view instanceof SendButton) {
      ((SendButton) view).setAdaptiveInkFactor(factor);
    } else if (view instanceof MessageSenderButton) {
      int base = Theme.getColor(ColorId.glassIcon);
      ((MessageSenderButton) view).setAdaptiveIconColor(factor > 0f ? tint(base, BRIGHT_INK, factor) : 0);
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
