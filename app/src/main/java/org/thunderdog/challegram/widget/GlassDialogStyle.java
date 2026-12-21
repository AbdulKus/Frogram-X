/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.widget;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeDelegate;
import org.thunderdog.challegram.theme.ThemeManager;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.util.GlassPalette;

import java.util.WeakHashMap;

import me.vkryl.core.ColorUtils;

/** Shared translucent glass card, outline and pill button styling for popup dialogs. */
public final class GlassDialogStyle {
  public static final float RADIUS_DP = GlassStyle.RADIUS_DP;
  public static final float BUTTON_RADIUS_DP = 14f;
  public static final float DIM_COMPACT = .20f;
  public static final float DIM_REGULAR = .30f;

  private static final int[] ALERT_BUTTONS = {
    DialogInterface.BUTTON_POSITIVE,
    DialogInterface.BUTTON_NEGATIVE,
    DialogInterface.BUTTON_NEUTRAL
  };

  private GlassDialogStyle () { }

  private static boolean isNeutral (int color) {
    int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
    return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) <= 4;
  }

  public static int primaryFill (ThemeDelegate theme) {
    int accent = theme.getColor(ColorId.glassActive);
    // Neutral black themes map textLink/glassActive to mid-grey, which reads as disabled on a solid pill.
    if (theme.isDark() && isNeutral(theme.getColor(ColorId.filling)) && isNeutral(accent)) {
      return theme.getColor(ColorId.fillingPositive);
    }
    return accent;
  }

  public static int contrastInk (int fill) {
    return GlassPalette.ratio(fill, Color.WHITE) >= GlassPalette.ratio(fill, Color.BLACK)
      ? Color.WHITE : Color.BLACK;
  }

  public static int actionColor (ThemeDelegate theme) {
    int accent = theme.getColor(ColorId.glassActive);
    int filling = ColorUtils.fromToArgb(theme.getColor(ColorId.filling), accent, theme.isDark() ? .035f : .045f);
    int pill = GlassPalette.blend(filling, accent, .12f);
    return GlassPalette.ratio(accent, pill) >= 4.5 ? accent : theme.getColor(ColorId.glassText);
  }

  public static int dialogWidth (Context context, float maxDp, float horizontalMarginDp) {
    int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
    return Math.min(screenWidth - Screen.dp(horizontalMarginDp), Screen.dp(maxDp));
  }

  public static ColorStateList buttonTextColor (int color) {
    return new ColorStateList(
      new int[][] {
        new int[] {-android.R.attr.state_enabled},
        new int[0]
      },
      new int[] {
        ColorUtils.alphaColor(.45f, color),
        color
      }
    );
  }

  public static Drawable buttonBackground (int color, boolean filled) {
    int normal = filled ? color : ColorUtils.alphaColor(.10f, color);
    int pressed = filled ? ColorUtils.fromToArgb(color, Color.WHITE, .16f) : ColorUtils.alphaColor(.18f, color);
    return Theme.createSimpleSelectorRoundRectDrawable(Screen.dp(BUTTON_RADIUS_DP), normal, pressed, Color.WHITE);
  }

  public static void styleButton (TextView button, int color, boolean filled) {
    button.setAllCaps(false);
    button.setTypeface(Fonts.getRobotoMedium());
    button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
    button.setGravity(Gravity.CENTER);
    button.setMinHeight(Screen.dp(44));
    button.setPadding(Screen.dp(12), Screen.dp(8), Screen.dp(12), Screen.dp(8));
    button.setTextColor(buttonTextColor(color));
    button.setBackground(buttonBackground(color, filled));
  }

  public static GradientDrawable rounded (int color, float radiusDp) {
    GradientDrawable background = new GradientDrawable();
    background.setColor(color);
    background.setCornerRadius(Screen.dp(radiusDp));
    return background;
  }

  public static void clipRoundRect (View view, float radiusDp) {
    if (Build.VERSION.SDK_INT >= 21) {
      view.setOutlineProvider(new ViewOutlineProvider() {
        @Override public void getOutline (View target, Outline outline) {
          outline.setRoundRect(0, 0, target.getWidth(), target.getHeight(), Screen.dp(radiusDp));
        }
      });
      view.setClipToOutline(true);
    }
  }

  public static void styleWindow (@Nullable Window window, float dimAmount) {
    if (window == null) return;
    window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    window.setDimAmount(dimAmount);
  }

  @Nullable
  public static ChatGlassDrawable attachGlass (View host, @Nullable Window backdropWindow,
                                               @Nullable ChatGlassDrawable existing, float dimAmount,
                                               @Nullable ChatGlassDrawable.AdaptiveForegroundListener listener) {
    ChatGlassDrawable glass = existing;
    if (glass == null && backdropWindow != null && backdropWindow.getDecorView() != null) {
      glass = new ChatGlassDrawable(backdropWindow.getDecorView(), host, ColorId.filling, null);
    }
    if (glass != null) {
      glass.setBackdropDimAmount(dimAmount);
      if (backdropWindow != null) glass.setWindowBackdrop(backdropWindow);
      if (listener != null) glass.setAdaptiveForegroundListener(listener);
      host.setBackground(glass);
    } else {
      host.setBackground(rounded(Theme.getColor(ColorId.filling), RADIUS_DP));
    }
    clipRoundRect(host, RADIUS_DP);
    return glass;
  }

  public static void applyLabels (ChatGlassDrawable drawable, WeakHashMap<TextView, Integer> labels) {
    labels.forEach((label, color) -> {
      if (label.isEnabled()) {
        GlassAdaptiveForeground.applyLabel(drawable, label, color, GlassAdaptiveForeground.BRIGHT_INK);
      }
    });
  }

  /** Apply the shared frosted-glass dialog surface and pill buttons to a framework AlertDialog. */
  public static void styleAlertDialog (Context context, AlertDialog dialog, @Nullable ThemeDelegate forcedTheme) {
    Window window = dialog.getWindow();
    if (window == null) return;
    ThemeDelegate current = ThemeManager.instance().currentTheme(false);
    boolean isForced = forcedTheme != null && forcedTheme != current;
    ThemeDelegate theme = forcedTheme != null ? forcedTheme : current;

    int titleColor = theme.getColor(ColorId.text);
    int messageColor = theme.getColor(ColorId.glassText);
    int positiveColor = actionColor(theme);
    int secondaryColor = theme.getColor(ColorId.glassIcon);
    WeakHashMap<TextView, Integer> glassLabels = new WeakHashMap<>();

    View titleView = dialog.findViewById(android.R.id.title);
    styleTitle(titleView, titleColor, glassLabels);
    View alertTitle = Views.tryFindAndroidView(context, dialog, "alertTitle");
    styleTitle(alertTitle, titleColor, glassLabels);

    View messageView = dialog.findViewById(android.R.id.message);
    if (messageView instanceof TextView) {
      TextView message = (TextView) messageView;
      message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
      message.setTextColor(messageColor);
      message.setLineSpacing(Screen.dp(2), 1f);
      glassLabels.put(message, messageColor);
    }

    boolean calendar = dialog instanceof DatePickerDialog;
    int[] fallbackIds = {android.R.id.button1, android.R.id.button2, android.R.id.button3};
    ViewGroup buttonBar = null;
    for (int i = 0; i < ALERT_BUTTONS.length; i++) {
      int which = ALERT_BUTTONS[i];
      View buttonView = dialog.getButton(which);
      if (buttonView == null) buttonView = dialog.findViewById(fallbackIds[i]);
      if (!(buttonView instanceof TextView)) continue;
      TextView button = (TextView) buttonView;
      int color = which == DialogInterface.BUTTON_POSITIVE ? positiveColor : secondaryColor;
      if (calendar) color = theme.getColor(ColorId.glassText);
      styleButton(button, color, false);
      button.setMinWidth(Screen.dp(calendar ? 48 : 64));
      if (calendar) {
        boolean primary = which == DialogInterface.BUTTON_POSITIVE;
        int fill = primary ? primaryFill(theme) : ColorUtils.alphaColor(.10f, color);
        if (primary) {
          color = contrastInk(fill);
          button.setTextColor(buttonTextColor(color));
        }
        button.setBackgroundTintList(null);
        button.setBackground(Theme.createSimpleSelectorRoundRectDrawable(Screen.dp(BUTTON_RADIUS_DP),
          fill, primary ? ColorUtils.fromToArgb(fill, color, .14f) : ColorUtils.alphaColor(.19f, color), Color.WHITE));
        button.setPadding(Screen.dp(10), Screen.dp(6), Screen.dp(10), Screen.dp(6));
        button.setMinHeight(Screen.dp(48));
      }
      if (!calendar || which != DialogInterface.BUTTON_POSITIVE) glassLabels.put(button, color);
      if (buttonBar == null && button.getParent() instanceof ViewGroup) {
        buttonBar = (ViewGroup) button.getParent();
      }
    }
    if (buttonBar != null) {
      boolean hasVisibleBefore = false;
      for (int i = 0; i < buttonBar.getChildCount(); i++) {
        View child = buttonBar.getChildAt(i);
        if (child.getVisibility() != View.VISIBLE || !(child instanceof TextView)) continue;
        if (hasVisibleBefore && child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
          ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
          params.setMarginStart(Screen.dp(calendar ? 6 : 8));
          child.setLayoutParams(params);
        }
        hasVisibleBefore = true;
      }
    }

    Resources res = context.getResources();
    View buttonPanel = dialog.findViewById(res.getIdentifier("buttonPanel", "id", "android"));
    if (buttonPanel != null) {
      if (calendar) {
        buttonPanel.setPadding(Screen.dp(12), Screen.dp(8), Screen.dp(12), Screen.dp(12));
      } else {
        buttonPanel.setPadding(Screen.dp(16), Screen.dp(8), Screen.dp(16), Screen.dp(16));
      }
    }

    ListView listView = dialog.getListView();
    if (listView != null) {
      listView.setSelector(GlassMenuStyle.rowBackground(false, theme));
    }

    View parentPanel = dialog.findViewById(res.getIdentifier("parentPanel", "id", "android"));
    if (parentPanel != null) {
      styleWindow(window, DIM_REGULAR);
      // Landscape date pickers lay out the selected date beside the month.
      // The standard alert width squeezes the grid and stacks all three actions.
      boolean landscape = res.getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
      int width = calendar ? dialogWidth(context, landscape ? 560f : 344f, GlassStyle.SIDE_DP * 2f)
        : dialogWidth(context, 400f, 48f);
      window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
      BaseActivity activity = UI.getContext(context);
      Window backdropWindow = !isForced && activity != null ? activity.getWindow() : null;
      if (backdropWindow != null) {
        ChatGlassDrawable glass = attachGlass(parentPanel, backdropWindow, null, DIM_REGULAR,
          drawable -> applyLabels(drawable, glassLabels));
        if (glass != null) {
          parentPanel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow (View v) { }
            @Override public void onViewDetachedFromWindow (View v) {
              if (!dialog.isShowing()) glass.release();
            }
          });
        }
      } else {
        GradientDrawable card = rounded(theme.getColor(ColorId.filling), RADIUS_DP);
        card.setStroke(Screen.dp(1f), theme.isDark() ? 0x38ffffff :
          ColorUtils.alphaColor(.18f, theme.getColor(ColorId.glassText)));
        parentPanel.setBackground(card);
        clipRoundRect(parentPanel, RADIUS_DP);
      }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      Drawable drawable = window.getDecorView().getBackground();
      if (drawable != null) {
        drawable.setColorFilter(new android.graphics.PorterDuffColorFilter(
          theme.getColor(ColorId.overlayFilling), android.graphics.PorterDuff.Mode.SRC_IN));
      }
    }
  }

  private static void styleTitle (@Nullable View view, int color, WeakHashMap<TextView, Integer> labels) {
    if (view == null) return;
    if (view instanceof TextView) {
      TextView title = (TextView) view;
      title.setTypeface(Fonts.getRobotoMedium());
      title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
      title.setTextColor(color);
      labels.put(title, color);
    } else {
      Views.makeFakeBold(view);
    }
  }
}
