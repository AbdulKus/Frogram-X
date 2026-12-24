"""Verify round video bitrate caps, MP4 validity guards, and muxer/lifecycle hardening."""
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
ROUND_CAPTURE = ROOT / 'app/src/main/java/org/thunderdog/challegram/ui/camera/legacy/RoundCapture.java'
RECORDER = ROOT / 'app/src/main/java/org/thunderdog/challegram/player/RoundVideoRecorder.java'
RECORD_CTRL = ROOT / 'app/src/main/java/org/thunderdog/challegram/player/RecordAudioVideoController.java'
MP4_OUTPUT = ROOT / 'app/src/main/java/org/thunderdog/challegram/video/old/Mp4OutputImpl.java'
TRACK = ROOT / 'app/src/main/java/org/thunderdog/challegram/video/old/Track.java'


class RoundVideoReliabilityTest(unittest.TestCase):
    def test_bitrate_and_validation_helpers(self):
        driver = r'''
import org.thunderdog.challegram.ui.camera.legacy.RoundCapture;

public class RoundReliabilityDriver {
  public static void main (String[] args) {
    int[] sizes = {320, 480, 640};
    int[] rates = {30, 60};
    long containerOverhead = 200_000L;
    for (int size : sizes) {
      for (int fps : rates) {
        int videoBps = RoundCapture.videoBitrate(size, fps);
        assert videoBps >= 800_000 : "bitrate too low: " + videoBps;
        long totalBytes60s = (long) ((videoBps * 1.15 + RoundCapture.AUDIO_BITRATE_BPS) * 60.0 / 8.0) + containerOverhead;
        assert totalBytes60s < RoundCapture.MAX_VIDEO_NOTE_BYTES
          : size + "@" + fps + " exceeds 12 MiB with 15% VBR overshoot: " + totalBytes60s;
      }
    }
    assert !RoundCapture.isValidRoundFile(0, 0, false);
    assert !RoundCapture.isValidRoundFile(32, 0, false);
    assert !RoundCapture.isValidRoundFile(250, 0, true);
    assert !RoundCapture.isValidRoundFile(50_000, 0, true);
    assert !RoundCapture.isValidRoundFile(50_000, 30, false);
    assert !RoundCapture.isValidRoundFile(512, 5, true);
    assert RoundCapture.isValidRoundFile(12_000, 30, true);

    assert RoundCapture.clampTrackDelta(Long.MAX_VALUE, false, 90000) == 3000L;
    assert RoundCapture.clampTrackDelta(0, false, 90000) == 3000L;
    assert RoundCapture.clampTrackDelta(Long.MAX_VALUE, true, 44100) == 1024L;
    assert RoundCapture.clampTrackDelta(1500L, false, 90000) == 1500L;
  }
}
'''
        with tempfile.TemporaryDirectory(prefix='round-reliability-') as folder:
            driver_path = Path(folder) / 'RoundReliabilityDriver.java'
            driver_path.write_text(driver)
            subprocess.run(['javac', '-d', folder, str(ROUND_CAPTURE), str(driver_path)], check=True)
            subprocess.run(['java', '-ea', '-cp', folder, 'RoundReliabilityDriver'], check=True)

    def test_structural_safeguards(self):
        recorder = RECORDER.read_text()
        ctrl = RECORD_CTRL.read_text()
        muxer = MP4_OUTPUT.read_text()
        track = TRACK.read_text()

        # RoundVideoRecorder guards prepare failure, bounded EOS drain, valid sample checks and shared bitrate.
        self.assertIn('RoundCapture.videoBitrate(videoWidth, frameRate)', recorder)
        self.assertIn('abortFromPrepareFailure()', recorder)
        self.assertIn('videoEncoder.awaitPrepared(', recorder)
        self.assertIn('RoundCapture.isValidRoundFile(finalFileSize, videoSamplesWritten, videoTrackIndex >= 0)', recorder)
        self.assertIn('++videoTryAgain >= 50', recorder)
        self.assertIn('++audioTryAgain >= 50', recorder)
        self.assertIn('audioRecorderFinal.getState() != AudioRecord.STATE_INITIALIZED', recorder)
        self.assertNotIn('bitrate * 3 / 2', recorder)

        # Mp4OutputImpl refuses invalid track indices, tiny NAL units and sample-less movies.
        self.assertIn('if (trackIndex < 0 || trackIndex >= currentMp4Movie.getTracks().size())', muxer)
        self.assertIn('if (bufferInfo.size <= 0 || (writeLength && bufferInfo.size < 4))', muxer)
        self.assertIn('No video samples written to MP4', muxer)
        self.assertIn('writedSinceLastMdat = 0;', muxer)

        # Track duplicates CSD buffers, splits combined SPS/PPS, and clamps empty minDelta.
        self.assertIn('csd0.duplicate()', track)
        self.assertIn('splitSpsPps(raw0)', track)
        self.assertIn('RoundCapture.clampTrackDelta(minDelta, isAudio, timeScale)', track)

        # RecordAudioVideoController rejects corrupt files and never sends bare TdApi.Error() or null error on failure.
        self.assertIn('resultFileSize >= RoundCapture.MIN_VALID_VIDEO_NOTE_BYTES', ctrl)
        self.assertIn('if (resultFileSize < RoundCapture.MIN_VALID_VIDEO_NOTE_BYTES)', ctrl)
        self.assertNotIn('new TdApi.Error()', ctrl)


if __name__ == '__main__':
    unittest.main()
