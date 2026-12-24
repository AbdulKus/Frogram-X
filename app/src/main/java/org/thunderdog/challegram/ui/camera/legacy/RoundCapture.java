package org.thunderdog.challegram.ui.camera.legacy;

import java.util.List;

public final class RoundCapture {
  /** Telegram server ceiling for video notes (12 MiB). */
  public static final long MAX_VIDEO_NOTE_BYTES = 12L * 1024L * 1024L;
  public static final int AUDIO_BITRATE_BPS = 32_000;
  public static final int MAX_DURATION_SECONDS = 60;
  /** Minimum plausible size of a valid MP4 containing an H.264 keyframe, audio and moov. */
  public static final long MIN_VALID_VIDEO_NOTE_BYTES = 1024L;

  private RoundCapture () { }

  public static int videoBitrate (int size, int fps) {
    // Keep a full 60s video note (video + 32 kbps audio + container + ~15% VBR overshoot) under 12 MiB.
    if (size >= 640) {
      return fps > 30 ? 1_350_000 : 1_300_000;
    }
    return fps > 30 ? 1_150_000 : 950_000;
  }

  public static boolean isValidRoundFile (long fileSize, int videoSamples, boolean hasVideoTrack) {
    return hasVideoTrack && videoSamples > 0 && fileSize >= MIN_VALID_VIDEO_NOTE_BYTES;
  }

  public static long clampTrackDelta (long minDelta, boolean isAudio, int timeScale) {
    if (minDelta > 0 && minDelta != Long.MAX_VALUE) {
      return minDelta;
    }
    return isAudio ? 1024L : Math.max(1L, timeScale / 30L);
  }

  public static int compare (int w, int h, int otherW, int otherH, int target) {
    int side = Math.min(w, h), other = Math.min(otherW, otherH);
    if ((side >= target) != (other >= target)) return side >= target ? -1 : 1;
    if (side != other) return side >= target ? side - other : other - side;
    return Math.max(w, h) - Math.max(otherW, otherH);
  }

  static int[] bestRange (List<int[]> ranges, boolean prefer60Fps) {
    int[] best = null;
    if (ranges != null) {
      for (int[] range : ranges) {
        if (range[1] != 30000 && (!prefer60Fps || range[1] != 60000)) continue;
        if (best == null || range[1] > best[1] || (range[1] == best[1] && range[0] > best[0])) best = range;
      }
    }
    return best;
  }
}
