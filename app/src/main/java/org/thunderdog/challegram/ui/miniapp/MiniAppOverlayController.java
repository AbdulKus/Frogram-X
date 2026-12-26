/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.miniapp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.AvatarPlaceholder;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibAccentColor;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.ColorState;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeChangeListener;
import org.thunderdog.challegram.theme.ThemeManager;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Keyboard;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.ui.MiniAppController;
import org.thunderdog.challegram.util.DampedSpring;
import org.thunderdog.challegram.util.PipSpringMath;
import org.thunderdog.challegram.util.text.Letters;
import org.thunderdog.challegram.widget.AvatarView;
import org.thunderdog.challegram.widget.GlassStyle;
import org.thunderdog.challegram.widget.RootFrameLayout;

import java.util.ArrayList;
import java.util.List;

import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.StringUtils;

/**
 * Activity-scoped overlay hosting live Telegram Mini Apps so they can be minimized into
 * draggable Android-style circular bubbles and smoothly morphed back to full screen.
 */
public class MiniAppOverlayController implements BaseActivity.ActivityListener, ThemeChangeListener {
  private static final long OPEN_DURATION_MS = 300L;
  private static final long CLOSE_DURATION_MS = 240L;
  private static final long MINIMIZE_DURATION_MS = 320L;
  private static final long RESTORE_DURATION_MS = 340L;
  private static final float LOOKAHEAD_X_SEC = 0.14f;
  private static final float LOOKAHEAD_Y_SEC = 0.10f;

  private final BaseActivity activity;
  private OverlayRoot root;
  private View scrimView;
  private DismissTargetView dismissTarget;

  private final List<MiniAppSession> sessions = new ArrayList<>();
  private @Nullable MiniAppSession activeSession;
  private @Nullable MiniAppSession animatingSession;

  private boolean dockRightEdge = !Lang.rtl();
  private float dockVerticalFraction = MiniAppBubbleMath.DEFAULT_VERTICAL_FRACTION;
  private float lastBubbleX;
  private float lastBubbleY;
  private int lastTopInset;
  private int lastBottomInset;
  private int lastImeInset;
  private boolean destroyed;

  public MiniAppOverlayController (BaseActivity activity) {
    this.activity = activity;
    ThemeManager.instance().addThemeListener(this);
  }

  public @Nullable View getOverlayView () {
    return root;
  }

  public boolean hasExpandedApp () {
    return activeSession != null && !activeSession.isClosing && !activeSession.isMinimized;
  }

  public boolean isAnimating () {
    return animatingSession != null;
  }

  public void openMiniApp (@NonNull Tdlib tdlib,
                           long botUserId,
                           @Nullable String title,
                           @Nullable String subtitle,
                           @NonNull TdApi.WebAppUrl webAppUrl,
                           long launchId,
                           @Nullable String keyboardButtonText) {
    if (destroyed) {
      return;
    }
    ensureRoot();
    updateInsetsFromActivity();

    // If this bot already has a minimized bubble, restore it smoothly instead of duplicating.
    MiniAppSession existing = findSessionByBot(botUserId);
    if (existing != null && !existing.isClosing) {
      if (existing == activeSession && !existing.isMinimized) {
        return;
      }
      if (existing.launchId != launchId && launchId != 0) {
        tdlib.send(new TdApi.CloseWebApp(launchId), (result, error) -> { });
      }
      restoreSession(existing);
      return;
    }

    // If another app is currently open, minimize it cleanly first so the user doesn't lose state.
    if (activeSession != null && !activeSession.isClosing) {
      minimizeSessionImmediate(activeSession);
    }

    evictOldestMinimizedIfFull();

    MiniAppController controller = new MiniAppController(activity, tdlib);
    String resolvedTitle = StringUtils.isEmpty(title) ? tdlib.cache().userName(botUserId) : title;
    controller.setArguments(new MiniAppController.Args(botUserId,
      resolvedTitle,
      subtitle, webAppUrl, launchId, keyboardButtonText));

    MiniAppSession session = new MiniAppSession(tdlib, botUserId, launchId, resolvedTitle, controller);
    session.lastUsedAt = SystemClock.uptimeMillis();
    controller.setMiniAppHost(session);
    sessions.add(0, session);
    activeSession = session;

    session.attachViews(root);
    layoutBubbles(false);
    session.bubbleX = lastBubbleX;
    session.bubbleY = lastBubbleY;
    session.openFactor = 0f;
    session.minimizeFactor = 0f;
    session.applyVisualState(root.getWidth(), root.getHeight());
    root.setVisibility(View.VISIBLE);
    activity.notifyBackPressAvailabilityChanged();
    animateOpen(session, true);
  }

  public boolean performOnBackPressed (boolean fromTop, boolean commit) {
    MiniAppSession session = activeSession;
    if (session == null || session.isClosing || session.isMinimized) {
      return false;
    }
    if (session.controller.performOnBackPressed(fromTop, commit)) {
      return true;
    }
    if (commit) {
      closeSession(session, true);
    }
    return true;
  }

  public void onInsetsChanged () {
    if (root == null) {
      return;
    }
    updateInsetsFromActivity();
    for (MiniAppSession s : sessions) {
      s.headerView.setTopInset(lastTopInset);
      s.applyBottomInset(lastImeInset > 0 ? lastImeInset : lastBottomInset);
    }
    layoutBubbles(false);
  }

  private void updateInsetsFromActivity () {
    if (activity.getRootView() == null) {
      return;
    }
    lastTopInset = activity.getRootView().getTopInset();
    lastBottomInset = activity.getRootView().getSystemInsetsWithoutIme().bottom;
    int withIme = activity.getRootView().getSystemInsets().bottom;
    lastImeInset = withIme > lastBottomInset ? withIme : 0;
  }

