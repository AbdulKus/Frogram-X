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
 * File created on 17/08/2015 at 19:33
 */
package org.thunderdog.challegram.navigation;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.player.TGPlayerController;
import org.thunderdog.challegram.telegram.CallManager;
import org.thunderdog.challegram.telegram.TGLegacyAudioManager;
import org.thunderdog.challegram.telegram.TGLegacyManager;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibCache;
import org.thunderdog.challegram.telegram.TdlibContext;
import org.thunderdog.challegram.telegram.TdlibManager;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.DrawAlgorithms;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.ui.CallController;
import org.thunderdog.challegram.ui.GroupVoiceDialog;
import org.thunderdog.challegram.ui.PlaybackController;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.unsorted.Size;
import org.thunderdog.challegram.util.CounterPlaybackSpeedDrawableSet;
import org.thunderdog.challegram.util.GlassPalette;
import org.thunderdog.challegram.util.RateLimiter;
import org.thunderdog.challegram.util.text.Counter;
import org.thunderdog.challegram.util.text.Text;
import org.thunderdog.challegram.util.text.TextColorSet;
import org.thunderdog.challegram.util.text.TextColorSets;
import org.thunderdog.challegram.widget.ChatGlassDrawable;
import org.thunderdog.challegram.widget.GlassAdaptiveForeground;
import org.thunderdog.challegram.widget.GlassStyle;
import org.thunderdog.challegram.voip.GroupVoiceSession;
import org.thunderdog.challegram.voip.annotation.CallState;
import org.thunderdog.challegram.voip.gui.CallSettings;
import org.thunderdog.challegram.widget.PopupLayout;
import org.thunderdog.challegram.widget.ShadowView;

import java.util.concurrent.TimeUnit;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.util.ClickHelper;
import me.vkryl.core.BitwiseUtils;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.MathUtils;
import me.vkryl.core.StringUtils;
import me.vkryl.core.lambda.Destroyable;
import tgx.td.Td;

public class HeaderFilling extends Drawable implements TGLegacyAudioManager.PlayListener, FactorAnimator.Target, CallManager.CurrentCallListener, TdlibCache.CallStateChangeListener, Runnable, TGPlayerController.TrackChangeListener, TGPlayerController.TrackListener, ClickHelper.Delegate, Destroyable, TGLegacyManager.EmojiLoadListener {
  private HeaderView headerView; // Header that holds the filling
  private final @Nullable NavigationController navigationController;

  // Filling

  private int color;

  private int width, height;
  private float fillingBottom;
  private float shadowTop;

  // private Paint bgPaint;

  private boolean isOutlineBig;
  private boolean outlineBigForced;

  // Player

  private static final int SECTION_AUDIO = 1 << 1;
  private static final int SECTION_CALL = 1 << 2;

  private Tdlib playingMessageTdlib;
  private TdApi.Message playingMessage;

  private float fillFactor;

  private float hideFactor;
  private float showFactor;
  private boolean showOngoingBar;
  private int ongoingSections;

  private Drawable hangIcon, micIcon, forwardIcon;
  private final BoolAnimator speedIsActive;
  private final @Nullable Counter speedCounter;

  private int lastBarType;
  private int textLeft;
  private int playerTop, playerBottom;

  private boolean needOffsets;

  public void setNeedOffsets () {
    needOffsets = true;
  }

  private int getTopOffset () {
    return needOffsets ? headerView.getEffectiveTopOffset() : 0;
  }

  private final ClickHelper helper;

  public HeaderFilling (HeaderView parent, @Nullable NavigationController navigationController) {
    this.headerView = parent;
    this.navigationController = navigationController;

    if (headerView != null) {
      helper = new ClickHelper(this);
      helper.setNoSound(true);
    } else {
      helper = null;
    }

    this.fillFactor = 1f;

    this.micIcon = Drawables.get(parent.getResources(), R.drawable.baseline_mic_24);
    this.hangIcon = Drawables.get(parent.getResources(), R.drawable.baseline_call_end_24);
    this.forwardIcon = Drawables.get(parent.getResources(), R.drawable.baseline_fast_forward_24);
    this.speedIsActive = new BoolAnimator(0, (a, b, c, d) -> invalidate(), AnimatorUtils.DECELERATE_INTERPOLATOR, 180L);

    this.textLeft = Screen.dp(72f);

    if (navigationController != null) {
      this.speedCounter = new Counter.Builder()
        .noBackground()
        .allBold(true)
        .drawable(Drawables.get(R.drawable.baseline_playback_speed_x_5), 0, Gravity.LEFT)
        .setCustomTextPartBuilder(new CounterPlaybackSpeedDrawableSet())
        .textSize(13f)
        .colorSet(this::getSpeedCounterColor)
        .callback((a, b) -> invalidate())
        .build();

      TdlibManager.instance().player().addTrackChangeListener(this);
      initCallListeners();
      updateSpeedCounter(TdlibManager.instance().player().getSpeed(), false);
    } else {
      this.speedCounter = null;
    }
    TGLegacyManager.instance().addEmojiListener(this);
  }

  private void updateSpeedCounter (int speed, boolean animated) {
    if (speedCounter != null) {
      speedIsActive.setValue(speed != TGPlayerController.PLAY_SPEED_NORMAL, animated);
      speedCounter.setCount(speed, false, PlaybackSpeedLayout.getSpeedText(speed), animated);
    }
  }

  private int getSpeedCounterColor () {
    int base = ColorUtils.fromToArgb(Theme.getColor(drawingFloatingPlayer ? ColorId.glassIcon : ColorId.icon), Theme.getColor(drawingFloatingPlayer ? ColorId.glassActive : ColorId.iconActive), speedIsActive.getFloatValue());
    return tintPlayerIcon(base, getRightButtonCenter(width, 2, floatingSideInset()));
  }

  @Override
  public void onEmojiUpdated (boolean isPackSwitch) {
    invalidateOngoingBar();
  }

  @Override
  public void performDestroy () {
    TGLegacyManager.instance().removeEmojiListener(this);
    GroupVoiceSession.removeListener(groupCallChanged);
  }

  // Component stuff

  public int getExtraHeight () { // Called to get the extra height of the header
    return ShadowView.simpleBottomShadowHeight();
  }

