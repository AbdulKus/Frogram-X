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
 * File created on 19/10/2016
 */
package org.thunderdog.challegram.component.attach;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import org.thunderdog.challegram.U;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.widget.ChatGlassDrawable;
import org.thunderdog.challegram.widget.GlassAdaptiveForeground;
import org.thunderdog.challegram.widget.GlassStyle;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.ViewUtils;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.MathUtils;

public class MediaBottomBar extends FrameLayoutFix implements GestureDetector.OnGestureListener {
  static class BarItem {
    private final int iconResource;
    private final String name;
    private final int backgroundColorId;
    private final int paddingTop;

    // internal
    private float measuredWidth;
    private Drawable icon;
    private float factor;

    public BarItem (@DrawableRes int icon, int name, int backgroundColorId) {
      this.iconResource = icon;
      this.name = Lang.getString(name);
      this.backgroundColorId = backgroundColorId;
      this.paddingTop = 0;
    }

    public BarItem (@DrawableRes int icon, int name, int backgroundColorId, int paddingTop) {
      this.iconResource = icon;
      this.name = Lang.getString(name);
      this.backgroundColorId = backgroundColorId;
      this.paddingTop = paddingTop;
    }
  }

  interface Callback {
    boolean onBottomPrepareSectionChange (int fromIndex, int toIndex, boolean ignorePermissionsRequest);
    void onBottomFactorChanged (float factor);
    void onBottomSectionChanged (int index);

    void onBottomTopRequested (int currentIndex);
  }

  public static final float FLOATING_BAR_HEIGHT_DP = 52f;
  public static final float FLOATING_CARD_GAP_DP = 8f;
  private static final float FLOATING_RADIUS_DP = 24.5f;
  private static final float FLOATING_TEXT_SIZE = 11.5f;
  private static final float LEGACY_TEXT_SIZE = 14f;
  private static final float FLOATING_ICON_SCALE = 20f / 24f;
  private static final float TEXT_THRESHOLD = .48f;
  private static final float TEXT_SCALE = .14f;
  private static final FastOutSlowInInterpolator TAB_INTERPOLATOR = new FastOutSlowInInterpolator();

  // Data
  private BarItem[] items;
  private int index;
  private Callback callback;
  private final boolean floatingStyle;

  // Metrics
  private final int barHeight;
  private final int textY;
  private final int iconActivePadding;

  private int lastBarWidth, lastScreenHeight;
  private float maxTextWidth;
  private int itemNormalWidth;
  private int itemActiveDiff;
  private int itemStartX;
  private float circleRadius;

  // Floating glass & composer morph state
  private float morphFactor = 1f;
  private int morphFromHeight;
  private int floatingBottomMargin;
  private int morphStartBottomMargin;
  private @Nullable ChatGlassDrawable capsuleGlass;
  private int pressedIndex = -1;

  private final GestureDetector flingDetector;

