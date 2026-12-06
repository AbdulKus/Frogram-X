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
 * File created on 06/08/2015 at 19:53
 */
package org.thunderdog.challegram.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.Outline;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.base.SettingView;
import org.thunderdog.challegram.core.BiometricAuthentication;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.BackHeaderButton;
import org.thunderdog.challegram.navigation.DoubleHeaderView;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.support.RippleSupport;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.telegram.ChatPasscode;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibManager;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.unsorted.Passcode;
import org.thunderdog.challegram.util.StringList;
import org.thunderdog.challegram.widget.GlassStyle;
import org.thunderdog.challegram.widget.NoScrollTextView;
import org.thunderdog.challegram.widget.SeparatorView;
import org.thunderdog.challegram.widget.SettingsCardSurface;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.StringUtils;
import me.vkryl.core.collection.IntList;
import me.vkryl.core.lambda.RunnableInt;

public class PasscodeSetupController extends ViewController<PasscodeSetupController.Args> implements View.OnClickListener, Runnable {
  public static class Args {
    public final TdApi.Chat chat;
    public final ChatPasscode passcode;

    public Args (TdApi.Chat chat, ChatPasscode passcode) {
      this.chat = chat;
      this.passcode = passcode;
    }
  }

  private ScrollView contentView;
  private LinearLayout autoLockWrap;

  private SettingView passcodeView;
  private SettingView changeView;
  private @Nullable SettingView autoLockView;
  private SettingView visibilityView;
  private @Nullable SeparatorView visibilitySeparator;
  private @Nullable SettingView screenshotView, notificationsView, notificationActionsView;
  private SettingView biometricsView;
  private SeparatorView biometricsSeparator;
  private LinearLayout biometricsCard;

  public PasscodeSetupController (Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override protected boolean usesGlassPageHeader () { return true; }

  private LinearLayout newCardContainer (Context context, int topMargin) {
    LinearLayout card = new LinearLayout(context);
    card.setOrientation(LinearLayout.VERTICAL);
    card.setBackground(SettingsCardSurface.newCardDrawable());
    card.setClipToOutline(true);
    card.setOutlineProvider(new ViewOutlineProvider() {
      @Override public void getOutline (View view, Outline outline) {
        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Screen.dp(GlassStyle.RADIUS_DP));
      }
    });
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    int side = Screen.dp(GlassStyle.SIDE_DP);
    params.setMargins(side, topMargin, side, 0);
    card.setLayoutParams(params);
    addThemeInvalidateListener(card);
    return card;
  }

  private void styleCardRow (SettingView row) {
    RippleSupport.setTransparentSelector(row);
  }

  @Override
  public CharSequence getName () {
    return Lang.getString(R.string.PasscodeTitle);
  }

  @Override
  public int getId () {
    return R.id.controller_passcodeSetup;
  }

  private static TextView newDescription (ViewController<?> context) {
    TextView textView = new NoScrollTextView(context.context());
    textView.setGravity(Lang.gravity() | Gravity.CENTER_VERTICAL);
    int side = Screen.dp(GlassStyle.SIDE_DP + 16f);
    textView.setPadding(side, Screen.dp(10f), side, Screen.dp(14f));
    textView.setTypeface(Fonts.getRobotoRegular());
    textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
    textView.setTextColor(Theme.textDecent2Color());
    context.addThemeTextColorListener(textView, ColorId.background_textLight);
    return textView;
  }

  private void checkItemsAvailability () {
    boolean isAvailable = getPasscodeMode() != Passcode.MODE_BIOMETRICS && BiometricAuthentication.isAvailable();
    biometricsSeparator.setVisibility(isAvailable ? View.VISIBLE : View.GONE);
    biometricsView.setVisibility(isAvailable ? View.VISIBLE : View.GONE);
    boolean canChangeVisibility = getPasscodeMode() != Passcode.MODE_BIOMETRICS;
    visibilityView.setVisibility(canChangeVisibility ? View.VISIBLE : View.GONE);
    if (visibilitySeparator != null) {
      visibilitySeparator.setVisibility(canChangeVisibility ? View.VISIBLE : View.GONE);
    }
    if (specificChat != null && biometricsCard != null) {
      biometricsCard.setVisibility(isAvailable || canChangeVisibility ? View.VISIBLE : View.GONE);
    }
  }