  public void forceBigOutline (boolean isBig) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      if (outlineBigForced != isBig) {
        outlineBigForced = isBig;
        headerView.invalidateOutline();
      }
    }
  }

  public int getOutlineBottom () {
    return outlineBigForced ? Size.getHeaderPortraitSize() + Size.getMaximumHeaderSizeDifference() : isOutlineBig ? Math.min((int) fillingBottom, Size.getHeaderPortraitSize() + Size.getMaximumHeaderSizeDifference()) : Size.getHeaderPortraitSize();
  }

  public int getBottom () {
    return height + (int) (HeaderView.getPlayerSize() * showFactor);
  }

  public int getPlayerOffset () {
    return Math.round(HeaderView.getPlayerSize() * showFactor);
  }

  public int getVisiblePlayerOffset () {
    return Math.round(HeaderView.getPlayerSize() * showFactor * playerAllowance);
  }

  public int getPlayerBottom () {
    return playerBottom;
  }

  public boolean isGlassPageHeader () {
    ViewController<?> current = navigationController != null ? navigationController.getVisibleSurfaceOwner() : null;
    return current != null && current.usesGlassPageHeader();
  }

  public void setCollapsed (boolean collapsed) {
    if (collapsed) {
      if (showFactor != 0f) {
        hideFactor = 1f;
      }
      fillFactor = 0f;
    } else {
      hideFactor = 0f;
      fillFactor = 1f;
    }
    invalidate();
  }

  public void collapseFilling (float px) {
    boolean updated = false;
    if (showFactor != 0f || true) {
      if (px > playerBottom) {
        if (fillFactor != 1f || hideFactor != 0f) {
          fillFactor = 1f;
          hideFactor = 0f;
          updated = true;
        }
      } else {
        float x = px - playerTop;
        hideFactor = x <= 0 ? 1f : x >= HeaderView.getPlayerSize() ? 0f : 1f - (x / (float) HeaderView.getPlayerSize());

        if (px > fillingBottom) {
          fillFactor = 1f;
        } else {
          fillFactor = px / fillingBottom;
        }
        updated = true;
      }
    } else {
      if (px > fillingBottom) {
        if (fillFactor != 1f) {
          fillFactor = 1f;
          updated = true;
        }
      } else {
        fillFactor = px / fillingBottom;
        updated = true;
      }
    }
    if (updated) {
      invalidate();
    }
  }

  public void layout (int width, int height, float factor) { // Called during the layout
    this.width = width;
    trimText(lastTextPadding);
    layout(height, factor);
  }

  public void layout (int height, float factor) { // Called during the navigation animation
    height += getTopOffset();

    boolean heightChanged = this.height != height;
    this.height = height;

    if (showFactor != 0f) {
      layoutOngoingBar();
    } else {
      fillingBottom = shadowTop = playerBottom = height;
      playerTop = playerBottom - Size.getHeaderPlayerSize();
    }

    if (heightChanged) {
      UI.getContext(headerView.getContext()).getRoundVideoController().checkLayout();
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      if (isOutlineBig) {
        if (factor <= .5f) {
          isOutlineBig = false;
          headerView.invalidateOutline();
        } else if (factor == 1f) {
          headerView.invalidateOutline();
        }
      } else {
        if (factor > .5f) {
          isOutlineBig = true;
          headerView.invalidateOutline();
        } else if (factor == 0f) {
          headerView.invalidateOutline();
        }
      }
    }
  }

  public void layout () {
    layoutOngoingBar();
    if (navigationController != null) {
      navigationController.applyPlayerOffset(showFactor, (float) HeaderView.getPlayerSize() * showFactor);
    }
  }

  private float playerAllowance = 1f;

  public void setPlayerAllowance (float allowance) {
    if (this.playerAllowance != allowance) {
      this.playerAllowance = allowance;
      layout();
      invalidate();
      UI.getContext(headerView.getContext()).getRoundVideoController().checkLayout();
    }
  }

  private void layoutOngoingBar () {
    playerBottom = org.thunderdog.challegram.util.FloatingPlayerGeometry.barBottom(height, HeaderView.getPlayerSize(), showFactor, playerAllowance);
    playerTop = playerBottom - HeaderView.getPlayerSize();

    fillingBottom = height;
    shadowTop = Math.max(fillingBottom, playerBottom);
  }

  private float dropShadowAlpha = 1f;

  public void setShadowAlpha (float alpha) {
    if (this.dropShadowAlpha != alpha) {
      this.dropShadowAlpha = alpha;
      invalidate();
    }
  }

  public void setColor (int color) {
    this.color = color;
  }

  public int getColor () {
    return color;
  }

  private float radiusFactor;
  private int radiusColor;

  public void setRadiusFactor (float factor, int radiusColor) {
    this.radiusFactor = factor;
    this.radiusColor = radiusColor;
  }

  public void resetRadius () {
    this.radiusFactor = 0f;
    this.radiusColor = 0;
  }

  // Restoring the lost rect

  private boolean restoreRect;
  private float restorePixels;
  private int restoreColor;

  public void setRestorePixels (boolean restore, float pixels, int color) {
    this.restoreRect = restore;
    this.restorePixels = restore ? pixels : 0f;
    this.restoreColor = restore ? color : 0;
    invalidate();
  }

  public void restorePixels (float pixels) {
    if (this.restoreRect && this.restorePixels != pixels) {
      this.restorePixels = pixels;
      invalidate();
    }
  }

  // Drawing

  private boolean hasVisibleOngoingBar () {
    return hasVisibleOngoingBar(isFloatingPlayerContext());
  }

  private boolean hasVisibleOngoingBar (boolean floating) {
    return showFactor != 0f && hideFactor != 1f && (floating ? playerAllowance != 0f : dropShadowAlpha != 0f);
  }

  @Override
  public void draw (@NonNull Canvas c) {
    // Each page keeps its own surface throughout a navigation transition.
    if (headerView.drawFloatingHeaderTransition(c, width, (int) fillingBottom)) return;
    // Surface ownership is independent of legacy popup/reveal animation flags.
    // In particular, returning from the expanded player must not restore a second bar.
    ViewController<?> surfaceOwner = navigationController != null ? navigationController.getVisibleSurfaceOwner() : null;
    if (surfaceOwner != null && surfaceOwner.hasFloatingHeader() &&
        surfaceOwner.drawHeaderBackground(c, headerView, width, (int) fillingBottom, color)) {
      if (surfaceOwner.usesGlassPageHeader() && hasVisibleOngoingBar(true) && pagePlayerAlpha() > 0f) {
        int size = HeaderView.getPlayerSize();
        int offset = Screen.dp(org.thunderdog.challegram.widget.GlassStyle.PLAYER_OFFSET_DP);
        int top = org.thunderdog.challegram.util.FloatingPlayerGeometry.pagePlayerTop((int) fillingBottom, playerBottom, size, hideFactor, offset);
        int bottom = org.thunderdog.challegram.util.FloatingPlayerGeometry.pagePlayerBottom(playerBottom, size, hideFactor, offset);
        if (bottom > top) {
          int save = c.saveLayerAlpha(0, top, width, bottom, Math.round(255f * pagePlayerAlpha()));
          ChatGlassDrawable glass = surfaceOwner.drawGlassPagePlayer(c, width, top, bottom);
          int side = Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP);
          float radius = Screen.dp(18f);
          if (pagePlayerClip == null) pagePlayerClip = new Path();
          pagePlayerClip.reset();
          pagePlayerClip.addRoundRect(side, top, Math.max(side, width - side), bottom, radius, radius, Path.Direction.CW);
          c.clipPath(pagePlayerClip);
          c.translate(0, offset);
          try {
            int hide = (int) (size * hideFactor);
            drawFloatingPlayer(c, playerTop - hide, playerBottom - hide, glass, null, 0f);
          } finally {
            c.restoreToCount(save);
          }
        }
      }
      return;
    }
    if (restoreRect && restorePixels > 0) {
      if (Lang.rtl()) {
        c.drawRect(0, 0, restorePixels, fillingBottom, Paints.fillingPaint(restoreColor));
      } else {
        c.drawRect(width - restorePixels, 0, width, fillingBottom, Paints.fillingPaint(restoreColor));
      }
    }
    if (hasVisibleOngoingBar()) {
      drawOngoingBar(c);
    }
    if (surfaceOwner != null && surfaceOwner.hasFloatingHeader()) {
      return;
    }
    if (fillFactor == 1f && hideFactor == 0f) {
      c.drawRect(0f, 0f, width, fillingBottom, Paints.fillingPaint(color));
      if (radiusFactor != 0f && radiusColor != 0) {
        c.save();
        c.clipRect(0, 0, width, fillingBottom);
        float radius = (float) Math.sqrt(width * width + fillingBottom * fillingBottom) * .5f;
        float startX = Lang.rtl() ? Screen.dp(49f) / 2 - Screen.dp(3f) - Screen.dp(5f) : width - Screen.dp(49f) / 2 + Screen.dp(3f) + Screen.dp(5f);
        float endX = width / 2;
        float x = startX + (endX - startX) * radiusFactor;
        float y = headerView.getEffectiveTopOffset() + HeaderView.getSize(false) / 2 + Screen.dp(2f);
        c.drawCircle(x, y, radius * radiusFactor, Paints.fillingPaint(ColorUtils.alphaColor(.35f + .65f * radiusFactor, radiusColor)));
        // c.drawCircle(startX, y, Screen.dp(2f), Paints.fillingPaint(0xaaff0000));
        c.restore();
      }
      ShadowView.drawDropShadow(c, 0, width, (int) shadowTop, dropShadowAlpha);
    } else {
      if (fillFactor == 1f) {
        c.drawRect(0f, 0f, width, fillingBottom, Paints.fillingPaint(color));
      } else {
        c.drawRect(0f, 0f, width, fillingBottom * fillFactor, Paints.fillingPaint(color));
      }
    }
    if (navigationController != null) {
      ViewController<?> current = navigationController.getVisibleSurfaceOwner();
      if (current != null) {
        current.drawTransform(c, width, (int) fillingBottom);
      }
    }
    /*if (needStatusBar) {
      final int offset = getTopOffset();
      if (navigationController == null && offset > 0) {
        c.drawRect(0, 0, width, offset, Paints.fillingPaint(Theme.getColor(ColorId.statusBar)));
      }
    }*/
  }

  private void invalidate () {
    // invalidateSelf();
    headerView.invalidate();
    if (navigationController != null) navigationController.invalidateFloatingPlayers();
  }

  private void invalidateOngoingBar () {
    // invalidateSelf();
    int bottomOffset = isGlassPageHeader() ? Screen.dp(org.thunderdog.challegram.widget.GlassStyle.PLAYER_OFFSET_DP) : 0;
    headerView.invalidate(0, playerTop, width, playerBottom + bottomOffset);
    if (navigationController != null) navigationController.invalidateFloatingPlayers();
  }

  private float pagePlayerAlpha () {
    return org.thunderdog.challegram.util.FloatingPlayerGeometry.pagePlayerAlpha((int) fillingBottom, playerBottom, HeaderView.getPlayerSize(), hideFactor);
  }

  void preparePagePlayerScene (GlassNavigationTransition.Scene scene, org.thunderdog.challegram.widget.GlassPageHeader surface, int width, int headerBottom) {
    if (!hasVisibleOngoingBar(true)) return;
    int size = HeaderView.getPlayerSize();
    int bottom = org.thunderdog.challegram.util.FloatingPlayerGeometry.barBottom(headerBottom, size, showFactor, playerAllowance);
    float alpha = org.thunderdog.challegram.util.FloatingPlayerGeometry.pagePlayerAlpha(headerBottom, bottom, size, hideFactor);
    if (alpha <= 0f) return;
    int offset = Screen.dp(org.thunderdog.challegram.widget.GlassStyle.PLAYER_OFFSET_DP);
    int top = org.thunderdog.challegram.util.FloatingPlayerGeometry.pagePlayerTop(headerBottom, bottom, size, hideFactor, offset);
    bottom = org.thunderdog.challegram.util.FloatingPlayerGeometry.pagePlayerBottom(bottom, size, hideFactor, offset);
    scene.headerPlayer(surface.layoutPlayer(width, top, bottom), top, bottom, alpha);
  }

  private Path pagePlayerClip;
  private boolean drawingFloatingPlayer;
  private boolean handlingFloatingPlayerTouch;

  private int floatingSideInset () {
    return drawingFloatingPlayer || handlingFloatingPlayerTouch ? Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP) : 0;
  }

  private boolean isFloatingPlayerContext () {
    if (handlingFloatingPlayerTouch) return true;
    ViewController<?> current = navigationController != null ? navigationController.getVisibleSurfaceOwner() : null;
    return current != null && current.usesGlassPageHeader();
  }

  private ChatGlassDrawable playerGlass, incomingPlayerGlass;
  private float playerGlassTransition;
  private int playerTitleColor, playerSubtitleColor;
  private final TextColorSet playerTitleColors = () -> playerTitleColor;
  private final TextColorSet playerSubtitleColors = () -> playerSubtitleColor;

  public void drawFloatingPlayer (Canvas canvas, int surfaceHeight, ChatGlassDrawable glass) {
    drawFloatingPlayer(canvas, surfaceHeight, glass, null, 0f);
  }

  void drawFloatingPlayer (Canvas canvas, int surfaceHeight, ChatGlassDrawable glass, ChatGlassDrawable incoming, float transition) {
    if (hasVisibleOngoingBar(true)) {
      drawFloatingPlayer(canvas, 0, surfaceHeight, glass, incoming, transition);
    }
  }

  private void drawFloatingPlayer (Canvas canvas, int top, int bottom, ChatGlassDrawable glass, ChatGlassDrawable incoming, float transition) {
    drawingFloatingPlayer = true;
    playerGlass = glass;
    incomingPlayerGlass = incoming;
    playerGlassTransition = transition;
    try {
      drawOngoingBar(canvas, top, bottom);
    } finally {
      drawingFloatingPlayer = false;
      playerGlass = incomingPlayerGlass = null;
    }
  }

  private static float playerInkFactor (ChatGlassDrawable glass, int left, int right) {
    if (glass == null) return 0f;
    Rect bounds = glass.getBounds();
    int inset = bounds.height() / 4;
    return GlassPalette.darkForegroundFactor(glass.sampleBlendedLuminance(left, bounds.top + inset, right, bounds.bottom - inset));
  }

  private int tintPlayerInk (int base, int bright, int left, int right) {
    if (playerGlass == null || !Theme.isDark()) return base;
    float factor = playerInkFactor(playerGlass, left, right);
    if (incomingPlayerGlass != null && incomingPlayerGlass != playerGlass) {
      factor += (playerInkFactor(incomingPlayerGlass, left, right) - factor) * playerGlassTransition;
    }
    return ColorUtils.fromToArgb(base, bright, factor);
  }

  private int tintPlayerIcon (int base, int center) {
    int radius = Screen.dp(SIZE / 2f);
    return tintPlayerInk(base, GlassAdaptiveForeground.BRIGHT_INK, center - radius, center + radius);
  }

  public boolean onFloatingPlayerTouch (MotionEvent event, int surfaceHeight) {
    if (event.getActionMasked() == MotionEvent.ACTION_DOWN &&
        (!hasVisibleOngoingBar(true) || event.getX() < Screen.dp(8f) || event.getX() > width - Screen.dp(8f) ||
         event.getY() < 0 || event.getY() > surfaceHeight)) return false;
    MotionEvent translated = MotionEvent.obtain(event);
    translated.offsetLocation(0, (playerTop + playerBottom - surfaceHeight) / 2f);
    handlingFloatingPlayerTouch = true;
    try {
      return helper != null && helper.onTouchEvent(headerView, translated);
    } finally {
      handlingFloatingPlayerTouch = false;
      translated.recycle();
    }
  }

  private boolean isCurrentSection (int section) {
    return (ongoingSections & section) != 0 || (!showOngoingBar && lastBarType == section);
  }

  private boolean canBuildSection (int section) {
    int flags = this.ongoingSections & ~section;
    return section > flags;
  }

  private void drawOngoingBar (Canvas c) {
    int hide = (int) ((float) HeaderView.getPlayerSize() * hideFactor);
    drawOngoingBar(c, this.playerTop - hide, this.playerBottom - hide);
  }

  private void drawOngoingBar (Canvas c, int playerTop, int playerBottom) {
    float rectWidth;

    if (!drawingFloatingPlayer && restoreRect && restorePixels > 0) {
      rectWidth = width - restorePixels;
    } else {
      rectWidth = width;
    }

    if (isCurrentSection(SECTION_CALL)) {
      drawOngoingCall(c, playerTop, rectWidth, playerBottom);
    } else if (isCurrentSection(SECTION_AUDIO)) {
      drawOngoingAudio(c, playerTop, rectWidth, playerBottom);
    }
  }

  // Audio (new)

  private Tdlib currentTrackTdlib;
  private TdApi.Message currentTrack;

  @Override
  public void onTrackChanged (Tdlib tdlib, @Nullable TdApi.Message newTrack, int fileId, int state, float progress, boolean byUser) {
    boolean changedTrack = false;
    if (currentTrackTdlib != tdlib || currentTrack != newTrack) {
      if (currentTrack != null) {
        TdlibManager.instance().player().removeTrackListener(currentTrackTdlib, currentTrack, this);
      }
      currentTrack = newTrack;
      currentTrackTdlib = tdlib;
      changedTrack = true;
    }
    boolean isPlaying = state == TGPlayerController.STATE_PLAYING;
    TdApi.Message newMessage = newTrack != null && state != TGPlayerController.STATE_NONE ? newTrack : null;
    boolean updatePlay;
    if (this.playingMessageTdlib != tdlib || this.playingMessage != newMessage) {
      this.playingMessageTdlib = tdlib;
      this.playingMessage = newMessage;
      boolean show = newMessage != null;
      setShowOngoingSection(SECTION_AUDIO, show, true, false);
      updatePlay = show;
    } else {
      updatePlay = newTrack != null && TGPlayerController.compareTracks(newTrack, playingMessage);
    }
    if (updatePlay) {
      setIsPlaying(isPlaying, hasVisibleOngoingBar());
      if (changedTrack) {
        TdlibManager.instance().player().addTrackListener(tdlib, newTrack, this);
      }
    }
  }

  @Override
  public void onPlaybackSpeedChanged (int newSpeed) {
    UI.execute(() -> updateSpeedCounter(newSpeed, true));
  }

  @Override
  public void onTrackStateChanged (Tdlib tdlib, long chatId, long messageId, int fileId, int state) { }

  @Override
  public void onTrackPlayProgress (Tdlib tdlib, long chatId, long messageId, int fileId, float progress, long playPosition, long playDuration, boolean isBuffering) {
    if (currentTrack != null && !Td.isVideoNote(currentTrack.content)) {
      setSeekFactor(progress);
    }
  }

  // Audio

  public boolean playPause () {
    if (playingMessage != null) {
      TdlibManager.instance().player().playPauseMessage(playingMessageTdlib, playingMessage, null);
      return true;
    }
    return false;
  }

  public void openPlayer () {
    if (navigationController == null || playingMessageTdlib == null || playingMessage == null) {
      return;
    }
    if (!Td.isAudio(playingMessage.content)) {
      if (playingMessage.chatId == 0 || playingMessage.id == 0) {
        return;
      }

      final BaseActivity context = UI.getContext(navigationController.getContext());

      if (TD.isScheduled(playingMessage)) {
        playingMessageTdlib.ui().openScheduledMessage(new TdlibContext(context, playingMessageTdlib), playingMessage);
      } else {
        playingMessageTdlib.ui().openMessage(new TdlibContext(context, playingMessageTdlib), playingMessage, null);
      }

      return;
    }
    PlaybackController c = new PlaybackController(navigationController.getContext(), playingMessageTdlib);
    if (c.prepare() != -1) {
      navigationController.navigateTo(c);
    }
  }

  @Override
  public void onPlayPause (int fileId, boolean isPlaying, boolean isUpdate) {
    setIsPlaying(isPlaying, true);
  }

  @Override
  public boolean needPlayProgress (int fileId) {
    return true;
  }

  @Override
  public void onPlayProgress (int fileId, float progress, boolean isUpdate) {
    setSeekFactor(progress);
  }

  private float seekFactor;

  public void setSeekFactor (float seekFactor) { // 0f -> 1f length of the player seek
    if (this.seekFactor != seekFactor) {
      final int oldWidth = (int) ((float) width * this.seekFactor);
      this.seekFactor = seekFactor;
      final int newWidth = (int) ((float) width * seekFactor);
      if (oldWidth != newWidth) {
        invalidateOngoingBar();
      }
    }
  }

  private boolean isAudioPlaying;

  private static String buildPrivateTitle (Tdlib tdlib, TdApi.Message message) {
    String title;
    if (tdlib.isSelfSender(message)) {
      title = Lang.getString(R.string.FromYou);
    } else {
      title = tdlib.messageAuthor(message);
      if (StringUtils.isEmpty(title)) {
        title = Lang.getString(Td.isVideoNote(message.content) ? R.string.AttachRound : R.string.AttachAudio);
      }
    }
    return title;
  }

  private void buildAudio () {
    if (playPausePath == null) {
      playPausePath = new Path();
    }

    this.seekFactor = 0f;
    String title, subtitle;
    String fileName = null;
    boolean isVoice = false;

    if (playingMessage.content.getConstructor() != TdApi.MessageAudio.CONSTRUCTOR) {
      title = buildPrivateTitle(playingMessageTdlib, playingMessage);
      subtitle = TD.isScheduled(playingMessage) ? Lang.getString(R.string.ScheduledMessage) : playingMessage.date != 0 ? Lang.getRelativeTimestamp(playingMessage.date, TimeUnit.SECONDS, true, 5) : null; // TODO update
      isVoice = playingMessage.content.getConstructor() == TdApi.MessageVoiceNote.CONSTRUCTOR;
    } else {
      TdApi.Audio audio = ((TdApi.MessageAudio) playingMessage.content).audio;
      title = TD.getTitle(audio);
      subtitle = TD.getSubtitle(audio);
      fileName = audio.fileName;
    }

    if (title != null) {
      title = title.trim();
    }
    if (subtitle != null) {
      subtitle = subtitle.trim();
    }
    if (title != null && subtitle != null && title.length() > 0 && subtitle.length() > 0) {
      subtitle = isVoice && !TD.isScheduled(playingMessage) ? " " + subtitle : " — " + subtitle;
    }

    if (StringUtils.isEmpty(subtitle) && StringUtils.isEmpty(title) && fileName != null) {
      subtitle = fileName.trim();
    }

    setText(StringUtils.isEmpty(title) ? null : title, StringUtils.isEmpty(subtitle) ? null : subtitle, Screen.dp(67 + (SIZE + GAP) * 3 + OFFSET));
  }

  private void drawOngoingAudio (Canvas c, int playerTop, float rectWidth, int playerBottom) {
    if (!drawingFloatingPlayer && restoreRect && restorePixels > 0) {
      c.drawRect(rectWidth, playerTop, width, playerBottom, Paints.fillingPaint(Theme.fillingColor()));
    }

    final float barAlpha = drawingFloatingPlayer ? 1f : dropShadowAlpha;
    final int playerFillingColor = ColorUtils.alphaColor(barAlpha, Theme.fillingColor());
    final int sideInset = floatingSideInset();

    if (!drawingFloatingPlayer) c.drawRect(0, playerTop, rectWidth, playerBottom, Paints.fillingPaint(playerFillingColor));
    if (seekFactor != 0f) {
      int barLeft = sideInset;
      int barRight = Math.max(barLeft, barLeft + (int) ((width - sideInset * 2) * seekFactor));
      c.drawRect(barLeft, playerBottom - (Screen.dp(1f) + 1), barRight, playerBottom, Paints.fillingPaint(ColorUtils.alphaColor(barAlpha, Theme.getColor(ColorId.headerBarCallActive))));
    }

    if (speedCounter != null) {
      speedCounter.draw(c, getRightButtonCenter(width, 2, sideInset), (playerBottom + playerTop) / 2f, Gravity.CENTER, 1f);
    }

    TdApi.File file = TD.getFile(playingMessage);
    int iconColor = Theme.getColor(drawingFloatingPlayer ? ColorId.glassIcon : ColorId.icon);
    DrawAlgorithms.drawPlayPause(c, getRightButtonCenter(width, 0, sideInset), playerBottom - Size.getHeaderPlayerSize() / 2, Screen.dp(12f), playPausePath, playPauseDrawFactor, playPauseDrawFactor = playPauseFactor, file != null ? TD.getFileProgress(file) : 1f, ColorUtils.alphaColor(barAlpha, tintPlayerIcon(iconColor, getRightButtonCenter(width, 0, sideInset))));

    Drawables.draw(c, forwardIcon, getRightButtonLeft(width, 1, sideInset), playerBottom - Size.getHeaderPlayerSize() / 2 - forwardIcon.getMinimumHeight() / 2, !drawingFloatingPlayer && barAlpha == 1f ? Paints.getIconGrayPorterDuffPaint() : Paints.getPorterDuffPaint(ColorUtils.alphaColor(barAlpha, tintPlayerIcon(iconColor, getRightButtonCenter(width, 1, sideInset)))));
    drawCloseIcon(c, playerTop, playerBottom, iconColor);

    drawOngoingText(c, playerTop, rectWidth, playerBottom, Screen.dp(drawingFloatingPlayer ? FLOATING_AUDIO_TEXT_START_DP : 67f), null, 1f, 1f);
  }

  private void drawCloseIcon (Canvas c, int playerTop, int playerBottom, int iconColor) {
    float barAlpha = drawingFloatingPlayer ? 1f : dropShadowAlpha;
    int center = floatingSideInset() + Screen.dp(GlassStyle.HEADER_BUTTON_CENTER_DP);
    DrawAlgorithms.drawMark(c, center, playerTop + (playerBottom - playerTop) / 2, 1f, Screen.dp(9f), Paints.getProgressPaint(ColorUtils.alphaColor(barAlpha, tintPlayerIcon(iconColor, center)), Screen.dp(2f)));
  }

  // Ongoing bar text

  private String title, subtitle;
  private Text trimmedTitle, trimmedSubtitle;

  private void setText (String title, String text, int textPadding) {
    boolean changed = lastTextPadding != 0 && lastTextPadding != textPadding;
    if (!StringUtils.equalsOrBothEmpty(this.title, title)) {
      this.title = title;
      changed = true;
    }
    if (!StringUtils.equalsOrBothEmpty(this.subtitle, text)) {
      this.subtitle = text;
      changed = true;
    }
    if (changed) {
      trimText(textPadding);
    }
  }

  private int lastTextPadding;

  private void trimText (int textPadding) {
    this.lastTextPadding = textPadding;
    trimTitle(textPadding);
    trimSubtitle(textPadding);
  }

  private void trimTitle (int padding) {
    if (width != 0) {
      final int availWidth = width - padding;
      this.trimmedTitle = !StringUtils.isEmpty(title) && availWidth > 0 ? new Text.Builder(title, availWidth, Paints.getTitleStyleProvider(), TextColorSets.Regular.NORMAL).singleLine().allBold().build() : null;
    }
  }

  private int getTitleWidth () {
    return (trimmedTitle != null ? trimmedTitle.getWidth() : 0);
  }

  private void trimSubtitle (int textPadding) {
    if (width != 0) {
      final int availWidth = width - textPadding - getTitleWidth();
      this.trimmedSubtitle = !StringUtils.isEmpty(subtitle) && availWidth > Screen.dp(16) ? new Text.Builder(subtitle, availWidth, Paints.getTitleStyleProvider(), TextColorSets.Regular.LIGHT).singleLine().build() : null;
    }
  }

  private void drawOngoingText (Canvas c, int playerTop, float rectWidth, int playerBottom, int textLeft, TextColorSet theme, float titleAlpha, float textAlpha) {
    final float barAlpha = drawingFloatingPlayer ? 1f : dropShadowAlpha;
    int textTop = Screen.dp(9f);
    int save = -1;
    int rightLimit = width;
    TextColorSet titleColors = theme, subtitleColors = theme;
    if (drawingFloatingPlayer) {
      int sideInset = floatingSideInset();
      rightLimit = isCurrentSection(SECTION_CALL)
        ? width - Screen.dp(12f) - sideInset - micIcon.getMinimumWidth() - Screen.dp(6f)
        : getRightButtonLeft(width, 2, sideInset) - Screen.dp(6f);
      if (rightLimit <= textLeft) return;
      save = c.save();
      c.clipRect(textLeft, playerTop, rightLimit, playerBottom);
      if (theme == null) {
        int subtitleLeft = textLeft + getTitleWidth();
        if (trimmedTitle != null) {
          playerTitleColor = tintPlayerInk(Theme.getColor(ColorId.glassText), GlassAdaptiveForeground.BRIGHT_INK, textLeft, Math.min(subtitleLeft, rightLimit));
        }
        if (trimmedSubtitle != null && subtitleLeft < rightLimit) {
          playerSubtitleColor = tintPlayerInk(Theme.getColor(ColorId.glassTextSecondary), GlassAdaptiveForeground.BRIGHT_INK_SECONDARY, subtitleLeft, Math.min(subtitleLeft + trimmedSubtitle.getWidth(), rightLimit));
        }
        titleColors = playerTitleColors;
        subtitleColors = playerSubtitleColors;
      }
    }
    if (trimmedTitle != null) {
      trimmedTitle.draw(c, textLeft, playerTop + textTop, titleColors, titleAlpha * barAlpha);
    }
    if (trimmedSubtitle != null && textLeft + getTitleWidth() < rightLimit) {
      trimmedSubtitle.draw(c, textLeft + getTitleWidth(), playerTop + textTop, subtitleColors, textAlpha * barAlpha);
    }
    if (save != -1) {
      c.restoreToCount(save);
    }
  }

  // Audio play state

  private static final int ANIMATOR_PLAY_ID = 1;
  private FactorAnimator playAnimator;
  private Path playPausePath;
  private float playPauseFactor, playPauseDrawFactor = -1;

  public void setIsPlaying (boolean isPlaying, final boolean animated) {
    if (this.isAudioPlaying != isPlaying) {
      this.isAudioPlaying = isPlaying;
      final float toFactor = isPlaying ? 1f : 0f;
      if (animated) {
        if (playAnimator == null) {
          playAnimator = new FactorAnimator(ANIMATOR_PLAY_ID, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 160l, this.playPauseFactor);
        }
        playAnimator.animateTo(toFactor);
      } else {
        if (playAnimator != null) {
          playAnimator.forceFactor(toFactor);
        }
        setPlayPauseFactor(toFactor);
      }
    }
  }

  private void setPlayPauseFactor (float playPauseFactor) {
    if (this.playPauseFactor != playPauseFactor) {
      this.playPauseFactor = playPauseFactor;
      invalidateOngoingBar();
    }
  }

  public void setSeekAnimated (float seekTo, int duration) {
    setSeekFactor(seekTo);
  }

  // Calls

  private Tdlib callTdlib;
  private TdApi.Call call;
  private final Runnable groupCallChanged = () -> {
    if (call == null) {
      setShowOngoingSection(SECTION_CALL, GroupVoiceSession.current() != null, true, false);
    }
  };

  private int getCallId () {
    return call != null ? call.id : 0;
  }

  private void initCallListeners () {
    TdlibManager.instance().calls().addCurrentCallListener(this);
    GroupVoiceSession.addListener(groupCallChanged);
    setCall(TdlibManager.instance().calls().getCurrentCallTdlib(), TdlibManager.instance().calls().getCurrentCall(), true);
  }

  @Override
  public void onCurrentCallChanged (final Tdlib tdlib, @Nullable final TdApi.Call call) {
    UI.post(() -> setCall(tdlib, call, false));
  }

  @Override
  public void onCallUpdated (final TdApi.Call call) {
    if (getCallId() == call.id) {
      updateCall(call);
    }
  }

  @Override
  public void onCallStateChanged (final int callId, final int newState) {
    if (getCallId() == callId && newState == CallState.ESTABLISHED) {
      buildCall();
      invalidateOngoingBar();
    }
  }

  @Override
  public void onCallBarsCountChanged (int callId, int barsCount) { }

  @Override
  public void onCallSettingsChanged (final int callId, final CallSettings settings) {
    if (getCallId() == callId) {
      setCallMuted(settings.isMicMuted(), isOngoingBarVisible());
    }
  }

  private TdApi.CallState previousCallState;

  private void updateCall (TdApi.Call call) {
    this.previousCallState = this.call != null ? this.call.state : null;
    this.call = call;
    buildCall();
    invalidateOngoingBar();
  }

  private void buildCall () {
    if (call == null) {
      GroupVoiceSession group = GroupVoiceSession.current();
      if (group != null) {
        setText(Lang.getString(R.string.FrogramGroupCall), "  " + group.status, textLeft * 2);
        setCallActive(true, true, null);
        setCallIncoming(false, isOngoingBarVisible());
        setCallMuted(group.muted, isOngoingBarVisible());
        setCallFlashing(false);
      }
      return;
    }
    TdApi.User user = callTdlib.cache().user(call.userId);
    String callState;
    if (previousCallState != null && call.state.getConstructor() == TdApi.CallStateHangingUp.CONSTRUCTOR) {
      callState = TD.getCallState2(call, previousCallState, TdlibManager.instance().calls().getCallDuration(callTdlib, call.id), true);
    } else {
      callState = TD.getCallState(call, TdlibManager.instance().calls().getCallDuration(callTdlib, call.id), true);
    }
    setText(TD.getUserName(user), "  " + callState, textLeft * 2);
    if (!TD.isFinished(call)) {
      CallSettings settings = callTdlib.cache().getCallSettings(call.id);
      setCallMuted(settings != null && settings.isMicMuted(), isOngoingBarVisible());
    }
    setCallActive(!TD.isFinished(call), true, call != null ? call.state : null);
    setCallIncoming(!TD.isFinished(call) && !call.isOutgoing && call.state.getConstructor() == TdApi.CallStatePending.CONSTRUCTOR, isOngoingBarVisible());
    setCallFlashing(TD.getCallNeedsFlashing(call));
    updateCallLooping();
  }

  private void setCall (@Nullable Tdlib tdlib, @Nullable TdApi.Call call, final boolean force) {
    if (this.call != null) {
      this.callTdlib.cache().unsubscribeFromCallUpdates(this.call.id, this);
    }
    final Tdlib oldTdlib = this.callTdlib;
    final TdApi.Call oldCall = this.call;
    if (call != null) {
      this.call = call;
      this.callTdlib = tdlib;
      tdlib.cache().subscribeToCallUpdates(call.id, this);
    }
    if (call != null || oldCall == null || force) {
      this.call = call;
      setShowOngoingSection(SECTION_CALL, call != null || GroupVoiceSession.current() != null, false, force);
    } else {
      UI.post(() -> {
        if (HeaderFilling.this.callTdlib != null && HeaderFilling.this.callTdlib.id() == oldTdlib.id() &&
          HeaderFilling.this.call != null && oldCall.id == HeaderFilling.this.call.id) {
          HeaderFilling.this.call = null;
          HeaderFilling.this.callTdlib = null;
          groupCallChanged.run();
        }
      }, isOngoingBarVisible() ? 2000 : 0);
    }
  }

  private void updateCallLooping () {
    setCallIsLooping(call != null && call.state.getConstructor() == TdApi.CallStateReady.CONSTRUCTOR);
  }

  private boolean isCallLooping;

  private void setCallIsLooping (boolean isLooping) {
    if (this.isCallLooping != isLooping) {
      this.isCallLooping = isLooping;
      if (isLooping) {
        UI.post(this);
      } else {
        UI.removePendingRunnable(this);
      }
    }
  }

  @Override
  public void run () {
    if (call != null) {
      buildCall();
      invalidateOngoingBar();
      if (isCallLooping) {
        UI.post(this, getTimeTillNextUpdate());
      }
    }
  }

  private long getTimeTillNextUpdate () {
    return TdlibManager.instance().calls().getTimeTillNextCallDurationUpdate(callTdlib, call.id);
  }

  private boolean isCallActive;
  private static final int ANIMATOR_CALL_ACTIVE_ID = 4;
  private FactorAnimator callActiveAnimator;
  private float callActiveFactor;

  private void setCallActive (boolean isActive, boolean animated, TdApi.CallState state) {
    if (this.isCallActive != isActive) {
      this.isCallActive = isActive;
      final float toFactor = isActive ? 1f : 0f;
      if (animated) {
        if (callActiveAnimator == null) {
          callActiveAnimator = new FactorAnimator(ANIMATOR_CALL_ACTIVE_ID, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180l, this.callActiveFactor);
        }
        callActiveAnimator.animateTo(toFactor);
      } else {
        if (callActiveAnimator != null) {
          callActiveAnimator.forceFactor(toFactor);
        }
        setCallActiveFactor(callActiveFactor);
      }
    }
  }

  private void setCallActiveFactor (float factor) {
    if (this.callActiveFactor != factor) {
      this.callActiveFactor = factor;
      invalidateOngoingBar();
    }
  }

  private boolean isCallPendingIncoming;
  private static final int ANIMATOR_CALL_INCOMING_ID = 5;
  private FactorAnimator callIncomingAnimator;
  private float callIncomingFactor;

  private void setCallIncoming (boolean isIncoming, boolean animated) {
    if (this.isCallPendingIncoming != isIncoming) {
      this.isCallPendingIncoming = isIncoming;
      final float toFactor = isIncoming ? 1f : 0f;
      if (animated) {
        if (callIncomingAnimator == null) {
          callIncomingAnimator = new FactorAnimator(ANIMATOR_CALL_INCOMING_ID, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180l, this.callIncomingFactor);
        }
        callIncomingAnimator.animateTo(toFactor);
      } else {
        if (callIncomingAnimator != null) {
          callIncomingAnimator.forceFactor(toFactor);
        }
        setCallIncomingFactor(toFactor);
      }
    }
  }

  private void setCallIncomingFactor (float factor) {
    if (this.callIncomingFactor != factor) {
      this.callIncomingFactor = factor;
      invalidateOngoingBar();
    }
  }

  private boolean isCallFlashing;
  private static final int ANIMATOR_CALL_FLASH_ID = 6;
  private FactorAnimator callFlashAnimator;
  private float callFlashFactor;

  private void setCallFlashing (boolean isCallFlashing) {
    if (this.isCallFlashing != isCallFlashing) {
      this.isCallFlashing = isCallFlashing;
      if (isCallFlashing) {
        if (callFlashAnimator == null) {
          callFlashAnimator = new FactorAnimator(ANIMATOR_CALL_FLASH_ID, this, AnimatorUtils.DECELERATE_INTERPOLATOR, CallController.CALL_FLASH_DURATION);
          callFlashAnimator.setStartDelay(CallController.CALL_FLASH_DELAY);
        }
        if (!callFlashAnimator.isAnimating()) {
          callFlashAnimator.forceFactor(0f);
          callFlashAnimator.animateTo(1f);
        }
      } else {
        flashCallBar.cancelIfScheduled();
        if (callFlashAnimator != null && callFlashAnimator.getFactor() == 0f) {
          callFlashAnimator.forceFactor(0f);
        }
      }
    }
  }

  private void setCallFlashFactor (float flashFactor) {
    if (this.callFlashFactor != flashFactor) {
      this.callFlashFactor = flashFactor;
      invalidateOngoingBar();
    }
  }

  private static final int ANIMATOR_CALL_MUTE_ID = 2;

  private boolean isCallMuted;
  private FactorAnimator callMuteAnimator;
  private float callMuteFactor;

  private void setCallMuted (boolean isCallMuted, boolean animated) {
    if (this.isCallMuted != isCallMuted) {
      this.isCallMuted = isCallMuted;
      final float toFactor = isCallMuted ? 1f : 0f;
      if (animated) {
        if (callMuteAnimator == null) {
          callMuteAnimator = new FactorAnimator(ANIMATOR_CALL_MUTE_ID, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180l, this.callMuteFactor);
        }
        callMuteAnimator.animateTo(toFactor);
      } else {
        if (callMuteAnimator != null) {
          callMuteAnimator.forceFactor(toFactor);
        }
        setCallMuteFactor(toFactor);
      }
    }
  }

  private void setCallMuteFactor (float factor) {
    if (this.callMuteFactor != factor) {
      this.callMuteFactor = factor;
      invalidateOngoingBar();
    }
  }

  private void toggleCallMute () {
    if (call != null) {
      CallSettings settings = callTdlib.cache().getCallSettings(call.id);
      if (settings == null) {
        settings = new CallSettings(callTdlib, call.id);
      }
      setCallMuted(!settings.isMicMuted(), true);
      settings.setMicMuted(isCallMuted);
    } else {
      GroupVoiceSession group = GroupVoiceSession.current();
      if (group != null && group.canToggleMute()) group.setMuted(!group.muted);
    }
  }

  private void openCall () {
    if (call != null) TdlibManager.instance().calls().openCurrentCall();
    else if (navigationController != null) GroupVoiceDialog.openCurrent(navigationController.getCurrentStackItem());
  }

  private final TextColorSet callAccentColors = () -> Theme.getColor(ColorId.glassActive);

  private void drawOngoingCall (Canvas c, int playerTop, float rectWidth, int playerBottom) {
    boolean accentCall = drawingFloatingPlayer && !Theme.isDark() && GroupVoiceSession.current() != null;
    final int backgroundColor = accentCall ? Theme.getColor(ColorId.glassActive) :
      ColorUtils.fromToArgb(Theme.getColor(ColorId.headerBarCallMuted), ColorUtils.fromToArgb(Theme.getColor(ColorId.headerBarCallActive), Theme.getColor(ColorId.headerBarCallIncoming), callIncomingFactor), (1f - callMuteFactor) * callActiveFactor);
    if (!drawingFloatingPlayer && restoreRect && restorePixels > 0) {
      c.drawRect(rectWidth, playerTop, width, playerBottom, Paints.fillingPaint(backgroundColor));
    }
    final float barAlpha = drawingFloatingPlayer ? 1f : dropShadowAlpha;
    final int playerFillingColor = ColorUtils.alphaColor(barAlpha, backgroundColor);
    final int sideInset = floatingSideInset();

    final int callFillColor = accentCall ? ColorUtils.alphaColor(.12f, backgroundColor) : drawingFloatingPlayer ? ColorUtils.alphaColor(.78f * barAlpha, backgroundColor) : playerFillingColor;
    c.drawRect(0, playerTop, rectWidth, playerBottom, Paints.fillingPaint(callFillColor));

    int ink = accentCall ? backgroundColor : 0xffffffff;
    Paint iconPaint = accentCall ? Paints.getPorterDuffPaint(ink) : Paints.whitePorterDuffPaint();

    // Mute button
    iconPaint.setAlpha((int) (255f * barAlpha * callActiveFactor * (1f - callIncomingFactor)));
    int cx = width - Screen.dp(12f) - sideInset - micIcon.getMinimumWidth();
    int cy = playerTop + Screen.dp(6f);
    Drawables.draw(c, micIcon, cx, cy, iconPaint);
    DrawAlgorithms.drawCross(c, cx + micIcon.getMinimumWidth() / 2, cy + micIcon.getMinimumHeight() / 2, callMuteFactor, ColorUtils.color(iconPaint.getAlpha(), ink & 0xffffff), accentCall ? Theme.fillingColor() : playerFillingColor);

    // Call button
    iconPaint.setAlpha((int) (255f * barAlpha));
    cx = Screen.dp(18f) + sideInset;
    cy = playerTop + Screen.dp(6f);

    float callRotationFactor = callIncomingFactor * callActiveFactor;
    if (callRotationFactor != 0f) {
      c.save();
      c.rotate(225f * callRotationFactor, cx + hangIcon.getMinimumWidth() / 2, cy + hangIcon.getMinimumHeight() / 2);
    }
    Drawables.draw(c, hangIcon, cx, cy, iconPaint);
    if (callActiveFactor != 1f) {
      DrawAlgorithms.drawCross(c, cx + hangIcon.getMinimumWidth() / 2, cy + hangIcon.getMinimumHeight() / 2 - Screen.dp(2f), 1f - callActiveFactor, ColorUtils.color((int) (255f * barAlpha), ink & 0xffffff), accentCall ? Theme.fillingColor() : backgroundColor);
    }
    if (callRotationFactor != 0f) {
      c.restore();
    }
    iconPaint.setAlpha(0xff);

    float textAlpha = ((float) 0xe0 / (float) 0xff) * (callFlashFactor <= .5f ? 1f - (callFlashFactor / .5f) : (callFlashFactor - .5f) / .5f);
    drawOngoingText(c, playerTop, rectWidth, playerBottom, textLeft + sideInset, accentCall ? callAccentColors : TextColorSets.WHITE, 1f, textAlpha);
  }

  // Show/hide ongoing bar

  private boolean isOngoingBarVisible () {
    return showFactor > 0f && shadowTop > fillingBottom && hideFactor < 1f;
  }

  private static final int ANIMATOR_SHOW_ID = 0;
  private FactorAnimator barShowAnimator;

  private void setShowOngoingSection (int section, boolean isShowing, boolean needRebuild, boolean force) {
    if (BitwiseUtils.hasFlag(ongoingSections, section) != isShowing) {
      this.ongoingSections = BitwiseUtils.setFlag(ongoingSections, section, isShowing);
      if (isShowing) {
        if (canBuildSection(section)) {
          lastBarType = section;
          buildSection(section);
        }
      }/* else if ((ongoingSections & SECTION_LOCATION) != 0) {
        buildLocation();
      }*/ else if ((ongoingSections & SECTION_CALL) != 0) {
        buildCall();
      } else if ((ongoingSections & SECTION_AUDIO) != 0) {
        buildAudio();
      }
      if (isShowing || ongoingSections != 0) {
        invalidateOngoingBar();
      }
      showHideAnimated(ongoingSections != 0, force);
    } else {
      if (needRebuild) {
        buildSection(section);
      }
      invalidateOngoingBar();
    }
  }

  private void buildSection (int section) {
    switch (section) {
      /*case SECTION_LOCATION:
        buildLocation();
        break;*/
      case SECTION_CALL:
        buildCall();
        break;
      case SECTION_AUDIO:
        buildAudio();
        break;
    }
  }

  private void showHideAnimated (boolean show, boolean force) {
    if (this.showOngoingBar != show) {
      this.showOngoingBar = show;

      if (force) {
        setShowFactor(show ? 1f : 0f);
        return;
      }

      ViewController<?> c = navigationController != null ? navigationController.getCurrentStackItem() : null;
      boolean allowAnimation = c != null && !c.usePopupMode();
      final float toFactor = show ? 1f : 0f;
      if (allowAnimation) {
        if (barShowAnimator == null) {
          barShowAnimator = new FactorAnimator(ANIMATOR_SHOW_ID, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 200l, this.showFactor);
        }
        barShowAnimator.animateTo(toFactor);
      } else {
        if (barShowAnimator != null) {
          barShowAnimator.forceFactor(toFactor);
        }
        setShowFactor(toFactor);
      }
    } else if (showOngoingBar) {
      invalidate();
    }
  }

  private void setShowFactor (float playerFactor) {
    if (this.showFactor != playerFactor) {
      this.showFactor = playerFactor;
      layout();
      invalidate();

      UI.getContext(headerView.getContext()).getRoundVideoController().checkLayout();
    }
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    switch (id) {
      case ANIMATOR_SHOW_ID: {
        setShowFactor(factor);
        break;
      }
      case ANIMATOR_PLAY_ID: {
        setPlayPauseFactor(factor);
        break;
      }
      case ANIMATOR_CALL_MUTE_ID: {
        setCallMuteFactor(factor);
        break;
      }
      case ANIMATOR_CALL_ACTIVE_ID: {
        setCallActiveFactor(factor);
        break;
      }
      case ANIMATOR_CALL_INCOMING_ID: {
        setCallIncomingFactor(factor);
        break;
      }
      case ANIMATOR_CALL_FLASH_ID: {
        setCallFlashFactor(factor);
        break;
      }
    }
  }

  private final RateLimiter flashCallBar = new RateLimiter(() -> {
    if (isCallFlashing) {
      callFlashAnimator.animateTo(1f);
    }
  }, 100L, null);

  @Override
  public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
    switch (id) {
      case ANIMATOR_CALL_FLASH_ID: {
        if (finalFactor == 1f) {
          callFlashAnimator.forceFactor(0f);
          if (isCallFlashing) {
            flashCallBar.run();
          }
        }
        break;
      }
    }
  }

  // Touch processing

  private float touchDownX, touchDownY;
  private float playbackOffsetY;

  private void performSoundFeedback () {
    if (headerView != null) {
      headerView.playSoundEffect(SoundEffectConstants.CLICK);
    }
  }

  public boolean onTouchEvent (MotionEvent e) {
    ViewController<?> current = navigationController != null ? navigationController.getVisibleSurfaceOwner() : null;
    if (current != null && current.hasFloatingPlayer()) return false;
    if (helper != null && current != null && current.usesGlassPageHeader()) {
      MotionEvent translated = MotionEvent.obtain(e);
      translated.offsetLocation(0, -Screen.dp(org.thunderdog.challegram.widget.GlassStyle.PLAYER_OFFSET_DP));
      try { return helper.onTouchEvent(headerView, translated); } finally { translated.recycle(); }
    }
    return helper != null && helper.onTouchEvent(headerView, e);
  }

  @Override
  public boolean needClickAt (View view, float x, float y) {
    touchDownX = x;
    touchDownY = y;
    ViewController<?> current = navigationController != null ? navigationController.getVisibleSurfaceOwner() : null;
    if (isFloatingPlayerContext()) {
      int side = Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP);
      if (x < side || x > width - side) return false;
    }
    final boolean floating = isFloatingPlayerContext();
    if (!handlingFloatingPlayerTouch && current != null && current.usesGlassPageHeader() && pagePlayerAlpha() == 0f) return false;
    return (navigationController == null || !navigationController.isAnimating()) && (showOngoingBar || showFactor != 0f) && (floating ? playerAllowance != 0f : dropShadowAlpha != 0f) && hideFactor != 1f && !(y < playerTop) && !(y > playerBottom) && (handlingFloatingPlayerTouch || y > fillingBottom);
  }

  private boolean hasFloatingPlayerUi () {
    if (isFloatingPlayerContext()) return true;
    ViewController<?> current = navigationController != null ? navigationController.getVisibleSurfaceOwner() : null;
    return current != null && current.hasFloatingPlayer();
  }

  @Override
  public boolean needLongPress (float x, float y) {
    if (BitwiseUtils.hasFlag(ongoingSections, SECTION_CALL)) {
      return false;
    }
    if (BitwiseUtils.hasFlag(ongoingSections, SECTION_AUDIO)) {
      int sideInset = hasFloatingPlayerUi() ? Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP) : 0;
      if (x > width - sideInset) return false;
      int rIndex = getRightButtonIndex(width, x, sideInset);
      return rIndex == 2;
    }
    return false;
  }

  @Override
  public boolean onLongPressRequestedAt (View view, float x, float y) {
    if (needLongPress(x, y) && playbackSpeedLayout == null) {
      showPlaybackSpeedPicker(x, y);
      return true;
    }
    return false;
  }

  @Override
  public void onLongPressMove (View view, MotionEvent e, float x, float y, float startX, float startY) {
    if (playbackSpeedLayout != null) {
      playbackSpeedLayout.processTouchEvent(MotionEvent.ACTION_MOVE, x, y, playbackOffsetY, true);
    }
  }

  @Override
  public void onLongPressFinish (View view, float x, float y) {
    if (playbackSpeedLayout != null) {
      playbackSpeedLayout.processTouchEvent(MotionEvent.ACTION_UP, x, y, playbackOffsetY, true);
    }
  }

  @Override
  public void onLongPressCancelled (View view, float x, float y) {
    if (playbackSpeedLayout != null) {
      playbackSpeedLayout.processTouchEvent(MotionEvent.ACTION_CANCEL, x, y, playbackOffsetY, true);
    }
  }

  @Override
  public void onClickAt (View view, float x, float y) {
    final boolean isAudio = BitwiseUtils.hasFlag(ongoingSections, SECTION_AUDIO);
    final int sideInset = isFloatingPlayerContext() ? Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP) : 0;
    final int rightEdge = width - sideInset;
    int rIndex = getRightButtonIndex(width, x, sideInset);

    int buttonSize = Screen.dp(52f);
    if (!isAudio && x <= rightEdge && x >= rightEdge - buttonSize) {
      onRightClick(0);
    } else if (isAudio && x <= rightEdge && rIndex <= 2) {
      onRightClick(rIndex);
    } else if (x >= sideInset && x <= sideInset + buttonSize) {
      onLeftClick();
    } else {
      onBarClick();
    }
  }

  @Override
  public void onClickTouchMove (View view, float x, float y) {
    if (playbackSpeedLayout == null && !helper.inLongPress()){
      final float dx = x - touchDownX;
      final float dy = y - touchDownY;
      if (Math.hypot(dx, dy) > ViewConfiguration.get(view.getContext()).getScaledTouchSlop() * 1.77f && dy > 0 && Math.abs(dy) > Math.abs(dx) && needLongPress(touchDownX, touchDownY)) {
        if (onLongPressRequestedAt(view, touchDownX, touchDownY)) {
          helper.onLongPress(view, x, y);
        }
      }
    }
  }

  private boolean onRightClick (int index) {
    /*if (U.getFlag(ongoingSections, SECTION_LOCATION)) {
      stopAllLiveLocations();
    } else*/
    switch (index) {
      case 0: { // play/pause or mute/unute
        performSoundFeedback();
        if (BitwiseUtils.hasFlag(ongoingSections, SECTION_CALL)) {
          if (isCallActive && !isCallPendingIncoming) {
            toggleCallMute();
          }
        } else if (BitwiseUtils.hasFlag(ongoingSections, SECTION_AUDIO)) {
          if (!playPause()) {
            openPlayer();
          }
        }
        return true;
      }
      case 1: {
        if (BitwiseUtils.hasFlag(ongoingSections, SECTION_CALL)) {
          return false;
        }
        if (BitwiseUtils.hasFlag(ongoingSections, SECTION_AUDIO)) {
          TdlibManager.instance().player().playNextMessageInQueue();
          return true;
        }
        break;
      }
      case 2: {
        if (BitwiseUtils.hasFlag(ongoingSections, SECTION_CALL)) {
          return false;
        }
        if (BitwiseUtils.hasFlag(ongoingSections, SECTION_AUDIO)) {
          onPlaybackSpeedClick();
          return true;
        }
        break;
      }
    }
    return false;
  }

  private void onLeftClick () {
   /* if (U.getFlag(ongoingSections, SECTION_LOCATION)) {
      // Do nothing
    } else*/
   performSoundFeedback();
   if (BitwiseUtils.hasFlag(ongoingSections, SECTION_CALL)) {
      if (isCallActive) {
        if (call != null && headerView != null) {
          if (isCallPendingIncoming) {
            TdlibManager.instance().calls().acceptCall(headerView.getContext(), callTdlib, call.id);
          } else {
            TdlibManager.instance().calls().hangUp(callTdlib, call.id);
          }
        } else if (call == null) {
          GroupVoiceSession group = GroupVoiceSession.current();
          if (group != null) group.stop(null);
        }
      }
    } else if (BitwiseUtils.hasFlag(ongoingSections, SECTION_AUDIO)) {
      TdlibManager.instance().player().stopPlayback(true);
    }
  }

  private void onBarClick () {
    /*if (U.getFlag(ongoingSections, SECTION_LOCATION)) {
      openLiveLocationList();
    } else*/
    performSoundFeedback();
    if (BitwiseUtils.hasFlag(ongoingSections, SECTION_CALL)) {
      openCall();
    } else if (BitwiseUtils.hasFlag(ongoingSections, SECTION_AUDIO)) {
      openPlayer();
    }
  }

  // Drawable utils

  @Override
  public void setAlpha (int alpha) { }

  @Override
  public void setColorFilter (ColorFilter colorFilter) { }

  @Override
  @SuppressWarnings("deprecation")
  public int getOpacity () {
    return PixelFormat.UNKNOWN;
  }



  private static final int SIZE = 24;
  private static final int OFFSET = 12;
  private static final int GAP = 8;
  private static final float FLOATING_AUDIO_TEXT_START_DP = 65f;

  private static int getRightButtonInset (int sideInset) {
    return sideInset == 0 ? Screen.dp(OFFSET) : sideInset + Screen.dp(GlassStyle.HEADER_BUTTON_CENTER_DP) - Screen.dp(SIZE / 2f);
  }

  private static int getRightButtonIndex (int width, float x, int sideInset) {
    return Math.max(0, ((int) (width - x - getRightButtonInset(sideInset) + Screen.dp(GAP / 2f))) / Screen.dp(SIZE + GAP));
  }

  private static int getRightButtonLeft (int width, int index, int sideInset) {
    return width - getRightButtonInset(sideInset) - Screen.dp(SIZE * (index + 1) + GAP * index);
  }

  private static int getRightButtonRight (int width, int index, int sideInset) {
    return getRightButtonLeft(width, index, sideInset) + Screen.dp(SIZE);
  }

  private static int getRightButtonCenter (int width, int index, int sideInset) {
    return getRightButtonLeft(width, index, sideInset) + Screen.dp(SIZE / 2f);
  }


  // Playback Speed

  private void onPlaybackSpeedClick () {
    final int speed = TdlibManager.instance().player().getSpeed();
    final boolean isVideo = TdlibManager.instance().player().isPlayingRoundVideo();

    if (speed < 100) {
      TdlibManager.instance().player().setPlaybackSpeed(100);
      showPlaybackTooltip(isVideo ? R.string.PlaybackSpeedHintVideo100 : R.string.PlaybackSpeedHintAudio100);
    } else if (speed < 150) {
      TdlibManager.instance().player().setPlaybackSpeed(150);
      showPlaybackTooltip(isVideo ? R.string.PlaybackSpeedHintVideo150 : R.string.PlaybackSpeedHintAudio150);
    } else if (speed < 200) {
      TdlibManager.instance().player().setPlaybackSpeed(200);
      showPlaybackTooltip(isVideo ? R.string.PlaybackSpeedHintVideo200 : R.string.PlaybackSpeedHintAudio200);
    } else {
      TdlibManager.instance().player().setPlaybackSpeed(100);
      showPlaybackTooltip(isVideo ? R.string.PlaybackSpeedHintVideo100 : R.string.PlaybackSpeedHintAudio100);
    }
    UI.hapticVibrate(headerView, false);
  }

  private void showPlaybackTooltip (int res) {
    String text = Lang.getString(res);
    if (Settings.instance().needTutorial(Settings.TUTORIAL_PLAYBACK_SPEED_HOLD)) {
      showPlaybackTooltip(Lang.getString(R.string.PlaybackSpeedHintTemplate, text, Lang.getString(R.string.PlaybackSpeedHintHold)));
    } else if (Settings.instance().needTutorial(Settings.TUTORIAL_PLAYBACK_SPEED_SWIPE)) {
      showPlaybackTooltip(Lang.getString(R.string.PlaybackSpeedHintTemplate, text, Lang.getString(R.string.PlaybackSpeedHintSwipe)));
    } else {
      showPlaybackTooltip(text);
    }
  }

  private void showPlaybackTooltip (CharSequence text) {
    final int sideInset = hasFloatingPlayerUi() ? Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP) : 0;
    final int bottomOffset = hasFloatingPlayerUi() ? Screen.dp(org.thunderdog.challegram.widget.GlassStyle.PLAYER_OFFSET_DP) : 0;
    ((BaseActivity) headerView.getContext()).tooltipManager()
      .builder(headerView)
      .locate((targetView, outRect) -> {
        final int width = targetView.getMeasuredWidth();
        outRect.set(getRightButtonLeft(width, 2, sideInset), 0, getRightButtonRight(width, 2, sideInset), playerBottom + bottomOffset);
      })
      .maxWidth(300)
      .show(null, text).hideDelayed(3000, TimeUnit.MILLISECONDS);
  }

  private PlaybackSpeedLayout playbackSpeedLayout;
  private PopupLayout playbackSpeedPopup;

  private void showPlaybackSpeedPicker (float touchX, float touchY) {
    final boolean floating = hasFloatingPlayerUi();
    final int sideInset = floating ? Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP) : 0;
    final int yOffset = floating ? Screen.dp(org.thunderdog.challegram.widget.GlassStyle.PLAYER_OFFSET_DP) : 0;
    playbackOffsetY = Screen.dp(24) - (playerTop + playerBottom) / 2f + touchY;

    Settings.instance().markTutorialAsComplete(Settings.TUTORIAL_PLAYBACK_SPEED_HOLD);

    playbackSpeedPopup = new PopupLayout(headerView.getContext());
    playbackSpeedLayout = new PlaybackSpeedLayout(headerView.getContext());
    playbackSpeedLayout.init(navigationController != null ? navigationController.getThemeListeners() : null, (speed, needClose) -> {
      TdlibManager.instance().player().setPlaybackSpeed(speed);
      if (needClose) {
        playbackSpeedPopup.hideWindow(true);
      }
    }, TdlibManager.instance().player().getSpeed());
    playbackSpeedLayout.setTranslationY((playerTop + playerBottom) / 2f + yOffset - Screen.dp(24 + 8));
    playbackSpeedLayout.setTranslationX(getRightButtonCenter(0, 2, sideInset) + Screen.dp( 24 + 8));
    playbackSpeedLayout.processTouchEvent(MotionEvent.ACTION_DOWN, touchX, touchY, playbackOffsetY, true);

    playbackSpeedPopup.init(true);
    playbackSpeedPopup.setNeedRootInsets();
    playbackSpeedPopup.setOverlayStatusBar(true);
    playbackSpeedPopup.setDismissListener(new PopupLayout.DismissListener() {
      @Override
      public void onPopupDismissPrepare (PopupLayout popup) {
        if (playbackSpeedLayout == popup.getContentChild()) {
          playbackSpeedLayout = null;
          if (navigationController != null) {
            navigationController.unlockSwipeNavigation();
          }
        }
      }

      @Override
      public void onPopupDismiss (PopupLayout popup) {

      }
    });

    playbackSpeedPopup.showMoreView(playbackSpeedLayout);
    if (navigationController != null) {
      navigationController.lockSwipeNavigation();
    }
  }
}
