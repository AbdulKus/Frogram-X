"""Verify square video-note crops in display coordinates."""
from pathlib import Path
import subprocess
import tempfile
import unittest

from test_pinned_previews import method

ROOT = Path(__file__).resolve().parents[2]


class RoundVideoCropTest(unittest.TestCase):
    def test_preview_and_encoder_use_one_camera_transform(self):
        source = (ROOT / 'app/src/main/java/org/thunderdog/challegram/player/RoundVideoRecorder.java').read_text()
        vertex_shader = source.split('String VERTEX_SHADER =', 1)[1].split('String FRAGMENT_SHADER', 1)[0]
        self.assertIn('gl_Position = aPosition;', vertex_shader)
        self.assertIn('uSTMatrix * aTextureCoord', vertex_shader)
        crop = method(source, 'private void updateCropBuffer (')
        with tempfile.TemporaryDirectory(prefix='frogram-video-note-') as folder:
            fixture = Path(folder) / 'RoundCrop.java'
            fixture.write_text(FIXTURE.replace('PRODUCTION_CROP', crop))
            subprocess.run(['javac', str(fixture)], check=True, capture_output=True, text=True)
            subprocess.run(['java', '-cp', folder, 'RoundCrop'], check=True, capture_output=True, text=True)


FIXTURE = r'''
import java.nio.FloatBuffer;

public class RoundCrop {
  static class U {
    static boolean isRotated(int orientation) { return Math.floorMod(orientation, 180) == 90; }
  }

  int mPreviewWidth, mPreviewHeight, mOrientation;
  final FloatBuffer textureBuffer = FloatBuffer.allocate(8);
  PRODUCTION_CROP

  static void near(float actual, float expected) {
    if (Math.abs(actual - expected) > .0001f) throw new AssertionError(actual + " != " + expected);
  }

  void verify(int width, int height, int orientation, float left, float bottom, float right, float top) {
    mPreviewWidth = width;
    mPreviewHeight = height;
    mOrientation = orientation;
    updateCropBuffer();
    if (textureBuffer.position() != 0) throw new AssertionError("GL buffer was not rewound");
    float[] expected = {left, bottom, right, bottom, left, top, right, top};
    for (int i = 0; i < expected.length; i++) near(textureBuffer.get(i), expected[i]);
  }

  public static void main(String[] args) {
    RoundCrop crop = new RoundCrop();
    crop.verify(1920, 1080, 90, 0, .21875f, 1, .78125f);
    crop.verify(640, 480, 270, 0, .125f, 1, .875f);
    crop.verify(640, 480, 0, .125f, 0, .875f, 1);
    crop.verify(1920, 1080, 180, .21875f, 0, .78125f, 1);
    crop.verify(480, 640, 90, .125f, 0, .875f, 1);
    crop.verify(720, 720, 270, 0, 0, 1, 1);
  }
}
'''


class RoundCaptureTest(unittest.TestCase):
    def test_short_side_and_frame_rate(self):
        source = ROOT / 'app/src/main/java/org/thunderdog/challegram/ui/camera/legacy/RoundCapture.java'
        with tempfile.TemporaryDirectory(prefix='frogram-capture-') as folder:
            fixture = Path(folder) / 'CaptureTest.java'
            fixture.write_text('''
package org.thunderdog.challegram.ui.camera.legacy;
import java.util.Arrays;

public class CaptureTest {
  public static void main(String[] args) {
    assert RoundCapture.compare(640, 480, 720, 400, 480) < 0;
    assert RoundCapture.compare(480, 640, 1280, 720, 640) > 0;
    assert RoundCapture.compare(640, 360, 320, 240, 640) < 0;
    assert RoundCapture.compare(960, 720, 1280, 720, 640) < 0;
    int[] slow = {15000, 30000}, fast = {30000, 60000}, fixed = {60000, 60000};
    int[] highSpeed = {120000, 120000};
    assert RoundCapture.bestRange(Arrays.asList(slow, fast, fixed, highSpeed), true) == fixed;
    assert RoundCapture.bestRange(Arrays.asList(fast, slow), true) == fast;
    assert RoundCapture.bestRange(Arrays.asList(highSpeed, slow), true) == slow;
    assert RoundCapture.bestRange(Arrays.asList(highSpeed), true) == null;
    assert RoundCapture.bestRange(null, true) == null;
    assert RoundCapture.bestRange(Arrays.asList(fixed, slow, fast), false) == slow;
    assert RoundCapture.bestRange(Arrays.asList(fast, fixed), false) == null;
  }
}
''')
            subprocess.run(['javac', '-d', folder, str(source), str(fixture)], check=True)
            subprocess.run(['java', '-ea', '-cp', folder,
                            'org.thunderdog.challegram.ui.camera.legacy.CaptureTest'], check=True)

    def test_quality_preferences_default_on_and_save_independently(self):
        source = (ROOT / 'app/src/main/java/org/thunderdog/challegram/unsorted/Settings.java').read_text()
        keys = '\n'.join(line for line in source.splitlines() if 'static final String KEY_ROUND_VIDEO_' in line)
        methods = '\n'.join(method(source, signature) for signature in (
            'public boolean needHqRoundVideos (', 'public void setNeedHqRoundVideos (',
            'public boolean prefer60FpsRoundVideos (', 'public void setPrefer60FpsRoundVideos ('))
        with tempfile.TemporaryDirectory(prefix='frogram-round-settings-') as folder:
            fixture = Path(folder) / 'RoundSettings.java'
            fixture.write_text('''
public class RoundSettings {
  static final java.util.Map<String, Boolean> db = new java.util.HashMap<>();
  boolean getBoolean(String key, boolean fallback) { return db.getOrDefault(key, fallback); }
  void putBoolean(String key, boolean value) { db.put(key, value); }
  ''' + keys + methods + '''
  public static void main(String[] args) {
    RoundSettings s = new RoundSettings();
    assert s.needHqRoundVideos() && s.prefer60FpsRoundVideos();
    s.setNeedHqRoundVideos(false);
    assert !s.needHqRoundVideos() && s.prefer60FpsRoundVideos();
    s.setPrefer60FpsRoundVideos(false);
    s = new RoundSettings();
    assert !s.needHqRoundVideos() && !s.prefer60FpsRoundVideos();
    s.setNeedHqRoundVideos(true);
    assert s.needHqRoundVideos() && !s.prefer60FpsRoundVideos();
  }
}
''')
            subprocess.run(['javac', str(fixture)], check=True)
            subprocess.run(['java', '-ea', '-cp', folder, 'RoundSettings'], check=True)