  private TdApi.Chat specificChat;
  private ChatPasscode chatPasscode;

  @Override
  public void setArguments (Args args) {
    super.setArguments(args);
    this.specificChat = args.chat;
    this.chatPasscode = args.passcode;
  }

  private DoubleHeaderView headerCell;
  private LinearLayout settingsList;

  @Override
  public View getCustomHeaderCell () {
    return headerCell;
  }

  @Override
  protected View onCreateView (Context context) {
    if (specificChat != null) {
      headerCell = new DoubleHeaderView(context);
      headerCell.setThemedTextColor(this);
      headerCell.initWithMargin(Screen.dp(49f), true);
      headerCell.setTitle(getName());
      headerCell.setSubtitle(Lang.getStringBold(R.string.SecretChatWithUser, tdlib.chatTitle(specificChat)));
    }

    contentView = new ScrollView(context);
    contentView.setClipToPadding(false);
    contentView.setClipChildren(false);

    settingsList = new LinearLayout(context);
    settingsList.setOrientation(LinearLayout.VERTICAL);
    settingsList.setClipToPadding(false);
    settingsList.setClipChildren(false);
    settingsList.setPadding(0, Screen.dp(GlassStyle.PAGE_CLEARANCE_DP), 0, Screen.dp(16f));

    LinearLayout mainCard = newCardContainer(context, 0);

    passcodeView = new SettingView(context, tdlib);
    passcodeView.setId(R.id.btn_passcode);
    passcodeView.setType(SettingView.TYPE_RADIO);
    passcodeView.getToggler().setRadioEnabled(isPasscodeEnabled(), false);
    passcodeView.setName(R.string.PasscodeItem);
    passcodeView.setOnClickListener(this);
    passcodeView.addThemeListeners(this);
    styleCardRow(passcodeView);
    mainCard.addView(passcodeView);

    SeparatorView view = SeparatorView.simpleSeparator(context, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(1f)), true);
    addThemeInvalidateListener(view);
    mainCard.addView(view);

    changeView = new SettingView(context, tdlib);
    changeView.setId(R.id.btn_passcode_change);
    changeView.setType(SettingView.TYPE_SETTING);
    changeView.setName(R.string.ChangePasscode);
    changeView.setOnClickListener(this);
    changeView.addThemeListeners(this);
    styleCardRow(changeView);
    mainCard.addView(changeView);

    settingsList.addView(mainCard);

    TextView textView;
    textView = newDescription(this);
    if (specificChat != null) {
      textView.setText(Lang.getStringBold(R.string.SecretPasscodeInfo, tdlib.chatTitle(specificChat)));
    } else {
      textView.setText(Lang.getString(R.string.ChangePasscodeInfo));
    }
    settingsList.addView(textView);

    // Autolock wrap

    autoLockWrap = new LinearLayout(context);
    autoLockWrap.setOrientation(LinearLayout.VERTICAL);
    autoLockWrap.setClipToPadding(false);
    autoLockWrap.setClipChildren(false);

    biometricsCard = newCardContainer(context, 0);

    // Biometrics

    boolean biometricsEnabled = needUnlockWithBiometrics();
    biometricsView = new SettingView(context, tdlib);
    biometricsView.setId(R.id.btn_biometrics);
    biometricsView.setType(SettingView.TYPE_INFO_COMPACT);
    biometricsView.addToggler();
    biometricsView.setSwapDataAndName();
    biometricsView.setName(BiometricAuthentication.ONLY_FINGERPRINT ?
      R.string.passcode_fingerprint :
      R.string.passcode_biometrics
    );
    biometricsView.getToggler().setRadioEnabled(biometricsEnabled, false);
    biometricsView.setData(Lang.getMarkdownString(this, useStrongBiometrics(biometricsEnabled) ? R.string.BiometricsStrong : R.string.BiometricsWeak));
    biometricsView.setOnClickListener(this);
    biometricsView.addThemeListeners(this);
    styleCardRow(biometricsView);
    biometricsCard.addView(biometricsView);

