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
package org.thunderdog.challegram.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.component.chat.TopBarView;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.tool.Screen;

import java.util.ArrayList;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.lambda.Destroyable;
import me.vkryl.core.lambda.Future;

public class CollapseListView extends FrameLayoutFix implements Destroyable {
  public interface Item extends Future<View> {
    int getVisualHeight ();

    default boolean allowCollapse () {
      return true;
    }

    default void onCompletelyHidden () { }
  }

  public static final class ViewItem implements Item {
    private final View view;
    private final int height;

    public ViewItem (View view, int height) {
      this.view = view;
      this.height = height;
    }

    @Override
    public int getVisualHeight () {
      return height;
    }

    @Override
    public View getValue () {
      return view;
    }
  }

  private static class Entry {
    final Item item;
    final View view;
    final ShadowView shadowView;
    final Drawable background;
    final BoolAnimator isVisible;

    int height;
    float slotTop, visibleHeight;

    public Entry (Item item, View view, ShadowView shadowView, FactorAnimator.Target target) {
      this.item = item;
      this.view = view;
      this.background = view.getBackground();
      this.shadowView = shadowView;
      this.isVisible = new BoolAnimator(0, target, AnimatorUtils.DECELERATE_INTERPOLATOR, 180l);
      this.height = item.getVisualHeight();
    }
  }

  private boolean floatingSurface;
  private final Path surfaceClip = new Path();
  private final RectF surfaceBounds = new RectF();

  public void setFloatingSurface (boolean enabled) {
    if (floatingSurface == enabled) return;
    floatingSurface = enabled;
    for (Entry entry : entries) {
      entry.view.setBackground(enabled ? null : entry.background);
      if (entry.view instanceof TopBarView) {
        ((TopBarView) entry.view).setFloatingSurface(enabled);
      }
    }
    updatePositions();
    invalidate();
  }

  @Override protected void dispatchDraw (Canvas canvas) {
    if (!floatingSurface) {
      super.dispatchDraw(canvas);
      return;
    }
    int save = canvas.save();
    // The expanding row belongs below the main header, including its first frame.
    canvas.clipRect(0, 0, getWidth(), getTotalVisualHeight() + Screen.dp(6f));
    surfaceBounds.set(0, -Screen.dp(56f), getWidth(), getTotalVisualHeight() + Screen.dp(6f));
    surfaceClip.reset();
    surfaceClip.addRoundRect(surfaceBounds, Screen.dp(26f), Screen.dp(26f), Path.Direction.CW);
    canvas.clipPath(surfaceClip);
    super.dispatchDraw(canvas);
    canvas.restoreToCount(save);
  }

  @Override protected boolean drawChild (Canvas canvas, View child, long drawingTime) {
    if (floatingSurface) {
      for (Entry entry : entries) {
        if (entry.view == child) {
          int save = canvas.save();
          canvas.clipRect(0, entry.slotTop, getWidth(), entry.slotTop + entry.visibleHeight);
          boolean result = super.drawChild(canvas, child, drawingTime);
          canvas.restoreToCount(save);
          return result;
        }
      }
    }
    return super.drawChild(canvas, child, drawingTime);
  }

  private final ArrayList<Entry> entries = new ArrayList<>();
  private final FactorAnimator globalVisibility = new FactorAnimator(0, (id, factor, fraction, callee) -> updatePositions(), AnimatorUtils.DECELERATE_INTERPOLATOR, 180l, 1f);

  public CollapseListView (@NonNull Context context) {
    super(context);
  }

  @Override
  public boolean onTouchEvent (MotionEvent event) {
    return super.onTouchEvent(event) || event.getAction() != MotionEvent.ACTION_DOWN || event.getY() < getTotalVisualHeight();
  }

  public void initWithList (Item[] items, @Nullable ViewController<?> themeProvider) {
    if (!entries.isEmpty())
      throw new IllegalStateException();
    if (items.length == 0)
      throw new IllegalArgumentException();

    entries.ensureCapacity(items.length);
    for (Item item : items) {
      ShadowView shadowView = new ShadowView(getContext());
      shadowView.setSimpleBottomTransparentShadow(false);
      shadowView.setVisibility(View.GONE);
      shadowView.setAlpha(0f);
      shadowView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(7f)));
      addView(shadowView, 0);
      if (themeProvider != null) {
        themeProvider.addThemeInvalidateListener(shadowView);
      }

      View view = item.getValue();
      view.setVisibility(View.GONE);
      addView(view, 0);

      FactorAnimator.Target target = new FactorAnimator.Target() {
        @Override
        public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
          updatePositions();
        }

