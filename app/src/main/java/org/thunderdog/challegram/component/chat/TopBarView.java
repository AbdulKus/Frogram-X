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
 */
package org.thunderdog.challegram.component.chat;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.widget.GlassRippleDrawable;
import org.thunderdog.challegram.widget.NoScrollTextView;

import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;

public class TopBarView extends FrameLayoutFix {
  private static final float FLOATING_DISMISS_START_DP = 4f;
  private static final float FLOATING_DISMISS_WIDTH_DP = 44f;
  private static final float FLOATING_CONTENT_START_DP = 48f;
  private static final float FLOATING_END_DP = 14f;
  private static final float FLOATING_GAP_DP = 6f;

  public static final class ActionButton extends NoScrollTextView {
    private final boolean isNegative;

    ActionButton (Context context, boolean isNegative) {
      super(context);
      this.isNegative = isNegative;
    }

    public boolean preservesSemanticColor () {
      return isNegative;
    }

    @Override
    public boolean canScrollHorizontally (int direction) {
      return false;
    }

    @Override
    public boolean canScrollVertically (int direction) {
      return false;
    }
  }

  private static final class ActionRippleDrawable extends RippleDrawable {
    private final GradientDrawable mask;

    ActionRippleDrawable (int rippleColor) {
      this(new GradientDrawable(), rippleColor);
    }

    private ActionRippleDrawable (GradientDrawable mask, int rippleColor) {
      super(ColorStateList.valueOf(rippleColor), null, mask);
      this.mask = mask;
      this.mask.setColor(Color.WHITE);
    }

    void updateColor (int rippleColor) {
      setColor(ColorStateList.valueOf(rippleColor));
    }

    @Override
    protected void onBoundsChange (Rect bounds) {
      super.onBoundsChange(bounds);
      if (mask == null) return;
      mask.setCornerRadius(Math.min(bounds.width(), bounds.height()) / 2f);
      mask.setBounds(bounds);
      setHotspotBounds(bounds.left, bounds.top, bounds.right, bounds.bottom);
    }
  }

  private final ImageView topDismissButton;
  private final LinearLayout actionsList;

  private boolean canDismiss;
  private boolean floatingSurface;
  private int endReservedWidth;
  private @Nullable Item[] currentItems;
  private int dismissRippleColor;
  private int lastThemeSignature;

  public interface DismissListener {
    void onDismissRequest (TopBarView barView);
  }

  public static class Item {
    final int id;
    final int stringRes;
    final View.OnClickListener onClickListener;

    CharSequence text;
    boolean isNegative;
    boolean noDismiss;
    boolean noUppercase;

    public Item (int id, int stringRes, View.OnClickListener onClickListener) {
      this.id = id;
      this.stringRes = stringRes;
      this.onClickListener = onClickListener;
    }

    public Item (int id, CharSequence text, View.OnClickListener onClickListener) {
      this.id = id;
      this.stringRes = 0;
      this.text = text;
      this.onClickListener = onClickListener;
    }

    public Item setIsNegative () {
      this.isNegative = true;
      return this;
    }

    public Item setNoDismiss () {
      this.noDismiss = true;
      return this;
    }

    public Item setNoUppercase () {
      this.noUppercase = true;
      return this;
    }
  }

  private DismissListener dismissListener;

