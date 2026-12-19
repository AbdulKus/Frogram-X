"""Exercise production flash geometry, draft cancellation and adaptive ink resets."""
from pathlib import Path
import subprocess
import tempfile
import unittest

from test_pinned_previews import method

JAVA = Path(__file__).resolve().parents[2] / 'app/src/main/java/org/thunderdog/challegram'


class RecordingUiTest(unittest.TestCase):
    def test_flash_discard_and_theme_switch(self):
        flash = (JAVA / 'player/RecordScreenFlash.java').read_text()
        record = (JAVA / 'player/RecordAudioVideoController.java').read_text()
        header = (JAVA / 'navigation/ComplexHeaderView.java').read_text()
        ink = (JAVA / 'widget/GlassAdaptiveForeground.java').read_text()
        code = '\n'.join([
            next(line for line in flash.splitlines() if 'static final float SOLID_EDGE' in line),
            method(flash, 'static float radius ('),
            method(record, 'private void discardVideo ('),
            method(header, 'private int getTitleColor ('),
            method(header, 'private int getSubtitleColor ('),
            method(header, 'public void setAdaptiveTextFactors ('),
            method(ink, 'private boolean shouldUpdate ('),
            method(ink, 'private static boolean factorChanged ('),
        ])
        with tempfile.TemporaryDirectory(prefix='recording-ui-') as folder:
            fixture = Path(folder) / 'RecordingUi.java'
            fixture.write_text(FIXTURE.replace('PRODUCTION', code))
            subprocess.run(['javac', str(fixture)], check=True)
            subprocess.run(['java', '-ea', '-cp', folder, 'RecordingUi'], check=True)


FIXTURE = r'''
public class RecordingUi {
  static class View {}
  static class Color { static final int WHITE = 0xffffffff; }
  static class ColorId { static final int glassText = 1, glassTextSecondary = 2; }
  static class Theme {
    static boolean dark = true;
    static boolean isDark() { return dark; }
    static int getColor(int id) { return dark ? id + 10 : id; }
    static float getSubtitleAlpha() { return .8f; }
  }
  static class ColorUtils {
    static int alphaColor(float alpha, int color) { return color; }
    static int fromToArgb(int a, int b, float factor) { return factor == 1 ? b : a; }
  }
  static class GlassAdaptiveForeground {
    static int BRIGHT_INK = -1, BRIGHT_INK_DIMMED = -2;
    static int tint(int base, int bright, float factor) { return factor == 0 ? base : bright; }
  }
  int titleColor, subtitleColor;
  boolean glassTextColors = true;
  float titleInk, subtitleInk, muteInk, expanded;
  float getAvatarExpandFactor() { return expanded; }
  void invalidate() {}
  java.util.Map<View, Float> lastFactors = new java.util.WeakHashMap<>();
  static final int RECORD_MODE_VIDEO_EDIT = 1, RECORD_MODE_NONE = 0, CLOSE_MODE_CANCEL = 0;
  int recordMode = RECORD_MODE_VIDEO_EDIT, roundCloseMode = 1;
  Object scheduledSendOptions = new Object();
  boolean ready, hidden, cleaned, cancelled;
  static class TdApi {
    static class CancelPreliminaryUploadFile { CancelPreliminaryUploadFile(int id) {} }
    static class DeleteFile { DeleteFile(int id) {} }
  }
  static class File { int id = 4; }
  File roundFile;
  RecordingUi tdlib = this;
  RecordingUi client() { return this; }
  Object silentHandler() { return null; }
  void send(Object request, Object handler) { if (request instanceof TdApi.DeleteFile) cancelled = true; }
  void setRecordModeImpl(int mode) { recordMode = mode; }
  boolean roundFileReceived() { return ready; }
  void resetRoundState() { roundFile = null; }
  void destroyVideoRecording(boolean delete) { cancelled = delete; resetRoundState(); }
  void hideVideoPreview() { hidden = true; }
  void cleanupVideoRecording() { cleaned = true; }
  PRODUCTION
  public static void main(String[] args) {
    for (int w : new int[]{360, 800}) {
      int h = 1160 - w;
      float cx = w / 2f, cy = h / 2f - 30, start = 140;
      float last = start;
      for (int i = 0; i <= 100; i++) {
        float r = radius(cx, cy, start, w, h, i / 100f);
        assert i == 0 ? r == start : r > last;
        assert Math.abs(r - radius(cx, cy, start, w, h, 1f - (100-i)/100f)) < .001;
        last = r;
      }
      assert last * SOLID_EDGE >= Math.hypot(w-cx, h-cy) - .001;
    }
    for (int phase = 0; phase <= 2; phase++) {
      RecordingUi r = new RecordingUi();
      if (phase > 0) r.roundFile = new File();
      r.ready = phase == 2;
      r.discardVideo();
      assert r.hidden && r.cleaned && r.cancelled && r.recordMode == RECORD_MODE_NONE;
      assert r.roundCloseMode == CLOSE_MODE_CANCEL && r.scheduledSendOptions == null && r.roundFile == null;
      r.hidden = false;
      r.discardVideo();
      assert !r.hidden;
    }
    RecordingUi glass = new RecordingUi();
    glass.setAdaptiveTextFactors(1, 1, 1);
    assert glass.getTitleColor() == -1 && glass.getSubtitleColor() == -2;
    // A hidden header can be drawn before its first new backdrop arrives.
    Theme.dark = false;
    assert glass.getTitleColor() == 1 && glass.getSubtitleColor() == 2;
    glass.expanded = 1;
    assert glass.getTitleColor() == Color.WHITE;
    glass.expanded = 0;
    glass.setAdaptiveTextFactors(0, 0, 0);
    Theme.dark = true;
    assert glass.getTitleColor() == 11 && glass.getSubtitleColor() == 12;
    View icon = new View();
    glass.lastFactors.put(icon, 1f);
    glass.lastFactors.clear();
    assert glass.shouldUpdate(icon, 0f);
    glass.lastFactors.put(icon, 0f);
    assert !glass.shouldUpdate(icon, 0f);
  }
}
'''
