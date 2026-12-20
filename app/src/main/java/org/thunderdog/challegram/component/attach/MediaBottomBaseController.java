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
import android.graphics.Rect;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.CallSuper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.config.Config;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.BackHeaderButton;
import org.thunderdog.challegram.navigation.HeaderView;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.util.HapticMenuHelper;
import org.thunderdog.challegram.widget.EmptyTextView;

import java.util.List;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.widget.FrameLayoutFix;

public abstract class MediaBottomBaseController<T> extends ViewController<T> {
  protected final MediaLayout mediaLayout;
  private final int titleRes;
  private String titleString;

  protected MediaBottomBaseController (MediaLayout context, int titleResource) {
    super(context.getContext(), context.tdlib());
    this.titleRes = titleResource;
    this.titleString = "";
    this.mediaLayout = context;
    initMetrics();
  }

  protected MediaBottomBaseController (MediaLayout context, String titleString) {
    super(context.getContext(), context.tdlib());
    this.titleRes = 0;
    this.titleString = titleString;
    this.mediaLayout = context;
    initMetrics();
  }

  public @TdApi.ChatAction.Constructors int getBroadcastingAction () {
    return TdApi.ChatActionCancel.CONSTRUCTOR;
  }

  @Override
  public CharSequence getName () {
    return titleRes != 0 ? Lang.getString(titleRes) : titleString;
  }

  public void setName (String name) {
    titleString = name;
    mediaLayout.getHeaderView().setTitle(this);
  }

  // Settings

  public boolean allowSpoiler () {
    return false;
  }

  @Override
  public boolean hasFloatingHeader () {
    return useFloatingCardChrome();
  }

  @Override
  public int getHeaderControlsInset () {
    return useFloatingCardChrome() ? Screen.dp(org.thunderdog.challegram.widget.GlassStyle.HEADER_CONTROL_INSET_DP) : 0;
  }

  @Override
  public boolean drawHeaderBackground (android.graphics.Canvas c, HeaderView header, int width, int height, int color) {
    return useFloatingCardChrome();
  }

  @Override
  protected final int getHeaderTextColorId () {
    return useFloatingCardChrome() ? ColorId.glassText : ColorId.text;
  }

  @Override
  protected final int getHeaderColorId () {
    return ColorId.filling;
  }

  @Override
  protected int getBackButton () {
    return BackHeaderButton.TYPE_BACK;
  }

  @Override
  protected final int getHeaderIconColorId () {
    return useFloatingCardChrome() ? ColorId.glassIcon : ColorId.headerLightIcon;
  }

  @Override
  protected boolean useGraySearchHeader () {
    return !useFloatingCardChrome();
  }

  @Override
  protected @ColorId int getSearchHeaderIconColorId () {
    return useFloatingCardChrome() ? ColorId.glassIcon : super.getSearchHeaderIconColorId();
  }

  @Override
  protected int getSearchTextColorId () {
    return useFloatingCardChrome() ? ColorId.glassText : super.getSearchTextColorId();
  }

  @Override
  public int getFloatingMenuAnchorBottom () {
    if (useFloatingCardChrome() && mediaLayout != null) {
      int bottom = mediaLayout.getHeaderGlassBottom();
      if (bottom != 0) return bottom;
    }
    return super.getFloatingMenuAnchorBottom();
  }

  @Override
  public boolean performOnBackPressed (boolean fromTop, boolean commit) {
    if (inSearchMode()) {
      if (commit) {
        mediaLayout.getHeaderView().closeSearchMode(true, null);
      }
      return true;
    }
    return super.performOnBackPressed(fromTop, commit);
  }

  public boolean canMoveRecycler () {
    return !inTransformMode(); // aka isAnimating
  }

  public boolean supportsMediaGrouping () {
    return false;
  }

  public boolean ignoreStartHeightLimits() {
    return false;
  }

  // Metrics

  private int contentHeight, startHeight, currentHeight, normalStartHeight;
  private boolean showingCompactEmpty;
  private int compactEmptyCardHeight;
  private @Nullable android.widget.LinearLayout emptyWrap;
  private @Nullable android.widget.TextView emptyActionView;
  private @Nullable ValueAnimator emptyHeightAnimator;
  private @Nullable ValueAnimator emptyFadeAnimator;

  private int lastHeightIncreaseCheck;
  private boolean isHeightIncreasing; // true if it increased

  protected final void initMetrics () { // FIXME make private again and move calling from constructor to some proper place
    contentHeight = getInitialContentHeight();
    resetStartHeights(true);
  }

  private int getBarHeightIfAvailable () {
    return mediaLayout.inSpecificMode() && mediaLayout.getMode() != MediaLayout.MODE_CUSTOM_ADAPTER ? 0 : MediaBottomBar.getBarHeight() + (Settings.instance().useEdgeToEdge() ? context.getRootView().getSystemInsetsWithoutIme().bottom : 0);
  }

  private int getEffectiveBottomReserve () {
    if (useFloatingCardChrome() && mediaLayout != null) {
      int reserve = Math.round(mediaLayout.getFloatingCardFullBottomReserve());
      if (reserve > 0) {
        return reserve;
      }
    }
    return getBarHeightIfAvailable();
  }

