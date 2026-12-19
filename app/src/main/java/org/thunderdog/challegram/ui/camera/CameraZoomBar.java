/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.camera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.Nullable;

import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.MathUtils;

/** Compact lens pill strip that expands on hold into a continuous logarithmic zoom ruler. */
public final class CameraZoomBar extends View implements FactorAnimator.Target {
  public interface Callback {
    void onLensSelected (CameraLens lens);
    void onZoomScrubbed (float zoom);
  }

  private static final int ANIMATOR_EXPAND = 0;
  private static final int ANIMATOR_ACTIVE = 1;
  private static final long HOLD_TO_EXPAND_MS = 220L;
  private static final long AUTO_COLLAPSE_MS = 900L;
  private static final int RULER_TICKS = 48;

  private final Callback callback;
  private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint badgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
  private final TextPaint badgeTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
  private final TextPaint rulerLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
  private final TextPaint mmPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
  private final RectF rect = new RectF();
  private final RectF activeRect = new RectF();
  private final float touchSlop;

  private List<CameraLens> lenses = Collections.emptyList();
  private @Nullable String activeCameraId;
  private float minZoom = 1f, maxZoom = 1f, currentZoom = 1f;
  private int activeIndex = 0;
  private int lastHapticLens = -1;

  private final FactorAnimator expandAnimator = new FactorAnimator(ANIMATOR_EXPAND, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 200L, 0f);
  private final FactorAnimator activeAnimator = new FactorAnimator(ANIMATOR_ACTIVE, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 180L, 0f);
  private float expandFactor;
  private float activePosition;
  private boolean expanded;
  private boolean draggingRuler;
  private boolean pendingHold;
  private float downX, downY, lastScrubX;
  private float componentRotation;
  private Shader rulerFadeShader;
  private int lastFadeWidth;

  private final Runnable expandRunnable = () -> {
    if (pendingHold && canExpand()) {
      pendingHold = false;
      draggingRuler = true;
      lastScrubX = downX;
      setExpanded(true);
      performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }
  };

  private final Runnable collapseRunnable = () -> setExpanded(false);

  public CameraZoomBar (Context context, Callback callback) {
    super(context);
    this.callback = callback;
    this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

    pillPaint.setColor(0x8a000000);
    pillPaint.setStyle(Paint.Style.FILL);

    ringPaint.setColor(Color.WHITE);
    ringPaint.setStyle(Paint.Style.STROKE);
    ringPaint.setStrokeWidth(Screen.dp(1.25f));

    badgePaint.setColor(Color.WHITE);
    badgePaint.setStyle(Paint.Style.FILL);

    tickPaint.setColor(Color.WHITE);
    tickPaint.setStrokeCap(Paint.Cap.ROUND);

    needlePaint.setColor(0xffff453a);
    needlePaint.setStrokeCap(Paint.Cap.ROUND);
    needlePaint.setStrokeWidth(Screen.dp(2f));

    labelPaint.setTypeface(Fonts.getRobotoMedium());
    labelPaint.setTextAlign(Paint.Align.CENTER);
    labelPaint.setTextSize(Screen.dp(12.5f));

    badgeTextPaint.setTypeface(Fonts.getRobotoMedium());
    badgeTextPaint.setTextAlign(Paint.Align.CENTER);
    badgeTextPaint.setTextSize(Screen.dp(13f));
    badgeTextPaint.setColor(0xff111111);

    rulerLabelPaint.setTypeface(Fonts.getRobotoMedium());
    rulerLabelPaint.setTextAlign(Paint.Align.CENTER);
    rulerLabelPaint.setTextSize(Screen.dp(11.5f));
    rulerLabelPaint.setColor(Color.WHITE);

    mmPaint.setTypeface(Fonts.getRobotoRegular());
    mmPaint.setTextAlign(Paint.Align.CENTER);
    mmPaint.setTextSize(Screen.dp(9.5f));
    mmPaint.setColor(0xb8ffffff);
  }

  public void setLenses (List<CameraLens> lenses, float currentZoom, @Nullable String activeCameraId, float minZoom, float maxZoom) {
    this.lenses = lenses != null ? lenses : Collections.emptyList();
    this.activeCameraId = activeCameraId;
    this.minZoom = minZoom > 0f ? minZoom : 1f;
    this.maxZoom = Math.max(this.minZoom, maxZoom);
    this.currentZoom = MathUtils.clamp(currentZoom > 0f ? currentZoom : 1f, this.minZoom, this.maxZoom);
    int idx = CameraLens.activeLensIndex(this.lenses, this.currentZoom, activeCameraId);
    this.activeIndex = Math.max(0, idx);
    this.activePosition = this.activeIndex;
    this.activeAnimator.forceFactor(this.activePosition);
    boolean visible = canShow();
    setVisibility(visible ? VISIBLE : GONE);
    invalidate();
  }

