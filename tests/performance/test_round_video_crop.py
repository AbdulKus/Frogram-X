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
