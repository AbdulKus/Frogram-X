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

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.chat.CircleCounterBadgeView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.core.Media;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.loader.ImageFile;
import org.thunderdog.challegram.loader.ImageGalleryFile;
import org.thunderdog.challegram.mediaview.MediaSelectDelegate;
import org.thunderdog.challegram.mediaview.MediaSendDelegate;
import org.thunderdog.challegram.mediaview.MediaViewController;
import org.thunderdog.challegram.mediaview.MediaViewDelegate;
import org.thunderdog.challegram.mediaview.MediaViewThumbLocation;
import org.thunderdog.challegram.mediaview.data.MediaItem;
import org.thunderdog.challegram.mediaview.data.MediaStack;
import org.thunderdog.challegram.navigation.HeaderView;
import org.thunderdog.challegram.navigation.Menu;
import org.thunderdog.challegram.navigation.MenuMoreWrap;
import org.thunderdog.challegram.navigation.ToggleHeaderView;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.tool.Intents;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.ui.MessagesController;
import org.thunderdog.challegram.util.HapticMenuHelper;
import org.thunderdog.challegram.v.RtlGridLayoutManager;

import java.util.ArrayList;
import java.util.List;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.lambda.CancellableRunnable;
import tgx.td.ChatId;
import tgx.td.Td;

public class MediaBottomGalleryController extends MediaBottomBaseController<MediaBottomGalleryController.Arguments> implements Media.GalleryCallback, MediaGalleryAdapter.Callback, Menu, View.OnClickListener, MediaBottomGalleryBucketAdapter.Callback, MediaViewDelegate, MediaSelectDelegate, MediaSendDelegate {
  public static class Arguments {
    public boolean allowVideos;

    public Arguments (boolean allowVideos) {
      this.allowVideos = allowVideos;
    }
  }

  public MediaBottomGalleryController (MediaLayout context) {
    super(context, R.string.Gallery);
  }

  @Override
  public int getId () {
    return R.id.controller_media_gallery;
  }

  @Override
  protected int getMenuId () {
    if (mediaLayout.isDisallowGallerySystemPicker()) {
      return 0;
    }
    return R.id.menu_more;
  }

  private boolean defaultHdEnabled;
  private @Nullable HdHeaderButton hdHeaderButton;

  private static final class HdHeaderButton extends View implements me.vkryl.android.animator.FactorAnimator.Target {
    private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Paint textPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.RectF pillRect = new android.graphics.RectF();
    private final me.vkryl.android.animator.BoolAnimator activeAnimator = new me.vkryl.android.animator.BoolAnimator(0, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 160l);
    private int inactiveColor;
    private int activeColor;
    private int glassRippleColor;
    private float darkBackdropFactor;

    HdHeaderButton (Context context) {
      super(context);
      setId(R.id.menu_btn_hd);
      setContentDescription("HD");
      textPaint.setTypeface(org.thunderdog.challegram.tool.Fonts.getRobotoBold());
      textPaint.setTextSize(Screen.dp(10.5f));
      textPaint.setTextAlign(android.graphics.Paint.Align.CENTER);
      org.thunderdog.challegram.tool.Views.setClickable(this);
      inactiveColor = org.thunderdog.challegram.theme.Theme.getColor(ColorId.glassIcon);
      activeColor = resolveActiveColor();
      glassRippleColor = getGlassRippleColor();
      setBackground(new org.thunderdog.challegram.widget.GlassRippleDrawable(glassRippleColor, true));
    }

    private static int getGlassRippleColor () {
      return me.vkryl.core.ColorUtils.alphaColor(org.thunderdog.challegram.theme.Theme.isDark() ? .18f : .08f, org.thunderdog.challegram.theme.Theme.getColor(ColorId.glassActive));
    }

    private static int resolveActiveColor () {
      if (org.thunderdog.challegram.theme.Theme.isDark()) {
        int s = org.thunderdog.challegram.theme.Theme.getColor(ColorId.filling);
        if (((s >> 16) & 255) == ((s >> 8) & 255) && ((s >> 8) & 255) == (s & 255)) {
          return android.graphics.Color.WHITE;
        }
      }
      return org.thunderdog.challegram.theme.Theme.getColor(ColorId.glassActive);
    }

    void setActive (boolean active, boolean animated) {
      activeAnimator.setValue(active, animated);
    }

    void setAdaptiveColors (int baseIcon, int baseActive, float darkFactor) {
      this.inactiveColor = baseIcon;
      this.activeColor = baseActive;
      this.darkBackdropFactor = darkFactor;
      invalidate();
    }

    @Override
    public void onFactorChanged (int id, float factor, float fraction, me.vkryl.android.animator.FactorAnimator callee) {
      invalidate();
    }

    @Override
    public void onFactorChangeFinished (int id, float finalFactor, me.vkryl.android.animator.FactorAnimator callee) {
      invalidate();
    }

