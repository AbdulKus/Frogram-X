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
 * File created on 16/12/2016
 */
package org.thunderdog.challegram.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.BuildConfig;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.MainActivity;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.config.Config;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.HeaderView;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.support.RippleSupport;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.telegram.ConnectionListener;
import org.thunderdog.challegram.telegram.ConnectionState;
import org.thunderdog.challegram.telegram.GlobalAccountListener;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibContext;
import org.thunderdog.challegram.telegram.TdlibManager;
import org.thunderdog.challegram.telegram.TdlibOptionListener;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.ColorState;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeManager;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Intents;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Strings;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.tool.Views;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.util.StringList;
import org.thunderdog.challegram.widget.GlassStyle;
import org.thunderdog.challegram.widget.NoScrollTextView;
import org.thunderdog.challegram.widget.PopupLayout;
import org.thunderdog.challegram.widget.ProgressComponent;
import org.thunderdog.challegram.widget.SettingsCardSurface;

import java.util.ArrayList;
import java.util.List;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.util.SingleViewProvider;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.StringUtils;
import me.vkryl.core.collection.IntList;
import me.vkryl.core.lambda.CancellableRunnable;
import me.vkryl.core.lambda.RunnableBool;

public class IntroController extends ViewController<Void> implements View.OnClickListener, View.OnLongClickListener, TdlibOptionListener, ConnectionListener, GlobalAccountListener {
  public IntroController (Context context) {
    super(context, null);
  }

  @Override
  public int getId () {
    return R.id.controller_intro;
  }

  @Override
  public boolean isUnauthorized () {
    return true;
  }

  @Override
  protected boolean usePopupMode () {
    return true;
  }

  @Override
  protected boolean useDropShadow () {
    return false;
  }

  @Override
  public boolean preventRootInteractions () {
    return true;
  }

  @Override
  public boolean needPassBackPressToActivity (boolean fromTop) {
    return true;
  }

  @Override
  public boolean supportsBottomInset () {
    return true;
  }

  @Override
  protected int getPopupRestoreColor () {
    return Theme.getColor(ColorId.background);
  }

  public static boolean isIntroAttemptedButFailed () {
    return false;
  }

  // Common stuff

  private static final long BAD_CONNECTION_TIMEOUT = 4000;
  private static final long HELP_TIMEOUT = 12000;

  private @Nullable PopupLayout showBadConnectionPopup (@NonNull LanguageRequest request) {
    IntList ids = new IntList(2);
    IntList icons = new IntList(2);
    StringList strings = new StringList(2);

    TdApi.LanguagePackInfo languagePackInfo = request.language.packInfo;

    ids.append(R.id.btn_proxy);
    strings.append(Lang.getString(languagePackInfo, Settings.instance().hasProxyConfiguration() ? R.string.ProxySettings : R.string.ProxyAdd));
    icons.append(R.drawable.baseline_security_24);

    ids.append(R.id.btn_help);
    strings.append(Lang.getString(languagePackInfo, R.string.Help));
    icons.append(R.drawable.baseline_help_24);

    long timeout = getTdlib().calculateConnectionTimeoutMs(HELP_TIMEOUT);

    CharSequence info = Strings.buildMarkdown(new TdlibContext(context, getTdlib()), Lang.getString(languagePackInfo, R.string.LoginErrorLongConnecting), null);
    PopupLayout popupLayout = showOptions(info, ids.get(), strings.get(), null, icons.get(), (itemView, id) -> {
      if (id == R.id.btn_done) {
        // nothing to do
      } else if (id == R.id.btn_help) {
        TdApi.NetworkType networkType = getTdlib().networkType();
        String networkTypeStr;
        if (networkType != null) {
          switch (networkType.getConstructor()) {
            case TdApi.NetworkTypeMobile.CONSTRUCTOR:
              networkTypeStr = "Mobile";
              break;
            case TdApi.NetworkTypeMobileRoaming.CONSTRUCTOR:
              networkTypeStr = "Roaming";
              break;
            case TdApi.NetworkTypeOther.CONSTRUCTOR:
              networkTypeStr = "Other";
              break;
            case TdApi.NetworkTypeWiFi.CONSTRUCTOR:
              networkTypeStr = "Wifi";
              break;
            case TdApi.NetworkTypeNone.CONSTRUCTOR:
            default:
              networkTypeStr = "None";
              break;
          }
        } else {
          networkTypeStr = "Unknown";
        }
        if (getTdlib().isConnected()) {
          networkTypeStr = networkTypeStr + ", " + Lang.getString(languagePackInfo, R.string.Connected);
        }
        String text = Lang.getString(languagePackInfo,
          R.string.email_LoginTooLong_text,
          BuildConfig.VERSION_NAME,
          languagePackInfo.id,
          Lang.getDuration((int) (getTdlib().timeSinceFirstConnectionAttemptMs() / 1000l)) + " (" + networkTypeStr + ")",
          TdlibManager.getSystemLanguageCode(),
          TdlibManager.getSystemVersion()
        );
        Intents.sendEmail(Lang.getStringSecure(R.string.email_SmsHelp), Lang.getString(languagePackInfo, R.string.email_LoginTooLong_subject), text, Lang.getString(languagePackInfo, R.string.HelpEmailError));
      } else if (id == R.id.btn_proxy) {
        getTdlib().ui().openProxySettings(new TdlibContext(context, getTdlib()), true);
      }
      return true;
    });
    if (popupLayout != null) {
      if (timeout > 0) {
        View view = popupLayout.getBoundView().findViewById(R.id.btn_help);
        if (view != null) {
          view.setVisibility(View.GONE);
          getTdlib().ui().postDelayed(() -> {
            if (!isDestroyed()) {
              view.setVisibility(View.VISIBLE);
            }
          }, timeout);
        }
      }
      popupLayout.setDisableCancelOnTouchDown(true);
      popupLayout.setBackListener((fromTop, commit) -> {
        if (loginRequest == request) {
          if (commit) {
            cancelLoginRequest();
          }
        }
        return false;
      });
    }
    return popupLayout;
  }