  public TopBarView (@NonNull Context context) {
    super(context);

    setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(36f)));
    ViewSupport.setThemedBackground(this, ColorId.filling, null);

    actionsList = new LinearLayout(context);
    actionsList.setOrientation(LinearLayout.HORIZONTAL);
    actionsList.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Lang.gravity() | Gravity.TOP));
    addView(actionsList);

    topDismissButton = new ImageView(context) {
      @Override
      public boolean onTouchEvent (MotionEvent event) {
        return Views.isValid(this) && super.onTouchEvent(event);
      }
    };
    topDismissButton.setOnClickListener(view -> {
      if (dismissListener != null) {
        dismissListener.onDismissRequest(this);
      }
    });
    topDismissButton.setScaleType(ImageView.ScaleType.CENTER);
    topDismissButton.setColorFilter(Theme.iconColor());
    topDismissButton.setImageResource(R.drawable.baseline_close_18);
    topDismissButton.setLayoutParams(FrameLayoutFix.newParams(Screen.dp(40f), ViewGroup.LayoutParams.MATCH_PARENT, Lang.gravity() | Gravity.TOP));
    topDismissButton.setBackgroundResource(R.drawable.bg_btn_header);
    Views.setClickable(topDismissButton);
    topDismissButton.setVisibility(View.INVISIBLE);
    addView(topDismissButton);

    lastThemeSignature = computeThemeSignature();
  }

  public void setDismissListener (DismissListener dismissListener) {
    this.dismissListener = dismissListener;
  }

  private @Nullable ViewController<?> themeProvider;

  public void addThemeListeners (@Nullable ViewController<?> themeProvider) {
    this.themeProvider = themeProvider;
    if (themeProvider != null) {
      themeProvider.addThemeFilterListener(topDismissButton, floatingSurface ? ColorId.glassIcon : ColorId.icon);
      themeProvider.addThemeInvalidateListener(this);
    }
  }

  public void setFloatingSurface (boolean enabled) {
    if (this.floatingSurface == enabled) return;
    this.floatingSurface = enabled;
    updateDismissThemeListener();
    if (currentItems != null) {
      rebuildItems(currentItems);
    } else {
      updateLayoutInsets();
      applyThemeColors();
    }
    invalidate();
  }

  public void setEndReservedWidth (int width) {
    if (this.endReservedWidth != width) {
      this.endReservedWidth = width;
      updateLayoutInsets();
    }
  }

  public void refreshTheme () {
    lastThemeSignature = computeThemeSignature();
    applyThemeColors();
    invalidate();
  }

  private void updateDismissThemeListener () {
    if (themeProvider != null) {
      themeProvider.removeThemeListenerByTarget(topDismissButton);
      themeProvider.addThemeFilterListener(topDismissButton, floatingSurface ? ColorId.glassIcon : ColorId.icon);
    }
  }

  private static int computeThemeSignature () {
    return Theme.getColor(ColorId.glassText)
      ^ Theme.getColor(ColorId.glassIcon)
      ^ Theme.getColor(ColorId.glassActive)
      ^ Theme.getColor(ColorId.textNegative)
      ^ Theme.getColor(ColorId.textNeutral)
      ^ Theme.getColor(ColorId.icon)
      ^ (Theme.isDark() ? 1 : 0);
  }

  private static int glassRippleColor () {
    return ColorUtils.alphaColor(Theme.isDark() ? .18f : .08f, Theme.getColor(ColorId.glassActive));
  }

  private static int actionRippleColor (boolean isNegative) {
    int base = Theme.getColor(isNegative ? ColorId.textNegative : ColorId.glassActive);
    return ColorUtils.alphaColor(Theme.isDark() ? .16f : .10f, base);
  }

  private void updateLayoutInsets () {
    if (floatingSurface) {
      int dismissStart = Screen.dp(FLOATING_DISMISS_START_DP);
      ViewGroup.MarginLayoutParams dismissParams = (ViewGroup.MarginLayoutParams) topDismissButton.getLayoutParams();
      boolean dismissChanged = dismissParams.width != Screen.dp(FLOATING_DISMISS_WIDTH_DP) || dismissParams.topMargin != 0
        || dismissParams.leftMargin != (Lang.rtl() ? 0 : dismissStart) || dismissParams.rightMargin != (Lang.rtl() ? dismissStart : 0);
      if (dismissChanged) {
        dismissParams.width = Screen.dp(FLOATING_DISMISS_WIDTH_DP);
        dismissParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
        Views.setMargins(dismissParams, Lang.rtl() ? 0 : dismissStart, 0, Lang.rtl() ? dismissStart : 0, 0);
        topDismissButton.setLayoutParams(dismissParams);
      }

      boolean singleWithDismiss = canDismiss && currentItems != null && currentItems.length == 1 && endReservedWidth == 0;
      int start = canDismiss ? Screen.dp(FLOATING_CONTENT_START_DP) : Screen.dp(FLOATING_END_DP);
      int end = endReservedWidth > 0 ? endReservedWidth : (singleWithDismiss ? Screen.dp(FLOATING_CONTENT_START_DP) : Screen.dp(FLOATING_END_DP));
      ViewGroup.MarginLayoutParams listParams = (ViewGroup.MarginLayoutParams) actionsList.getLayoutParams();
      int left = Lang.rtl() ? end : start;
      int right = Lang.rtl() ? start : end;
      if (listParams.topMargin != 0 || listParams.leftMargin != left || listParams.rightMargin != right) {
        Views.setMargins(listParams, left, 0, right, 0);
        actionsList.setLayoutParams(listParams);
      }
    } else {
      ViewGroup.MarginLayoutParams dismissParams = (ViewGroup.MarginLayoutParams) topDismissButton.getLayoutParams();
      if (dismissParams.width != Screen.dp(40f) || dismissParams.topMargin != 0 || dismissParams.leftMargin != 0 || dismissParams.rightMargin != 0) {
        dismissParams.width = Screen.dp(40f);
        dismissParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
        Views.setMargins(dismissParams, 0, 0, 0, 0);
        topDismissButton.setLayoutParams(dismissParams);
      }

      ViewGroup.MarginLayoutParams listParams = (ViewGroup.MarginLayoutParams) actionsList.getLayoutParams();
      if (listParams.topMargin != 0 || listParams.leftMargin != 0 || listParams.rightMargin != 0) {
        Views.setMargins(listParams, 0, 0, 0, 0);
        actionsList.setLayoutParams(listParams);
      }
    }
  }

  private void applyThemeColors () {
    if (floatingSurface) {
      topDismissButton.setColorFilter(Theme.getColor(ColorId.glassIcon));
      int ripple = glassRippleColor();
      if (!(topDismissButton.getBackground() instanceof GlassRippleDrawable)) {
        dismissRippleColor = ripple;
        topDismissButton.setBackground(new GlassRippleDrawable(ripple, true));
      } else if (dismissRippleColor != ripple) {
        dismissRippleColor = ripple;
        ((GlassRippleDrawable) topDismissButton.getBackground()).setColor(ColorStateList.valueOf(ripple));
      }
      for (int i = 0; i < actionsList.getChildCount(); i++) {
        View child = actionsList.getChildAt(i);
        if (child instanceof ActionButton) {
          ActionButton button = (ActionButton) child;
          button.setTextColor(Theme.getColor(button.isNegative ? ColorId.textNegative : ColorId.glassActive));
          if (button.getBackground() instanceof ActionRippleDrawable) {
            ((ActionRippleDrawable) button.getBackground()).updateColor(actionRippleColor(button.isNegative));
          }
        }
      }
    } else {
      topDismissButton.setColorFilter(Theme.iconColor());
      if (topDismissButton.getBackground() instanceof GlassRippleDrawable) {
        topDismissButton.setBackgroundResource(R.drawable.bg_btn_header);
      }
    }
  }

  @Override
  public void invalidate () {
    int sig = computeThemeSignature();
    if (lastThemeSignature != sig) {
      lastThemeSignature = sig;
      applyThemeColors();
    }
    super.invalidate();
  }

  public void setCanDismiss (boolean canDismiss) {
    if (this.canDismiss != canDismiss) {
      this.canDismiss = canDismiss;
      topDismissButton.setVisibility(canDismiss ? View.VISIBLE : View.GONE);
      updateLayoutInsets();
    }
  }

  public void setItems (Item... items) {
    this.currentItems = items;
    rebuildItems(items);
  }

  private void rebuildItems (Item[] items) {
    for (int i = 0; i < actionsList.getChildCount(); i++) {
      View view = actionsList.getChildAt(i);
      if (view != null && themeProvider != null) {
        themeProvider.removeThemeListenerByTarget(view);
      }
    }
    actionsList.removeAllViews();

    boolean canDismiss = false;
    if (floatingSurface) {
      int gap = Screen.dp(FLOATING_GAP_DP);
      int padding = Screen.dp(items.length >= 2 ? 6f : 10f);
      for (int i = 0; i < items.length; i++) {
        Item item = items[i];
        if (!item.noDismiss) {
          canDismiss = true;
        }
        int textColorId = item.isNegative ? ColorId.textNegative : ColorId.glassActive;
        ActionButton button = new ActionButton(getContext(), item.isNegative);
        button.setId(item.id);
        button.setTypeface(Fonts.getRobotoMedium());
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, items.length >= 2 ? 14f : 15f);
        button.setGravity(Gravity.CENTER);
        button.setTextColor(Theme.getColor(textColorId));
        button.setPadding(padding, 0, padding, 0);
        if (themeProvider != null) {
          themeProvider.addThemeTextColorListener(button, textColorId);
        }
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setSingleLine(true);
        button.setBackground(new ActionRippleDrawable(actionRippleColor(item.isNegative)));
        button.setOnClickListener(item.onClickListener);
        CharSequence text = item.text != null ? item.text : Lang.getString(item.stringRes);
        Views.setMediumText(button, item.noUppercase ? text : text.toString().toUpperCase());
        Views.setClickable(button);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (i > 0) {
          if (Lang.rtl()) {
            params.rightMargin = gap;
          } else {
            params.leftMargin = gap;
          }
        }
        button.setLayoutParams(params);
        actionsList.addView(button);
      }
    } else {
      if (items.length > 1) {
        View offsetView = new View(getContext());
        offsetView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, .75f));
        actionsList.addView(offsetView);
      }
      for (Item item : items) {
        if (!item.noDismiss) {
          canDismiss = true;
        }
        int textColorId = item.isNegative ? ColorId.textNegative : ColorId.textNeutral;
        TextView button = Views.newTextView(getContext(), 15f, Theme.getColor(textColorId), Gravity.CENTER, Views.TEXT_FLAG_BOLD | Views.TEXT_FLAG_HORIZONTAL_PADDING);
        button.setId(item.id);
        if (themeProvider != null) {
          themeProvider.addThemeTextColorListener(button, textColorId);
        }
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setSingleLine(true);
        button.setBackgroundResource(R.drawable.bg_btn_header);
        button.setOnClickListener(item.onClickListener);
        CharSequence text = item.text != null ? item.text : Lang.getString(item.stringRes);
        Views.setMediumText(button, item.noUppercase ? text : text.toString().toUpperCase());
        Views.setClickable(button);
        button.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, 2f));
        actionsList.addView(button);
      }
      if (items.length > 1) {
        View offsetView = new View(getContext());
        offsetView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, .75f));
        actionsList.addView(offsetView);
      }
    }
    this.canDismiss = canDismiss;
    topDismissButton.setVisibility(canDismiss ? View.VISIBLE : View.GONE);
    updateLayoutInsets();
    applyThemeColors();
  }
}