  public MediaBottomBar (Context context, boolean floatingStyle) {
    super(context);
    this.floatingStyle = floatingStyle;

    flingDetector = new GestureDetector(context, this);

    barHeight = floatingStyle ? Screen.dp(FLOATING_BAR_HEIGHT_DP) : getBarHeight();
    morphFromHeight = Screen.dp(49f);
    iconActivePadding = Screen.dp(floatingStyle ? 7.5f : 10f);
    textY = floatingStyle ? barHeight - Screen.dp(9.5f) : barHeight - Screen.dp(9f);

    setWillNotDraw(false);
    ViewUtils.setBackground(this, new MediaBottomBarBackground());
    setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeight, Gravity.BOTTOM));
  }

  public boolean isFloatingStyle () {
    return floatingStyle;
  }

  public void setGlassDrawable (@Nullable ChatGlassDrawable glass) {
    if (!floatingStyle) return;
    if (capsuleGlass != null && capsuleGlass != glass) {
      capsuleGlass.release();
      capsuleGlass = null;
    }
    capsuleGlass = glass;
    if (capsuleGlass != null) {
      capsuleGlass.setRadius(Screen.dp(FLOATING_RADIUS_DP));
      capsuleGlass.setCallback(this);
      capsuleGlass.refresh();
    }
    invalidate();
  }

  public void releaseGlass () {
    if (capsuleGlass != null) {
      capsuleGlass.release();
      capsuleGlass = null;
    }
  }

  @Override
  protected void onDetachedFromWindow () {
    super.onDetachedFromWindow();
    if (capsuleGlass != null) {
      capsuleGlass.release();
      capsuleGlass = null;
    }
  }

  public void setBottomInset (int inset) {
    if (floatingStyle) {
      if (floatingBottomMargin == 0) {
        Views.setPaddingBottom(this, inset + Screen.dp(6f));
        Views.setLayoutHeight(this, barHeight + inset + Screen.dp(6f));
      } else {
        Views.setPaddingBottom(this, floatingBottomMargin);
        Views.setLayoutHeight(this, barHeight + floatingBottomMargin);
      }
      return;
    }
    Views.setPaddingBottom(this, inset);
    Views.setLayoutHeight(this, barHeight + inset);
  }

  public void setComposerMorphGeometry (int fromHeightPx, int bottomMarginPx) {
    setComposerMorphGeometry(fromHeightPx, bottomMarginPx, bottomMarginPx);
  }

  public void setComposerMorphGeometry (int fromHeightPx, int targetBottomMarginPx, int startBottomMarginPx) {
    if (!floatingStyle) return;
    this.morphFromHeight = Math.max(Screen.dp(49f), fromHeightPx);
    this.floatingBottomMargin = Math.max(0, targetBottomMarginPx);
    this.morphStartBottomMargin = Math.max(this.floatingBottomMargin, startBottomMarginPx);
    int maxH = Math.max(barHeight, morphFromHeight);
    Views.setPaddingBottom(this, floatingBottomMargin);
    Views.setLayoutHeight(this, maxH + floatingBottomMargin);
    invalidate();
  }

  public float getMorphTranslationY (float factor) {
    if (!floatingStyle || morphStartBottomMargin <= floatingBottomMargin) return 0f;
    return -(morphStartBottomMargin - floatingBottomMargin) * (1f - MathUtils.clamp(factor));
  }

  public void clearMorphStartOffset () {
    this.morphStartBottomMargin = this.floatingBottomMargin;
  }

  public static float getMorphSurfaceAlpha (float factor) {
    return MathUtils.clamp(factor / .48f);
  }

  public void setMorphFactor (float factor) {
    factor = MathUtils.clamp(factor);
    if (this.morphFactor != factor) {
      this.morphFactor = factor;
      invalidate();
    }
  }

  public int getFloatingBottomMargin () {
    return floatingStyle ? (floatingBottomMargin > 0 ? floatingBottomMargin : getPaddingBottom()) : getPaddingBottom();
  }

  public int getFloatingCapsuleHeight () {
    return barHeight;
  }

  public int getFloatingTopClearance () {
    return getFloatingBottomMargin() + barHeight + Screen.dp(FLOATING_CARD_GAP_DP);
  }

  // Getters

  public static int getBarHeight () {
    return Screen.dp(56f);
  }

  public int getCurrentBarWidth () {
    int barWidth = Screen.currentWidth();
    int maxItemWidth = Screen.dp(168f);
    int itemWidth = barWidth / items.length;
    return itemWidth > maxItemWidth ? maxItemWidth * items.length : barWidth;
  }

  public int getCurrentIndex () {
    return index;
  }

  // Setters

  public void setItems (BarItem[] items, int currentIndex) {
    float maxTextWidth = 0;
    int idx = 0;
    Paint measurePaint = floatingStyle ? Paints.getMediumTextPaint(FLOATING_TEXT_SIZE, false) : Paints.getRegularTextPaint(LEGACY_TEXT_SIZE);
    for (BarItem item : items) {
      if (item.name == null || item.name.isEmpty()) {
        throw new IllegalArgumentException("item.itemIconResource == 0 || item.itemName == null || item.itemName.isEmpty()");
      }
      item.measuredWidth = U.measureText(item.name, measurePaint);
      if (item.measuredWidth > maxTextWidth) {
        maxTextWidth = item.measuredWidth;
      }
      item.icon = item.iconResource == 0 ? null : Drawables.get(getResources(), item.iconResource);
      item.factor = idx == currentIndex ? 1f : 0f;
      idx++;
    }
    this.index = currentIndex;
    this.maxTextWidth = maxTextWidth;
    this.items = items;
    this.lastBarWidth = 0;
  }

  public void setCallback (Callback callback) {
    this.callback = callback;
  }

  // Metrics

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    updateBarMetrics();
  }

  private void updateBarMetrics () {
    int barWidth = getMeasuredWidth();
    if (barWidth <= 0 || items == null || items.length == 0) {
      return;
    }
    if (lastBarWidth == barWidth && lastScreenHeight == Screen.currentHeight()) {
      return;
    }

    lastBarWidth = barWidth;
    lastScreenHeight = Screen.currentHeight();

    int innerSide = floatingStyle ? Screen.dp(GlassStyle.SIDE_DP + 4f) : 0;
    int availableWidth = Math.max(1, barWidth - innerSide * 2);

    int maxItemWidth = Screen.dp(168f);
    int itemWidth = availableWidth / items.length;

    int totalWidth;
    if (itemWidth > maxItemWidth) {
      this.itemStartX = (barWidth - maxItemWidth * items.length) / 2;
      totalWidth = maxItemWidth * items.length;
      itemWidth = maxItemWidth;
    } else {
      this.itemStartX = innerSide;
      totalWidth = availableWidth;
    }

    int extra = Screen.dp(floatingStyle ? 28f : 40f);
    int itemActiveWidth = Math.max(itemWidth, Math.min(totalWidth - (items.length - 1) * Screen.dp(42f), (int) (maxTextWidth + extra)));
    int itemNormalWidth = items.length > 1 ? (totalWidth - itemActiveWidth) / (items.length - 1) : totalWidth;

    this.itemNormalWidth = itemNormalWidth;
    this.itemActiveDiff = itemActiveWidth - itemNormalWidth;
    this.circleRadius = (float) Math.sqrt((barWidth * barWidth) + (barHeight * barHeight)) * .5f;
  }

  // Event handler

  private float touchStartX, touchStartY;
  private int touchIndex = -1, touchCenterX = -1;

  private int findCenterX (int lookupIndex) {
    if (items == null || items.length == 0) {
      return -1;
    }
    int cx = itemStartX;
    int i = 0;
    for (BarItem item : items) {
      int itemWidth = itemNormalWidth + (int) ((float) itemActiveDiff * item.factor);
      if (i == lookupIndex) {
        return cx + itemWidth / 2;
      }
      i++;
      cx += itemWidth;
    }
    return -1;
  }

  private int findTouchIndex (float x) {
    if (items == null || items.length == 0) {
      return -1;
    }
    int cx = itemStartX;
    int i = 0;
    for (BarItem item : items) {
      int itemWidth = itemNormalWidth + (int) ((float) itemActiveDiff * item.factor);
      if (x >= cx && x < cx + itemWidth) {
        return i;
      }
      i++;
      cx += itemWidth;
    }
    return -1;
  }

  private float currentCapsuleTop () {
    int currentH = Math.round(morphFromHeight + (barHeight - morphFromHeight) * morphFactor);
    return getMeasuredHeight() - getPaddingBottom() - currentH;
  }

  @Override
  public boolean onTouchEvent (MotionEvent e) {
    flingDetector.onTouchEvent(e);

    if (items == null || items.length == 0 || overlayFactor != 0f) {
      return true;
    }

    float x = e.getX();
    float y = e.getY();

    if (floatingStyle && e.getActionMasked() == MotionEvent.ACTION_DOWN) {
      float top = currentCapsuleTop() - Screen.dp(6f);
      float bottom = getMeasuredHeight() - getPaddingBottom() + Screen.dp(6f);
      if (y < top || y > bottom) {
        return false;
      }
    }

    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN: {
        touchIndex = -1;
        touchCenterX = -1;
        pressedIndex = -1;
        touchStartX = x;
        touchStartY = y;

        int cx = itemStartX;
        int i = 0;
        for (BarItem item : items) {
          int itemWidth = itemNormalWidth + (int) ((float) itemActiveDiff * item.factor);
          if (x >= cx && x < cx + itemWidth) {
            touchIndex = i;
            pressedIndex = i;
            touchCenterX = cx + (int) ((float) itemWidth * .5f);
            break;
          }
          i++;
          cx += itemWidth;
        }
        if (floatingStyle) invalidate();
        return true;
      }
      case MotionEvent.ACTION_MOVE: {
        if (touchIndex != -1) {
          float xDiff = Math.abs(touchStartX - x);
          float yDiff = Math.abs(touchStartY - y);
          if (Math.max(xDiff, yDiff) > Screen.getTouchSlopBig()) {
            touchIndex = -1;
            pressedIndex = -1;
            if (floatingStyle) invalidate();
          }
        }
        break;
      }
      case MotionEvent.ACTION_CANCEL: {
        touchIndex = -1;
        pressedIndex = -1;
        if (floatingStyle) invalidate();
        return true;
      }
      case MotionEvent.ACTION_UP: {
        int picked = touchIndex;
        pressedIndex = -1;
        if (floatingStyle) invalidate();
        if (picked != -1 && findTouchIndex(x) == picked) {
          performSelection(picked, false);
          return true;
        }
        break;
      }
    }
    return true;
  }

  // Animation

  public boolean setSelectedIndex (int index) {
    return setSelectedIndex(index, false);
  }

  public boolean setSelectedIndex (int index, boolean ignorePermissionsRequest) {
    int centerX = findCenterX(index);
    if (centerX == -1) {
      return false;
    }
    touchCenterX = centerX;
    touchIndex = index;
    return performSelection(index, ignorePermissionsRequest);
  }

  private boolean isAnimating;
  private BarItem fromItem, toItem;
  private int fromIndex, toIndex;
  private float factor;
  private @Nullable ValueAnimator tabAnimator;

  private boolean performSelection (final int targetIndex, boolean ignorePermissionsRequest) {
    if (isAnimating) {
      if (this.toIndex == targetIndex) return false;
      if (tabAnimator != null) {
        ValueAnimator running = tabAnimator;
        running.end();
      }
    }
    ViewUtils.onClick(this);
    if (callback != null) {
      if (this.index == targetIndex) {
        callback.onBottomTopRequested(targetIndex);
      } else if (!callback.onBottomPrepareSectionChange(this.index, targetIndex, ignorePermissionsRequest)) {
        return false;
      }
    }
    if (this.index == targetIndex) {
      return false;
    }
    this.isAnimating = true;
    this.fromIndex = this.index;
    this.toIndex = targetIndex;
    this.fromItem = items[this.index];
    this.toItem = items[targetIndex];

    ValueAnimator obj = AnimatorUtils.simpleValueAnimator();
    tabAnimator = obj;
    obj.addUpdateListener(animation -> setFactor(AnimatorUtils.getFraction(animation)));
    obj.addListener(new AnimatorListenerAdapter() {
      @Override
      public void onAnimationEnd (Animator animation) {
        if (tabAnimator != animation) return;
        tabAnimator = null;
        factor = 0f;
        MediaBottomBar.this.index = targetIndex;
        for (int i = 0; i < items.length; i++) {
          items[i].factor = i == targetIndex ? 1f : 0f;
        }
        if (callback != null) {
          callback.onBottomSectionChanged(targetIndex);
        }
        isAnimating = false;
        invalidate();
      }
    });
    obj.setDuration(floatingStyle ? 280L : 240L);
    obj.setInterpolator(floatingStyle ? TAB_INTERPOLATOR : AnimatorUtils.DECELERATE_INTERPOLATOR);
    obj.start();

    return true;
  }

  private void setFactor (float factor) {
    if (this.factor != factor) {
      this.factor = factor;
      this.fromItem.factor = 1f - factor;
      this.toItem.factor = factor;
      invalidate();
      if (callback != null) {
        callback.onBottomFactorChanged(factor);
      }
    }
  }

  private float overlayFactor, overlayRadius;
  private int overlayCenterX, overlayCenterY;

  public void prepareOverlayAnimation () {
    overlayCenterX = itemStartX;
    overlayCenterY = barHeight / 2 - (int) ((float) (iconActivePadding - items[index].paddingTop) * factor);
    overlayRadius = (float) Math.sqrt((getMeasuredWidth() * getMeasuredWidth()) + (barHeight * barHeight)) * .5f;
    int cx = itemStartX;
    int i = 0;
    for (BarItem item : items) {
      int itemWidth = itemNormalWidth + Math.round((float) itemActiveDiff * item.factor);
      if (i == index) {
        overlayCenterX = cx + itemWidth / 2;
        break;
      }
      cx += itemWidth;
      i++;
    }
  }

  public void setOverlayFactor (float factor) {
    if (this.overlayFactor != factor) {
      this.overlayFactor = factor;
      invalidate();
    }
  }

  private static boolean isNeutralBlackTheme () {
    if (!Theme.isDark()) return false;
    int surface = Theme.getColor(ColorId.filling);
    return ((surface >> 16) & 255) == ((surface >> 8) & 255) && ((surface >> 8) & 255) == (surface & 255);
  }

  private int getGlassTabTint () {
    if (isNeutralBlackTheme()) return Color.WHITE;
    return ColorUtils.fromToArgb(Theme.headerColor(), Theme.getColor(ColorId.textLink), .45f);
  }

  private int getActiveContentColor () {
    if (isNeutralBlackTheme()) return Color.WHITE;
    return Theme.getColor(ColorId.glassActive);
  }

  private int getInactiveContentColor () {
    if (isNeutralBlackTheme()) return 0x8cffffff;
    if (Theme.isDark()) return 0xb3ffffff;
    return Theme.getColor(ColorId.glassIcon);
  }

  // Drawing

  private class MediaBottomBarBackground extends Drawable {
    private Paint iconPaint;
    private int iconColor;
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final RectF surfaceRect = new RectF();
    private final GradientDrawable surface = new GradientDrawable();
    private Shader pillSheen;
    private float pillSheenHeight;
    private int surfaceBase, surfaceTop, surfaceStroke;

    private float drawFloatingSurface (Canvas canvas, int width, int totalHeight) {
      int bottom = totalHeight - getPaddingBottom();
      float currentH = morphFromHeight + (barHeight - morphFromHeight) * morphFactor;
      float top = bottom - currentH;
      float side = Screen.dp(GlassStyle.SIDE_DP);
      float radius = Math.min(Screen.dp(FLOATING_RADIUS_DP), currentH * .5f);
      surfaceRect.set(side, top, width - side, bottom);

      float surfaceAlpha = getMorphSurfaceAlpha(morphFactor);
      if (surfaceAlpha <= .005f) {
        return top;
      }
      int surfaceAlphaInt = Math.round(255f * surfaceAlpha);

      if (capsuleGlass != null) {
        int leftI = Math.round(surfaceRect.left);
        int topI = Math.round(surfaceRect.top);
        int rightI = Math.round(surfaceRect.right);
        capsuleGlass.setRadius(radius);
        capsuleGlass.setBounds(leftI, topI, rightI, bottom);
        capsuleGlass.setAlpha(surfaceAlphaInt);
        capsuleGlass.draw(canvas);
      } else {
        int base = ChatGlassDrawable.surfaceColor(ColorId.filling);
        int topC = ColorUtils.compositeColor(base, ColorUtils.alphaColor(Theme.isDark() ? .10f : .42f, Color.WHITE));
        int stroke = ColorUtils.alphaColor(Theme.isDark() ? .18f : .12f, isNeutralBlackTheme() ? Color.WHITE : Theme.getColor(ColorId.glassText));
        if (surfaceBase != base || surfaceTop != topC || surfaceStroke != stroke) {
          surfaceBase = base;
          surfaceTop = topC;
          surfaceStroke = stroke;
          surface.setColors(new int[] {topC, base});
          surface.setStroke(Math.max(1, Screen.dp(.75f)), stroke);
        }
        surface.setCornerRadius(radius);
        surface.setBounds(Math.round(surfaceRect.left), Math.round(surfaceRect.top), Math.round(surfaceRect.right), bottom);
        surface.setAlpha(surfaceAlphaInt);
        surface.draw(canvas);
      }
      return top;
    }

    private void drawSlidingCapsule (Canvas c, float capsuleTop, float capsuleBottom, float itemsAlpha) {
      if (itemsAlpha <= 0f) return;
      float pLeft = 0f, pWidth = 0f;
      int cx = itemStartX;
      int activeIdx = isAnimating ? toIndex : index;
      if (isAnimating && fromItem != null && toItem != null) {
        float fromLeft = itemStartX;
        float toLeft = itemStartX;
        float fromW = itemNormalWidth + itemActiveDiff * fromItem.factor;
        float toW = itemNormalWidth + itemActiveDiff * toItem.factor;
        int cur = itemStartX;
        for (int i = 0; i < items.length; i++) {
          float w = itemNormalWidth + itemActiveDiff * items[i].factor;
          if (i == fromIndex) {
            fromLeft = cur;
            fromW = w;
          }
          if (i == toIndex) {
            toLeft = cur;
            toW = w;
          }
          cur += Math.round(w);
        }
        float swell = Settings.instance().needReduceMotion() ? 0f :
          (float) Math.sin(Math.PI * factor) * Math.min(Screen.dp(5f), Math.max(fromW, toW) * .05f);
        pLeft = fromLeft + (toLeft - fromLeft) * factor - swell;
        pWidth = fromW + (toW - fromW) * factor + swell * 2f;
      } else {
        for (int i = 0; i < items.length; i++) {
          float w = itemNormalWidth + itemActiveDiff * items[i].factor;
          if (i == activeIdx) {
            pLeft = cx;
            pWidth = w;
            break;
          }
          cx += Math.round(w);
        }
      }
      if (pWidth <= 0f) return;

      float padV = Screen.dp(4f);
      float padH = Screen.dp(1f);
      float sideLimit = Screen.dp(GlassStyle.SIDE_DP + 3.5f);
      float left = Math.max(sideLimit, pLeft + padH);
      float right = Math.min(getMeasuredWidth() - sideLimit, pLeft + pWidth - padH);
      pillRect.set(left, capsuleTop + padV, right, capsuleBottom - padV);
      if (pillRect.width() <= 0f || pillRect.height() <= 0f) return;

      float radius = pillRect.height() * .5f;
      int tint = getGlassTabTint();
      if (Theme.isDark() && !isNeutralBlackTheme()) {
        tint = GlassAdaptiveForeground.tint(tint, GlassAdaptiveForeground.BRIGHT_INK, .18f);
      }
      float fillAlpha = isNeutralBlackTheme() ? .24f : (Theme.isDark() ? .30f : .11f);
      pillPaint.setShader(null);
      pillPaint.setStyle(Paint.Style.FILL);
      pillPaint.setColor(ColorUtils.alphaColor(fillAlpha * itemsAlpha, tint));
      c.drawRoundRect(pillRect, radius, radius, pillPaint);

      if (pillSheen == null || pillSheenHeight != pillRect.height()) {
        pillSheenHeight = pillRect.height();
        pillSheen = new LinearGradient(0, pillRect.top, 0, pillRect.bottom,
          new int[] {0x40ffffff, 0x0affffff, 0x10000000}, null, Shader.TileMode.CLAMP);
      }
      pillPaint.setColor(Color.WHITE);
      pillPaint.setAlpha(Math.round(255f * itemsAlpha));
      pillPaint.setShader(pillSheen);
      c.drawRoundRect(pillRect, radius, radius, pillPaint);

      pillPaint.setShader(null);
      pillPaint.setStyle(Paint.Style.STROKE);
      pillPaint.setStrokeWidth(Math.max(1f, Screen.dp(.75f)));
      pillPaint.setColor(ColorUtils.alphaColor((Theme.isDark() ? .42f : .36f) * itemsAlpha, tint));
      c.drawRoundRect(pillRect, radius, radius, pillPaint);
      pillPaint.setStyle(Paint.Style.FILL);
    }

    @Override
    public void draw (@NonNull Canvas c) {
      updateBarMetrics();
      int barWidth = getMeasuredWidth();
      if (items == null || items.length == 0 || barWidth == 0) {
        return;
      }

      int totalHeight = getMeasuredHeight();
      if (floatingStyle) {
        float capsuleTop = drawFloatingSurface(c, barWidth, totalHeight);
        float capsuleBottom = totalHeight - getPaddingBottom();
        float itemsAlpha = MathUtils.clamp((morphFactor - .26f) / .56f) * (1f - overlayFactor);
        if (itemsAlpha <= .005f) return;

        float itemCenterBaseY = capsuleBottom - barHeight * .5f;
        float textBaselineY = capsuleBottom - Screen.dp(9.5f);
        int save = c.save();
        if (itemsAlpha < 1f) {
          float scale = .95f + .05f * itemsAlpha;
          c.translate(0f, Screen.dp(3.5f) * (1f - itemsAlpha));
          c.scale(scale, scale, barWidth * .5f, itemCenterBaseY);
        }

        // Subtle press highlight for inactive tabs
        if (pressedIndex >= 0 && pressedIndex < items.length) {
          int pcx = itemStartX;
          for (int i = 0; i < items.length; i++) {
            int iw = itemNormalWidth + Math.round(itemActiveDiff * items[i].factor);
            if (i == pressedIndex) {
              float padV = Screen.dp(4f);
              pillRect.set(pcx + Screen.dp(2f), capsuleTop + padV, pcx + iw - Screen.dp(2f), capsuleBottom - padV);
              float r = pillRect.height() * .5f;
              pillPaint.setShader(null);
              pillPaint.setColor(ColorUtils.alphaColor((Theme.isDark() ? .12f : .07f) * itemsAlpha, getGlassTabTint()));
              c.drawRoundRect(pillRect, r, r, pillPaint);
              break;
            }
            pcx += iw;
          }
        }

        drawSlidingCapsule(c, capsuleTop, capsuleBottom, itemsAlpha);

        int activeColor = getActiveContentColor();
        int inactiveColor = getInactiveContentColor();
        int cx = itemStartX;
        for (BarItem item : items) {
          int itemWidth = itemNormalWidth + Math.round(itemActiveDiff * item.factor);
          int itemCenterX = cx + itemWidth / 2;
          float iconCenterY = itemCenterBaseY - (iconActivePadding - item.paddingTop) * item.factor;
          int color = ColorUtils.fromToArgb(inactiveColor, activeColor, item.factor);
          Paint bitmapPaint = iconPaint != null && iconColor == color ? iconPaint : (iconPaint = Paints.createPorterDuffPaint(iconPaint, iconColor = color));
          bitmapPaint.setAlpha(Math.round(Color.alpha(color) * itemsAlpha));
          if (item.icon != null) {
            c.save();
            float iconScale = FLOATING_ICON_SCALE * (.96f + .06f * item.factor);
            c.translate(itemCenterX, iconCenterY);
            c.scale(iconScale, iconScale);
            Drawables.draw(c, item.icon, -item.icon.getMinimumWidth() / 2, -item.icon.getMinimumHeight() / 2, bitmapPaint);
            c.restore();
          }

          if (item.factor >= TEXT_THRESHOLD) {
            float textFactor = (item.factor - TEXT_THRESHOLD) / (1f - TEXT_THRESHOLD);
            int textColor = ColorUtils.alphaColor(textFactor * itemsAlpha, activeColor);
            TextPaint textPaint = Paints.getMediumTextPaint(FLOATING_TEXT_SIZE, textColor, false);
            c.save();
            c.translate(itemCenterX, textBaselineY);
            float scale = (1f - TEXT_SCALE) + TEXT_SCALE * item.factor;
            c.scale(scale, scale);
            c.drawText(item.name, -(item.measuredWidth * .5f), 0f, textPaint);
            c.restore();
          }

          cx += itemWidth;
        }
        c.restoreToCount(save);
        return;
      }

      // Legacy non-floating bar (custom adapters without chat target)
      int centerX = barWidth / 2;
      int centerY = barHeight / 2;
      int fullHeight = MediaBottomBar.this.barHeight + MediaBottomBar.this.getPaddingBottom();

      if (overlayFactor != 1f) {
        int backgroundColor = Theme.getColor(items[index].backgroundColorId);
        if (factor == 0f) {
          c.drawRect(0, 0, barWidth, fullHeight, Paints.fillingPaint(backgroundColor));
        } else {
          int toColor = Theme.getColor(toItem.backgroundColorId);
          c.drawRect(0, 0, barWidth, fullHeight, Paints.fillingPaint(ColorUtils.compositeColor(backgroundColor, ColorUtils.alphaColor(factor, toColor))));

          float cx = touchCenterX;
          float cy = centerY - (int) ((float) (iconActivePadding - fromItem.paddingTop) * factor);
          float x = cx + (centerX - cx) * factor;
          float y = cy + (centerY - cy) * factor;
          c.drawCircle(x, y, circleRadius * factor, Paints.fillingPaint(toColor));
        }

        int cx = itemStartX;
        for (BarItem item : items) {
          int itemWidth = itemNormalWidth + Math.round((float) itemActiveDiff * item.factor);
          int itemCenterX = cx + itemWidth / 2;
          int iconCenterY = item.factor == 0f ? centerY : centerY - (int) ((float) (iconActivePadding - item.paddingTop) * item.factor);
          int iconAlpha = item.factor == 1f ? 255 : 255 - (int) ((255f * .25f) * (1f - item.factor));
          int color = Theme.getColor(ColorId.attachText);
          Paint bitmapPaint = iconPaint != null && iconColor == color ? iconPaint : (iconPaint = Paints.createPorterDuffPaint(iconPaint, iconColor = color));
          bitmapPaint.setAlpha(iconAlpha);
          if (item.icon != null) {
            Drawables.draw(c, item.icon, itemCenterX - item.icon.getMinimumWidth() / 2, iconCenterY - (int) ((float) item.icon.getMinimumHeight() * .5f), bitmapPaint);
          } else {
            c.drawCircle(itemCenterX, iconCenterY, Screen.dp(12f), Paints.fillingPaint(0xffffffff));
          }

          if (item.factor == 1f) {
            int textX = itemCenterX - (int) (item.measuredWidth * .5f);
            c.drawText(item.name, textX, textY, Paints.getRegularTextPaint(LEGACY_TEXT_SIZE, color));
          } else if (item.factor >= TEXT_THRESHOLD) {
            c.save();
            c.translate(itemCenterX, textY);
            float scale = (1f - TEXT_SCALE) + TEXT_SCALE * item.factor;
            c.scale(scale, scale);
            int textX = -(int) (item.measuredWidth * .5f);
            float textFactor = (item.factor - TEXT_THRESHOLD) / (1f - TEXT_THRESHOLD);
            c.drawText(item.name, textX, 0, Paints.getRegularTextPaint(LEGACY_TEXT_SIZE, ColorUtils.alphaColor(textFactor, color)));
            c.restore();
          }

          cx += itemWidth;
        }
      }

      if (overlayFactor != 0f) {
        final int fillingColor = Theme.fillingColor();
        if (overlayFactor != 1f) {
          c.drawCircle(overlayCenterX + (centerX - overlayCenterX) * overlayFactor, overlayCenterY + (centerY - overlayCenterY) * overlayFactor, overlayRadius * overlayFactor, Paints.fillingPaint(fillingColor));
          c.drawRect(0, 0, barWidth, fullHeight, Paints.fillingPaint(ColorUtils.color((int) (255f * overlayFactor), fillingColor)));
        } else {
          c.drawRect(0, 0, barWidth, fullHeight, Paints.fillingPaint(fillingColor));
        }
      }
    }

    @Override public void setAlpha (int alpha) {}
    @Override public void setColorFilter (ColorFilter colorFilter) {}
    @Override @SuppressWarnings("deprecation") public int getOpacity () { return PixelFormat.UNKNOWN; }
  }

  public int getCurrentColor () {
    if (floatingStyle) return Color.TRANSPARENT;
    int backgroundColor = Theme.getColor(items[index].backgroundColorId);
    if (factor != 0f) {
      int toColor = Theme.getColor(toItem.backgroundColorId);
      backgroundColor = ColorUtils.compositeColor(backgroundColor, ColorUtils.alphaColor(factor, toColor));
    }
    return backgroundColor;
  }

  // Gestures

  @Override public boolean onDown (MotionEvent e) { return true; }
  @Override public void onShowPress (MotionEvent e) {}
  @Override public boolean onSingleTapUp (MotionEvent e) { return false; }
  @Override public boolean onScroll (MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) { return false; }
  @Override public void onLongPress (MotionEvent e) {}

  private boolean handleFling (boolean left) {
    if (items == null || items.length == 0 || overlayFactor != 0f) {
      return false;
    }
    int toIndex = left ? Math.max(0, index - 1) : Math.min(index + 1, items.length - 1);
    return toIndex != index && setSelectedIndex(toIndex);
  }

  @Override
  public boolean onFling (MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
    return Math.abs(velocityX) > Screen.dp(250, 1f) && handleFling(velocityX >= 0);
  }
}
