"""Exercise shared glass dialog color contrast, sizing and adaptive label guards."""
from pathlib import Path
import subprocess
import tempfile
import unittest

from test_pinned_previews import method

JAVA = Path(__file__).resolve().parents[2] / 'app/src/main/java/org/thunderdog/challegram'


class GlassDialogStyleTest(unittest.TestCase):
    def test_glass_dialog_style_contract(self):
        palette = (JAVA / 'util/GlassPalette.java').read_text()
        style = (JAVA / 'widget/GlassDialogStyle.java').read_text()
        update = (JAVA / 'ui/AppUpdateDialog.java').read_text()
        msg_dialog = (JAVA / 'ui/MessageDialogStyle.java').read_text()
        base = (JAVA / 'BaseActivity.java').read_text()
        mini = (JAVA / 'ui/MiniAppController.java').read_text()

        # Shared glass helper must wire both AppUpdateDialog, MessageDialogStyle and AlertDialog.
        self.assertIn('GlassDialogStyle.attachGlass', update)
        self.assertIn('GlassDialogStyle.styleWindow', update)
        self.assertIn('GlassDialogStyle.styleButton', update)
        self.assertIn('glass.release()', update)
        self.assertIn('GlassDialogStyle.attachGlass', msg_dialog)
        self.assertIn('owner.context().getWindow()', msg_dialog)
        self.assertIn('GlassDialogStyle.styleAlertDialog', base)
        self.assertIn('showAlert(new AlertDialog.Builder', mini)
        # Secondary/Cancel buttons must use crisp glassText, not dim glassIcon which reads as disabled.
        self.assertIn('int secondaryColor = theme.getColor(ColorId.glassText);', style)
        self.assertIn('int secondaryColor = Theme.getColor(ColorId.glassText);', update)
        self.assertIn('Theme.getColor(ColorId.glassText), false, panel::dismiss', msg_dialog)

        # Compile and run the real actionColor, dialogWidth, buttonTextColor and applyLabels logic.
        palette_body = '\n'.join(palette.splitlines()[3:])
        code = '\n'.join([
            method(style, 'public static int actionColor ('),
            method(style, 'public static int dialogWidth ('),
            method(style, 'public static void applyLabels ('),
        ])
        with tempfile.TemporaryDirectory(prefix='glass-dialog-') as folder:
            (Path(folder) / 'GlassPalette.java').write_text(
                'package org.thunderdog.challegram.util;\n' + palette_body
            )
            fixture = Path(folder) / 'GlassDialogCheck.java'
            fixture.write_text(FIXTURE.replace('PRODUCTION', code))
            subprocess.run(['javac', '-d', folder, str(Path(folder) / 'GlassPalette.java'), str(fixture)], check=True)
            subprocess.run(['java', '-ea', '-cp', folder, 'GlassDialogCheck'], check=True)


FIXTURE = r'''
import java.util.WeakHashMap;
import org.thunderdog.challegram.util.GlassPalette;

public class GlassDialogCheck {
  static class ColorId { static final int glassActive = 1, glassText = 2, filling = 3; }
  static class ThemeDelegate {
    final int active, text, filling;
    final boolean dark;
    ThemeDelegate(int active, int text, int filling, boolean dark) {
      this.active = active; this.text = text; this.filling = filling; this.dark = dark;
    }
    int getColor(int id) { return id == ColorId.glassActive ? active : id == ColorId.glassText ? text : filling; }
    boolean isDark() { return dark; }
  }
  static class ColorUtils {
    static int fromToArgb(int from, int to, float factor) { return GlassPalette.blend(from, to, factor); }
  }
  static class DisplayMetrics { int widthPixels; DisplayMetrics(int w) { widthPixels = w; } }
  static class Resources { DisplayMetrics getDisplayMetrics() { return new DisplayMetrics(metricsWidth); } }
  static class Context { Resources getResources() { return new Resources(); } }
  static class Screen { static float density = 3f; static int dp(float v) { return Math.round(v * density); } }
  static class ChatGlassDrawable {}
  static class TextView {
    boolean enabled = true;
    int color;
    boolean isEnabled() { return enabled; }
  }
  static class GlassAdaptiveForeground {
    static final int BRIGHT_INK = 0xffffffff;
    static int applied;
    static void applyLabel(ChatGlassDrawable d, TextView tv, int base, int bright) {
      applied++;
      tv.color = bright;
    }
  }
  static int metricsWidth;
  PRODUCTION
  public static void main(String[] args) {
    // Low-contrast accent on tinted pill falls back to glassText.
    ThemeDelegate lowContrast = new ThemeDelegate(0xffeef2f5, 0xff111111, 0xffffffff, false);
    assert actionColor(lowContrast) == 0xff111111;
    // Strong high-contrast accents keep glassActive; borderline accents fall back to glassText.
    ThemeDelegate borderLightBlue = new ThemeDelegate(0xff1c6fd5, 0xff111827, 0xffffffff, false);
    assert actionColor(borderLightBlue) == 0xff111827;
    ThemeDelegate deepLightBlue = new ThemeDelegate(0xff0b57b7, 0xff111827, 0xffffffff, false);
    assert actionColor(deepLightBlue) == 0xff0b57b7;
    ThemeDelegate darkWhite = new ThemeDelegate(0xffffffff, 0xffffffff, 0xff000000, true);
    assert actionColor(darkWhite) == 0xffffffff;
    ThemeDelegate darkBlue = new ThemeDelegate(0xff52a8ff, 0xffffffff, 0xff101824, true);
    assert actionColor(darkBlue) == 0xff52a8ff;
    // Dialog width clamps to maxDp on wide displays and leaves horizontal margin on narrow displays.
    metricsWidth = Screen.dp(360);
    assert dialogWidth(new Context(), 400f, 48f) == Screen.dp(312);
    assert dialogWidth(new Context(), 420f, 32f) == Screen.dp(328);
    metricsWidth = Screen.dp(800);
    assert dialogWidth(new Context(), 400f, 48f) == Screen.dp(400);
    assert dialogWidth(new Context(), 420f, 32f) == Screen.dp(420);
    // Adaptive label tinting must skip disabled buttons so their disabled state color stays dimmed.
    WeakHashMap<TextView, Integer> labels = new WeakHashMap<>();
    TextView enabled = new TextView();
    TextView disabled = new TextView();
    disabled.enabled = false;
    labels.put(enabled, 0xff8899aa);
    labels.put(disabled, 0xff8899aa);
    applyLabels(new ChatGlassDrawable(), labels);
    assert GlassAdaptiveForeground.applied == 1;
    assert enabled.color == 0xffffffff;
    assert disabled.color == 0;
  }
}
'''
