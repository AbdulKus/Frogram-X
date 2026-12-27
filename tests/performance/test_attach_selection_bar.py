"""Expanded floating attach sheets (e.g. Gallery without compression) must reveal the selection/send capsule."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
MEDIA_LAYOUT = ROOT / 'app/src/main/java/org/thunderdog/challegram/component/attach/MediaLayout.java'


class AttachSelectionBarTest(unittest.TestCase):
    def test_floating_bar_tracks_counter_factor_when_expanded(self):
        src = MEDIA_LAYOUT.read_text()
        update_bar = src.split('private void updateBarPosition () {', 1)[1].split('private ValueAnimator bottomBarAnimator;', 1)[0]
        self.assertIn('float factor = Math.max(bottomBarFactor, counterFactor);', update_bar)
        self.assertIn(
            'float slideY = (1f - factor) * (bottomBar.getFloatingCapsuleHeight() + bottomBar.getFloatingBottomMargin() + Screen.dp(12f));',
            update_bar,
        )
        self.assertNotIn('(1f - bottomBarFactor) * (bottomBar.getFloatingCapsuleHeight()', update_bar)

    def test_floating_counter_controls_align_inside_capsule(self):
        src = MEDIA_LAYOUT.read_text()
        prepare = src.split('private void prepareCounter () {', 1)[1].split('private boolean allowSpoiler;', 1)[0]
        self.assertIn('final int sideInset = floatingStyle ? Screen.dp(GlassStyle.SIDE_DP) : 0;', prepare)
        self.assertIn('final int capsuleHeight = floatingStyle ? bottomBar.getFloatingCapsuleHeight() : Screen.dp(53f);', prepare)
        self.assertIn('final int verticalGravity = floatingStyle ? Gravity.BOTTOM : Gravity.TOP;', prepare)
        self.assertIn('final int childHeight = floatingStyle ? capsuleHeight : ViewGroup.LayoutParams.MATCH_PARENT;', prepare)
        self.assertIn('params.rightMargin = sideInset;', prepare)
        self.assertIn('params.leftMargin = sideInset;', prepare)
        self.assertIn('counterView.setTextTop(Screen.dp(33f));', prepare)

        set_spoiler = src.split('private void setAllowSpoiler (boolean allowSpoiler) {', 1)[1].split('public void setNeedSpoiler', 1)[0]
        self.assertIn('int sideInset = floatingStyle ? Screen.dp(GlassStyle.SIDE_DP) : 0;', set_spoiler)
        self.assertIn('sideInset + (allowSpoiler ? Screen.dp(55f) + Screen.dp(48f) : Screen.dp(55f))', set_spoiler)


if __name__ == '__main__':
    unittest.main()
