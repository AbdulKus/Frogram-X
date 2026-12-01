"""Regression tests for full-screen glass drawer navigation, start-edge motion, and card styling."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from test_pinned_previews import method

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'app/src/main/java/org/thunderdog/challegram'


class GlassDrawerTest(unittest.TestCase):
    def test_start_edge_direction_and_drawer_open_progress(self):
        nav_src = (JAVA / 'navigation/NavigationController.java').read_text()
        need_rtl = method(nav_src, 'private boolean needRtl (')
        set_open = method(nav_src, 'void setDrawerOpenFactor (')
        source = FIXTURE.replace('NEED_RTL_METHOD', need_rtl).replace('SET_DRAWER_FACTOR_METHOD', set_open)
        with tempfile.TemporaryDirectory(prefix='frogram-drawer-nav-') as directory:
            target = Path(directory) / 'DrawerNavRegression.java'
            target.write_text(source)
            compiled = subprocess.run([shutil.which('javac'), str(target)], capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            result = subprocess.run([shutil.which('java'), '-cp', directory, target.stem], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_drawer_lifecycle_and_no_legacy_overlay_recursion(self):
        drawer_src = (JAVA / 'navigation/DrawerController.java').read_text()
        nav_src = (JAVA / 'navigation/NavigationController.java').read_text()
        stack_src = (JAVA / 'navigation/NavigationStack.java').read_text()
        proc_src = (JAVA / 'navigation/NavigationProcessor.java').read_text()
        header_src = (JAVA / 'navigation/HeaderView.java').read_text()

        # Constructor must stay safe before a Tdlib instance is attached to BaseActivity.
        self.assertIn('super(context, null);', method(drawer_src, 'public DrawerController ('))
        self.assertIn('return true;', method(drawer_src, 'protected boolean usesGlassPageHeader ('))
        self.assertIn('return true;', method(drawer_src, 'protected boolean usesSettingsCards ('))
        self.assertIn('return true;', method(drawer_src, 'public boolean usesStartEdgeNavigation ('))
        self.assertIn('return true;', method(drawer_src, 'public boolean preventDestroyOnPop ('))
        self.assertIn('return true;', method(drawer_src, 'public boolean removeFromStackAfterForwardTransition ('))
        self.assertIn('return 0;', method(drawer_src, 'protected int getFloatingButtonId ('))
        self.assertIn('resetScrollToTop();', method(drawer_src, 'public void prepareForOpen ('))

        # Closing via NavigationController.navigateBack must never recurse through hideContextualPopups().
        hide_popups = method(nav_src, 'final void hideContextualPopups (')
        self.assertNotIn('.close(', hide_popups)

        # Popping a persistent DrawerController must remove it without destroying it, and HeaderView must mirror RTL symmetrically.
        self.assertIn('!c.preventDestroyOnPop()', method(stack_src, 'public ViewController<?> destroy (int index)'))
        self.assertIn('!next.preventDestroyOnPop()', method(proc_src, 'public void setPrevAsCurrent ('))
        self.assertIn('forceRtlAnimation != Lang.rtl()', header_src)

        # Canceling a partial open swipe must pop DrawerController before clearing header preview so the menu button returns.
        finish_tx = method(nav_src, 'private void finishTransaction (')
        cancel_block = finish_tx.split('case FINISH_DRAWER_OPEN_CANCEL:')[1].split('break;')[0]
        self.assertLess(cancel_block.index('processor.cancelDrawerOpen()'), cancel_block.index('headerView.clearPreview()'))

        self.assertFalse((JAVA / 'navigation/DrawerHeaderView.java').exists())
        self.assertFalse((JAVA / 'navigation/DrawerContentView.java').exists())


FIXTURE = '''public class DrawerNavRegression {
  static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }
  static class Lang {
    static boolean mirror;
    static boolean rtl() { return mirror; }
  }
  static class MathUtils {
    static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }
  }
  static class GlassTransition {
    float progress = -1f;
    boolean isActive() { return true; }
    void setProgress(float p) { progress = p; }
  }
  boolean forceRtlAnimation;
  boolean isAnimating = true;
  boolean previewingForwardDrawer = true;
  boolean translatingForward = true;
  float translationFactor = 1f;
  float lastLeftX, lastRightX;
  int currentWidth = 1080;
  float currentPrevWidth = -(1080f / 3.5f);
  GlassTransition glassTransition = new GlassTransition();

  NEED_RTL_METHOD
  SET_DRAWER_FACTOR_METHOD

  void setFactor(float factor) {
    translationFactor = MathUtils.clamp(factor);
    glassTransition.setProgress(translatingForward ? 1f - translationFactor : translationFactor);
    float px = currentWidth * translationFactor;
    float px2 = (1f - translationFactor) * currentPrevWidth;
    if (needRtl()) {
      lastRightX = -px;
      lastLeftX = -px2;
    } else {
      lastRightX = px;
      lastLeftX = px2;
    }
  }

  public static void main(String[] args) {
    for (boolean rtl : new boolean[] {false, true}) {
      Lang.mirror = rtl;
      DrawerNavRegression nav = new DrawerNavRegression();
      // Start-edge drawer always enables forceRtl relative to locale direction.
      nav.forceRtlAnimation = true;
      check(nav.needRtl() == !rtl, "start-edge drawer direction wrong for rtl=" + rtl);

      float prevOpen = 0f;
      for (int step = 0; step <= 20; step++) {
        float open = step / 20f;
        nav.setDrawerOpenFactor(open);
        check(Math.abs(nav.glassTransition.progress - open) < 1e-5f, "glass progress diverged");
        check(Math.abs(nav.translationFactor - (1f - open)) < 1e-5f, "translationFactor diverged");
        if (step == 0) {
          check(Math.abs(nav.lastRightX - (rtl ? 1080f : -1080f)) < 0.5f, "closed drawer not off start edge");
          check(Math.abs(nav.lastLeftX) < 0.5f, "main screen shifted while drawer closed");
        } else if (step == 20) {
          check(Math.abs(nav.lastRightX) < 0.5f, "open drawer not centered");
          check((rtl ? nav.lastLeftX < -200f : nav.lastLeftX > 200f), "main screen did not parallax off opposite edge");
        }
        check(open >= prevOpen, "monotonicity check");
        prevOpen = open;
      }

      // Standard forward/back navigation keeps locale edge behavior.
      nav.forceRtlAnimation = false;
      check(nav.needRtl() == rtl, "standard navigation direction broken for rtl=" + rtl);
    }
  }
}
'''

if __name__ == '__main__':
    unittest.main()