    biometricsSeparator = SeparatorView.simpleSeparator(context, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(1f)), true);
    addThemeInvalidateListener(biometricsSeparator);
    biometricsCard.addView(biometricsSeparator);

    // Visibility

    visibilityView = new SettingView(context, tdlib);
    visibilityView.setId(R.id.btn_pattern);
    visibilityView.setType(SettingView.TYPE_RADIO);
    visibilityView.setName(R.string.passcode_passcodeInvisibility);
    visibilityView.getToggler().setRadioEnabled(!isPasscodeVisible(), false);
    visibilityView.setOnClickListener(this);
    visibilityView.addThemeListeners(this);
    styleCardRow(visibilityView);
    biometricsCard.addView(visibilityView);

    if (specificChat == null) {
      visibilitySeparator = SeparatorView.simpleSeparator(context, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(1f)), true);
      addThemeInvalidateListener(visibilitySeparator);
      biometricsCard.addView(visibilitySeparator);

      // Autolock

      autoLockView = new SettingView(context, tdlib);
      autoLockView.setId(R.id.btn_passcode_auto);
      autoLockView.setType(SettingView.TYPE_INFO);
      autoLockView.setSwapDataAndName();
      autoLockView.setName(R.string.AutoLock);
      updateAutoLockInfo();
      autoLockView.setOnClickListener(this);
      autoLockView.addThemeListeners(this);
      styleCardRow(autoLockView);
      biometricsCard.addView(autoLockView);

      autoLockWrap.addView(biometricsCard);

      textView = newDescription(this);
      textView.setText(Lang.getString(R.string.passcode_auto_hint));
      autoLockWrap.addView(textView);

      LinearLayout notificationsCard = newCardContainer(context, 0);

      notificationsView = new SettingView(context, tdlib);
      notificationsView.setId(R.id.btn_notificationContent);
      notificationsView.setType(SettingView.TYPE_RADIO);
      notificationsView.setName(R.string.AllowNotifications);
      notificationsView.getToggler().setRadioEnabled(Passcode.instance().displayNotifications(), false);
      notificationsView.setOnClickListener(this);
      notificationsView.addThemeListeners(this);
      styleCardRow(notificationsView);
      notificationsCard.addView(notificationsView);

      SeparatorView notificationsSeparator = SeparatorView.simpleSeparator(context, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(1f)), true);
      addThemeInvalidateListener(notificationsSeparator);
      notificationsCard.addView(notificationsSeparator);

      notificationActionsView = new SettingView(context, tdlib);
      notificationActionsView.setId(R.id.btn_passcodeNotificationActions);
      notificationActionsView.setType(SettingView.TYPE_RADIO);
      notificationActionsView.setName(R.string.PasscodeNotificationActions);
      notificationActionsView.getToggler().setRadioEnabled(Passcode.instance().allowNotificationActions(), false);
      notificationActionsView.setOnClickListener(this);
      notificationActionsView.addThemeListeners(this);
      styleCardRow(notificationActionsView);
      notificationsCard.addView(notificationActionsView);

      autoLockWrap.addView(notificationsCard);

      textView = newDescription(this);
      textView.setText(Lang.getString(R.string.PasscodeNotificationsInfo));
      autoLockWrap.addView(textView);

      LinearLayout screenshotCard = newCardContainer(context, 0);

      screenshotView = new SettingView(context, tdlib);
      screenshotView.setId(R.id.btn_screenCapture);
      screenshotView.setType(SettingView.TYPE_RADIO);
      screenshotView.setName(R.string.ScreenCapture);
      screenshotView.getToggler().setRadioEnabled(Passcode.instance().allowScreenshots(), false);
      screenshotView.setOnClickListener(this);
      screenshotView.addThemeListeners(this);
      styleCardRow(screenshotView);
      screenshotCard.addView(screenshotView);

      autoLockWrap.addView(screenshotCard);

      textView = newDescription(this);
      textView.setText(Lang.getString(R.string.ScreenCaptureInfo));
      autoLockWrap.addView(textView);
    } else {
      autoLockWrap.addView(biometricsCard);
    }

    // Setup

    checkItemsAvailability();

    updateEnabledStatus(false);

    settingsList.addView(autoLockWrap);
    contentView.addView(settingsList);

    FrameLayoutFix wrapper = new FrameLayoutFix(context);
    ViewSupport.setThemedBackground(wrapper, ColorId.background, this);
    contentView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    wrapper.addView(contentView);

    return wrapper;
  }

  private void updateAutolockVisibility (boolean animated) {
    boolean isEnabled = isPasscodeEnabled();

    if (!animated) {
      checkItemsAvailability();
      autoLockWrap.setAlpha(1f);
      autoLockWrap.setVisibility(isEnabled ? View.VISIBLE : View.GONE);
      return;
    }

    if (isEnabled) {
      checkItemsAvailability();
      autoLockWrap.setAlpha(0f);
      autoLockWrap.setVisibility(View.VISIBLE);
    }

    Views.animateAlpha(autoLockWrap, isEnabled ? 1f : 0f, 150l, AnimatorUtils.DECELERATE_INTERPOLATOR, isEnabled ? null : new AnimatorListenerAdapter() {
      @Override
      public void onAnimationEnd (Animator animation) {
        autoLockWrap.setVisibility(View.INVISIBLE);
      }
    });
  }

  private void updateAutoLockInfo () {
    if (autoLockView != null) {
      if (autoLockOptions == null) {
        autoLockOptions = Passcode.instance().getAutolockModeNames();
      }
      autoLockView.setData(autoLockOptions[Passcode.instance().getAutolockMode()]);
    }
  }

  private boolean lastEnabledStatus;

  public void updateEnabledStatus (boolean animated) {
    lastEnabledStatus = isPasscodeEnabled();
    passcodeView.getToggler().setRadioEnabled(lastEnabledStatus, animated);
    if (animated) {
      changeView.setEnabledAnimated(lastEnabledStatus);
    } else {
      changeView.setEnabled(lastEnabledStatus);
    }
    updateAutolockVisibility(animated);
  }

  private boolean removedPasscodeItem;

  @Override
  public void onFocus () {
    super.onFocus();
    if (specificChat != null) {
      chatPasscode = tdlib.chatPasscode(specificChat);
    }
    boolean biometricsEnabled = needUnlockWithBiometrics();
    biometricsView.getToggler().setRadioEnabled(biometricsEnabled, biometricsView.getVisibility() == View.VISIBLE && isFocused());
    biometricsView.setData(Lang.getMarkdownString(this, useStrongBiometrics(biometricsEnabled) ? R.string.BiometricsStrong : R.string.BiometricsWeak));
    if (notificationsView != null) {
      notificationsView.getToggler().setRadioEnabled(Passcode.instance().displayNotifications(), isFocused());
    }
    if (notificationActionsView != null) {
      notificationActionsView.getToggler().setRadioEnabled(Passcode.instance().allowNotificationActions(), isFocused());
    }
    if (!removedPasscodeItem && isAttachedToNavigationController()) {
      removedPasscodeItem = true;
      if (isPasscodeEnabled()) {
        int index = stackSize() - 2;
        ViewController<?> c = stackItemAt(index);
        if (c instanceof PasscodeController) {
          destroyStackItemAt(index);
        }
      }
    }
    if (lastEnabledStatus != isPasscodeEnabled()) {
      UI.post(this, 150l);
    }
  }

  @Override
  public void run () {
    updateEnabledStatus(true);
  }

  @Override
  public void onPrepareToShow () {
    super.onPrepareToShow();
    checkItemsAvailability();
  }

  private void showPasscodeOptions (View v) {
    showPasscodeOptions(this, v, null, mode -> {
      PasscodeController c = new PasscodeController(context, tdlib);
      if (specificChat != null) {
        c.setArguments(new PasscodeController.Args(specificChat, chatPasscode, null));
      }
      c.setPasscodeMode(PasscodeController.MODE_SETUP);
      c.forceMode(mode);
      navigateTo(c);
    });
  }

  public void showPasscodeOptions (ViewController<?> context, View v, CharSequence info, RunnableInt callback) {
    boolean biometricsAvailable = BiometricAuthentication.isAvailable();
    int size = biometricsAvailable ? 5 : 4;
    IntList ids = new IntList(size);
    StringList strings = new StringList(size);
    IntList icons = new IntList(size);

    ids.append(R.id.btn_passcodeType_pin);
    strings.append(R.string.PasscodePIN);
    icons.append(R.drawable.vkryl_baseline_lock_pin_24);

    ids.append(R.id.btn_passcodeType_password);
    strings.append(R.string.login_Password);
    icons.append(R.drawable.mrgrigri_baseline_textbox_password_24);

    ids.append(R.id.btn_passcodeType_pattern);
    strings.append(R.string.PasscodePattern);
    icons.append(R.drawable.itsspelledhaley_baseline_lock_pattern_24);

    ids.append(R.id.btn_passcodeType_gesture);
    strings.append(R.string.PasscodeGesture);
    icons.append(R.drawable.baseline_gesture_24);

    if (biometricsAvailable) {
      ids.append(R.id.btn_passcodeType_biometrics);
      strings.append(BiometricAuthentication.ONLY_FINGERPRINT ? R.string.PasscodeFingerprint : R.string.PasscodeBiometrics);
      icons.append(R.drawable.baseline_fingerprint_24);
    }

    context.showOptions(info, ids.get(), strings.get(), null, icons.get(), (itemView, id) -> {
      int mode;
      if (id == R.id.btn_passcodeType_pin) {
        mode = Passcode.MODE_PINCODE;
      } else if (id == R.id.btn_passcodeType_password) {
        mode = Passcode.MODE_PASSWORD;
      } else if (id == R.id.btn_passcodeType_pattern) {
        mode = Passcode.MODE_PATTERN;
      } else if (id == R.id.btn_passcodeType_gesture) {
        mode = Passcode.MODE_GESTURE;
      } else if (id == R.id.btn_passcodeType_biometrics) {
        mode = Passcode.MODE_BIOMETRICS;
      } else {
        mode = 0;
      }
      if (mode == 0) {
        return true;
      }
      if (mode == Passcode.MODE_BIOMETRICS && (!BiometricAuthentication.isAvailable() || BiometricAuthentication.isMissingEnrolledData(useStrongBiometrics(false)))) {
        @StringRes int errorRes = BiometricAuthentication.ONLY_FINGERPRINT ? R.string.fingerprint_hint3 : R.string.biometrics_hint3;
        context.context().tooltipManager().builder(v).icon(R.drawable.baseline_error_24).show(tdlib, errorRes).hideDelayed();
        return true;
      }
      callback.runWithInt(mode);
      return true;
    });
  }

  @Override
  public void onClick (View v) {
    final int viewId = v.getId();
    if (viewId == R.id.btn_passcode) {
      boolean enabled = !isPasscodeEnabled();

      if (enabled) {
        showPasscodeOptions(v);
      } else {
        disablePasscode();
        updateEnabledStatus(true);
      }
    } else if (viewId == R.id.btn_passcode_change) {
      if (isPasscodeEnabled()) {
        showPasscodeOptions(v);
      }
    } else if (viewId == R.id.btn_biometrics) {
      if (biometricsView.getToggler().isEnabled()) {
        biometricsView.toggleRadio();
        biometricsView.setData(Lang.getMarkdownString(this, useStrongBiometrics(false) ? R.string.BiometricsStrong : R.string.BiometricsWeak));
        disableUnlockByBiometrics();
      } else if (!BiometricAuthentication.isAvailable() || BiometricAuthentication.isMissingEnrolledData(useStrongBiometrics(false))) {
        int errorRes = BiometricAuthentication.ONLY_FINGERPRINT ? R.string.fingerprint_hint3 : R.string.biometrics_hint3;
        context.tooltipManager().builder(v).icon(R.drawable.baseline_error_24).show(tdlib, errorRes).hideDelayed();
      } else {
        PasscodeController c = new PasscodeController(context, tdlib);
        if (specificChat != null) {
          c.setArguments(new PasscodeController.Args(specificChat, chatPasscode, null));
        }
        c.setPasscodeMode(PasscodeController.MODE_SETUP);
        c.setInBiometricsSetup();
        navigateTo(c);
      }
    } else if (viewId == R.id.btn_pattern) {
      setPasscodeVisible(!visibilityView.toggleRadio());
    } else if (viewId == R.id.btn_notificationContent) {
      if (notificationsView != null) {
        Passcode.instance().setDisplayNotifications(notificationsView.toggleRadio());
        TdlibManager.instance().onUpdateAllNotifications();
      }
    } else if (viewId == R.id.btn_passcodeNotificationActions) {
      if (notificationActionsView != null) {
        Passcode.instance().setAllowNotificationActions(notificationActionsView.toggleRadio());
        TdlibManager.instance().onUpdateAllNotifications();
      }
    } else if (viewId == R.id.btn_screenCapture) {
      if (screenshotView != null) {
        Passcode.instance().setAllowScreenshots(screenshotView.toggleRadio());
        UI.checkDisallowScreenshots();
      }
    } else if (viewId == R.id.btn_passcode_auto) {
      showAutoLockOptions();
    }
  }

  private String[] autoLockOptions;

  private void showAutoLockOptions () {
    if (autoLockOptions == null) {
      autoLockOptions = Passcode.instance().getAutolockModeNames();
    }
    IntList ids = new IntList(autoLockOptions.length);
    for (int i = 0; i < autoLockOptions.length; i++) {
      ids.append(i);
    }
    showOptions(ids.get(), autoLockOptions, (itemView, id) -> {
      if (!isDestroyed()) {
        Passcode.instance().setAutolockMode(id);
        updateAutoLockInfo();
      }
      return true;
    });
  }

  @Override
  protected int getBackButton () {
    return BackHeaderButton.TYPE_BACK;
  }

  @Override
  public View getViewForApplyingOffsets () {
    return contentView;
  }

  // Settings

  private int getPasscodeMode () {
    if (specificChat != null) {
      return chatPasscode != null ? chatPasscode.mode : Passcode.MODE_NONE;
    } else {
      return Passcode.instance().getMode();
    }
  }

  private boolean isPasscodeEnabled () {
    if (specificChat != null) {
      return chatPasscode != null && chatPasscode.mode != Passcode.MODE_NONE;
    } else {
      return Passcode.instance().isEnabled();
    }
  }

  private boolean needUnlockWithBiometrics () {
    if (specificChat != null) {
      return chatPasscode != null && !StringUtils.isEmpty(chatPasscode.biometricsHash);
    } else {
      return Passcode.instance().needUnlockWithBiometrics();
    }
  }

  private boolean useStrongBiometrics (boolean biometricsEnabled) {
    if (biometricsEnabled) {
      if (specificChat != null) {
        return chatPasscode != null && chatPasscode.requireStrongBiometrics();
      } else {
        return Passcode.instance().useStrongBiometrics();
      }
    } else {
      return BiometricAuthentication.isStrongAvailable(false);
    }
  }

  private boolean isPasscodeVisible () {
    if (specificChat != null) {
      return chatPasscode == null || chatPasscode.isVisible();
    } else {
      return Passcode.instance().isVisible();
    }
  }

  private void disablePasscode () {
    if (specificChat != null) {
      chatPasscode = null;
      tdlib.setPasscode(specificChat, null);
    } else {
      Passcode.instance().disable();
    }
  }

  private void disableUnlockByBiometrics () {
    if (specificChat != null) {
      if (chatPasscode != null) {
        chatPasscode.biometricsHash = null;
        tdlib.setPasscode(specificChat, chatPasscode);
      }
    } else {
      Passcode.instance().disableUnlockByBiometrics();
    }
  }

  private void setPasscodeVisible (boolean isVisible) {
    if (specificChat != null) {
      if (chatPasscode != null) {
        chatPasscode.setIsVisible(isVisible);
        tdlib.setPasscode(specificChat, chatPasscode);
      }
    } else {
      Passcode.instance().setVisible(isVisible);
    }
  }

  private static void updateRtl (ViewGroup viewGroup) {
    if (viewGroup != null) {
      int childCount = viewGroup.getChildCount();
      for (int i = 0; i < childCount; i++) {
        View view = viewGroup.getChildAt(i);
        if (view instanceof TextView) {
          ((TextView) view).setGravity(Lang.gravity() | Gravity.CENTER_VERTICAL);
        } else if (view instanceof SettingView) {
          ((SettingView) view).checkRtl(true);
          view.invalidate();
        } else if (view instanceof ViewGroup) {
          updateRtl((ViewGroup) view);
        }
      }
    }
  }

  @Override
  protected void handleLanguageDirectionChange () {
    super.handleLanguageDirectionChange();
    updateRtl(settingsList);
    updateRtl(autoLockWrap);
  }
}