  private void ensureRoot () {
    if (root != null) {
      return;
    }
    root = new OverlayRoot(activity);
    root.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    root.setVisibility(View.GONE);
    root.setClipChildren(false);
    root.setClipToPadding(false);

    scrimView = new View(activity);
    scrimView.setBackgroundColor(Color.BLACK);
    scrimView.setAlpha(0f);
    scrimView.setVisibility(View.GONE);
    scrimView.setOnClickListener(v -> {
      // Absorb taps while expanded/animating.
    });
    root.addView(scrimView, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    dismissTarget = new DismissTargetView(activity);
    int dSize = Screen.dp(MiniAppBubbleMath.DISMISS_SIZE_DP);
    FrameLayoutFix.LayoutParams dp = FrameLayoutFix.newParams(dSize, dSize, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    dp.bottomMargin = Screen.dp(MiniAppBubbleMath.DISMISS_BOTTOM_MARGIN_DP) + lastBottomInset;
    dismissTarget.setVisibility(View.GONE);
    dismissTarget.setAlpha(0f);
    root.addView(dismissTarget, dp);

    activity.addToRoot(root, true);
  }

  private @Nullable MiniAppSession findSessionByBot (long botUserId) {
    if (botUserId == 0) {
      return null;
    }
    for (MiniAppSession s : sessions) {
      if (s.botUserId == botUserId && !s.isClosing) {
        return s;
      }
    }
    return null;
  }

  private void evictOldestMinimizedIfFull () {
    int count = sessions.size();
    boolean[] minimized = new boolean[count];
    long[] usedAt = new long[count];
    int minimizedCount = 0;
    for (int i = 0; i < count; i++) {
      MiniAppSession s = sessions.get(i);
      if (s.isMinimized && !s.isClosing) {
        minimized[i] = true;
        usedAt[i] = s.lastUsedAt;
        minimizedCount++;
      }
    }
    if (minimizedCount >= MiniAppBubbleMath.MAX_MINIMIZED_APPS) {
      int oldestIndex = MiniAppBubbleMath.pickOldestMinimizedIndex(minimized, usedAt);
      if (oldestIndex >= 0) {
        destroySession(sessions.get(oldestIndex));
      }
    }
  }

  private void minimizeSessionImmediate (@NonNull MiniAppSession session) {
    session.cancelAnimators();
    session.isMinimized = true;
    session.lastUsedAt = SystemClock.uptimeMillis();
    session.openFactor = 1f;
    session.minimizeFactor = 1f;
    session.cardContainer.setVisibility(View.GONE);
    session.bubbleView.setVisibility(View.VISIBLE);
    session.bubbleView.setAlpha(1f);
    session.bubbleView.setScaleX(1f);
    session.bubbleView.setScaleY(1f);
    if (activeSession == session) {
      activeSession = null;
    }
    layoutBubbles(false);
    updateScrim();
    activity.notifyBackPressAvailabilityChanged();
  }

  private void minimizeSession (@NonNull MiniAppSession session) {
    if (session.isClosing || session.isMinimized) {
      return;
    }
    session.cancelAnimators();
    session.hideKeyboard();
    session.isMinimized = true;
    session.lastUsedAt = SystemClock.uptimeMillis();
    if (activeSession == session) {
      activeSession = null;
    }
    // Keep stable stack order so tapping and re-minimizing a lower bubble never swaps positions.
    layoutBubbles(false);
    session.bubbleView.setVisibility(View.INVISIBLE);
    session.cardContainer.setVisibility(View.VISIBLE);
    session.cardContainer.bringToFront();
    animatingSession = session;
    activity.notifyBackPressAvailabilityChanged();

    final float start = session.minimizeFactor;
    ValueAnimator anim = ValueAnimator.ofFloat(start, 1f);
    anim.setDuration(Math.max(120L, Math.round(MINIMIZE_DURATION_MS * (1f - start))));
    anim.addUpdateListener(a -> {
      float f = (Float) a.getAnimatedValue();
      session.minimizeFactor = f;
      session.applyVisualState(root.getWidth(), root.getHeight());
      updateScrim();
    });
    anim.addListener(new AnimatorListenerAdapter() {
      private boolean cancelled;
      @Override public void onAnimationCancel (Animator animation) { cancelled = true; }
      @Override public void onAnimationEnd (Animator animation) {
        session.morphAnimator = null;
        if (animatingSession == session) animatingSession = null;
        if (cancelled || session.isClosing || !session.isMinimized) return;
        session.cardContainer.setVisibility(View.GONE);
        session.bubbleView.setVisibility(View.VISIBLE);
        session.bubbleView.setAlpha(1f);
        session.bubbleView.setScaleX(1f);
        session.bubbleView.setScaleY(1f);
        layoutBubbles(true);
        updateScrim();
      }
    });
    session.morphAnimator = anim;
    anim.start();
  }

  private void restoreSession (@NonNull MiniAppSession session) {
    if (session.isClosing) {
      return;
    }
    // Minimize any other currently expanded session first.
    if (activeSession != null && activeSession != session && !activeSession.isClosing) {
      minimizeSessionImmediate(activeSession);
    }
    session.cancelAnimators();
    session.isMinimized = false;
    session.lastUsedAt = SystemClock.uptimeMillis();
    activeSession = session;
    // Record the bubble's exact current slot coordinates without reordering the stack.
    layoutBubbles(false);

    // Ensure target bubble anchor is recorded before hiding the bubble during morph.
    session.bubbleX = session.bubbleView.getX();
    session.bubbleY = session.bubbleView.getY();
    session.bubbleView.setVisibility(View.INVISIBLE);
    scrimView.setVisibility(View.VISIBLE);
    session.cardContainer.setVisibility(View.VISIBLE);
    session.cardContainer.bringToFront();
    session.headerView.setTopInset(lastTopInset);
    session.applyBottomInset(lastImeInset > 0 ? lastImeInset : lastBottomInset);
    session.openFactor = 1f;
    animatingSession = session;
    activity.notifyBackPressAvailabilityChanged();

    final float start = session.minimizeFactor;
    ValueAnimator anim = ValueAnimator.ofFloat(start, 0f);
    anim.setDuration(Math.max(120L, Math.round(RESTORE_DURATION_MS * Math.max(0.25f, start))));
    anim.addUpdateListener(a -> {
      float f = (Float) a.getAnimatedValue();
      session.minimizeFactor = f;
      session.applyVisualState(root.getWidth(), root.getHeight());
      updateScrim();
    });
    anim.addListener(new AnimatorListenerAdapter() {
      private boolean cancelled;
      @Override public void onAnimationCancel (Animator animation) { cancelled = true; }
      @Override public void onAnimationEnd (Animator animation) {
        session.morphAnimator = null;
        if (animatingSession == session) animatingSession = null;
        if (cancelled || session.isClosing || session.isMinimized) return;
        session.minimizeFactor = 0f;
        session.applyVisualState(root.getWidth(), root.getHeight());
        session.scheduleBackdropSample(true);
        session.headerView.invalidateBackdrop();
        updateScrim();
      }
    });
    session.morphAnimator = anim;
    anim.start();
  }

  private void animateOpen (@NonNull MiniAppSession session, boolean open) {
    session.cancelAnimators();
    session.isClosing = !open;
    scrimView.setVisibility(View.VISIBLE);
    session.cardContainer.setVisibility(View.VISIBLE);
    session.cardContainer.bringToFront();
    animatingSession = session;

    final float start = session.openFactor;
    final float target = open ? 1f : 0f;
    ValueAnimator anim = ValueAnimator.ofFloat(start, target);
    anim.setDuration(open ? OPEN_DURATION_MS : CLOSE_DURATION_MS);
    anim.addUpdateListener(a -> {
      float f = (Float) a.getAnimatedValue();
      session.openFactor = f;
      session.applyVisualState(root.getWidth(), root.getHeight());
      updateScrim();
    });
    anim.addListener(new AnimatorListenerAdapter() {
      private boolean cancelled;
      @Override public void onAnimationCancel (Animator animation) { cancelled = true; }
      @Override public void onAnimationEnd (Animator animation) {
        session.openAnimator = null;
        if (animatingSession == session) animatingSession = null;
        if (cancelled) return;
        if (!open) {
          destroySession(session);
        } else {
          session.openFactor = 1f;
          session.applyVisualState(root.getWidth(), root.getHeight());
          session.scheduleBackdropSample(true);
          session.headerView.invalidateBackdrop();
          updateScrim();
        }
      }
    });
    session.openAnimator = anim;
    anim.start();
  }

  private void closeSession (@NonNull MiniAppSession session, boolean animated) {
    if (session.isClosing) {
      return;
    }
    session.hideKeyboard();
    if (activeSession == session) {
      activeSession = null;
    }
    activity.notifyBackPressAvailabilityChanged();
    if (!animated || session.isMinimized || root == null) {
      destroySession(session);
      return;
    }
    animateOpen(session, false);
  }

  private void destroySession (@NonNull MiniAppSession session) {
    session.isClosing = true;
    session.cancelAnimators();
    if (activeSession == session) {
      activeSession = null;
    }
    if (animatingSession == session) {
      animatingSession = null;
    }
    sessions.remove(session);
    session.detachAndDestroy();
    layoutBubbles(true);
    updateScrim();
    if (root != null && sessions.isEmpty()) {
      root.setVisibility(View.GONE);
    }
    activity.notifyBackPressAvailabilityChanged();
  }

  private void updateScrim () {
    if (scrimView == null) {
      return;
    }
    MiniAppSession s = activeSession != null ? activeSession : animatingSession;
    float alpha = s != null ? MiniAppBubbleMath.scrimAlpha(s.openFactor, s.minimizeFactor) : 0f;
    scrimView.setAlpha(alpha);
    scrimView.setVisibility(alpha > 0.005f ? View.VISIBLE : View.GONE);
  }

  private int bubbleSizePx () {
    return Screen.dp(MiniAppBubbleMath.BUBBLE_SIZE_DP);
  }

  private int edgeMarginPx () {
    return Screen.dp(MiniAppBubbleMath.EDGE_MARGIN_DP);
  }

  private int stackGapPx () {
    return Screen.dp(MiniAppBubbleMath.STACK_GAP_DP);
  }

  private float minBubbleY () {
    return lastTopInset + Screen.dp(74f);
  }

  private float maxBubbleY (int parentHeight) {
    int size = bubbleSizePx();
    return Math.max(minBubbleY(), parentHeight - size - lastBottomInset - Screen.dp(82f));
  }

  private void layoutBubbles (boolean animate) {
    if (root == null) {
      return;
    }
    int parentW = root.getWidth() > 0 ? root.getWidth() : Screen.currentWidth();
    int parentH = root.getHeight() > 0 ? root.getHeight() : Screen.currentHeight();
    if (parentW <= 0 || parentH <= 0) {
      return;
    }
    int size = bubbleSizePx();
    int margin = edgeMarginPx();
    int gap = stackGapPx();
    float minX = margin;
    float maxX = Math.max(minX, parentW - size - margin);
    float minY = minBubbleY();
    float maxY = maxBubbleY(parentH);

    float anchorX = PipSpringMath.dockX(dockRightEdge, minX, maxX);
    float anchorY = PipSpringMath.verticalMargin((int) minY, parentH, size, lastBottomInset + Screen.dp(82f), dockVerticalFraction);
    lastBubbleX = anchorX;
    lastBubbleY = anchorY;

    List<MiniAppSession> minimized = new ArrayList<>();
    for (MiniAppSession s : sessions) {
      if (s.isMinimized && !s.isClosing) {
        minimized.add(s);
      }
    }
    int count = minimized.size();
    for (int i = 0; i < count; i++) {
      MiniAppSession s = minimized.get(i);
      float targetY = MiniAppBubbleMath.stackBubbleY(anchorY, i, size, gap, minY, maxY, count);
      s.bubbleX = anchorX;
      s.bubbleY = targetY;
      if (animate && s.bubbleView.getVisibility() == View.VISIBLE) {
        s.bubbleView.animate().x(anchorX).y(targetY).setDuration(180L).start();
      } else {
        s.bubbleView.animate().cancel();
        s.bubbleView.setX(anchorX);
        s.bubbleView.setY(targetY);
      }
    }
    // Keep non-minimized sessions anchored to the docked bubble slot so any minimize morph
    // (including direct state probes before minimizeSession()) always targets the right/left edge.
    float activeTargetY = MiniAppBubbleMath.stackBubbleY(anchorY, 0, size, gap, minY, maxY, Math.max(1, count + 1));
    for (MiniAppSession s : sessions) {
      if (!s.isMinimized && !s.isClosing) {
        s.bubbleX = anchorX;
        s.bubbleY = activeTargetY;
      }
    }
    if (dismissTarget != null) {
      FrameLayoutFix.LayoutParams dp = (FrameLayoutFix.LayoutParams) dismissTarget.getLayoutParams();
      int targetBottom = Screen.dp(MiniAppBubbleMath.DISMISS_BOTTOM_MARGIN_DP) + lastBottomInset;
      if (dp.bottomMargin != targetBottom) {
        dp.bottomMargin = targetBottom;
        dismissTarget.setLayoutParams(dp);
      }
    }
  }

  private void setDismissVisible (boolean visible, boolean highlighted) {
    if (dismissTarget == null) {
      return;
    }
    if (visible) {
      dismissTarget.setVisibility(View.VISIBLE);
      dismissTarget.bringToFront();
      dismissTarget.setHighlighted(highlighted);
      float scale = highlighted ? 1.18f : 1f;
      dismissTarget.animate().alpha(1f).scaleX(scale).scaleY(scale).translationY(0f).setDuration(180L).start();
    } else {
      dismissTarget.setHighlighted(false);
      dismissTarget.animate().alpha(0f).scaleX(0.75f).scaleY(0.75f).translationY(Screen.dp(24f)).setDuration(160L)
        .withEndAction(() -> {
          if (dismissTarget != null && dismissTarget.getAlpha() <= 0.01f) {
            dismissTarget.setVisibility(View.GONE);
          }
        }).start();
    }
  }

  @Override
  public void onActivityPause () { }

  @Override
  public void onActivityResume () {
    if (root != null) {
      onInsetsChanged();
    }
  }

  @Override
  public void onActivityDestroy () {
    destroyed = true;
    ThemeManager.instance().removeThemeListener(this);
    List<MiniAppSession> copy = new ArrayList<>(sessions);
    for (MiniAppSession s : copy) {
      destroySession(s);
    }
    if (root != null) {
      activity.removeFromRoot(root);
      root = null;
    }
  }

  @Override
  public void onActivityPermissionResult (int code, boolean granted) { }

  @Override
  public boolean needsTempUpdates () {
    return true;
  }

  @Override
  public void onThemeColorsChanged (boolean areTemp, ColorState state) {
    for (MiniAppSession s : sessions) {
      s.applyTheme();
    }
    if (dismissTarget != null) {
      dismissTarget.invalidate();
    }
  }

  // --- Root view that passes through touches except on expanded app or visible bubbles ---

  private final class OverlayRoot extends FrameLayoutFix implements RootFrameLayout.MarginModifier {
    public OverlayRoot (@NonNull Context context) {
      super(context);
    }

    @Override
    public void onApplyMarginInsets (View child, FrameLayout.LayoutParams params, Rect legacyInsets, Rect insets, Rect insetsWithoutIme) {
      // Span true edge-to-edge behind navigation bars; webHost & bubbles apply insets internally.
      Views.setMargins(params, 0, 0, 0, 0);
    }

    @Override
    protected void onSizeChanged (int w, int h, int oldw, int oldh) {
      super.onSizeChanged(w, h, oldw, oldh);
      if (w > 0 && h > 0) {
        post(() -> {
          updateInsetsFromActivity();
          layoutBubbles(false);
          for (MiniAppSession s : sessions) {
            if (!s.isMinimized) {
              s.applyVisualState(getWidth(), getHeight());
            }
          }
        });
      }
    }

    @Override
    public boolean onInterceptTouchEvent (MotionEvent ev) {
      return false;
    }

    @Override
    public boolean onTouchEvent (MotionEvent event) {
      return false;
    }
  }

  // --- Dismiss target circle at bottom center shown while dragging a bubble ---

  private static final class DismissTargetView extends View {
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable closeIcon;
    private boolean highlighted;

    public DismissTargetView (@NonNull Context context) {
      super(context);
      closeIcon = Drawables.get(getResources(), R.drawable.baseline_close_24);
      strokePaint.setStyle(Paint.Style.STROKE);
      strokePaint.setStrokeWidth(Screen.dp(1f));
    }

    public void setHighlighted (boolean highlighted) {
      if (this.highlighted != highlighted) {
        this.highlighted = highlighted;
        invalidate();
      }
    }

    @Override
    protected void onDraw (Canvas canvas) {
      float cx = getWidth() * 0.5f;
      float cy = getHeight() * 0.5f;
      float r = Math.min(cx, cy) - Screen.dp(1f);
      int baseFill = Theme.isDark() ? Color.argb(215, 28, 30, 34) : Color.argb(235, 250, 250, 252);
      int fill = highlighted ? Theme.getColor(ColorId.textNegative) : baseFill;
      fillPaint.setColor(fill);
      canvas.drawCircle(cx, cy, r, fillPaint);

      int stroke = highlighted
        ? ColorUtils.alphaColor(0.35f, Color.WHITE)
        : ColorUtils.alphaColor(Theme.isDark() ? 0.20f : 0.10f, Theme.isDark() ? Color.WHITE : Theme.getColor(ColorId.glassText));
      strokePaint.setColor(stroke);
      canvas.drawCircle(cx, cy, r, strokePaint);

      if (closeIcon != null) {
        Drawable d = closeIcon.mutate();
        int tint = highlighted ? Color.WHITE : Theme.getColor(ColorId.glassIcon);
        d.setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN);
        int iw = d.getIntrinsicWidth();
        int ih = d.getIntrinsicHeight();
        int l = Math.round(cx - iw * 0.5f);
        int t = Math.round(cy - ih * 0.5f);
        d.setBounds(l, t, l + iw, t + ih);
        d.draw(canvas);
      }
    }
  }

  private static AvatarPlaceholder createFallbackPlaceholder (@NonNull Tdlib tdlib, long botUserId, @Nullable String title) {
    String label = StringUtils.isEmpty(title) ? "App" : title;
    Letters letters = TD.getLetters(label);
    TdlibAccentColor accent = tdlib.cache().user(botUserId) != null
      ? tdlib.cache().userAccentColor(botUserId)
      : tdlib.accentColorForString(label);
    float radiusDp = (MiniAppBubbleMath.BUBBLE_SIZE_DP - 4f) * 0.5f;
    return new AvatarPlaceholder(radiusDp, new AvatarPlaceholder.Metadata(accent, letters), null);
  }

  // --- Circular bot avatar with Telegram monogram fallback when user isn't cached ---

  private static final class BotAvatarView extends FrameLayoutFix {
    private final Tdlib tdlib;
    private final long botUserId;
    private final AvatarView avatarView;
    private AvatarPlaceholder fallback;

    BotAvatarView (@NonNull Context context, @NonNull Tdlib tdlib, long botUserId, @Nullable String title) {
      super(context);
      this.tdlib = tdlib;
      this.botUserId = botUserId;
      setWillNotDraw(false);
      this.fallback = createFallbackPlaceholder(tdlib, botUserId, title);
      this.avatarView = new AvatarView(context);
      this.avatarView.setUser(tdlib, botUserId, false);
      addView(avatarView, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
    }

    void updateTitle (@Nullable String title) {
      this.fallback = createFallbackPlaceholder(tdlib, botUserId, title);
      invalidate();
    }

    void performDestroy () {
      avatarView.performDestroy();
    }

    @Override
    protected void onDraw (Canvas canvas) {
      if (avatarView.getUserId() == 0 && fallback != null) {
        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;
        float r = Math.min(cx, cy);
        if (r > 0f) {
          fallback.draw(canvas, cx, cy, 1f, r, true);
        }
      }
    }
  }

  // --- Floating circular bubble representing a minimized mini-app ---

  private final class BubbleView extends FrameLayoutFix {
    private final MiniAppSession session;
    private final BotAvatarView avatarView;
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DampedSpring springX = new DampedSpring();
    private final DampedSpring springY = new DampedSpring();
    private VelocityTracker velocityTracker;
    private boolean dragging;
    private boolean movedPastSlop;
    private boolean inDismiss;
    private boolean springRunning;
    private long lastSpringTime;
    private float downRawX, downRawY, startX, startY;
    private final int touchSlop;

    private final Runnable springRunnable = new Runnable() {
      @Override
      public void run () {
        if (!springRunning) {
          return;
        }
        long now = SystemClock.uptimeMillis();
        float dt = lastSpringTime == 0 ? 1f / 60f : (now - lastSpringTime) / 1000f;
        lastSpringTime = now;
        boolean mx = springX.step(dt);
        boolean my = springY.step(dt);
        setX(springX.value);
        setY(springY.value);
        session.bubbleX = springX.value;
        session.bubbleY = springY.value;
        if (mx || my) {
          postOnAnimation(this);
        } else {
          springRunning = false;
          layoutBubbles(true);
        }
      }
    };

    public BubbleView (@NonNull Context context, MiniAppSession session) {
      super(context);
      this.session = session;
      this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
      setWillNotDraw(false);
      setClipChildren(false);
      setClipToPadding(false);

      avatarView = new BotAvatarView(context, session.tdlib, session.botUserId, session.displayTitle);
      int pad = Screen.dp(2f);
      FrameLayoutFix.LayoutParams ap = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
      ap.setMargins(pad, pad, pad, pad);
      addView(avatarView, ap);

      ringPaint.setStyle(Paint.Style.STROKE);
    }

    void updateTitle (@Nullable String title) {
      avatarView.updateTitle(title);
    }

    void performDestroy () {
      avatarView.performDestroy();
    }

    @Override
    protected void onDraw (Canvas canvas) {
      float cx = getWidth() * 0.5f;
      float cy = getHeight() * 0.5f;
      float r = Math.min(cx, cy) - Screen.dp(1f);
      // Soft neutral drop shadow so the bubble lifts cleanly over any chat or wallpaper.
      shadowPaint.setColor(Color.argb(Theme.isDark() ? 80 : 38, 0, 0, 0));
      canvas.drawCircle(cx, cy + Screen.dp(2f), r, shadowPaint);
      // Crisp backing ring matching Frogram X glass borders.
      shadowPaint.setColor(Theme.isDark() ? Color.argb(220, 24, 26, 30) : Color.WHITE);
      canvas.drawCircle(cx, cy, r, shadowPaint);
    }

    @Override
    protected void dispatchDraw (Canvas canvas) {
      super.dispatchDraw(canvas);
      float cx = getWidth() * 0.5f;
      float cy = getHeight() * 0.5f;
      float stroke = Screen.dp(Theme.isDark() ? 1.25f : 0.75f);
      ringPaint.setStrokeWidth(stroke);
      ringPaint.setColor(Theme.isDark()
        ? Color.argb(64, 255, 255, 255)
        : ColorUtils.alphaColor(0.14f, Theme.getColor(ColorId.glassText)));
      canvas.drawCircle(cx, cy, Math.min(cx, cy) - Screen.dp(1f) - stroke * 0.5f, ringPaint);
    }

    @Override
    public boolean onTouchEvent (MotionEvent ev) {
      switch (ev.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
          stopSpring();
          downRawX = ev.getRawX();
          downRawY = ev.getRawY();
          startX = getX();
          startY = getY();
          dragging = true;
          movedPastSlop = false;
          inDismiss = false;
          if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
          velocityTracker.clear();
          velocityTracker.addMovement(ev);
          animate().scaleX(0.94f).scaleY(0.94f).setDuration(100L).start();
          return true;

        case MotionEvent.ACTION_MOVE:
          if (!dragging) return false;
          if (velocityTracker != null) velocityTracker.addMovement(ev);
          float dx = ev.getRawX() - downRawX;
          float dy = ev.getRawY() - downRawY;
          if (!movedPastSlop && (dx * dx + dy * dy) > touchSlop * touchSlop) {
            movedPastSlop = true;
            bringToFront();
            setDismissVisible(true, false);
          }
          if (movedPastSlop) {
            float nx = startX + dx;
            float ny = startY + dy;
            setX(nx);
            setY(ny);
            session.bubbleX = nx;
            session.bubbleY = ny;
            boolean hit = checkDismissZone(nx, ny);
            if (hit != inDismiss) {
              inDismiss = hit;
              setDismissVisible(true, hit);
              if (hit) {
                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
              }
            }
          }
          return true;

        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL:
          if (!dragging) return false;
          dragging = false;
          float vx = 0f, vy = 0f;
          if (velocityTracker != null) {
            velocityTracker.addMovement(ev);
            velocityTracker.computeCurrentVelocity(1000, Screen.dp(3200f));
            vx = velocityTracker.getXVelocity();
            vy = velocityTracker.getYVelocity();
            velocityTracker.recycle();
            velocityTracker = null;
          }
          animate().scaleX(1f).scaleY(1f).setDuration(120L).start();
          if (!movedPastSlop) {
            setDismissVisible(false, false);
            if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
              restoreSession(session);
            }
            return true;
          }
          setDismissVisible(false, false);
          if (ev.getActionMasked() == MotionEvent.ACTION_UP && inDismiss) {
            destroySession(session);
            return true;
          }
          settleToNearestEdge(vx, vy);
          return true;
      }
      return false;
    }

    private boolean checkDismissZone (float nx, float ny) {
      if (dismissTarget == null || dismissTarget.getWidth() <= 0) {
        return false;
      }
      float bCx = nx + getWidth() * 0.5f;
      float bCy = ny + getHeight() * 0.5f;
      float dCx = dismissTarget.getX() + dismissTarget.getWidth() * 0.5f;
      float dCy = dismissTarget.getY() + dismissTarget.getHeight() * 0.5f;
      return MiniAppBubbleMath.isInDismissZone(bCx, bCy, dCx, dCy, Screen.dp(MiniAppBubbleMath.DISMISS_CAPTURE_RADIUS_DP));
    }

    private void settleToNearestEdge (float vx, float vy) {
      int parentW = root != null ? root.getWidth() : Screen.currentWidth();
      int parentH = root != null ? root.getHeight() : Screen.currentHeight();
      int size = bubbleSizePx();
      int margin = edgeMarginPx();
      float minX = margin;
      float maxX = Math.max(minX, parentW - size - margin);
      float minY = minBubbleY();
      float maxY = maxBubbleY(parentH);

      boolean right = PipSpringMath.pickRightEdge(getX(), vx, size, parentW, LOOKAHEAD_X_SEC);
      float targetX = PipSpringMath.dockX(right, minX, maxX);
      float targetY = PipSpringMath.clampTargetY(getY(), vy, minY, maxY, LOOKAHEAD_Y_SEC);

      dockRightEdge = right;
      dockVerticalFraction = PipSpringMath.verticalFraction(targetY, minY, maxY);

      springX.reset(getX());
      springX.setVelocity(vx);
      springX.target = targetX;

      springY.reset(getY());
      springY.setVelocity(vy);
      springY.target = targetY;

      lastSpringTime = SystemClock.uptimeMillis();
      if (!springRunning) {
        springRunning = true;
        postOnAnimation(springRunnable);
      }
    }

    private void stopSpring () {
      if (springRunning) {
        springRunning = false;
        removeCallbacks(springRunnable);
      }
    }

    @Override
    protected void onDetachedFromWindow () {
      super.onDetachedFromWindow();
      stopSpring();
      if (velocityTracker != null) {
        velocityTracker.recycle();
        velocityTracker = null;
      }
    }
  }

  // --- Per-mini-app live session ---

  private final class MiniAppSession implements MiniAppController.MiniAppHost {
    final Tdlib tdlib;
    final long botUserId;
    final long launchId;
    final MiniAppController controller;

    MorphCardLayout cardContainer;
    ScrollRevealHost webHost;
    View webContent;
    MiniAppHeaderBackdropView backdropView;
    MiniAppHeaderView headerView;
    BotAvatarView morphAvatar;
    BubbleView bubbleView;

    @Nullable String displayTitle;
    long lastUsedAt;
    float openFactor = 1f;
    float minimizeFactor = 0f;
    float revealOffset;
    boolean revealInitialized;
    boolean scrollUnderActive;
    float bubbleX;
    float bubbleY;
    boolean isMinimized;
    boolean isClosing;
    @Nullable ValueAnimator openAnimator;
    @Nullable ValueAnimator morphAnimator;
    @Nullable ValueAnimator revealAnimator;

    private final Runnable delayedSampleRunnable;
    private final Runnable realtimeTickRunnable;
    private long realtimeUntilMs;
    private boolean realtimeRunning;
    private long lastAmbientTickMs;
    private final Runnable ambientRefreshRunnable;

    MiniAppSession (Tdlib tdlib, long botUserId, long launchId, @Nullable String displayTitle, MiniAppController controller) {
      this.tdlib = tdlib;
      this.botUserId = botUserId;
      this.launchId = launchId;
      this.displayTitle = displayTitle;
      this.controller = controller;
      this.delayedSampleRunnable = () -> {
        if (!isClosing && !isMinimized && backdropView != null && this.controller.getWebView() != null) {
          backdropView.sampleFromWebView(this.controller.getWebView(), true);
        }
      };
      this.realtimeTickRunnable = new Runnable() {
        @Override
        public void run () {
          if (isClosing || isMinimized || backdropView == null) {
            realtimeRunning = false;
            return;
          }
          WebView wv = MiniAppSession.this.controller.getWebView();
          if (wv != null) {
            backdropView.sampleFromWebView(wv, false);
          }
          if (headerView != null) {
            headerView.invalidateBackdrop();
          }
          if (SystemClock.uptimeMillis() < realtimeUntilMs) {
            backdropView.postOnAnimation(this);
          } else {
            realtimeRunning = false;
          }
        }
      };
      this.ambientRefreshRunnable = new Runnable() {
        @Override
        public void run () {
          if (isClosing || isMinimized || backdropView == null) {
            return;
          }
          long now = SystemClock.uptimeMillis();
          if (!realtimeRunning && now - lastAmbientTickMs >= 110L) {
            lastAmbientTickMs = now;
            WebView wv = MiniAppSession.this.controller.getWebView();
            if (wv != null && revealOffset > 0.5f) {
              backdropView.sampleFromWebView(wv, false);
            }
          }
          backdropView.postDelayed(this, 140L);
        }
      };
    }

    void startRealtimeBackdropPulse (long durationMs) {
      if (isClosing || isMinimized || backdropView == null) {
        return;
      }
      long target = SystemClock.uptimeMillis() + Math.max(120L, durationMs);
      if (target > realtimeUntilMs) {
        realtimeUntilMs = target;
      }
      if (!realtimeRunning) {
        realtimeRunning = true;
        backdropView.postOnAnimation(realtimeTickRunnable);
      }
    }

    void startAmbientLoop () {
      if (backdropView == null || isClosing || isMinimized) return;
      backdropView.removeCallbacks(ambientRefreshRunnable);
      backdropView.postDelayed(ambientRefreshRunnable, 140L);
    }

    void stopAmbientLoop () {
      if (backdropView == null) return;
      realtimeRunning = false;
      backdropView.removeCallbacks(realtimeTickRunnable);
      backdropView.removeCallbacks(ambientRefreshRunnable);
      backdropView.removeCallbacks(delayedSampleRunnable);
    }

    int headerHeightPx () {
      return headerView != null ? headerView.getLogicalBottom() : lastTopInset + Screen.dp(56f + GlassStyle.HEADER_OVERFLOW_DP);
    }

    void attachViews (OverlayRoot root) {
      cardContainer = new MorphCardLayout(activity);
      cardContainer.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

      webHost = new ScrollRevealHost(activity, this);
      webContent = controller.getValue();
      webHost.addView(webContent, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

      backdropView = new MiniAppHeaderBackdropView(activity);
      webHost.addView(backdropView, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(88f), Gravity.TOP));

      headerView = new MiniAppHeaderView(activity, webHost, webHost::drawForGlass, new MiniAppHeaderView.Delegate() {
        @Override public void onMiniAppCloseClick () {
          if (controller.canRequestCloseConfirmation()) {
            controller.confirmClose(() -> closeSession(MiniAppSession.this, true));
          } else {
            closeSession(MiniAppSession.this, true);
          }
        }
        @Override public void onMiniAppBackClick () {
          controller.handleHeaderBackClick();
        }
        @Override public void onMiniAppMinimizeClick () {
          minimizeSession(MiniAppSession.this);
        }
      });
      headerView.setTopInset(lastTopInset);
      headerView.setTitle(controller.getInitialTitle());
      headerView.setSubtitle(controller.getInitialSubtitle());

      backdropView.setOnUpdatedListener(() -> {
        if (headerView != null) {
          headerView.updateBackdropLuminance(backdropView.getDominantLuminance());
          headerView.invalidateBackdrop();
        }
      });

      WebView wv = controller.getWebView();
      if (wv != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
        wv.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
          if (isClosing || isMinimized) return;
          if (headerView != null) {
            headerView.invalidateBackdrop();
          }
          startRealtimeBackdropPulse(320L);
          if (scrollY > 0 && revealOffset > 0.5f && !webHost.isDraggingReveal()) {
            animateRevealTo(0f);
          } else if (scrollY == 0 && revealOffset < headerHeightPx() - 0.5f && !webHost.isDraggingReveal() && oldScrollY > 0) {
            animateRevealTo(headerHeightPx());
          }
        });
      }

      // webHost spans from top edge (0) behind the floating glass header down to bottomInset.
      FrameLayoutFix.LayoutParams webParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
      webParams.topMargin = 0;
      cardContainer.addView(webHost, webParams);
      cardContainer.addView(headerView, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

      int bSize = bubbleSizePx();
      int innerSize = Math.max(1, bSize - Screen.dp(4f));
      morphAvatar = new BotAvatarView(activity, tdlib, botUserId, displayTitle);
      morphAvatar.setAlpha(0f);
      morphAvatar.setVisibility(View.GONE);
      cardContainer.addView(morphAvatar, FrameLayoutFix.newParams(innerSize, innerSize, Gravity.TOP | Gravity.LEFT));

      root.addView(cardContainer);

      bubbleView = new BubbleView(activity, this);
      bubbleView.setVisibility(View.GONE);
      root.addView(bubbleView, FrameLayoutFix.newParams(bSize, bSize, Gravity.TOP | Gravity.LEFT));

      syncHeaderInsetLayout();
      applyBottomInset(lastImeInset > 0 ? lastImeInset : lastBottomInset);
      startAmbientLoop();
    }

    void syncHeaderInsetLayout () {
      if (backdropView == null || webContent == null || headerView == null) {
        return;
      }
      int h = headerHeightPx();
      FrameLayoutFix.LayoutParams bp = (FrameLayoutFix.LayoutParams) backdropView.getLayoutParams();
      if (bp.height != h) {
        bp.height = h;
        backdropView.setLayoutParams(bp);
      }
      if (!revealInitialized) {
        revealInitialized = true;
        revealOffset = h;
      } else {
        revealOffset = MiniAppBubbleMath.clampRevealOffset(revealOffset, h);
      }
      applyRevealState(scrollUnderActive);
    }

    void setRevealOffset (float offset, boolean scrollUnder) {
      int h = headerHeightPx();
      revealOffset = MiniAppBubbleMath.clampRevealOffset(offset, h);
      scrollUnderActive = scrollUnder;
      applyRevealState(scrollUnder);
    }

    void applyRevealState (boolean scrollUnder) {
      if (webContent == null || backdropView == null) {
        return;
      }
      int h = headerHeightPx();
      float clamped = MiniAppBubbleMath.clampRevealOffset(revealOffset, h);
      revealOffset = clamped;
      scrollUnderActive = scrollUnder;

      FrameLayoutFix.LayoutParams cp = (FrameLayoutFix.LayoutParams) webContent.getLayoutParams();
      if (scrollUnder) {
        // Full-height content scrolls smoothly underneath the translucent floating glass header.
        if (cp.topMargin != 0) {
          cp.topMargin = 0;
          webContent.setLayoutParams(cp);
        }
        webContent.setTranslationY(clamped);
      } else {
        // Settled resting state: keep both top (fixed; top: 0) and bottom (fixed; bottom: 0) fully reachable.
        if (cp.topMargin != h) {
          cp.topMargin = h;
          webContent.setLayoutParams(cp);
        }
        webContent.setTranslationY(0f);
      }

      float fraction = h > 0 ? clamped / (float) h : 0f;
      backdropView.setTranslationY(clamped - h);
      backdropView.setAlpha(MiniAppBubbleMath.clamp(fraction, 0f, 1f));
      backdropView.setVisibility(fraction > 0.005f ? View.VISIBLE : View.GONE);
      if (headerView != null) {
        headerView.invalidateBackdrop();
      }
    }

    void animateRevealTo (float target) {
      cancelRevealAnimator();
      int h = headerHeightPx();
      float end = MiniAppBubbleMath.clampRevealOffset(target, h);
      float start = revealOffset;
      if (Math.abs(end - start) < 0.5f) {
        applyRevealState(end < h - 0.5f);
        return;
      }
      scrollUnderActive = true;
      applyRevealState(true);
      ValueAnimator anim = ValueAnimator.ofFloat(start, end);
      anim.setDuration(190L);
      anim.setInterpolator(me.vkryl.android.AnimatorUtils.DECELERATE_INTERPOLATOR);
      anim.addUpdateListener(a -> {
        revealOffset = (Float) a.getAnimatedValue();
        applyRevealState(true);
      });
      anim.addListener(new AnimatorListenerAdapter() {
        private boolean cancelled;
        @Override public void onAnimationCancel (Animator animation) { cancelled = true; }
        @Override public void onAnimationEnd (Animator animation) {
          revealAnimator = null;
          if (!cancelled && end >= h - 0.5f && controller.getContentScrollY() == 0) {
            applyRevealState(false);
          }
        }
      });
      revealAnimator = anim;
      anim.start();
    }

    void cancelRevealAnimator () {
      if (revealAnimator != null) {
        revealAnimator.cancel();
        revealAnimator = null;
      }
    }

    void scheduleBackdropSample (boolean force) {
      if (backdropView == null || isClosing) {
        return;
      }
      backdropView.removeCallbacks(delayedSampleRunnable);
      WebView wv = controller.getWebView();
      if (wv != null) {
        backdropView.sampleFromWebView(wv, force);
        if (force) {
          startRealtimeBackdropPulse(520L);
          startAmbientLoop();
          backdropView.postDelayed(delayedSampleRunnable, 260L);
          if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            try {
              wv.postVisualStateCallback(SystemClock.uptimeMillis(), new WebView.VisualStateCallback() {
                @Override
                public void onComplete (long requestId) {
                  if (!isClosing && backdropView != null && controller.getWebView() != null) {
                    backdropView.sampleFromWebView(controller.getWebView(), true);
                  }
                }
              });
            } catch (Throwable ignored) { }
          }
        }
      }
    }

