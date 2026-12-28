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
 * File created on 27/08/2017
 */
package org.thunderdog.challegram.component.chat;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.data.TGMessage;
import org.thunderdog.challegram.loader.gif.GifReceiver;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.v.MessagesRecyclerView;
import org.thunderdog.challegram.widget.AttachDelegate;
import org.thunderdog.challegram.widget.CircleFrameLayout;

import me.vkryl.android.ViewUtils;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.lambda.Destroyable;

@TargetApi(Build.VERSION_CODES.JELLY_BEAN)
public class MessageViewGroup extends ViewGroup implements Destroyable, AttachDelegate, MessagesManager.MessageProvider {
  private static class MessageBackground extends Drawable {
    private final MessageView context;

    public MessageBackground (MessageView context) {
      this.context = context;
    }

    @Override
    public void draw (@NonNull Canvas c) {
      TGMessage msg = context.getMessage();
      if (msg != null) {
        msg.drawBackground(context, c);
      }
    }

    @Override
    public void setAlpha (@IntRange(from = 0, to = 255) int alpha) {

    }

    @Override
    public void setColorFilter (@Nullable ColorFilter colorFilter) {

    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity () {
      return PixelFormat.UNKNOWN;
    }
  }

  private MessageView messageView;
  private MessagesManager manager;
  private VideoPlayerView videoPlayerView;
  private MessageOverlayView overlayView;
  private android.graphics.Bitmap glassBitmap;
  private Canvas glassCanvas;
  private final android.graphics.Paint glassBitmapPaint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
  private final android.graphics.RectF glassBitmapDst = new android.graphics.RectF();
  private final Path videoGlassClip = new Path();
  private boolean glassBitmapDirty = true;
  private boolean glassContentInvalidated;
  private float glassBitmapTranslation;
  private static final long GLASS_CONTENT_REFRESH_MS = 50L;
  private long lastGlassBitmapTime;
  private final Runnable finishGlassContentRefresh = () -> {
    if (glassContentInvalidated && isAttachedToWindow()) {
      invalidate();
      ViewParent parent = getParent();
      if (parent instanceof MessagesRecyclerView) {
        ((MessagesRecyclerView) parent).invalidateBackdropFromChild(this);
      }
    }
  };