  private boolean needMissingNetworkPopup () {
    return !isDestroyed() && getTdlib().isWaitingForNetwork();
  }

  private @Nullable PopupLayout showMissingNetworkPopup (@NonNull LanguageRequest request) {
    TdApi.LanguagePackInfo languagePackInfo = request.language.packInfo;

    boolean airplane = U.isAirplaneModeOn();
    IntList ids = new IntList(1);
    IntList icons = new IntList(1);
    StringList strings = new StringList(1);
    CharSequence msg = Strings.buildMarkdown(new TdlibContext(context, getTdlib()), Lang.getString(languagePackInfo, airplane ? R.string.LoginErrorAirplane : R.string.LoginErrorOffline), null);
    ids.append(R.id.btn_settings);
    strings.append(Lang.getString(languagePackInfo, R.string.Settings));
    icons.append(R.drawable.baseline_settings_24);
    PopupLayout popupLayout = showOptions(msg, ids.get(), strings.get(), null, icons.get(), (itemView, id) -> {
      if (id == R.id.btn_settings) {
        if (U.isAirplaneModeOn()) {
          Intents.openAirplaneSettings();
        } else {
          Intents.openWirelessSettings();
        }
      }
      return true;
    });
    if (popupLayout != null) {
      popupLayout.setDisableCancelOnTouchDown(true);
      popupLayout.setBackListener((fromTop, commit) -> {
        if (loginRequest == request) {
          if (commit) {
            cancelLoginRequest();
          }
        }
        return false;
      });
    }
    return popupLayout;
  }

  @Override
  public void onConnectionStateChanged (int newState, int oldState) {
    if (newState != oldState && (oldState == ConnectionState.WAITING_FOR_NETWORK || newState == ConnectionState.WAITING_FOR_NETWORK)) {
      getTdlib().ui().post(() -> {
        if (!isDestroyed()) {
          performRequest(loginRequest);
        }
      });
    }
  }

  // Language Stuff

  private static class LanguageState {
    public static final int NOT_LOADED = 0;
    public static final int LOADED_INTRO = 1;
    public static final int LOADED = 2;

    public final TdApi.LanguagePackInfo packInfo;
    private int loadState;

    public String getId () {
      return packInfo.id;
    }

    private Tdlib isLoading, isLoadingIntro;
    private List<RunnableBool> onLoad;
    private List<Runnable> onIntroLoad;

    public LanguageState (@NonNull TdApi.LanguagePackInfo packInfo, int loadState) {
      this.packInfo = packInfo;
      this.loadState = loadState;
    }

    public boolean isFullyLoaded () {
      return loadState == LOADED;
    }

    public boolean isIntroLoaded () {
      return loadState == LOADED || loadState == LOADED_INTRO;
    }

    @Override
    public boolean equals (@Nullable Object obj) {
      return obj instanceof LanguageState && ((LanguageState) obj).getId().equals(this.getId());
    }

    public void loadIntro (Tdlib tdlib) {
      if (isLoading != tdlib && isLoadingIntro != tdlib && !isIntroLoaded()) {
        isLoadingIntro = tdlib;
        String[] keys = Lang.getKeys(getStringResources());
        tdlib.getStrings(packInfo, keys, strings -> {
          boolean ok = strings != null;
          if (!ok) {
            Log.e("Failed to load intro strings");
          }
          tdlib.ui().post(() -> {
            if (this.isLoadingIntro == tdlib || ok) {
              if (this.isLoadingIntro == tdlib)
                this.isLoadingIntro = null;
              if (ok)
                onIntroLoaded();
            }
          });
        });
      }
    }

    public void load (Tdlib tdlib) {
      if (isLoading != tdlib && !isFullyLoaded()) {
        isLoading = tdlib;
        tdlib.syncLanguage(packInfo, ok -> {
          if (!ok)
            Log.e("Failed to load language from intro");
          tdlib.ui().post(() -> {
            if (this.isLoading == tdlib || ok) {
              if (this.isLoading == tdlib)
                this.isLoading = null;
              if (ok)
                onIntroLoaded();
              onFullLoad(ok);
            }
          });
        });
      }
    }