    void applyBottomInset (int bottomInset) {
      if (webHost == null) {
        return;
      }
      FrameLayoutFix.LayoutParams lp = (FrameLayoutFix.LayoutParams) webHost.getLayoutParams();
      if (lp.bottomMargin != bottomInset || lp.topMargin != 0) {
        lp.bottomMargin = bottomInset;
        lp.topMargin = 0;
        webHost.setLayoutParams(lp);
      }
      syncHeaderInsetLayout();
      controller.notifyOverlayViewportChanged();
    }

    void applyVisualState (int parentW, int parentH) {
      if (cardContainer == null || parentW <= 0 || parentH <= 0) {
        return;
      }
      int bSize = bubbleSizePx();
      float o = openFactor;
      float m = minimizeFactor;
      float openEase = MiniAppBubbleMath.easeOutCubic(o);
      float fullRadius = (1f - openEase) * Screen.dp(GlassStyle.RADIUS_DP);

      // Compute morph rect (full screen -> target bubble rect).
      float left = MiniAppBubbleMath.morphEdge(0f, bubbleX, m);
      float top = MiniAppBubbleMath.morphEdge(0f, bubbleY, m);
      float right = MiniAppBubbleMath.morphEdge(parentW, bubbleX + bSize, m);
      float bottom = MiniAppBubbleMath.morphEdge(parentH, bubbleY + bSize, m);
      float radius = MiniAppBubbleMath.morphCornerRadius(m, fullRadius, bSize);

      cardContainer.setTranslationY((1f - openEase) * Screen.dp(44f));
      float openScale = MiniAppBubbleMath.lerp(0.95f, 1f, openEase);
      cardContainer.setScaleX(openScale);
      cardContainer.setScaleY(openScale);
      cardContainer.setAlpha(MiniAppBubbleMath.smooth(o / 0.50f));
      cardContainer.setClipRect(left, top, right, bottom, radius);

      // Transform WebView content around its own laid-out center inside the morphing clip.
      // Scale translation by m so m == 0 always keeps webHost exactly below headerView.
      float whW = webHost.getWidth() > 0 ? webHost.getWidth() : parentW;
      float whH = webHost.getHeight() > 0 ? webHost.getHeight() : Math.max(1f, parentH - headerView.getLogicalBottom());
      float whLeft = webHost.getWidth() > 0 ? webHost.getLeft() : 0f;
      float whTop = webHost.getHeight() > 0 ? webHost.getTop() : headerView.getLogicalBottom();
      float contentScale = MiniAppBubbleMath.lerp(1f, 0.36f, m);
      webHost.setPivotX(whW * 0.5f);
      webHost.setPivotY(whH * 0.5f);
      webHost.setScaleX(contentScale);
      webHost.setScaleY(contentScale);
      float targetTx = (left + right) * 0.5f - (whLeft + whW * 0.5f);
      float targetTy = (top + bottom) * 0.5f - (whTop + whH * 0.5f);
      webHost.setTranslationX(targetTx * m);
      webHost.setTranslationY(targetTy * m);
      webHost.setAlpha(MiniAppBubbleMath.contentAlpha(m));

      // Transform floating glass header pill.
      float openShellScale = MiniAppBubbleMath.openShellScaleX(o);
      float headerReveal = MiniAppBubbleMath.smooth((o - 0.14f) / 0.72f);
      float headerMorphAlpha = MiniAppBubbleMath.headerShellAlpha(m);
      float controlsAlpha = headerReveal * MiniAppBubbleMath.headerControlsAlpha(m);
      float chevronAlpha = headerReveal * MiniAppBubbleMath.headerChevronAlpha(m);
      float chevronShiftY = Screen.dp(10f) * m + (1f - openEase) * Screen.dp(-6f);
      float headerScaleX = openShellScale * MiniAppBubbleMath.lerp(1f, Math.max(0.25f, (right - left) / Math.max(1f, parentW)), m);
      headerView.setTranslationX((left + right - parentW) * 0.5f);
      headerView.setTranslationY(top + (1f - openEase) * Screen.dp(-10f));
      headerView.setTransitionState(headerScaleX, headerMorphAlpha, controlsAlpha, chevronAlpha, chevronShiftY);

      // Cross-fade bot avatar overlay inside the shrinking circle (matches BubbleView inner diameter).
      float avatarAlpha = MiniAppBubbleMath.avatarOverlayAlpha(m);
      if (avatarAlpha > 0.005f) {
        int innerSize = Math.max(1, bSize - Screen.dp(4f));
        morphAvatar.setVisibility(View.VISIBLE);
        float marginFactor = MiniAppBubbleMath.lerp(0.86f, 1f, m);
        float size = Math.max(innerSize, Math.min(right - left, bottom - top) * marginFactor - Screen.dp(4f));
        float avatarScale = size / innerSize;
        morphAvatar.setX((left + right - innerSize) * 0.5f);
        morphAvatar.setY((top + bottom - innerSize) * 0.5f);
        morphAvatar.setScaleX(avatarScale);
        morphAvatar.setScaleY(avatarScale);
        morphAvatar.setAlpha(avatarAlpha);
      } else {
        morphAvatar.setVisibility(View.GONE);
      }
    }