  public MessageViewGroup (Context context) {
    super(context);
    setLayoutParams(new RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
  }

  private void invalidateGlassBitmap () {
    glassBitmapDirty = true;
  }

  private void invalidateGlassContent () {
    if (glassBitmap == null) {
      glassBitmapDirty = true;
    } else {
      glassContentInvalidated = true;
    }
  }

  @Override public void invalidate () {
    invalidateGlassContent();
    super.invalidate();
  }

  @Override public void invalidate (Rect dirty) {
    invalidateGlassContent();
    super.invalidate(dirty);
  }

  @Override public void invalidate (int l, int t, int r, int b) {
    invalidateGlassContent();
    super.invalidate(l, t, r, b);
  }

  @Override public void onDescendantInvalidated (@NonNull View child, @NonNull View target) {
    invalidateGlassContent();
    super.onDescendantInvalidated(child, target);
  }

  @Override @SuppressWarnings("deprecation")
  public android.view.ViewParent invalidateChildInParent (int[] location, Rect dirty) {
    invalidateGlassContent();
    return super.invalidateChildInParent(location, dirty);
  }

  @Override protected void onSizeChanged (int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    invalidateGlassBitmap();
  }

  public void drawForGlass (Canvas canvas, boolean navigating) {
    if (messageView == null || messageView.getMessage() == null) return;
    if (canvas.isHardwareAccelerated()) {
      drawGlassContents(canvas);
      return;
    }
    int width = getMeasuredWidth();
    int height = getMeasuredHeight();
    if (width <= 0 || height <= 0) return;
    float scale = Math.min(1f, 120f / width);
    if (height * scale > 360f) scale = Math.max(1f / height, 360f / height);
    int targetW = Math.max(1, Math.round(width * scale));
    int targetH = Math.max(1, Math.round(height * scale));
    long now = android.os.SystemClock.uptimeMillis();
    boolean sizeChanged = glassBitmap == null || glassBitmap.getWidth() != targetW || glassBitmap.getHeight() != targetH;
    long remaining = GLASS_CONTENT_REFRESH_MS - (now - lastGlassBitmapTime);
    float currentTranslation = messageView.getMessage().getTranslation();
    boolean translationChanged = glassBitmap == null || glassBitmapTranslation != currentTranslation;
    boolean needRedraw = sizeChanged || glassBitmapDirty || translationChanged || (glassContentInvalidated && (navigating || remaining <= 0));
    if (!needRedraw && glassContentInvalidated) {
      // A quiet image load may be the final invalidation. Refresh once when the
      // row's capture budget opens, even if the user has stopped scrolling.
      removeCallbacks(finishGlassContentRefresh);
      postDelayed(finishGlassContentRefresh, remaining);
    }
    if (needRedraw) {
      removeCallbacks(finishGlassContentRefresh);
      if (sizeChanged) {
        glassBitmap = android.graphics.Bitmap.createBitmap(targetW, targetH, android.graphics.Bitmap.Config.ARGB_8888);
        glassCanvas = new Canvas(glassBitmap);
      } else {
        glassBitmap.eraseColor(0);
      }
      glassBitmapDirty = false;
      glassContentInvalidated = false;
      glassBitmapTranslation = currentTranslation;
      lastGlassBitmapTime = now;
      org.thunderdog.challegram.util.GlassRenderState.begin();
      try {
        int save = glassCanvas.save();
        glassCanvas.scale(targetW / (float) width, targetH / (float) height);
        drawGlassContents(glassCanvas);
        glassCanvas.restoreToCount(save);
      } finally {
        org.thunderdog.challegram.util.GlassRenderState.end();
      }
    }
    glassBitmapDst.set(0, 0, width, height);
    canvas.drawBitmap(glassBitmap, null, glassBitmapDst, glassBitmapPaint);
  }

  private void drawGlassContents (Canvas canvas) {
    messageView.getMessage().drawBackground(messageView, canvas);
    messageView.onDraw(canvas);
    if (!canvas.isHardwareAccelerated() && videoPlayerView != null && videoPlayerView.getVisibility() == VISIBLE &&
        videoPlayerView.getParent() == this && videoPlayerView.getAlpha() > 0f &&
        videoPlayerView.getWidth() > 0 && videoPlayerView.getHeight() > 0) {
      int save = canvas.save();
      float left = videoPlayerView.getX();
      float top = videoPlayerView.getY();
      videoGlassClip.reset();
      videoGlassClip.addOval(left, top, left + videoPlayerView.getWidth(), top + videoPlayerView.getHeight(), Path.Direction.CW);
      canvas.clipPath(videoGlassClip);
      canvas.translate(left, top);
      videoPlayerView.getMutedVideoView().drawForGlass(canvas);
      canvas.restoreToCount(save);
    }
    if (overlayView != null && overlayView.getParent() == this) overlayView.onDraw(canvas);
  }

  public MessageOverlayView getOverlayView () {
    return overlayView;
  }

  public void initWithView (MessageView messageView, MessagesManager manager, @Nullable ViewController<?> themeProvider) {
    this.messageView = messageView;
    messageView.setCustomMeasureDisabled(true);
    messageView.setParentMessageViewGroup(this);
    messageView.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    addView(messageView);

    this.manager = manager;

    ViewUtils.setBackground(this, new MessageBackground(messageView));

    videoPlayerView = new VideoPlayerView(getContext());
    ViewSupport.setHigherElevation(videoPlayerView, messageView, true);
    addView(videoPlayerView);

    overlayView = new MessageOverlayView(getContext()).setBoundView(messageView);
    overlayView.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    ViewSupport.setHigherElevation(overlayView, videoPlayerView, true);
    addView(overlayView);

    if (themeProvider != null) {
      themeProvider.addThemeInvalidateListener(overlayView);
    }
  }

  private float swipeTranslation;

  public void setSwipeTranslation (float dx) {
    if (this.swipeTranslation != dx) {
      this.swipeTranslation = dx;
      updateTranslation();
    }
  }

  private float selectableTranslation;

  public final void setSelectableTranslation (float dx) {
    if (this.selectableTranslation != dx && manager.useBubbles()) {
      this.selectableTranslation = dx;
      updateTranslation();
    }
  }

  private void updateTranslation () {
    float dx = swipeTranslation + selectableTranslation;
    videoPlayerView.setTranslationX(dx);
    TGMessage msg = messageView.getMessage();
    UI.getContext(getContext()).getRoundVideoController().onMessageTranslate(msg.getChatId(), msg.getId());
  }

  public ViewGroup getVideoPlayerView () {
    return videoPlayerView;
  }

  @Override
  public TGMessage getMessage () {
    return messageView.getMessage();
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    int width = MeasureSpec.getSize(widthMeasureSpec);
    if (width == 0) {
      measureChildren(widthMeasureSpec, heightMeasureSpec);
      return;
    }

    final TGMessage msg = messageView.getMessage();
    if (msg != null) {
      msg.buildLayout(width);
    }
    heightMeasureSpec = MeasureSpec.makeMeasureSpec(messageView.getCurrentHeight(), MeasureSpec.EXACTLY);
    setMeasuredDimension(widthMeasureSpec, heightMeasureSpec);

    final int childCount = getChildCount();
    for (int i = 0; i < childCount; i++) {
      View view = getChildAt(i);
      if (view == null) {
        continue;
      }
      LayoutParams params = view.getLayoutParams();
      final int futureWidth, futureHeight;
      switch (params.width) {
        case LayoutParams.MATCH_PARENT:
          futureWidth = getMeasuredWidth();
          break;
        case LayoutParams.WRAP_CONTENT:
          futureWidth = msg != null ? msg.getChildrenWidth() : 0;
          break;
        default:
          futureWidth = params.width;
          break;
      }
      switch (params.height) {
        case LayoutParams.MATCH_PARENT:
          futureHeight = getMeasuredHeight();
          break;
        case LayoutParams.WRAP_CONTENT:
          futureHeight = msg != null ? msg.getChildrenHeight() : 0;
          break;
        default:
          futureHeight = params.height;
          break;
      }
      final int viewWidth = view.getMeasuredWidth();
      final int viewHeight = view.getMeasuredHeight();
      view.measure(MeasureSpec.makeMeasureSpec(futureWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(futureHeight, MeasureSpec.EXACTLY));
      /*if (true || viewWidth != futureWidth || viewHeight != futureHeight || (futureWidth == 0 && futureHeight == 0)) {
      }*/
    }
  }

  private final Rect childrenBounds = new Rect();

  @Override
  protected void onLayout (boolean changed, int l, int t, int r, int b) {
    final int childCount = getChildCount();
    final TGMessage msg = messageView.getMessage();
    final int childrenLeft, childrenTop, childrenWidth, childrenHeight;

    if (msg != null) {
      childrenLeft = msg.getChildrenLeft();
      childrenTop = msg.getChildrenTop();
      childrenWidth = msg.getChildrenWidth();
      childrenHeight = msg.getChildrenHeight();
    } else {
      childrenLeft = childrenTop = childrenWidth = childrenHeight = 0;
    }

    for (int i = 0; i < childCount; i++) {
      View view = getChildAt(i);
      if (view == null) {
        continue;
      }
      LayoutParams params = view.getLayoutParams();
      int left = 0, top = 0;
      if (params.width == LayoutParams.WRAP_CONTENT) {
        left = childrenLeft;
      }
      if (params.height == LayoutParams.WRAP_CONTENT) {
        top = childrenTop;
      }

      final int viewWidth = view.getMeasuredWidth();
      int right = left + viewWidth;
      int bottom = top + view.getMeasuredHeight();

      view.layout(left, top, right, bottom);
      /*if (true || left != view.getLeft() || view.getTop() != top || view.getRight() != right || view.getBottom() != bottom) {
      }*/
    }

    if (childrenBounds.left != childrenLeft || childrenBounds.top != childrenTop || childrenBounds.right != childrenWidth || childrenBounds.bottom != childrenHeight) {
      childrenBounds.set(childrenLeft, childrenTop, childrenWidth, childrenHeight);
    }
  }

  public MessageView getMessageView () {
    return messageView;
  }

  @Override
  public void performDestroy () {
    glassBitmapDirty = true;
    glassContentInvalidated = false;
    glassCanvas = null;
    glassBitmap = null;
    messageView.performDestroy();
    videoPlayerView.performDestroy();
  }

  @Override
  public void attach () {
    messageView.onAttachedToRecyclerView();
    videoPlayerView.attach();
  }

  @Override
  public void detach () {
    glassBitmapDirty = true;
    glassContentInvalidated = false;
    glassCanvas = null;
    glassBitmap = null;
    messageView.onDetachedFromRecyclerView();
    videoPlayerView.detach();
  }

  public void setMessage (TGMessage message) {
    glassBitmapDirty = true;
    glassContentInvalidated = false;
    messageView.setMessage(message);
    overlayView.setMessage(message);
    videoPlayerView.setVisibility(TD.isSelfDestructTypeImmediately(message.getMessage()) ? GONE:  VISIBLE);
    requestVideo(message);

    if (getMeasuredHeight() != messageView.getCurrentHeight()) {
      requestLayout();
    }
  }

  private void requestVideo (TGMessage message) {
    videoPlayerView.requestFiles(message);
  }

  public void invalidateContent (TGMessage message) {
    glassBitmapDirty = true;
    glassContentInvalidated = false;
    requestVideo(message);
  }
}

// Video

class VideoPlayerView extends CircleFrameLayout implements Destroyable, AttachDelegate {
  private final MutedVideoView mutedVideoView;

  public VideoPlayerView (@NonNull Context context) {
    super(context);

    this.mutedVideoView = new MutedVideoView(context);
    this.mutedVideoView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    addView(mutedVideoView);

    setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
  }

  public MutedVideoView getMutedVideoView () {
    return mutedVideoView;
  }

  public void requestFiles (@Nullable TGMessage message) {
    if (message == null) {
      mutedVideoView.getReceiver().requestFile(null);
    } else {
      message.requestGif(mutedVideoView.getReceiver());
    }
  }

  @Override
  public void attach () {
    mutedVideoView.attach();
  }

  @Override
  public void detach () {
    mutedVideoView.detach();
  }

  @Override
  public void performDestroy () {
    mutedVideoView.performDestroy();
  }
}
class MutedVideoView extends View implements AttachDelegate, Destroyable {
  private final GifReceiver receiver;

  public MutedVideoView (Context context) {
    super(context);
    this.receiver = new GifReceiver(this);
  }

  public GifReceiver getReceiver () {
    return receiver;
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    receiver.setBounds(0, 0, getMeasuredWidth(), getMeasuredHeight());
  }

  void drawForGlass (Canvas c) {
    receiver.draw(c);
  }

  @Override
  protected void onDraw (Canvas c) {
    receiver.draw(c);
  }

  @Override
  public void attach () {
    receiver.attach();
  }

  @Override
  public void detach () {
    receiver.detach();
  }

  @Override
  public void performDestroy () {
    receiver.destroy();
  }
}