  private int getFloatingCardVerticalPadding () {
    return useFloatingCardChrome() ? getFloatingCardBaseTopPadding() + getFloatingCardBaseBottomPadding() : 0;
  }

  private void resetStartHeights (boolean initial) {
    normalStartHeight = Math.min(contentHeight + getFloatingCardVerticalPadding() + getEffectiveBottomReserve() + HeaderView.getSize(false), Math.min(getMaxStartHeight(), getMaxHeight()));
    if (useFloatingCardChrome() && showingCompactEmpty && compactEmptyCardHeight > 0) {
      startHeight = Math.min(getMaxHeight(), HeaderView.getSize(false) + getEffectiveBottomReserve() + compactEmptyCardHeight);
    } else {
      startHeight = normalStartHeight;
    }
    setCurrentHeight(getRecyclerScrollY() > 0 || lastIsExpanded ? getMaxHeight() : startHeight, !initial);
  }

  public final int getStartHeight () {
    return startHeight;
  }

  public final int getCurrentWidth () {
    return mediaLayout.getCurrentContentWidth();
  }

  public final int getCurrentHeight () {
    return currentHeight;
  }

  public final int getContentHeight () {
    return contentHeight;
  }

  // Metrics (internal)

  protected int getInitialContentHeight () {
    return getMaxInitialContentHeight();
  }

  protected final int getMaxInitialContentHeight () {
    return Screen.smallestSide() - HeaderView.getSize(false);
  }

  private int getMaxStartHeight () {
    if (ignoreStartHeightLimits()) return Integer.MAX_VALUE;
    int reserve = getEffectiveBottomReserve();
    return Math.min(getContentHeight() + getFloatingCardVerticalPadding() + reserve + HeaderView.getSize(false), Math.min(getCurrentWidth() + reserve, getMaxStartHeightLimit()));
  }

  protected int getMaxStartHeightLimit () {
    if (ignoreStartHeightLimits()) return Integer.MAX_VALUE;
    return getMaxHeight() - MediaBottomBar.getBarHeight() / 4;
  }

  protected int getRecyclerHeaderOffset () {
    return 0;
  }

  protected boolean canExpandHeight () {
    return !(useFloatingCardChrome() && showingCompactEmpty);
  }

  protected boolean canMinimizeHeight () {
    return true;
  }

  public boolean showExitWarning (boolean isExitingSelection, boolean commit) {
    // override
    return false;
  }

  private int findYForStaticView (int viewHeight) {
    return (int) recyclerView.getTranslationY() + getRecyclerHeaderOffset() + (Math.max(startHeight, getCurrentHeight()) - getRecyclerHeaderOffset()) / 2 - getBarHeightIfAvailable() - viewHeight / 2;
  }

  // Recycler position

  public void onViewportChanged (int width, int height) {
    if (recyclerView != null) {
      resetStartHeights(false);
      updateRecyclerTop(height);
    }
  }

  private void updateRecyclerTop () {
    if (contentView != null) {
      int currentHeight = contentView.getMeasuredHeight();
      updateRecyclerTop(currentHeight == 0 ? getTargetHeight() : currentHeight);
    }
  }

  private int getTargetHeight () {
    return context.getRootView().getMeasuredHeight() - HeaderView.getTopOffset();
  }

  private void updateRecyclerTop (int height) {
    if (recyclerView != null) {
      float expand = getExpandFactor();
      float top = getFloatingCardTop(height);
      if (useFloatingCardChrome()) {
        int wantTopPad = getFloatingCardBaseTopPadding() + getFloatingDynamicTopInset(top);
        int oldTopPad = recyclerView.getPaddingTop();
        if (oldTopPad != wantTopPad) {
          boolean wasAtTop = isRecyclerAtTop();
          recyclerView.setPadding(recyclerView.getPaddingLeft(), wantTopPad, recyclerView.getPaddingRight(), recyclerView.getPaddingBottom());
          if (wasAtTop && currentHeight >= startHeight) {
            forceScrollRecyclerToTop();
          }
        }
      }
      recyclerView.setTranslationY(top);
      onRecyclerTopUpdate(top);
      if (useFloatingCardChrome()) {
        onExpandFactorChanged(expand);
      }
      if (contentView != null && useFloatingCardChrome()) {
        updateEmptyWrapPosition(height, expand);
        contentView.invalidate();
      }
    }
  }

  private void updateEmptyWrapPosition (int height, float expand) {
    if (emptyWrap == null) return;
    float cardTop = getFloatingCardTop(height);
    float cardBottom = Math.max(cardTop + 1f, height - getFloatingCardBottomReserve() * (1f - expand));
    int wrapH = emptyWrap.getMeasuredHeight();
    if (wrapH <= 0) {
      int cardW = Math.max(Screen.dp(180f), getCurrentWidth() - Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP * 2f));
      emptyWrap.measure(View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
      wrapH = emptyWrap.getMeasuredHeight();
    }
    emptyWrap.setTranslationY(cardTop + (cardBottom - cardTop - wrapH) * .5f);
  }

  protected void onExpandFactorChanged (float expand) {
  }

  boolean useFloatingCardChrome () {
    return mediaLayout != null && mediaLayout.isFloatingStyle();
  }

  protected int getFloatingCardBaseTopPadding () {
    return Screen.dp(8f);
  }

  protected int getFloatingCardBaseBottomPadding () {
    return Screen.dp(8f);
  }

