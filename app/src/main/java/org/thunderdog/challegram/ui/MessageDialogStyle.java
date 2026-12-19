package org.thunderdog.challegram.ui;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.widget.ChatGlassDrawable;
import org.thunderdog.challegram.widget.GlassDialogStyle;

import me.vkryl.core.lambda.Destroyable;

final class MessageDialogStyle {
  private final ViewController<?> owner;
  private final Dialog dialog;
  private final java.util.WeakHashMap<TextView, Integer> glassLabels = new java.util.WeakHashMap<>();
  private final ChatGlassDrawable glass;
  final LinearLayout content;
  private final boolean compact;
  private final float dimAmount;
  private Runnable onDismiss;

  MessageDialogStyle (ViewController<?> owner, String title, boolean compact) {
    this.owner = owner;
    this.compact = compact;
    this.dimAmount = compact ? GlassDialogStyle.DIM_COMPACT : GlassDialogStyle.DIM_REGULAR;
    dialog = new Dialog(owner.context(), Theme.dialogTheme());
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    content = new LinearLayout(owner.context());
    content.setOrientation(LinearLayout.VERTICAL);
    int padding = Screen.dp(compact ? 16 : 20);
    content.setPadding(padding, padding, padding, padding);
    ChatGlassDrawable existing = owner instanceof MessagesController ?
      ((MessagesController) owner).createGlassSurface(content, ColorId.filling) : null;
    glass = GlassDialogStyle.attachGlass(content, owner.context().getWindow(), existing, dimAmount,
      drawable -> GlassDialogStyle.applyLabels(drawable, glassLabels));
    content.addView(label(title, compact ? 16 : 20, Theme.textAccentColor(), true));
    dialog.setContentView(content);
  }

  static void confirm (MessagesController owner, int title, CharSequence message,
                       String action, boolean destructive, Runnable onConfirm) {
    MessageDialogStyle panel = new MessageDialogStyle(owner, Lang.getString(title), true);
    panel.addScrollable(panel.label(message, 15, Theme.getColor(ColorId.glassText), false), 10, 180);
    LinearLayout buttons = new LinearLayout(owner.context());
    buttons.setBaselineAligned(false);
    TextView cancel = panel.button(Lang.getString(R.string.Cancel), Theme.getColor(ColorId.glassIcon), false, panel::dismiss);
    TextView confirm = panel.button(action, Theme.getColor(destructive ? ColorId.textNegative : ColorId.glassActive), false, () -> {
      panel.dismiss();
      if (!owner.isDestroyed()) onConfirm.run();
    });
    if (destructive) panel.glassLabels.remove(confirm);
    buttons.addView(cancel, new LinearLayout.LayoutParams(0, -1, 1f));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1f);
    params.setMarginStart(Screen.dp(8));
    buttons.addView(confirm, params);
    panel.add(buttons, 16);
    panel.show();
  }

  TextView label (CharSequence text, int size, int color, boolean bold) {
    TextView view = new TextView(owner.context());
    view.setGravity(Gravity.START);
    view.setIncludeFontPadding(false);
    view.setTextSize(size);
    view.setTextColor(color);
    view.setTypeface(bold ? Fonts.getRobotoMedium() : Fonts.getRobotoRegular());
    view.setText(text);
    if (glass != null) glassLabels.put(view, color);
    return view;
  }

  void add (View view, int marginTop) {
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
    params.topMargin = Screen.dp(marginTop);
    content.addView(view, params);
  }

  void addScrollable (View view, int marginTop, int maxHeight) {
    ScrollView scroll = new ScrollView(owner.context()) {
      @Override protected void onMeasure (int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(
          MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? Screen.dp(maxHeight) :
            Math.min(MeasureSpec.getSize(heightSpec), Screen.dp(maxHeight)), MeasureSpec.AT_MOST));
      }
    };
    scroll.setVerticalScrollBarEnabled(false);
    scroll.addView(view, new ScrollView.LayoutParams(-1, -2));
    add(scroll, marginTop);
  }

  TextView button (CharSequence text, int color, boolean filled, Runnable action) {
    TextView view = label(text, 14, filled ? Color.WHITE : color, true);
    if (filled) glassLabels.remove(view);
    GlassDialogStyle.styleButton(view, filled ? Color.WHITE : color, filled);
    if (filled) {
      view.setBackground(GlassDialogStyle.buttonBackground(color, true));
    }
    view.setPadding(Screen.dp(10), Screen.dp(8), Screen.dp(10), Screen.dp(8));
    view.setOnClickListener(v -> action.run());
    return view;
  }

  static GradientDrawable rounded (int color, int radius) {
    return GlassDialogStyle.rounded(color, radius);
  }

  void setOnDismiss (Runnable onDismiss) { this.onDismiss = onDismiss; }
  void dismiss () { dialog.dismiss(); }

  void show () {
    if (owner.isDestroyed()) return;
    Destroyable destroy = dialog::dismiss;
    owner.addDestroyListener(destroy);
    dialog.setOnDismissListener(ignored -> {
      if (glass != null) glass.release();
      owner.removeDestroyListener(destroy);
      if (onDismiss != null) onDismiss.run();
    });
    Window window = dialog.getWindow();
    GlassDialogStyle.styleWindow(window, dimAmount);
    dialog.show();
    if (window != null) {
      window.setLayout(GlassDialogStyle.dialogWidth(owner.context(), compact ? 320f : 400f, 48f), ViewGroup.LayoutParams.WRAP_CONTENT);
    }
  }
}
