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
 * File created on 21/12/2019
 */
package org.thunderdog.challegram.component.chat;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;

import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.PorterDuffPaint;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.util.SimpleDrawable;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSets;
import org.thunderdog.challegram.widget.BaseView;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.ViewUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.MathUtils;

public class ChatBottomBarView extends BaseView {
  private android.animation.StateListAnimator classicAnimator;
  private float classicElevation;
  private Drawable drawable;
  private org.thunderdog.challegram.widget.ChatGlassDrawable glass;
  private org.thunderdog.challegram.ui.MessagesController glassController;
  private int adaptiveTextColor, adaptiveIconColor;
  private final org.thunderdog.challegram.widget.GlassAdaptiveForeground adaptiveForeground = new org.thunderdog.challegram.widget.GlassAdaptiveForeground();

  public void setAdaptiveColors (int textColor, int iconColor) {
    if (this.adaptiveTextColor != textColor || this.adaptiveIconColor != iconColor) {
      this.adaptiveTextColor = textColor;
      this.adaptiveIconColor = iconColor;
      invalidate();
    }
  }

  public void setGlassSurface (org.thunderdog.challegram.ui.MessagesController controller) {
    if (glassController == controller) return;
    if (glass != null) glass.release();
    if (controller != null && glassController == null) {
      classicAnimator = getStateListAnimator(); classicElevation = getElevation();
      setStateListAnimator(null); setElevation(0f); setTranslationZ(0f);
    } else if (controller == null) {
      setElevation(classicElevation); setStateListAnimator(classicAnimator);
    }
    glassController = controller;
    glass = controller != null ? controller.createGlassSurface(this, ColorId.filling) : null;
    adaptiveTextColor = 0;
    adaptiveIconColor = 0;
    if (glass != null) glass.setAdaptiveForegroundListener(d -> adaptiveForeground.apply(d, this));
    update();
  }