    public void addOnLoadListener (@NonNull RunnableBool runnable) {
      if (isFullyLoaded()) {
        runnable.runWithBool(true);
      } else {
        if (this.onLoad == null)
          this.onLoad = new ArrayList<>();
        this.onLoad.add(runnable);
      }
    }

    public void addOnIntroLoadListener (@NonNull Runnable runnable) {
      if (isIntroLoaded()) {
        runnable.run();
      } else {
        if (this.onIntroLoad == null)
          this.onIntroLoad = new ArrayList<>();
        if (!this.onIntroLoad.contains(runnable)) {
          this.onIntroLoad.add(runnable);
        }
      }
    }

    private void onIntroLoaded () {
      if (loadState == NOT_LOADED)
        loadState = LOADED_INTRO;
      List<Runnable> onIntroLoad = this.onIntroLoad;
      this.onIntroLoad = null;
      if (onIntroLoad != null) {
        for (Runnable runnable : onIntroLoad) {
          runnable.run();
        }
      }
    }

    private void onFullLoad (boolean success) {
      if (success && loadState != LOADED)
        loadState = LOADED;
      List<RunnableBool> onLoad = this.onLoad;
      this.onLoad = null;
      if (onLoad != null) {
        for (RunnableBool runnable : onLoad) {
          runnable.runWithBool(success);
        }
      }
    }
  }

  private static class LanguageRequest {
    public final LanguageState language;
    public boolean languageRequested;

    private boolean isCancelled;
    private @Nullable PopupLayout popupLayout;
    private @Nullable CancellableRunnable connectionWarning;

    public boolean needRetryOnFocus;

    public LanguageRequest (LanguageState language) {
      this.language = language;
    }

    public void clearPopup () {
      setPopup(null, 0);
    }

    public void setPopup (@Nullable PopupLayout popupLayout, int windowType) {
      if (this.popupLayout != null && !this.popupLayout.isWindowHidden()) {
        this.popupLayout.hideWindow(UI.getContext(this.popupLayout.getContext()).getActivityState() == UI.State.RESUMED);
      }
      this.popupLayout = popupLayout;
      if (popupLayout != null) {
        popupLayout.getBoundView().setTag(new PopupTemporaryData(this, windowType));
      }
    }

    private PopupTemporaryData getPopupTemporaryData () {
      return popupLayout != null && !popupLayout.isWindowHidden() && popupLayout.getBoundView() != null && popupLayout.getBoundView().getTag() instanceof PopupTemporaryData ? (PopupTemporaryData) popupLayout.getBoundView().getTag() : null;
    }

    public boolean isDisplayingPopup (int windowType) {
      PopupTemporaryData data = getPopupTemporaryData();
      return data != null && data.windowType == windowType;
    }

    public void setConnectionWarning (CancellableRunnable runnable) {
      if (this.connectionWarning != null)
        this.connectionWarning.cancel();
      this.connectionWarning = runnable;
    }

    public void cancel () {
      if (!isCancelled) {
        this.isCancelled = true;
        clearPopup();
        setConnectionWarning(null);
        needRetryOnFocus = false;
      }
    }
  }

  private LanguageRequest loginRequest;
  private boolean ignoreLanguagePackEvents;

  private void cancelLoginRequest () {
    if (this.loginRequest != null) {
      this.loginRequest.cancel();
      this.loginRequest = null;
      checkInProgress();
    }
  }

  private void requestLogin (boolean useFallbackLanguage) {
    LanguageState language = useFallbackLanguage ? fallbackLanguage : displayLanguage;
    if (this.loginRequest != null && this.loginRequest.language.equals(language))
      return;
    cancelLoginRequest();
    performRequest(new LanguageRequest(language));
  }

  private static class PopupTemporaryData {
    public final LanguageRequest request;
    public final int windowType;

    public PopupTemporaryData (LanguageRequest request, int windowType) {
      this.request = request;
      this.windowType = windowType;
    }
  }

  private static final int WINDOW_TYPE_NETWORK_MISSING = 0;
  private static final int WINDOW_TYPE_NETWORK_BAD = 1;

