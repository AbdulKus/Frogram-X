"""Verify Camera2 stabilization/60fps candidate selection, UV orientation math and backend wiring."""
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / 'app/src/main/java/org/thunderdog/challegram'


class Camera2SupportTest(unittest.TestCase):
    def test_candidates_and_transforms(self):
        round_capture = JAVA / 'ui/camera/legacy/RoundCapture.java'
        support = JAVA / 'ui/camera/legacy/Camera2Support.java'
        with tempfile.TemporaryDirectory(prefix='camera2-support-') as folder:
            driver = Path(folder) / 'Camera2SupportCheck.java'
            driver.write_text(DRIVER)
            subprocess.run(['javac', '-d', folder, str(round_capture), str(support), str(driver)], check=True)
            subprocess.run(['java', '-ea', '-cp', folder,
                            'org.thunderdog.challegram.ui.camera.legacy.Camera2SupportCheck'], check=True)

    def test_camera2_wiring_and_diagnostics(self):
        manager = (JAVA / 'ui/camera/legacy/CameraManagerLegacy.java').read_text()
        api = (JAVA / 'ui/camera/legacy/CameraApi.java').read_text()
        api2 = (JAVA / 'ui/camera/legacy/CameraApi2.java').read_text()
        recorder = (JAVA / 'player/RoundVideoRecorder.java').read_text()
        diag = (JAVA / 'ui/camera/CameraDiagnostics.java').read_text()
        bug = (JAVA / 'ui/SettingsBugController.java').read_text()
        settings = (JAVA / 'ui/SettingsController.java').read_text()

        # Default non-QR legacy manager path uses CameraApi2 with seamless fallback to CameraApiLegacy.
        self.assertIn('api = new CameraApi2(context, this);', manager)
        self.assertIn('CameraDiagnostics.isLegacyFallbackTriggered()', manager)
        self.assertIn('manager.switchToLegacyApi()', api)
        self.assertIn('TEMPLATE_RECORD', api2)
        self.assertIn('CONTROL_VIDEO_STABILIZATION_MODE', api2)
        self.assertIn('LENS_OPTICAL_STABILIZATION_MODE', api2)
        self.assertIn('CONTROL_ZOOM_RATIO', api2)
        # RoundVideoRecorder applies only non-zero display rotation delta (BufferQueue already handles
        # SENSOR_ORIENTATION + front MIRROR_MODE_AUTO on Camera2 SurfaceTexture outputs).
        self.assertIn('context.adjustsSurfaceTransform()', recorder)
        self.assertIn('context.adjustSurfaceTransform(mSTMatrix)', recorder)
        self.assertIn('return mDisplayOrientation != 0;', api2)
        self.assertIn('Camera2Support.fillSurfaceTransform(orientMatrix, deltaDeg, 0, false);', api2)
        self.assertNotIn('fillSurfaceTransform(orientMatrix, activeSensorOrientation', api2)
        self.assertIn('if (displayRotation == 0)', manager)
        # Developer diagnostics screen exposes live probe, physical camera inspection and report copy.
        self.assertIn('getPhysicalCameraIds', diag)
        self.assertIn('getHighSpeedVideoFpsRanges', diag)
        self.assertIn('LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID', diag)
        self.assertIn('Section.CAMERA', bug)
        self.assertIn('btn_cameraDiagnostics', bug)
        self.assertIn('btn_cameraDiagnostics', settings)