    void applyTheme () {
      if (cardContainer != null) {
        cardContainer.invalidate();
      }
      if (headerView != null) {
        headerView.applyTheme();
      }
      if (backdropView != null) {
        backdropView.applyTheme();
        scheduleBackdropSample(true);
      }
      if (morphAvatar != null) {
        morphAvatar.invalidate();
      }
      if (bubbleView != null) {
        bubbleView.invalidate();
      }
      controller.notifyThemeChanged();
    }

    void hideKeyboard () {
      Keyboard.hide(cardContainer);
    }

    void cancelAnimators () {
      if (openAnimator != null) {
        openAnimator.cancel();
        openAnimator = null;
      }
      if (morphAnimator != null) {
        morphAnimator.cancel();
        morphAnimator = null;
      }
      cancelRevealAnimator();
      stopAmbientLoop();
    }

    void detachAndDestroy () {
      if (backdropView != null) {
        stopAmbientLoop();
        backdropView.release();
      }
      if (cardContainer != null && cardContainer.getParent() instanceof ViewGroup) {
        ((ViewGroup) cardContainer.getParent()).removeView(cardContainer);
      }
      if (bubbleView != null) {
        bubbleView.performDestroy();
        if (bubbleView.getParent() instanceof ViewGroup) {
          ((ViewGroup) bubbleView.getParent()).removeView(bubbleView);
        }
      }
      if (headerView != null) {
        headerView.release();
      }
      if (morphAvatar != null) {
        morphAvatar.performDestroy();
      }
      controller.destroy();
    }

