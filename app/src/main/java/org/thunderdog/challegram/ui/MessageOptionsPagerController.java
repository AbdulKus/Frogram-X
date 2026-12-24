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
 * File created on 21/11/2016
 */
package org.thunderdog.challegram.ui;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.collection.SparseArrayCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.Client;
import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.emoji.MediaStickersAdapter;
import org.thunderdog.challegram.component.sticker.StickerSmallView;
import org.thunderdog.challegram.config.Config;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.data.TGMessage;
import org.thunderdog.challegram.data.TGReaction;
import org.thunderdog.challegram.navigation.HeaderView;
import org.thunderdog.challegram.navigation.Menu;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.navigation.ViewPagerHeaderViewReactionsCompact;
import org.thunderdog.challegram.navigation.ViewPagerTopView;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.ColorState;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Keyboard;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.util.DrawableProvider;
import org.thunderdog.challegram.util.OptionDelegate;
import org.thunderdog.challegram.util.text.Counter;
import org.thunderdog.challegram.util.text.TextColorSet;
import org.thunderdog.challegram.v.CustomRecyclerView;
import org.thunderdog.challegram.widget.CustomTextView;
import org.thunderdog.challegram.widget.GlassMenuStyle;
import org.thunderdog.challegram.widget.GlassStyle;
import org.thunderdog.challegram.widget.PopupLayout;
import org.thunderdog.challegram.widget.ProfileCardBackground;
import org.thunderdog.challegram.widget.ViewPager;
import org.thunderdog.challegram.widget.decoration.ItemDecorationFirstViewTop;
import org.thunderdog.challegram.widget.emoji.EmojiLayoutRecyclerController;

import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.MathUtils;
import me.vkryl.core.StringUtils;
import tgx.td.Td;

