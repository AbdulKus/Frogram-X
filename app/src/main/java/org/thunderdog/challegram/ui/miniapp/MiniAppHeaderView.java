/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.miniapp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.widget.ChatGlassDrawable;
import org.thunderdog.challegram.widget.EmojiTextView;
import org.thunderdog.challegram.widget.GlassPageHeader;
import org.thunderdog.challegram.widget.GlassRippleDrawable;
import org.thunderdog.challegram.widget.GlassStyle;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;

/**
 * Floating liquid-glass header bar for Telegram Mini Apps.
 * Layout (mirrored in RTL): [Close ×] [Back ←] [Title / Subtitle] [Minimize ⌄]
 * Matches docs/GLASS_DESIGN.md: 8dp side margins, statusInset + 3dp top, 26dp capsule radius,
 * 44dp circular GlassRippleDrawable icon feedback, semantic glass colors, and subtle progress pill.
 */
public class MiniAppHeaderView extends FrameLayoutFix implements FactorAnimator.Target {
  public interface Delegate {
    void onMiniAppCloseClick ();
    void onMiniAppBackClick ();
    void onMiniAppMinimizeClick ();
  }

  private static final int ANIM_PROGRESS = 0;

  private final ImageView closeButton;
  private final ImageView backButton;
  private final ImageView minimizeButton;
  private final EmojiTextView titleView;
  private final EmojiTextView subtitleView;
  private final FrameLayoutFix shellContent;
  private final GlassPageHeader glass;
  private final Paint progressTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint progressFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF progressRect = new RectF();
  private final FactorAnimator progressAnimator = new FactorAnimator(ANIM_PROGRESS, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 220L, 0f);

  private final Delegate delegate;
  private int topInset;
  private boolean backEnabled;
  private float progressValue;
  private float progressAlpha;
  private float shellScaleX = 1f;
  private float shellAlpha = 1f;
  private float controlsAlpha = 1f;
  private float chevronAlpha = 1f;
  private float chevronShiftY = 0f;
  private int currentIconColor;
  private int currentTextColor;
  private int currentSubtitleColor;
  private int currentRippleColor;

  public MiniAppHeaderView (@NonNull Context context, @NonNull View backdropContent, @NonNull Delegate delegate) {
    this(context, backdropContent, null, delegate);
  }

  public MiniAppHeaderView (@NonNull Context context, @NonNull View backdropContent, @Nullable ChatGlassDrawable.VideoLayer backdropLayer, @NonNull Delegate delegate) {
    super(context);
    this.delegate = delegate;
    setWillNotDraw(false);
    setClipChildren(false);
    setClipToPadding(false);

    glass = new GlassPageHeader(backdropContent, this, backdropLayer);
    glass.setStatusBarScrimEnabled(false);
    glass.setVeilAlpha(Theme.isDark() ? 0.36f : MiniAppBubbleMath.miniAppLightVeil(0.95f));

    shellContent = new FrameLayoutFix(context) {
      @Override
      protected void dispatchDraw (Canvas canvas) {
        super.dispatchDraw(canvas);
        if (progressAlpha > 0.01f && progressValue > 0.01f && progressValue < 1f) {
          float barH = Screen.dp(2f);
          float sideInset = Screen.dp(20f);
          float left = sideInset;
          float right = getWidth() - sideInset;
          if (right > left) {
            float top = getHeight() - barH - Screen.dp(2f);
            float radius = barH * 0.5f;
            progressTrackPaint.setColor(ColorUtils.alphaColor(0.14f * progressAlpha, currentIconColor));
            progressRect.set(left, top, right, top + barH);
            canvas.drawRoundRect(progressRect, radius, radius, progressTrackPaint);
            float fillEnd = Lang.rtl() ? right - (right - left) * progressValue : left + (right - left) * progressValue;
            progressFillPaint.setColor(ColorUtils.alphaColor(0.92f * progressAlpha, Theme.getColor(ColorId.glassActive)));
            if (Lang.rtl()) {
              progressRect.set(fillEnd, top, right, top + barH);
            } else {
              progressRect.set(left, top, fillEnd, top + barH);
            }
            canvas.drawRoundRect(progressRect, radius, radius, progressFillPaint);
          }
        }
      }
    };
    shellContent.setWillNotDraw(false);
    addView(shellContent, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, barHeight()));

