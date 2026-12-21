/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.theme.ThemeDelegate;
import org.thunderdog.challegram.theme.ThemeManager;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.widget.ChatGlassDrawable;
import org.thunderdog.challegram.widget.GlassAdaptiveForeground;
import org.thunderdog.challegram.widget.GlassDialogStyle;
import org.thunderdog.challegram.widget.GlassRippleDrawable;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.WeakHashMap;

import me.vkryl.core.ColorUtils;
import me.vkryl.core.lambda.Destroyable;

/** Compact frosted-glass date picker dialog replacing the stock Material DatePickerDialog. */
public final class GlassCalendarDialog {
  public interface Callback {
    void onDateSelected (int year, int month, int dayOfMonth);
    void onBeginning ();
  }

  private static final float MAX_WIDTH_DP = 340f;
  private static final float SIDE_MARGIN_DP = 32f;
  private static final float ACTION_HEIGHT_DP = 38f;
  private static final float ACTION_HEIGHT_COMPACT_DP = 36f;
  private static final float MONTH_ROW_DP = 40f;
  private static final float MONTH_ROW_COMPACT_DP = 34f;
  private static final float DAY_CIRCLE_DP = 36f;
  private static final float DAY_CIRCLE_COMPACT_DP = 30f;
  private static final int YEAR_COLUMNS = 3;
  private static final long TRANSITION_MS = 220L;
  private static final DecelerateInterpolator DECEL = new DecelerateInterpolator(1.8f);

  private final BaseActivity activity;
  private final @Nullable ViewController<?> owner;
  private final Callback callback;
  private final int minYear, minMonth, minDay, minKey, minMonthKey;
  private final int maxYear, maxMonth, maxDay, maxKey, maxMonthKey;
  private final int todayKey;

  private int selectedYear, selectedMonth, selectedDay, selectedKey;
  private int displayYear, displayMonth;
  private boolean showingYears;
  private boolean compactHeight;

  private Dialog dialog;
  private ChatGlassDrawable glass;
  private final WeakHashMap<TextView, Integer> glassLabels = new WeakHashMap<>();
  private TextView monthTitleView;
  private ImageView chevronView;
  private ImageView prevButton, nextButton;
  private View dividerView;
  private TextView beginningButton, cancelButton, okButton;
  private FrameLayout bodyHost;
  private LinearLayout calendarPane;
  private MonthGridView monthGrid;
  private ScrollView yearScroll;
  private LinearLayout yearContainer;
  private ValueAnimator modeAnimator;
  private @Nullable Destroyable destroyListener;

  private int textColor, secondaryTextColor, iconColor, primaryFill, primaryInk;
  private int adaptiveTextColor, adaptiveSecondaryColor, adaptiveIconColor;

  public GlassCalendarDialog (@NonNull BaseActivity activity, @Nullable ViewController<?> owner,
                              long initialTimeMs, long minDateMs, long maxDateMs,
                              @NonNull Callback callback) {
    this.activity = activity;
    this.owner = owner;
    this.callback = callback;

    long lowMs = Math.min(minDateMs, maxDateMs);
    long highMs = Math.max(minDateMs, maxDateMs);
    long clampedMs = Math.max(lowMs, Math.min(highMs, initialTimeMs));

    Calendar cal = Calendar.getInstance();
    cal.setTimeInMillis(lowMs);
    minYear = cal.get(Calendar.YEAR);
    minMonth = cal.get(Calendar.MONTH);
    minDay = cal.get(Calendar.DAY_OF_MONTH);
    minKey = keyOf(minYear, minMonth, minDay);
    minMonthKey = minYear * 12 + minMonth;

    cal.setTimeInMillis(highMs);
    maxYear = cal.get(Calendar.YEAR);
    maxMonth = cal.get(Calendar.MONTH);
    maxDay = cal.get(Calendar.DAY_OF_MONTH);
    maxKey = keyOf(maxYear, maxMonth, maxDay);
    maxMonthKey = maxYear * 12 + maxMonth;

    cal.setTimeInMillis(System.currentTimeMillis());
    todayKey = keyOf(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));

    cal.setTimeInMillis(clampedMs);
    selectedYear = cal.get(Calendar.YEAR);
    selectedMonth = cal.get(Calendar.MONTH);
    selectedDay = cal.get(Calendar.DAY_OF_MONTH);
    selectedKey = keyOf(selectedYear, selectedMonth, selectedDay);