  private void performRequest (LanguageRequest request) {
    if (request == null || request.isCancelled)
      return;

    this.loginRequest = request;

    request.setConnectionWarning(null);
    request.needRetryOnFocus = false;

    boolean needMissingNetworkPopup = needMissingNetworkPopup();
    if (needMissingNetworkPopup) {
      if (request.isDisplayingPopup(WINDOW_TYPE_NETWORK_MISSING)) {
        return;
      }
      PopupLayout missingNetworkPopup = showMissingNetworkPopup(request);
      if (missingNetworkPopup != null) {
        checkInProgress();
        request.setPopup(missingNetworkPopup, WINDOW_TYPE_NETWORK_MISSING);
      } else {
        request.needRetryOnFocus = true;
        request.clearPopup();
      }
      return;
    }

    if (!request.language.isFullyLoaded()) {
      if (!request.isDisplayingPopup(WINDOW_TYPE_NETWORK_BAD)) {
        request.clearPopup();
      }
      checkInProgress();
      if (!request.languageRequested) {
        request.languageRequested = true;
        request.language.addOnLoadListener((success) -> {
          if (success) {
            performRequest(request);
          } else {
            Log.e("Unexpected server error. Proceeding in English.");
            requestLogin(true);
          }
        });
      }
      request.language.load(getTdlib());
      CancellableRunnable runnable = new CancellableRunnable() {
        @Override
        public void act () {
          if (!request.isCancelled && !isDestroyed()) {
            if (request.isDisplayingPopup(WINDOW_TYPE_NETWORK_BAD))
              return;
            PopupLayout popupLayout = showBadConnectionPopup(request);
            if (popupLayout != null) {
              request.setPopup(popupLayout, WINDOW_TYPE_NETWORK_BAD);
            } else {
              request.needRetryOnFocus = true;
            }
          }
        }
      };
      request.setConnectionWarning(runnable);
      getTdlib().ui().postDelayed(runnable, getTdlib().calculateConnectionTimeoutMs(BAD_CONNECTION_TIMEOUT));
      return;
    }

    request.clearPopup();

    this.ignoreLanguagePackEvents = true;
    Lang.changeLanguage(request.language.packInfo);

    this.loginRequest = null;
    checkInProgress();

    navigateTo(new PhoneController(context, getTdlib()));
  }

  private void initLanguages () {
    TdApi.LanguagePackInfo localLanguage = Lang.getBuiltinSuggestedLanguage();
    TdApi.LanguagePackInfo fallbackLanguage = Lang.getBuiltinLanguage();
    this.fallbackLanguage = new LanguageState(fallbackLanguage, LanguageState.LOADED);
    if (localLanguage.id.equals(fallbackLanguage.id))
      this.localLanguage = this.fallbackLanguage;
    else
      this.localLanguage = new LanguageState(localLanguage, LanguageState.LOADED_INTRO);
    this.displayLanguage = this.localLanguage;
    setCloudLanguageCode(getTdlib().suggestedLanguagePackId(), getTdlib().suggestedLanguagePackInfo());
  }

  private void setCloudLanguageCode (String languagePackId, @Nullable TdApi.LanguagePackInfo languagePackInfo) {
    if (!StringUtils.isEmpty(languagePackId)) {
      if (languagePackId.equals(fallbackLanguage.getId()))
        this.cloudLanguage = fallbackLanguage;
      else if (languagePackId.equals(localLanguage.getId()))
        this.cloudLanguage = localLanguage;
      else if (languagePackInfo != null)
        this.cloudLanguage = new LanguageState(languagePackInfo, LanguageState.NOT_LOADED);
      else
        this.cloudLanguage = null;
    } else {
      this.cloudLanguage = null;
    }
  }

  private void checkDisplayLanguage () {
    LanguageState desiredLanguage;
    if (!fallbackLanguage.equals(localLanguage)) {
      desiredLanguage = localLanguage;
    } else if (cloudLanguage != null) {
      if (cloudLanguage.isIntroLoaded()) {
        desiredLanguage = cloudLanguage;
      } else {
        cloudLanguage.addOnIntroLoadListener(this::checkDisplayLanguage);
        cloudLanguage.loadIntro(getTdlib());
        desiredLanguage = fallbackLanguage;
      }
    } else {
      desiredLanguage = fallbackLanguage;
    }
    if (!this.displayLanguage.equals(desiredLanguage)) {
      this.displayLanguage = desiredLanguage;
      onLanguagePackEvent(Lang.EVENT_PACK_CHANGED, 0);

      continueButton.setText(Lang.getString(fallbackLanguage.packInfo, R.string.language_continueInLanguage));
      continueAnimator.setValue(!fallbackLanguage.equals(displayLanguage), isFocused());
    }
    if (!displayLanguage.isFullyLoaded()) {
      displayLanguage.load(getTdlib());
    }
  }

  @Override
  public void onConfigurationChanged (Configuration newConfig) {
    super.onConfigurationChanged(newConfig);

    TdApi.LanguagePackInfo localLanguageInfo = Lang.getBuiltinSuggestedLanguage();
    TdApi.LanguagePackInfo fallbackLanguageInfo = Lang.getBuiltinLanguage();

    if (!fallbackLanguageInfo.id.equals(this.fallbackLanguage.getId())) {
      this.fallbackLanguage = new LanguageState(fallbackLanguageInfo, LanguageState.LOADED);
    }

    if (!localLanguageInfo.id.equals(this.localLanguage.getId())) {
      if (localLanguageInfo.id.equals(this.fallbackLanguage.getId())) {
        this.localLanguage = this.fallbackLanguage;
      } else {
        this.localLanguage = new LanguageState(localLanguageInfo, LanguageState.LOADED_INTRO);
      }
    }

    checkDisplayLanguage();
  }