    @Override
    protected void onDraw (@NonNull android.graphics.Canvas c) {
      if (getBackground() instanceof org.thunderdog.challegram.widget.GlassRippleDrawable) {
        int rippleColor = getGlassRippleColor();
        if (glassRippleColor != rippleColor) {
          glassRippleColor = rippleColor;
          ((android.graphics.drawable.RippleDrawable) getBackground()).setColor(android.content.res.ColorStateList.valueOf(rippleColor));
        }
      }
      float f = activeAnimator.getFloatValue();
      int offColor = inactiveColor != 0 ? inactiveColor : org.thunderdog.challegram.theme.Theme.getColor(ColorId.glassIcon);
      int onColor = activeColor != 0 ? activeColor : resolveActiveColor();
      float cx = getWidth() * .5f;
      float cy = getHeight() * .5f;
      float pw = Screen.dp(27f);
      float ph = Screen.dp(19f);
      float r = Screen.dp(5.5f);
      pillRect.set(cx - pw * .5f, cy - ph * .5f, cx + pw * .5f, cy + ph * .5f);

      if (f > .005f) {
        paint.setStyle(android.graphics.Paint.Style.FILL);
        paint.setColor(me.vkryl.core.ColorUtils.alphaColor(f, onColor));
        c.drawRoundRect(pillRect, r, r, paint);
      }
      paint.setStyle(android.graphics.Paint.Style.STROKE);
      paint.setStrokeWidth(Screen.dp(1.5f));
      paint.setColor(me.vkryl.core.ColorUtils.fromToArgb(offColor, onColor, f));
      c.drawRoundRect(pillRect, r, r, paint);

      int activeText = org.thunderdog.challegram.util.GlassPalette.luminance(onColor) > .5 ? 0xff141414 : android.graphics.Color.WHITE;
      int textColor = me.vkryl.core.ColorUtils.fromToArgb(offColor, activeText, f);
      textPaint.setColor(textColor);
      android.graphics.Paint.FontMetrics fm = textPaint.getFontMetrics();
      float baseline = cy - (fm.ascent + fm.descent) * .5f;
      c.drawText("HD", cx, baseline, textPaint);
    }
  }

  void applyHdHeaderAdaptive (int baseIcon, int baseActive, float darkFactor) {
    if (hdHeaderButton != null) {
      hdHeaderButton.setAdaptiveColors(baseIcon, baseActive, darkFactor);
    }
  }

  @Override
  public boolean isDefaultHdEnabled () {
    return defaultHdEnabled;
  }

  private void toggleDefaultHd () {
    defaultHdEnabled = !defaultHdEnabled;
    if (hdHeaderButton != null) {
      hdHeaderButton.setActive(defaultHdEnabled, true);
    }
    if (adapter != null) {
      ArrayList<ImageFile> selected = adapter.getSelectedPhotosAndVideosAsList(false);
      if (selected != null) {
        for (ImageFile file : selected) {
          if (file instanceof ImageGalleryFile && !((ImageGalleryFile) file).isVideo()) {
            ((ImageGalleryFile) file).applyDefaultHighQuality(defaultHdEnabled);
          }
        }
      }
    }
    UI.showToast(defaultHdEnabled ? "HD enabled by default" : "HD default disabled", android.widget.Toast.LENGTH_SHORT);
  }

  @Override
  public void fillMenuItems (int id, HeaderView header, LinearLayout menu) {
    if (id == R.id.menu_more) {
      if (hdHeaderButton == null && !inSingleMediaMode()) {
        hdHeaderButton = new HdHeaderButton(context());
        hdHeaderButton.setOnClickListener(v -> toggleDefaultHd());
        hdHeaderButton.setActive(defaultHdEnabled, false);
      }
      if (hdHeaderButton != null && !inSingleMediaMode()) {
        if (hdHeaderButton.getParent() instanceof ViewGroup) {
          ((ViewGroup) hdHeaderButton.getParent()).removeView(hdHeaderButton);
        }
        hdHeaderButton.setActive(defaultHdEnabled, false);
        hdHeaderButton.setLayoutParams(new LinearLayout.LayoutParams(Screen.dp(44f), ViewGroup.LayoutParams.MATCH_PARENT));
        menu.addView(hdHeaderButton, Lang.rtl() ? 0 : -1);
      }
      header.addMoreButton(menu, this);
    } else if (id == R.id.menu_clear) {
      header.addClearButton(menu, this);
    }
  }

  @Override
  protected int getRecyclerBackgroundColorId () {
    return useFloatingCardChrome() ? ColorId.filling : ColorId.chatBackground;
  }

  @Override
  protected int getFloatingCardBaseTopPadding () {
    return Screen.dp(6f);
  }

  @Override
  protected int getFloatingCardBaseBottomPadding () {
    return Screen.dp(6f);
  }

  @Override
  protected int getFloatingCardSidePadding () {
    return 0;
  }

  @Override
  protected int getFloatingCardSideMargin () {
    return 0;
  }

  @Override
  protected float getFloatingCardContentClipInset (float expand) {
    return useFloatingCardChrome() ? Screen.dp(6f) * (1f - Math.max(0f, Math.min(1f, expand))) : 0f;
  }

  @Override
  protected void onExpandFactorChanged (float expand) {
    if (recyclerView == null) return;
    int width = recyclerView.getWidth();
    if (width <= 0) width = Screen.currentWidth();
    if (width <= Screen.dp(48f)) return;
    float fullGridWidth = width - Screen.dp(16f);
    float cardGridWidth = width - Screen.dp(28f);
    float minScale = Math.max(.85f, Math.min(1f, cardGridWidth / fullGridWidth));
    float scale = minScale + (1f - minScale) * Math.max(0f, Math.min(1f, expand));
    recyclerView.setPivotX(width * .5f);
    recyclerView.setPivotY(recyclerView.getPaddingTop());
    recyclerView.setScaleX(scale);
    recyclerView.setScaleY(scale);
  }

  @Override
  public void onMenuItemPressed (int id, View view) {
    if (id == R.id.menu_btn_clear) {
      clearSearchInput();
    } else if (id == R.id.menu_btn_search) {
      if (true) {
        mediaLayout.chooseInlineBot(tdlib.getPhotoSearchBotUsername());
      } else {
        if (galleryShown || !hasGalleryAccess) {
          mediaLayout.getHeaderView().openSearchMode();
          headerView = mediaLayout.getHeaderView();
        }
      }
    } else if (id == R.id.menu_btn_more) {
      mediaLayout.openGallery(false);
    }
  }

