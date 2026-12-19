package org.thunderdog.challegram.ui;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.thunderdog.challegram.BaseActivity;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.Strings;
import org.thunderdog.challegram.util.AppUpdater;
import org.thunderdog.challegram.util.GitHubRelease;
import org.thunderdog.challegram.widget.ChatGlassDrawable;
import org.thunderdog.challegram.widget.GlassDialogStyle;
import org.thunderdog.challegram.widget.UpdateIconView;

import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import me.vkryl.core.ColorUtils;

/** A themed, scrollable release note dialog; closing it does not stop a transfer. */
public final class AppUpdateDialog implements AppUpdater.Listener {
  private final BaseActivity activity;
  private final AppUpdater updater;
  private Dialog dialog;
  private ChatGlassDrawable glass;
  private final WeakHashMap<TextView, Integer> glassLabels = new WeakHashMap<>();
  private ProgressBar progress;
  private TextView status, primary, cancel;
  private static final Pattern INLINE = Pattern.compile("\\*\\*(.+?)\\*\\*|`([^`]+)`|\\[([^\\]]+)\\]\\((https://[^\\s)]+)\\)");

  private static final Pattern FULL_CHANGELOG = Pattern.compile(
    "\\*\\*Full Changelog\\*\\*:\\s+(https://github\\.com/[^\\s]+)");

  public AppUpdateDialog (BaseActivity activity, AppUpdater updater) {
    this.activity = activity;
    this.updater = updater;
  }

