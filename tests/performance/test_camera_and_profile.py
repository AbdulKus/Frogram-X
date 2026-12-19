"""Verify camera lens discovery, logarithmic zoom mapping, focus/exposure wiring and personal channel layout."""
from pathlib import Path
import subprocess
import tempfile
import unittest

JAVA = Path(__file__).resolve().parents[2] / 'app/src/main/java/org/thunderdog/challegram'


class CameraAndProfileTest(unittest.TestCase):
    def test_camera_lens_math_and_no_fake_presets(self):
        lens_src = (JAVA / 'ui/camera/CameraLens.java').read_text()
        with tempfile.TemporaryDirectory(prefix='camera-lens-') as folder:
            pkg = Path(folder) / 'org/thunderdog/challegram/ui/camera'
            pkg.mkdir(parents=True)
            (pkg / 'CameraLens.java').write_text(
                lens_src.replace('import androidx.annotation.Nullable;', '')
                .replace('@Nullable ', '')
            )
            driver = Path(folder) / 'CameraLensCheck.java'
            driver.write_text(DRIVER)
            subprocess.run(['javac', '-d', folder, str(pkg / 'CameraLens.java'), str(driver)], check=True)
            subprocess.run(['java', '-ea', '-cp', folder, 'CameraLensCheck'], check=True)

    def test_camera_and_personal_channel_wiring(self):
        camerax = (JAVA / 'ui/camera/x/CameraManagerX.java').read_text()
        legacy = (JAVA / 'ui/camera/legacy/CameraApiLegacy.java').read_text()
        settings = (JAVA / 'unsorted/Settings.java').read_text()
        profile = (JAVA / 'ui/ProfileController.java').read_text()
        self_settings = (JAVA / 'ui/SettingsController.java').read_text()
        personal = (JAVA / 'widget/PersonalChannelView.java').read_text()

        # Default camera must use CameraX with UseCaseGroup + ViewPort for WYSIWYG crop.
        self.assertIn('CAMERA_TYPE_DEFAULT = Config.CAMERA_X_AVAILABLE ? CAMERA_TYPE_X : CAMERA_TYPE_LEGACY', settings)
        self.assertIn('UseCaseGroup.Builder', camerax)
        self.assertIn('setViewPort(viewPort)', camerax)
        self.assertIn('CAPTURE_MODE_MINIMIZE_LATENCY', camerax)
        self.assertIn('FocusMeteringAction.FLAG_AF | FocusMeteringAction.FLAG_AE', camerax)
        self.assertIn('setExposureCompensationIndex', camerax)
        # Legacy Camera1 must not force video recording hint during photo capture.
        self.assertIn('params.setRecordingHint(manager.useRoundRender());', legacy)
        # Personal channel aligns with the 64dp profile text column and uses real TDLib APIs.
        self.assertIn('Screen.dp(64f)', personal)
        self.assertIn('personalChatId', profile)
        self.assertIn('personalChatId', self_settings)
        # Group and channel builders in ProfileController must not reference user.id.
        self.assertEqual(profile.count('long personalChatId = userFull != null ? userFull.personalChatId : 0;'), 2)
        # Zoom strip stays static across device rotation.
        camera_controller = (JAVA / 'ui/camera/CameraController.java').read_text()
        self.assertNotIn('zoomBar.setComponentRotation', camera_controller)
        # Opening a personal channel from profile/settings preserves the back stack.
        picker = (JAVA / 'ui/PersonalChannelPicker.java').read_text()
        self.assertIn('openChat(owner, currentChatId, new TdlibUi.ChatOpenParameters().keepStack().removeDuplicates())', picker)
        self.assertIn('openChat(this, currentId, new TdlibUi.ChatOpenParameters().keepStack().removeDuplicates())', profile)


DRIVER = r'''
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.thunderdog.challegram.ui.camera.CameraLens;

public class CameraLensCheck {
  public static void main(String[] args) {
    // Single-lens device produces exactly 1 lens (no synthetic 0.6/2/3.5/7 presets).
    List<CameraLens> single = CameraLens.buildLenses(24f, 1f, 8f, Collections.emptyList());
    assert single.size() == 1;
    assert single.get(0).label.equals("1");

    // Logical multi-camera exposing minZoom=0.6 without physical IDs produces 0.6 and 1 only.
    List<CameraLens> dual = CameraLens.buildLenses(24f, 0.6f, 10f, Collections.emptyList());
    assert dual.size() == 2;
    assert dual.get(0).label.equals("0.6") && dual.get(0).isLogicalZoom;
    assert dual.get(1).label.equals("1") && dual.get(1).isLogicalZoom;

    // Triple rear camera with physical ultrawide (0.5x), main (1x), tele (3x) and duplicate 1.02x sensor.
    List<CameraLens> triple = CameraLens.buildLenses(24f, 0.5f, 10f, Arrays.asList(
      new CameraLens(null, 0.5f, 12f, true),
      new CameraLens(null, 1.02f, 24.5f, true),
      new CameraLens(null, 3.0f, 72f, true),
      new CameraLens("4", 3.08f, 74f, false)
    ));
    assert triple.size() == 3;
    assert triple.get(0).label.equals("0.5");
    assert triple.get(1).label.equals("1");
    assert triple.get(2).label.equals("3");

    // Standalone ultrawide camera outside logical range is retained with its cameraId.
    List<CameraLens> standalone = CameraLens.buildLenses(24f, 1f, 8f, Collections.singletonList(
      new CameraLens("2", 0.6f, 14.4f, false)
    ));
    assert standalone.size() == 2;
    assert !standalone.get(0).isLogicalZoom && "2".equals(standalone.get(0).cameraId);
    assert CameraLens.activeLensIndex(standalone, 1f, "2") == 0;
    assert CameraLens.activeLensIndex(standalone, 2.5f, null) == 1;

    // Logarithmic scale round-trip and monotonicity.
    float prev = -1f;
    for (int i = 0; i <= 20; i++) {
      float p = i / 20f;
      float z = CameraLens.progressToZoom(p, 0.5f, 10f);
      assert z > prev;
      prev = z;
      assert Math.abs(CameraLens.zoomToProgress(z, 0.5f, 10f) - p) < 0.001f;
    }

    // 35mm equivalent focal length calculation.
    assert Math.abs(CameraLens.equivMm(4.0f, 6.0f) - 24f) < 0.01f;
    assert CameraLens.formatZoom(2.02f).equals("2");
    assert CameraLens.formatZoom(3.5f).equals("3.5");
  }
}
'''
