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
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.R;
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

public class SnackBar extends FrameLayout {
  public interface Callback {
    void onSnackBarTransition (SnackBar v, float factor);
    default void onDestroySnackBar (SnackBar v) { }
  }

  private final TextView textView, versionView, actionView;
  private final ImageView iconView;

  private final BoolAnimator isShowing;

  public SnackBar (Context context) {
    super(context);

    setLayoutDirection(Lang.rtl() ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
    LinearLayout row = new LinearLayout(context);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(Screen.dp(10), Screen.dp(6), Screen.dp(6), Screen.dp(6));
    row.setBackground(SettingsCardSurface.newCardDrawable(null, 22f));
    LayoutParams card = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    card.leftMargin = card.rightMargin = Screen.dp(GlassStyle.SIDE_DP);
    card.bottomMargin = Screen.dp(GlassStyle.FLOATING_MENU_BOTTOM_DP);
    addView(row, card);

    iconView = new ImageView(context);
    iconView.setImageResource(R.drawable.baseline_system_update_24);
    iconView.setScaleType(ImageView.ScaleType.CENTER);
    row.addView(iconView, new LinearLayout.LayoutParams(Screen.dp(32), Screen.dp(40)));

    LinearLayout labels = new LinearLayout(context);
    labels.setOrientation(LinearLayout.VERTICAL);
    labels.setPadding(Screen.dp(6), 0, Screen.dp(6), 0);
    row.addView(labels, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
    textView = new TextView(context);
    textView.setTextColor(Theme.getColor(ColorId.glassText));
    textView.setTypeface(Fonts.getRobotoMedium());
    textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
    labels.addView(textView);
    versionView = new TextView(context);
    versionView.setTextColor(Theme.getColor(ColorId.glassTextSecondary));
    versionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
    labels.addView(versionView);

    actionView = new TextView(context);
    actionView.setPadding(Screen.dp(12), Screen.dp(8), Screen.dp(12), Screen.dp(8));
    actionView.setMinHeight(Screen.dp(44));
    actionView.setMaxWidth(Screen.dp(144));
    actionView.setGravity(Gravity.CENTER);
    actionView.setTextColor(Theme.getColor(ColorId.glassActive));
    actionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
    actionView.setBackground(GlassMenuStyle.rowBackground(true));
    Views.setClickable(actionView);
    row.addView(actionView, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    iconView.setColorFilter(Theme.getColor(ColorId.glassActive));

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

  public SnackBar addThemeListeners (@Nullable ViewController<?> themeProvider) {
    if (themeProvider != null) {
      themeProvider.addThemeTextColorListener(actionView, ColorId.glassActive);
      themeProvider.addThemeTextColorListener(textView, ColorId.glassText);
      themeProvider.addThemeTextColorListener(versionView, ColorId.glassTextSecondary);
      themeProvider.addThemeFilterListener(iconView, ColorId.glassActive);
      themeProvider.addThemeInvalidateListener(this);
    }
    return this;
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