  @Override
  public void onSuggestedLanguagePackChanged (String languagePackId, TdApi.LanguagePackInfo languagePackInfo) {
    getTdlib().ui().post(() -> {
      if (!isDestroyed()) {
        setCloudLanguageCode(languagePackId, languagePackInfo);
        checkDisplayLanguage();
      }
    });
  }

  private @NonNull LanguageState displayLanguage;
  private @NonNull LanguageState fallbackLanguage;
  private @NonNull LanguageState localLanguage;
  private @Nullable LanguageState cloudLanguage;

  // View

  private IntroBackdropView backdropView;
  private LinearLayout actionsWrap;
  private TextView subtitleView;
  private TextView button, continueButton;
  private GradientDrawable primaryButtonBackground;
  private ProgressComponent progressComponent;
  private BoolAnimator progressAnimator, continueAnimator;

  private static final class IntroBackdropView extends View {
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint secondaryGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int cachedW, cachedH, cachedAccent, cachedSecondary;
    private boolean cachedDark;

    IntroBackdropView (Context context) {
      super(context);
    }

    void invalidateTheme () {
      cachedW = 0;
      invalidate();
    }

    @Override
    protected void onDraw (Canvas c) {
      int w = getWidth();
      int h = getHeight();
      if (w <= 0 || h <= 0) return;

      int accent = Theme.getColor(ColorId.circleButtonRegular);
      int secondary = Theme.getColor(ColorId.headerTabActive);
      boolean dark = Theme.isDark();
      if (w != cachedW || h != cachedH || accent != cachedAccent || secondary != cachedSecondary || dark != cachedDark) {
        cachedW = w;
        cachedH = h;
        cachedAccent = accent;
        cachedSecondary = secondary;
        cachedDark = dark;

        float primaryRadius = Math.max(w, h) * 0.62f;
        glowPaint.setShader(new RadialGradient(
          w * 0.5f, h * 0.34f, primaryRadius,
          ColorUtils.alphaColor(dark ? 0.22f : 0.14f, accent),
          Color.TRANSPARENT,
          Shader.TileMode.CLAMP
        ));

        float secondaryRadius = Math.max(w, h) * 0.52f;
        secondaryGlowPaint.setShader(new RadialGradient(
          w * 0.82f, h * 0.16f, secondaryRadius,
          ColorUtils.alphaColor(dark ? 0.14f : 0.08f, secondary),
          Color.TRANSPARENT,
          Shader.TileMode.CLAMP
        ));
      }

      c.drawRect(0, 0, w, h, glowPaint);
      c.drawRect(0, 0, w, h, secondaryGlowPaint);
    }
  }

  private static final class GlassSurfaceFrame extends FrameLayoutFix {
    static final int SHADOW_PAD_DP = 8;
    private final SettingsCardSurface surface = new SettingsCardSurface();
    private final RectF cardRect = new RectF();
    private final float radiusDp;

    GlassSurfaceFrame (Context context, float radiusDp) {
      super(context);
      this.radiusDp = radiusDp;
      int pad = Screen.dp(SHADOW_PAD_DP);
      setPadding(pad, pad, pad, pad);
      setClipToPadding(false);
      setClipChildren(false);
      setWillNotDraw(false);
    }

    @Override
    protected void dispatchDraw (Canvas canvas) {
      int pad = Screen.dp(SHADOW_PAD_DP);
      cardRect.set(pad, pad, getWidth() - pad, getHeight() - pad);
      surface.drawGroup(canvas, cardRect, false, null, radiusDp);
      super.dispatchDraw(canvas);
      surface.drawGroup(canvas, cardRect, true, null, radiusDp);
    }
  }

  private static View makeTopIconButton (Context context, int id, int iconRes, View.OnClickListener listener, ViewController<?> themeProvider) {
    ImageView view = new ImageView(context);
    view.setId(id);
    view.setScaleType(ImageView.ScaleType.CENTER);
    view.setImageResource(iconRes);
    view.setColorFilter(Theme.getColor(ColorId.icon));
    themeProvider.addThemeFilterListener(view, ColorId.icon);
    int size = Screen.dp(GlassStyle.CONTROL_SIZE_DP);
    view.setLayoutParams(new LinearLayout.LayoutParams(size, size));
    view.setOnClickListener(listener);
    RippleSupport.setTransparentSelector(view, GlassStyle.CONTROL_SIZE_DP * 0.5f, themeProvider);
    return view;
  }

  private void updatePrimaryButtonColors () {
    int bgColor = Theme.getColor(ColorId.circleButtonRegular);
    if (primaryButtonBackground == null) {
      primaryButtonBackground = new GradientDrawable();
      primaryButtonBackground.setCornerRadius(Screen.dp(GlassStyle.RADIUS_DP));
    }
    primaryButtonBackground.setColor(bgColor);
    if (button != null) {
      button.setBackground(primaryButtonBackground);
      button.setTextColor(Theme.getColor(ColorId.circleButtonRegularIcon));
    }
    if (progressComponent != null) {
      progressComponent.forceColor(Theme.getColor(ColorId.circleButtonRegularIcon));
    }
  }

