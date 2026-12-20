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

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;

import androidx.annotation.NonNull;

import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.widget.GlassStyle;

import me.vkryl.android.ViewUtils;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.MathUtils;

public class MediaContentView extends FrameLayoutFix implements GestureDetector.OnGestureListener {
  private static final boolean TRACE_INTERCEPT = false;
  private static final boolean TRACE_TOUCHES = false;

  private MediaBottomBaseController<?> base;
  private final Path cardPath = new Path();
  private final RectF cardRect = new RectF();
  private final Path contentClipPath = new Path();
  private final RectF contentClipRect = new RectF();
  private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

  private final float touchSlop;
  private final GestureDetector flingDetector;

  public MediaContentView (Context context) {
    super(context);
    this.flingDetector = new GestureDetector(context, this);
    this.touchSlop = Screen.getTouchSlop();
  }

  public void setBoundController (MediaBottomBaseController<?> controller) {
    this.base = controller;
  }

  @Override
  protected void dispatchDraw (@NonNull Canvas canvas) {
    if (base == null || !base.useFloatingCardChrome() || base.recyclerView == null) {
      super.dispatchDraw(canvas);
      return;
    }
    int width = getWidth();
    int height = getHeight();
    if (width <= 0 || height <= 0) {
      super.dispatchDraw(canvas);
      return;
    }
    float expand = MathUtils.clamp(base.getExpandFactor());
    float side = Screen.dp(GlassStyle.SIDE_DP) * (1f - expand);
    float radius = Screen.dp(GlassStyle.RADIUS_DP) * (1f - expand);
    float top = Math.max(0f, base.getFloatingCardTop(height));
    float bottomReserve = base.getFloatingCardBottomReserve() * (1f - expand);
    float bottom = Math.max(top + 1f, height - bottomReserve);

    cardRect.set(side, top, width - side, bottom);
    cardPath.reset();
    cardPath.addRoundRect(cardRect, radius, radius, Path.Direction.CW);

    int bg = Theme.getColor(base.getRecyclerBackgroundColorId());
    int save = canvas.save();
    canvas.clipPath(cardPath);
    cardPaint.setStyle(Paint.Style.FILL);
    cardPaint.setColor(bg);
    canvas.drawRect(cardRect, cardPaint);
    float contentInset = base.getFloatingCardContentClipInset(expand);
    if (contentInset > .5f && cardRect.width() > contentInset * 2f && cardRect.height() > contentInset * 2f) {
      contentClipRect.set(cardRect.left + contentInset, cardRect.top + contentInset, cardRect.right - contentInset, cardRect.bottom - contentInset);
      float contentRadius = Math.max(0f, radius - contentInset);
      contentClipPath.reset();
      contentClipPath.addRoundRect(contentClipRect, contentRadius, contentRadius, Path.Direction.CW);
      int contentSave = canvas.save();
      canvas.clipPath(contentClipPath);
      super.dispatchDraw(canvas);
      canvas.restoreToCount(contentSave);
    } else {
      super.dispatchDraw(canvas);
    }
    canvas.restoreToCount(save);

    float strokeAlpha = (1f - expand) * (Theme.isDark() ? .13f : .09f);
    if (strokeAlpha > .005f) {
      cardPaint.setStyle(Paint.Style.STROKE);
      cardPaint.setStrokeWidth(Math.max(1f, Screen.dp(.75f)));
      int contourBase = Theme.isDark() ? Color.WHITE : Theme.getColor(ColorId.glassText);
      cardPaint.setColor(ColorUtils.alphaColor(strokeAlpha, contourBase));
      canvas.drawRoundRect(cardRect, radius, radius, cardPaint);
      cardPaint.setStyle(Paint.Style.FILL);
    }
  }

