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
 * File created on 13/08/2015 at 09:17
 */
package org.thunderdog.challegram.component.chat;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.ScrollView;

import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.widget.ChatGlassDrawable;
import org.thunderdog.challegram.widget.GlassAdaptiveForeground;
import org.thunderdog.challegram.FillingDrawable;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Keyboard;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.v.EditText;
import org.thunderdog.challegram.widget.CustomEmojiTextView;
import org.thunderdog.challegram.widget.TextView;

import me.vkryl.android.ViewUtils;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.lambda.Destroyable;

public class CommandKeyboardLayout extends ViewGroup implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener, View.OnClickListener, Destroyable {
  private boolean oneTime;
  private int rowsCount;
  private int[] columnCount;

  private int spacingBig;
  private int spacing;
  private int minSize;

  private boolean blockLayout;

  private Callback callback;
  private ViewTreeObserver observer;
  private boolean destroyed;

  public CommandKeyboardLayout (Context context) {
    super(context);
    spacingBig = Screen.dp(10f);
    spacing = Screen.dp(6f);
    minSize = Screen.dp(42f);
    size = Keyboard.getSize();
    setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, size));
    addOnAttachStateChangeListener(this);
  }

  @Override public void onViewAttachedToWindow (View view) {
    if (destroyed) return;
    removePreDrawListener();
    observer = getViewTreeObserver();
    observer.addOnPreDrawListener(this);
  }

  private void removePreDrawListener () {
    if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
    observer = null;
  }

  @Override public void onViewDetachedFromWindow (View view) {
    removePreDrawListener();
    keyboardState = 0;
    framesDropped = 0;
  }

  @Override public void performDestroy () {
    if (destroyed) return;
    destroyed = true;
    removePreDrawListener();
    removeOnAttachStateChangeListener(this);
    for (int i = 0; i < getChildCount(); i++) {
      View child = getChildAt(i);
      if (child instanceof Destroyable) ((Destroyable) child).performDestroy();
    }
    callback = null;
  }

  public void setThemeProvider (@Nullable ViewController<?> themeProvider) {
    this.themeProvider = themeProvider;
    minSize = Screen.dp(glassColors() ? 48f : 42f);
  }

  public void setCallback (Callback callback) {
    this.callback = callback;
  }

  public int getSize () {
    return size;
  }

  public void setKeyboard (TdApi.ReplyMarkupShowKeyboard keyboard) {
    oneTime = keyboard.oneTime;
    fillLayout(keyboard.rows);
    resizeKeyboard(keyboard.resizeKeyboard);
    // The floating keyboard is narrower than the screen. Reuse its actual
    // width when a bot replaces the rows without resizing the parent.
    layoutChildren(getMeasuredWidth() > 0 ? getMeasuredWidth() : Screen.currentWidth(), false, 0);
    requestLayout();
    if (getParent() != null) {
      ((ScrollView) getParent()).scrollTo(0, 0);
    }
  }

  private void fillLayout (TdApi.KeyboardButton[][] rows) {
    rowsCount = rows.length;
    columnCount = new int[rowsCount];
    blockLayout = true;

    int count = getChildCount();
    int column = 0, j = 0;

    for (TdApi.KeyboardButton[] columns : rows) {
      columnCount[column++] = columns.length;
      for (TdApi.KeyboardButton c : columns) {
        TextView text;
        if (j >= count) {
          text = genButton();
          addView(text);
        } else {
          text = (TextView) getChildAt(j);
          text.setVisibility(View.VISIBLE);
        }
        text.setTag(c);
        text.setText(buttonText(c));
        applyButtonStyle(text, c.style);

        j++;
      }
    }
    if (count > j) {
      for (int i = count - 1; i >= j; i--) {
        View view = getChildAt(i);
        if (view == null) {
          continue;
        }
        if (i > 10) {
          if (themeProvider != null) {
            themeProvider.removeThemeListenerByTarget(view);
          }
          if (view instanceof Destroyable) ((Destroyable) view).performDestroy();
          removeViewAt(i);
        } else {
          view.setVisibility(View.GONE);
        }
      }
    }
    blockLayout = false;
  }

  private void resizeKeyboard (boolean customSize) {
    int size = minSize * rowsCount + spacing * (rowsCount - 1) + spacingBig * 2;
    setSize(size, customSize ? size : Keyboard.getSize());
  }

  private @Nullable ViewController<?> themeProvider;

  private TextView genButton () {
    TextView text = new CustomEmojiTextView(getContext(), themeProvider != null ? themeProvider.tdlib() : null);
    text.setScrollDisabled(true);
    ViewUtils.setBackground(text, Theme.rectSelector(18f, 0f, ColorId.chatKeyboardButton));
    if (themeProvider != null) {
      themeProvider.addThemeInvalidateListener(text);
    }
    text.setGravity(Gravity.CENTER);
    text.setPadding(Screen.dp(12f), Screen.dp(6f), Screen.dp(12f), Screen.dp(6f));
    text.setTextColor(Theme.textAccentColor());
    if (themeProvider != null) {
      themeProvider.addThemeTextColorListener(text, glassColors() ? ColorId.glassIcon : ColorId.text);
    }
    text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
    text.setTypeface(Fonts.getRobotoMedium());
    text.setOnClickListener(this);
    //noinspection ResourceType
    text.setLayoutParams(new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
    Views.setClickable(text);
    return text;
  }

  private CharSequence buttonText (TdApi.KeyboardButton button) {
    String text = button.text != null ? button.text : "";
    if (button.iconCustomEmojiId == 0) {
      return text;
    }
    String placeholder = "⭐";
    return TD.toCharSequence(new TdApi.FormattedText(placeholder + " " + text, new TdApi.TextEntity[] {
      new TdApi.TextEntity(0, placeholder.length(), new TdApi.TextEntityTypeCustomEmoji(button.iconCustomEmojiId))
    }));
  }

  public void applyGlassForeground (ChatGlassDrawable glass) {
    if (!glassColors()) return;
    int color = Theme.getColor(ColorId.glassIcon);
    for (int i = 0; i < getChildCount(); i++) {
      View view = getChildAt(i);
      if (view instanceof TextView && view.getVisibility() == VISIBLE &&
          view.getTag() instanceof TdApi.KeyboardButton && buttonStyleColor(((TdApi.KeyboardButton) view.getTag()).style) == 0) {
        GlassAdaptiveForeground.applyLabel(glass, (TextView) view, color, GlassAdaptiveForeground.BRIGHT_INK);
      }
    }
  }

  private boolean glassColors () {
    return themeProvider instanceof org.thunderdog.challegram.ui.MessagesController &&
      ((org.thunderdog.challegram.ui.MessagesController) themeProvider).useFloatingInput();
  }

  private void applyButtonStyle (TextView text, TdApi.ButtonStyle style) {
    int color = buttonStyleColor(style);
    int contentColorId = color != 0 ? ColorId.white : glassColors() ? ColorId.glassIcon : ColorId.text;
    if (themeProvider != null) {
      themeProvider.removeThemeListenerByTarget(text);
      themeProvider.addThemeInvalidateListener(text);
      themeProvider.addThemeTextColorListener(text, contentColorId);
    }
    if (color == 0) {
      ViewUtils.setBackground(text, glassColors() ? glassButtonBackground() : Theme.rectSelector(18f, 0f, ColorId.chatKeyboardButton));
      text.setTextColor(Theme.getColor(contentColorId));
    } else {
      ViewUtils.setBackground(text, coloredButtonBackground(color));
      text.setTextColor(Color.WHITE);
    }
  }

  private Drawable glassButtonBackground () {
    FillingDrawable filling = new FillingDrawable(ColorId.glassActive, 10f);
    filling.setAlphaFactor(.06f);
    GradientDrawable mask = new GradientDrawable();
    mask.setColor(Color.WHITE);
    mask.setCornerRadius(Screen.dp(10f));
    return new RippleDrawable(ColorStateList.valueOf(Color.TRANSPARENT), filling, mask) {
      private int tint;
      @Override public void draw (Canvas canvas) {
        int color = ColorUtils.alphaColor(.08f, Theme.getColor(ColorId.glassActive));
        if (tint != color) { tint = color; setColor(ColorStateList.valueOf(color)); }
        super.draw(canvas);
      }
    };
  }

  private static int buttonStyleColor (TdApi.ButtonStyle style) {
    if (style == null) return 0;
    switch (style.getConstructor()) {
      case TdApi.ButtonStylePrimary.CONSTRUCTOR: return 0xff229af0;
      case TdApi.ButtonStyleDanger.CONSTRUCTOR: return 0xffdb4646;
      case TdApi.ButtonStyleSuccess.CONSTRUCTOR: return 0xff40b135;
      default: return 0;
    }
  }

  private static GradientDrawable coloredButton (int color) {
    GradientDrawable drawable = new GradientDrawable();
    drawable.setColor(color);
    drawable.setCornerRadius(Screen.dp(10f));
    return drawable;
  }

  private static android.graphics.drawable.Drawable coloredButtonBackground (int color) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      return new RippleDrawable(ColorStateList.valueOf(0x33ffffff), coloredButton(color), coloredButton(Color.WHITE));
    }
    StateListDrawable result = new StateListDrawable();
    result.addState(new int[] {android.R.attr.state_pressed}, coloredButton(me.vkryl.core.ColorUtils.fromToArgb(color, Color.BLACK, .15f)));
    result.addState(new int[0], coloredButton(color));
    return result;
  }

  @Override
  public void onClick (View v) {
    if (callback == null) {
     return;
    }
    TdApi.KeyboardButton button = (TdApi.KeyboardButton) v.getTag();

    switch (button.type.getConstructor()) {
      case TdApi.KeyboardButtonTypeText.CONSTRUCTOR: {
        callback.onCommandPressed(button.text);
        if (oneTime) {
          callback.onDestroyCommandKeyboard();
        }
        break;
      }
      case TdApi.KeyboardButtonTypeRequestLocation.CONSTRUCTOR: {
        callback.onRequestLocation(oneTime);
        break;
      }
      case TdApi.KeyboardButtonTypeRequestPoll.CONSTRUCTOR: {
        TdApi.KeyboardButtonTypeRequestPoll type = (TdApi.KeyboardButtonTypeRequestPoll) button.type;
        callback.onRequestPoll(oneTime, type.forceQuiz, type.forceRegular);
        break;
      }
      case TdApi.KeyboardButtonTypeRequestPhoneNumber.CONSTRUCTOR: {
        callback.onRequestContact(oneTime);
        break;
      }
      case TdApi.KeyboardButtonTypeWebApp.CONSTRUCTOR: {
        callback.onOpenWebApp(button.text, ((TdApi.KeyboardButtonTypeWebApp) button.type).url, oneTime);
        break;
      }
      case TdApi.KeyboardButtonTypeRequestUsers.CONSTRUCTOR: {
        callback.onRequestUsers((TdApi.KeyboardButtonTypeRequestUsers) button.type, oneTime);
        break;
      }
      case TdApi.KeyboardButtonTypeRequestChat.CONSTRUCTOR: {
        callback.onRequestChat((TdApi.KeyboardButtonTypeRequestChat) button.type, oneTime);
        break;
      }
    }
  }

  private int size;

  public int getParentSize () {
    ViewParent parent = getParent();
    if (parent != null) {
      ViewGroup viewGroup = (ViewGroup) parent;
      return viewGroup.getLayoutParams().height - viewGroup.getPaddingBottom();
    }
    return 0;
  }

  public void setSize (int size, int parentSize) {
    boolean hasParent = getParent() != null;
    if (hasParent) {
      ((View) getParent()).getLayoutParams().height = Math.min(parentSize, minSize * 7);
    }
    if (this.size != size) {
      this.size = size;
      getLayoutParams().height = size;
      requestLayout();
    } else if (hasParent) {
      getParent().requestLayout();
    }
    if (hasParent && callback != null) {
      callback.onResizeCommandKeyboard(getParentSize());
    }
  }

  // Layout

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    setMeasuredDimension(widthMeasureSpec, MeasureSpec.makeMeasureSpec(Math.max(getParentSize(), size) + getPaddingBottom() + getPaddingTop(), MeasureSpec.EXACTLY));
    // children measuring is inside onLayout
  }

  int wasChanged;

  @Override
  protected void onLayout (boolean changed, int l, int t, int r, int b) {
    int width = r - l;

    if (blockLayout) {
      if (changed) {
        wasChanged = width;
      }
      return;
    }

    if (wasChanged != 0) {
      width = wasChanged;
      changed = true;
      wasChanged = 0;
    }

    if (changed) {
      layoutChildren(width, true, 0);
    } else {
      for (int i = 0; i < getChildCount(); i++) {
        View v = getChildAt(i);
        if (v.getVisibility() == View.GONE) continue;
        MarginLayoutParams mp = (MarginLayoutParams) v.getLayoutParams();
        v.measure(MeasureSpec.makeMeasureSpec(mp.width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(mp.height, MeasureSpec.EXACTLY));
        v.layout(mp.leftMargin, mp.topMargin, mp.leftMargin + mp.width, mp.topMargin + mp.height);
      }
    }
  }

  private void layoutChildren (int currentWidth, boolean layout, int top) {
    int count = getChildCount();
    if (rowsCount == 0 || count == 0) return;

    float frameWidth = currentWidth - spacingBig * 2 - spacing * (columnCount[0] - 1);
    float frameHeight = Math.max(getParentSize(), size) - spacingBig * 2 - spacing * (rowsCount - 1);

    int cx = spacingBig;
    int cy = spacingBig;
    int cw = (int) (frameWidth / (float) columnCount[0]);
    int ch = (int) (frameHeight / (float) rowsCount);

    int row = 0;
    int i = 0, c = 0;
    while (i < count) {
      if (columnCount[row] == 0) {
        row++;
        continue;
      }

      View v = getChildAt(i);
      layoutChild(v, cx, cy, cw, ch);
      if (layout) {
        v.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        v.layout(cx, top + cy, cw + cx, top + cy + ch);
      }

      i++;
      c++;

      if (c == columnCount[row]) {
        if (++row == rowsCount) {
          break;
        }
        cx = spacingBig;
        cy = cy + spacing + ch;
        frameWidth = currentWidth - spacingBig * 2 - spacing * (columnCount[row] - 1);
        cw = (int) (frameWidth / (float) columnCount[row]);
        c = 0;
      } else {
        cx += cw + spacing;
      }
    }
  }

  private void layoutChild (View child, int x, int y, int w, int h) {
    MarginLayoutParams params = (MarginLayoutParams) child.getLayoutParams();

    if (params.leftMargin != x || params.topMargin != y || params.width != w || params.height != h) {
      params.leftMargin = x;
      params.topMargin = y;
      params.width = w;
      params.height = h;
      child.requestLayout();
    }
  }

  public interface Callback {
    void onCommandPressed (String command);
    void onRequestLocation (boolean oneTime);
    void onRequestContact (boolean oneTime);
    void onRequestPoll (boolean oneTime, boolean forceQuiz, boolean forceRegular);
    void onOpenWebApp (String buttonText, String url, boolean oneTime);
    void onRequestUsers (TdApi.KeyboardButtonTypeRequestUsers button, boolean oneTime);
    void onRequestChat (TdApi.KeyboardButtonTypeRequestChat button, boolean oneTime);
    void onDestroyCommandKeyboard ();
    void onResizeCommandKeyboard (int size);
  }

  // TODO: 13/08/15 Merge this code with EmojiLayout
  // Keyboard utils

  int keyboardState;

  public void showKeyboard (EditText input) {
    keyboardState = 1;
    Keyboard.show(input);
  }

  public void hideKeyboard (EditText input) {
    keyboardState = 2;
    Keyboard.hide(input);
  }

  public void onKeyboardStateChanged (boolean visible) {
    if (keyboardState == 1 && visible) {
      framesDropped = 35;
    } else if (keyboardState == 2 && !visible) {
      keyboardState = 0;
    }
  }

  private int framesDropped;

  @Override
  public boolean onPreDraw () {
    if (keyboardState == 1) {
      if (++framesDropped >= 40) {
        framesDropped = 0;
        keyboardState = 0;
        return true;
      }
      return false;
    }

    if (keyboardState == 2) {
      if (++framesDropped >= 40) {
        framesDropped = 0;
        keyboardState = 0;
        return true;
      }
      return false;
    }

    return true;
  }
}