  public void setZoom (float zoom, @Nullable String activeCameraId) {
    this.activeCameraId = activeCameraId;
    this.currentZoom = MathUtils.clamp(zoom > 0f ? zoom : 1f, minZoom, maxZoom);
    int idx = CameraLens.activeLensIndex(lenses, this.currentZoom, activeCameraId);
    if (idx >= 0 && idx != activeIndex) {
      activeIndex = idx;
      activeAnimator.animateTo(idx);
    }
    invalidate();
  }

  public void setComponentRotation (float rotation) {
    if (this.componentRotation != rotation) {
      this.componentRotation = rotation;
      setRotation(rotation);
    }
  }

  public void collapseImmediately () {
    removeCallbacks(expandRunnable);
    removeCallbacks(collapseRunnable);
    pendingHold = false;
    draggingRuler = false;
    expanded = false;
    expandAnimator.forceFactor(0f);
    expandFactor = 0f;
    invalidate();
  }

  public boolean isExpanded () {
    return expanded || expandFactor > 0f;
  }

  private boolean canShow () {
    return lenses.size() > 1 || maxZoom > minZoom + .05f;
  }

  private boolean canExpand () {
    return maxZoom > minZoom + .05f;
  }

  private void setExpanded (boolean value) {
    removeCallbacks(collapseRunnable);
    if (this.expanded != value) {
      this.expanded = value;
      expandAnimator.animateTo(value ? 1f : 0f);
    }
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    int width = Screen.dp(300f);
    int height = Screen.dp(92f);
    setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec));
  }

  private int pillItemWidth () {
    return Screen.dp(42f);
  }

  private int pillHeight () {
    return Screen.dp(34f);
  }

  private float pillTop () {
    return getMeasuredHeight() - pillHeight() - Screen.dp(4f);
  }

  private float pillBarWidth () {
    int count = Math.max(1, lenses.size());
    return count * pillItemWidth() + Screen.dp(6f);
  }

  private float rulerTrackWidth () {
    return Math.min(getMeasuredWidth() - Screen.dp(40f), Screen.dp(260f));
  }

  @Override
  public boolean onTouchEvent (MotionEvent e) {
    if (!canShow() || getAlpha() <= .01f) return false;
    float x = e.getX(), y = e.getY();
    int action = e.getActionMasked();
    switch (action) {
      case MotionEvent.ACTION_DOWN: {
        if (!expanded) {
          float left = (getMeasuredWidth() - pillBarWidth()) / 2f;
          float right = left + pillBarWidth();
          float top = pillTop() - Screen.dp(10f);
          float bottom = getMeasuredHeight();
          if (x < left - Screen.dp(10f) || x > right + Screen.dp(10f) || y < top || y > bottom) {
            return false;
          }
          downX = x;
          downY = y;
          lastScrubX = x;
          pendingHold = true;
          removeCallbacks(collapseRunnable);
          postDelayed(expandRunnable, HOLD_TO_EXPAND_MS);
        } else {
          float top = Screen.dp(18f);
          if (y < top) return false;
          downX = x;
          downY = y;
          lastScrubX = x;
          draggingRuler = true;
          removeCallbacks(collapseRunnable);
        }
        getParent().requestDisallowInterceptTouchEvent(true);
        return true;
      }
      case MotionEvent.ACTION_MOVE: {
        float dx = x - lastScrubX;
        if (!expanded && pendingHold && Math.abs(x - downX) > touchSlop && canExpand()) {
          removeCallbacks(expandRunnable);
          pendingHold = false;
          draggingRuler = true;
          setExpanded(true);
          performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        if (draggingRuler && canExpand()) {
          float progress = CameraLens.zoomToProgress(currentZoom, minZoom, maxZoom);
          float delta = -dx / (rulerTrackWidth() * .95f);
          float nextZoom = CameraLens.progressToZoom(progress + delta, minZoom, maxZoom);
          currentZoom = nextZoom;
          int nearest = CameraLens.activeLensIndex(lenses, nextZoom, activeCameraId);
          if (nearest >= 0 && nearest != lastHapticLens) {
            float lensDist = (float) Math.abs(Math.log(nextZoom / lenses.get(nearest).zoomRatio) / Math.log(Math.max(1.01f, maxZoom / minZoom)));
            if (lensDist < .025f) {
              lastHapticLens = nearest;
              performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
          }
          callback.onZoomScrubbed(nextZoom);
          invalidate();
        }
        lastScrubX = x;
        return true;
      }
      case MotionEvent.ACTION_UP:
      case MotionEvent.ACTION_CANCEL: {
        removeCallbacks(expandRunnable);
        if (action == MotionEvent.ACTION_UP && pendingHold && !expanded) {
          selectPillAt(downX);
        }
        pendingHold = false;
        draggingRuler = false;
        if (expanded) {
          postDelayed(collapseRunnable, AUTO_COLLAPSE_MS);
        }
        getParent().requestDisallowInterceptTouchEvent(false);
        return true;
      }
    }
    return false;
  }

  private void selectPillAt (float x) {
    if (lenses.isEmpty()) return;
    float barLeft = (getMeasuredWidth() - pillBarWidth()) / 2f + Screen.dp(3f);
    int index = Math.max(0, Math.min(lenses.size() - 1, (int) ((x - barLeft) / pillItemWidth())));
    CameraLens lens = lenses.get(index);
    activeIndex = index;
    activeAnimator.animateTo(index);
    currentZoom = lens.zoomRatio;
    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    callback.onLensSelected(lens);
    invalidate();
  }

  @Override
  protected void onDraw (Canvas c) {
    if (!canShow()) return;
    if (expandFactor < 1f) {
      drawPills(c, 1f - expandFactor);
    }
    if (expandFactor > 0f) {
      drawRuler(c, expandFactor);
    }
  }

  private void drawPills (Canvas c, float alpha) {
    float w = pillBarWidth();
    float h = pillHeight();
    float left = (getMeasuredWidth() - w) / 2f;
    float top = pillTop();
    rect.set(left, top, left + w, top + h);
    int save = c.save();
    if (alpha < 1f) {
      c.scale(.92f + .08f * alpha, .92f + .08f * alpha, rect.centerX(), rect.centerY());
    }
    pillPaint.setAlpha(Math.round(0x8a * alpha));
    c.drawRoundRect(rect, h / 2f, h / 2f, pillPaint);

    if (!lenses.isEmpty()) {
      float itemW = pillItemWidth();
      float pad = Screen.dp(3f);
      float ringLeft = left + pad + activePosition * itemW;
      float ringH = h - pad * 2f;
      activeRect.set(ringLeft, top + pad, ringLeft + itemW, top + pad + ringH);
      pillPaint.setColor(0x22ffffff);
      pillPaint.setAlpha(Math.round(0x22 * alpha));
      c.drawRoundRect(activeRect, ringH / 2f, ringH / 2f, pillPaint);
      pillPaint.setColor(0x8a000000);
      ringPaint.setAlpha(Math.round(255f * alpha));
      c.drawRoundRect(activeRect, ringH / 2f, ringH / 2f, ringPaint);

      float textY = rect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f;
      for (int i = 0; i < lenses.size(); i++) {
        CameraLens lens = lenses.get(i);
        boolean active = i == activeIndex;
        String text = active ? formatActiveLabel(currentZoom) : lens.label;
        float cx = left + pad + itemW * (i + .5f);
        labelPaint.setColor(active ? Color.WHITE : 0xd0ffffff);
        labelPaint.setAlpha(Math.round((active ? 255f : 210f) * alpha));
        c.drawText(text, cx, textY, labelPaint);
      }
    }
    c.restoreToCount(save);
  }

  private static String formatActiveLabel (float zoom) {
    return CameraLens.formatZoom(zoom) + "×";
  }

  private void drawRuler (Canvas c, float alpha) {
    float cx = getMeasuredWidth() / 2f;
    float trackW = rulerTrackWidth();
    float baseline = getMeasuredHeight() - Screen.dp(38f);
    float currentProgress = CameraLens.zoomToProgress(currentZoom, minZoom, maxZoom);
    float leftEdge = cx - trackW / 2f;
    float rightEdge = cx + trackW / 2f;

    int save = c.save();
    if (alpha < 1f) {
      c.translate(0f, Screen.dp(10f) * (1f - alpha));
    }

    // Subtle dark backing gradient so ticks stay readable on snow, sky or bright walls.
    if (rulerFadeShader == null || lastFadeWidth != getMeasuredWidth()) {
      lastFadeWidth = getMeasuredWidth();
      rulerFadeShader = new LinearGradient(leftEdge, 0, rightEdge, 0,
        new int[] {0x00000000, 0x66000000, 0x66000000, 0x00000000},
        new float[] {0f, .18f, .82f, 1f}, Shader.TileMode.CLAMP);
    }
    pillPaint.setShader(rulerFadeShader);
    pillPaint.setAlpha(Math.round(255f * alpha));
    rect.set(leftEdge, baseline - Screen.dp(22f), rightEdge, baseline + Screen.dp(34f));
    c.drawRoundRect(rect, Screen.dp(16f), Screen.dp(16f), pillPaint);
    pillPaint.setShader(null);
    pillPaint.setColor(0x8a000000);

    // Minor logarithmic ticks
    tickPaint.setStrokeWidth(Screen.dp(1.25f));
    for (int i = 0; i <= RULER_TICKS; i++) {
      float p = i / (float) RULER_TICKS;
      float tx = cx + (p - currentProgress) * trackW;
      if (tx < leftEdge || tx > rightEdge) continue;
      float edgeFade = MathUtils.clamp(Math.min(tx - leftEdge, rightEdge - tx) / Screen.dp(28f));
      boolean medium = i % 6 == 0;
      float tickH = Screen.dp(medium ? 13f : 8f);
      tickPaint.setAlpha(Math.round((medium ? 185f : 115f) * edgeFade * alpha));
      c.drawLine(tx, baseline - tickH, tx, baseline, tickPaint);
    }

    // Major ticks + labels strictly for real detected camera lenses
    tickPaint.setStrokeWidth(Screen.dp(2f));
    for (CameraLens lens : lenses) {
      float p = CameraLens.zoomToProgress(lens.zoomRatio, minZoom, maxZoom);
      float tx = cx + (p - currentProgress) * trackW;
      if (tx < leftEdge || tx > rightEdge) continue;
      float edgeFade = MathUtils.clamp(Math.min(tx - leftEdge, rightEdge - tx) / Screen.dp(24f));
      tickPaint.setAlpha(Math.round(255f * edgeFade * alpha));
      c.drawLine(tx, baseline - Screen.dp(19f), tx, baseline, tickPaint);

      rulerLabelPaint.setAlpha(Math.round(255f * edgeFade * alpha));
      c.drawText(lens.label, tx, baseline + Screen.dp(14f), rulerLabelPaint);
      if (lens.equivMm >= 10f) {
        mmPaint.setAlpha(Math.round(185f * edgeFade * alpha));
        c.drawText(String.format(Locale.US, "%.0fmm", lens.equivMm), tx, baseline + Screen.dp(25f), mmPaint);
      }
    }

    // Center red needle + white live-zoom badge
    needlePaint.setAlpha(Math.round(255f * alpha));
    float badgeH = Screen.dp(28f);
    float badgeW = Screen.dp(54f);
    float badgeTop = Screen.dp(2f);
    c.drawLine(cx, badgeTop + badgeH, cx, baseline + Screen.dp(1f), needlePaint);

    rect.set(cx - badgeW / 2f, badgeTop, cx + badgeW / 2f, badgeTop + badgeH);
    badgePaint.setAlpha(Math.round(255f * alpha));
    c.drawRoundRect(rect, badgeH / 2f, badgeH / 2f, badgePaint);
    badgeTextPaint.setAlpha(Math.round(255f * alpha));
    float textY = rect.centerY() - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f;
    c.drawText(formatBadgeZoom(currentZoom), cx, textY, badgeTextPaint);

    c.restoreToCount(save);
  }

  private static String formatBadgeZoom (float zoom) {
    if (zoom < 10f) {
      float rounded = Math.round(zoom * 10f) / 10f;
      if (Math.abs(rounded - Math.round(rounded)) < .05f) {
        return Math.round(rounded) + "×";
      }
      return String.format(Locale.US, "%.1f×", rounded);
    }
    return Math.round(zoom) + "×";
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    if (id == ANIMATOR_EXPAND) {
      expandFactor = factor;
    } else if (id == ANIMATOR_ACTIVE) {
      activePosition = factor;
    }
    invalidate();
  }

  @Override
  public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
    if (id == ANIMATOR_EXPAND) {
      expandFactor = finalFactor;
      invalidate();
    } else if (id == ANIMATOR_ACTIVE) {
      activePosition = finalFactor;
      invalidate();
    }
  }
}
