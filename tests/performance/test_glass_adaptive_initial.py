"""Initial white backdrop must refresh adaptive button colors without waiting for touch."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

from test_pinned_previews import method

ROOT = Path(__file__).resolve().parents[2]
DRAWABLE = ROOT / "app/src/main/java/org/thunderdog/challegram/widget/ChatGlassDrawable.java"
FOREGROUND = ROOT / "app/src/main/java/org/thunderdog/challegram/widget/GlassAdaptiveForeground.java"
MESSAGES = ROOT / "app/src/main/java/org/thunderdog/challegram/ui/MessagesController.java"
TRANSITION = ROOT / "app/src/main/java/org/thunderdog/challegram/navigation/GlassNavigationTransition.java"
MSG_GROUP = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/MessageViewGroup.java"
MSG_VIEW = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/MessageView.java"
RECYCLER = ROOT / "app/src/main/java/org/thunderdog/challegram/v/MessagesRecyclerView.java"
WALLPAPER = ROOT / "app/src/main/java/org/thunderdog/challegram/component/chat/WallpaperView.java"


class GlassAdaptiveInitialTest(unittest.TestCase):
    def test_blur_capture_runs_adaptive_listener_after_refresh_and_unfreeze_even_if_pixels_match(self):
        src = DRAWABLE.read_text()
        snippets = "\n".join([
            method(src, "public boolean consumeForegroundReset ("),
            method(src, "public void refresh ("),
            method(src, "public void invalidateForeground ("),
            method(src, "public void freezeForNavigation ("),
            method(src, "private boolean blurCapture ("),
        ])
        code = FIXTURE.replace("PRODUCTION_METHODS", snippets)
        with tempfile.TemporaryDirectory(prefix="frogram-adaptive-initial-") as directory:
            target = Path(directory) / "AdaptiveInitialRegression.java"
            target.write_text(code)
            compiled = subprocess.run([shutil.which("javac"), str(target)], capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            run_result = subprocess.run([shutil.which("java"), "-cp", directory, target.stem], capture_output=True, text=True)
            self.assertEqual(run_result.returncode, 0, run_result.stderr)

    def test_composer_header_and_delayed_message_refresh_wiring(self):
        foreground = FOREGROUND.read_text()
        self.assertIn("if (drawable.consumeForegroundReset()) {", foreground)
        self.assertIn("public void resetTargets ()", foreground)
        self.assertIn("public void resetTarget (@Nullable View view)", foreground)
        is_leaf = method(foreground, "private static boolean isLeafTarget (")
        self.assertIn("view instanceof SendButton", is_leaf)
        self.assertIn("view instanceof MessageSenderButton", is_leaf)

        messages = MESSAGES.read_text()
        self.assertIn("private void applyComposerAdaptiveForeground (ChatGlassDrawable drawable)", messages)
        self.assertIn("applyComposerAdaptiveForeground(inputGlass);", messages)
        self.assertIn("if (headerGlass != null && useFloatingChatHeader()) headerGlass.invalidateForeground();", messages)
        self.assertIn("adaptiveForeground.apply(inputGlass, sendButton);", messages)

        transition = TRANSITION.read_text()
        self.assertIn("for (Surface entry : bottomSurfaces) entry.glass.refreshNavigationBackdrop();", transition)

        recycler = RECYCLER.read_text()
        self.assertIn("public void invalidateBackdropFromChild (@Nullable View changed)", recycler)
        self.assertIn("invalidateBackdropFromChild(this)", MSG_GROUP.read_text())
        self.assertIn("invalidateBackdropFromChild(this)", MSG_VIEW.read_text())

        wallpaper = WALLPAPER.read_text()
        self.assertIn("protected void onSizeChanged", wallpaper)
        on_size = method(wallpaper, "protected void onSizeChanged (")
        self.assertIn("invalidateGlass();", on_size)


FIXTURE = r"""
public class AdaptiveInitialRegression {
  static void check(boolean cond, String msg) { if (!cond) throw new AssertionError(msg); }
  static class Bitmap {
    final int[] raw;
    Bitmap(int[] raw) { this.raw = raw; }
    void getPixels(int[] dst, int offset, int stride, int x, int y, int w, int h) {
      System.arraycopy(raw, 0, dst, 0, Math.min(raw.length, dst.length));
    }
    void setPixels(int[] src, int offset, int stride, int x, int y, int w, int h) {}
  }
  static class Frames {
    int[] prev = new int[0];
    int[] blurred = new int[0];
    boolean update(int[] src, int w, int h, boolean force) {
      int n = w * h;
      boolean same = prev.length == n;
      if (same) {
        for (int i = 0; i < n; i++) if (prev[i] != src[i]) { same = false; break; }
      }
      if (same && !force) return false;
      prev = src.clone();
      blurred = src.clone();
      return true;
    }
    int[] pixels() { return blurred; }
  }
  static class GlassSampling {
    static void downsample2x(int[] src, int[] dst, int w, int h) {
      for (int i = 0; i < w * h; i++) dst[i] = src[i * 4];
    }
  }
  static class PerformanceTrace {
    static void begin(String s) {}
    static void end() {}
  }
  static class ViewTreeObserver {
    boolean isAlive() { return true; }
  }
  static class View {
    Object token = new Object();
    boolean shown = true;
    int invalidates;
    Object getWindowToken() { return token; }
    boolean isShown() { return shown; }
    ViewTreeObserver getViewTreeObserver() { return null; }
    void invalidate() { invalidates++; }
  }
  interface AdaptiveForegroundListener { void onGlassBackdropSampled(Glass drawable); }
  static class Glass {
    View host = new View();
    ViewTreeObserver observer;
    boolean released, enabled = true, navigationFrozen;
    boolean backdropDirty = true, foregroundDirty = true, forceForegroundOnSample = true, backdropDrawRequested;
    Frames frames = new Frames();
    int[] pixels = new int[0], capturePixels = new int[0], blurredPixels;
    int blurredWidth, blurredHeight;
    Bitmap sample = new Bitmap(new int[1]);
    AdaptiveForegroundListener adaptiveListener;
    boolean lastResetFlag;
    int listenerCalls;
    boolean hasVisibleAlpha() { return true; }
    void onViewAttachedToWindow(View v) {}
    void invalidateBackdrop() { backdropDirty = true; host.invalidate(); }
    boolean prepareBackdrop() {
      int[] raw = new int[] { -1, -1, -1, -1 };
      return blurCapture(new Bitmap(raw), 1, 1);
    }
    PRODUCTION_METHODS
  }
  public static void main(String[] args) {
    Glass g = new Glass();
    g.adaptiveListener = d -> {
      d.listenerCalls++;
      d.lastResetFlag = d.consumeForegroundReset();
    };
    Bitmap white = new Bitmap(new int[] { -1, -1, -1, -1 });

    // Frame 0 freeze captures white backdrop and notifies listener
    g.freezeForNavigation(true);
    check(g.listenerCalls == 1 && g.lastResetFlag, "initial freeze must tint and consume reset");

    // Identical white frame while settled skips redundant work
    boolean surfaceChanged = g.blurCapture(white, 1, 1);
    check(!surfaceChanged && g.listenerCalls == 1, "idle identical backdrop should stay quiet");

    // Unfreezing after transition (while hidden left backdropDrawRequested true) must still re-tint
    g.backdropDrawRequested = true;
    g.freezeForNavigation(false);
    check(!g.backdropDrawRequested, "unfreeze must clear stale draw request flag");
    check(g.foregroundDirty && g.forceForegroundOnSample, "unfreeze must mark foreground stale");
    surfaceChanged = g.blurCapture(white, 1, 1);
    check(!surfaceChanged && g.listenerCalls == 2 && g.lastResetFlag,
      "identical white pixels after unfreeze must still re-run adaptive listener with reset");

    // onFocus refresh() must also re-tint even when white pixels didn't change
    g.refresh();
    surfaceChanged = g.blurCapture(white, 1, 1);
    check(!surfaceChanged && g.listenerCalls == 3 && g.lastResetFlag,
      "refresh() must re-run adaptive listener on unchanged white pixels");
  }
}
"""