  @Override
  protected View onCreateView (Context context) {
    initLanguages();

    FrameLayoutFix contentView = new FrameLayoutFix(context);
    ViewSupport.setThemedBackground(contentView, ColorId.background, this);
    contentView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

    backdropView = new IntroBackdropView(context);
    backdropView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    contentView.addView(backdropView);

    // Top floating glass pill with Proxy & Night Mode controls
    int shadowPad = Screen.dp(GlassSurfaceFrame.SHADOW_PAD_DP);
    float pillRadiusDp = GlassStyle.CONTROL_SIZE_DP * 0.5f;
    GlassSurfaceFrame topControlsPill = new GlassSurfaceFrame(context, pillRadiusDp);
    int sideMargin = Screen.dp(16f);
    FrameLayoutFix.LayoutParams topParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.WRAP_CONTENT, Screen.dp(GlassStyle.CONTROL_SIZE_DP) + shadowPad * 2, Gravity.TOP | Gravity.RIGHT);
    topParams.topMargin = HeaderView.getTopOffset() + Screen.dp(12f) - shadowPad;
    topParams.rightMargin = sideMargin - shadowPad;
    topControlsPill.setLayoutParams(topParams);
    addThemeInvalidateListener(topControlsPill);

    LinearLayout topButtonsRow = new LinearLayout(context);
    topButtonsRow.setOrientation(LinearLayout.HORIZONTAL);
    topButtonsRow.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
    topButtonsRow.addView(makeTopIconButton(context, R.id.btn_proxy, R.drawable.baseline_security_24, this, this));
    topButtonsRow.addView(makeTopIconButton(context, R.id.btn_night, R.drawable.baseline_brightness_2_24, this, this));
    topControlsPill.addView(topButtonsRow);
    contentView.addView(topControlsPill);

    // Center hero block
    LinearLayout heroWrap = new LinearLayout(context);
    heroWrap.setOrientation(LinearLayout.VERTICAL);
    heroWrap.setGravity(Gravity.CENTER_HORIZONTAL);
    FrameLayoutFix.LayoutParams heroParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
    heroParams.leftMargin = Screen.dp(32f);
    heroParams.rightMargin = Screen.dp(32f);
    heroParams.bottomMargin = Screen.dp(44f);
    heroWrap.setLayoutParams(heroParams);

    int emblemCardSize = Screen.dp(104f);
    GlassSurfaceFrame emblemCard = new GlassSurfaceFrame(context, GlassStyle.RADIUS_DP);
    LinearLayout.LayoutParams emblemParams = new LinearLayout.LayoutParams(emblemCardSize + shadowPad * 2, emblemCardSize + shadowPad * 2);
    emblemParams.topMargin = -shadowPad;
    emblemParams.bottomMargin = -shadowPad;
    emblemCard.setLayoutParams(emblemParams);
    addThemeInvalidateListener(emblemCard);

    int logoSize = Screen.dp(76f);
    ImageView logoView = new ImageView(context);
    logoView.setImageResource(R.mipmap.app_launcher_round);
    logoView.setScaleType(ImageView.ScaleType.FIT_CENTER);
    logoView.setLayoutParams(FrameLayoutFix.newParams(logoSize, logoSize, Gravity.CENTER));
    emblemCard.addView(logoView);
    heroWrap.addView(emblemCard);