        @Override
        public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
          if (finalFactor == 0f) {
            item.onCompletelyHidden();
          }
        }
      };

      entries.add(new Entry(item, view, shadowView, target));
    }
    entries.trimToSize();
  }

  public void setGlobalVisibility (float globalVisibility, boolean animated) {
    if (animated) {
      this.globalVisibility.animateTo(globalVisibility);
    } else {
      this.globalVisibility.forceFactor(globalVisibility);
      updatePositions();
    }
  }

  public void hideAll (boolean animated) {
    for (Entry entry : entries) {
      entry.isVisible.setValue(false, animated);
    }
  }

  public void setItemVisible (Item item, boolean isVisible, boolean animated) {
    int i = indexOf(item);
    if (i != -1) {
      entries.get(i).isVisible.setValue(isVisible, animated);
    }
  }

  public void forceItemVisibility (Item item, boolean isVisible, float visibilityFactor) {
    int i = indexOf(item);
    if (i != -1) {
      entries.get(i).isVisible.forceValue(isVisible, visibilityFactor);
      updatePositions();
    }
  }

  public boolean isVisible (Item item) {
    int i = indexOf(item);
    return i != -1 && entries.get(i).isVisible.getFloatValue() > 0f;
  }

  public boolean isVisibilityRequested (Item item) {
    int i = indexOf(item);
    return i != -1 && entries.get(i).isVisible.getValue();
  }

  public void notifyItemHeightChanged (Item item) {
    int i = indexOf(item);
    if (i != -1) {
      Entry entry = entries.get(i);
      int newHeight = item.getVisualHeight();
      if (entry.height != newHeight) {
        entry.height = newHeight;
        updatePositions();
      }
    }
  }

  private int indexOf (Item item) {
    int i = 0;
    for (Entry entry : entries) {
      if (entry.item == item)
        return i;
      i++;
    }
    return -1;
  }

  private void updatePositions () {
    float y = 0;
    for (Entry entry : entries) {
      float visibility = entry.isVisible.getFloatValue();
      if (entry.item.allowCollapse()) {
        visibility *= globalVisibility.getFactor();
      }
      int height = entry.height;

      entry.slotTop = y;
      entry.visibleHeight = height * visibility;
      float positionY = floatingSurface ? y + Screen.dp(8f) * (1f - visibility) : y - (float) height * (1f - visibility);

      int viewVisibility = visibility > 0f ? View.VISIBLE : View.GONE;

      entry.view.setTranslationY(positionY);
      entry.view.setAlpha(floatingSurface ? visibility : 1f);
      if (entry.view.getVisibility() != viewVisibility) {
        entry.view.setVisibility(viewVisibility);
      }

      positionY += height;

      entry.shadowView.setAlpha(floatingSurface ? 0f : visibility);
      entry.shadowView.setTranslationY(positionY);
      if (entry.shadowView.getVisibility() != viewVisibility) {
        entry.shadowView.setVisibility(viewVisibility);
      }

      y += height * visibility;
    }
    notifyTotalHeightChanged(Math.round(y));
  }

  private int lastHeight;

  public int getTotalVisualHeight () {
    return lastHeight;
  }

  /** A geometry query must not notify listeners or restart a layout/animation. */
  public int getTotalVisualHeightExcluding (Item excluded) {
    float height = 0f;
    for (Entry entry : entries) {
      if (entry.item == excluded) continue;
      float visibility = entry.isVisible.getFloatValue();
      if (entry.item.allowCollapse()) {
        visibility *= globalVisibility.getFactor();
      }
      height += entry.height * visibility;
    }
    return Math.round(height);
  }

  public float getVisualVisibility (Item target) {
    for (Entry entry : entries) {
      if (entry.item == target) {
        float visibility = entry.isVisible.getFloatValue();
        if (entry.item.allowCollapse()) {
          visibility *= globalVisibility.getFactor();
        }
        return visibility;
      }
    }
    return 0f;
  }

  public interface TotalHeightChangeListener {
    void onTotalHeightChanged (CollapseListView listView);
  }

  private TotalHeightChangeListener heightChangeListener;

  public void setTotalHeightChangeListener (TotalHeightChangeListener totalHeightChangeListener) {
    this.heightChangeListener = totalHeightChangeListener;
  }

  private void notifyTotalHeightChanged (int height) {
    if (this.lastHeight != height) {
      this.lastHeight = height;
      if (heightChangeListener != null) {
        heightChangeListener.onTotalHeightChanged(this);
      }
    }
  }

  @Override
  public void performDestroy () {
    for (Entry entry : entries) {
      if (entry.item instanceof Destroyable) {
        ((Destroyable) entry.item).performDestroy();
      }
      if (entry.view instanceof Destroyable) {
        ((Destroyable) entry.view).performDestroy();
      }
    }
    removeAllViews();
  }
}