  @Override
  public View getCustomHeaderCell () {
    if (headerCell == null && gallery != null) {
      headerCell = mediaLayout.getHeaderView().genToggleTitle(context(), this, this);
      FrameLayout.LayoutParams params = ((FrameLayout.LayoutParams) headerCell.getLayoutParams());
      params.width = ViewGroup.LayoutParams.MATCH_PARENT;
      int endMargin = Screen.dp(inSingleMediaMode() ? 49f : 93f);
      if (Lang.rtl()) {
        params.leftMargin = endMargin;
      } else {
        params.rightMargin = endMargin;
      }
      updateHeaderText();
    }
    return headerCell;
  }

  @Override
  protected void handleLanguageDirectionChange () {
    super.handleLanguageDirectionChange();
    if (Views.setGravity(headerCell, Gravity.TOP | (Lang.rtl() ? Gravity.RIGHT : Gravity.LEFT))) {
      FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) headerCell.getLayoutParams();
      int endMargin = Screen.dp(inSingleMediaMode() ? 49f : 93f);
      if (Lang.rtl()) {
        params.leftMargin = endMargin;
        params.rightMargin = Screen.dp(68f);
      } else {
        params.rightMargin = endMargin;
        params.leftMargin = Screen.dp(68f);
      }
      Views.updateLayoutParams(headerCell);
    }
  }

  @Override
  public void onClick (View v) {
    openSections();
  }

  @Override
  protected int getSearchHint () {
    return R.string.SearchForImages;
  }

  @Override
  protected int getSearchMenuId () {
    return R.id.menu_clear;
  }

  private boolean galleryLoaded;
  private boolean hasGalleryAccess;
  private Media.Gallery gallery;
  private GridSpacingItemDecoration decoration;
  private @Nullable CircleCounterBadgeView cameraBadgeView;
  private int spanCount;

  private @Nullable ToggleHeaderView headerCell;

  private void updateHeaderText () {
    if (headerCell != null) {
      headerCell.setText(getCurrentBucketName());
    }
  }

  private String getCurrentBucketName () {
    return currentBucket != null ? currentBucket.getName() : Lang.getString(R.string.AllMedia);
  }

  @Override
  protected View onCreateView (Context context) {
    buildContentView(false);
    recyclerView.setItemAnimator(null);

    int spanCount = calculateSpanCount(Screen.currentWidth(), Screen.currentHeight());
    boolean floating = useFloatingCardChrome();
    int gridSpacing = Screen.dp(floating ? 2f : 4f);
    float tileRadius = 0f;
    if (floating) {
      int sidePad = Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP);
      recyclerView.setPadding(sidePad, getFloatingCardBaseTopPadding(), sidePad, recyclerView.getPaddingBottom());
      onExpandFactorChanged(getExpandFactor());
    }

    decoration = new GridSpacingItemDecoration(spanCount, gridSpacing, !floating, true, true);
    GridLayoutManager manager = new RtlGridLayoutManager(context(), spanCount);

    int options = inSingleMediaMode() ? MediaGalleryAdapter.OPTION_NEVER_SELECTABLE :
      MediaGalleryAdapter.OPTION_SELECTABLE | MediaGalleryAdapter.OPTION_ALWAYS_SELECTABLE;
    /*if (U.deviceHasAnyCamera(context)) {
      options |= MediaGalleryAdapter.OPTION_CAMERA_AVAILABLE;
    }*/
    adapter = new MediaGalleryAdapter(context(), recyclerView, manager, this, options);
    adapter.setGridStyle(gridSpacing, tileRadius, !floating);
    setLayoutManager(manager);
    setAdapter(adapter);
    addItemDecoration(decoration);

    if (galleryLoaded) {
      if (gallery == null/* && !U.deviceHasAnyCamera(context)*/) {
        showError(getErrorString(hasGalleryAccess), getResolveErrorString(hasGalleryAccess), getResolveClickListener(hasGalleryAccess), false);
      } else {
        showGallery(false);
      }
    } else {
      loadGalleryPhotos(null);
    }

    if (mediaLayout.needCameraButton()) {
      cameraBadgeView = new CircleCounterBadgeView(this, R.id.btn_camera, this::onCameraButtonClick, null);
      cameraBadgeView.init(R.drawable.deproko_baseline_camera_26, 48f, 4f, ColorId.circleButtonChat, ColorId.circleButtonChatIcon);
      cameraBadgeView.setLayoutParams(FrameLayoutFix.newParams(Screen.dp(CircleCounterBadgeView.BUTTON_WRAPPER_WIDTH), Screen.dp(74f), Gravity.BOTTOM | Gravity.RIGHT, 0, 0, Screen.dp(12), Screen.dp(12) + mediaLayout.getCameraButtonOffset()));
      contentView.addView(cameraBadgeView);
    }

    return contentView;
  }

  @Override
  public boolean allowSpoiler () {
    return !ChatId.isSecret(getOutputChatId());
  }

  @Override
  public boolean allowShowCaptionAboveMedia () {
    return !ChatId.isSecret(getOutputChatId());
  }

  @Override
  protected void onUpdateBottomBarFactor (float bottomBarFactor, float counterFactor, float y) {
    float factor = Math.min(bottomBarFactor, 1f - counterFactor);
    if (cameraBadgeView != null) {
      cameraBadgeView.setAlpha(factor);
      cameraBadgeView.setTranslationY(y);
    }
  }

  private void onCameraButtonClick (View v) {
    if (mediaLayout.getMode() == MediaLayout.MODE_AVATAR_PICKER) {
      mediaLayout.hidePopupAndOpenCamera(new ViewController.CameraOpenOptions().anchor(v)
        .setAvatarPickerMode(mediaLayout.getAvatarPickerMode()).setMediaEditorDelegates(this, this, this));
      return;
    }

    MessagesController c = mediaLayout.parentMessageController();
    if (c == null) return;

    if (!c.showPhotoVideoRestriction(v)) {
      mediaLayout.hidePopupAndOpenCamera(new CameraOpenOptions().anchor(v).noTrace(c.isSecretChat()));
    }
  }

  @Override
  public boolean supportsMediaGrouping () {
    return true;
  }

  private static int calculateSpanCount (int width, int height) {
    int minSide = Math.min(width, height);
    int minWidth = minSide / 3;

    if (width > height) {
      return Math.max(5, width / minWidth);
    } else {
      return minWidth == 0 ? 3 : width / minWidth;
    }
  }

  @Override
  public void onViewportChanged (int width, int height) {
    super.onViewportChanged(width, height);
    int spanCount = calculateSpanCount(width, height);
    if (this.spanCount != spanCount) {
      this.spanCount = spanCount;
      decoration.setSpanCount(spanCount);
      recyclerView.invalidateItemDecorations();
      ((GridLayoutManager) getLayoutManager()).setSpanCount(spanCount);
    }
  }

  /*@Override
  protected int getInitialContentHeight () {
    return getMaxStartHeight();
    // Screen.dp(48f) * 3;
  }*/

  // Gallery

  private boolean galleryLoading;
  private Runnable onGalleryComplete;

  public void loadGalleryPhotos (Runnable onComplete) {
    if (galleryLoaded) {
      if (onComplete != null) {
        onComplete.run();
      }
      return;
    }
    if (galleryLoading) {
      onGalleryComplete = onComplete;
      return;
    }
    galleryLoading = true;
    onGalleryComplete = onComplete;
    Media.instance().getGalleryPhotos(0L, this, getArguments() == null || getArguments().allowVideos);
  }

  private long requestTime;

  @Override
  protected void preload (final Runnable after, long timeout) {
    requestTime = SystemClock.uptimeMillis();
    final CancellableRunnable cancellable = new CancellableRunnable() {
      @Override
      public void act () {
        after.run();
      }
    };
    loadGalleryPhotos(() -> {
      if (cancellable.isPending()) {
        cancellable.cancel();
        after.run();
      }
    });
    // UI.postDelayed(cancellable, timeout);
  }

  @Override
  public void displayPhotosAndVideos (Cursor cursor, final boolean hasAccess) {
    Log.i("Received gallery in %dms", SystemClock.uptimeMillis() - requestTime);
    requestTime = SystemClock.uptimeMillis();
    final Media.Gallery gallery = hasAccess && cursor != null && cursor.getCount() > 0 ? Media.instance().parseGallery(cursor, true, ImageFile.CENTER_CROP) : null;
    Log.i("Parsed gallery in %dms", SystemClock.uptimeMillis() - requestTime);
    UI.post(() -> {
      if ((gallery == null || gallery.isEmpty()) /*&& !U.deviceHasAnyCamera(context())*/) {
        setError(hasAccess);
      } else {
        setGallery(gallery);
      }
      if (onGalleryComplete != null) {
        onGalleryComplete.run();
        onGalleryComplete = null;
      }
      galleryLoaded = true;
    });
  }

  private void setGallery (Media.Gallery gallery) {
    this.gallery = gallery;
    this.currentBucket = gallery != null ? gallery.getDefaultBucket() : null;
    showGallery(true);
  }

  private static String getErrorString (boolean hasAccess) {
    return hasAccess ? Lang.getString(R.string.NoMediaYet) : Lang.getString(R.string.NoGalleryAccess);
  }

  private static String getResolveErrorString (boolean hasAccess) {
    return hasAccess ? null : Lang.getString(R.string.ResolveNoGalleryAccess);
  }

  private View.OnClickListener getResolveClickListener (boolean hasAccess) {
    if (hasAccess) {
      return null;
    }
    return (view) -> {
      Intents.openPermissionSettings();
    };
  }

  private void setError (boolean hasAccess) {
    hasGalleryAccess = hasAccess;
    showError(getErrorString(hasAccess), getResolveErrorString(hasAccess), getResolveClickListener(hasAccess), true);
  }

  private boolean galleryShown;
  private MediaGalleryAdapter adapter;

  private void showGallery (boolean animated) {
    if (gallery == null || galleryShown) {
      return;
    }
    galleryShown = true;
    currentBucket = gallery.getDefaultBucket();
    showCurrentBucketImages();

    if (animated) {
      // expandStartHeight(adapter);
    }
  }

  @Override
  protected boolean canMinimizeHeight () {
    List<ImageFile> selectedImages = adapter.getSelectedPhotosAndVideosAsList(false);
    if (selectedImages != null && !selectedImages.isEmpty()) {
      for (ImageFile file : selectedImages) {
        if (file.hasAnyChanges())
          return false;
        if (file instanceof ImageGalleryFile && !Td.isEmpty(((ImageGalleryFile) file).getCaption(false, false)))
          return false;
      }
    }
    return true;
  }

  @Override
  public boolean showExitWarning (boolean isExitingSelection, boolean commit) {
    List<ImageFile> selectedImages = adapter.getSelectedPhotosAndVideosAsList(false);
    if (selectedImages != null && !selectedImages.isEmpty()) {
      boolean hasChanges = false, hasCaptions = false;
      for (ImageFile file : selectedImages) {
        if (file.hasAnyChanges())
          hasChanges = true;
        if (file instanceof ImageGalleryFile && !Td.isEmpty(((ImageGalleryFile) file).getCaption(false, false)))
          hasCaptions = true;
      }
      if (hasChanges || hasCaptions) {
        if (commit) {
          int res = hasChanges && hasCaptions ? R.string.DiscardMediaHint3 : hasCaptions ? R.string.DiscardMediaHint2 : R.string.DiscardMediaHint;
          int res2 = hasChanges && hasCaptions ? R.string.DiscardMediaMsg3 : hasCaptions ? R.string.DiscardMediaMsg2 : R.string.DiscardMediaMsg;
          showUnsavedChangesPromptBeforeLeaving(Lang.getMarkdownString(this, res), Lang.getString(res2), () -> {
            mediaLayout.onConfirmExit(isExitingSelection);
          });
        }
        return true;
      }
    }
    return false;
  }

  @Override
  protected void onCompleteShow (boolean isPopup) {
    if (isPopup) {
      adapter.setAnimationsEnabled(true, (LinearLayoutManager) getLayoutManager());
    }
  }

  // Callbacks

  @Override
  public void onCameraRequested () {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      if (context().checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
        context().requestCameraPermission();
        return;
      }
    }
    mediaLayout.openCamera();
  }

  private void applyDefaultHd (ImageFile image) {
    if (image instanceof ImageGalleryFile && !((ImageGalleryFile) image).isVideo()) {
      ((ImageGalleryFile) image).applyDefaultHighQuality(defaultHdEnabled);
    }
  }

  private void applyDefaultHd (ArrayList<ImageFile> images) {
    if (images == null) return;
    for (ImageFile image : images) {
      applyDefaultHd(image);
    }
  }

  @Override
  public void onPhotoOrVideoPicked (ImageFile image) {
    applyDefaultHd(image);
    mediaLayout.sendImage(image, showingFoundImages);
  }

  @Override
  public void onPhotoOrVideoSelected (int selectedCount, ImageFile image, int selectionIndex) {
    applyDefaultHd(image);
    hideSoftwareKeyboard();
    mediaLayout.setCounter(selectedCount);
  }

  @Override
  protected void onMultiSendPress (View view, @NonNull TdApi.MessageSendOptions options, boolean disableMarkdown) {
    ArrayList<ImageFile> selected = adapter.getSelectedPhotosAndVideosAsList(true);
    applyDefaultHd(selected);
    mediaLayout.sendPhotosOrVideos(view, selected, showingFoundImages, options, disableMarkdown, false, false);
  }

  @Override
  protected void addCustomItems (View view, @NonNull List<HapticMenuHelper.MenuItem> hapticItems) {
    if (canSendAsFile()) {
      List<ImageFile> files = adapter.getSelectedPhotosAndVideosAsList(false);
      boolean allVideo = files != null;
      if (allVideo) {
        for (ImageFile file : files) {
          if (!(file instanceof ImageGalleryFile) || !((ImageGalleryFile) file).isVideo()) {
            allVideo = false;
            break;
          }
        }
      }
      int count = files != null ? files.size() : 0;
      hapticItems.add(new HapticMenuHelper.MenuItem(R.id.btn_sendAsFile, count <= 1 ? Lang.getString(allVideo ? R.string.SendOriginal : R.string.SendAsFile) : Lang.plural(allVideo ? R.string.SendXOriginals : R.string.SendAsXFiles, count), R.drawable.baseline_insert_drive_file_24).setOnClickListener((view1, parentView, item) -> {
        if (view1.getId() == R.id.btn_sendAsFile) {
          mediaLayout.pickDateOrProceed((sendOptions, disableMarkdown) ->
            mediaLayout.sendPhotosOrVideos(view1, adapter.getSelectedPhotosAndVideosAsList(true), showingFoundImages, sendOptions, disableMarkdown, true, false)
          );
        }
        return true;
      }));
    }
  }

  @Override
  public long getOutputChatId () {
    return mediaLayout.getTargetChatId();
  }

  @Override
  public boolean canDisableMarkdown () {
    List<ImageFile> imageFiles = adapter.getSelectedPhotosAndVideosAsList(false);
    if (imageFiles != null) {
      for (ImageFile imageFile : imageFiles) {
        if (imageFile instanceof ImageGalleryFile && ((ImageGalleryFile) imageFile).canDisableMarkdown()) {
          return true;
        }
      }
    }
    return false;
  }

  public boolean canSendAsFile () {
    List<ImageFile> imageFiles = adapter.getSelectedPhotosAndVideosAsList(false);
    if (imageFiles == null || imageFiles.isEmpty())
      return false;
    for (ImageFile imageFile : imageFiles) {
      if (!(imageFile instanceof ImageGalleryFile) || !((ImageGalleryFile) imageFile).canSendAsFile()) {
        return false;
      }
    }
    return true;
  }

  @Override
  public boolean sendSelectedItems (View view, ArrayList<ImageFile> images, TdApi.MessageSendOptions options, boolean disableMarkdown, boolean asFiles, boolean showCaptionAboveMedia, boolean hasSpoiler) {
    applyDefaultHd(images);
    return mediaLayout.sendPhotosOrVideos(view, images, false, options, disableMarkdown, asFiles, true);
  }

  @Override
  public boolean allowHideMedia () {
    return mediaLayout.allowSpoiler();
  }

  @Override
  public boolean isHideMediaEnabled () {
    return mediaLayout.needSpoiler();
  }

  @Override
  public void onHideMediaStateChanged (boolean hideMedia) {
    mediaLayout.setNeedSpoiler(hideMedia);
  }

  @Override
  public boolean showCaptionAboveMedia () {
    return mediaLayout.showCaptionAboveMedia();
  }

  @Override
  public void onShowCaptionAboveMediaStateChanged (boolean showCaptionAboveMedia) {
    mediaLayout.setShowCaptionAboveMedia(showCaptionAboveMedia);
  }

  @Override
  protected void onCancelMultiSelection () {
    adapter.clearSelectedImages((GridLayoutManager) getLayoutManager());
  }

  @Override
  public boolean onPhotoOrVideoOpenRequested (ImageFile fromFile) {
    if (fromFile instanceof ImageGalleryFile && currentBucket != null) {
      applyDefaultHd(fromFile);
      MediaStack stack = new MediaStack(context, tdlib);
      final List<ImageFile> files = currentBucket.getMedia();
      final long time = SystemClock.elapsedRealtime();
      stack.set(fromFile, files);
      Log.i("stack.set complete for %d files in %dms", stack.getCurrentSize(), SystemClock.elapsedRealtime() - time);

      MediaViewController controller = new MediaViewController(context, tdlib);
      controller.setArguments(mediaLayout.prepareMediaViewArguments(
        MediaViewController.Args.fromGallery(this, this, this, this, stack, mediaLayout.areScheduledOnly())
          .setReceiverChatId(mediaLayout.getTargetChatId()).setAvatarPickerMode(mediaLayout.getAvatarPickerMode())
          .setFlag(MediaViewController.Args.FLAG_DISALLOW_MULTI_SELECTION_MEDIA, mediaLayout.inSingleMediaMode())
      ));
      controller.open();

      return true;
    }

    return false;
  }

  private boolean inSingleMediaMode () {
    return mediaLayout.inSingleMediaMode();
  }

  @Override
  public boolean isMediaItemSelected (int index, MediaItem item) {
    return adapter.getSelectionIndex(item.getSourceGalleryFile()) >= 0;
  }

  @Override
  public void setMediaItemSelected (int index, MediaItem item, boolean isSelected) {
    if (mediaLayout.getMode() == MediaLayout.MODE_AVATAR_PICKER) {
      return;
    }
    adapter.setSelected(item.getSourceGalleryFile(), isSelected);
  }

  @Override
  public int getSelectedMediaCount () {
    return adapter.getSelectedCount();
  }

  // Media view stuff

  private final MediaViewThumbLocation location = new MediaViewThumbLocation();

  @Override
  public MediaViewThumbLocation getTargetLocation (int indexInStack, MediaItem item) {
    if (MediaItem.isGalleryType(item.getType()) && !mediaLayout.isHidden()) {
      View view = adapter.findViewForImage(item.getSourceGalleryFile(), (LinearLayoutManager) getLayoutManager());
      if (view != null) {
        int viewTop = view.getTop();
        int viewBottom = view.getBottom();
        int top = viewTop + Math.round(recyclerView.getTranslationY()) + recyclerView.getTop();
        int bottom = top + view.getMeasuredHeight();
        int left = view.getLeft();
        int right = view.getRight();

        int receiverOffset = ((MediaGalleryImageView) view).getReceiverOffset();

        top += receiverOffset;
        bottom -= receiverOffset;
        left += receiverOffset;
        right -= receiverOffset;

        int clipTop = viewTop < 0 ? -viewTop : 0;
        int clipBottom = viewBottom < 0 ? -viewBottom : 0;

        int bottomBarHeight = mediaLayout.getCurrentBottomBarHeight();
        int bottomBarBottom = mediaLayout.getMeasuredHeight();

        if (bottomBarHeight > 0 && bottom > bottomBarBottom - bottomBarHeight) {
          clipBottom += bottom - (bottomBarBottom - bottomBarHeight);
        }

        location.set(left, top, right, bottom);
        location.setClip(0, clipTop, 0, clipBottom);

        return location;
      }
    }
    return null;
  }

  @Override
  public void setMediaItemVisible (int index, MediaItem item, boolean isVisible) {
    if (MediaItem.isGalleryType(item.getType())) {
      adapter.setImageVisible(item.getSourceGalleryFile(), isVisible, getLayoutManager());
    }
  }

  @Override
  public ArrayList<ImageFile> getSelectedMediaItems (boolean copy) {
    return adapter.getSelectedPhotosAndVideosAsList(copy);
  }

  // sections

  private View sectionHelperView;
  private RecyclerView sectionsView;
  private @Nullable org.thunderdog.challegram.widget.ChatGlassDrawable sectionsGlass;
  private final android.graphics.Path sectionsClip = new android.graphics.Path();

  private void openSections () {
    if (gallery == null || gallery.isEmpty()) {
      return;
    }
    MediaBottomGalleryBucketAdapter sectionsAdapter = sectionsView != null ?
      (MediaBottomGalleryBucketAdapter) sectionsView.getAdapter() :
      new MediaBottomGalleryBucketAdapter(context(), this, gallery);
    boolean floating = useFloatingCardChrome();
    sectionsAdapter.setFloatingStyle(floating);
    sectionsAdapter.setSelectedBucketId(currentBucket != null ? currentBucket.getId() : Long.MIN_VALUE);

    int pad = Screen.dp(floating ? org.thunderdog.challegram.widget.GlassMenuStyle.PADDING_DP : 8f);
    int rootH = mediaLayout.getMeasuredHeight() > 0 ? mediaLayout.getMeasuredHeight() : Screen.currentHeight();
    int bottomInset = context.getRootView().getSystemInsetsWithoutIme().bottom;
    int topMargin = floating ?
      HeaderView.getSize(false) + HeaderView.getTopOffset() + Screen.dp(org.thunderdog.challegram.widget.GlassStyle.HEADER_OVERFLOW_DP + org.thunderdog.challegram.widget.GlassMenuStyle.GAP_DP) :
      HeaderView.getTopOffset();
    int availableH = Math.max(Screen.dp(180f), rootH - topMargin - bottomInset - Screen.dp(floating ? org.thunderdog.challegram.widget.GlassMenuStyle.GAP_DP : 16f));
    int maxListH = Math.max(Screen.dp(120f), availableH - pad * 2);
    int sectionsHeight = sectionsAdapter.measureHeight(maxListH) + pad * 2;
    int menuWidth = floating ? Math.min(Screen.dp(264f), Screen.currentWidth() - Screen.dp(16f)) : Screen.dp(218f);
    FrameLayoutFix.LayoutParams params = FrameLayoutFix.newParams(menuWidth, sectionsHeight, Gravity.TOP | (Lang.rtl() ? Gravity.RIGHT : Gravity.LEFT));
    if (floating) {
      int side = Screen.dp(org.thunderdog.challegram.widget.GlassStyle.SIDE_DP);
      if (Lang.rtl()) params.rightMargin = side; else params.leftMargin = side;
    } else {
      params.leftMargin = Screen.dp(50f);
    }
    params.topMargin = topMargin;

    if (sectionsView == null) {
      sectionHelperView = new View(context()) {
        @Override
        public boolean onTouchEvent (MotionEvent event) {
          if (event.getAction() == MotionEvent.ACTION_DOWN && sectionsFactor != 0f) {
            closeSections();
            return true;
          }
          return super.onTouchEvent(event);
        }
      };
      sectionHelperView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

      sectionsView = new RecyclerView(context()) {
        @Override
        protected void dispatchDraw (@NonNull android.graphics.Canvas canvas) {
          if (floating) {
            int save = canvas.save();
            float r = Screen.dp(org.thunderdog.challegram.widget.GlassMenuStyle.RADIUS_DP);
            sectionsClip.reset();
            sectionsClip.addRoundRect(0f, 0f, getWidth(), getHeight(), r, r, android.graphics.Path.Direction.CW);
            canvas.clipPath(sectionsClip);
            super.dispatchDraw(canvas);
            canvas.restoreToCount(save);
          } else {
            super.dispatchDraw(canvas);
          }
        }
      };
      sectionsView.setLayoutParams(params);
      sectionsView.setPadding(pad, pad, pad, pad);
      sectionsView.setClipToPadding(false);
      if (floating) {
        sectionsGlass = new org.thunderdog.challegram.widget.ChatGlassDrawable(contentView, sectionsView, ColorId.filling, null);
        sectionsGlass.setRadius(Screen.dp(org.thunderdog.challegram.widget.GlassMenuStyle.RADIUS_DP));
        sectionsView.setBackground(sectionsGlass);
      } else {
        sectionsView.setBackgroundResource(R.drawable.bg_popup_fixed);
      }
      sectionsView.setLayoutManager(new LinearLayoutManager(context(), RecyclerView.VERTICAL, false));
      sectionsView.setAdapter(sectionsAdapter);
      sectionsView.setOverScrollMode(View.OVER_SCROLL_NEVER);
      sectionsView.setAlpha(0f);
      float startScale = floating ? .92f : MenuMoreWrap.START_SCALE;
      sectionsView.setScaleX(startScale);
      sectionsView.setScaleY(startScale);
    } else {
      sectionsView.setLayoutParams(params);
      sectionsAdapter.notifyDataSetChanged();
      if (sectionsView.getLayoutManager() instanceof LinearLayoutManager) {
        ((LinearLayoutManager) sectionsView.getLayoutManager()).scrollToPositionWithOffset(0, 0);
      }
      if (sectionsGlass != null) {
        sectionsGlass.invalidateBackdrop();
      }
    }

    if (sectionsView.getParent() == null) {
      mediaLayout.addView(sectionHelperView);
      mediaLayout.addView(sectionsView);
    }

    animateSectionFactor(1f);
  }

  private void closeSections () {
    if (sectionsView != null) {
      animateSectionFactor(0f);
    }
  }

  private boolean animatingSections;
  private ValueAnimator sectionsAnimator;

  private void animateSectionFactor (float toFactor) {
    if (animatingSections) {
      animatingSections = false;
      if (sectionsAnimator != null) {
        sectionsAnimator.cancel();
        sectionsAnimator = null;
      }
    }
    if (sectionsFactor == toFactor) {
      return;
    }
    animatingSections = true;
    sectionsAnimator = AnimatorUtils.simpleValueAnimator();
    sectionsAnimator.setInterpolator(useFloatingCardChrome() ? new androidx.interpolator.view.animation.FastOutSlowInInterpolator() : AnimatorUtils.DECELERATE_INTERPOLATOR);
    sectionsAnimator.setDuration(useFloatingCardChrome() ? 185L : 135L);

    final float fromFactor = this.sectionsFactor;
    final float factorDiff = toFactor - fromFactor;
    sectionsAnimator.addUpdateListener(animation -> setSectionsFactor(fromFactor + factorDiff * AnimatorUtils.getFraction(animation)));
    sectionsAnimator.addListener(new AnimatorListenerAdapter() {
      @Override
      public void onAnimationEnd (Animator animation) {
        if (animatingSections) {
          if (sectionsFactor == 0f) {
            mediaLayout.removeView(sectionsView);
            mediaLayout.removeView(sectionHelperView);
          }
          animatingSections = false;
        }
      }
    });
    sectionsAnimator.start();
  }

  private float sectionsFactor;

  private void setSectionsFactor (float factor) {
    if (this.sectionsFactor != factor && animatingSections) {
      this.sectionsFactor = factor;
      sectionsView.setAlpha(factor);
      boolean floating = useFloatingCardChrome();
      float startScale = floating ? .92f : MenuMoreWrap.START_SCALE;
      float scale = startScale + (1f - startScale) * factor;
      sectionsView.setScaleX(scale);
      sectionsView.setScaleY(scale);
      if (floating) {
        sectionsView.setTranslationY(-Screen.dp(6f) * (1f - factor));
        sectionsView.setPivotX(Lang.rtl() ? sectionsView.getWidth() - Screen.dp(32f) : Screen.dp(32f));
        sectionsView.setPivotY(0f);
      } else {
        sectionsView.setPivotX(Screen.dp(17f));
        sectionsView.setPivotY(Screen.dp(8f));
      }
    }
  }

  @Override
  public boolean performOnBackPressed (boolean fromTop, boolean commit) {
    if (sectionsFactor != 0f) {
      if (commit) {
        closeSections();
      }
      return true;
    }
    return super.performOnBackPressed(fromTop, commit);
  }

  @Override
  protected void onBottomInsetChanged (int extraBottomInset, int extraBottomInsetWithoutIme, boolean isImeInset) {
    super.onBottomInsetChanged(extraBottomInset, extraBottomInsetWithoutIme, isImeInset);
    if (cameraBadgeView != null) {
      Views.setBottomMargin(cameraBadgeView, Screen.dp(12) + mediaLayout.getCameraButtonOffset() + extraBottomInsetWithoutIme);
    }
  }

  private @Nullable Media.GalleryBucket currentBucket;

  @Override
  public void onBucketSelected (Media.GalleryBucket bucket) {
    if (!animatingSections) {
      closeSections();

      if (currentBucket != bucket && (currentBucket == null || currentBucket.getId() != bucket.getId())) {
        currentBucket = bucket;
        showCurrentBucketImages();
        updateHeaderText();
      }
    }
  }

  @Override
  public void destroy () {
    super.destroy();
    if (sectionsGlass != null) {
      sectionsGlass.release();
      sectionsGlass = null;
    }
    if (sectionsView != null) {
      Views.destroyRecyclerView(sectionsView);
    }
  }

  private boolean showingFoundImages;

  private void showCurrentBucketImages () {
    if (showingFoundImages) {
      mediaLayout.clearCounter();
      showingFoundImages = false;
    }
    if (currentBucket != null) {
      // recyclerView.setItemAnimator(null);
      adapter.setImages(currentBucket.getMedia(), currentBucket.isCameraBucket() || currentBucket.isAllPhotosBucket());
    } else {
      adapter.setImages(null, true);
    }
    ((LinearLayoutManager) recyclerView.getLayoutManager()).scrollToPositionWithOffset(0, 0);
  }

  private void showFoundImages (ArrayList<ImageFile> images) {
    showingFoundImages = true;
    mediaLayout.clearCounter();
    // recyclerView.setItemAnimator(new CustomItemAnimator(Anim.DECELERATE_INTERPOLATOR, 180l));
    adapter.setImages(images, false);
  }

  @Override
  protected void onLeaveSearchMode () {
    searchImages("");
  }

  @Override
  protected void onSearchInputChanged (String query) {
    searchImages(query.trim().toLowerCase());
  }

  private String lastQuery = "";
  private CancellableRunnable searchTask;

  private void searchImages (final String q) {
    if (lastQuery.equals(q)) {
      return;
    }

    setClearButtonSearchInProgress(false);

    if (searchTask != null) {
      searchTask.cancel();
      searchTask = null;
    }

    lastQuery = q;
    if (q.isEmpty()) {
      if (showingFoundImages) {
        showCurrentBucketImages();
      }
      return;
    }

    searchTask = new CancellableRunnable() {
      @Override
      public void act () {
        if (lastQuery.equals(q)) {
          searchInternal(q);
        }
      }
    };
    UI.post(searchTask, 500);
  }

  private String awaitingQuery;
  private long bingUserId;
  private boolean bingUserLoading;

  private void searchInternal (final String q) {
    setClearButtonSearchInProgress(true);
    if (bingUserId == 0) {
      awaitingQuery = q;
      if (!bingUserLoading) {
        bingUserLoading = true;
        tdlib.send(new TdApi.SearchPublicChat(tdlib.getPhotoSearchBotUsername()), (publicChat, error) -> {
          if (error != null) {
            UI.showError(error);
          } else {
            TdApi.User user = tdlib.chatUser(publicChat);
            if (user != null) {
              bingUserId = user.id;
              UI.post(() -> {
                if (lastQuery.equals(awaitingQuery)) {
                  searchInternal(awaitingQuery);
                }
              });
            }
          }
        });
      }
      return;
    }
    tdlib.client().send(new TdApi.GetInlineQueryResults(bingUserId, mediaLayout.getTargetChatId(), null, q, null), object -> {
      if (object.getConstructor() == TdApi.InlineQueryResults.CONSTRUCTOR) {
        TdApi.InlineQueryResults results = (TdApi.InlineQueryResults) object;
        final ArrayList<ImageFile> result = new ArrayList<>(results.results.length);
        for (TdApi.InlineQueryResult rawResult : results.results) {
          if (rawResult.getConstructor() == TdApi.InlineQueryResultPhoto.CONSTRUCTOR) {
            TdApi.InlineQueryResultPhoto photo = (TdApi.InlineQueryResultPhoto) rawResult;
            ImageFile imageFile = createFile(tdlib, photo.photo, results.inlineQueryId, photo.id);
            if (imageFile != null) {
              imageFile.setScaleType(ImageFile.CENTER_CROP);
              imageFile.setSize(Screen.dp(76f));
              result.add(imageFile);
            }
          }
        }
        UI.post(() -> {
          if (lastQuery.equals(q)) {
            showFoundImages(result);
          }
        });
      }
    });
  }

  private static ImageFile createFile (Tdlib tdlib, TdApi.Photo photo, long queryId, String resultId) {
    TdApi.PhotoSize nearest = TD.findClosest(photo, Screen.dp(76f), Screen.dp(76f));

    if (nearest != null) {
      return new MediaImageFile(tdlib, nearest.photo, queryId, resultId);
    }

    return null;
  }

}