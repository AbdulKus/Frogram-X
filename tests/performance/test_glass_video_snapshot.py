"""GlassVideoSnapshot must sample TextureView directly at 20 FPS without PixelCopy/Surface stalls."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
SNAPSHOT = ROOT / 'app/src/main/java/org/thunderdog/challegram/widget/GlassVideoSnapshot.java'
MESSAGE_GROUP = ROOT / 'app/src/main/java/org/thunderdog/challegram/component/chat/MessageViewGroup.java'


class GlassVideoSnapshotTest(unittest.TestCase):
    def test_message_view_group_draws_muted_video_for_glass(self):
        src = MESSAGE_GROUP.read_text(encoding='utf-8')
        draw_fn = src.split('private void drawGlassContents (Canvas canvas) {', 1)[1].split('public MessageOverlayView getOverlayView', 1)[0]
        self.assertIn('!canvas.isHardwareAccelerated()', draw_fn)
        self.assertIn('videoPlayerView.getVisibility() == VISIBLE', draw_fn)
        self.assertIn('videoPlayerView.getAlpha() > 0f', draw_fn)
        self.assertIn('videoGlassClip.addOval(left, top, left + videoPlayerView.getWidth(), top + videoPlayerView.getHeight()', draw_fn)
        self.assertIn('videoPlayerView.getMutedVideoView().drawForGlass(canvas);', draw_fn)
        self.assertIn('void drawForGlass (Canvas c) {', src)
        # Background video must draw after messageView thumbnail and before overlayView badges.
        self.assertLess(draw_fn.index('messageView.onDraw(canvas);'), draw_fn.index('videoPlayerView.getMutedVideoView().drawForGlass(canvas);'))
        self.assertLess(draw_fn.index('videoPlayerView.getMutedVideoView().drawForGlass(canvas);'), draw_fn.index('overlayView.onDraw(canvas);'))

    def test_uses_texture_view_bitmap_at_20fps_with_caching_and_retry(self):
        src = SNAPSHOT.read_text(encoding='utf-8')
        self.assertIn('static final int SAMPLE_SIZE = 96;', src)
        self.assertIn('static final long REFRESH_INTERVAL_MS = 50L;', src)
        self.assertIn('texture.getBitmap(frame)', src)
        self.assertNotIn('new Surface(', src)
        self.assertNotIn('PixelCopy.request', src)
        self.assertNotIn('retryCount', src)

        body = '\n'.join(
            line for line in src.splitlines()
            if not line.startswith('package ') and not line.startswith('import ')
            and 'androidx.annotation.' not in line and line.strip() != '@Nullable'
        ).replace('public final class GlassVideoSnapshot', 'static final class GlassVideoSnapshot')

        with tempfile.TemporaryDirectory(prefix='frogram-video-glass-') as directory:
            target = Path(directory) / 'GlassVideoSnapshotCheck.java'
            target.write_text(FIXTURE.replace('PRODUCTION_SOURCE', body), encoding='utf-8')
            compiled = subprocess.run([shutil.which('javac'), str(target)], capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            result = subprocess.run([shutil.which('java'), '-cp', directory, 'GlassVideoSnapshotCheck'], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn('Glass video snapshot passed', result.stdout)


FIXTURE = r'''
import java.util.*;
public class GlassVideoSnapshotCheck {
  static void check(boolean ok, String msg) { if (!ok) throw new AssertionError(msg); }
  static long now = 1000L;
  static class SystemClock { static long uptimeMillis() { return now; } }
  static class Looper { static Looper getMainLooper() { return new Looper(); } }
  static class Handler {
    Runnable pending; long delay;
    Handler(Looper l) {}
    void postDelayed(Runnable r, long d) { pending = r; delay = d; }
    void removeCallbacks(Runnable r) { if (pending == r) pending = null; }
  }
  static class SurfaceTexture {}
  static class Bitmap {
    enum Config { ARGB_8888 }
    final int w, h; int tag;
    Bitmap(int w, int h) { this.w = w; this.h = h; }
    static Bitmap createBitmap(int w, int h, Config c) { return new Bitmap(w, h); }
  }
  static class TextureView {
    SurfaceTexture st = new SurfaceTexture();
    boolean available = true;
    int w = 240, h = 240, copies, nextTag = 1;
    boolean fail;
    SurfaceTexture getSurfaceTexture() { return st; }
    boolean isAvailable() { return available; }
    int getWidth() { return w; }
    int getHeight() { return h; }
    Bitmap getBitmap(Bitmap dst) {
      if (fail) throw new RuntimeException("detached");
      copies++;
      dst.tag = nextTag++;
      return dst;
    }
  }
  PRODUCTION_SOURCE
  public static void main(String[] args) {
    GlassVideoSnapshot s = new GlassVideoSnapshot();
    TextureView tv = new TextureView();
    int[] ready = {0};
    Runnable onReady = () -> ready[0]++;

    // First frame captures immediately.
    Bitmap b1 = s.frame(tv, 1, onReady);
    check(b1 != null && b1.w == 96 && b1.h == 96 && b1.tag == 1 && tv.copies == 1, "first frame");

    // Same revision across multiple glass surfaces reuses cached bitmap with zero extra copy.
    Bitmap b1Again = s.frame(tv, 1, onReady);
    check(b1Again == b1 && tv.copies == 1, "same revision must reuse frame");

    // New revision inside 50ms cooldown keeps current frame and schedules retry.
    now = 1020L;
    Bitmap bWait = s.frame(tv, 2, onReady);
    check(bWait == b1 && tv.copies == 1, "throttled inside 50ms");

    // After 50ms elapses, new revision captures live frame (no permanent freeze!).
    now = 1050L;
    Bitmap b2 = s.frame(tv, 2, onReady);
    check(b2 != null && b2.tag == 2 && tv.copies == 2, "second frame after 50ms");

    // Transient failure must not freeze permanently after 2 errors.
    tv.fail = true;
    for (int i = 0; i < 5; i++) {
      now += 60L;
      s.frame(tv, 3 + i, onReady);
    }
    tv.fail = false;
    now += 60L;
    Bitmap recovered = s.frame(tv, 10, onReady);
    check(recovered != null && recovered.tag == 3 && tv.copies == 3, "must recover after failures");

    // SurfaceTexture switch resets cache and captures immediately.
    tv.st = new SurfaceTexture();
    now += 5L;
    Bitmap swapped = s.frame(tv, 11, onReady);
    check(swapped != null && swapped.tag == 4 && tv.copies == 4, "surface swap resets throttle");

    System.out.println("Glass video snapshot passed");
  }
}
'''

if __name__ == '__main__':
    unittest.main()