  public ChatBottomBarView (Context context, Tdlib tdlib) {
    super(context, tdlib);
    Views.setClickable(this);
    Drawable drawable = new SimpleDrawable() {
      @Override
      public void draw (@NonNull Canvas c) {
        RectF rectF = buildRectF();
        if (glass != null) {
          glass.setBounds(Math.round(rectF.left), Math.round(rectF.top), Math.round(rectF.right), Math.round(rectF.bottom));
          glass.draw(c);
          return;
        }
        int radius = calculateRadius();
        int color = ColorUtils.fromToArgb(Theme.fillingColor(), Theme.getColor(ColorId.circleButtonChat), collapseFactor);
        if (radius == 0) {
          c.drawRect(rectF.left, rectF.top, rectF.right, rectF.bottom, Paints.fillingPaint(color));
        } else {
          c.drawRoundRect(rectF, radius, radius, Paints.fillingPaint(color));
        }
      }
    };
    Drawable legacyPressedDrawable = new SimpleDrawable() {
      @Override
      public void draw (@NonNull Canvas c) {
        RectF rectF = buildRectF();
        int radius = calculateRadius();
        int color = glass != null ? ColorUtils.alphaColor(.12f, Theme.textAccentColor()) : Theme.getColor(ColorId.fillingPressed);
        if (radius == 0) {
          c.drawRect(rectF.left, rectF.top, rectF.right, rectF.bottom, Paints.fillingPaint(color));
        } else {
          c.drawRoundRect(rectF, radius, radius, Paints.fillingPaint(color));
        }
      }
    };
    ViewUtils.setBackground(this, this.drawable = Theme.customSelector(drawable, legacyPressedDrawable));
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      setOutlineProvider(new android.view.ViewOutlineProvider() {
        @TargetApi(Build.VERSION_CODES.LOLLIPOP)
        @Override
        public void getOutline (View view, android.graphics.Outline outline) {
          RectF rectF = buildRectF();
          int radius = calculateRadius();
          if (radius == 0) {
            outline.setRect((int) rectF.left, (int) rectF.top, (int) rectF.right, (int) rectF.bottom);
          } else {
            outline.setRoundRect((int) rectF.left, (int) rectF.top, (int) rectF.right, (int) rectF.bottom, radius);
          }
        }
      });
      Views.setSimpleStateListAnimator(this);
    }
  }

  private int calculateRadius () {
    return glass != null ? Screen.dp(24f) : (int) (Screen.dp(48f) / 2f * collapseFactor);
  }

  private final RectF fromRect = new RectF(), toRect = new RectF();

  private RectF buildRectF () {
    int fromWidth = getMeasuredWidth();
    int fromHeight = getMeasuredHeight();
    int toSize = Screen.dp(48f);

    RectF rectF = Paints.getRectF();

    float centerX = fromWidth / 2f;
    float centerY = getPaddingTop() + (getMeasuredHeight() - getPaddingTop() - getPaddingBottom()) / 2f;

    if (glass != null) fromRect.set(Screen.dp(8f), Screen.dp(6f), fromWidth - Screen.dp(8f), fromHeight - getPaddingBottom() - Screen.dp(6f));
    else fromRect.set(0, 0, fromWidth, fromHeight);
    toRect.set(
      centerX - toSize / 2f,
      centerY - toSize / 2f,
      centerX + toSize / 2f,
      centerY + toSize / 2f
    );

    rectF.set(
      MathUtils.fromTo(fromRect.left, toRect.left, collapseFactor),
      MathUtils.fromTo(fromRect.top, toRect.top, collapseFactor),
      MathUtils.fromTo(fromRect.right, toRect.right, collapseFactor),
      MathUtils.fromTo(fromRect.bottom, toRect.bottom, collapseFactor)
    );
    return rectF;
  }

  @Override
  public boolean onTouchEvent (MotionEvent e) {
    if (e.getAction() == MotionEvent.ACTION_DOWN) {
      RectF rectF = buildRectF();
      float x = e.getX();
      float y = e.getY();
      if (x < rectF.left || x > rectF.right || y < rectF.top || y > rectF.bottom) {
        return false;
      }
    }
    return super.onTouchEvent(e);
  }

  private static class State {
    private String text;
    private int iconRes;

    private float factor;
    private State prevState;

    private Drawable drawable;
    private Text drawingText;

    public State (String text, @DrawableRes int iconRes) {
      this.text = text;
      this.iconRes = iconRes;
      this.drawable = Drawables.get(iconRes);
    }

    public void layout (int width) {
      width -= Screen.dp(8f) * 2;
      this.drawingText = width > 0 ? new Text.Builder(this.text.toUpperCase(), width - Screen.dp(8f), Paints.robotoStyleProvider(16), TextColorSets.Regular.NEUTRAL).allBold().singleLine().build() : null;
    }

    private static final float SCALE = .8f;

    public void draw (Canvas c, View view, float collapseFactor, float factor, float rectX, float rectY) {
      float fromCx = view.getPaddingLeft() + (view.getMeasuredWidth() - view.getPaddingRight() - view.getPaddingLeft()) / 2f;
      float fromCy = view.getPaddingTop() + (view.getMeasuredHeight() - view.getPaddingBottom() - view.getPaddingTop()) / 2f;

      float cx = fromCx + (rectX - fromCx) * collapseFactor;
      float cy = fromCy + (rectY - fromCy) * collapseFactor;

      if (prevState != null) {
        c.save();
        float displayFactor = 1f - this.factor;
        float scale = SCALE + (1f - SCALE) * displayFactor;
        c.scale(scale, scale, cx, cy);
        prevState.draw(c, view, collapseFactor, displayFactor, cx, cy);
        c.restore();
      }
      factor *= this.factor;
      final int saveCount;
      final boolean needScale = factor != 1f;
      if (needScale) {
        saveCount = Views.save(c);
        float scale = SCALE + (1f - SCALE) * factor;
        c.scale(scale, scale, cx, cy);
      } else {
        saveCount = -1;
      }
      final ChatBottomBarView barView = (ChatBottomBarView) view;
      final int adaptiveText = barView.adaptiveTextColor;
      final int adaptiveIcon = barView.adaptiveIconColor;
      if (drawingText != null && collapseFactor < 1f) {
        drawingText.draw(c, (int) (cx - drawingText.getWidth() / 2f), (int) (cy - drawingText.getHeight() / 2f), adaptiveText != 0 ? () -> adaptiveText : null, factor * (1f - collapseFactor));
      }
      if (collapseFactor > 0f && drawable != null) {
        Paint paint = adaptiveIcon != 0
          ? Paints.getPorterDuffPaint(ColorUtils.alphaColor(factor * collapseFactor, adaptiveIcon))
          : PorterDuffPaint.get(barView.glass != null ? ColorId.glassIcon : ColorId.circleButtonChatIcon, factor * collapseFactor);
        Drawables.drawCentered(c, drawable, cx, cy, paint);
      }
      if (needScale) {
        Views.restore(c, saveCount);
      }
    }
  }

  private State state;
  private final BoolAnimator replaceAnimator = new BoolAnimator(0, (id, factor, fraction, callee) -> {
    if (this.state != null) {
      this.state.factor = factor;
      if (factor == 1f) {
        this.state.prevState = null;
      }
      invalidate();
    }
  }, AnimatorUtils.DECELERATE_INTERPOLATOR, 180l);

  public void setAction (int id, String text, @DrawableRes int iconRes, boolean animated) {
    if (this.state != null && this.state.text.equals(text) && this.state.iconRes == iconRes) {
      return;
    }
    setId(id);

    State newState = new State(text, iconRes);
    newState.layout(getMeasuredWidth());

    if (!animated || this.state == null) {
      replaceAnimator.setValue(false, false);
      this.state = newState;
      this.state.factor = 1f;
      invalidate();
      return;
    }

    State prevState = this.state;
    this.state = null;
    replaceAnimator.setValue(false, false);
    newState.prevState = prevState;
    this.state = newState;
    replaceAnimator.setValue(true, true);
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    if (state != null) {
      state.layout(getMeasuredWidth());
    }
  }

  private float collapseFactor;

  public void setCollapseFactor (float collapseFactor) {
    if (this.collapseFactor != collapseFactor) {
      this.collapseFactor = collapseFactor;
      update();
    }
  }

  @Override
  public void setPadding (int left, int top, int right, int bottom) {
    boolean bottomUpdated = bottom != getPaddingBottom();
    super.setPadding(left, top, right, bottom);
    if (bottomUpdated) {
      update();
    }
  }

  public void update () {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      invalidateOutline();
    }
    drawable.invalidateSelf();
    invalidate();
  }

  @Override
  protected void onDraw (Canvas c) {
    if (state != null) {
      RectF rectF = buildRectF();
      c.save();
      c.clipRect(rectF.left, rectF.top, rectF.right, rectF.bottom);
      state.draw(c, this, collapseFactor, 1f, rectF.centerX(), rectF.centerY());
      c.restore();
    }
  }
}
