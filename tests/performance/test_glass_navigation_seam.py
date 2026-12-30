"""Horizontal page transitions must feather the backdrop seam inside shared glass pills."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
TRANSITION = ROOT / 'app/src/main/java/org/thunderdog/challegram/navigation/GlassNavigationTransition.java'
GLASS = ROOT / 'app/src/main/java/org/thunderdog/challegram/widget/ChatGlassDrawable.java'


class GlassNavigationSeamTest(unittest.TestCase):
    def test_backdrop_seam_feathers_with_overscan_and_endpoint_taper(self):
        t_src = TRANSITION.read_text(encoding='utf-8')
        g_src = GLASS.read_text(encoding='utf-8')

        self.assertIn('public void drawNavigationBackdrop (Canvas canvas, RectF bounds, float pageX, int pageWidth, float opacity, float expandLeft, float expandRight)', g_src)
        self.assertIn('canvas.clipRect(pageX - expandLeft, bounds.top, pageX + pageWidth + expandRight, bounds.bottom);', g_src)

        fn = t_src.split('private void drawBackdrops (', 1)[1].split('public void finish ()', 1)[0]
        self.assertIn('float feather = Math.min(Screen.dp(SEAM_FEATHER_DP), Math.min(seamX - area.left, area.right - seamX));', fn)
        self.assertIn('if (feather <= 0f || front.page.getAlpha() <= 0f || back.page.getAlpha() <= 0f)', fn)
        self.assertIn('canvas.saveLayer(area, null);', fn)
        self.assertIn('seamMaskPaint.setXfermode(seamDstIn);', fn)
        self.assertIn('seamMaskMatrix.setScale(feather * 2f, 1f);', fn)
        self.assertIn('seamMaskMatrix.postTranslate(seamX - feather, 0f);', fn)


if __name__ == '__main__':
    unittest.main()
