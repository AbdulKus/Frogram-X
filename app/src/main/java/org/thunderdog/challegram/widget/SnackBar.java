/*
 * This file is a part of Telegram X
 * Copyright © 2014 (tgx-android@pm.me)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * File created on 30/06/2019
 */
package org.thunderdog.challegram.widget;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;

public class SnackBar extends FrameLayout {
  public interface Callback {
    void onSnackBarTransition (SnackBar v, float factor);
    default void onDestroySnackBar (SnackBar v) { }
  }

  private final LinearLayout row;
  private final TextView textView, versionView, actionView;
  private final ImageView iconView;
  private @Nullable ChatGlassDrawable glass;
  private @Nullable java.lang.ref.WeakReference<ViewController<?>> glassProvider;
  private final GradientDrawable actionPill = new GradientDrawable();
  private final android.graphics.drawable.RippleDrawable actionRipple;
  private int lastActionBase, lastActionStroke;

  private final BoolAnimator isShowing;

  public SnackBar (Context context) {
    super(context);

    setLayoutDirection(Lang.rtl() ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
    row = new LinearLayout(context);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(Screen.dp(10), Screen.dp(8), Screen.dp(10), Screen.dp(8));
    row.setBackground(SettingsCardSurface.newCardDrawable(null, GlassStyle.RADIUS_DP));
    LayoutParams card = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    card.leftMargin = card.rightMargin = Screen.dp(GlassStyle.SIDE_DP);
    card.bottomMargin = Screen.dp(GlassStyle.FLOATING_MENU_BOTTOM_DP);
    addView(row, card);

    iconView = new UpdateIconView(context);
    row.addView(iconView, new LinearLayout.LayoutParams(Screen.dp(36), Screen.dp(36)));

    LinearLayout labels = new LinearLayout(context);
    labels.setOrientation(LinearLayout.VERTICAL);
    labels.setPadding(Screen.dp(10), 0, Screen.dp(10), 0);
    row.addView(labels, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
    textView = new TextView(context);
    textView.setTextColor(Theme.getColor(ColorId.glassText));
    textView.setTypeface(Fonts.getRobotoMedium());
    textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
    labels.addView(textView);
    versionView = new TextView(context);
    versionView.setTextColor(Theme.getColor(ColorId.glassTextSecondary));
    versionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
    labels.addView(versionView);

    actionView = new TextView(context);
    actionView.setPadding(Screen.dp(14), 0, Screen.dp(14), 0);
    actionView.setMinHeight(Screen.dp(36));
    actionView.setMaxWidth(Screen.dp(148));
    actionView.setGravity(Gravity.CENTER);
    actionView.setTypeface(Fonts.getRobotoMedium());
    actionView.setTextColor(Theme.getColor(UpdateIconView.actionColorId()));
    actionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
    actionPill.setCornerRadius(Screen.dp(18f));
    GradientDrawable actionMask = new GradientDrawable();
    actionMask.setColor(Color.WHITE);
    actionMask.setCornerRadius(Screen.dp(18f));
    actionRipple = new android.graphics.drawable.RippleDrawable(
      android.content.res.ColorStateList.valueOf(ColorUtils.alphaColor(.18f, Theme.getColor(ColorId.glassActive))),
      actionPill, actionMask);
    actionView.setBackground(actionRipple);
    updateActionPill(0f);
    Views.setClickable(actionView);
    LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, Screen.dp(36));
    row.addView(actionView, actionLp);

    isShowing = new BoolAnimator(0, new FactorAnimator.Target() {
      @Override
      public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
        updateTranslation();
      }

      @Override
      public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
        updateTranslation();
        if (finalFactor == 0f && !isShowing.getValue() && callback != null) {
          callback.onDestroySnackBar(SnackBar.this);
        }
      }
    }, AnimatorUtils.DECELERATE_INTERPOLATOR, 180l);

    setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    row.setOnTouchListener((v, e) -> true);
  }

  private Callback callback;

  public SnackBar setCallback (Callback callback) {
    this.callback = callback;
    return this;
  }

  public SnackBar setText (String text) {
    textView.setText(text);
    return this;
  }

  public void setVersion (@Nullable String version) {
    versionView.setText(version);
    versionView.setVisibility(version == null || version.isEmpty() ? GONE : VISIBLE);
  }

  public SnackBar setAction (String action, Runnable callback, boolean dismissAutomatically) {
    Views.setMediumText(actionView, action);
    actionView.setOnClickListener(v -> {
      callback.run();
      if (dismissAutomatically) {
        dismissSnackBar(true);
      }
    });
    return this;
  }

  public SnackBar showSnackBar (boolean animated) {
    isShowing.setValue(true, animated);
    return this;
  }

  public SnackBar dismissSnackBar (boolean animated) {
    isShowing.setValue(false, animated);
    return this;
  }

  public void setGlassSurface (@Nullable ViewController<?> provider) {
    glassProvider = provider != null ? new java.lang.ref.WeakReference<>(provider) : null;
    attachGlass(provider);
  }

  private void attachGlass (@Nullable ViewController<?> provider) {
    if (glass != null) {
      glass.release();
      glass = null;
    }
    if (provider != null) {
      glass = provider.createMenuGlassSurface(row);
    }
    if (glass != null) {
      glass.setRadius(Screen.dp(GlassStyle.RADIUS_DP));
      glass.setAdaptiveForegroundListener(drawable -> applyAdaptiveForeground());
      row.setBackground(glass);
    } else {
      row.setBackground(SettingsCardSurface.newCardDrawable(null, GlassStyle.RADIUS_DP));
    }
    updateActionPill(0f);
  }

  public void releaseGlass () {
    glassProvider = null;
    if (glass != null) {
      glass.release();
      glass = null;
    }
  }

  @Override
  protected void onAttachedToWindow () {
    super.onAttachedToWindow();
    if (glass == null && glassProvider != null) {
      ViewController<?> provider = glassProvider.get();
      if (provider != null) {
        attachGlass(provider);
      }
    }
  }

  @Override
  protected void onDetachedFromWindow () {
    super.onDetachedFromWindow();
    if (glass != null) {
      glass.release();
      glass = null;
    }
  }

  private void updateActionPill (float darkFactor) {
    int surface = Theme.getColor(ColorId.filling);
    boolean neutralBlack = Theme.isDark() &&
      ((surface >> 16) & 255) == ((surface >> 8) & 255) && ((surface >> 8) & 255) == (surface & 255);
    int base = neutralBlack ? Color.WHITE : Theme.getColor(UpdateIconView.actionColorId());
    int fillAlpha = Theme.isDark() ? 48 : 28;
    int strokeAlpha = Theme.isDark() ? 84 : 56;
    int tinted = GlassAdaptiveForeground.tint(base, GlassAdaptiveForeground.BRIGHT_INK, darkFactor);
    int fill = ColorUtils.alphaColor(fillAlpha / 255f, tinted);
    int stroke = ColorUtils.alphaColor(strokeAlpha / 255f, tinted);
    if (lastActionBase != fill || lastActionStroke != stroke) {
      lastActionBase = fill;
      lastActionStroke = stroke;
      actionPill.setColor(fill);
      actionPill.setStroke(Math.max(1, Screen.dp(.75f)), stroke);
      actionRipple.setColor(android.content.res.ColorStateList.valueOf(ColorUtils.alphaColor(.18f, tinted)));
    }
    if (actionView.getCurrentTextColor() != tinted) {
      actionView.setTextColor(tinted);
    }
  }

  private void applyAdaptiveForeground () {
    if (glass == null) return;
    int textBase = Theme.getColor(ColorId.glassText);
    int subBase = Theme.getColor(ColorId.glassTextSecondary);
    GlassAdaptiveForeground.applyLabel(glass, textView, textBase, GlassAdaptiveForeground.BRIGHT_INK);
    GlassAdaptiveForeground.applyLabel(glass, versionView, subBase, GlassAdaptiveForeground.BRIGHT_INK_DIMMED);
    float actionDark = Theme.isDark() ? glass.darkFactorForViewRegion(actionView, .1f, .1f, .9f, .9f) : 0f;
    updateActionPill(actionDark);
  }

  public SnackBar addThemeListeners (@Nullable ViewController<?> themeProvider) {
    if (themeProvider != null) {
      themeProvider.addThemeTextColorListener(actionView, UpdateIconView.actionColorId());
      themeProvider.addThemeTextColorListener(textView, ColorId.glassText);
      themeProvider.addThemeTextColorListener(versionView, ColorId.glassTextSecondary);
      themeProvider.addThemeInvalidateListener(iconView);
      themeProvider.addThemeInvalidateListener(this);
    }
    return this;
  }

  @Override
  public void invalidate () {
    super.invalidate();
    if (glass != null) {
      glass.invalidateBackdrop();
      applyAdaptiveForeground();
    } else {
      updateActionPill(0f);
    }
  }

  public SnackBar removeThemeListeners (@Nullable ViewController<?> themeProvider) {
    if (themeProvider != null) {
      themeProvider.removeThemeListenerByTarget(textView);
      themeProvider.removeThemeListenerByTarget(actionView);
      themeProvider.removeThemeListenerByTarget(versionView);
      themeProvider.removeThemeListenerByTarget(iconView);
      themeProvider.removeThemeListenerByTarget(this);
    }
    return this;
  }

  private void updateTranslation () {
    float y = getMeasuredHeight() * (1f - isShowing.getFloatValue());
    if (getTranslationY() != y || y == 0) {
      if (callback != null) {
        callback.onSnackBarTransition(this, isShowing.getFloatValue());
      }
      setTranslationY(y);
    }
  }

  public float getVisibilityFactor () {
    return isShowing.getFloatValue();
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    updateTranslation();
  }
}