    TextView titleView = new NoScrollTextView(context);
    titleView.setTypeface(Fonts.getRobotoMedium());
    titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 30f);
    titleView.setGravity(Gravity.CENTER);
    titleView.setText(R.string.AppName);
    titleView.setTextColor(Theme.getColor(ColorId.text));
    addThemeTextColorListener(titleView, ColorId.text);
    LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    titleParams.topMargin = Screen.dp(22f);
    titleView.setLayoutParams(titleParams);
    heroWrap.addView(titleView);

    subtitleView = new NoScrollTextView(context);
    subtitleView.setTypeface(Fonts.getRobotoRegular());
    subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
    subtitleView.setGravity(Gravity.CENTER);
    subtitleView.setText(getString(R.string.FrogramIntroSubtitle));
    subtitleView.setTextColor(Theme.getColor(ColorId.textLight));
    addThemeTextColorListener(subtitleView, ColorId.textLight);
    LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    subParams.topMargin = Screen.dp(8f);
    subtitleView.setLayoutParams(subParams);
    heroWrap.addView(subtitleView);

    contentView.addView(heroWrap);

    // Bottom floating action buttons
    actionsWrap = new LinearLayout(context);
    actionsWrap.setOrientation(LinearLayout.VERTICAL);
    actionsWrap.setGravity(Gravity.CENTER_HORIZONTAL);
    FrameLayoutFix.LayoutParams actionsParams = FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
    actionsParams.leftMargin = sideMargin;
    actionsParams.rightMargin = sideMargin;
    actionsParams.bottomMargin = Screen.dp(20f) + extraBottomInset;
    actionsWrap.setLayoutParams(actionsParams);

    continueButton = new NoScrollTextView(context);
    continueButton.setId(R.id.btn_cancel);
    continueButton.setTypeface(Fonts.getRobotoMedium());
    continueButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f);
    continueButton.setGravity(Gravity.CENTER);
    continueButton.setOnClickListener(this);
    continueButton.setPadding(Screen.dp(16f), 0, Screen.dp(16f), 0);
    continueButton.setTextColor(Theme.getColor(ColorId.textLink));
    addThemeTextColorListener(continueButton, ColorId.textLink);
    RippleSupport.setTransparentSelector(continueButton);
    LinearLayout.LayoutParams continueParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Screen.dp(42f));
    continueParams.bottomMargin = Screen.dp(8f);
    continueButton.setLayoutParams(continueParams);
    continueButton.setVisibility(View.GONE);
    continueButton.setAlpha(0f);
    actionsWrap.addView(continueButton);

    button = new NoScrollTextView(context) {
      @Override
      protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        if (getLayout() != null && getLayout().getLineCount() > 0) {
          int size = Screen.dp(22f);
          int cx = getMeasuredWidth() / 2 + (int) getLayout().getLineWidth(0) / 2 + Screen.dp(14f);
          int cy = getMeasuredHeight() / 2;
          progressComponent.setBounds(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
        }
      }

      @Override
      protected void onDraw (Canvas c) {
        super.onDraw(c);
        progressComponent.draw(c);
      }
    };
    progressComponent = new ProgressComponent(UI.getContext(context), Screen.dp(3f));
    progressComponent.setAlpha(0f);
    progressComponent.setViewProvider(new SingleViewProvider(button));
    button.setId(R.id.btn_done);
    button.setTypeface(Fonts.getRobotoMedium());
    button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f);
    button.setGravity(Gravity.CENTER);
    button.setText(getString(R.string.StartMessaging));
    button.setOnClickListener(this);
    button.setOnLongClickListener(this);
    button.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(52f)));
    updatePrimaryButtonColors();
    actionsWrap.addView(button);

    contentView.addView(actionsWrap);

    progressAnimator = new BoolAnimator(0, new FactorAnimator.Target() {
      @Override
      public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
        progressComponent.setAlpha(factor);
      }

      @Override
      public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) { }
    }, AnimatorUtils.DECELERATE_INTERPOLATOR, 180l);

    continueAnimator = new BoolAnimator(0, new FactorAnimator.Target() {
      @Override
      public void onFactorChanged (int id, float factor, float fraction, FactorAnimator callee) {
        continueButton.setAlpha(factor);
        continueButton.setTranslationY(Screen.dp(10f) * (1f - factor));
        if (factor > 0f && continueButton.getVisibility() != View.VISIBLE) {
          continueButton.setVisibility(View.VISIBLE);
        } else if (factor == 0f && continueButton.getVisibility() != View.GONE) {
          continueButton.setVisibility(View.GONE);
        }
      }

      @Override
      public void onFactorChangeFinished (int id, float finalFactor, FactorAnimator callee) {
        if (finalFactor == 0f) {
          continueButton.setVisibility(View.GONE);
        }
      }
    }, AnimatorUtils.DECELERATE_INTERPOLATOR, 180l);

    getTdlib().listeners().addOptionsListener(this);
    getTdlib().listeners().subscribeToConnectivityUpdates(this);
    TdlibManager.instance().global().addAccountListener(this);

    if (!fallbackLanguage.equals(displayLanguage)) {
      continueButton.setText(Lang.getString(fallbackLanguage.packInfo, R.string.language_continueInLanguage));
      continueAnimator.setValue(true, false);
    }
    checkDisplayLanguage();

    return contentView;
  }

  @Override
  protected void onBottomInsetChanged (int extraBottomInset, int extraBottomInsetWithoutIme, boolean isImeInset) {
    super.onBottomInsetChanged(extraBottomInset, extraBottomInsetWithoutIme, isImeInset);
    Views.setBottomMargin(actionsWrap, Screen.dp(20f) + extraBottomInset);
  }

  @Override
  public void onThemeColorsChanged (boolean areTemp, ColorState state) {
    super.onThemeColorsChanged(areTemp, state);
    if (backdropView != null) {
      backdropView.invalidateTheme();
    }
    updatePrimaryButtonColors();
  }

  private void removeListeners () {
    getTdlib().listeners().removeOptionListener(this);
    getTdlib().listeners().unsubscribeFromConnectivityUpdates(this);
    TdlibManager.instance().global().removeAccountListener(this);
  }

  @Override
  public void onClick (View v) {
    final int viewId = v.getId();
    if (viewId == R.id.btn_done) {
      requestLogin(false);
    } else if (viewId == R.id.btn_cancel) {
      requestLogin(true);
    } else if (viewId == R.id.btn_proxy) {
      getTdlib().ui().openProxySettings(new TdlibContext(context, getTdlib()), true);
    } else if (viewId == R.id.btn_night) {
      ThemeManager.instance().toggleNightMode();
    }
  }

  public String getString (int resId) {
    if (resId == R.string.FrogramIntroSubtitle) {
      String langCode = displayLanguage.packInfo.id;
      if (!StringUtils.isEmpty(langCode)) {
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(java.util.Locale.forLanguageTag(langCode));
        return context.createConfigurationContext(config).getResources().getString(resId);
      }
    }
    return Lang.getString(displayLanguage.packInfo, resId);
  }

  @Override
  public void onLanguagePackEvent (int event, int arg1) {
    if (this.ignoreLanguagePackEvents) {
      return;
    }
    super.onLanguagePackEvent(event, arg1);
    switch (event) {
      case Lang.EVENT_PACK_CHANGED:
        if (button != null)
          button.setText(getString(R.string.StartMessaging));
        if (subtitleView != null)
          subtitleView.setText(getString(R.string.FrogramIntroSubtitle));
        break;
      case Lang.EVENT_STRING_CHANGED:
        if (button != null && arg1 == R.string.StartMessaging)
          button.setText(getString(R.string.StartMessaging));
        if (subtitleView != null && arg1 == R.string.FrogramIntroSubtitle)
          subtitleView.setText(getString(R.string.FrogramIntroSubtitle));
        break;
      case Lang.EVENT_DIRECTION_CHANGED:
      case Lang.EVENT_DATE_FORMAT_CHANGED:
        break;
    }
  }

  private Tdlib getTdlib () {
    return context.currentTdlib();
  }

  @Override
  public boolean onLongClick (View v) {
    IntList ids = new IntList(2);
    StringList strings = new StringList(2);
    IntList icons = new IntList(2);

    ids.append(R.id.btn_proxy);
    icons.append(R.drawable.baseline_security_24);
    strings.append(getString(Settings.instance().hasProxyConfiguration() ? R.string.ProxySettings : R.string.ProxyAdd));

    ids.append(R.id.btn_log_files);
    icons.append(R.drawable.baseline_bug_report_24);
    strings.append("Log Settings");
    if (Config.ALLOW_DEBUG_DC || getTdlib().account().isDebug()) {
      ids.append(R.id.btn_tdlib_debugDatacenter);
      icons.append(R.drawable.baseline_build_24);
      strings.append("Proceed in " + (getTdlib().account().isDebug() ? "production" : "debug") + " Telegram environment");
    }
    if (BuildConfig.DEBUG && UI.TEST_MODE != UI.TEST_MODE_AUTO) {
      ids.append(R.id.btn_test);
      icons.append(R.drawable.baseline_android_24);
      strings.append("Run automatic setup");
    }
    if (BuildConfig.DEBUG) {
      ids.append(R.id.btn_events_pinnedMessages);
      icons.append(R.drawable.deproko_baseline_pin_24);
      strings.append("Демо: Закреплённые сообщения");

      ids.append(R.id.btn_recentActions);
      icons.append(R.drawable.baseline_history_24);
      strings.append("Демо: Недавние действия (Admin log)");
    }

    showOptions(null, ids.get(), strings.get(), null, icons.get(), (itemView, id) -> {
      if (id == R.id.btn_tdlib_debugDatacenter) {
        if (Config.ALLOW_DEBUG_DC) {
          proceedInDebugMode(!getTdlib().account().isDebug());
        }
      } else if (id == R.id.btn_log_files) {
        navigateTo(new SettingsBugController(context, getTdlib()));
      } else if (id == R.id.btn_proxy) {
        getTdlib().ui().openProxySettings(new TdlibContext(context, getTdlib()), true);
      } else if (id == R.id.btn_test) {
        if (!UI.inTestMode()) {
          UI.TEST_MODE = UI.TEST_MODE_USER;
          proceedInDebugMode(true);
        }
      } else if (id == R.id.btn_events_pinnedMessages) {
        org.thunderdog.challegram.demo.DebugChatDemo.openPinnedMessages(this);
      } else if (id == R.id.btn_recentActions) {
        org.thunderdog.challegram.demo.DebugChatDemo.openEventLog(this);
      }
      return true;
    });
    return true;
  }

  private void proceedInDebugMode (boolean isDebug) {
    Tdlib tdlib = getTdlib();
    if (tdlib.account().isDebug() != isDebug) {
      ((MainActivity) context).forceSwitchToDebug(isDebug);
    }
    requestLogin(false);
  }

  @Override
  public void onFocus () {
    super.onFocus();
    if (UI.inTestMode()) {
      proceedInDebugMode(true);
    } else if (loginRequest != null && loginRequest.needRetryOnFocus) {
      performRequest(loginRequest);
    }
  }

  @Override
  public void destroy () {
    super.destroy();
    cancelLoginRequest();
    removeListeners();
  }

  private void checkInProgress () {
    if (progressAnimator != null && !isDestroyed()) {
      progressAnimator.setValue(loginRequest != null && !loginRequest.isCancelled, isFocused());
    }
  }

  private static int[] getStringResources () {
    return new int[] {
      R.string.StartMessaging,
      R.string.FrogramIntroSubtitle
    };
  }
}