    // Close button (×) — start edge
    closeButton = createActionButton(context, R.drawable.baseline_close_24, Lang.getString(R.string.MiniAppCloseAction));
    closeButton.setOnClickListener(v -> delegate.onMiniAppCloseClick());
    shellContent.addView(closeButton, buttonParams(Gravity.TOP | (Lang.rtl() ? Gravity.RIGHT : Gravity.LEFT), Screen.dp(4f)));

    // Back button (←) — directly after Close
    backButton = createActionButton(context, R.drawable.baseline_arrow_back_24, Lang.getString(R.string.MiniAppBack));
    if (Lang.rtl()) {
      backButton.setScaleX(-1f);
    }
    backButton.setOnClickListener(v -> delegate.onMiniAppBackClick());
    shellContent.addView(backButton, buttonParams(Gravity.TOP | (Lang.rtl() ? Gravity.RIGHT : Gravity.LEFT), Screen.dp(48f)));

    // Minimize button (⌄ two-stroke chevron down) — end edge
    minimizeButton = createActionButton(context, R.drawable.baseline_keyboard_arrow_down_24, Lang.getString(R.string.MiniAppMinimize));
    minimizeButton.setOnClickListener(v -> delegate.onMiniAppMinimizeClick());
    shellContent.addView(minimizeButton, buttonParams(Gravity.TOP | (Lang.rtl() ? Gravity.LEFT : Gravity.RIGHT), Screen.dp(4f)));

