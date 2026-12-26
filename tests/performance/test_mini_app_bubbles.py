"""Verify MiniAppBubbleMath curves, stacking, dismiss hit-testing and overlay wiring."""
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
MATH = ROOT / 'app/src/main/java/org/thunderdog/challegram/ui/miniapp/MiniAppBubbleMath.java'
HEADER = ROOT / 'app/src/main/java/org/thunderdog/challegram/ui/miniapp/MiniAppHeaderView.java'
OVERLAY = ROOT / 'app/src/main/java/org/thunderdog/challegram/ui/miniapp/MiniAppOverlayController.java'
MINI_APP = ROOT / 'app/src/main/java/org/thunderdog/challegram/ui/MiniAppController.java'


class MiniAppBubblesTest(unittest.TestCase):
    def test_bubble_math_and_morph_intermediates(self):
        driver = r'''
import org.thunderdog.challegram.ui.miniapp.MiniAppBubbleMath;

public class MiniAppBubbleDriver {
  static void eq (float a, float b, float eps, String msg) {
    assert Math.abs(a - b) <= eps : msg + " (got " + a + ", expected " + b + ")";
  }
  public static void main (String[] args) {
    // Open shell scale interpolates smoothly from 0.90 to 1.00.
    eq(MiniAppBubbleMath.openShellScaleX(0f), 0.90f, 1e-4f, "open start");
    eq(MiniAppBubbleMath.openShellScaleX(1f), 1.00f, 1e-4f, "open end");
    float midScale = MiniAppBubbleMath.openShellScaleX(0.5f);
    assert midScale > 0.95f && midScale < 1.00f : "easeOut midpoint";

    // Minimize corner radius reaches exact circle radius by the end.
    eq(MiniAppBubbleMath.morphCornerRadius(0f, 0f, 156f), 0f, 1e-4f, "radius start");
    eq(MiniAppBubbleMath.morphCornerRadius(1f, 0f, 156f), 78f, 1e-4f, "radius circle");
    float midR = MiniAppBubbleMath.morphCornerRadius(0.35f, 0f, 156f);
    assert midR > 20f && midR < 78f : "radius mid";

    // Header fades controls before chevron, chevron before shell; avatar fades in as WebView fades out.
    eq(MiniAppBubbleMath.headerControlsAlpha(0f), 1f, 1e-4f, "controls visible");
    eq(MiniAppBubbleMath.headerControlsAlpha(0.35f), 0f, 1e-4f, "controls gone");
    assert MiniAppBubbleMath.headerChevronAlpha(0.30f) > 0.1f : "chevron lingers";
    eq(MiniAppBubbleMath.headerChevronAlpha(0.60f), 0f, 1e-4f, "chevron gone");
    assert MiniAppBubbleMath.headerShellAlpha(0.35f) > 0.1f : "shell lingers";
    eq(MiniAppBubbleMath.headerShellAlpha(0.60f), 0f, 1e-4f, "shell gone");

    eq(MiniAppBubbleMath.contentAlpha(0f), 1f, 1e-4f, "content visible");
    eq(MiniAppBubbleMath.contentAlpha(1f), 0f, 1e-4f, "content hidden");
    eq(MiniAppBubbleMath.avatarOverlayAlpha(0f), 0f, 1e-4f, "avatar hidden");
    eq(MiniAppBubbleMath.avatarOverlayAlpha(1f), 1f, 1e-4f, "avatar visible");
    float crossMid = MiniAppBubbleMath.contentAlpha(0.5f) + MiniAppBubbleMath.avatarOverlayAlpha(0.5f);
    assert crossMid > 0.5f && crossMid < 1.5f : "smooth cross-fade overlap";

    // Scrim fades out cleanly on both close and minimize.
    eq(MiniAppBubbleMath.scrimAlpha(0f, 0f), 0f, 1e-4f, "scrim closed");
    eq(MiniAppBubbleMath.scrimAlpha(1f, 1f), 0f, 1e-4f, "scrim minimized");
    eq(MiniAppBubbleMath.scrimAlpha(1f, 0f), 0.34f, 1e-4f, "scrim open");

    // Bubble stacking stays inside [minY, maxY] and flips upward near the bottom.
    eq(MiniAppBubbleMath.stackBubbleY(400f, 0, 150, 24, 200f, 1800f, 3), 400f, 1e-4f, "slot 0");
    eq(MiniAppBubbleMath.stackBubbleY(400f, 1, 150, 24, 200f, 1800f, 3), 574f, 1e-4f, "slot 1 down");
    eq(MiniAppBubbleMath.stackBubbleY(400f, 2, 150, 24, 200f, 1800f, 3), 748f, 1e-4f, "slot 2 down");
    eq(MiniAppBubbleMath.stackBubbleY(1750f, 1, 150, 24, 200f, 1800f, 3), 1576f, 1e-4f, "slot 1 flips up");
    eq(MiniAppBubbleMath.stackBubbleY(1750f, 2, 150, 24, 200f, 1800f, 3), 1402f, 1e-4f, "slot 2 flips up");

    // Dismiss zone hit-test uses circular capture radius.
    assert MiniAppBubbleMath.isInDismissZone(540f, 2100f, 540f, 2120f, 200f);
    assert !MiniAppBubbleMath.isInDismissZone(540f, 1800f, 540f, 2120f, 200f);

    // Ambient header backdrop smoothing & dominant color blending.
    int[] split = {0xffff0000, 0xffff0000, 0xff0000ff, 0xff0000ff};
    int[] smoothed = MiniAppBubbleMath.smoothHorizontalColors(split, 2);
    int leftRed = (smoothed[0] >> 16) & 0xff;
    int midRed = (smoothed[1] >> 16) & 0xff;
    int midBlue = smoothed[2] & 0xff;
    assert leftRed > midRed : "edge stays warmer than blended middle";
    assert midRed > 30 && midBlue > 30 : "middle blends left and right hues";
    int dom = MiniAppBubbleMath.blendDominantColor(split, 0xff000000);
    assert Math.abs(((dom >> 16) & 0xff) - 128) <= 1 : "dominant red channel";
    assert Math.abs((dom & 0xff) - 128) <= 1 : "dominant blue channel";

    // Adaptive light veil is airy on bright headers and protective on dark headers.
    float lightBright = MiniAppBubbleMath.miniAppLightVeil(0.9f);
    float lightDark = MiniAppBubbleMath.miniAppLightVeil(0.05f);
    assert lightBright < lightDark && lightBright <= 0.40f && lightDark >= 0.58f : "light veil range";

    // Real-time vertical extension field matches bottom row 1:1 and blurs upward into dominant tone.
    int fw = 32, fh = 16;
    int[] sharp = new int[fw];
    for (int x = 0; x < fw; x++) {
      sharp[x] = x < fw / 2 ? 0xffff0000 : 0xff0000ff;
    }
    int[] field = new int[fw * fh];
    int domColor = MiniAppBubbleMath.blendDominantColor(sharp, 0xff000000);
    MiniAppBubbleMath.buildVerticalExtensionField(sharp, fw, fh, domColor, field);
    assert field[(fh - 1) * fw] == 0xffff0000 : "seam left pixel exact";
    assert field[(fh - 1) * fw + fw - 1] == 0xff0000ff : "seam right pixel exact";
    int topLeft = field[0];
    int topRight = field[fw - 1];
    assert Math.abs(((topLeft >> 16) & 0xff) - ((topRight >> 16) & 0xff)) <= 2 : "top melts to uniform dominant color";
    assert Math.abs(((topLeft >> 16) & 0xff) - 127) <= 2 : "top dominant red";
    int midRowLeft = field[(fh / 2) * fw + fw / 2 - 1];
    assert ((midRowLeft >> 16) & 0xff) > 40 && (midRowLeft & 0xff) > 40 : "mid row smoothly blends colors";

    // LRU eviction picks oldest minimized session without reordering bubble stack.
    boolean[] minimized = {true, true, false, true};
    long[] usedAt = {300L, 100L, 10L, 200L};
    assert MiniAppBubbleMath.pickOldestMinimizedIndex(minimized, usedAt) == 1 : "oldest minimized index";
    eq(MiniAppBubbleMath.clampRevealOffset(-20f, 180f), 0f, 1e-4f, "clamp min");
    eq(MiniAppBubbleMath.clampRevealOffset(240f, 180f), 180f, 1e-4f, "clamp max");
  }
}
'''
        with tempfile.TemporaryDirectory(prefix='miniapp-bubble-') as folder:
            driver_path = Path(folder) / 'MiniAppBubbleDriver.java'
            driver_path.write_text(driver)
            subprocess.run(['javac', '-d', folder, str(MATH), str(driver_path)], check=True)
            subprocess.run(['java', '-ea', '-cp', folder, 'MiniAppBubbleDriver'], check=True)

    def test_header_and_overlay_structure(self):
        header = HEADER.read_text()
        overlay = OVERLAY.read_text()
        mini_app = MINI_APP.read_text()

        # Requested header layout: Close, Back, Title/Subtitle on start; chevron-down Minimize on end.
        self.assertIn('baseline_close_24', header)
        self.assertIn('baseline_arrow_back_24', header)
        self.assertIn('baseline_keyboard_arrow_down_24', header)
        self.assertIn('GlassRippleDrawable', header)
        self.assertIn('GlassPageHeader', header)

        # Overlay hosts live WebViews, reuses PipSpringMath + DampedSpring, supports dismiss target.
        self.assertIn('PipSpringMath.pickRightEdge', overlay)
        self.assertIn('DampedSpring', overlay)
        self.assertIn('DismissTargetView', overlay)
        self.assertIn('MiniAppBubbleMath.morphCornerRadius', overlay)
        self.assertIn('MiniAppHeaderBackdropView', overlay)
        self.assertIn('ScrollRevealHost', overlay)
        self.assertIn('pickOldestMinimizedIndex', overlay)

        # Bubble stack order must never reorder inside minimizeSession or restoreSession.
        min_block = overlay.split('private void minimizeSession (', 1)[1].split('private void restoreSession (', 1)[0]
        res_block = overlay.split('private void restoreSession (', 1)[1].split('private void animateOpen (', 1)[0]
        self.assertNotIn('sessions.remove(', min_block)
        self.assertNotIn('sessions.add(0', min_block)
        self.assertNotIn('sessions.remove(', res_block)
        self.assertNotIn('sessions.add(0', res_block)

        # MiniAppController supports host close/minimize, header color hints and back-button history.
        self.assertIn('interface MiniAppHost', mini_app)
        self.assertIn('canWebViewGoBack()', mini_app)
        self.assertIn('web_app_open_tg_link', mini_app)
        self.assertIn('web_app_set_header_color', mini_app)


if __name__ == '__main__':
    unittest.main()
