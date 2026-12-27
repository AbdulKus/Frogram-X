"""Checks that horizontal message swipes update glass backdrops every frame while idle animations run at 20 FPS (50ms)."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
MESSAGE_VIEW = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/MessageView.java"
MESSAGE_GROUP = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/MessageViewGroup.java"
TOUCH_HELPER = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/CustomTouchHelper.java"
TOUCH_CALLBACK = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/MessagesTouchHelperCallback.java"
SWIPE_HELPER = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/MessageQuickActionSwipeHelper.java"


class GlassSwipeSmoothnessTest(unittest.TestCase):
    def test_horizontal_swipe_bypasses_idle_throttle_while_idle_keeps_20fps(self):
        mv = MESSAGE_VIEW.read_text(encoding="utf-8")
        mvg = MESSAGE_GROUP.read_text(encoding="utf-8")
        helper = TOUCH_HELPER.read_text(encoding="utf-8")
        callback = TOUCH_CALLBACK.read_text(encoding="utf-8")
        swipe = SWIPE_HELPER.read_text(encoding="utf-8")

        for src, expr in (
            (mv, "float currentTranslation = msg.getTranslation();"),
            (mv, "boolean translationChanged = glassBitmap == null || glassBitmapTranslation != currentTranslation;"),
            (mv, "boolean needRedraw = sizeChanged || glassBitmapDirty || translationChanged || (glassContentInvalidated && (navigating || remaining <= 0));"),
            (mvg, "float currentTranslation = messageView.getMessage().getTranslation();"),
            (mvg, "boolean translationChanged = glassBitmap == null || glassBitmapTranslation != currentTranslation;"),
            (mvg, "boolean needRedraw = sizeChanged || glassBitmapDirty || translationChanged || (glassContentInvalidated && (navigating || remaining <= 0));"),
        ):
            self.assertIn(expr, src)

        self.assertIn("private static final long GLASS_CONTENT_REFRESH_MS = 50L;", mv)
        self.assertIn("private static final long GLASS_CONTENT_REFRESH_MS = 50L;", mvg)
        self.assertIn("public void onSwipeChanged (", helper)
        self.assertIn("mCallback.onSwipeChanged(mRecyclerView, viewHolder, mDx, mDy, mActionState, true);", helper)
        self.assertIn("mCallback.onSwipeChanged(mRecyclerView, mViewHolder, mX, mY, mActionState, false);", helper)
        self.assertIn("public void onSwipeChanged (", callback)
        self.assertIn("((MessagesRecyclerView) recyclerView).invalidateBackdropFromChild(holder.itemView);", callback)
        self.assertIn("lastAppliedTranslation == message.getTranslation()", swipe)

        javac, java = shutil.which("javac"), shutil.which("java")
        self.assertIsNotNone(javac, "JDK required")
        with tempfile.TemporaryDirectory(prefix="frogram-swipe-glass-") as directory:
            target = Path(directory) / "GlassSwipeRegression.java"
            target.write_text(FIXTURE, encoding="utf-8")
            compiled = subprocess.run([javac, str(target)], capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            result = subprocess.run([java, "-cp", directory, "GlassSwipeRegression"], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("Glass swipe smoothness passed", result.stdout)


FIXTURE = r"""
public class GlassSwipeRegression {
  static void check(boolean ok, String msg) { if (!ok) throw new AssertionError(msg); }
  static final long GLASS_CONTENT_REFRESH_MS = 50L;
  static class Row {
    Object glassBitmap = new Object();
    boolean navigating;
    boolean sizeChanged, glassBitmapDirty, glassContentInvalidated;
    float glassBitmapTranslation;
    long lastGlassBitmapTime;

    boolean step(long now, float currentTranslation, boolean idleInvalidation) {
      if (idleInvalidation) glassContentInvalidated = true;
      long remaining = GLASS_CONTENT_REFRESH_MS - (now - lastGlassBitmapTime);
      boolean translationChanged = glassBitmap == null || glassBitmapTranslation != currentTranslation;
      boolean needRedraw = sizeChanged || glassBitmapDirty || translationChanged || (glassContentInvalidated && (navigating || remaining <= 0));
      if (needRedraw) {
        glassBitmapDirty = false;
        glassContentInvalidated = false;
        glassBitmapTranslation = currentTranslation;
        lastGlassBitmapTime = now;
      }
      return needRedraw;
    }
  }
  public static void main(String[] args) {
    Row r = new Row();
    check(r.step(1000L, 4f, true), "initial swipe frame must draw immediately");
    check(r.step(1016L, 12f, true), "16ms swipe frame must bypass 50ms throttle");
    check(r.step(1033L, 24f, true), "33ms swipe frame must bypass 50ms throttle");
    check(!r.step(1050L, 24f, true), "stationary idle invalidation must still throttle within 50ms");
    check(!r.step(1070L, 24f, true), "still inside 50ms cooldown from t=1033");
    check(r.step(1084L, 24f, false), "cooldown expires at +50ms with no new swipe");
    check(r.step(1100L, 0f, true), "snap-back to 0 must update immediately");
    r.navigating = true;
    check(r.step(1116L, 0f, true), "new photo must reach glass during page motion");
    check(!r.step(1132L, 0f, false), "unchanged rows must reuse captures");
    r.navigating = false;
    check(!r.step(1148L, 0f, true), "restore idle budget after navigation");
    System.out.println("Glass swipe smoothness passed");
  }
}
"""


if __name__ == "__main__":
    unittest.main()