    // Title & subtitle block between Back and Minimize
    FrameLayoutFix titleWrap = new FrameLayoutFix(context);
    FrameLayoutFix.LayoutParams twParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.TOP | Gravity.FILL_HORIZONTAL);
    int startMargin = Screen.dp(98f);
    int endMargin = Screen.dp(56f);
    twParams.leftMargin = Lang.rtl() ? endMargin : startMargin;
    twParams.rightMargin = Lang.rtl() ? startMargin : endMargin;
    shellContent.addView(titleWrap, twParams);

    titleView = new EmojiTextView(context);
    titleView.setScrollDisabled(true);
    titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17f);
    titleView.setTypeface(Fonts.getRobotoMedium());
    titleView.setSingleLine(true);
    titleView.setEllipsize(TextUtils.TruncateAt.END);
    titleView.setGravity(Lang.gravity() | Gravity.CENTER_VERTICAL);
    FrameLayoutFix.LayoutParams titleParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | (Lang.rtl() ? Gravity.RIGHT : Gravity.LEFT));
    titleParams.topMargin = Screen.dp(8f);
    titleWrap.addView(titleView, titleParams);

    subtitleView = new EmojiTextView(context);
    subtitleView.setScrollDisabled(true);
    subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
    subtitleView.setTypeface(Fonts.getRobotoRegular());
    subtitleView.setSingleLine(true);
    subtitleView.setEllipsize(TextUtils.TruncateAt.END);
    subtitleView.setGravity(Lang.gravity() | Gravity.CENTER_VERTICAL);
    FrameLayoutFix.LayoutParams subParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | (Lang.rtl() ? Gravity.RIGHT : Gravity.LEFT));
    subParams.topMargin = Screen.dp(31f);
    titleWrap.addView(subtitleView, subParams);

    applyTheme();
    updateBackEnabledState(false, false);
  }

  private static int barHeight () {
    return Screen.dp(56f);
  }

  public int getLogicalBottom () {
    return topInset + barHeight() + Screen.dp(GlassStyle.HEADER_OVERFLOW_DP);
  }

  public void setTopInset (int inset) {
    if (this.topInset != inset) {
      this.topInset = Math.max(0, inset);
      updateShellLayout();
      requestLayout();
      invalidate();
    }
  }

  private void updateShellLayout () {
    int edge = Screen.dp(GlassStyle.HEADER_EDGE_DP);
    int side = Screen.dp(GlassStyle.SIDE_DP);
    FrameLayoutFix.LayoutParams lp = (FrameLayoutFix.LayoutParams) shellContent.getLayoutParams();
    lp.leftMargin = side;
    lp.rightMargin = side;
    lp.topMargin = topInset + edge;
    lp.height = barHeight() + Screen.dp(GlassStyle.HEADER_OVERFLOW_DP - GlassStyle.HEADER_EDGE_DP);
    shellContent.setLayoutParams(lp);
  }

  private ImageView createActionButton (Context context, int iconRes, String contentDesc) {
    ImageView button = new ImageView(context);
    button.setScaleType(ImageView.ScaleType.CENTER);
    Drawable d = Drawables.get(getResources(), iconRes);
    if (d != null) {
      button.setImageDrawable(d.mutate());
    }
    button.setContentDescription(contentDesc);
    button.setBackground(new GlassRippleDrawable(ColorUtils.alphaColor(0.14f, Theme.getColor(ColorId.glassActive)), true));
    return button;
  }

  private static FrameLayoutFix.LayoutParams buttonParams (int gravity, int edgeMargin) {
    FrameLayoutFix.LayoutParams lp = FrameLayoutFix.newParams(Screen.dp(48f), Screen.dp(52f), gravity);
    if ((gravity & Gravity.RIGHT) == Gravity.RIGHT) {
      lp.rightMargin = edgeMargin;
    } else {
      lp.leftMargin = edgeMargin;
    }
    lp.topMargin = Screen.dp(3.5f);
    return lp;
  }

  public void setTitle (@Nullable CharSequence title) {
    titleView.setText(title);
    adjustTitleVerticalPosition();
  }

  public void setSubtitle (@Nullable CharSequence subtitle) {
    boolean empty = TextUtils.isEmpty(subtitle);
    subtitleView.setVisibility(empty ? View.GONE : View.VISIBLE);
    subtitleView.setText(subtitle);
    adjustTitleVerticalPosition();
  }

  private void adjustTitleVerticalPosition () {
    FrameLayoutFix.LayoutParams lp = (FrameLayoutFix.LayoutParams) titleView.getLayoutParams();
    int targetTop = subtitleView.getVisibility() == View.VISIBLE ? Screen.dp(9f) : Screen.dp(17.5f);
    if (lp.topMargin != targetTop) {
      lp.topMargin = targetTop;
      titleView.setLayoutParams(lp);
    }
  }

  public void setBackEnabled (boolean enabled) {
    updateBackEnabledState(enabled, true);
  }

  private void updateBackEnabledState (boolean enabled, boolean animated) {
    this.backEnabled = enabled;
    float targetAlpha = enabled ? 1f : 0.36f;
    backButton.setEnabled(enabled);
    if (animated) {
      backButton.animate().alpha(targetAlpha * controlsAlpha).setDuration(140L).start();
    } else {
      backButton.setAlpha(targetAlpha * controlsAlpha);
    }
  }

  public void setProgress (float progress) {
    float clamped = Math.max(0f, Math.min(1f, progress));
    if (clamped >= 1f) {
      progressAnimator.animateTo(1f);
      postDelayed(() -> {
        if (progressValue >= 0.99f) {
          progressAlpha = 0f;
          progressValue = 0f;
          progressAnimator.forceFactor(0f);
          shellContent.invalidate();
        }
      }, 220L);
    } else {
      progressAlpha = 1f;
      progressAnimator.animateTo(Math.max(0.05f, clamped));
    }
  }

  public void setTransitionState (float shellScaleX, float shellAlpha, float controlsAlpha, float chevronAlpha, float chevronShiftY) {
    this.shellScaleX = shellScaleX;
    this.shellAlpha = shellAlpha;
    this.controlsAlpha = controlsAlpha;
    this.chevronAlpha = chevronAlpha;
    this.chevronShiftY = chevronShiftY;
    float backBase = backEnabled ? 1f : 0.36f;
    closeButton.setAlpha(controlsAlpha);
    backButton.animate().cancel();
    backButton.setAlpha(controlsAlpha * backBase);
    titleView.setAlpha(controlsAlpha);
    subtitleView.setAlpha(controlsAlpha);
    minimizeButton.setAlpha(chevronAlpha);
    minimizeButton.setTranslationY(chevronShiftY);
    shellContent.setScaleX(shellScaleX);
    shellContent.setAlpha(shellAlpha);
    invalidate();
  }

  public void updateBackdropLuminance (float luminance) {
    glass.setVeilAlpha(Theme.isDark() ? 0.36f : MiniAppBubbleMath.miniAppLightVeil(luminance));
    glass.invalidateBackdrop();
    invalidate();
  }

  public void applyTheme () {
    currentTextColor = Theme.getColor(ColorId.glassText);
    currentSubtitleColor = Theme.getColor(ColorId.glassTextSecondary);
    currentIconColor = Theme.getColor(ColorId.glassIcon);
    currentRippleColor = ColorUtils.alphaColor(0.14f, Theme.getColor(ColorId.glassActive));
    glass.setVeilAlpha(Theme.isDark() ? 0.36f : MiniAppBubbleMath.miniAppLightVeil(0.95f));
    applyCurrentColors();
    glass.invalidateBackdrop();
    invalidate();
  }

  private void applyCurrentColors () {
    titleView.setTextColor(currentTextColor);
    subtitleView.setTextColor(currentSubtitleColor);
    closeButton.setColorFilter(currentIconColor);
    backButton.setColorFilter(currentIconColor);
    minimizeButton.setColorFilter(currentIconColor);
    if (closeButton.getBackground() instanceof GlassRippleDrawable) {
      ((GlassRippleDrawable) closeButton.getBackground()).setColor(android.content.res.ColorStateList.valueOf(currentRippleColor));
    }
    if (backButton.getBackground() instanceof GlassRippleDrawable) {
      ((GlassRippleDrawable) backButton.getBackground()).setColor(android.content.res.ColorStateList.valueOf(currentRippleColor));
    }
    if (minimizeButton.getBackground() instanceof GlassRippleDrawable) {
      ((GlassRippleDrawable) minimizeButton.getBackground()).setColor(android.content.res.ColorStateList.valueOf(currentRippleColor));
    }
    shellContent.invalidate();
  }

  public void invalidateBackdrop () {
    glass.invalidateBackdrop();
  }

  public void release () {
    glass.release();
  }

  @Override
  protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
    int height = topInset + barHeight() + Screen.dp(GlassStyle.HEADER_OVERFLOW_DP);
    super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
  }

  @Override
  protected void dispatchDraw (Canvas canvas) {
    if (shellAlpha <= 0.005f) {
      return;
    }
    int save = canvas.save();
    if (shellScaleX != 1f) {
      canvas.scale(shellScaleX, 1f, getWidth() * 0.5f, topInset + barHeight() * 0.5f);
    }
    if (shellAlpha < 0.999f) {
      // During morph/open transitions, mirror the airy translucent glass pill fill and border
      // without drawing the full-opacity status bar scrim or triggering backdrop re-captures.
      float transitionVeil = Theme.isDark() ? 0.42f : 0.56f;
      Paint p = Paints.fillingPaint(ColorUtils.alphaColor(shellAlpha * transitionVeil, Theme.getColor(ColorId.filling)));
      int side = Screen.dp(GlassStyle.SIDE_DP);
      int edge = Screen.dp(GlassStyle.HEADER_EDGE_DP);
      float top = topInset + edge;
      float bottom = topInset + barHeight() + Screen.dp(GlassStyle.HEADER_OVERFLOW_DP);
      float r = Math.min(Screen.dp(GlassStyle.RADIUS_DP), (bottom - top) * 0.5f);
      progressRect.set(side, top, Math.max(side, getWidth() - side), Math.max(top, bottom));
      canvas.drawRoundRect(progressRect, r, r, p);
      progressTrackPaint.setStyle(Paint.Style.STROKE);
      progressTrackPaint.setStrokeWidth(Screen.dp(1f));
      int borderColor = Theme.isDark()
        ? 0x38ffffff
        : ColorUtils.alphaColor(0.28f, ColorUtils.fromToArgb(Theme.headerColor(), Theme.textAccentColor(), 0.25f));
      progressTrackPaint.setColor(ColorUtils.alphaColor(shellAlpha, borderColor));
      canvas.drawRoundRect(progressRect, r, r, progressTrackPaint);
      progressTrackPaint.setStyle(Paint.Style.FILL);
    } else {
      glass.draw(canvas, getWidth(), topInset + barHeight(), topInset);
    }
    canvas.restoreToCount(save);
    super.dispatchDraw(canvas);
  }

  @Override
  public boolean onTouchEvent (MotionEvent event) {
    // Consume touches over the header bar so clicks don't leak into the WebView underneath.
    return shellAlpha > 0.2f;
  }

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    if (id == ANIM_PROGRESS) {
      progressValue = factor;
      shellContent.invalidate();
    }
  }

  @Override
  public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) { }
}