DRIVER = r'''
package org.thunderdog.challegram.ui.camera.legacy;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.thunderdog.challegram.ui.camera.legacy.Camera2Support.RoundProfile;

public class Camera2SupportCheck {
  static void near(float a, float b) {
    if (Math.abs(a - b) > 0.0005f) throw new AssertionError(a + " != " + b);
  }

  static float[] mapUv(float[] m, float u, float v) {
    float x = m[0] * u + m[4] * v + m[12];
    float y = m[1] * u + m[5] * v + m[13];
    return new float[] {x, y};
  }

  public static void main(String[] args) {
    List<int[]> ranges = Arrays.asList(
      new int[] {15, 30}, new int[] {30, 30}, new int[] {30, 60}, new int[] {60, 60}, new int[] {120, 120}
    );

    // Prefer 60fps with Preview EIS + OIS: tries 60 fixed full stab first, then EIS, OIS, var 60, then 30.
    List<RoundProfile> full = Camera2Support.buildCandidates(ranges, true, true, true, true);
    assert full.get(0).equals(new RoundProfile(60, 60, Camera2Support.VIDEO_STAB_PREVIEW, Camera2Support.OIS_ON));
    assert full.contains(new RoundProfile(60, 60, Camera2Support.VIDEO_STAB_ON, Camera2Support.OIS_ON));
    assert full.contains(new RoundProfile(60, 60, Camera2Support.VIDEO_STAB_OFF, Camera2Support.OIS_ON));
    assert full.contains(new RoundProfile(60, 60, Camera2Support.VIDEO_STAB_OFF, Camera2Support.OIS_OFF));
    assert full.contains(new RoundProfile(30, 60, Camera2Support.VIDEO_STAB_PREVIEW, Camera2Support.OIS_ON));
    assert full.contains(new RoundProfile(30, 30, Camera2Support.VIDEO_STAB_PREVIEW, Camera2Support.OIS_ON));
    assert full.get(full.size() - 1).equals(new RoundProfile(30, 30, Camera2Support.VIDEO_STAB_OFF, Camera2Support.OIS_OFF));

    // Front camera with Video EIS only (no Preview EIS, no OIS) still prefers 60fps + EIS.
    List<RoundProfile> front = Camera2Support.buildCandidates(ranges, true, true, false, false);
    assert front.get(0).equals(new RoundProfile(60, 60, Camera2Support.VIDEO_STAB_ON, Camera2Support.OIS_OFF));
    assert front.get(1).equals(new RoundProfile(60, 60, Camera2Support.VIDEO_STAB_OFF, Camera2Support.OIS_OFF));
    assert front.contains(new RoundProfile(30, 60, Camera2Support.VIDEO_STAB_ON, Camera2Support.OIS_OFF));
    assert front.contains(new RoundProfile(30, 30, Camera2Support.VIDEO_STAB_ON, Camera2Support.OIS_OFF));

    // When 60fps preference is off, stays at 30fps and still prioritizes stabilization.
    List<RoundProfile> fps30 = Camera2Support.buildCandidates(ranges, false, true, true, true);
    assert fps30.get(0).equals(new RoundProfile(30, 30, Camera2Support.VIDEO_STAB_PREVIEW, Camera2Support.OIS_ON));
    for (RoundProfile p : fps30) {
      assert p.maxFps == 30;
    }

    // Unusual emulator range fallback (no 30/60 exact upper bound).
    List<RoundProfile> weird = Camera2Support.buildCandidates(
      Collections.singletonList(new int[] {10, 24}), true, true, false, false);
    assert weird.get(0).equals(new RoundProfile(10, 24, Camera2Support.VIDEO_STAB_ON, Camera2Support.OIS_OFF));

    // Display orientation matches Camera1 conventions.
    assert Camera2Support.calculateDisplayOrientation(90, 0, false) == 90;
    assert Camera2Support.calculateDisplayOrientation(270, 0, true) == 90;
    assert Camera2Support.calculateDisplayOrientation(90, 90, false) == 0;

    // Transform matrix: rear 90 deg portrait maps display top (0.5, 1) -> sensor left (0, 0.5),
    // and display right (1, 0.5) -> GL top (0.5, 1), which SurfaceTexture flips to buffer top (v_buf = 0).
    float[] m = new float[16];
    Camera2Support.fillSurfaceTransform(m, 90, 0, false);
    float[] top = mapUv(m, 0.5f, 1f);
    near(top[0], 0f);
    near(top[1], 0.5f);
    float[] right = mapUv(m, 1f, 0.5f);
    near(right[0], 0.5f);
    near(right[1], 1f);

    // Front 270 deg portrait mirrors X and maps display top (0.5, 1) -> sensor right (1, 0.5).
    Camera2Support.fillSurfaceTransform(m, 270, 0, true);
    float[] fTop = mapUv(m, 0.5f, 1f);
    near(fTop[0], 1f);
    near(fTop[1], 0.5f);
    float[] fLeft = mapUv(m, 0f, 0.5f);
    float[] fRight = mapUv(m, 1f, 0.5f);
    near(fLeft[0], 0.5f);
    near(fRight[0], 0.5f);
    assert Math.abs(fLeft[1] - fRight[1]) > 0.9f;

    // Matrix multiply aliases safely.
    float[] id = new float[16];
    id[0] = id[5] = id[10] = id[15] = 1f;
    float[] copy = m.clone();
    Camera2Support.multiply4x4(m, id, m);
    for (int i = 0; i < 16; i++) near(m[i], copy[i]);

    // Size picker reuses RoundCapture short-side ranking.
    int[] size = Camera2Support.chooseRoundSize(Arrays.asList(new int[] {1280, 720}, new int[] {640, 480}, new int[] {320, 240}), 640);
    assert size[0] == 1280 && size[1] == 720;

    // Labels are readable.
    assert Camera2Support.hardwareLevelName(3).equals("LEVEL_3");
    assert Camera2Support.facingName(0).equals("Front");
    assert Camera2Support.facingName(1).equals("Rear");
  }
}
'''
