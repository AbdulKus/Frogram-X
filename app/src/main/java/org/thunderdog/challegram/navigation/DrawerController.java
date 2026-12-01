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
 * File created on 09/05/2015 at 11:18
 */
package org.thunderdog.challegram.navigation;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.BackEventCompat;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.BuildConfig;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.attach.CustomItemAnimator;
import org.thunderdog.challegram.component.base.TogglerView;
import org.thunderdog.challegram.config.Config;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.telegram.GlobalAccountListener;
import org.thunderdog.challegram.telegram.GlobalCountersListener;
import org.thunderdog.challegram.telegram.GlobalTokenStateListener;
import org.thunderdog.challegram.telegram.SessionListener;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibAccount;
import org.thunderdog.challegram.telegram.TdlibBadgeCounter;
import org.thunderdog.challegram.telegram.TdlibManager;
import org.thunderdog.challegram.telegram.TdlibOptionListener;
import org.thunderdog.challegram.telegram.TdlibSettingsManager;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeDelegate;
import org.thunderdog.challegram.theme.ThemeManager;
import org.thunderdog.challegram.tool.Intents;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.ui.CallListController;
import org.thunderdog.challegram.ui.ChatsController;
import org.thunderdog.challegram.ui.FeatureToggles;
import org.thunderdog.challegram.ui.ListItem;
import org.thunderdog.challegram.ui.PeopleController;
import org.thunderdog.challegram.ui.SettingHolder;
import org.thunderdog.challegram.ui.SettingsAdapter;
import org.thunderdog.challegram.ui.SettingsController;
import org.thunderdog.challegram.unsorted.Passcode;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.unsorted.Test;
import org.thunderdog.challegram.util.StringList;
import org.thunderdog.challegram.widget.BaseView;
import org.thunderdog.challegram.widget.ForceTouchView;
import org.thunderdog.challegram.widget.ShadowView;
import org.thunderdog.challegram.widget.TimerView;

import java.util.ArrayList;
import java.util.List;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.MathUtils;
import me.vkryl.core.StringUtils;
import me.vkryl.core.collection.IntList;
import me.vkryl.core.lambda.CancellableRunnable;
import tgx.td.ChatId;
import tgx.td.Td;

import android.graphics.Color;
import android.widget.LinearLayout;

import org.thunderdog.challegram.component.base.SettingView;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.loader.AvatarReceiver;
import org.thunderdog.challegram.mediaview.MediaViewController;
import org.thunderdog.challegram.telegram.ConnectionListener;
import org.thunderdog.challegram.telegram.ConnectionState;
import org.thunderdog.challegram.telegram.TdlibCache;
import org.thunderdog.challegram.tool.Strings;
import org.thunderdog.challegram.ui.EmojiStatusSelectorEmojiPage;
import org.thunderdog.challegram.ui.SettingsProxyController;
import org.thunderdog.challegram.unsorted.Size;
import org.thunderdog.challegram.util.FloatingPlayerGeometry;
import org.thunderdog.challegram.widget.GlassStyle;

public class DrawerController extends ViewController<Void> implements View.OnClickListener, ComplexHeaderView.Callback, Menu, Settings.ProxyChangeListener, GlobalAccountListener, GlobalCountersListener, BaseView.CustomControllerProvider, BaseView.ActionListProvider, View.OnLongClickListener, TdlibSettingsManager.NotificationProblemListener, TdlibOptionListener, SessionListener, GlobalTokenStateListener, TdlibCache.MyUserDataChangeListener, ConnectionListener {
  private ComplexHeaderView headerCell;
  private ComplexRecyclerView contentView;
  private SettingsAdapter adapter;
  private RecyclerView recyclerView;
  private ItemTouchHelper touchHelper;