public class MessageOptionsPagerController extends BottomSheetViewController<OptionDelegate> implements
  FactorAnimator.Target, View.OnClickListener, Menu, DrawableProvider, PopupLayout.TouchDownInterceptor,
  Counter.Callback, TextColorSet {

  private final State state;
  private final ViewPagerTopView.Item[] counters;
  private int startPage = 0;

  public MessageOptionsPagerController (Context context, Tdlib tdlib, Options options, TGMessage message, TdApi.ReactionType defaultReactionType, OptionDelegate optionDelegate) {
    super(context, tdlib);
    if (optionDelegate == null)
      throw new IllegalArgumentException();
    setArguments(optionDelegate);

    this.state = new State(message, options, this::onReactionClick);
    this.state.headerAlwaysVisibleCountersWidth = 0;

    this.counters = new ViewPagerTopView.Item[getPagerItemCount()];

    int i = 0;
    if (state.needShowMessageOptions) {
      OPTIONS_POSITION = i++;
      counters[OPTIONS_POSITION] = new ViewPagerTopView.Item();
    } else {
      OPTIONS_POSITION = -1;
    }

    if (state.needShowMessageReactionSenders) {
      ALL_REACTED_POSITION = i++;
      counters[ALL_REACTED_POSITION] = new ViewPagerTopView.Item(new Counter.Builder()
        .noBackground().allBold(true).textSize(13f).colorSet(this).callback(this)
        .drawable(R.drawable.baseline_favorite_16, 16f, 6f, Gravity.LEFT)
        .build(), this, Screen.dp(16));
      counters[ALL_REACTED_POSITION].counter.setCount(message.getMessageReactions().getTotalCount(), false);
      state.headerAlwaysVisibleCountersWidth += counters[ALL_REACTED_POSITION].calculateWidth(null, Screen.dp(ViewPagerTopView.DEFAULT_ITEM_SPACING));
    } else {
      ALL_REACTED_POSITION = -1;
    }

    if (state.needShowMessageViews) {
      SEEN_POSITION = i++;
      counters[SEEN_POSITION] = new ViewPagerTopView.Item(new Counter.Builder()
        .noBackground().allBold(true).textSize(13f).colorSet(this).callback(this).visibleIfZero()
        .drawable(R.drawable.baseline_visibility_16, 16f, 6f, Gravity.LEFT)
        .build(), this, Screen.dp(16));
      counters[SEEN_POSITION].counter.setCount(1, false);
      int itemWidth = counters[SEEN_POSITION].calculateWidth(null, Screen.dp(ViewPagerTopView.DEFAULT_ITEM_SPACING)); // - Screen.dp(16);
      state.headerAlwaysVisibleCountersWidth += itemWidth;
      counters[SEEN_POSITION].setStaticWidth(itemWidth - Screen.dp(16));
      counters[SEEN_POSITION].counter.setCount(Tdlib.CHAT_LOADING, false);
      getMessageOptions();
    } else {
      SEEN_POSITION = -1;
    }

    if (state.needShowMessageReactionSenders) {
      REACTED_START_POSITION = i;
      for (TdApi.MessageReaction reaction : state.messageReactions.reactions) {
        TGReaction tgReaction = tdlib.getReaction(reaction.type);
        counters[i] = new ViewPagerTopView.Item(tgReaction, new Counter.Builder()
          .noBackground().allBold(true).textSize(13f).colorSet(this).callback(this)
          .build(), this, Screen.dp(9));
        counters[i].counter.setCount(reaction.totalCount, false);
        if (Td.equalsTo(reaction.type, defaultReactionType)) {
          startPage = i;
        }
        i += 1;
      }
    } else {
      REACTED_START_POSITION = -1;
    }

    if (!state.needShowMessageOptions) {
      state.headerAlwaysVisibleCountersWidth = 0;
    }
  }

  private ViewPagerHeaderViewReactionsCompact headerCell;

  // Create view

  private float headerViewOverTranslation;

  public void setHeaderViewOverTranslation (float headerViewOvertranslation) {
    this.headerViewOverTranslation = headerViewOvertranslation;
    if (headerView != null) {
      headerView.setTranslationY(headerTranslationY);
    }
  }

  @Override
  protected HeaderView onCreateHeaderView () {
    HeaderView headerView = new HeaderView(context) {
      @Override
      protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(Screen.dp(54f), MeasureSpec.EXACTLY));
      }

      @Override
      protected void onLayout (boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (startPage != 0) {
          setCurrentPagerPosition(startPage, false);
          startPage = 0;
        }
      }

      private float rTranslationY;

      @Override
      public void setTranslationY (float translationY) {
        super.setTranslationY(translationY + (rTranslationY = headerViewOverTranslation));
      }

      @Override
      public float getTranslationY () {
        return super.getTranslationY() - rTranslationY;
      }
    };
    headerView.initWithSingleController(this, false);
    headerView.getFilling().setShadowAlpha(0f);
    headerView.getBackButton().setIsReverse(true);
    if (state.needShowReactionsPopupPicker || state.needShowMessageOptions) {
      headerView.setBackground(null);
    } else {
      ViewSupport.setThemedBackground(headerView, ColorId.background, this);
    }

    return headerView;
  }

  @Override
  public boolean supportsBottomInset () {
    return true;
  }

  @Override
  protected void onBottomInsetChanged (int extraBottomInset, int extraBottomInsetWithoutIme, boolean isImeInset) {
    super.onBottomInsetChanged(extraBottomInset, extraBottomInsetWithoutIme, isImeInset);
    if (reactionsPickerController != null) {
      reactionsPickerController.setBottomInset(extraBottomInset, extraBottomInsetWithoutIme);
    }
  }

  @Override
  protected void onBeforeCreateView () {
    headerCell = new ViewPagerHeaderViewReactionsCompact(context, state) {
      @Override
      public void onThemeInvalidate (boolean isTempUpdate) {
        setHeaderBackgroundFactor(headerBackgroundFactor);
        getBackButton().setColor(Theme.getColor(ColorId.headerLightIcon));
        setCardFillColor(currentHeaderCardFillColor());
        super.onThemeInvalidate(isTempUpdate);
      }
    };
    addThemeInvalidateListener(headerCell);
  }

  @Override
  protected View onCreateView (Context context) {
    ViewGroup vg = (ViewGroup) super.onCreateView(context);

    if (state.needShowReactionsPopupPicker) {
      reactionsPickerWrapper = new FrameLayoutFix(context) {
        @Override
        protected void onSizeChanged (int w, int h, int oldw, int oldh) {
          super.onSizeChanged(w, h, oldw, oldh);
          state.pickerGridWidth = w;
          updatePickerWidth(getFloatingCardFactor());
        }

        @Override
        public boolean dispatchTouchEvent (MotionEvent ev) {
          if (needIgnoreTouchEvent(ev)) {
            return false;
          }
          return super.dispatchTouchEvent(ev);
        }

        @Override
        public boolean onInterceptTouchEvent (MotionEvent ev) {
          if (needIgnoreTouchEvent(ev)) {
            return false;
          }
          return super.onInterceptTouchEvent(ev);
        }

        @Override
        public boolean onTouchEvent (MotionEvent ev) {
          if (needIgnoreTouchEvent(ev)) {
            return false;
          }
          return super.onTouchEvent(ev);
        }

        private boolean needIgnoreTouchEvent (MotionEvent ev) {
          return (ev.getAction() == MotionEvent.ACTION_DOWN && !between(ev.getY(), getPickerTop(),
            getPickerBottom()));
        }

        private boolean between (float y, float a, float b) {
          return y > a && y < b;
        }

        private android.graphics.Path pickerClipPath;
        private android.graphics.Paint pickerContourPaint;

        @Override
        protected void dispatchDraw (Canvas canvas) {
          float floating = getFloatingCardFactor();
          float top = getPickerTop();
          float bottom = getPickerBottom();
          if (bottom <= top) return;

          float topRadius = Math.min(Screen.dp(GlassStyle.RADIUS_DP), Math.max(0f, top - HeaderView.getTopOffset()));
          canvas.save();
          if (floating <= 0f) {
            if (topRadius > 0f && getMeasuredWidth() > 0) {
              if (pickerClipPath == null) {
                pickerClipPath = new android.graphics.Path();
              }
              pickerClipPath.reset();
              pickerClipPath.addRoundRect(0f, top, getMeasuredWidth(), bottom + topRadius, topRadius, topRadius, android.graphics.Path.Direction.CW);
              canvas.clipPath(pickerClipPath);
            } else {
              canvas.clipRect(0, top, getMeasuredWidth(), bottom);
            }
            canvas.drawRect(0, top, getMeasuredWidth(), bottom, Paints.fillingPaint(Theme.getColor(getBackgroundColorId())));
          } else {
            canvas.clipRect(0, top, getMeasuredWidth(), bottom);
          }
          // Reveal the grid itself under the arrow. A painted mask would cover the
          // card with a second colour while the header fades in either direction.
          float open = reactionsPickerVisibility.getFloatValue();
          if (open < 1f && headerView.getVisibility() == View.VISIBLE) {
            float edge = headerView.getX() - getX() + headerCell.getReactionPickerHiddenZoneLeft();
            canvas.clipRect(0f, top, MathUtils.fromTo(edge, getWidth(), open), bottom);
          }
          super.dispatchDraw(canvas);
          if (floating <= 0f && topRadius > 0f && !Theme.isDark() && getMeasuredWidth() > 0) {
            if (pickerContourPaint == null) {
              pickerContourPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
              pickerContourPaint.setStyle(android.graphics.Paint.Style.STROKE);
              pickerContourPaint.setStrokeWidth(Screen.dp(.75f));
            }
            pickerContourPaint.setColor(ColorUtils.setAlphaComponent(Theme.getColor(ColorId.glassText), Math.round(.09f * 255f)));
            float halfStroke = pickerContourPaint.getStrokeWidth() * .5f;
            canvas.clipRect(0f, top, getMeasuredWidth(), top + topRadius + pickerContourPaint.getStrokeWidth());
            canvas.drawRoundRect(halfStroke, top + halfStroke, getMeasuredWidth() - halfStroke, bottom + topRadius, topRadius, topRadius, pickerContourPaint);
          }
          canvas.restore();
        }
      };
      vg.addView(reactionsPickerWrapper, 2, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
      reactionsPickerWrapper.addView(createReactionsPopupPicker());
    }
    updateFloatingLayout();
    return vg;
  }

  private int appliedFloatingSideMargin = -1;
  private float lastFloatingFactor = -1f;

  @Override
  protected int getBackgroundColorId () {
    // Match the emoji section bar. During expansion the parent paints the entire
    // card, so the grid and the departing options cannot diverge in colour.
    return reactionsPickerVisibility != null && reactionsPickerVisibility.getFloatValue() > 0f
      ? ColorId.filling : super.getBackgroundColorId();
  }

  private int currentHeaderCardFillColor () {
    float floating = getFloatingCardFactor();
    if (floating <= 0f) {
      return 0;
    }
    return floating >= .999f
      ? ProfileCardBackground.fillingColor()
      : ColorUtils.blendARGB(Theme.getColor(getBackgroundColorId()), ProfileCardBackground.fillingColor(), floating);
  }

  private void setSideMargins (View view, int sideMargin) {
    if (view == null || !(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
      return;
    }
    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
    if (lp.leftMargin != sideMargin || lp.rightMargin != sideMargin) {
      lp.leftMargin = sideMargin;
      lp.rightMargin = sideMargin;
      view.requestLayout();
    }
  }

  private void updatePickerWidth (float floating) {
    // Keep one span count throughout the reveal, even at a column breakpoint.
    if (reactionsPickerWrapper != null && reactionsPickerWrapper.getWidth() > 0) {
      reactionsPickerWrapper.setScaleX(1f - 2f * Screen.dp(GlassStyle.SIDE_DP) * floating / reactionsPickerWrapper.getWidth());
    }
  }

  private void updateFloatingLayout () {
    float floating = getFloatingCardFactor();
    updatePickerWidth(floating);
    // The options and header leave the screen at their original layout width.
    int sideMargin = Math.round(Screen.dp(GlassStyle.SIDE_DP) * getOptionsCardFactor());
    if (appliedFloatingSideMargin != sideMargin) {
      appliedFloatingSideMargin = sideMargin;
      setSideMargins(contentView, sideMargin);
      setSideMargins(headerView, sideMargin);
    }
    if (fixView != null) {
      int desiredVis = (floating > 0f || (reactionsPickerVisibility != null && reactionsPickerVisibility.getValue())) ? View.GONE : View.VISIBLE;
      if (fixView.getVisibility() != desiredVis) {
        fixView.setVisibility(desiredVis);
      }
    }
    if (headerCell != null) {
      headerCell.setCardFillColor(currentHeaderCardFillColor());
    }
    if (Math.abs(floating - lastFloatingFactor) > .001f) {
      lastFloatingFactor = floating;
      if (wrapView != null) {
        wrapView.invalidate();
      }
      if (reactionsPickerWrapper != null) {
        reactionsPickerWrapper.invalidate();
      }
    }
  }

  @Override
  protected float getFloatingCardFactor () {
    float pickerClosed = reactionsPickerVisibility != null ? Math.max(0f, 1f - reactionsPickerVisibility.getFloatValue()) : 1f;
    return getOptionsCardFactor() * pickerClosed;
  }

  private float getOptionsCardFactor () {
    if (!state.needShowMessageOptions) {
      return 0f;
    }
    float page0 = currentMediaPosition == 0 ? Math.max(0f, 1f - currentPositionOffset) : 0f;
    float topClearance = MathUtils.clamp((headerTranslationY - HeaderView.getTopOffset() - Screen.dp(12f)) / Screen.dp(24f));
    return page0 * topClearance;
  }

  @Override
  protected int getBottomCardMargin () {
    return state.needShowMessageOptions ? GlassMenuStyle.bottomMargin() : 0;
  }

  @Override
  protected boolean drawFloatingHeaderSeparator () {
    return state.needShowMessageOptions;
  }

  @Override
  protected boolean isFloatingSheetChild (View child) {
    return child == reactionsPickerWrapper;
  }

  @Override
  protected float getFloatingSheetTop () {
    return Math.min(headerTranslationY, getPickerTop());
  }

  @Override
  protected boolean shouldDrawDefaultTopContour () {
    return reactionsPickerWrapper == null;
  }

  private void invalidatePickerWrapper () {
    if (reactionsPickerWrapper != null) {
      reactionsPickerWrapper.invalidate();
      setHeaderViewOverTranslation(getPickerTop() - headerTranslationY);
    }
  }

  @Override
  protected void setHeaderPosition (float y) {
    super.setHeaderPosition(y);
    checkReactionPickerPosition();
    updateFloatingLayout();
  }

  @Override
  protected void onCreateView (Context context, FrameLayoutFix contentView, ViewPager pager) {
    pager.setOffscreenPageLimit(1);
    prepareControllerForPosition(startPage, null);
    tdlib.ui().post(this::launchOpenAnimation);

    headerCell.getTopView().setItemPadding(Screen.dp(0));
    headerCell.getTopView().setItems(Arrays.asList(counters));
    headerCell.getTopView().setOnItemClickListener(this);
    headerCell.getTopView().setSelectionColorId(ColorId.text);
    addThemeInvalidateListener(headerCell.getTopView());

    headerCell.getBackButton().setColor(Theme.getColor(ColorId.headerLightIcon));
    headerCell.getBackButton().setOnClickListener((v) -> {
      if (state.needShowMessageOptions) {
        headerCell.getTopView().getOnItemClickListener().onPagerItemClick(0);
      } else {
        hidePopupWindow(true);
      }
    });

    if (headerCell.getMoreButton() != null) {
      headerCell.getMoreButton().setOnClickListener(v -> showReactionPicker());
    }
  }

  @Override
  public void onPageScrolled (int position, float positionOffset, int positionOffsetPixels) {
    positionOffset = ViewPager.clampPositionOffset(positionOffset);
    if (this.checkedBasePosition != position) {
      checkedBasePosition = position;
      checkContentScrollY(position);
    }
    if (positionOffset == 0f) {
      checkedPosition = -1;
    }
    if (positionOffset != 0f) {
      int checkPosition = position + 1;
      if (this.checkedPosition != checkPosition) {
        this.checkedPosition = checkPosition;
        checkContentScrollY(checkPosition);
      }
    }
    currentMediaPosition = position;
    currentPositionOffset = positionOffset;
    setIgnoreAnyPagerScrollEventsBecauseOfMovements(positionOffset != 0f);

    if (headerCell != null) {
      headerCell.onPageScrolled(position, positionOffset);
    }

    if (position == 0 && positionOffset == 0f && state.needShowMessageOptions) {
      ViewController<?> controller = findCachedControllerByPosition(0);
      if (controller instanceof BottomSheetViewController.BottomSheetBaseControllerPage) {
        ((BottomSheetBaseControllerPage) controller).onScrollToBottomRequested();
      }
    }

    if (position == 0 && state.needShowMessageOptions) {
      float targetPosition = getContentOffset() + HeaderView.getTopOffset();
      float animPosition = targetPosition + (lastHeaderPosition - targetPosition) * positionOffset;
      setHeaderPosition(animPosition);
      if (positionOffset == 0f) {
        lastHeaderPosition = targetPosition;
      }
    }

    if (reactionsPickerRecyclerView != null) {
      reactionsPickerRecyclerView.setTranslationX(-MathUtils.clamp(position + positionOffset) * reactionsPickerRecyclerView.getMeasuredWidth());
      invalidatePickerWrapper();
    }

    updateFloatingLayout();
    super.onPageScrolled(position, positionOffset, positionOffsetPixels);
  }

  @Override
  protected void setHeaderBackgroundFactor (float headerBackgroundFactor) {
    final int headerBackground = ColorUtils.blendARGB(
      Theme.getColor(ColorId.background),
      Theme.getColor(ColorId.headerLightBackground),
      headerBackgroundFactor
    );
    setLickViewColor(headerBackground);
    if (headerView != null && !state.needShowReactionsPopupPicker) {
      headerView.setBackgroundColor(headerBackground);
    }
    if (headerCell != null) {
      headerCell.updatePaints(headerBackground);
    }
    invalidatePickerWrapper();
  }

  //

  private TdApi.MessageViewers messageViewers;
  private void getMessageOptions () {
    tdlib.send(new TdApi.GetMessageViewers(state.message.getChatId(), state.message.getId()), (messageViewers, error) -> {
      if (error != null) {
        return;
      }
      runOnUiThreadOptional(() -> {
        this.messageViewers = messageViewers;
        if (SEEN_POSITION != -1) {
          counters[SEEN_POSITION].counter.setCount(messageViewers.viewers.length, false);
        }
      });
    });
  }



  private CharSequence cachedHint;
  private int cachedHintHeight, cachedHintAvailWidth;

  private int getOptionItemsHeight () {
    int padV = Screen.dp(GlassMenuStyle.PADDING_DP);
    int optionItemsHeight = state.options.items != null ? padV * 2 + Screen.dp(50f) * state.options.items.length : 0;
    int hintHeight;
    if (!StringUtils.isEmpty(state.options.info)) {
      int availWidth = Screen.currentWidth() - Screen.dp(GlassStyle.SIDE_DP) * 2 - Screen.dp(18f) * 2; // FIXME: rely on parent view width
      if (cachedHint != null && cachedHintAvailWidth == availWidth && cachedHint.equals(state.options.info)) {
        hintHeight = cachedHintHeight;
      } else {
        hintHeight = CustomTextView.measureHeight(this, state.options.info, 0, 15f, availWidth);
        cachedHint = state.options.info;
        cachedHintAvailWidth = availWidth;
        cachedHintHeight = hintHeight;
      }
      hintHeight += Screen.dp(14f) + Screen.dp(6f);
    } else {
      hintHeight = 0;
    }
    if (state.emojiPackIds.length > 0) {
      hintHeight += Screen.dp(40);
    }
    if (state.options.subtitle != null) {
      // FIXME: this works only for single line
      hintHeight += Screen.dp(15f) + Screen.dp(7f) + Screen.dp(8f);
    }
    return optionItemsHeight + hintHeight;
  }

  @Override
  protected int getContentOffset () {
    if (state.needShowMessageOptions) {
      return (getTargetHeight()
        - (Screen.dp(54) + HeaderView.getTopOffset())
        - getOptionItemsHeight()
        - GlassMenuStyle.bottomMargin()
        - (Settings.instance().useEdgeToEdge() ? context().getRootView().getSystemInsetsWithoutIme().bottom : 0)
      );
    } else {
      return Screen.currentHeight() / 2;
    }
  }

  // Pager

  private final int OPTIONS_POSITION;
  private final int SEEN_POSITION;
  private final int ALL_REACTED_POSITION;
  private final int REACTED_START_POSITION;

  public @Nullable MessageOptionsController findOptionsController () {
    return (MessageOptionsController) findCachedControllerByPosition(OPTIONS_POSITION);
  }

  @Override
  protected ViewController<?> onCreatePagerItemForPosition (Context context, int position) {
    if (position == OPTIONS_POSITION) {
      View.OnClickListener onClickListener = view -> {
        if (getArgumentsStrict().onOptionItemPressed(view, view.getId())) {
          hidePopupWindow(true);
        }
      };

      MessageOptionsController c = new MessageOptionsController(context, this.tdlib, getThemeListeners());
      c.setArguments(new MessageOptionsController.Args(state.options, onClickListener, state.message.getFirstEmojiId(), state.emojiPackIds, () -> hidePopupWindow(true)));
      c.getValue();
      setHeaderPosition(getContentOffset() + HeaderView.getTopOffset());
      setDefaultListenersAndDecorators(c);
      return c;
    }

    if (position == ALL_REACTED_POSITION) {
      MessageOptionsReactedController c = new MessageOptionsReactedController(context, this.tdlib, getPopupLayout(), state.message, null);
      c.getValue();
      if (isFirstCreation && !state.needShowMessageOptions) {
        setHeaderPosition(getContentOffset() + HeaderView.getTopOffset());
        isFirstCreation = false;
      }
      setDefaultListenersAndDecorators(c);
      return c;
    }

    if (position == SEEN_POSITION) {
      MessageOptionsSeenController c = new MessageOptionsSeenController(context, this.tdlib, getPopupLayout(), state.message);
      c.getValue();
      if (isFirstCreation && !state.needShowMessageOptions) {
        setHeaderPosition(getContentOffset() + HeaderView.getTopOffset());
        isFirstCreation = false;
      }
      setDefaultListenersAndDecorators(c);
      return c;
    }

    if (position >= REACTED_START_POSITION && REACTED_START_POSITION != -1) {
      MessageOptionsReactedController c = new MessageOptionsReactedController(context, this.tdlib, getPopupLayout(), state.message, state.messageReactions.reactions[position - REACTED_START_POSITION].type);
      c.getValue();
      if (isFirstCreation && !state.needShowMessageOptions) {
        setHeaderPosition(getContentOffset() + HeaderView.getTopOffset());
        isFirstCreation = false;
      }
      setDefaultListenersAndDecorators(c);
      return c;
    }

    throw new IllegalArgumentException("position == " + position);
  }

  @Override
  protected int getPagerItemCount () {
    return state.getPagesCount();
  }

  @Override
  public View getCustomHeaderCell () {
    return headerCell;
  }




  // getters

  @Override
  public int getId () {
    return R.id.controller_messageOptionsPager;
  }

  @Override
  public boolean needsTempUpdates () {
    return true;
  }

  @Override
  protected int getHeaderHeight () {
    return Screen.dp(54);
  }


  // listeners

  @Override
  public void onClick (View v) {

  }

  @Override
  public boolean performOnBackPressed (boolean fromTop, boolean commit) {
    if (reactionsPickerVisibility != null && reactionsPickerVisibility.getValue()) {
      if (!reactionsPickerController.performOnBackPressed(fromTop, commit)) {
        if (commit) {
          hideReactionPicker();
        }
      }
      return true;
    }
    return false;
  }

  @Override
  public void hideSoftwareKeyboard () {
    if (reactionsPickerController != null) {
      reactionsPickerController.hideSoftwareKeyboard();
      return;
    }
    super.hideSoftwareKeyboard();
  }

  @Override
  public void destroy () {
    super.destroy();
    if (reactionsPickerController != null) {
      reactionsPickerController.destroy();
    }
  }

  @Override
  public void onThemeColorsChanged (boolean areTemp, ColorState state) {
    super.onThemeColorsChanged(areTemp, state);
    if (headerView != null) {
      headerView.resetColors(this, null);
    }
    if (headerCell != null) {
      headerCell.setCardFillColor(currentHeaderCardFillColor());
    }
    if (wrapView != null) {
      wrapView.invalidate();
    }
    invalidatePickerWrapper();
  }

  @Override
  public void onCounterAppearanceChanged (Counter counter, boolean sizeChanged) {
    if (headerCell != null) {
      headerCell.getTopView().invalidate();
    }
  }


  // Sparse drawable function
  private SparseArrayCompat<Drawable> sparseDrawables;

  @Override
  public final SparseArrayCompat<Drawable> getSparseDrawableHolder () {
    return (sparseDrawables != null ? sparseDrawables : (sparseDrawables = new SparseArrayCompat<>()));
  }

  @Override
  public final Resources getSparseDrawableResources () {
    return context().getResources();
  }


  //

  @Override
  public int defaultTextColor () {
    return Theme.getColor(ColorId.text);
  }

  private Client.ResultHandler handler (View v, Runnable onSuccess) {
    return object -> {
      switch (object.getConstructor()) {
        case TdApi.Ok.CONSTRUCTOR:
          tdlib.ui().post(onSuccess);
          break;
        case TdApi.Error.CONSTRUCTOR:
          tdlib.ui().post(() -> onSendError(v, (TdApi.Error) object));
          break;
      }
    };
  }

  private void onSendError (View v, TdApi.Error error) {
    // Popup dismisses immediately on reaction tap, so anchor errors on the chat message (or toast)
    // instead of the detached sheet view whose screen position collapses to (0, 0).
    state.message.showReactionError(error);
  }

  @Override
  @SuppressWarnings("deprecation")
  protected void setupPopupLayout (PopupLayout popupLayout) {
    popupLayout.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    popupLayout.setBoundController(this);
    popupLayout.setPopupHeightProvider(this);
    popupLayout.init(true);
    //popupLayout.setHideKeyboard();
    popupLayout.setNeedRootInsets();
    popupLayout.setTouchProvider(this);
    popupLayout.setIgnoreHorizontal();
    popupLayout.setTouchDownInterceptor(this);

   // super.setupPopupLayout(popupLayout);
  }

  private static final int KEYBOARD_HEIGHT = 2;
  private final FactorAnimator keyboardHeight = new FactorAnimator(KEYBOARD_HEIGHT, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 220L, 0);

  @Override
  public boolean onKeyboardStateChanged (boolean visible) {
    final boolean r = super.onKeyboardStateChanged(visible);
    keyboardHeight.animateTo(getKeyboardState() ? Keyboard.getSize(Keyboard.getSize()) : 0);
    if (reactionsPickerRecyclerView != null) {
      reactionsPickerRecyclerView.invalidateItemDecorations();
    }
    return r;
  }

  /* Reactions popup picker */

  private static final int REACTIONS_PICKER_VISIBILITY_ANIMATOR_ID = 0;

  private BoolAnimator reactionsPickerVisibility;

  private FrameLayoutFix reactionsPickerWrapper;
  private ReactionsPickerController reactionsPickerController;
  private CustomRecyclerView reactionsPickerRecyclerView;
  private PickerOpenerScrollListener reactionsPickerScrollListener;
  private View reactionsPickerBottomHeaderView;
  private boolean doNotUpdateScrollReactionPicker;
  private ItemDecorationFirstViewTop reactionPickerTopDecoration;

  private CustomRecyclerView createReactionsPopupPicker () {
    reactionsPickerVisibility = new BoolAnimator(REACTIONS_PICKER_VISIBILITY_ANIMATOR_ID, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 280L, false);
    reactionsPickerController = new ReactionsPickerController(context, tdlib) {
      @Override
      protected void onBottomHeaderEnterSearchMode () {
        reactionPickerTopDecoration.scheduleDisableDecorationOffset();
      }

      @Override
      protected void onBottomHeaderLeaveSearchMode () {
        reactionPickerTopDecoration.enableDecorationOffset();
      }
    };
    reactionsPickerController.setArguments(state);
    reactionsPickerController.setBottomInset(extraBottomInset, extraBottomInsetWithoutIme);
    reactionsPickerController.getValue();

    reactionsPickerRecyclerView = reactionsPickerController.getRecyclerView();
    reactionsPickerRecyclerView.setBackground(null);
    reactionsPickerRecyclerView.setClipToPadding(false);

    reactionPickerTopDecoration = ItemDecorationFirstViewTop.attach(reactionsPickerRecyclerView, this::getReactionPickerOffsetTopReal);
    reactionsPickerRecyclerView.addItemDecoration(new RecyclerView.ItemDecoration() {
      @Override
      public void getItemOffsets (@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        final int position = parent.getChildAdapterPosition(view);
        final int itemCount = parent.getAdapter().getItemCount();
        final boolean isUnknown = position == RecyclerView.NO_POSITION;
        final int itemType = position < itemCount && !isUnknown ? parent.getAdapter().getItemViewType(position) : -1;
        int leftRight = 0, bottom = 0;

        if (itemType == MediaStickersAdapter.StickerHolder.TYPE_STICKER || view instanceof StickerSmallView) {
          leftRight = Screen.dp(-1);
        }

        if (position == itemCount - 1) {
          int keyboardHeight = getKeyboardState() ? Keyboard.getSize(Keyboard.getSize()) : 0;
          bottom = Math.max(parent.getMeasuredHeight() - parent.getPaddingBottom() - reactionsPickerController.measureItemsHeight(), keyboardHeight + Screen.dp(64));
        }

        outRect.set(leftRight, 0, leftRight, bottom);
      }
    });
    reactionsPickerRecyclerView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    reactionsPickerRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrolled (@NonNull RecyclerView recyclerView, int dx, int dy) {
        invalidatePickerWrapper();
        checkReactionPickerHeaderTopVisibility();
      }

      @Override
      public void onScrollStateChanged (@NonNull RecyclerView recyclerView, int newState) {
        if (newState == RecyclerView.SCROLL_STATE_IDLE) {
          invalidatePickerWrapper();
          checkReactionPickerHeaderTopVisibility();
        }
      }
    });
    reactionsPickerRecyclerView.addOnScrollListener(reactionsPickerScrollListener = new PickerOpenerScrollListener());
    reactionsPickerRecyclerView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
      invalidatePickerWrapper();
      checkReactionPickerHeaderTopVisibility();
    });

    return reactionsPickerRecyclerView;
  }

  private void showReactionPicker () {
    fixView.setVisibility(View.GONE);

    if (reactionsPickerBottomHeaderView == null) {
      reactionsPickerBottomHeaderView = reactionsPickerController.getBottomHeaderViewGroup();
      reactionsPickerBottomHeaderView.setAlpha(0f);
      reactionsPickerBottomHeaderView.setVisibility(View.GONE);
      reactionsPickerController.getTopHeaderView().getBackButton().setOnClickListener(v -> {
        hideReactionPicker();
      });

      if (state.needShowCustomEmojiInsidePicker) {
        wrapView.addView(reactionsPickerBottomHeaderView);
      }
      wrapView.addView(reactionsPickerController.getTopHeaderView());
      reactionsPickerController.prepareToShow();
    }

    reactionsPickerVisibility.setValue(true, true);

  }

  private void hideReactionPicker () {
    doNotUpdateScrollReactionPicker = true;
    reactionsPickerRecyclerView.stopScroll();
    reactionsPickerScrollListener.reset(true);
    reactionsPickerVisibility.setValue(false, true);
    reactionsPickerController.closeBottomHeaderSearchMode(false);
    reactionsPickerController.scrollToDefaultPosition(getReactionPickerOffsetTopReal());
    reactionPickerTopDecoration.enableDecorationOffset();
    contentView.setVisibility(View.VISIBLE);
    if (headerView != null) {
      headerView.setVisibility(View.VISIBLE);
    }
  }

  @Override
  protected void onCustomShowComplete () {
    super.onCustomShowComplete();
    if (reactionsPickerRecyclerView != null) {
      reactionsPickerRecyclerView.invalidateItemDecorations();
      reactionsPickerRecyclerView.scrollToPosition(0);
    }
  }

  private void checkReactionPickerPosition () {
    if (reactionsPickerWrapper == null) {
      return;
    }

    float y = MathUtils.fromTo(0, Math.min(getReactionPickerOffsetTopDefault() - getReactionPickerOffsetTopReal(), 0), reactionsPickerVisibility.getFloatValue());
    boolean isNotInScroll = reactionsPickerRecyclerView.getScrollState() == RecyclerView.SCROLL_STATE_IDLE;
    if (isNotInScroll && !doNotUpdateScrollReactionPicker) {
      LinearLayoutManager manager = (LinearLayoutManager) reactionsPickerRecyclerView.getLayoutManager();
      View first = manager.findViewByPosition(0);
      if (first == null) {
        manager.scrollToPositionWithOffset(0, Math.round(y));
      } else if (!reactionsPickerRecyclerView.isComputingLayout()) {
        int dy = manager.getDecoratedTop(first) - reactionsPickerRecyclerView.getPaddingTop() - Math.round(y);
        if (dy != 0) reactionsPickerRecyclerView.scrollBy(0, dy);
      }
    }

    reactionsPickerRecyclerView.setTranslationY((headerTranslationY - Math.max(getHeaderHeight(), getContentOffset()) - HeaderView.getTopOffset())
      * (1f - reactionsPickerVisibility.getFloatValue()));
    invalidatePickerWrapper();
    checkReactionPickerHeaderTopVisibility();
  }

  private void onReactionClick (View v, TGReaction reaction, boolean isLongClick) {
    if (isLongClick) {
      if (Config.DISABLE_ANONYMOUS_NON_OWNER_REACTIONS && tdlib.isAnonymousAdminNonCreator(state.message.getChatId())) {
        return;
      }
      int[] positionCords = new int[2];
      v.getLocationOnScreen(positionCords);

      int startX = positionCords[0] + v.getMeasuredWidth() / 2;
      int startY = positionCords[1] + v.getMeasuredHeight() / 2;

      if (!Config.PROTECT_ANONYMOUS_REACTIONS || state.message.messagesController().callNonAnonymousProtection(state.message.getId() + reaction.getId(), tooltipManager().builder(v))) {
        if (state.message.getMessageReactions().toggleReaction(reaction.type, true, true, handler(v, () -> {
        }))) {
          state.message.scheduleSetReactionAnimationFullscreenFromBottomSheet(reaction, new Point(startX, startY));
        }
        hidePopupWindow(true);
      }
    } else {
      int[] positionCords = new int[2];
      v.getLocationOnScreen(positionCords);

      int startX = positionCords[0] + v.getMeasuredWidth() / 2;
      int startY = positionCords[1] + v.getMeasuredHeight() / 2;

      boolean hasReaction = state.message.getMessageReactions().hasReaction(reaction.type);
      if (Config.DISABLE_ANONYMOUS_NON_OWNER_REACTIONS && !hasReaction && tdlib.isAnonymousAdminNonCreator(state.message.getChatId())) {
        tooltipManager().builder(v).show(tdlib, R.string.error_ANONYMOUS_REACTIONS_DISABLED).hideDelayed();
        return;
      }
      if (!Config.PROTECT_ANONYMOUS_REACTIONS || hasReaction || state.message.messagesController().callNonAnonymousProtection(state.message.getId() + reaction.getId(), tooltipManager().builder(v))) {
        if (state.message.getMessageReactions().toggleReaction(reaction.type, false, true, handler(v, () -> {
        }))) {
          state.message.scheduleSetReactionAnimationFromBottomSheet(reaction, new Point(startX, startY));
        }
        hidePopupWindow(true);
      }
    }
  }


  /* * */

  @Override
  protected int getTopEdge () {
    return Math.max(0, (int) (getPickerTop() - HeaderView.getTopOffset()));
  }

  @Override
  public boolean shouldTouchOutside (float x, float y) {
    if (headerView == null) {
      return false;
    }
    float floating = getFloatingCardFactor();
    if (floating > 0f && wrapView != null && wrapView.getMeasuredWidth() > 0) {
      float side = Screen.dp(GlassStyle.SIDE_DP) * floating;
      int sysBottom = Settings.instance().useEdgeToEdge() ? context().getRootView().getSystemInsetsWithoutIme().bottom : 0;
      float bottom = wrapView.getMeasuredHeight() - sysBottom - getBottomCardMargin() * floating;
      if (x < side || x > wrapView.getMeasuredWidth() - side || y > bottom) {
        return true;
      }
    }
    return y < getPickerTop() - HeaderView.getSize(true);
  }

  @Override
  public boolean onBackgroundTouchDown (PopupLayout popupLayout, MotionEvent e) {
    if (reactionsPickerVisibility != null && reactionsPickerVisibility.getValue()) {
      hideReactionPicker();
      return true;
    }
    return false;
  }

  /* * */

  @Override
  public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
    if (id == REACTIONS_PICKER_VISIBILITY_ANIMATOR_ID) {
      float pickerOffset = Math.min(getOptionItemsHeight(), getTargetHeight());
      invalidatePickerWrapper();
      contentView.setTranslationY(pickerOffset * factor);
      if (headerView != null) {
        headerView.setAlpha(1f - factor);
      }
      float alpha = factor * (state.isPremium ? 1f: 0f);
      reactionsPickerBottomHeaderView.setAlpha(alpha);
      reactionsPickerBottomHeaderView.setVisibility(alpha > 0f ? View.VISIBLE: View.GONE);
      checkReactionPickerPosition();
      updateFloatingLayout();
    }

    if (reactionsPickerBottomHeaderView != null) {
      float pickerOffset = Math.min(getOptionItemsHeight(), getTargetHeight());
      reactionsPickerBottomHeaderView.setTranslationY(-pickerOffset * (1f - reactionsPickerVisibility.getFloatValue()) - keyboardHeight.getFactor());
    }
  }

  @Override
  public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
    if (id == REACTIONS_PICKER_VISIBILITY_ANIMATOR_ID) {
      if (finalFactor == 1f) {
        contentView.setVisibility(View.GONE);
        if (headerView != null) {
          headerView.setVisibility(View.GONE);
        }
      }
      reactionsPickerScrollListener.reset(false);
      doNotUpdateScrollReactionPicker = false;
      if (finalFactor == 0f) {
        setHeaderViewOverTranslation(0f);
      }
      checkReactionPickerHeaderTopVisibility();
      if (headerView != null) {
        headerView.setTranslationY(headerTranslationY);
      }
    }
  }



  /* Picker layout */

  private float getPickerTop () {
    if (reactionsPickerRecyclerView == null || reactionsPickerWrapper == null || reactionsPickerVisibility == null) {
      return headerTranslationY;
    }

    float open = reactionsPickerVisibility.getFloatValue();
    if (open <= 0f || currentMediaPosition > 0 || currentPositionOffset > 0f) {
      return headerTranslationY;
    }

    float rawTop;
    int itemTop = Views.getRecyclerViewElementTop(reactionsPickerRecyclerView, 1, Integer.MIN_VALUE);
    if (itemTop != Integer.MIN_VALUE) {
      rawTop = itemTop + reactionsPickerRecyclerView.getTranslationY() - getPickerTopPadding();
    } else {
      RecyclerView.LayoutManager lm = reactionsPickerRecyclerView.getLayoutManager();
      int firstVisible = lm instanceof LinearLayoutManager ? ((LinearLayoutManager) lm).findFirstVisibleItemPosition() : RecyclerView.NO_POSITION;
      rawTop = firstVisible > 1 ? 0f : headerTranslationY;
    }
    // Fill the space behind the glass as the first row reaches the header.
    // Keep this edge shared by drawing, hit testing and the popup dim layer.
    float height = HeaderView.getSize(true);
    float expandedTop = Math.max(0f, rawTop - MathUtils.clamp((2f * height - rawTop) / height) * height);
    return MathUtils.fromTo(headerTranslationY, expandedTop, open);
  }

  private float getPickerBottom () {
    if (reactionsPickerRecyclerView == null || reactionsPickerWrapper == null || reactionsPickerVisibility == null) {
      return headerTranslationY + getHeaderHeight();
    }

    return MathUtils.fromTo(headerTranslationY + getHeaderHeight(), reactionsPickerWrapper.getMeasuredHeight(), reactionsPickerVisibility.getFloatValue());
  }

  public static float getPickerTopPadding () {
    return Screen.dp(4.5f); // ((getHeaderHeight() - Screen.dp(45)) / 2f);
  }

  private int lastReactionPickerOffsetReal;

  private int getReactionPickerOffsetTopReal () {
    int offset = Math.max(0, getContentOffset() - HeaderView.getSize(false) + ((getHeaderHeight() - reactionsPickerController.getItemHeight()) / 2));
    if (offset != lastReactionPickerOffsetReal) {
      lastReactionPickerOffsetReal = offset;
      if (reactionsPickerRecyclerView != null) {
        if (!reactionsPickerRecyclerView.isComputingLayout()) {
          reactionsPickerRecyclerView.invalidateItemDecorations();
          checkReactionPickerPosition();
        } else {
          UI.post(() -> {
            reactionsPickerRecyclerView.invalidateItemDecorations();
            checkReactionPickerPosition();
          });
        }
      }
    }
    return offset;
  }

  private static int getReactionPickerOffsetTopDefault () {
    return (Screen.currentHeight() - Screen.dp(56) - HeaderView.getSize(true)) / 2;
  }

  private void checkReactionPickerHeaderTopVisibility () {
    if (reactionsPickerController != null) {
      float factor = MathUtils.clamp(1f - getPickerTop() / HeaderView.getSize(true));
      reactionsPickerController.setTopHeaderFactor(factor * reactionsPickerVisibility.getFloatValue());
    }
  }

  public static float getReactionsPickerRightHiddenWidth (State state) {
    return getReactionsPickerRightHiddenWidth(state, Screen.currentWidth());
  }

  public static float getReactionsPickerRightHiddenWidth (State state, int containerWidth) {
    int buttonsWidth = state.getRightViewsWidth();

    int gridWidth = Math.max(containerWidth, state.pickerGridWidth);
    float scale = (float) containerWidth / gridWidth;
    int padding = Screen.dp(ReactionsPickerController.RECYCLER_VIEW_LEFT_RIGHT_PADDING);
    int emojiPickerWidthWithoutPadding = gridWidth - 2 * padding;
    int emojiPickerSpanCount = EmojiLayoutRecyclerController.calculateSpanCount(emojiPickerWidthWithoutPadding, 9, Screen.dp(38));
    float emojiPickerItemSize = scale * emojiPickerWidthWithoutPadding / emojiPickerSpanCount;
    return (float) Math.ceil(((float) buttonsWidth - Screen.dp(12)) / emojiPickerItemSize)
      * emojiPickerItemSize + padding * scale + Screen.dp(1);
  }

  private class PickerOpenerScrollListener extends RecyclerView.OnScrollListener {
    private int totalDy;
    private boolean ignore;

    @Override
    public void onScrolled (@NonNull RecyclerView recyclerView, int dx, int dy) {
      if (ignore || reactionsPickerRecyclerView.isScrollDisabled() || reactionsPickerVisibility.getFloatValue() > 0f) {
        return;
      }

      totalDy += dy;
      if (Math.abs(totalDy) > Screen.dp(30)) {
        UI.post(() -> {
          doNotUpdateScrollReactionPicker = true;
          reset(true);
          recyclerView.stopScroll();
          showReactionPicker();
        });
      }
    }

    @Override
    public void onScrollStateChanged (@NonNull RecyclerView recyclerView, int newState) {
      if (newState != RecyclerView.SCROLL_STATE_IDLE || reactionsPickerVisibility.getFloatValue() > 0f) {
        return;
      }

      ignore = false;
      if (totalDy != 0) {
        reactionsPickerRecyclerView.smoothScrollBy(0, -totalDy);
        reset(true);
      }
    }

    public void reset (boolean ignoreNextScrolls) {
      ignore = ignoreNextScrolls;
      totalDy = 0;
    }
  }

  /*  */

  public static class State {
    private int pickerGridWidth;
    public final Tdlib tdlib;
    public final Options options;
    public final TGMessage message;
    public final TdApi.MessageReactions messageReactions;
    public final TdApi.AvailableReaction[] availableReactions;
    public final Set<String> chosenReactions;
    public final long[] emojiPackIds;
    public final boolean isPremium;

    public final boolean needShowMessageOptions;
    public final boolean needShowMessageViews;
    public final boolean needShowMessageReactionSenders;
    public final boolean needShowReactionsPopupPicker;
    public final boolean needShowCustomEmojiInsidePicker;
    public final boolean hasNonSelectedCustomReactions;

    public final OnReactionClickListener onReactionClickListener;
    public final int headerButtonsVisibleWidth;

    public int headerAlwaysVisibleCountersWidth;

    public interface OnReactionClickListener {
      void onReactionClick (View v, TGReaction reaction, boolean isLongClick);
    }

    public State (TGMessage message, Options options, OnReactionClickListener onReactionClickListener) {
      this.message = message;
      this.options = options;
      this.tdlib = message.tdlib();
      this.emojiPackIds = message.getUniqueEmojiPackIdList();
      this.onReactionClickListener = onReactionClickListener;
      this.isPremium = message.tdlib().hasPremium();

      this.messageReactions = message.getMessageReactions().getReactions();
      this.chosenReactions = message.getMessageReactions().getChosen();
      this.availableReactions = message.getMessageAvailableReactions();
      this.needShowMessageViews = !(!message.canGetViewers() || message.isUnread() || message.noUnread());
      this.needShowMessageOptions = options != null;

      this.needShowReactionsPopupPicker = needShowMessageOptions && message.needShowReactionPopupPicker();
      this.needShowMessageReactionSenders = !Td.isEmpty(messageReactions) && message.canGetAddedReactions() && message.getMessageReactions().getTotalCount() > 0;

      this.headerButtonsVisibleWidth = needShowReactionsPopupPicker ? Screen.dp(56): 0;
      this.needShowCustomEmojiInsidePicker = isPremium && message.isCustomEmojiReactionsAvailable();

      boolean hasNonSelectedCustomReactions = false;
      if (availableReactions != null) {
        for (TdApi.AvailableReaction reaction : availableReactions) {
          if (reaction.type.getConstructor() == TdApi.ReactionTypeCustomEmoji.CONSTRUCTOR && !chosenReactions.contains(TD.makeReactionKey(reaction.type))) {
            hasNonSelectedCustomReactions = true;
            break;
          }
        }
      }
      this.hasNonSelectedCustomReactions = hasNonSelectedCustomReactions;
    }

    public int getPagesCount () {
      return (needShowMessageOptions ? 1 : 0)
        + (needShowMessageViews ? 1 : 0)
        + (needShowMessageReactionSenders ? Td.reactionTypesCount(messageReactions) + 1 : 0);
    }

    public int getRightViewsWidth () {
      return headerAlwaysVisibleCountersWidth + headerButtonsVisibleWidth;
    }
  }
}
