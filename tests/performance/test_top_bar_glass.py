"""Checks TopBarView floating glass alignment, capsule geometry, and semantic color preservation."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
TOP_BAR = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/TopBarView.java"
ADAPTIVE = ROOT / "app/src/main/java/org/thunderdog/challegram/widget/GlassAdaptiveForeground.java"
COLLAPSE = ROOT / "app/src/main/java/org/thunderdog/challegram/widget/CollapseListView.java"
PINNED = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/PinnedMessagesBar.java"
MESSAGES = ROOT / "app/src/main/java/org/thunderdog/challegram/ui/MessagesController.java"
RIPPLE = ROOT / "app/src/main/java/org/thunderdog/challegram/widget/GlassRippleDrawable.java"


class TopBarGlassTest(unittest.TestCase):
    def test_floating_top_bar_geometry_and_semantic_destructive_tint(self):
        top_bar = TOP_BAR.read_text(encoding="utf-8")
        adaptive = ADAPTIVE.read_text(encoding="utf-8")
        collapse = COLLAPSE.read_text(encoding="utf-8")
        pinned = PINNED.read_text(encoding="utf-8")
        messages = MESSAGES.read_text(encoding="utf-8")
        ripple = RIPPLE.read_text(encoding="utf-8")

        # Dismiss centers at 4dp + 44dp/2 = 26dp from glass start, matching BackHeaderButton.
        self.assertIn("FLOATING_HEIGHT_DP = 44f;", top_bar)
        self.assertIn("FLOATING_DISMISS_START_DP = 4f;", top_bar)
        self.assertIn("FLOATING_DISMISS_WIDTH_DP = 44f;", top_bar)
        self.assertIn("FLOATING_CONTENT_START_DP = 52f;", top_bar)
        self.assertIn("new PillDrawable(", top_bar)
        self.assertIn("new GlassRippleDrawable(ripple, true)", top_bar)
        self.assertIn("ColorId.glassActive", top_bar)
        self.assertIn("ColorId.textNegative", top_bar)
        self.assertIn("preservesSemanticColor ()", top_bar)

        # GlassRippleDrawable keeps compact feedback circular even on 38dp rows.
        self.assertIn("Math.min(Math.min(bounds.width(), bounds.height()), Screen.dp(GlassStyle.CONTROL_SIZE_DP))", ripple)

        # Destructive TopBarView actions do not turn white on white backdrops.
        self.assertIn("view instanceof TopBarView.ActionButton && ((TopBarView.ActionButton) view).preservesSemanticColor()", adaptive)

        # Floating surface state propagates cleanly into TopBarView and PinnedMessagesBar.
        self.assertIn("((TopBarView) entry.view).setFloatingSurface(enabled);", collapse)
        self.assertIn("showAllButton.setFloatingSurface(enabled);", pinned)
        self.assertIn("showAllButton.setEndReservedWidth(", pinned)
        self.assertIn("TopBarView.FLOATING_HEIGHT_DP", messages)
        self.assertIn("actionView.refreshTheme()", messages)


if __name__ == "__main__":
    unittest.main()
