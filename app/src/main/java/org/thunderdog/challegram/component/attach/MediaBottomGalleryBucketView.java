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
 * File created on 24/10/2016
 */
package org.thunderdog.challegram.component.attach;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.core.Media;
import org.thunderdog.challegram.loader.ImageReceiver;
import org.thunderdog.challegram.support.RippleSupport;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.widget.GlassMenuStyle;
import org.thunderdog.challegram.widget.NoScrollTextView;

import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.lambda.Destroyable;

public class MediaBottomGalleryBucketView extends FrameLayoutFix implements Destroyable {
  private final ImageReceiver receiver;
  private final TextView textView;
  private final TextView countView;
  private final ImageView checkView;
  private final boolean floatingStyle;
  private final Path thumbPath = new Path();
  private final RectF thumbRect = new RectF();
  private final float thumbRadius;

  private Media.GalleryBucket bucket;
  private boolean selected;

  public MediaBottomGalleryBucketView (Context context) {
    this(context, false);
  }

  public MediaBottomGalleryBucketView (Context context, boolean floatingStyle) {
    super(context);
    this.floatingStyle = floatingStyle;

    int rowHeight = Screen.dp(floatingStyle ? 52f : 48f);
    int imageSize = Screen.dp(floatingStyle ? 36f : 30f);
    int paddingTop = (rowHeight - imageSize) / 2;
    int paddingStart = Screen.dp(floatingStyle ? 8f : 8f);
    this.thumbRadius = floatingStyle ? Screen.dp(10f) : 0f;

    receiver = new ImageReceiver(this, 0);
    if (floatingStyle) {
      receiver.prepareToBeCropped();
    }
    int left = Lang.rtl() ? Screen.dp(264f) - paddingStart - imageSize : paddingStart;
    receiver.setBounds(left, paddingTop, left + imageSize, paddingTop + imageSize);
    if (floatingStyle) {
      thumbRect.set(receiver.getLeft(), receiver.getTop(), receiver.getRight(), receiver.getBottom());
      thumbPath.addRoundRect(thumbRect, thumbRadius, thumbRadius, Path.Direction.CW);
    }

    int textStart = paddingStart + imageSize + Screen.dp(floatingStyle ? 12f : 17f);
    int textEnd = Screen.dp(floatingStyle ? 40f : 8f);

    textView = new NoScrollTextView(context);
    textView.setTextColor(floatingStyle ? Theme.getColor(ColorId.glassText) : Theme.textAccentColor());
    textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, floatingStyle ? 15f : 16f);
    textView.setTypeface(floatingStyle ? Fonts.getRobotoMedium() : Fonts.getRobotoRegular());
    textView.setSingleLine(true);
    textView.setEllipsize(TextUtils.TruncateAt.END);
    FrameLayoutFix.LayoutParams titleParams = FrameLayoutFix.newParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
      (floatingStyle ? Gravity.TOP : Gravity.CENTER_VERTICAL) | Lang.gravity());
    if (Lang.rtl()) {
      titleParams.leftMargin = textEnd;
      titleParams.rightMargin = textStart;
    } else {
      titleParams.leftMargin = textStart;
      titleParams.rightMargin = textEnd;
    }
    if (floatingStyle) {
      titleParams.topMargin = Screen.dp(8f);
    }
    textView.setLayoutParams(titleParams);
    addView(textView);

    if (floatingStyle) {
      countView = new NoScrollTextView(context);
      countView.setTextColor(Theme.getColor(ColorId.glassTextSecondary));
      countView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
      countView.setTypeface(Fonts.getRobotoRegular());
      countView.setSingleLine(true);
      countView.setEllipsize(TextUtils.TruncateAt.END);
      FrameLayoutFix.LayoutParams countParams = FrameLayoutFix.newParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        Gravity.BOTTOM | Lang.gravity());
      if (Lang.rtl()) {
        countParams.leftMargin = textEnd;
        countParams.rightMargin = textStart;
      } else {
        countParams.leftMargin = textStart;
        countParams.rightMargin = textEnd;
      }
      countParams.bottomMargin = Screen.dp(8f);
      countView.setLayoutParams(countParams);
      addView(countView);

      checkView = new ImageView(context);
      Drawable check = Drawables.get(getResources(), R.drawable.baseline_check_24);
      if (check != null) {
        checkView.setImageDrawable(check.mutate());
      }
      checkView.setColorFilter(Theme.getColor(ColorId.glassActive));
      checkView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
      FrameLayoutFix.LayoutParams checkParams = FrameLayoutFix.newParams(
        Screen.dp(20f), Screen.dp(20f), Gravity.CENTER_VERTICAL | (Lang.rtl() ? Gravity.LEFT : Gravity.RIGHT));
      if (Lang.rtl()) {
        checkParams.leftMargin = Screen.dp(12f);
      } else {
        checkParams.rightMargin = Screen.dp(12f);
      }
      checkView.setLayoutParams(checkParams);
      checkView.setVisibility(View.GONE);
      addView(checkView);
    } else {
      countView = null;
      checkView = null;
    }

    setWillNotDraw(false);
    Views.setClickable(this);
    if (floatingStyle) {
      setBackground(GlassMenuStyle.rowBackground(false));
    } else {
      RippleSupport.setSimpleWhiteBackground(this);
    }

    setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowHeight));
  }

  @Override
  protected void onSizeChanged (int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    if (floatingStyle && Lang.rtl() && w > 0) {
      int imageSize = Screen.dp(36f);
      int paddingTop = (h - imageSize) / 2;
      int paddingStart = Screen.dp(8f);
      int left = w - paddingStart - imageSize;
      receiver.setBounds(left, paddingTop, left + imageSize, paddingTop + imageSize);
      thumbRect.set(receiver.getLeft(), receiver.getTop(), receiver.getRight(), receiver.getBottom());
      thumbPath.reset();
      thumbPath.addRoundRect(thumbRect, thumbRadius, thumbRadius, Path.Direction.CW);
    }
  }

  public Media.GalleryBucket getBucket () {
    return bucket;
  }

  private static boolean isNeutralBlackTheme () {
    if (!Theme.isDark()) return false;
    int surface = Theme.getColor(ColorId.filling);
    return ((surface >> 16) & 255) == ((surface >> 8) & 255) && ((surface >> 8) & 255) == (surface & 255);
  }

  public void setBucket (Media.GalleryBucket bucket, boolean selected) {
    boolean changed = this.bucket == null || bucket == null || this.bucket.getId() != bucket.getId();
    if (changed) {
      this.bucket = bucket;
      String name = bucket != null ? bucket.getName() : null;
      if (TextUtils.isEmpty(name)) {
        name = Lang.getString(R.string.Gallery);
      }
      textView.setText(name);
      receiver.requestFile(bucket != null ? bucket.getPreviewImage() : null);
      if (countView != null) {
        int count = bucket != null ? bucket.size() : 0;
        countView.setText(count > 0 ? String.valueOf(count) : "");
        countView.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
      }
    }
    if (floatingStyle && (changed || this.selected != selected)) {
      this.selected = selected;
      boolean neutralBlack = isNeutralBlackTheme();
      int activeColor = neutralBlack ? android.graphics.Color.WHITE : Theme.getColor(ColorId.glassActive);
      if (neutralBlack) {
        setBackground(Theme.createSimpleSelectorRoundRectDrawable(Screen.dp(16f),
          selected ? ColorUtils.alphaColor(.18f, android.graphics.Color.WHITE) : android.graphics.Color.TRANSPARENT,
          ColorUtils.alphaColor(.16f, android.graphics.Color.WHITE), android.graphics.Color.WHITE));
      } else {
        setBackground(GlassMenuStyle.rowBackground(selected));
      }
      textView.setTextColor(selected ? activeColor : Theme.getColor(ColorId.glassText));
      if (countView != null) {
        countView.setTextColor(neutralBlack ? 0x9effffff : Theme.getColor(ColorId.glassTextSecondary));
      }
      if (checkView != null) {
        checkView.setColorFilter(activeColor);
        checkView.setVisibility(selected ? View.VISIBLE : View.GONE);
      }
    }
  }

  public void attach () {
    receiver.attach();
  }

  public void detach () {
    receiver.detach();
  }

  @Override
  protected void onDraw (Canvas c) {
    if (floatingStyle) {
      int save = c.save();
      c.clipPath(thumbPath);
      if (receiver.needPlaceholder()) {
        int placeholder = ColorUtils.alphaColor(.10f, Theme.getColor(ColorId.glassText));
        c.drawRoundRect(thumbRect, thumbRadius, thumbRadius, Paints.fillingPaint(placeholder));
      }
      receiver.draw(c);
      c.restoreToCount(save);
      return;
    }
    if (receiver.needPlaceholder()) {
      c.drawRect(receiver.getLeft(), receiver.getTop(), receiver.getRight(), receiver.getBottom(), Paints.getPlaceholderPaint());
    }
    receiver.draw(c);
  }

  @Override
  public void performDestroy () {
    receiver.requestFile(null);
  }
}