  protected int getFloatingCardSidePadding () {
    return Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP);
  }

  protected int getFloatingCardSideMargin () {
    return 0;
  }

  protected float getFloatingCardContentClipInset (float expand) {
    return 0f;
  }

  int getFloatingHeaderBottomInset () {
    return HeaderView.getTopOffset() + HeaderView.getSize(false) + Screen.dp(org.thunderdog.challegram.widget.GlassStyle.HEADER_OVERFLOW_DP);
  }

  int getFloatingDynamicTopInset (float top) {
    if (!useFloatingCardChrome()) {
      return 0;
    }
    return Math.round(Math.max(0f, getFloatingHeaderBottomInset() - top));
  }

  float getFloatingCardTop (int height) {
    if (!useFloatingCardChrome()) {
      return height - currentHeight;
    }
    float expand = Math.max(0f, Math.min(1f, getExpandFactor()));
    int topOffset = HeaderView.getTopOffset();
    return Math.max(0f, (height - currentHeight) - topOffset * expand + HeaderView.getSize(false) * (1f - expand));
  }

  float getExpandFactor () {
    int max = getMaxHeight();
    int span = max - startHeight;
    if (span <= 0) return currentHeight >= max ? 1f : 0f;
    return Math.max(0f, Math.min(1f, (float) (currentHeight - startHeight) / (float) span));
  }

  float getFloatingCardBottomReserve () {
    return mediaLayout != null ? mediaLayout.getFloatingCardBottomReserve() : 0f;
  }

  // General pattern

  protected MediaContentView contentView;
  private View progressView;
  protected MediaBottomBaseRecyclerView recyclerView;
  private EmptyTextView emptyView;

  @Override
  public boolean supportsBottomInset () {
    return true;
  }

  @Override
  protected void onBottomInsetChanged (int extraBottomInset, int extraBottomInsetWithoutIme, boolean isImeInset) {
    super.onBottomInsetChanged(extraBottomInset, extraBottomInsetWithoutIme, isImeInset);
    int bottomInset = useFloatingCardChrome() ? getEffectiveBottomReserve() + getFloatingCardBaseBottomPadding() : extraBottomInsetWithoutIme;
    Views.applyBottomInset(recyclerView, bottomInset);
  }

  protected final MediaContentView buildContentView (boolean needProgress) {
    contentView = new MediaContentView(context());
    contentView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    contentView.setBoundController(this);

    FrameLayoutFix.LayoutParams params;
    params = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    if (useFloatingCardChrome()) {
      params.topMargin = 0;
      params.bottomMargin = 0;
      params.leftMargin = params.rightMargin = getFloatingCardSideMargin();
    } else {
      params.topMargin = HeaderView.getSize(false);
      params.bottomMargin = HeaderView.getTopOffset();
    }

    recyclerView = new MediaBottomBaseRecyclerView(context());
    if (useFloatingCardChrome()) {
      int sidePad = getFloatingCardSidePadding();
      recyclerView.setPadding(sidePad, getFloatingCardBaseTopPadding(), sidePad, recyclerView.getPaddingBottom());
      recyclerView.setClipToPadding(false);
    }
    int bottomInset = useFloatingCardChrome() ? getEffectiveBottomReserve() + getFloatingCardBaseBottomPadding() : extraBottomInsetWithoutIme;
    Views.applyBottomInset(recyclerView, bottomInset);
    recyclerView.addItemDecoration(new RecyclerView.ItemDecoration() {
      @Override
      public void getItemOffsets (Rect outRect, View view, RecyclerView parent, RecyclerView.State state) {
        int position = parent.getChildAdapterPosition(view);
        if (position != RecyclerView.NO_POSITION && recyclerView.getAdapter() != null && position == recyclerView.getAdapter().getItemCount() - 1 && mediaLayout.getCounterFactor() == 1f) {
          outRect.set(0, 0, 0, MediaBottomBar.getBarHeight());
        } else {
          outRect.setEmpty();
        }
      }
    });
    recyclerView.setOverScrollMode(View.OVER_SCROLL_NEVER);
    ViewSupport.setThemedBackground(recyclerView, getRecyclerBackgroundColorId());
    addThemeInvalidateListener(recyclerView);
    recyclerView.setItemAnimator(new CustomItemAnimator(AnimatorUtils.DECELERATE_INTERPOLATOR, 150l));
    recyclerView.setLayoutParams(params);
    recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrollStateChanged (RecyclerView recyclerView, int newState) {
        if (newState != RecyclerView.SCROLL_STATE_IDLE) {
          hideSoftwareKeyboard();
        }
      }

      @Override
      public void onScrolled (RecyclerView recyclerView, int dx, int dy) {
        if (useFloatingCardChrome() && mediaLayout != null && dy != 0) {
          mediaLayout.invalidateHeaderGlass();
        }
      }
    });
    contentView.addView(recyclerView);

    if (needProgress) {
      params = FrameLayoutFix.newParams(Screen.dp(48f), Screen.dp(48f), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
      params.topMargin = HeaderView.getSize(false);
      progressView = Views.simpleProgressView(context(), params);
      progressView.setTranslationY(findYForStaticView(Screen.dp(48f)));
      contentView.addView(progressView);
    }

    updateRecyclerTop();

    return contentView;
  }

  public void onRecyclerFirstMovement () {

  }

  protected @ColorId int getRecyclerBackgroundColorId () {
    return ColorId.filling;
  }

  public void dispatchRecyclerTouchEvent (MotionEvent e) {
    recyclerView.processEvent(e);
  }

  private boolean isRecyclerAtTop () {
    if (recyclerView == null) return true;
    RecyclerView.LayoutManager manager = getLayoutManager();
    if (!(manager instanceof LinearLayoutManager)) return false;
    int firstPosition = ((LinearLayoutManager) manager).findFirstVisibleItemPosition();
    if (firstPosition == RecyclerView.NO_POSITION) return true;
    if (firstPosition != 0) return false;
    View first = manager.findViewByPosition(0);
    return first == null || first.getTop() >= recyclerView.getPaddingTop() - Screen.dp(2f);
  }

  public int getRecyclerScrollY () {
    if (recyclerView == null) {
      return 0;
    }
    RecyclerView.LayoutManager manager = getLayoutManager();
    if (!(manager instanceof LinearLayoutManager)) {
      return 0;
    }
    RecyclerView.Adapter<?> adapter = recyclerView.getAdapter();
    if (!(adapter instanceof MeasuredAdapterDelegate)) {
      return 0;
    }
    int firstPosition = ((LinearLayoutManager) manager).findFirstVisibleItemPosition();
    if (firstPosition == RecyclerView.NO_POSITION) {
      return 0;
    }
    int scrollTop = ((MeasuredAdapterDelegate) adapter).measureScrollTop(firstPosition);
    View view = manager.findViewByPosition(firstPosition);
    if (view != null) {
      scrollTop -= (view.getTop() - recyclerView.getPaddingTop());
    }
    return Math.max(0, scrollTop);
  }

  protected final void setLayoutManager (RecyclerView.LayoutManager manager) {
    recyclerView.setLayoutManager(manager);
  }

  protected final RecyclerView.LayoutManager getLayoutManager () {
    return recyclerView.getLayoutManager();
  }

  protected final void addItemDecoration (RecyclerView.ItemDecoration decoration) {
    recyclerView.addItemDecoration(decoration);
  }

  protected final void setAdapter (RecyclerView.Adapter<?> adapter) {
    recyclerView.setAdapter(adapter);
  }

  protected final void dispatchError (final String error, final String resolveErrorButtonText, final View.OnClickListener onResolveButtonClick, final boolean animated) {
    runOnUiThread(() -> showError(error, resolveErrorButtonText, onResolveButtonClick, animated));
  }

  public void updateExtraSpacingDecoration () {
    recyclerView.invalidateItemDecorations();
  }

  protected final void showError (@StringRes int errorRes, @StringRes int resolveErrorButtonRes, View.OnClickListener onResolveButtonClick, boolean animated) {
    showError(Lang.getString(errorRes), resolveErrorButtonRes != 0 ? Lang.getString(resolveErrorButtonRes) : null, onResolveButtonClick, animated);
  }

  protected void hideError () {
    if (emptyWrap != null) {
      emptyWrap.setAlpha(0f);
      emptyWrap.setVisibility(View.GONE);
    } else if (emptyView != null) {
      emptyView.setAlpha(0f);
    }
    if (showingCompactEmpty) {
      showingCompactEmpty = false;
      compactEmptyCardHeight = 0;
      animateCompactStartHeight(normalStartHeight, true);
    }
  }

  private void animateCompactStartHeight (int targetHeight, boolean animated) {
    if (emptyHeightAnimator != null) {
      emptyHeightAnimator.cancel();
      emptyHeightAnimator = null;
    }
    if (emptyFadeAnimator != null) {
      emptyFadeAnimator.cancel();
      emptyFadeAnimator = null;
    }
    targetHeight = Math.min(getMaxHeight(), targetHeight);
    if (!animated || isMoving || animatingHeight || contentView == null || contentView.getWindowToken() == null || startHeight == targetHeight) {
      applyStartHeight(targetHeight);
      return;
    }
    final float fromHeight = startHeight;
    final float diff = targetHeight - startHeight;
    emptyHeightAnimator = AnimatorUtils.simpleValueAnimator();
    emptyHeightAnimator.setInterpolator(new androidx.interpolator.view.animation.FastOutSlowInInterpolator());
    emptyHeightAnimator.setDuration(220L);
    emptyHeightAnimator.addUpdateListener(animation -> {
      float f = AnimatorUtils.getFraction(animation);
      applyStartHeight(Math.round(fromHeight + diff * f));
    });
    emptyHeightAnimator.addListener(new AnimatorListenerAdapter() {
      @Override
      public void onAnimationEnd (Animator animation) {
        emptyHeightAnimator = null;
      }
    });
    emptyHeightAnimator.start();
  }

  // Called when removed from view tree
  public final void resetState () {
    // force scroll to top
  }

  protected void showError (String error, @Nullable String resolveButtonText, @Nullable View.OnClickListener onResolveButtonClick, boolean animated) {
    if (useFloatingCardChrome()) {
      boolean created = false;
      if (emptyWrap == null) {
        created = true;
        emptyWrap = new android.widget.LinearLayout(context());
        emptyWrap.setOrientation(android.widget.LinearLayout.VERTICAL);
        emptyWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyWrap.setPadding(Screen.dp(24f), Screen.dp(24f), Screen.dp(24f), Screen.dp(24f));
        emptyWrap.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        emptyView = new EmptyTextView(context());
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setTextColor(org.thunderdog.challegram.theme.Theme.getColor(ColorId.glassTextSecondary));
        addThemeTextColorListener(emptyView, ColorId.glassTextSecondary);
        android.widget.LinearLayout.LayoutParams textParams = new android.widget.LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        emptyWrap.addView(emptyView, textParams);

        emptyActionView = new android.widget.TextView(context());
        emptyActionView.setGravity(Gravity.CENTER);
        emptyActionView.setTypeface(org.thunderdog.challegram.tool.Fonts.getRobotoMedium());
        emptyActionView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13.5f);
        emptyActionView.setPadding(Screen.dp(18f), 0, Screen.dp(18f), 0);
        emptyActionView.setMinHeight(Screen.dp(36f));
        emptyActionView.setVisibility(View.GONE);
        Views.setClickable(emptyActionView);
        android.widget.LinearLayout.LayoutParams btnParams = new android.widget.LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT, Screen.dp(36f));
        btnParams.topMargin = Screen.dp(14f);
        emptyWrap.addView(emptyActionView, btnParams);

        contentView.addView(emptyWrap);
      } else {
        animated = false;
      }
      emptyWrap.setVisibility(View.VISIBLE);
      emptyView.setText(error);
      emptyView.setTextColor(org.thunderdog.challegram.theme.Theme.getColor(ColorId.glassTextSecondary));
      boolean hasButton = resolveButtonText != null && !resolveButtonText.isEmpty() && onResolveButtonClick != null;
      if (emptyActionView != null) {
        if (hasButton) {
          int surface = org.thunderdog.challegram.theme.Theme.getColor(ColorId.filling);
          boolean neutralBlack = org.thunderdog.challegram.theme.Theme.isDark() &&
            ((surface >> 16) & 255) == ((surface >> 8) & 255) && ((surface >> 8) & 255) == (surface & 255);
          int accent = neutralBlack ? android.graphics.Color.WHITE : org.thunderdog.challegram.theme.Theme.getColor(ColorId.glassActive);
          android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
          bg.setColor(me.vkryl.core.ColorUtils.alphaColor(neutralBlack ? .20f : (org.thunderdog.challegram.theme.Theme.isDark() ? .22f : .11f), accent));
          bg.setCornerRadius(Screen.dp(18f));
          bg.setStroke(Math.max(1, Screen.dp(.75f)), me.vkryl.core.ColorUtils.alphaColor(org.thunderdog.challegram.theme.Theme.isDark() ? .38f : .24f, accent));
          android.graphics.drawable.GradientDrawable mask = new android.graphics.drawable.GradientDrawable();
          mask.setColor(android.graphics.Color.WHITE);
          mask.setCornerRadius(Screen.dp(18f));
          emptyActionView.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(me.vkryl.core.ColorUtils.alphaColor(.18f, accent)), bg, mask));
          emptyActionView.setTextColor(accent);
          emptyActionView.setText(resolveButtonText);
          emptyActionView.setOnClickListener(onResolveButtonClick);
          emptyActionView.setVisibility(View.VISIBLE);
        } else {
          emptyActionView.setOnClickListener(null);
          emptyActionView.setVisibility(View.GONE);
        }
      }
      int cardW = Math.max(Screen.dp(180f), getCurrentWidth() - Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP * 2f));
      emptyWrap.measure(View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
      compactEmptyCardHeight = Math.max(Screen.dp(104f), emptyWrap.getMeasuredHeight() + Screen.dp(12f));
      showingCompactEmpty = true;
      int targetStart = Math.min(getMaxHeight(), HeaderView.getSize(false) + getEffectiveBottomReserve() + compactEmptyCardHeight);
      animateCompactStartHeight(targetStart, animated && !created);
      updateEmptyWrapPosition(contentView.getMeasuredHeight() == 0 ? getTargetHeight() : contentView.getMeasuredHeight(), getExpandFactor());

      if (emptyFadeAnimator != null) {
        emptyFadeAnimator.cancel();
        emptyFadeAnimator = null;
      }
      emptyView.setVisibility(View.VISIBLE);
      emptyView.setAlpha(1f);
      if (!animated || progressView == null || contentView.getWindowToken() == null) {
        if (progressView != null) {
          contentView.removeView(progressView);
          progressView = null;
        }
        emptyWrap.setAlpha(1f);
        return;
      }
      final View fadingProgress = progressView;
      emptyWrap.setAlpha(0f);
      emptyFadeAnimator = AnimatorUtils.simpleValueAnimator();
      emptyFadeAnimator.addUpdateListener(animation -> {
        float factor = AnimatorUtils.getFraction(animation);
        if (factor <= .5f) {
          factor = AnimatorUtils.DECELERATE_INTERPOLATOR.getInterpolation(factor / .5f);
          fadingProgress.setAlpha(1f - factor);
        } else {
          if (fadingProgress.getAlpha() != 0f) {
            fadingProgress.setAlpha(0f);
          }
          factor = AnimatorUtils.DECELERATE_INTERPOLATOR.getInterpolation((factor - .5f) / .5f);
          emptyWrap.setAlpha(factor);
        }
      });
      emptyFadeAnimator.addListener(new AnimatorListenerAdapter() {
        @Override
        public void onAnimationEnd (Animator animation) {
          contentView.removeView(fadingProgress);
          if (progressView == fadingProgress) {
            progressView = null;
          }
          emptyWrap.setAlpha(1f);
          emptyFadeAnimator = null;
        }
      });
      emptyFadeAnimator.setDuration(260l);
      emptyFadeAnimator.start();
      return;
    }

    if (emptyView == null) {
      FrameLayoutFix.LayoutParams params = FrameLayoutFix.newParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
      params.topMargin = HeaderView.getSize(false);

      emptyView = new EmptyTextView(context());
      emptyView.setLayoutParams(params);
      emptyView.setTranslationY(findYForStaticView(Screen.dp(18f)));
      contentView.addView(emptyView);
    } else {
      animated = false;
    }
    emptyView.setText(error);
    if (!animated || progressView == null) {
      emptyView.setAlpha(1f);
      return;
    }
    emptyView.setAlpha(0f);
    ValueAnimator animator = AnimatorUtils.simpleValueAnimator();
    animator.addUpdateListener(animation -> {
      float factor = AnimatorUtils.getFraction(animation);
      if (factor <= .5f) {
        factor = AnimatorUtils.DECELERATE_INTERPOLATOR.getInterpolation(factor / .5f);
        progressView.setAlpha(1f - factor);
      } else {
        if (progressView.getAlpha() != 0f) {
          progressView.setAlpha(0f);
        }
        factor = AnimatorUtils.DECELERATE_INTERPOLATOR.getInterpolation((factor - .5f) / .5f);
        emptyView.setAlpha(factor);
      }
    });
    animator.addListener(new AnimatorListenerAdapter() {
      @Override
      public void onAnimationEnd (Animator animation) {
        contentView.removeView(progressView);
        progressView = null;
      }
    });
    animator.setDuration(300l);
    animator.start();
  }

  protected static final long HIDE_PROGRESS_DURATION = 140l;

  protected void hideProgress () {
    hideProgress(null);
  }

  protected void hideProgress (final Runnable after) {
    if (progressView == null) {
      return;
    }
    ValueAnimator animator = AnimatorUtils.simpleValueAnimator();
    animator.addUpdateListener(animation -> progressView.setAlpha(1f - AnimatorUtils.getFraction(animation)));
    animator.addListener(new AnimatorListenerAdapter() {
      @Override
      public void onAnimationEnd (Animator animation) {
        contentView.removeView(progressView);
        progressView = null;
        if (after != null) {
          after.run();
        }
      }
    });
    animator.setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR);
    animator.setDuration(HIDE_PROGRESS_DURATION);
    animator.start();
  }

  private void applyStartHeight (int newStartHeight) {
    if (this.startHeight != newStartHeight) {
      this.startHeight = this.currentHeight = newStartHeight;
      updateRecyclerTop();
      mediaLayout.onContentHeightChanged();
    }
  }

  protected void expandStartHeight (MeasuredAdapterDelegate adapter) {
    this.contentHeight = adapter.measureHeight(-1);
    int newStartHeight = getMaxStartHeight();

    if (newStartHeight <= startHeight) {
      return;
    }

    if (isMoving || animatingHeight || currentHeight > startHeight) {
      startHeight = newStartHeight;
      return;
    }

    final float fromHeight = startHeight;
    final float heightDiff = newStartHeight - startHeight;

    ValueAnimator animator = AnimatorUtils.simpleValueAnimator();
    animator.addUpdateListener(animation -> applyStartHeight(Math.round(fromHeight + heightDiff * AnimatorUtils.getFraction(animation))));
    animator.setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR);
    animator.setDuration(150l);
    animator.start();
  }

  protected void updateStartHeight (MeasuredAdapterDelegate adapter) {
    this.contentHeight = adapter.measureHeight(-1);
    int newStartHeight = getMaxStartHeight();

    if (newStartHeight == startHeight) {
      return;
    }

    if (isMoving || animatingHeight || currentHeight > startHeight) {
      startHeight = newStartHeight;
      return;
    }

    final float fromHeight = startHeight;
    final float heightDiff = newStartHeight - startHeight;

    ValueAnimator animator = AnimatorUtils.simpleValueAnimator();
    animator.addUpdateListener(animation -> applyStartHeight(Math.round(fromHeight + heightDiff * AnimatorUtils.getFraction(animation))));
    animator.setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR);
    animator.setDuration(180l);
    animator.start();
  }

  private boolean lastIsExpanded;

  private void setCurrentHeight (int height, boolean updateMediaLayout) {
    if (this.currentHeight != height) {
      this.currentHeight = height;

      final int maxHeight = getMaxHeight();

      lastIsExpanded = height == maxHeight;

      if (Math.abs(height - lastHeightIncreaseCheck) >= Screen.getTouchSlop()) {
        isHeightIncreasing = height > lastHeightIncreaseCheck;
        lastHeightIncreaseCheck = height;
      }

      updateRecyclerTop();
      mediaLayout.setContentVisible(currentHeight < maxHeight);

      if (updateMediaLayout) {
        if (currentHeight == startHeight) {
          mediaLayout.setBottomBarFactor(1f);
          mediaLayout.setHeaderFactor(0f);
        } else if (currentHeight < startHeight) {
          // The floating tabs stay anchored to the composer while the card is pulled down.
          mediaLayout.setBottomBarFactor(useFloatingCardChrome() ? 1f : (float) currentHeight / startHeight);
          mediaLayout.setHeaderFactor(0f);
        } else {
          float barFactor = (float) (getMaxHeight() - currentHeight) / (float) (maxHeight - startHeight);
          mediaLayout.setBottomBarFactor(barFactor);
          mediaLayout.setHeaderFactor(1f - barFactor);
        }
      }
    }
  }

  protected void onUpdateBottomBarFactor (float bottomBarFactor, float counterFactor, float y) {
  }

  private boolean animatingHeight;
  private ValueAnimator heightAnimator;

  protected void animateCurrentHeight (int toHeight, boolean fast) {
    if (animatingHeight) {
      animatingHeight = false;
      if (heightAnimator != null) {
        heightAnimator.cancel();
        heightAnimator = null;
      }
    }

    if (currentHeight == toHeight) {
      return;
    }

    animatingHeight = true;

    final float fromHeight = this.currentHeight;
    final float heightDiff = toHeight - fromHeight;

    heightAnimator = AnimatorUtils.simpleValueAnimator();
    heightAnimator.addUpdateListener(animation -> {
      if (animatingHeight) {
        float factor = AnimatorUtils.getFraction(animation);
        setCurrentHeight(Math.round(fromHeight + heightDiff * factor), true);
      }
    });
    heightAnimator.addListener(new AnimatorListenerAdapter() {
      @Override
      public void onAnimationEnd (Animator animation) {
        animatingHeight = false;
        if (useFloatingCardChrome() && toHeight == getMaxHeight() && isRecyclerAtTop()) {
          forceScrollRecyclerToTop();
        }
      }
    });
    heightAnimator.setInterpolator(AnimatorUtils.DECELERATE_INTERPOLATOR);
    heightAnimator.setDuration(fast ? 150l : MediaLayout.REVEAL_DURATION);
    heightAnimator.start();
  }

  // Height expanding

  public boolean isAnimating () {
    return animatingHeight || useBottomBarChange;
  }

  public boolean isInsideRecyclerView (float x, float y) {
    return y >= recyclerView.getTranslationY() && y <= recyclerView.getTranslationY() + recyclerView.getMeasuredHeight();
  }

  public final int getMaxHeight () {
    return getTargetHeight(); //  - HeaderView.getSize();
  }

  private int moveStartHeight;
  private boolean isMoving;

  private boolean useBottomBarChange;
  private int barChangeFromHeight;
  private int barChangeHeightDiff;

  public void onBottomBarAnimationStart (boolean beforeExit) {
    if (beforeExit) {
      useBottomBarChange = true;
      barChangeFromHeight = currentHeight;
      barChangeHeightDiff = -currentHeight;
    }
  }

  public void onBottomBarAnimationFraction (float factor) {
    if (useBottomBarChange) {
      setCurrentHeight(barChangeFromHeight + (int) ((float) barChangeHeightDiff * factor), false);
    }
  }

  public void onBottomBarAnimationComplete () {
    useBottomBarChange = false;
  }

  public void onRecyclerMovementStarted () {
    moveStartHeight = currentHeight;
    isMoving = true;
    mediaLayout.prepareHeader();
  }

  public boolean handleFling (boolean toUp) {
    if (isMoving) {
      isMoving = false;
      useBottomBarChange = false;

      float expandFactor = currentHeight < startHeight ? 0f : 1f - (float) (getMaxHeight() - currentHeight) / (float) (getMaxHeight() - startHeight);

      mediaLayout.prepareHeader();
      if (toUp) {
        if (canExpandHeight()) {
          animateCurrentHeight(getMaxHeight(), true);
        } else {
          animateCurrentHeight(startHeight, true);
        }
      } else if ((useFloatingCardChrome() && moveStartHeight == getMaxHeight()) || expandFactor >= .2f || !canMinimizeHeight()) {
        animateCurrentHeight(startHeight, false);
      } else {
        useBottomBarChange = true;
        barChangeFromHeight = currentHeight;
        barChangeHeightDiff = -currentHeight;
        mediaLayout.hideBottomBarAndDismiss();
      }

      return true;
    }
    return false;
  }

  private boolean shouldSnapToExpanded () {
    if (!canExpandHeight()) return false;
    int viewportH = contentView != null && contentView.getMeasuredHeight() > 0 ?
      contentView.getMeasuredHeight() : context.getRootView().getMeasuredHeight();
    if (viewportH <= 0) {
      return getExpandFactor() >= .65f;
    }
    return getFloatingCardTop(viewportH) <= viewportH / 3f;
  }

  public void onRecyclerMovementFinished () {
    if (isMoving) {
      isMoving = false;
      useBottomBarChange = false;

      float openFactor = currentHeight >= startHeight ? 1f : (float) currentHeight / (float) startHeight;

      mediaLayout.prepareHeader();

      if (useFloatingCardChrome() && moveStartHeight == getMaxHeight() && currentHeight < moveStartHeight - Screen.getTouchSlop()) {
        animateCurrentHeight(startHeight, false);
      } else if (openFactor <= .45f && !isHeightIncreasing) {
        useBottomBarChange = true;
        barChangeFromHeight = currentHeight;
        barChangeHeightDiff = -currentHeight;
        mediaLayout.hideBottomBarAndDismiss();
      } else if (shouldSnapToExpanded() || (useFloatingCardChrome() && canExpandHeight() && isHeightIncreasing && currentHeight > startHeight + Screen.dp(8f))) {
        animateCurrentHeight(getMaxHeight(), true);
      } else {
        animateCurrentHeight(startHeight, false);
      }
    }
  }

  private boolean recyclerEverMoved;
  private boolean lastMoveSnapped;

  public boolean didLastMoveSnap () {
    if (lastMoveSnapped) {
      lastMoveSnapped = false;
      return true;
    }
    return false;
  }

  public boolean moveRecyclerView (float diffY) {
    lastMoveSnapped = false;
    int maxHeight = canExpandHeight() ? getMaxHeight() : startHeight;
    int newHeight = Math.min(maxHeight, moveStartHeight - (int) diffY);

    if (useFloatingCardChrome() && moveStartHeight == getMaxHeight()) {
      newHeight = Math.max(startHeight, newHeight);
    }
    if (newHeight < startHeight && !canMinimizeHeight()) {
      return false;
    }

    if (currentHeight == newHeight) {
      return newHeight == maxHeight;
    }

    if (!recyclerEverMoved && newHeight > startHeight) {
      recyclerEverMoved = true;
      onRecyclerFirstMovement();
    }

    if (currentHeight > startHeight) {
      mediaLayout.prepareHeader();
    }
    setCurrentHeight(newHeight, true);

    if (useFloatingCardChrome() && isMoving && isHeightIncreasing && canExpandHeight() && moveStartHeight < maxHeight && shouldSnapToExpanded()) {
      isMoving = false;
      lastMoveSnapped = true;
      mediaLayout.prepareHeader();
      animateCurrentHeight(maxHeight, false);
      return false;
    }

    return newHeight == maxHeight;
  }

  // Override

  protected void preload (Runnable after, long timeout) {
    // do heavy load
    if (after != null) {
      after.run();
    }
  }

  @CallSuper
  protected void onRecyclerTopUpdate (float top) {
    if (progressView != null) {
      if (useFloatingCardChrome() && contentView != null) {
        int h = contentView.getMeasuredHeight() > 0 ? contentView.getMeasuredHeight() : getTargetHeight();
        float expand = getExpandFactor();
        float cardTop = getFloatingCardTop(h);
        float cardBottom = Math.max(cardTop + 1f, h - getFloatingCardBottomReserve() * (1f - expand));
        int pvH = progressView.getLayoutParams().height;
        progressView.setTranslationY(cardTop + (cardBottom - cardTop - pvH) * .5f);
      } else {
        progressView.setTranslationY(findYForStaticView(progressView.getLayoutParams().height));
      }
    }
    if (emptyWrap != null && useFloatingCardChrome()) {
      int h = contentView != null && contentView.getMeasuredHeight() > 0 ? contentView.getMeasuredHeight() : getTargetHeight();
      updateEmptyWrapPosition(h, getExpandFactor());
    } else if (emptyView != null) {
      emptyView.setTranslationY(findYForStaticView(Screen.dp(18f)));
    }
    // Use to align overlay views
  }

  public void expandFully () {
    mediaLayout.prepareHeader();
    animateCurrentHeight(getMaxHeight(), false);
  }

  public boolean isExpanded () {
    return useFloatingCardChrome() ? currentHeight > startHeight + Screen.dp(8f) : currentHeight == getMaxHeight();
  }

  public void collapseToStart () {
    int scrollY = getRecyclerScrollY();
    if (scrollY != 0) {
      recyclerView.smoothScrollBy(0, -scrollY);
    }
    animateCurrentHeight(startHeight, false);
  }

  protected void forceScrollRecyclerToTop () {
    RecyclerView.LayoutManager manager = getLayoutManager();
    if (manager != null && manager instanceof LinearLayoutManager) {
      ((LinearLayoutManager) manager).scrollToPositionWithOffset(0, 0);
    }
  }

  protected void onCompleteShow (boolean isPopup) {
    // Do all heavy work like layout or etc, no animation will lag
  }

  protected void onMultiSendPress (View view, @NonNull TdApi.MessageSendOptions options, boolean disableMarkdown) {
    // Send all selected shit
  }

  protected void addCustomItems (View view, @NonNull List<HapticMenuHelper.MenuItem> hapticItems) {
    // Add specific items
  }

  protected boolean canRemoveMarkdown () {
    return false;
  }

  protected void onCancelMultiSelection () {
    // unselect all selected shit
  }

  protected ViewGroup createCustomBottomBar () {
    return null;
  }

  @Override
  public void destroy () {
    super.destroy();
    if (emptyHeightAnimator != null) {
      emptyHeightAnimator.cancel();
      emptyHeightAnimator = null;
    }
    if (emptyFadeAnimator != null) {
      emptyFadeAnimator.cancel();
      emptyFadeAnimator = null;
    }
    if (recyclerView != null) {
      Views.destroyRecyclerView(recyclerView);
    }
  }
}