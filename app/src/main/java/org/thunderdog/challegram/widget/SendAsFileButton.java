package org.thunderdog.challegram.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.ui.MessagesController;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.TooltipOverlayView;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;

/** Composer left-gutter toggle to send a multi-line draft as message.txt. */
public class SendAsFileButton extends View implements FactorAnimator.Target, TooltipOverlayView.LocationProvider {
  private static final int ANIMATOR_ACTIVE = 0;

  private final Drawable icon;
  private final Paint strokePaint;
  private final BoolAnimator isActiveAnimator = new BoolAnimator(ANIMATOR_ACTIVE, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 160L);

  private boolean glassMode;
  private int glassRippleColor;
  private int adaptiveColor;

  public void setAdaptiveColor (int color) {
    if (adaptiveColor != color) {
      adaptiveColor = color;
      invalidate();
    }
  }

  public SendAsFileButton (@NonNull Context context) {
    super(context);
    this.icon = Drawables.get(getResources(), R.drawable.frogram_file_plus_26);
    this.strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    this.strokePaint.setStyle(Paint.Style.STROKE);
    this.strokePaint.setStrokeWidth(Screen.dp(1.25f));
    setClickable(true);
    updateContentDescription(false);
    applyRipple();
  }

  public void setGlassMode (boolean enabled) {
    if (this.glassMode != enabled) {
      this.glassMode = enabled;
      applyRipple();
      invalidate();
    }
  }

  public void onThemeColorsChanged () {
    applyRipple();
    invalidate();
  }

  public boolean isToggleActive () {
    return isActiveAnimator.getValue();
  }

  public void setToggleActive (boolean active, boolean animated) {
    if (isActiveAnimator.getValue() != active || !animated) {
      isActiveAnimator.setValue(active, animated);
      updateContentDescription(active);
      invalidate();
    }
  }

  private void updateContentDescription (boolean active) {
    setContentDescription(Lang.getString(active ? R.string.FrogramSendAsFileEnabled : R.string.SendAsFile));
  }

  private void applyRipple () {
    if (glassMode) {
      int ripple = ColorUtils.alphaColor(Theme.isDark() ? .18f : .08f, Theme.getColor(ColorId.glassActive));
      if (glassRippleColor != ripple || !(getBackground() instanceof GlassRippleDrawable)) {
        glassRippleColor = ripple;
        setBackground(new GlassRippleDrawable(ripple, true));
      }
    } else if (getBackground() == null || getBackground() instanceof GlassRippleDrawable) {
      glassRippleColor = 0;
      setBackground(Theme.transparentSelector());
    }
  }

  @Override
  public void getTargetBounds (View targetView, Rect outRect) {
    int cx = outRect.centerX();
    int cy = outRect.centerY();
    int half = Screen.dp(GlassStyle.CONTROL_SIZE_DP) / 2;
    outRect.set(cx - half, cy - half, cx + half, cy + half);
  }

  @Override
  public boolean onTouchEvent (MotionEvent event) {
    return Views.onTouchEvent(this, event) && super.onTouchEvent(event);
  }

  @Override
  protected void onDraw (Canvas canvas) {
    final float cx = getMeasuredWidth() / 2f;
    final float cy = getMeasuredHeight() / 2f;
    final float active = isActiveAnimator.getFloatValue();
    final int inactiveColor = adaptiveColor != 0 && glassMode ? adaptiveColor : Theme.getColor(glassMode ? MessagesController.getGlassIconColorId() : ColorId.icon);
    final int activeColor = Theme.getColor(glassMode ? ColorId.glassActive : ColorId.iconActive);

    if (active > 0f) {
      float radius = Screen.dp(GlassStyle.CONTROL_SIZE_DP) / 2f;
      int fillAlphaColor = ColorUtils.alphaColor((Theme.isDark() ? .22f : .14f) * active, activeColor);
      canvas.drawCircle(cx, cy, radius, Paints.fillingPaint(fillAlphaColor));
      strokePaint.setColor(ColorUtils.alphaColor((Theme.isDark() ? .46f : .38f) * active, activeColor));
      canvas.drawCircle(cx, cy, radius - strokePaint.getStrokeWidth() / 2f, strokePaint);
    }

    int iconColor = active == 0f ? inactiveColor : (active == 1f ? activeColor : ColorUtils.fromToArgb(inactiveColor, activeColor, active));
    Drawables.drawCentered(canvas, icon, cx, cy, Paints.getPorterDuffPaint(iconColor));
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    if (id == ANIMATOR_ACTIVE) {
      invalidate();
    }
  }

  @Override
  public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) { }
}