  private int lastMeasuredWidth;
  private int lastMeasuredHeight;

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    int width = getMeasuredWidth();
    int height = getMeasuredHeight();
    if (lastMeasuredWidth != width || lastMeasuredHeight != height) {
      lastMeasuredWidth = width;
      lastMeasuredHeight = height;
      base.onViewportChanged(width, height);
    }
  }

  private float touchStartY;
  private boolean shouldIntercept;
  private boolean intercepting;

  private float interceptStartY;

  private boolean isAnimating;

  private int currentScrollY;

  private void prepareIntercept (MotionEvent e) {
    currentScrollY = base.getRecyclerScrollY();

    scrollStartY = 0;
    scrolling = false;

    intercepting = false;
    isAnimating = base.isAnimating();
    touchStartY = e.getY();
    shouldIntercept = !isAnimating && base.canMoveRecycler() && base.isInsideRecyclerView(e.getX(), e.getY());
  }

  @Override
  public boolean onInterceptTouchEvent (MotionEvent e) {
    switch (e.getAction()) {
      case MotionEvent.ACTION_DOWN: {
        prepareIntercept(e);
        if (TRACE_INTERCEPT) {
          Log.v("intercept: %s %s", ViewUtils.getActionName(e), getState());
        }
        return isAnimating || super.onInterceptTouchEvent(e);
      }
      case MotionEvent.ACTION_MOVE: {
        if (TRACE_INTERCEPT) {
          Log.v("intercept: %s %s", ViewUtils.getActionName(e), getState());
        }
        if (intercepting || isAnimating) {
          return true;
        } else if (shouldIntercept) {
          float y = e.getY();
          float yDiff = y - touchStartY;
          if (Math.abs(yDiff) >= touchSlop && currentScrollY == 0) {
            //scrolling = currentScrollY != 0 && yDiff <= currentScrollY; //(currentScrollY == 0 || yDiff > currentScrollY)
            //scrollStartY = y + currentScrollY;

            intercepting = true;
            interceptStartY = y;
            base.onRecyclerMovementStarted();
            ((BaseActivity) getContext()).setOrientationLockFlagEnabled(BaseActivity.ORIENTATION_FLAG_TOUCHING_MEDIA_LAYOUT, true);
            return true;
          }
        }
        break;
      }
      default: {
        if (TRACE_INTERCEPT) {
          Log.v("intercept: %s %s", ViewUtils.getActionName(e), getState());
        }
        break;
      }
    }
    return super.onInterceptTouchEvent(e);
  }

  private boolean scrolling;
  private float scrollStartY;

  private String getState () {
    StringBuilder b = new StringBuilder();
    if (shouldIntercept) {
      b.append("shouldIntercept ");
    }
    if (intercepting) {
      b.append("intercepting ");
    }
    if (scrolling) {
      b.append("scrolling ");
    }
    if (isAnimating) {
      b.append("animating ");
    }
    return b.toString();
  }

  @Override
  public boolean onTouchEvent (MotionEvent e) {
    if (TRACE_TOUCHES) {
      Log.v("touch: %s %s", ViewUtils.getActionName(e), getState());
    }
    if (isAnimating) {
      return true;
    }

    if (!intercepting) {
      return super.onTouchEvent(e);
    }

    flingDetector.onTouchEvent(e);

    switch (e.getAction()) {
      case MotionEvent.ACTION_DOWN: {
        // Nothing to do?
        break;
      }
      case MotionEvent.ACTION_MOVE: {
        if (scrolling) {
          if (e.getY() <= scrollStartY) {
            base.dispatchRecyclerTouchEvent(e);
            return true;
          } else {
            base.forceScrollRecyclerToTop();
            scrolling = false;
          }
        }
        if (base.moveRecyclerView(e.getY() - interceptStartY)) {
          if (!scrolling) {
            scrolling = true;
            scrollStartY = e.getY();
          }
        } else if (base.didLastMoveSnap()) {
          intercepting = false;
          isAnimating = true;
          ((BaseActivity) getContext()).setOrientationLockFlagEnabled(BaseActivity.ORIENTATION_FLAG_TOUCHING_MEDIA_LAYOUT, false);
          return true;
        }
        break;
      }

      case MotionEvent.ACTION_CANCEL:
      case MotionEvent.ACTION_UP: {
        intercepting = false;
        isAnimating = false;
        base.dispatchRecyclerTouchEvent(e);
        base.onRecyclerMovementFinished();
        ((BaseActivity) getContext()).setOrientationLockFlagEnabled(BaseActivity.ORIENTATION_FLAG_TOUCHING_MEDIA_LAYOUT, false);
        return true;
      }
    }

    if (scrolling) {
      base.dispatchRecyclerTouchEvent(e);
    }

    return true;
  }

  // fling

  @Override
  public boolean onDown (MotionEvent e) {
    return true;
  }

  @Override
  public void onShowPress (MotionEvent e) {

  }

  @Override
  public boolean onSingleTapUp (MotionEvent e) {
    return false;
  }

  @Override
  public boolean onScroll (MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
    return false;
  }

  @Override
  public void onLongPress (MotionEvent e) {

  }

  @Override
  public boolean onFling (MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
    return Math.abs(velocityY) > Screen.dp(250, 1f) && base.handleFling(velocityY < 0);
  }
}
