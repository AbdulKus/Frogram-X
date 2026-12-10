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

public class CommandKeyboardLayout extends ViewGroup implements View.OnClickListener, Destroyable {
  private boolean oneTime;
  private int rowsCount;
  private int[] columnCount;

  private int spacingBig;
  private int spacing;
  private int minSize;

  private Callback callback;
  private boolean destroyed;

  public CommandKeyboardLayout (Context context) {
    super(context);
    spacingBig = Screen.dp(10f);
    spacing = Screen.dp(6f);
    minSize = Screen.dp(42f);
    size = Keyboard.getSize();
    setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, size));
  }

  @Override public void performDestroy () {
    if (destroyed) return;
    destroyed = true;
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
    resizeToContent = keyboard.resizeKeyboard;
    size = rowsCount == 0 ? 0 : minSize * rowsCount + spacing * (rowsCount - 1) + spacingBig * 2;
    requestLayout();
    if (getParent() != null) {
      ((ScrollView) getParent()).scrollTo(0, 0);
    }
  }

  private void fillLayout (TdApi.KeyboardButton[][] rows) {
    rowsCount = rows.length;
    columnCount = new int[rowsCount];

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
  private boolean resizeToContent;

  public int getViewportHeight (int availableHeight) {
    return resizeToContent ? Math.min(size, availableHeight) : availableHeight;
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    int width = MeasureSpec.getSize(widthMeasureSpec);
    int viewport = getParent() instanceof View ? ((View) getParent()).getLayoutParams().height : 0;
    int height = Math.max(size, viewport);
    setMeasuredDimension(width, height);
    layoutRows(width, height, false);
  }

  @Override
  protected void onLayout (boolean changed, int left, int top, int right, int bottom) {
    layoutRows(right - left, bottom - top, true);
  }

  private void layoutRows (int width, int height, boolean position) {
    if (rowsCount == 0) return;
    int availableHeight = Math.max(0, height - 2 * spacingBig - (rowsCount - 1) * spacing);
    int index = 0;
    for (int row = 0; row < rowsCount; row++) {
      int columns = columnCount[row];
      if (columns == 0) continue;
      int top = spacingBig + spacing * row + availableHeight * row / rowsCount;
      int bottom = spacingBig + spacing * row + availableHeight * (row + 1) / rowsCount;
      int availableWidth = Math.max(0, width - 2 * spacingBig - (columns - 1) * spacing);
      for (int column = 0; column < columns; column++) {
        View child = getChildAt(index++);
        int left = spacingBig + spacing * column + availableWidth * column / columns;
        int right = spacingBig + spacing * column + availableWidth * (column + 1) / columns;
        if (position) {
          child.layout(left, top, right, bottom);
        } else {
          child.measure(MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY));
        }
      }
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
  }

}
