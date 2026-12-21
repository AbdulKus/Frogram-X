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
 * File created on 18/05/2015 at 04:27
 */
package org.thunderdog.challegram.support;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.DatePicker;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.FillingDrawable;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.ThemeDelegate;
import org.thunderdog.challegram.theme.ThemeManager;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;

import me.vkryl.android.ViewUtils;
import me.vkryl.core.ColorUtils;

public class ViewSupport {
  public static FillingDrawable setThemedBackground (View view, @ColorId int colorId) {
    return setThemedBackground(view, colorId, null);
  }

  public static FillingDrawable setThemedBackground (View view, @ColorId int colorId, @Nullable ViewController<?> themeProvider) {
    FillingDrawable result = null;
    if (view != null) {
      Drawable existingBackground = view.getBackground();
      if (existingBackground instanceof FillingDrawable) {
        result = (FillingDrawable) existingBackground;
        result.setColorId(colorId);
      } else {
        ViewUtils.setBackground(view, result = new FillingDrawable(colorId));
      }
      if (themeProvider != null) {
        themeProvider.addThemeInvalidateListener(view);
      }
    }
    return result;
  }

  public static int clipPath (Canvas c, Path path) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT && path != null) {
      int result = c.save();
      try {
        c.clipPath(path);
        return result;
      } catch (Throwable ignored) {
        c.restoreToCount(result);
        return Integer.MIN_VALUE;
      }
    }
    return Integer.MIN_VALUE;
  }

  public static void restoreClipPath (Canvas c, int restoreToCount) {
    if (restoreToCount != Integer.MIN_VALUE) {
      c.restoreToCount(restoreToCount);
    }
  }

  public static void showDatePicker (final DatePickerDialog dialog) {
    // Material embeds its action bar inside the picker. Let the whole picker
    // measure at its natural height, even with stacked actions or a short window.
    DatePicker picker = dialog.getDatePicker();
    if (picker.getParent() == null) {
      ScrollView viewport = new ScrollView(dialog.getContext());
      viewport.addView(picker, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
      dialog.setView(viewport);
    }
    dialog.setOnShowListener(ignored -> {
      View header = Views.tryFindAndroidView(dialog.getContext(), dialog, "date_picker_header");
      if (header != null) {
        ThemeDelegate theme = ThemeManager.instance().currentTheme(false);
        header.setBackgroundColor(ColorUtils.compositeColor(theme.getColor(ColorId.headerBackground), theme.getColor(ColorId.headerPickerBackground)));
        int textColor = ColorUtils.compositeColor(theme.getColor(ColorId.headerText), theme.getColor(ColorId.headerPickerText));
        for (String name : new String[] {"date_picker_header_year", "date_picker_header_date"}) {
          View label = Views.tryFindAndroidView(dialog.getContext(), dialog, name);
          if (label instanceof TextView) ((TextView) label).setTextColor(textColor);
        }
      }
    });
    dialog.setButton(DialogInterface.BUTTON_POSITIVE, Lang.getString(R.string.OK), dialog);
    dialog.setButton(DialogInterface.BUTTON_NEGATIVE, Lang.getString(R.string.Cancel), dialog);
    dialog.show();
    BaseActivity.modifyAlert(dialog.getContext(), dialog, null);
  }

  public static void showTimePicker (final TimePickerDialog dialog) {
    dialog.setButton(DialogInterface.BUTTON_POSITIVE, Lang.getString(R.string.OK), dialog);
    dialog.setButton(DialogInterface.BUTTON_NEGATIVE, Lang.getString(R.string.Cancel), dialog);

    dialog.show();
    // Nothing to do?
    BaseActivity.modifyAlert(dialog.getContext(), dialog, null);
  }

  @SuppressWarnings("deprecation")
  public static Drawable getDrawable (final Context context, final @DrawableRes int resource) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      return context.getDrawable(resource);
    } else {
      return context.getResources().getDrawable(resource);
    }
  }

  public static Drawable getDrawableFilter (final Context context, final @DrawableRes int resource, final ColorFilter filter) {
    Drawable drawable = getDrawable(context, resource);
    drawable.setColorFilter(filter);
    return drawable;
  }

  public static void setHigherElevation(View higher, View lower, boolean needElevation) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      if (needElevation) {
        higher.setElevation(lower.getElevation() + 1);
      }
      higher.setTranslationZ(lower.getTranslationZ() + 1);
    }
  }

  public static void setHigherElevation (View lower) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      lower.setTranslationZ(Screen.dp(4f));
    }
  }
}