    displayYear = selectedYear;
    displayMonth = selectedMonth;
  }

  public void show () {
    if (dialog != null && dialog.isShowing()) return;
    ThemeDelegate theme = ThemeManager.instance().currentTheme(false);
    textColor = theme.getColor(ColorId.glassText);
    secondaryTextColor = theme.getColor(ColorId.glassTextSecondary);
    iconColor = theme.getColor(ColorId.glassIcon);
    primaryFill = GlassDialogStyle.primaryFill(theme);
    primaryInk = GlassDialogStyle.contrastInk(primaryFill);
    adaptiveTextColor = textColor;
    adaptiveSecondaryColor = secondaryTextColor;
    adaptiveIconColor = iconColor;
    glassLabels.clear();

    int screenHeightDp = activity.getResources().getConfiguration().screenHeightDp;
    compactHeight = screenHeightDp > 0 && screenHeightDp < 500;
    boolean rtl = Lang.rtl();
    int windowWidth = GlassDialogStyle.dialogWidth(activity, MAX_WIDTH_DP, SIDE_MARGIN_DP);

    LinearLayout root = new LinearLayout(activity);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
    int padH = Screen.dp(compactHeight ? 14f : 16f);
    int padV = Screen.dp(compactHeight ? 10f : 14f);
    root.setPadding(padH, padV, padH, padV);

    glass = GlassDialogStyle.attachGlass(root, activity.getWindow(), null, GlassDialogStyle.DIM_REGULAR,
      this::applyAdaptive);

    // Top row: month/year selector pill on start, circular prev/next buttons on end.
    int headerHeight = Screen.dp(compactHeight ? 36f : 40f);
    LinearLayout header = new LinearLayout(activity);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);

    LinearLayout titlePill = new LinearLayout(activity);
    titlePill.setOrientation(LinearLayout.HORIZONTAL);
    titlePill.setGravity(Gravity.CENTER_VERTICAL);
    titlePill.setMinimumHeight(headerHeight);
    titlePill.setPadding(Screen.dp(10f), 0, Screen.dp(6f), 0);
    titlePill.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
      Screen.dp(12f), Color.TRANSPARENT, ColorUtils.alphaColor(.12f, textColor), Color.WHITE));
    titlePill.setOnClickListener(v -> toggleYearPicker(true));

    monthTitleView = new TextView(activity);
    monthTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, compactHeight ? 16f : 17f);
    monthTitleView.setTypeface(Fonts.getRobotoMedium());
    monthTitleView.setTextColor(textColor);
    monthTitleView.setMaxLines(1);
    monthTitleView.setHorizontallyScrolling(false);
    monthTitleView.setEllipsize(TextUtils.TruncateAt.END);
    glassLabels.put(monthTitleView, textColor);
    titlePill.addView(monthTitleView, new LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    chevronView = new ImageView(activity);
    chevronView.setImageResource(R.drawable.baseline_small_arrow_down_24);
    chevronView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    chevronView.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
    LinearLayout.LayoutParams chevronLp = new LinearLayout.LayoutParams(Screen.dp(20f), Screen.dp(20f));
    chevronLp.setMarginStart(Screen.dp(2f));
    titlePill.addView(chevronView, chevronLp);

    LinearLayout.LayoutParams titleWrapLp = new LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.WRAP_CONTENT, headerHeight);
    header.addView(titlePill, titleWrapLp);

    View headerSpacer = new View(activity);
    header.addView(headerSpacer, new LinearLayout.LayoutParams(0, 0, 1f));

    prevButton = createNavButton(R.drawable.round_keyboard_arrow_left_24, rtl, () -> stepMonth(-1));
    nextButton = createNavButton(R.drawable.round_keyboard_arrow_right_24, rtl, () -> stepMonth(1));
    header.addView(prevButton, new LinearLayout.LayoutParams(headerHeight, headerHeight));
    LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(headerHeight, headerHeight);
    nextLp.setMarginStart(Screen.dp(2f));
    header.addView(nextButton, nextLp);

    root.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, headerHeight));

    // Scrollable body capped so header and actions stay visible on very short windows.
    ScrollView bodyScroll = new ScrollView(activity) {
      @Override protected void onMeasure (int widthSpec, int heightSpec) {
        int screenHeight = activity.getResources().getDisplayMetrics().heightPixels;
        int reserved = headerHeight + padV * 2 + Screen.dp(compactHeight ? 72f : 86f);
        int maxBody = Math.max(Screen.dp(120f), screenHeight - reserved);
        int limit = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
          ? maxBody : Math.min(maxBody, MeasureSpec.getSize(heightSpec));
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
      }
    };
    bodyScroll.setVerticalScrollBarEnabled(false);
    bodyScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

    bodyHost = new FrameLayout(activity);
    calendarPane = new LinearLayout(activity);
    calendarPane.setOrientation(LinearLayout.VERTICAL);

    LinearLayout weekdays = buildWeekdayRow();
    LinearLayout.LayoutParams weekLp = new LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(compactHeight ? 22f : 24f));
    weekLp.topMargin = Screen.dp(compactHeight ? 6f : 8f);
    calendarPane.addView(weekdays, weekLp);

    monthGrid = new MonthGridView();
    LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    calendarPane.addView(monthGrid, gridLp);
    bodyHost.addView(calendarPane, new FrameLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    yearScroll = new ScrollView(activity);
    yearScroll.setVerticalScrollBarEnabled(false);
    yearScroll.setVisibility(View.GONE);
    yearScroll.setAlpha(0f);
    yearContainer = new LinearLayout(activity);
    yearContainer.setOrientation(LinearLayout.VERTICAL);
    yearContainer.setPadding(0, Screen.dp(8f), 0, Screen.dp(4f));
    yearScroll.addView(yearContainer, new ScrollView.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    bodyHost.addView(yearScroll, new FrameLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(compactHeight ? 186f : 224f)));

    bodyScroll.addView(bodyHost, new ScrollView.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    root.addView(bodyScroll, new LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    // Hairline divider matching GlassDialogStyle sheets.
    dividerView = new View(activity);
    dividerView.setBackgroundColor(ColorUtils.alphaColor(.10f, textColor));
    LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Screen.separatorSize()));
    dividerLp.topMargin = Screen.dp(compactHeight ? 6f : 8f);
    dividerLp.bottomMargin = Screen.dp(compactHeight ? 8f : 10f);
    root.addView(dividerView, dividerLp);

    // Compact pill action row: Beginning on start, Cancel + OK on end.
    int actionHeight = Screen.dp(compactHeight ? ACTION_HEIGHT_COMPACT_DP : ACTION_HEIGHT_DP);
    ActionBarRow actions = new ActionBarRow();
    beginningButton = createActionButton(R.string.Beginning, false, actionHeight, () -> {
      dismiss();
      callback.onBeginning();
    });
    cancelButton = createActionButton(R.string.Cancel, false, actionHeight, this::dismiss);
    okButton = createActionButton(R.string.OK, true, actionHeight, () -> {
      dismiss();
      callback.onDateSelected(selectedYear, selectedMonth, selectedDay);
    });
    actions.addView(beginningButton);
    actions.addView(cancelButton);
    actions.addView(okButton);
    root.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, actionHeight));

    updateHeaderState();

    dialog = new Dialog(activity, Theme.dialogTheme());
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setCanceledOnTouchOutside(true);
    dialog.setContentView(root);
    dialog.setOnDismissListener(ignored -> {
      if (modeAnimator != null) {
        modeAnimator.cancel();
        modeAnimator = null;
      }
      if (monthGrid != null) monthGrid.cancelAnimation();
      if (glass != null) {
        glass.release();
        glass = null;
      }
      glassLabels.clear();
      if (owner != null && destroyListener != null) {
        owner.removeDestroyListener(destroyListener);
        destroyListener = null;
      }
      dialog = null;
    });

    if (owner != null) {
      destroyListener = this::dismiss;
      owner.addDestroyListener(destroyListener);
    }

    Window window = dialog.getWindow();
    GlassDialogStyle.styleWindow(window, GlassDialogStyle.DIM_REGULAR);
    if (window != null) {
      window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
    }
    dialog.show();
    if (window != null) {
      window.setLayout(windowWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
  }

  public void dismiss () {
    if (dialog != null) dialog.dismiss();
  }

  public boolean isShowing () {
    return dialog != null && dialog.isShowing();
  }

  private ImageView createNavButton (int iconRes, boolean rtl, Runnable onClick) {
    ImageView button = new ImageView(activity);
    button.setImageResource(iconRes);
    button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    button.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN);
    if (rtl) button.setScaleX(-1f);
    button.setBackground(new GlassRippleDrawable(ColorUtils.alphaColor(.14f, textColor), true));
    button.setOnClickListener(v -> onClick.run());
    return button;
  }

  private TextView createActionButton (int labelRes, boolean primary, int height, Runnable onClick) {
    TextView button = new TextView(activity);
    button.setText(Lang.getString(labelRes));
    button.setAllCaps(false);
    button.setTypeface(Fonts.getRobotoMedium());
    button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
    button.setGravity(Gravity.CENTER);
    button.setMaxLines(1);
    button.setHorizontallyScrolling(false);
    button.setEllipsize(TextUtils.TruncateAt.END);
    button.setMinHeight(height);
    button.setIncludeFontPadding(false);

    int ink = primary ? primaryInk : textColor;
    int fill = primary ? primaryFill : ColorUtils.alphaColor(.10f, textColor);
    int pressed = primary ? ColorUtils.fromToArgb(fill, ink, .14f) : ColorUtils.alphaColor(.18f, textColor);
    button.setTextColor(GlassDialogStyle.buttonTextColor(ink));
    button.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
      Screen.dp(GlassDialogStyle.BUTTON_RADIUS_DP), fill, pressed, Color.WHITE));
    if (!primary) {
      glassLabels.put(button, textColor);
    }
    button.setOnClickListener(v -> onClick.run());
    return button;
  }

  private LinearLayout buildWeekdayRow () {
    LinearLayout row = new LinearLayout(activity);
    row.setOrientation(LinearLayout.HORIZONTAL);
    Calendar cal = Calendar.getInstance(Lang.locale());
    int firstDay = cal.getFirstDayOfWeek();
    SimpleDateFormat format = new SimpleDateFormat("EEEEEE", Lang.locale());
    SimpleDateFormat fallback = new SimpleDateFormat("EEE", Lang.locale());
    int color = ColorUtils.alphaColor(.82f, secondaryTextColor);
    for (int i = 0; i < 7; i++) {
      int dow = ((firstDay - Calendar.SUNDAY + i) % 7) + Calendar.SUNDAY;
      cal.set(Calendar.DAY_OF_WEEK, dow);
      String label = format.format(cal.getTime()).replace(".", "");
      if (label.isEmpty() || label.length() > 3) {
        String alt = fallback.format(cal.getTime()).replace(".", "");
        label = alt.length() > 2 ? alt.substring(0, 2) : alt;
      }
      label = capitalize(label, Lang.locale());
      TextView tv = new TextView(activity);
      tv.setText(label);
      tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
      tv.setTypeface(Fonts.getRobotoMedium());
      tv.setGravity(Gravity.CENTER);
      tv.setMaxLines(1);
      tv.setHorizontallyScrolling(false);
      tv.setTextColor(color);
      glassLabels.put(tv, color);
      row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
    }
    return row;
  }

  private void populateYearGrid () {
    yearContainer.removeAllViews();
    int total = maxYear - minYear + 1;
    int rowHeight = Screen.dp(compactHeight ? 36f : 40f);
    int rowGap = Screen.dp(4f);
    int colGap = Screen.dp(6f);
    LinearLayout currentRow = null;
    View selectedRow = null;
    for (int i = 0; i < total; i++) {
      int year = maxYear - i;
      int col = i % YEAR_COLUMNS;
      if (col == 0) {
        currentRow = new LinearLayout(activity);
        currentRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, rowHeight);
        if (i > 0) rlp.topMargin = rowGap;
        yearContainer.addView(currentRow, rlp);
      }
      boolean isSelected = year == displayYear;
      TextView chip = new TextView(activity);
      chip.setText(String.valueOf(year));
      chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
      chip.setTypeface(Fonts.getRobotoMedium());
      chip.setGravity(Gravity.CENTER);
      chip.setMaxLines(1);
      chip.setHorizontallyScrolling(false);
      chip.setTag(year);
      if (isSelected) {
        chip.setTextColor(primaryInk);
        chip.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
          Screen.dp(GlassDialogStyle.BUTTON_RADIUS_DP), primaryFill,
          ColorUtils.fromToArgb(primaryFill, primaryInk, .14f), Color.WHITE));
        selectedRow = currentRow;
      } else {
        chip.setTextColor(adaptiveTextColor);
        chip.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
          Screen.dp(GlassDialogStyle.BUTTON_RADIUS_DP), Color.TRANSPARENT,
          ColorUtils.alphaColor(.12f, textColor), Color.WHITE));
        glassLabels.put(chip, textColor);
      }
      chip.setOnClickListener(v -> {
        int picked = (Integer) v.getTag();
        if (picked != displayYear) {
          int prevYear = displayYear, prevMonth = displayMonth;
          int nextMonthKey = Math.max(minMonthKey, Math.min(maxMonthKey, picked * 12 + displayMonth));
          displayYear = nextMonthKey / 12;
          displayMonth = nextMonthKey % 12;
          monthGrid.showMonth(prevYear, prevMonth, displayYear, displayMonth, picked < prevYear ? -1 : 1, false);
          updateHeaderState();
        }
        toggleYearPicker(true);
      });
      LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
      if (col > 0) clp.setMarginStart(colGap);
      currentRow.addView(chip, clp);
    }
    if (currentRow != null) {
      int remainder = total % YEAR_COLUMNS;
      if (remainder != 0) {
        for (int pad = remainder; pad < YEAR_COLUMNS; pad++) {
          LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
          plp.setMarginStart(colGap);
          currentRow.addView(new View(activity), plp);
        }
      }
    }
    final View scrollTarget = selectedRow;
    if (scrollTarget != null) {
      yearScroll.post(() -> {
        int targetY = Math.max(0, scrollTarget.getTop() - (yearScroll.getHeight() - scrollTarget.getHeight()) / 2);
        yearScroll.scrollTo(0, targetY);
      });
    }
  }

  private void toggleYearPicker (boolean animated) {
    setYearPickerOpen(!showingYears, animated);
  }

  private void setYearPickerOpen (boolean open, boolean animated) {
    if (showingYears == open) return;
    showingYears = open;
    if (open) {
      populateYearGrid();
      yearScroll.setVisibility(View.VISIBLE);
    }
    if (modeAnimator != null) {
      modeAnimator.cancel();
      modeAnimator = null;
    }
    updateNavEnabled();
    float target = open ? 1f : 0f;
    if (!animated) {
      applyYearModeFraction(target);
      return;
    }
    float start = open ? 0f : 1f;
    modeAnimator = ValueAnimator.ofFloat(start, target);
    modeAnimator.setDuration(TRANSITION_MS);
    modeAnimator.setInterpolator(DECEL);
    modeAnimator.addUpdateListener(a -> applyYearModeFraction((Float) a.getAnimatedValue()));
    modeAnimator.addListener(new AnimatorListenerAdapter() {
      @Override public void onAnimationEnd (Animator animation) {
        if (animation == modeAnimator) {
          modeAnimator = null;
          if (!showingYears) {
            yearScroll.setVisibility(View.GONE);
          } else {
            calendarPane.setVisibility(View.INVISIBLE);
          }
        }
      }
    });
    modeAnimator.start();
  }

  private void applyYearModeFraction (float fraction) {
    // Non-overlapping fade prevents year pills from ghosting directly across day numbers.
    float calAlpha = Math.max(0f, Math.min(1f, 1f - fraction * 2.2f));
    float yearAlpha = Math.max(0f, Math.min(1f, (fraction - 0.35f) / 0.65f));
    if (calendarPane != null) {
      calendarPane.setVisibility(calAlpha <= 0f ? View.INVISIBLE : View.VISIBLE);
      calendarPane.setAlpha(calAlpha);
      calendarPane.setScaleX(1f - .03f * fraction);
      calendarPane.setScaleY(1f - .03f * fraction);
    }
    if (yearScroll != null) {
      yearScroll.setVisibility(fraction <= 0f ? View.GONE : View.VISIBLE);
      yearScroll.setAlpha(yearAlpha);
      yearScroll.setScaleX(.97f + .03f * fraction);
      yearScroll.setScaleY(.97f + .03f * fraction);
    }
    if (chevronView != null) {
      chevronView.setRotation(180f * fraction);
    }
    float navAlpha = Math.max(0f, 1f - fraction * 1.8f);
    updateNavAlpha(prevButton, canGoPrev(), navAlpha);
    updateNavAlpha(nextButton, canGoNext(), navAlpha);
  }

  private void stepMonth (int delta) {
    if (showingYears) return;
    int current = displayYear * 12 + displayMonth;
    int target = Math.max(minMonthKey, Math.min(maxMonthKey, current + delta));
    if (target == current) return;
    int prevYear = displayYear, prevMonth = displayMonth;
    displayYear = target / 12;
    displayMonth = target % 12;
    monthGrid.showMonth(prevYear, prevMonth, displayYear, displayMonth, delta > 0 ? 1 : -1, true);
    updateHeaderState();
  }

  private boolean canGoPrev () {
    return (displayYear * 12 + displayMonth) > minMonthKey;
  }

  private boolean canGoNext () {
    return (displayYear * 12 + displayMonth) < maxMonthKey;
  }

  private void updateHeaderState () {
    Calendar cal = Calendar.getInstance(Lang.locale());
    cal.set(displayYear, displayMonth, 1);
    Locale locale = Lang.locale();
    String label = new SimpleDateFormat("LLLL yyyy", locale).format(cal.getTime())
      .replaceAll("\\s+г\\.?$", "");
    monthTitleView.setText(capitalize(label, locale));
    updateNavEnabled();
  }

  private void updateNavEnabled () {
    boolean prev = !showingYears && canGoPrev();
    boolean next = !showingYears && canGoNext();
    prevButton.setEnabled(prev);
    nextButton.setEnabled(next);
    float modeAlpha = showingYears ? 0f : 1f;
    updateNavAlpha(prevButton, canGoPrev(), modeAlpha);
    updateNavAlpha(nextButton, canGoNext(), modeAlpha);
  }

  private static void updateNavAlpha (View button, boolean inRange, float modeAlpha) {
    button.setAlpha((inRange ? 1f : .28f) * modeAlpha);
  }

  private void applyAdaptive (ChatGlassDrawable drawable) {
    GlassDialogStyle.applyLabels(drawable, glassLabels);
    float factor = Theme.isDark() ? drawable.darkFactorForViewRegion(monthTitleView, .1f, .1f, .9f, .9f) : 0f;
    adaptiveTextColor = GlassAdaptiveForeground.tint(textColor, GlassAdaptiveForeground.BRIGHT_INK, factor);
    adaptiveSecondaryColor = GlassAdaptiveForeground.tint(secondaryTextColor, GlassAdaptiveForeground.BRIGHT_INK_DIMMED, factor);
    adaptiveIconColor = GlassAdaptiveForeground.tint(iconColor, GlassAdaptiveForeground.BRIGHT_INK, factor);
    if (chevronView != null) chevronView.setColorFilter(adaptiveIconColor, PorterDuff.Mode.SRC_IN);
    if (prevButton != null) prevButton.setColorFilter(adaptiveIconColor, PorterDuff.Mode.SRC_IN);
    if (nextButton != null) nextButton.setColorFilter(adaptiveIconColor, PorterDuff.Mode.SRC_IN);
    if (dividerView != null) {
      dividerView.setBackgroundColor(ColorUtils.alphaColor(.10f, adaptiveTextColor));
    }
    if (monthGrid != null) monthGrid.invalidate();
  }

  private static int keyOf (int year, int month, int day) {
    return year * 10000 + month * 100 + day;
  }

  private static String capitalize (String value, Locale locale) {
    if (value == null || value.isEmpty()) return "";
    int firstEnd = Character.offsetByCodePoints(value, 0, 1);
    return value.substring(0, firstEnd).toUpperCase(locale) + value.substring(firstEnd);
  }

  private static final class MonthSpec {
    final int year, month, daysInMonth, leadBlanks, rows, firstDayOfWeek;

    MonthSpec (int year, int month) {
      this.year = year;
      this.month = month;
      Calendar cal = Calendar.getInstance(Lang.locale());
      cal.clear();
      cal.set(year, month, 1);
      this.firstDayOfWeek = cal.getFirstDayOfWeek();
      this.daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
      int firstDow = cal.get(Calendar.DAY_OF_WEEK);
      this.leadBlanks = (firstDow - firstDayOfWeek + 7) % 7;
      this.rows = (leadBlanks + daysInMonth + 6) / 7;
    }

    int dayAt (int row, int col) {
      int day = row * 7 + col - leadBlanks + 1;
      return day >= 1 && day <= daysInMonth ? day : 0;
    }
  }

  private final class MonthGridView extends View {
    private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mediumPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int touchSlop;
    private final int rowHeight;
    private final float circleRadius;

    private MonthSpec current;
    private @Nullable MonthSpec outgoing;
    private float transitionProgress = 1f;
    private int transitionDir;
    private @Nullable ValueAnimator animator;

    private int pressedDay;
    private float downX, downY;
    private boolean dragging;

    MonthGridView () {
      super(activity);
      this.touchSlop = ViewConfiguration.get(activity).getScaledTouchSlop();
      this.rowHeight = Screen.dp(compactHeight ? MONTH_ROW_COMPACT_DP : MONTH_ROW_DP);
      this.circleRadius = Screen.dp(compactHeight ? DAY_CIRCLE_COMPACT_DP : DAY_CIRCLE_DP) / 2f;
      this.current = new MonthSpec(displayYear, displayMonth);

      ringPaint.setStyle(Paint.Style.STROKE);
      ringPaint.setStrokeWidth(Screen.dp(1.5f));

      float textSize = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, compactHeight ? 13.5f : 14f, getResources().getDisplayMetrics());
      textPaint.setTypeface(Fonts.getRobotoRegular());
      textPaint.setTextSize(textSize);
      textPaint.setTextAlign(Paint.Align.CENTER);
      mediumPaint.setTypeface(Fonts.getRobotoMedium());
      mediumPaint.setTextSize(textSize);
      mediumPaint.setTextAlign(Paint.Align.CENTER);
    }

    void showMonth (int fromYear, int fromMonth, int toYear, int toMonth, int dir, boolean animated) {
      cancelAnimation();
      pressedDay = 0;
      MonthSpec next = new MonthSpec(toYear, toMonth);
      if (!animated || (fromYear == toYear && fromMonth == toMonth)) {
        outgoing = null;
        current = next;
        transitionProgress = 1f;
        requestLayout();
        invalidate();
        return;
      }
      outgoing = current.year == fromYear && current.month == fromMonth
        ? current : new MonthSpec(fromYear, fromMonth);
      current = next;
      transitionDir = dir;
      transitionProgress = 0f;
      animator = ValueAnimator.ofFloat(0f, 1f);
      animator.setDuration(TRANSITION_MS);
      animator.setInterpolator(DECEL);
      animator.addUpdateListener(a -> {
        transitionProgress = (Float) a.getAnimatedValue();
        requestLayout();
        invalidate();
      });
      animator.addListener(new AnimatorListenerAdapter() {
        @Override public void onAnimationEnd (Animator animation) {
          if (animation == animator) {
            animator = null;
            outgoing = null;
            transitionProgress = 1f;
            requestLayout();
            invalidate();
          }
        }
      });
      animator.start();
    }

    void cancelAnimation () {
      if (animator != null) {
        animator.cancel();
        animator = null;
      }
      outgoing = null;
      transitionProgress = 1f;
    }

    @Override protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
      int width = MeasureSpec.getSize(widthMeasureSpec);
      float rows = outgoing != null
        ? outgoing.rows + (current.rows - outgoing.rows) * transitionProgress
        : current.rows;
      int height = Math.round(rows * rowHeight);
      setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
    }

    @Override protected void onDraw (@NonNull Canvas canvas) {
      super.onDraw(canvas);
      int width = getWidth();
      if (width <= 0) return;
      float slide = Screen.dp(32f);
      float rtlSign = Lang.rtl() ? -1f : 1f;
      if (outgoing != null && transitionProgress < 1f) {
        float outAlpha = Math.max(0f, Math.min(1f, 1f - transitionProgress * 1.8f));
        float inAlpha = Math.max(0f, Math.min(1f, (transitionProgress - 0.25f) / 0.75f));
        float outDx = -transitionDir * rtlSign * slide * transitionProgress;
        drawMonth(canvas, outgoing, width, outDx, outAlpha);
        float inDx = transitionDir * rtlSign * slide * (1f - transitionProgress);
        drawMonth(canvas, current, width, inDx, inAlpha);
      } else {
        drawMonth(canvas, current, width, 0f, 1f);
      }
    }

    private void drawMonth (Canvas canvas, MonthSpec spec, int width, float dx, float alpha) {
      if (alpha <= 0.005f) return;
      float colWidth = width / 7f;
      boolean rtl = Lang.rtl();
      Paint.FontMetrics fm = textPaint.getFontMetrics();
      float baselineOffset = -(fm.ascent + fm.descent) / 2f;

      for (int row = 0; row < spec.rows; row++) {
        float cy = row * rowHeight + rowHeight / 2f;
        for (int col = 0; col < 7; col++) {
          int day = spec.dayAt(row, col);
          if (day == 0) continue;
          int visualCol = rtl ? 6 - col : col;
          float cx = visualCol * colWidth + colWidth / 2f + dx;
          int key = keyOf(spec.year, spec.month, day);
          boolean inRange = key >= minKey && key <= maxKey;
          boolean isSelected = key == selectedKey;
          boolean isToday = key == todayKey;
          boolean isPressed = spec == current && day == pressedDay && inRange;

          if (isPressed && !isSelected) {
            circlePaint.setColor(ColorUtils.alphaColor(.14f * alpha, adaptiveTextColor));
            canvas.drawCircle(cx, cy, circleRadius, circlePaint);
          }
          if (isSelected) {
            int fill = isPressed
              ? ColorUtils.fromToArgb(primaryFill, primaryInk, .14f)
              : primaryFill;
            circlePaint.setColor(ColorUtils.alphaColor(alpha, fill));
            canvas.drawCircle(cx, cy, circleRadius, circlePaint);
          } else if (isToday) {
            ringPaint.setColor(ColorUtils.alphaColor((inRange ? .55f : .22f) * alpha,
              isNeutralDarkAccent() ? adaptiveTextColor : primaryFill));
            canvas.drawCircle(cx, cy, circleRadius - ringPaint.getStrokeWidth() / 2f, ringPaint);
          }

          Paint paint = (isSelected || isToday) ? mediumPaint : textPaint;
          int baseInk = isSelected ? primaryInk : adaptiveTextColor;
          float inkAlpha = isSelected ? 1f : (inRange ? 1f : .28f);
          paint.setColor(ColorUtils.alphaColor(alpha * inkAlpha, baseInk));
          canvas.drawText(String.valueOf(day), cx, cy + baselineOffset, paint);
        }
      }
    }

    private boolean isNeutralDarkAccent () {
      return Theme.isDark() && primaryFill == Theme.getColor(ColorId.fillingPositive);
    }

    private int dayAtPoint (float x, float y) {
      int width = getWidth();
      if (width <= 0 || y < 0 || y >= current.rows * rowHeight) return 0;
      int visualCol = Math.max(0, Math.min(6, (int) (x / (width / 7f))));
      int col = Lang.rtl() ? 6 - visualCol : visualCol;
      int row = (int) (y / rowHeight);
      if (row < 0 || row >= current.rows) return 0;
      return current.dayAt(row, col);
    }

    @Override public boolean onTouchEvent (MotionEvent event) {
      if (showingYears) return false;
      switch (event.getActionMasked()) {
        case MotionEvent.ACTION_DOWN: {
          downX = event.getX();
          downY = event.getY();
          dragging = false;
          int day = dayAtPoint(downX, downY);
          if (day > 0 && isInRange(current.year, current.month, day)) {
            pressedDay = day;
            invalidate();
          } else {
            pressedDay = 0;
          }
          getParent().requestDisallowInterceptTouchEvent(true);
          return true;
        }
        case MotionEvent.ACTION_MOVE: {
          float dx = event.getX() - downX;
          float dy = event.getY() - downY;
          if (!dragging && Math.hypot(dx, dy) > touchSlop) {
            dragging = true;
            if (pressedDay != 0) {
              pressedDay = 0;
              invalidate();
            }
          }
          return true;
        }
        case MotionEvent.ACTION_UP: {
          float dx = event.getX() - downX;
          float dy = event.getY() - downY;
          int day = pressedDay;
          pressedDay = 0;
          if (dragging) {
            if (Math.abs(dx) > Screen.dp(40f) && Math.abs(dx) > Math.abs(dy) * 1.4f) {
              int dir = dx < 0 ? 1 : -1;
              if (Lang.rtl()) dir = -dir;
              stepMonth(dir);
            }
          } else if (day > 0 && day == dayAtPoint(event.getX(), event.getY())) {
            selectedYear = current.year;
            selectedMonth = current.month;
            selectedDay = day;
            selectedKey = keyOf(selectedYear, selectedMonth, selectedDay);
            performClick();
          }
          invalidate();
          return true;
        }
        case MotionEvent.ACTION_CANCEL: {
          if (pressedDay != 0) {
            pressedDay = 0;
            invalidate();
          }
          return true;
        }
      }
      return super.onTouchEvent(event);
    }

    @Override public boolean performClick () {
      return super.performClick();
    }

    private boolean isInRange (int year, int month, int day) {
      int key = keyOf(year, month, day);
      return key >= minKey && key <= maxKey;
    }
  }

  /** Keeps Beginning, Cancel and OK on one sleek row across narrow widths and larger fonts. */
  private final class ActionBarRow extends ViewGroup {
    private int gap;

    ActionBarRow () {
      super(activity);
      this.gap = Screen.dp(8f);
    }

    @Override protected void onMeasure (int widthMeasureSpec, int heightMeasureSpec) {
      int width = MeasureSpec.getSize(widthMeasureSpec);
      int height = MeasureSpec.getSize(heightMeasureSpec);
      int hSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
      int[][] tiers = {
        {14, 20, 68, 8},
        {10, 14, 56, 6},
        {8, 10, 48, 4}
      };
      int[] chosen = tiers[tiers.length - 1];
      for (int[] tier : tiers) {
        applyTier(tier);
        int sum = 0;
        for (int i = 0; i < getChildCount(); i++) {
          View child = getChildAt(i);
          child.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), hSpec);
          sum += child.getMeasuredWidth();
        }
        int total = sum + Screen.dp(tier[3]) * Math.max(0, getChildCount() - 1);
        if (total <= width) {
          chosen = tier;
          break;
        }
      }
      this.gap = Screen.dp(chosen[3]);
      int total = 0;
      for (int i = 0; i < getChildCount(); i++) {
        total += getChildAt(i).getMeasuredWidth();
      }
      total += gap * Math.max(0, getChildCount() - 1);
      if (total > width && getChildCount() == 3) {
        int avail = Math.max(0, width - gap * 2);
        int maxEach = avail / 3;
        for (int i = 0; i < 3; i++) {
          View child = getChildAt(i);
          if (child.getMeasuredWidth() > maxEach) {
            child.measure(MeasureSpec.makeMeasureSpec(maxEach, MeasureSpec.EXACTLY), hSpec);
          }
        }
      }
      setMeasuredDimension(width, height);
    }

    private void applyTier (int[] tier) {
      int secPad = Screen.dp(tier[0]);
      int okPad = Screen.dp(tier[1]);
      int okMin = Screen.dp(tier[2]);
      if (beginningButton.getPaddingLeft() != secPad) beginningButton.setPadding(secPad, 0, secPad, 0);
      if (beginningButton.getMinWidth() != 0) beginningButton.setMinWidth(0);
      if (cancelButton.getPaddingLeft() != secPad) cancelButton.setPadding(secPad, 0, secPad, 0);
      if (cancelButton.getMinWidth() != 0) cancelButton.setMinWidth(0);
      if (okButton.getPaddingLeft() != okPad) okButton.setPadding(okPad, 0, okPad, 0);
      if (okButton.getMinWidth() != okMin) okButton.setMinWidth(okMin);
    }

    @Override protected void onLayout (boolean changed, int l, int t, int r, int b) {
      if (getChildCount() != 3) return;
      int w = r - l;
      int h = b - t;
      boolean rtl = Lang.rtl();
      View beg = getChildAt(0);
      View can = getChildAt(1);
      View ok = getChildAt(2);
      if (!rtl) {
        beg.layout(0, 0, beg.getMeasuredWidth(), h);
        int okLeft = w - ok.getMeasuredWidth();
        ok.layout(okLeft, 0, w, h);
        int canRight = okLeft - gap;
        can.layout(canRight - can.getMeasuredWidth(), 0, canRight, h);
      } else {
        beg.layout(w - beg.getMeasuredWidth(), 0, w, h);
        ok.layout(0, 0, ok.getMeasuredWidth(), h);
        int canLeft = ok.getMeasuredWidth() + gap;
        can.layout(canLeft, 0, canLeft + can.getMeasuredWidth(), h);
      }
    }
  }
}