    @Override public void closeMiniApp () {
      closeSession(this, true);
    }

    @Override public void minimizeMiniApp () {
      minimizeSession(this);
    }

    @Override public void updateHeaderProgress (float progress) {
      if (headerView != null) {
        headerView.setProgress(progress);
      }
      if (progress >= 0.99f) {
        scheduleBackdropSample(true);
      }
    }

    @Override public void updateHeaderBackEnabled (boolean enabled) {
      if (headerView != null) {
        headerView.setBackEnabled(enabled);
      }
    }

    @Override public void updateHeaderTitles (@Nullable CharSequence title, @Nullable CharSequence subtitle) {
      if (headerView != null) {
        if (title != null) {
          headerView.setTitle(title);
          displayTitle = title.toString();
          if (morphAvatar != null) morphAvatar.updateTitle(displayTitle);
          if (bubbleView != null) bubbleView.updateTitle(displayTitle);
        }
        headerView.setSubtitle(subtitle);
      }
    }

    @Override public void onHeaderColorHint (int color) {
      if (backdropView != null) {
        backdropView.setExplicitHeaderColor(color);
      }
    }

    @Override public void onPageContentReady () {
      scheduleBackdropSample(true);
    }

    @Override public void onPageScrollChanged (int scrollTop, boolean canScrollDown) {
      if (isClosing || isMinimized) {
        return;
      }
      startRealtimeBackdropPulse(280L);
      if (scrollTop > 0 && revealOffset > 0.5f && !webHost.isDraggingReveal()) {
        animateRevealTo(0f);
      } else if (scrollTop == 0 && revealOffset < headerHeightPx() - 0.5f && !webHost.isDraggingReveal()) {
        animateRevealTo(headerHeightPx());
      }
    }
  }

  /**
   * Hosts the live WebView and ambient top backdrop strip so vertical scrolling smoothly tucks
   * the page behind the translucent floating glass header when scrolling is available, while
   * keeping top/bottom fixed elements completely reachable at rest.
   */
  private static final class ScrollRevealHost extends FrameLayoutFix {
    private final MiniAppSession session;
    private final int touchSlop;
    private float downX, downY, lastY;
    private boolean draggingReveal;
    private boolean cancelledChild;

    ScrollRevealHost (@NonNull Context context, MiniAppSession session) {
      super(context);
      this.session = session;
      this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    public void drawForGlass (Canvas canvas) {
      // Paint the live ambient backdrop and real WebView content into ChatGlassDrawable's
      // low-resolution blur sample so the floating pill truly refracts page colors & scroll!
      int base = session.backdropView != null
        ? session.backdropView.getDominantColor()
        : Theme.getColor(ColorId.background);
      canvas.drawColor(base);

      WebView wv = session.controller.getWebView();
      if (wv != null && wv.getWidth() > 0 && wv.getHeight() > 0 && session.webContent != null) {
        int save = canvas.save();
        float offsetY = session.webContent.getTop() + session.webContent.getTranslationY();
        canvas.translate(session.webContent.getLeft(), offsetY);
        wv.draw(canvas);
        canvas.restoreToCount(save);
      }

      if (session.backdropView != null
          && session.backdropView.getVisibility() == View.VISIBLE
          && session.backdropView.getAlpha() > 0.005f) {
        int save = canvas.save();
        canvas.translate(0f, session.backdropView.getTranslationY());
        session.backdropView.drawContent(canvas, session.backdropView.getAlpha());
        canvas.restoreToCount(save);
      }
    }

    boolean isDraggingReveal () {
      return draggingReveal;
    }

    @Override
    public boolean dispatchTouchEvent (MotionEvent ev) {
      if (session.isClosing || session.isMinimized || session.minimizeFactor > 0.01f) {
        return super.dispatchTouchEvent(ev);
      }
      int action = ev.getActionMasked();
      if (action == MotionEvent.ACTION_DOWN) {
        session.cancelRevealAnimator();
        downX = ev.getX();
        downY = ev.getY();
        lastY = downY;
        draggingReveal = false;
        cancelledChild = false;
        return super.dispatchTouchEvent(ev);
      }
      if (action == MotionEvent.ACTION_MOVE) {
        session.startRealtimeBackdropPulse(400L);
        float y = ev.getY();
        float x = ev.getX();
        float dy = y - lastY;
        lastY = y;
        float totalDx = Math.abs(x - downX);
        float totalDy = Math.abs(y - downY);
        int maxH = session.headerHeightPx();
        boolean canScrollDown = session.controller.canContentScrollDown();
        int scrollY = session.controller.getContentScrollY();

        if (!draggingReveal && totalDy > touchSlop && totalDy > totalDx * 1.15f) {
          if (dy < 0f && session.revealOffset > 0.5f && canScrollDown) {
            draggingReveal = true;
          } else if (dy > 0f && session.revealOffset < maxH - 0.5f && scrollY == 0) {
            draggingReveal = true;
          }
        }

        if (draggingReveal) {
          if (!cancelledChild) {
            cancelledChild = true;
            MotionEvent cancel = MotionEvent.obtain(ev);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
          }
          float prev = session.revealOffset;
          float next = MiniAppBubbleMath.clampRevealOffset(prev + dy, maxH);
          float consumed = next - prev;
          float leftover = dy - consumed;
          session.setRevealOffset(next, true);
          WebView wv = session.controller.getWebView();
          if (wv != null && Math.abs(leftover) > 0.5f) {
            if (leftover < 0f && wv.canScrollVertically(1)) {
              wv.scrollBy(0, Math.round(-leftover));
            } else if (leftover > 0f && wv.getScrollY() > 0) {
              wv.scrollBy(0, Math.round(-leftover));
            }
          }
          return true;
        }
        return super.dispatchTouchEvent(ev);
      }
      if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        session.startRealtimeBackdropPulse(600L);
        boolean wasDragging = draggingReveal;
        draggingReveal = false;
        cancelledChild = false;
        if (wasDragging) {
          int maxH = session.headerHeightPx();
          if (session.revealOffset > 0.5f && session.revealOffset < maxH - 0.5f) {
            session.animateRevealTo(session.revealOffset < maxH * 0.5f ? 0f : maxH);
          } else if (session.revealOffset >= maxH - 0.5f && session.controller.getContentScrollY() == 0) {
            session.applyRevealState(false);
          }
          return true;
        }
      }
      return super.dispatchTouchEvent(ev);
    }
  }

  /** Rounded clipping container for smooth open/close/minimize/restore morphs. */
  private static final class MorphCardLayout extends FrameLayoutFix {
    private final RectF clipRect = new RectF();
    private final Path clipPath = new Path();
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float cornerRadius;
    private boolean hasClip;

    public MorphCardLayout (@NonNull Context context) {
      super(context);
      setWillNotDraw(false);
    }

    void setClipRect (float left, float top, float right, float bottom, float radius) {
      clipRect.set(left, top, right, bottom);
      cornerRadius = radius;
      hasClip = right > left && bottom > top && (left > 0f || top > 0f || right < getWidth() || bottom < getHeight() || radius > 0.5f);
      invalidate();
    }

    @Override
    protected void dispatchDraw (Canvas canvas) {
      int save = -1;
      if (hasClip) {
        save = canvas.save();
        clipPath.reset();
        clipPath.addRoundRect(clipRect, cornerRadius, cornerRadius, Path.Direction.CW);
        canvas.clipPath(clipPath);
        bgPaint.setColor(Theme.getColor(ColorId.background));
        canvas.drawPath(clipPath, bgPaint);
      } else {
        canvas.drawColor(Theme.getColor(ColorId.background));
      }
      super.dispatchDraw(canvas);
      if (save != -1) {
        canvas.restoreToCount(save);
      }
    }
  }
}