  public void show () {
    if (dialog != null && dialog.isShowing()) return;
    GitHubRelease release = updater.release();
    if (release == null) return;
    int windowWidth = GlassDialogStyle.dialogWidth(activity, 420f, 32f);
    glassLabels.clear();
    int actionColor = Theme.getColor(UpdateIconView.actionColorId());
    int secondaryColor = Theme.getColor(ColorId.glassIcon);
    LinearLayout content = new LinearLayout(activity);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setLayoutDirection(Lang.rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
    content.setPadding(Screen.dp(20), Screen.dp(18), Screen.dp(20), Screen.dp(16));
    glass = GlassDialogStyle.attachGlass(content, activity.getWindow(), null, GlassDialogStyle.DIM_REGULAR,
      drawable -> GlassDialogStyle.applyLabels(drawable, glassLabels));

    LinearLayout header = new LinearLayout(activity);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.addView(new UpdateIconView(activity), new LinearLayout.LayoutParams(Screen.dp(48), Screen.dp(48)));
    LinearLayout labels = new LinearLayout(activity);
    labels.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    labelParams.setMarginStart(Screen.dp(12));
    header.addView(labels, labelParams);
    addRow(content, header, 0);
    TextView title = label(Lang.getString(R.string.FrogramUpdateAvailable), 19, Theme.getColor(ColorId.glassText), true);
    labels.addView(title);
    TextView version = label("Frogram X · " + release.versionName, 14, actionColor, true);
    addRow(labels, version, 2);

    TextView notes = label(release.notes.trim().isEmpty() ? Lang.getString(R.string.FrogramNoReleaseNotes) : renderMarkdown(release.notes),
      15, Theme.getColor(ColorId.glassText), false);
    notes.setLinkTextColor(actionColor);
    notes.setLineSpacing(Screen.dp(3), 1);
    notes.setMovementMethod(LinkMovementMethod.getInstance());
    notes.setPadding(0, Screen.dp(10), 0, Screen.dp(8));
    ScrollView scroll = new ScrollView(activity) {
      @Override protected void onMeasure (int widthSpec, int heightSpec) {
        int screenHeight = activity.getResources().getDisplayMetrics().heightPixels;
        int maximum = Math.min(Screen.dp(300), screenHeight * 38 / 100);
        int limit = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? maximum : Math.min(maximum, MeasureSpec.getSize(heightSpec));
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
      }
    };
    View separator = new View(activity);
    separator.setBackgroundColor(ColorUtils.alphaColor(.10f, Theme.getColor(ColorId.glassText)));
    LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.separatorSize());
    line.topMargin = Screen.dp(16);
    content.addView(separator, line);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.addView(notes, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    addRow(content, scroll, 2);

    progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
    progress.setMax(1000);
    if (Build.VERSION.SDK_INT >= 21) {
      ColorStateList accent = ColorStateList.valueOf(actionColor);
      progress.setProgressTintList(accent);
      progress.setIndeterminateTintList(accent);
    }
    LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(4));
    progressParams.topMargin = Screen.dp(14);
    content.addView(progress, progressParams);
    status = label("", 13, Theme.getColor(ColorId.glassTextSecondary), false);
    status.setGravity(Gravity.CENTER);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    addRow(content, status, 10);

    primary = action(R.string.FrogramUpdateDownload, actionColor, () -> {
      if (updater.state() == AppUpdater.State.READY_TO_INSTALL) updater.installUpdate();
      else updater.downloadUpdate();
    });
    addRow(content, primary, 14);
    LinearLayout actions = new LinearLayout(activity);
    actions.setBaselineAligned(false);
    TextView later = action(R.string.FrogramUpdateLater, secondaryColor, () -> {
      updater.postponeUpdate();
      dismiss();
    });
    actions.addView(later, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    cancel = action(R.string.Cancel, secondaryColor, updater::cancelDownload);
    LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    cancelParams.setMarginStart(Screen.dp(8));
    actions.addView(cancel, cancelParams);
    addRow(content, actions, 8);

    dialog = new Dialog(activity, Theme.dialogTheme());
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
    dialog.setContentView(content);
    dialog.setOnDismissListener(ignored -> {
      if (glass != null) {
        glass.release();
        glass = null;
      }
      glassLabels.clear();
      updater.removeListener(this);
      dialog = null;
    });
    Window window = dialog.getWindow();
    GlassDialogStyle.styleWindow(window, GlassDialogStyle.DIM_REGULAR);
    dialog.show();
    if (window != null) window.setLayout(windowWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
    updater.addListener(this);
    refresh();
  }

  private TextView label (CharSequence text, int sp, int color, boolean medium) {
    TextView view = new TextView(activity);
    view.setText(text);
    view.setTextSize(sp);
    view.setTextColor(color);
    if (medium) view.setTypeface(Fonts.getRobotoMedium());
    glassLabels.put(view, color);
    return view;
  }

  private TextView action (int textId, int color, Runnable callback) {
    TextView view = label(Lang.getString(textId), 14, color, true);
    GlassDialogStyle.styleButton(view, color, false);
    view.setOnClickListener(v -> callback.run());
    return view;
  }

  private static void addRow (LinearLayout parent, View row, float gapDp) {
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    params.topMargin = Screen.dp(gapDp);
    parent.addView(row, params);
  }

  public void dismiss () { if (dialog != null) dialog.dismiss(); }

  private void refresh () {
    if (dialog == null) return;
    boolean downloading = updater.state() == AppUpdater.State.DOWNLOADING;
    boolean ready = updater.state() == AppUpdater.State.READY_TO_INSTALL;
    progress.setVisibility(downloading ? View.VISIBLE : View.GONE);
    progress.setIndeterminate(updater.isVerifying());
    long total = updater.totalBytesToDownload();
    long bytes = Math.min(updater.bytesDownloaded(), total);
    progress.setProgress(total > 0 ? (int) (bytes * 1000 / total) : 0);
    if (updater.lastError() != null) status.setText(updater.lastError());
    else if (updater.isVerifying()) status.setText(Lang.getString(R.string.FrogramUpdateVerifying));
    else if (downloading) status.setText(Strings.buildSize(bytes) + " / " + Strings.buildSize(total));
    else if (ready) status.setText(Lang.getString(R.string.FrogramUpdateReady));
    else status.setText(Strings.buildSize(total));
    boolean wasEnabled = primary.isEnabled();
    primary.setEnabled(!downloading);
    if (!wasEnabled && primary.isEnabled() && glass != null) glass.invalidateForeground();
    primary.setText(Lang.getString(ready ? R.string.FrogramUpdateInstall : R.string.FrogramUpdateDownload));
    cancel.setVisibility(downloading ? View.VISIBLE : View.GONE);
  }

  @Override public void onAppUpdateStateChanged (int state, int oldState, boolean isApk) { refresh(); }
  @Override public void onAppUpdateDownloadProgress (long downloaded, long total) { refresh(); }

  private static CharSequence renderMarkdown (String markdown) {
    SpannableStringBuilder result = new SpannableStringBuilder();
    for (String raw : markdown.replace("\r", "").split("\n", -1)) {
      Matcher changelog = FULL_CHANGELOG.matcher(raw.trim());
      if (changelog.matches()) {
        int start = result.length();
        result.append(Lang.getString(R.string.FrogramFullChangelog));
        result.setSpan(new URLSpan(changelog.group(1)), start, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        result.append('\n');
        continue;
      }
      boolean heading = raw.matches("^#{1,6}\\s+.*");
      String line = raw.replaceFirst("^#{1,6}\\s+", "").replaceFirst("^\\s*[-*]\\s+", "• ");
      int start = result.length();
      Matcher matcher = INLINE.matcher(line);
      int last = 0;
      while (matcher.find()) {
        result.append(line, last, matcher.start());
        int spanStart = result.length();
        Object span;
        if (matcher.group(1) != null) { result.append(matcher.group(1)); span = new StyleSpan(Typeface.BOLD); }
        else if (matcher.group(2) != null) { result.append(matcher.group(2)); span = new TypefaceSpan("monospace"); }
        else { result.append(matcher.group(3)); span = new URLSpan(matcher.group(4)); }
        result.setSpan(span, spanStart, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        last = matcher.end();
      }
      result.append(line, last, line.length());
      if (heading && result.length() > start) {
        result.setSpan(new StyleSpan(Typeface.BOLD), start, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        result.setSpan(new RelativeSizeSpan(1.1f), start, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      }
      result.append('\n');
    }
    return result;
  }
}