  private final ListItem proxyItem = new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, R.id.btn_proxy, R.drawable.baseline_security_24, R.string.Proxy);

  private boolean showingAccounts;
  private boolean proxyAvailable;
  private int playerInset;
  private boolean isDraggingAccount;
  private @Nullable Runnable pendingCloseRunnable;
  private BaseActivity.ClickBait settingsClickBait;
  private Tdlib.SessionsInfo sessionsInfo; // TODO move to BaseActivity

  public DrawerController (Context context) {
    super(context, null);
  }

  @Override
  protected boolean usesGlassPageHeader () {
    return true;
  }

  @Override
  protected boolean usesSettingsCards () {
    return true;
  }

  @Override
  public boolean usesStartEdgeNavigation () {
    return true;
  }

  @Override
  public boolean preventDestroyOnPop () {
    return true;
  }

  @Override
  public boolean removeFromStackAfterForwardTransition () {
    return true;
  }

  @Override
  public boolean needsTempUpdates () {
    return isVisible() || isAnimating();
  }

  @Override
  public int getId () {
    return R.id.controller_drawer;
  }

  @Override
  protected int getBackButton () {
    return BackHeaderButton.TYPE_BACK;
  }

  @Override
  protected int getFloatingButtonId () {
    return 0;
  }

  @Override
  protected int getHeaderIconColorId () {
    return headerCell != null && headerCell.getAvatarExpandFactor() == 1f ? ColorId.white : ColorId.glassIcon;
  }

  @Override
  protected int getHeaderHeight () {
    return hasHeaderPhoto()
      ? (int) (Size.getHeaderPortraitSize() + Size.getHeaderSizeDifference(true) * (contentView != null ? contentView.getScrollFactor() : 1f))
      : Size.getHeaderPortraitSize();
  }

  @Override
  protected int getMaximumHeaderHeight () {
    return hasHeaderPhoto() ? Size.getHeaderBigPortraitSize(true) : Size.getHeaderPortraitSize();
  }

  private boolean hasHeaderPhoto () {
    return headerCell != null && headerCell.hasAvatarPhoto();
  }

  private int headerSpacerHeight () {
    return Screen.dp(GlassStyle.PAGE_CLEARANCE_DP)
      + getMaximumHeaderHeight() - Size.getHeaderPortraitSize() + playerInset;
  }

  @Override
  protected boolean applyPlayerOffset (float factor, float top) {
    int next = FloatingPlayerGeometry.inset(top, HeaderView.getPlayerSize(), Screen.dp(GlassStyle.PLAYER_OFFSET_DP));
    if (playerInset == next) {
      return false;
    }
    playerInset = next;
    if (contentView != null && adapter != null && adapter.getItemCount() > 0 && adapter.getItemViewType(0) == ListItem.TYPE_EMPTY_OFFSET) {
      View first = contentView.getLayoutManager() != null ? contentView.getLayoutManager().findViewByPosition(0) : null;
      if (first != null && first.getLayoutParams() != null) {
        int expected = headerSpacerHeight();
        if (first.getLayoutParams().height != expected) {
          first.getLayoutParams().height = expected;
          first.requestLayout();
        }
      } else {
        adapter.notifyItemChanged(0);
      }
    }
    onGlassPageContentInvalidated();
    return true;
  }

  @Override
  public View getCustomHeaderCell () {
    return headerCell;
  }

  @Override
  protected int getMenuId () {
    return R.id.menu_drawer;
  }

  @Override
  public void fillMenuItems (int id, HeaderView header, LinearLayout menu) {
    if (id == R.id.menu_drawer) {
      header.addButton(menu, R.id.btn_night, Theme.isDark() ? R.drawable.baseline_brightness_5_24 : R.drawable.baseline_brightness_2_24, getHeaderIconColorId(), this, Screen.dp(49f)).setContentDescription(Lang.getString(R.string.NightMode));
      header.addButton(menu, R.id.menu_btn_settings, R.drawable.baseline_settings_24, getHeaderIconColorId(), this, Screen.dp(49f)).setContentDescription(Lang.getString(R.string.Settings));
    }
  }

  @Override
  public void onMenuItemPressed (int id, View view) {
    if (id == R.id.btn_night) {
      ThemeManager.instance().toggleNightMode();
    } else if (id == R.id.menu_btn_settings) {
      openSettings();
    }
  }

  @Override
  public boolean canSlideBackFrom (NavigationController navigationController, float x, float y) {
    return !isDraggingAccount && !isInForceTouchMode();
  }

  private BaseActivity.ClickBait getSettingsClickBait () {
    BaseActivity.ClickBait clickBait = context.getSettingsClickBait();
    boolean haveIncompleteLoginAttempts = sessionsInfo != null && sessionsInfo.incompleteLoginAttempts.length > 0;
    if (clickBait != null && haveIncompleteLoginAttempts) {
      return new BaseActivity.ClickBait(clickBait.iconRes, true);
    } else if (clickBait != null) {
      return clickBait;
    } else if (haveIncompleteLoginAttempts) {
      return new BaseActivity.ClickBait(0, true);
    }
    return null;
  }

  private Tdlib lastTdlib;

  public void onCurrentTdlibChanged (Tdlib tdlib) {
    Tdlib effective = tdlib != null ? tdlib : TdlibManager.instance().current();
    Tdlib prev = this.tdlib;
    setTdlib(effective);
    if (prev != effective) {
      if (prev != null) {
        prev.cache().removeMyUserListener(this);
        prev.listeners().unsubscribeFromConnectivityUpdates(this);
      }
      if (effective != null) {
        effective.cache().addMyUserListener(this);
        effective.listeners().subscribeToConnectivityUpdates(this);
      }
    }
    if (lastTdlib != null) {
      lastTdlib.settings().removeNotificationProblemAvailabilityChangeListener(this);
      lastTdlib.listeners().removeOptionListener(this);
      lastTdlib.listeners().unsubscribeFromSessionUpdates(this);
      lastTdlib = null;
    }
    this.sessionsInfo = null;
    if (effective != null) {
      this.lastTdlib = effective;
      effective.settings().addNotificationProblemAvailabilityChangeListener(this);
      effective.listeners().addOptionsListener(this);
      effective.listeners().subscribeToSessionUpdates(this);
      fetchSessions();
    }
    if (headerCell != null) {
      if (prev != effective && effective != null && contentView != null && !isVisible() && !isAnimating()) {
        rebuildHeaderCell(context(), effective);
      } else {
        updateHeader();
      }
    }
    checkSettingsClickBait();
  }

  public void prepareForOpen (@Nullable Tdlib activeTdlib) {
    boolean createdNow = contentView == null;
    Tdlib target = activeTdlib != null ? activeTdlib : (context.hasTdlib() ? context.currentTdlib() : null);
    if (target != this.tdlib || lastTdlib != target) {
      onCurrentTdlibChanged(target);
    } else {
      updateHeader();
      checkSettingsClickBait();
    }
    getValue();
    if (!createdNow) {
      rebuildMenuItems();
    }
    if (contentView != null) {
      contentView.resetScrollToTop();
    }
    updateButtonsColor();
  }

  private void fetchSessions () {
    Tdlib tdlib = lastTdlib;
    if (tdlib != null) {
      tdlib.getSessions(true, sessionsInfo -> {
        if (sessionsInfo != null && this.sessionsInfo != sessionsInfo) {
          runOnUiThreadOptional(() -> {
            if (this.lastTdlib == tdlib) {
              this.sessionsInfo = sessionsInfo;
              checkSettingsClickBait();
            }
          });
        }
      });
    }
  }

  @Override
  public void onSessionListChanged (Tdlib tdlib, boolean isWeakGuess) {
    runOnUiThreadOptional(() -> {
      if (lastTdlib == tdlib) {
        fetchSessions();
      }
    });
  }

  @Override
  public void onTokenStateChanged (int newState, @Nullable String error, @Nullable Throwable fullError) {
    checkSettingsClickBait();
  }

  @Override
  public void onNotificationProblemsAvailabilityChanged (Tdlib tdlib, boolean available) {
    checkSettingsClickBait();
  }

  @Override
  public void onSuggestedActionsChanged (TdApi.SuggestedAction[] addedActions, TdApi.SuggestedAction[] removedActions) {
    checkSettingsClickBait();
  }

  @Override
  public void onMyUserUpdated (TdApi.User myUser) {
    runOnUiThreadOptional(this::updateHeader);
  }

  @Override
  public void onConnectionDisplayStatusChanged () {
    runOnUiThreadOptional(this::updateHeader);
  }

  public void checkSettingsClickBait () {
    if (!UI.inUiThread()) {
      runOnUiThreadOptional(this::checkSettingsClickBait);
      return;
    }
    BaseActivity.ClickBait clickBait = getSettingsClickBait();
    if ((clickBait == null) == (this.settingsClickBait != null) || (clickBait != null && !clickBait.equals(this.settingsClickBait))) {
      this.settingsClickBait = clickBait;
      if (adapter != null) {
        int i = adapter.indexOfViewById(R.id.btn_settings);
        if (i != -1) {
          adapter.updateValuedSettingByPosition(i);
        }
      }
    }
  }

  @Override
  public void onActivityResume () {
    super.onActivityResume();
    checkSettingsClickBait();
  }

  @Override
  public boolean supportsBottomInset () {
    return true;
  }

  @Override
  protected void onBottomInsetChanged (int extraBottomInset, int extraBottomInsetWithoutIme, boolean isImeInset) {
    super.onBottomInsetChanged(extraBottomInset, extraBottomInsetWithoutIme, isImeInset);
    Views.applyBottomInset(contentView, extraBottomInset);
  }

  private void createHeaderCell (Context ctx, Tdlib activeTdlib) {
    ComplexHeaderView cell = new ComplexHeaderView(ctx, activeTdlib, this);
    cell.setAvatarExpandListener((headerView1, expandFactor, byCollapse, allowanceFactor, collapseFactor) -> updateButtonsColor());
    cell.setAllowEmptyClick();
    cell.initWithController(this, true);
    cell.setFloatingCard(true);
    cell.setGlassTextColors(true);
    cell.setContentInsetY(getHeaderControlsInset());
    cell.setInnerMargins(Screen.dp(56f), Screen.dp(98f));
    cell.setPhotoOpenCallback(this);
    cell.setOnEmojiStatusClickListener(v -> {
      Tdlib currentTdlib = effectiveTdlib();
      if (currentTdlib == null) {
        return;
      }
      EmojiStatusSelectorEmojiPage.Wrapper c = new EmojiStatusSelectorEmojiPage.Wrapper(ctx, currentTdlib, DrawerController.this, new EmojiStatusSelectorEmojiPage.AnimationsEmojiStatusSetDelegate() {
        @Override
        public void onAnimationStart () {
          if (headerCell != null) {
            headerCell.setIgnoreDrawEmojiStatus(true);
          }
        }

        @Override
        public void onAnimationEnd () {
          if (headerCell != null) {
            headerCell.setIgnoreDrawEmojiStatus(false);
          }
        }

        @Override
        public int getDestX () {
          return headerCell != null ? headerCell.getEmojiStatusLastDrawX() + Screen.dp(12) : 0;
        }

        @Override
        public int getDestY () {
          return headerCell != null ? headerCell.getEmojiStatusLastDrawY() + Screen.dp(12) : 0;
        }
      });
      c.show();
    });
    this.headerCell = cell;
    updateHeader();
  }

  private void rebuildHeaderCell (Context ctx, Tdlib activeTdlib) {
    ComplexHeaderView old = this.headerCell;
    createHeaderCell(ctx, activeTdlib);
    if (contentView != null) {
      contentView.setHeaderView(headerCell, this);
    }
    if (headerView != null && isVisible()) {
      headerView.resetColors(this, null);
    }
    if (old != null) {
      old.performDestroy();
    }
  }

  private Tdlib effectiveTdlib () {
    if (this.tdlib != null) {
      return this.tdlib;
    }
    if (context.hasTdlib()) {
      Tdlib t = context.currentTdlib();
      if (t != null) {
        setTdlib(t);
      }
      return t;
    }
    return null;
  }

  private void updateHeader () {
    Tdlib activeTdlib = effectiveTdlib();
    if (headerCell == null || activeTdlib == null) {
      return;
    }
    TdApi.User user = activeTdlib.myUser();
    headerCell.getAvatarReceiver().requestUser(activeTdlib, activeTdlib.myUserId(), AvatarReceiver.Options.FULL_SIZE);
    headerCell.setText(user != null ? TD.getUserName(user) : Lang.getString(R.string.LoadingUser), getHeaderSubtext(activeTdlib, user));
    headerCell.setEmojiStatus(user);
    headerCell.invalidate();
    if (isFocused()) {
      updateButtonsColor();
    }
  }

  private String getHeaderSubtext (Tdlib activeTdlib, @Nullable TdApi.User user) {
    if (!activeTdlib.isConnected()) {
      return Lang.lowercase(activeTdlib.connectionStateText());
    }
    if (user == null) {
      return Lang.lowercase(Lang.getString(R.string.status_Online));
    }
    String phone = !StringUtils.isEmpty(user.phoneNumber) ? Strings.formatPhone(user.phoneNumber) : null;
    if (phone != null && Settings.instance().needHidePhoneNumber()) {
      phone = Strings.replaceNumbers(phone);
    }
    String username = Td.primaryUsername(user);
    if (!StringUtils.isEmpty(username) && !StringUtils.isEmpty(phone)) {
      return "@" + username + " · " + phone;
    } else if (!StringUtils.isEmpty(username)) {
      return "@" + username;
    } else if (!StringUtils.isEmpty(phone)) {
      return phone;
    }
    return Lang.lowercase(Lang.getString(R.string.status_Online));
  }

  private void updateButtonsColor () {
    if (headerView != null) {
      float expandFactor = headerCell != null ? headerCell.getAvatarExpandFactor() : 0f;
      headerView.getBackButton().setColor(ColorUtils.fromToArgb(Theme.getColor(ColorId.glassIcon), Color.WHITE, expandFactor));
      headerView.updateButtonsTransform(getMenuId(), this, getTransformFactor());
    }
  }

  @Override
  protected void applyHeaderMenuTransform (LinearLayout menu, float factor) {
    super.applyHeaderMenuTransform(menu, factor);
    float expandFactor = headerCell != null ? headerCell.getAvatarExpandFactor() : 0f;
    for (int i = 0; i < menu.getChildCount(); i++) {
      View v = menu.getChildAt(i);
      if (v instanceof HeaderButton) {
        ((HeaderButton) v).setThemeColorId(ColorId.glassIcon, ColorId.white, expandFactor);
      }
    }
  }

  @Override
  public void performComplexPhotoOpen () {
    Tdlib activeTdlib = effectiveTdlib();
    TdApi.User user = activeTdlib != null ? activeTdlib.myUser() : null;
    if (user != null && user.profilePhoto != null && !TD.isFileEmpty(user.profilePhoto.small) && headerCell != null) {
      MediaViewController.openFromProfile(this, user, headerCell);
    } else {
      openSettings();
    }
  }

  private String getCurrentThemeLabel () {
    int themeId = ThemeManager.instance().currentThemeId();
    if (!ThemeManager.isCustomTheme(themeId)) {
      return Lang.getString(ThemeManager.getBuiltinThemeName(themeId));
    }
    return Lang.getString(R.string.ThemeCustom);
  }

  private String getProxyStatusText () {
    int proxyId = Settings.instance().getEffectiveProxyId();
    if (proxyId == Settings.PROXY_ID_NONE) {
      return Lang.getString(R.string.ProxyDisabled);
    }
    String name = Settings.instance().getProxyName(proxyId);
    Tdlib t = effectiveTdlib();
    if (t != null && t.connectionState() == ConnectionState.CONNECTING_TO_PROXY) {
      return Lang.getString(R.string.ProxyChecking);
    }
    if (!StringUtils.isEmpty(name)) {
      return name;
    }
    return Lang.getString(R.string.Connected);
  }

  private ArrayList<ListItem> buildMenuItems () {
    ArrayList<ListItem> items = new ArrayList<>();
    items.add(new ListItem(ListItem.TYPE_EMPTY_OFFSET));

    ArrayList<TdlibAccount> visibleAccounts = TdlibManager.instance().getVisibleAccounts();
    this.showingAccounts = Settings.instance().isAccountListOpened();

    items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
    if (visibleAccounts.size() > 1) {
      items.add(new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT, R.id.btn_accounts, R.drawable.templarian_baseline_account_switch_24, R.string.DrawerAccounts));
      if (showingAccounts) {
        fillAccountItems(items, visibleAccounts);
        items.add(new ListItem(ListItem.TYPE_SEPARATOR));
        items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_addAccount, R.drawable.baseline_add_24, R.string.AddAccount));
      }
    } else {
      items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_addAccount, R.drawable.baseline_person_add_24, R.string.AddAccount));
    }
    items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));

    items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
    items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_savedMessages, R.drawable.baseline_bookmark_24, R.string.SavedMessages));
    items.add(new ListItem(ListItem.TYPE_SEPARATOR));
    items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_contacts, R.drawable.baseline_perm_contact_calendar_24, R.string.Contacts));
    if (Settings.instance().chatFoldersEnabled()) {
      items.add(new ListItem(ListItem.TYPE_SEPARATOR));
      items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_calls, R.drawable.baseline_call_24, R.string.Calls));
    }
    items.add(new ListItem(ListItem.TYPE_SEPARATOR));
    this.settingsClickBait = getSettingsClickBait();
    items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_settings, R.drawable.baseline_settings_24, R.string.Settings));
    items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));

    items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
    items.add(new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, R.id.btn_night, Theme.isDark() ? R.drawable.baseline_brightness_2_24 : R.drawable.baseline_brightness_5_24, R.string.NightMode, R.id.btn_night, Theme.isDark()));
    this.proxyAvailable = Settings.instance().getAvailableProxyCount() > 0;
    if (proxyAvailable) {
      items.add(new ListItem(ListItem.TYPE_SEPARATOR));
      proxyItem.setSelected(Settings.instance().getEffectiveProxyId() != Settings.PROXY_ID_NONE);
      items.add(proxyItem);
    }
    items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));

    items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
    items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_invite, R.drawable.baseline_person_add_24, R.string.InviteFriends));
    items.add(new ListItem(ListItem.TYPE_SEPARATOR));
    items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_help, R.drawable.baseline_help_24, R.string.Help));
    items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));

    boolean hasDevSection = Test.NEED_CLICK || BuildConfig.EXPERIMENTAL || Settings.instance().inDeveloperMode();
    if (hasDevSection) {
      boolean addedFirst = false;
      items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
      if (Test.NEED_CLICK) {
        items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_reportBug, R.drawable.baseline_bug_report_24, Test.CLICK_NAME, false));
        addedFirst = true;
      }
      if (BuildConfig.EXPERIMENTAL) {
        if (addedFirst) items.add(new ListItem(ListItem.TYPE_SEPARATOR));
        items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_featureToggles, R.drawable.outline_toggle_on_24, "Feature Toggles", false));
        addedFirst = true;
      }
      if (Settings.instance().inDeveloperMode()) {
        if (addedFirst) items.add(new ListItem(ListItem.TYPE_SEPARATOR));
        items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_tdlib_clearLogs, R.drawable.baseline_bug_report_24, "Clear TDLib logs", false));
        items.add(new ListItem(ListItem.TYPE_SEPARATOR));
        items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_tdlib_shareLogs, R.drawable.baseline_bug_report_24, "Send TDLib log", false));
      }
      items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
    }

    Tdlib active = effectiveTdlib();
    if (active != null) {
      items.add(new ListItem(ListItem.TYPE_BUILD_NO, R.id.btn_build, 0, Lang.getAppBuildAndVersion(active), false));
    }
    return items;
  }

  private void rebuildMenuItems () {
    if (adapter == null) {
      return;
    }
    adapter.setItems(buildMenuItems(), true);
  }

  private String getOtherAccountsSummary (ArrayList<TdlibAccount> visibleAccounts) {
    int preferredId = TdlibManager.instance().preferredAccountId();
    StringBuilder names = new StringBuilder();
    int others = 0;
    for (TdlibAccount account : visibleAccounts) {
      if (account.id == preferredId) {
        continue;
      }
      others++;
      if (names.length() > 0) {
        names.append(", ");
      }
      if (others <= 3) {
        names.append(account.getName());
      }
    }
    if (others > 3) {
      names.append(" +").append(others - 3);
    }
    return names.toString();
  }

  private int getOtherAccountsUnreadCount (ArrayList<TdlibAccount> visibleAccounts, boolean[] outAllMuted) {
    int preferredId = TdlibManager.instance().preferredAccountId();
    int count = 0;
    boolean hasUnmuted = false;
    for (TdlibAccount account : visibleAccounts) {
      if (account.id == preferredId) {
        continue;
      }
      TdlibBadgeCounter badge = account.getUnreadBadge();
      if (badge.getCount() > 0) {
        count += badge.getCount();
        if (!badge.isMuted()) {
          hasUnmuted = true;
        }
      }
    }
    if (outAllMuted != null && outAllMuted.length > 0) {
      outAllMuted[0] = count > 0 && !hasUnmuted;
    }
    return count;
  }

  private void updateNightModeItem (boolean animated) {
    if (adapter == null) {
      return;
    }
    int index = adapter.indexOfViewById(R.id.btn_night);
    if (index != -1) {
      ListItem item = adapter.getItems().get(index);
      item.setSelected(Theme.isDark());
      item.setIconRes(Theme.isDark() ? R.drawable.baseline_brightness_2_24 : R.drawable.baseline_brightness_5_24);
      adapter.updateValuedSettingByPosition(index);
    }
  }

  private void updateProxyItem (boolean animated) {
    if (adapter == null) {
      return;
    }
    int index = adapter.indexOfViewById(R.id.btn_proxy);
    if (index != -1) {
      ListItem item = adapter.getItems().get(index);
      item.setSelected(Settings.instance().getEffectiveProxyId() != Settings.PROXY_ID_NONE);
      adapter.updateValuedSettingByPosition(index);
    }
  }

  @Override
  protected View onCreateView (Context context) {
    Tdlib activeTdlib = effectiveTdlib();
    if (activeTdlib != null) {
      activeTdlib.cache().addMyUserListener(this);
      activeTdlib.listeners().subscribeToConnectivityUpdates(this);
    }
    createHeaderCell(context, activeTdlib);

    this.contentView = new ComplexRecyclerView(context, this);
    Views.applyBottomInset(contentView, extraBottomInset);
    this.contentView.setHasFixedSize(true);
    this.contentView.setHeaderView(headerCell, this);
    this.contentView.setItemAnimator(null);
    ViewSupport.setThemedBackground(contentView, ColorId.background, this);
    this.contentView.setLayoutManager(new GlassLayoutManager(context, contentView));
    this.contentView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    this.adapter = new SettingsAdapter(this) {
      @Override
      public void onBindViewHolder (SettingHolder holder, int position) {
        super.onBindViewHolder(holder, position);
        if (getItemViewType(position) == ListItem.TYPE_EMPTY_OFFSET) {
          holder.itemView.getLayoutParams().height = headerSpacerHeight();
        }
      }

      @Override
      public void modifySettingView (int viewType, SettingView settingView) {
        if (viewType == ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER && settingView.getToggler() != null) {
          settingView.getToggler().setOnClickListener(v -> {
            Object tag = settingView.getTag();
            if (tag instanceof ListItem && ((ListItem) tag).getId() == R.id.btn_proxy) {
              boolean newValue = Settings.instance().toggleProxySetting(Settings.PROXY_FLAG_ENABLED);
              setProxyEnabled(newValue);
            } else {
              DrawerController.this.onClick(settingView);
            }
          });
        }
      }

      @Override
      public void setValuedSetting (ListItem item, SettingView view, boolean isUpdate) {
        final int itemId = item.getId();
        boolean animateUpdate = isUpdate && isVisible();
        if (itemId == R.id.btn_settings) {
          if (settingsClickBait != null) {
            view.setUnreadCounter(settingsClickBait.isError ? Tdlib.CHAT_FAILED : 1, !settingsClickBait.isError, animateUpdate);
          } else {
            view.setUnreadCounter(0, false, animateUpdate);
          }
        } else if (itemId == R.id.btn_night) {
          boolean isDark = Theme.isDark();
          item.setSelected(isDark);
          view.setIcon(isDark ? R.drawable.baseline_brightness_2_24 : R.drawable.baseline_brightness_5_24);
          view.setData(getCurrentThemeLabel());
          if (view.getToggler() != null) {
            view.getToggler().setRadioEnabled(isDark, animateUpdate);
          }
          view.setUnreadCounter(0, false, false);
        } else if (itemId == R.id.btn_proxy) {
          boolean enabled = Settings.instance().getEffectiveProxyId() != Settings.PROXY_ID_NONE;
          item.setSelected(enabled);
          view.setData(getProxyStatusText());
          if (view.getToggler() != null) {
            view.getToggler().setRadioEnabled(enabled, animateUpdate);
          }
          view.setUnreadCounter(0, false, false);
        } else if (itemId == R.id.btn_accounts) {
          ArrayList<TdlibAccount> visibleAccounts = TdlibManager.instance().getVisibleAccounts();
          view.setData(getOtherAccountsSummary(visibleAccounts));
          if (!showingAccounts) {
            boolean[] muted = new boolean[1];
            int count = getOtherAccountsUnreadCount(visibleAccounts, muted);
            view.setUnreadCounter(count, muted[0], animateUpdate);
          } else {
            view.setUnreadCounter(0, false, animateUpdate);
          }
        } else {
          view.setUnreadCounter(0, false, false);
        }
      }

      @Override
      protected void setDrawerItem (ListItem item, DrawerItemView view, TimerView timerView, boolean isUpdate) {
        isUpdate = isUpdate && isVisible();
        final int itemId = item.getId();
        if (itemId == R.id.account) {
          TdlibAccount account = (TdlibAccount) item.getData();
          TdlibBadgeCounter badge = account.getUnreadBadge();
          int pos = indexOfView(item);
          boolean prevIsAccount = pos > 0 && getItemViewType(pos - 1) == ListItem.TYPE_DRAWER_ITEM_WITH_AVATAR;
          view.setCardDivider(prevIsAccount);
          view.setChecked(account.id == account.context().preferredAccountId(), isUpdate);
          view.setUnreadCount(badge.getCount(), badge.isMuted(), isUpdate);
          view.setAvatar(account);
          view.setEmojiStatus(account);
          view.setText(Lang.getDebugString(account.getName(), account.isDebug()));
          view.setCustomControllerProvider(DrawerController.this);
          view.setPreviewActionListProvider(DrawerController.this);
        } else {
          view.setCardDivider(false);
          view.setClickBait(false, 0, isUpdate);
        }
      }
    };
    adapter.setOnLongClickListener(this);
    adapter.setItems(buildMenuItems(), true);

    recyclerView = contentView;
    contentView.setAdapter(adapter);

    touchHelper = new ItemTouchHelper(new ItemTouchHelper.Callback() {
      @Override
      public int getMovementFlags (RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
        if (!showingAccounts) {
          return 0;
        }
        int position = viewHolder.getBindingAdapterPosition();
        int accountsNum = TdlibManager.instance().getVisibleAccountsCount();
        int firstIndex = indexOfFirstAccountItem();
        if (accountsNum <= 1 || firstIndex == -1) {
          return 0;
        }
        if (position >= firstIndex && position < firstIndex + accountsNum) {
          int dragFlags = ItemTouchHelper.UP | ItemTouchHelper.DOWN;
          return makeMovementFlags(dragFlags, 0);
        }
        return 0;
      }

      @Override
      public boolean isLongPressDragEnabled () {
        return false;
      }

      private int dragFrom = -1;
      private int dragTo = -1;

      @Override
      public void onMoved (RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder, int fromPos, RecyclerView.ViewHolder target, int toPos, int x, int y) {
        super.onMoved(recyclerView, viewHolder, fromPos, target, toPos, x, y);
        viewHolder.itemView.invalidate();
        target.itemView.invalidate();
      }

      @Override
      public boolean onMove (RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder, RecyclerView.ViewHolder target) {
        if (!showingAccounts) {
          return false;
        }

        int fromPosition = viewHolder.getBindingAdapterPosition();
        int toPosition = target.getBindingAdapterPosition();

        int accountsNum = TdlibManager.instance().getVisibleAccountsCount();
        int firstIndex = indexOfFirstAccountItem();
        if (firstIndex == -1) {
          return false;
        }

        if (fromPosition >= firstIndex && fromPosition < firstIndex + accountsNum && toPosition >= firstIndex && toPosition < firstIndex + accountsNum) {
          TdlibManager.instance().moveVisibleAccount(fromPosition - firstIndex, toPosition - firstIndex);
          if (dragFrom == -1) {
            dragFrom = fromPosition;
          }
          dragTo = toPosition;
          return true;
        }

        return false;
      }

      @Override
      public void clearView (@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
        super.clearView(recyclerView, viewHolder);
        isDraggingAccount = false;
        if (dragFrom != -1 && dragTo != -1 && dragFrom != dragTo) {
          TdlibManager.instance().saveAccountOrders();
        }
        if (viewHolder.itemView instanceof DrawerItemView) {
          ((DrawerItemView) viewHolder.itemView).setIsDragging(false);
        }
        animator.setValue(false, true);
        dragFrom = dragTo = -1;
        refreshAccountCardDividers();
      }

      @Override
      public void onSwiped (RecyclerView.ViewHolder viewHolder, int direction) { }

      @Override
      public void onSelectedChanged (RecyclerView.ViewHolder viewHolder, int actionState) {
        super.onSelectedChanged(viewHolder, actionState);
        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
          isDraggingAccount = true;
          prepareShadows();
          if (viewHolder != null && viewHolder.itemView instanceof DrawerItemView) {
            ((DrawerItemView) viewHolder.itemView).setIsDragging(true);
          }
          animator.setValue(true, true);
        }
      }

      private Paint topShadowPaint, bottomShadowPaint;
      private void prepareShadows () {
        if (topShadowPaint != null) {
          return;
        }

        this.topShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int[] topShadowColors = ShadowView.topShadowColors();
        topShadowPaint.setShader(new LinearGradient(0, 0, 0, ShadowView.simpleTopShadowHeight(), topShadowColors, null, Shader.TileMode.CLAMP));

        this.bottomShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        int[] bottomShadowColors = ShadowView.bottomShadowColors();
        bottomShadowPaint.setShader(new LinearGradient(0, 0, 0, ShadowView.simpleBottomShadowHeight(), bottomShadowColors, null, Shader.TileMode.CLAMP));
      }

      private float dragFactor;

      private final BoolAnimator animator = new BoolAnimator(0, new FactorAnimator.Target() {
        @Override
        public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
          dragFactor = factor;
          if (contentView != null) {
            contentView.invalidate();
          }
        }

        @Override
        public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {

        }
      }, AnimatorUtils.DECELERATE_INTERPOLATOR, 280l);

      @Override
      public void onChildDraw (Canvas c, RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder, float dX, float dY, int actionState, boolean isCurrentlyActive) {
        super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);

        if (viewHolder == null || !(viewHolder.itemView instanceof DrawerItemView)) {
          return;
        }

        DrawerItemView itemView = (DrawerItemView) viewHolder.itemView;
        if (dragFactor == 0f) {
          return;
        }

        int top = itemView.getTop();
        int left = itemView.getLeft();
        int right = itemView.getRight();
        int bottom = itemView.getBottom();

        top += dY;
        bottom += dY;
        left += dX;
        right += dX;

        final float maxAlpha = Theme.getShadowDepth();
        float lineFactor = Theme.getSeparatorReplacement();
        float shadowFactor = 1f - lineFactor;

        if (shadowFactor != 0f) {
          final int alpha = (int) (255f * maxAlpha * shadowFactor * dragFactor);

          topShadowPaint.setAlpha(alpha);
          bottomShadowPaint.setAlpha(alpha);

          c.save();
          int y;
          c.translate(left, y = top - ShadowView.simpleTopShadowHeight());
          c.drawRect(0, 0, right - left, ShadowView.simpleTopShadowHeight(), topShadowPaint);
          c.translate(0, bottom - y);
          c.drawRect(0, 0, right - left, ShadowView.simpleBottomShadowHeight(), bottomShadowPaint);
          c.restore();
        }

        if (lineFactor != 0f) {
          final int separatorHeight = Math.max(1, Screen.dp(.5f, 3f));
          final int color = ColorUtils.alphaColor(lineFactor * dragFactor, Theme.separatorColor());
          c.drawRect(left, top, right, top + separatorHeight, Paints.fillingPaint(color));
          c.drawRect(left, bottom - separatorHeight, right, bottom, Paints.fillingPaint(color));
        }
      }
    });
    touchHelper.attachToRecyclerView(contentView);

    Settings.instance().addProxyListener(this);
    TdlibManager.instance().global().addAccountListener(this);
    TdlibManager.instance().global().addCountersListener(this);
    TdlibManager.instance().global().addTokenStateListener(this);

    return contentView;
  }

  private int indexOfFirstAccountItem () {
    return adapter != null ? adapter.indexOfViewById(R.id.account) : -1;
  }

  private void refreshAccountCardDividers () {
    if (adapter == null || contentView == null) {
      return;
    }
    List<ListItem> items = adapter.getItems();
    for (int i = 0; i < items.size(); i++) {
      if (items.get(i).getId() == R.id.account) {
        adapter.updateValuedSettingByPosition(i);
      }
    }
  }

  @Override
  public void destroy () {
    if (isDestroyed()) {
      return;
    }
    super.destroy();
    if (this.tdlib != null) {
      this.tdlib.cache().removeMyUserListener(this);
      this.tdlib.listeners().unsubscribeFromConnectivityUpdates(this);
    }
    if (lastTdlib != null) {
      lastTdlib.settings().removeNotificationProblemAvailabilityChangeListener(this);
      lastTdlib.listeners().removeOptionListener(this);
      lastTdlib.listeners().unsubscribeFromSessionUpdates(this);
      lastTdlib = null;
    }
    Settings.instance().removeProxyListener(this);
    TdlibManager.instance().global().removeAccountListener(this);
    TdlibManager.instance().global().removeCountersListener(this);
    TdlibManager.instance().global().removeTokenStateListener(this);
    if (headerCell != null) {
      headerCell.performDestroy();
    }
  }

  @Override
  public void onUnreadCountersChanged (Tdlib tdlib, @NonNull TdApi.ChatList chatList, int count, boolean isMuted) {
    if (adapter == null) {
      return;
    }
    if (showingAccounts) {
      int i = adapter.indexOfViewByData(tdlib.account());
      if (i != -1) {
        adapter.updateValuedSettingByPosition(i);
      }
    } else {
      adapter.updateValuedSettingById(R.id.btn_accounts);
    }
  }

  @Override
  public void onTotalUnreadCounterChanged (@NonNull TdApi.ChatList chatList, boolean isReset) {
    if (isReset) {
      updateAllAccounts();
    }
  }

  private void updateAllAccounts () {
    if (adapter == null) {
      return;
    }
    if (showingAccounts) {
      List<ListItem> items = adapter.getItems();
      for (int i = 0; i < items.size(); i++) {
        if (items.get(i).getId() == R.id.account) {
          adapter.updateValuedSettingByPosition(i);
        }
      }
    } else {
      adapter.updateValuedSettingById(R.id.btn_accounts);
    }
  }

  @Override
  public void onThemeChanged (ThemeDelegate oldTheme, ThemeDelegate newTheme) {
    updateNightModeItem(isVisible());
    if (headerView != null) {
      View nightBtn = headerView.findViewById(R.id.btn_night);
      if (nightBtn instanceof HeaderButton) {
        ((HeaderButton) nightBtn).setImageResource(Theme.isDark() ? R.drawable.baseline_brightness_5_24 : R.drawable.baseline_brightness_2_24);
      }
      if (isFocused()) {
        updateButtonsColor();
      }
    }
  }

  @Override
  protected void handleLanguageDirectionChange () {
    super.handleLanguageDirectionChange();
    if (headerCell != null) {
      headerCell.checkRtl();
    }
  }

  @Override
  public void handleLanguagePackEvent (int event, int arg1) {
    switch (event) {
      case Lang.EVENT_PACK_CHANGED:
      case Lang.EVENT_DIRECTION_CHANGED:
        if (adapter != null) {
          adapter.notifyAllStringsChanged();
        }
        updateHeader();
        break;
      case Lang.EVENT_STRING_CHANGED:
        if (adapter != null) {
          adapter.notifyStringChanged(arg1);
        }
        break;
      case Lang.EVENT_DATE_FORMAT_CHANGED:
        break;
    }
  }

  @Override
  public ForceTouchView.ActionListener onCreateActions (View v, ForceTouchView.ForceTouchContext context, IntList ids, IntList icons, StringList strings, ViewController<?> target) {
    TdlibAccount account = (TdlibAccount) ((ListItem) v.getTag()).getData();

    ids.append(R.id.btn_removeAccount);
    icons.append(R.drawable.baseline_delete_forever_24);
    strings.append(R.string.LogOut);
    context.setStateListenerArgument(account);

    context.setExcludeHeader(true);

    context.setTdlib(account.tdlib());
    context.setBoundAccountId(account.id);

    return new ForceTouchView.ActionListener() {
      @Override
      public void onForceTouchAction (ForceTouchView.ForceTouchContext context, int actionId, Object arg) {

      }

      @Override
      public void onAfterForceTouchAction (ForceTouchView.ForceTouchContext context, int actionId, Object arg) {
        if (actionId == R.id.btn_removeAccount) {
          TdlibAccount tdlibAccount = (TdlibAccount) arg;
          TdlibUi.removeAccount(DrawerController.this, tdlibAccount);
        }
      }
    };
  }

  @Override
  public boolean needsForceTouch (BaseView v, float x, float y) {
    TdlibAccount account = (TdlibAccount) ((ListItem) v.getTag()).getData();
    return account.id != account.context().preferredAccountId();
  }

  @Override
  public boolean onSlideOff (BaseView v, float x, float y, @Nullable ViewController<?> openPreview) {
    if (y < 0 && (openPreview == null || !openPreview.hasInteractedWithContent())) {
      RecyclerView.ViewHolder holder = recyclerView.getChildViewHolder(v);
      if (holder != null) {
        v.dropPress(x, y);
        touchHelper.startDrag(holder);
        return true;
      }
    }
    return false;
  }

  @Override
  public ViewController<?> createForceTouchPreview (BaseView v, float x, float y) {
    TdlibAccount account = (TdlibAccount) ((ListItem) v.getTag()).getData();
    return new ChatsController(context, account.tdlib());
  }

  private boolean creatingStorageChat;

  private void openSavedMessages () {
    final Tdlib tdlib = effectiveTdlib();
    if (tdlib == null) {
      return;
    }
    final long userId = tdlib.myUserId();
    if (userId == 0) {
      return;
    }
    TdApi.Chat chat = tdlib.chat(ChatId.fromUserId(userId));
    if (chat != null) {
      openChat(tdlib, chat.id);
      return;
    }
    if (!creatingStorageChat) {
      creatingStorageChat = true;
      tdlib.send(new TdApi.CreatePrivateChat(userId, true), (remoteChat, error) -> {
        if (error != null) {
          creatingStorageChat = false;
          UI.showError(error);
        } else {
          final long chatId = remoteChat.id;
          tdlib.ui().post(() -> {
            creatingStorageChat = false;
            if (isVisible() && !isDestroyed()) {
              openChat(tdlib, chatId);
            }
          });
        }
      });
    }
  }

  // Account list

  @Override
  public void onAccountSwitched (TdlibAccount newAccount, TdApi.User profile, int reason, TdlibAccount oldAccount) {
    if (adapter != null) {
      if (showingAccounts) {
        if (oldAccount != null) {
          adapter.updateValuedSettingByData(oldAccount);
        }
        adapter.updateValuedSettingByData(newAccount);
      } else {
        adapter.updateValuedSettingById(R.id.btn_accounts);
      }
    }
    checkSettingsClickBait();
  }

  @Override
  public void onAccountProfileChanged (TdlibAccount account, TdApi.User profile, boolean isCurrent, boolean isLoaded) {
    if (isCurrent) {
      updateHeader();
    }
    if (adapter == null) {
      return;
    }
    if (showingAccounts) {
      int i = adapter.indexOfViewByData(account);
      if (i != -1) {
        adapter.updateValuedSettingByPosition(i);
      }
    } else {
      adapter.updateValuedSettingById(R.id.btn_accounts);
    }
  }

  @Override
  public void onAccountProfilePhotoChanged (TdlibAccount account, boolean big, boolean isCurrent) {
    if (isCurrent) {
      updateHeader();
    }
    if (!big && showingAccounts && adapter != null) {
      int i = adapter.indexOfViewByData(account);
      if (i != -1) {
        adapter.updateValuedSettingByPosition(i);
      }
    }
  }

  @Override
  public void onAccountProfileEmojiStatusChanged (TdlibAccount account, boolean isCurrent) {
    if (isCurrent) {
      updateHeader();
    }
    if (showingAccounts && adapter != null) {
      int i = adapter.indexOfViewByData(account);
      if (i != -1) {
        adapter.updateValuedSettingByPosition(i);
      }
    }
  }

  @Override
  public void onActiveAccountRemoved (TdlibAccount account, int position) {
    rebuildMenuItems();
  }

  @Override
  public void onActiveAccountAdded (TdlibAccount account, int position) {
    if (Passcode.instance().isAccountVisible(account.id)) {
      rebuildMenuItems();
    }
  }

  @Override
  public void onActiveAccountMoved (TdlibAccount account, int fromPosition, int toPosition) {
    if (adapter == null || !Passcode.instance().isAccountVisible(account.id)) {
      return;
    }
    if (!showingAccounts) {
      adapter.updateValuedSettingById(R.id.btn_accounts);
      return;
    }
    int firstIndex = indexOfFirstAccountItem();
    if (firstIndex == -1) {
      return;
    }
    int currentPosition = -1;
    List<ListItem> items = adapter.getItems();
    for (int i = firstIndex; i < items.size() && items.get(i).getId() == R.id.account; i++) {
      if (items.get(i).getData() == account) {
        currentPosition = i;
        break;
      }
    }
    int visiblePosition = TdlibManager.instance().getVisibleAccounts().indexOf(account);
    if (currentPosition != -1 && visiblePosition != -1) {
      adapter.moveItem(currentPosition, firstIndex + visiblePosition);
      refreshAccountCardDividers();
    }
  }

  private void fillAccountItems (List<ListItem> items, ArrayList<TdlibAccount> accounts) {
    for (TdlibAccount account : accounts) {
      items.add(new ListItem(ListItem.TYPE_DRAWER_ITEM_WITH_AVATAR, R.id.account).setLongId(account.id).setData(account));
    }
  }

  public void setShowAccounts (boolean showAccounts) {
    if (this.showingAccounts == showAccounts) {
      return;
    }
    this.showingAccounts = showAccounts;
    Settings.instance().setAccountListOpened(showAccounts);
    rebuildMenuItems();
  }

  public void onHiddenAccountAccessChanged () {
    rebuildMenuItems();
  }

  // Other

  private CancellableRunnable supportOpen;
  private long lastPreferTime;

  @Override
  public boolean onLongClick (View v) {
    if (!(v instanceof BaseView)) {
      if (v.getId() == R.id.btn_addAccount) {
        Tdlib t = effectiveTdlib();
        if (t != null) {
          t.getTesterLevel(level -> {
            if (Config.ALLOW_DEBUG_DC || level >= Tdlib.TesterLevel.MIN_LEVEL_FOR_DEBUG_DC) {
              t.ui().addAccount(context, true, true);
            }
          });
        }
      } else if (v.getId() == R.id.btn_proxy) {
        Tdlib t = effectiveTdlib();
        if (t != null) {
          t.ui().openProxySettings(this, false);
        }
      }
      return false;
    }
    RecyclerView.ViewHolder holder = contentView != null ? contentView.getChildViewHolder(v) : null;
    if (holder == null) {
      return false;
    }
    ListItem item = (ListItem) v.getTag();
    if (item == null) {
      return false;
    }
    final int itemId = item.getId();
    if (itemId != R.id.account) {
      return false;
    }
    if (needsForceTouch((BaseView) v, 0, 0)) {
      return false;
    }
    touchHelper.startDrag(holder);
    return false;
  }

  @Override
  public void onClick (View v) {
    int viewId = v.getId();
    if (viewId == R.id.btn_tdlib_clearLogs) {
      TdlibUi.clearLogs(true, size -> TdlibUi.clearLogs(false, size2 -> UI.showToast("Logs Cleared", Toast.LENGTH_SHORT)));
    } else if (viewId == R.id.btn_tdlib_shareLogs) {
      TdlibUi.sendTdlibLogs(this, false, false);
    } else if (viewId == R.id.btn_accounts) {
      setShowAccounts(!showingAccounts);
    } else if (viewId == R.id.account) {
      TdlibAccount account = (TdlibAccount) ((ListItem) v.getTag()).getData();
      long now = SystemClock.uptimeMillis();
      if (account.context().preferredAccountId() != account.id && (lastPreferTime == 0 || now - lastPreferTime >= 720)) {
        lastPreferTime = now;
        account.context().changePreferredAccountId(account.id, TdlibManager.SWITCH_REASON_USER_CLICK);
        close(0f, null);
      }
    } else if (viewId == R.id.btn_contacts) {
      openContacts();
    } else if (viewId == R.id.btn_calls) {
      openCallList();
    } else if (viewId == R.id.btn_reportBug) {
      if (Test.NEED_CLICK) {
        Test.onClick(context);
      }
    } else if (viewId == R.id.btn_savedMessages) {
      openSavedMessages();
    } else if (viewId == R.id.btn_addAccount) {
      Tdlib t = effectiveTdlib();
      if (t != null) {
        t.ui().addAccount(context, true, false);
      }
    } else if (viewId == R.id.btn_settings) {
      openSettings();
    } else if (viewId == R.id.btn_proxy) {
      Tdlib t = effectiveTdlib();
      if (t != null) {
        t.ui().openProxySettings(this, false);
      }
    } else if (viewId == R.id.btn_help) {
      Tdlib t = effectiveTdlib();
      if (t != null) {
        cancelSupportOpen();
        supportOpen = t.ui().openSupport(this);
      }
    } else if (viewId == R.id.btn_invite) {
      Tdlib t = effectiveTdlib();
      if (t != null) {
        t.cache().getInviteText(text -> {
          if (isVisible() && !isDestroyed() && text != null) {
            Intents.shareText(text.text);
          }
        });
      }
    } else if (viewId == R.id.btn_night) {
      ThemeManager.instance().toggleNightMode();
    } else if (viewId == R.id.btn_featureToggles) {
      Tdlib t = effectiveTdlib();
      if (t != null) {
        navigateTo(new FeatureToggles.Controller(context, t));
      }
    }
  }

  private void cancelSupportOpen () {
    if (supportOpen != null) {
      supportOpen.cancel();
      supportOpen = null;
    }
  }

  private void openChat (final Tdlib tdlib, final long chatId) {
    if (chatId == 0) {
      return;
    }
    tdlib.ui().openChat(this, chatId, null);
  }

  @Override
  public void onProxyConfigurationChanged (int proxyId, @Nullable TdApi.Proxy proxy, String description, boolean isCurrent, boolean isNewAdd) {
    if (!isCurrent) {
      return;
    }
    boolean newValue = proxyId != Settings.PROXY_ID_NONE;
    proxyItem.setSelected(newValue);
    if (proxyAvailable && adapter != null) {
      adapter.updateValuedSettingById(proxyItem.getId());
    }
  }

  @Override
  public void onProxyAvailabilityChanged (boolean isAvailable) {
    if (this.proxyAvailable != isAvailable) {
      this.proxyAvailable = isAvailable;
      rebuildMenuItems();
    }
  }

  @Override
  public void onProxyAdded (Settings.Proxy proxy, boolean isCurrent) { }

  private void setProxyEnabled (boolean value) {
    proxyItem.setSelected(value);
    if (proxyAvailable && adapter != null) {
      adapter.updateValuedSettingById(proxyItem.getId());
    }
  }

  /*private void openProxy () {
    if (proxy != null) {
      EditProxyController c = new EditProxyController(context, context.currentTdlib());
      c.setArguments(proxy);
      UI.navigateTo(c);
      close(0f);
    }
  }*/

  private void openSettings () {
    Tdlib t = effectiveTdlib();
    if (t != null) {
      navigateTo(new SettingsController(context, t));
    }
  }

  private void openContacts () {
    Tdlib t = effectiveTdlib();
    if (t == null) {
      return;
    }
    t.contacts().startSyncIfNeeded(context, true, () -> {
      PeopleController c = new PeopleController(context, t);
      c.setNeedSearch();
      navigateTo(c);
    });
  }

  private void openCallList () {
    Tdlib t = effectiveTdlib();
    if (t != null) {
      navigateTo(new CallListController(context, t));
    }
  }

  public boolean isVisible () {
    NavigationController nav = context.navigation();
    return nav != null && nav.getCurrentStackItem() == this;
  }

  public boolean isAnimating () {
    NavigationController nav = context.navigation();
    if (nav == null || !nav.isAnimating()) {
      return false;
    }
    return nav.getCurrentStackItem() == this || nav.getPreviousStackItem() == this;
  }

  public void open () {
    NavigationController nav = context.navigation();
    if (nav != null) {
      nav.openDrawer();
    }
  }

  public void close (float velocity, Runnable after) {
    NavigationController nav = context.navigation();
    if (nav != null && nav.getCurrentStackItem() == this) {
      this.pendingCloseRunnable = after;
      if (!nav.isAnimating()) {
        nav.navigateBack();
      }
    } else if (after != null) {
      after.run();
    }
  }

  @Override
  public void onFocus () {
    super.onFocus();
    if (contentView != null) {
      contentView.setFactorLocked(false);
    }
    checkSettingsClickBait();
    updateHeader();
    updateButtonsColor();
  }

  @Override
  public void onBlur () {
    super.onBlur();
    if (contentView != null) {
      contentView.setFactorLocked(true);
    }
    cancelSupportOpen();
  }

  @Override
  public void onCleanAfterHide () {
    super.onCleanAfterHide();
    isDraggingAccount = false;
    cancelSupportOpen();
    if (pendingCloseRunnable != null) {
      Runnable runnable = pendingCloseRunnable;
      pendingCloseRunnable = null;
      runnable.run();
    }
  }
}
