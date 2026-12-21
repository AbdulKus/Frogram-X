/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.camera.legacy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Pure selection, stabilization fallback and transform helpers shared by CameraApi2 and CameraDiagnostics. */
public final class Camera2Support {
  public static final int VIDEO_STAB_OFF = 0;
  public static final int VIDEO_STAB_ON = 1;
  /** Matches CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION (API 33+). */
  public static final int VIDEO_STAB_PREVIEW = 2;

  public static final int OIS_OFF = 0;
  public static final int OIS_ON = 1;

  private Camera2Support () { }

  public static final class RoundProfile {
    public final int minFps;
    public final int maxFps;
    public final int videoStabMode;
    public final int oisMode;

    public RoundProfile (int minFps, int maxFps, int videoStabMode, int oisMode) {
      this.minFps = minFps;
      this.maxFps = maxFps;
      this.videoStabMode = videoStabMode;
      this.oisMode = oisMode;
    }

    public String stabilizationLabel () {
      String video = videoStabShort(videoStabMode);
      String ois = oisMode == OIS_ON ? "OIS" : null;
      if (video != null && ois != null) return video + " + " + ois;
      if (video != null) return video;
      if (ois != null) return ois;
      return "Off";
    }

    public String fpsLabel () {
      return minFps == maxFps ? (maxFps + " fps") : (minFps + "-" + maxFps + " fps");
    }

    public String label () {
      return fpsLabel() + " · " + stabilizationLabel();
    }

    @Override public boolean equals (Object o) {
      if (this == o) return true;
      if (!(o instanceof RoundProfile)) return false;
      RoundProfile other = (RoundProfile) o;
      return minFps == other.minFps && maxFps == other.maxFps
        && videoStabMode == other.videoStabMode && oisMode == other.oisMode;
    }

    @Override public int hashCode () {
      int r = minFps;
      r = 31 * r + maxFps;
      r = 31 * r + videoStabMode;
      r = 31 * r + oisMode;
      return r;
    }

    @Override public String toString () {
      return label();
    }
  }

  public static boolean containsInt (int[] values, int target) {
    if (values == null) return false;
    for (int value : values) {
      if (value == target) return true;
    }
    return false;
  }

  /**
   * Builds an ordered fallback list of (fpsRange, videoStabMode, oisMode) candidates for
   * TEMPLATE_RECORD sessions across front, rear and auxiliary cameras.
   */
  public static List<RoundProfile> buildCandidates (List<int[]> fpsRangesFps,
                                                    boolean prefer60Fps,
                                                    boolean hasVideoStab,
                                                    boolean hasPreviewStab,
                                                    boolean hasOis) {
    Set<RoundProfile> ordered = new LinkedHashSet<>();
    int bestVideoStab = hasPreviewStab ? VIDEO_STAB_PREVIEW : (hasVideoStab ? VIDEO_STAB_ON : VIDEO_STAB_OFF);
    int bestOis = hasOis ? OIS_ON : OIS_OFF;

    int[] best60 = null;
    int[] altVar60 = null;
    int[] best30 = null;
    int[] highestFallback = null;
    if (fpsRangesFps != null && !fpsRangesFps.isEmpty()) {
      List<int[]> scaled = new ArrayList<>(fpsRangesFps.size());
      for (int[] range : fpsRangesFps) {
        if (range == null || range.length < 2) continue;
        scaled.add(new int[] {range[0] * 1000, range[1] * 1000});
        if (highestFallback == null || range[1] > highestFallback[1]
          || (range[1] == highestFallback[1] && range[0] > highestFallback[0])) {
          highestFallback = range;
        }
        if (range[1] == 60 && range[0] < 60) {
          if (altVar60 == null || range[0] > altVar60[0]) altVar60 = range;
        }
      }
      int[] picked60 = RoundCapture.bestRange(scaled, true);
      if (picked60 != null && picked60[1] == 60000) {
        best60 = new int[] {picked60[0] / 1000, picked60[1] / 1000};
      }
      int[] picked30 = RoundCapture.bestRange(scaled, false);
      if (picked30 != null) {
        best30 = new int[] {picked30[0] / 1000, picked30[1] / 1000};
      }
    }

    if (prefer60Fps && best60 != null) {
      addStabVariants(ordered, best60, bestVideoStab, hasVideoStab, bestOis);
      if (altVar60 != null && (altVar60[0] != best60[0] || altVar60[1] != best60[1])) {
        ordered.add(new RoundProfile(altVar60[0], altVar60[1], bestVideoStab, bestOis));
        if (bestVideoStab == VIDEO_STAB_PREVIEW && hasVideoStab) {
          ordered.add(new RoundProfile(altVar60[0], altVar60[1], VIDEO_STAB_ON, bestOis));
        }
        if (bestOis == OIS_ON && bestVideoStab != VIDEO_STAB_OFF) {
          ordered.add(new RoundProfile(altVar60[0], altVar60[1], VIDEO_STAB_OFF, OIS_ON));
        }
        ordered.add(new RoundProfile(altVar60[0], altVar60[1], VIDEO_STAB_OFF, OIS_OFF));
      }
    }

    if (best30 != null) {
      addStabVariants(ordered, best30, bestVideoStab, hasVideoStab, bestOis);
    }

    if (ordered.isEmpty()) {
      int[] fallback = highestFallback != null ? highestFallback : new int[] {30, 30};
      addStabVariants(ordered, fallback, bestVideoStab, hasVideoStab, bestOis);
    }

    return new ArrayList<>(ordered);
  }

  private static void addStabVariants (Set<RoundProfile> out, int[] range, int bestVideoStab, boolean hasVideoStab, int bestOis) {
    out.add(new RoundProfile(range[0], range[1], bestVideoStab, bestOis));
    if (bestVideoStab == VIDEO_STAB_PREVIEW && hasVideoStab) {
      out.add(new RoundProfile(range[0], range[1], VIDEO_STAB_ON, bestOis));
    }
    if (bestOis == OIS_ON && bestVideoStab != VIDEO_STAB_OFF) {
      out.add(new RoundProfile(range[0], range[1], VIDEO_STAB_OFF, OIS_ON));
    }
    if (bestVideoStab != VIDEO_STAB_OFF && bestOis == OIS_ON) {
      out.add(new RoundProfile(range[0], range[1], bestVideoStab, OIS_OFF));
      if (bestVideoStab == VIDEO_STAB_PREVIEW && hasVideoStab) {
        out.add(new RoundProfile(range[0], range[1], VIDEO_STAB_ON, OIS_OFF));
      }
    }
    out.add(new RoundProfile(range[0], range[1], VIDEO_STAB_OFF, OIS_OFF));
  }

  /** Picks the best preview size for square round-video cropping using RoundCapture's ranking. */
  public static int[] chooseRoundSize (List<int[]> sizes, int target) {
    if (sizes == null || sizes.isEmpty()) return null;
    List<int[]> sorted = new ArrayList<>(sizes);
    Collections.sort(sorted, (a, b) -> RoundCapture.compare(a[0], a[1], b[0], b[1], target));
    return sorted.get(0);
  }

  /** Matches Camera1's calculateDisplayOrientation() result for preview display & crop buffer. */
  public static int calculateDisplayOrientation (int sensorOrientation, int displayRotation, boolean frontFacing) {
    if (frontFacing) {
      int result = (sensorOrientation + displayRotation) % 360;
      return (360 - result) % 360;
    }
    return (sensorOrientation - displayRotation + 360) % 360;
  }

  /** Calculates JPEG/MediaRecorder orientation matching Camera1 conventions. */
  public static int calculateOutputRotation (int sensorOrientation, int outputOrientation, boolean frontFacing) {
    if (frontFacing) {
      return (sensorOrientation + outputOrientation) % 360;
    }
    return (sensorOrientation - outputOrientation + 360) % 360;
  }

  /**
   * Builds a column-major 4x4 UV transform matrix mapping upright display coordinates [0,1]^2
   * (with optional front-camera horizontal mirroring) into unrotated sensor SurfaceTexture coords
   * BEFORE multiplying by SurfaceTexture.getTransformMatrix().
   */
  public static void fillSurfaceTransform (float[] out, int sensorOrientation, int displayRotation, boolean frontFacing) {
    int angleDeg = frontFacing
      ? (sensorOrientation + displayRotation) % 360
      : (sensorOrientation - displayRotation + 360) % 360;
    double rad = Math.toRadians(angleDeg);
    float cos = (float) Math.cos(rad);
    float sin = (float) Math.sin(rad);
    // Clean exact 90-degree multiples to avoid tiny rounding drift.
    if (angleDeg == 0) { cos = 1f; sin = 0f; }
    else if (angleDeg == 90) { cos = 0f; sin = 1f; }
    else if (angleDeg == 180) { cos = -1f; sin = 0f; }
    else if (angleDeg == 270) { cos = 0f; sin = -1f; }

    float sx = frontFacing ? -1f : 1f;
    // M = T(0.5, 0.5) * R(angleDeg) * S(sx, 1) * T(-0.5, -0.5)
    float a = sx * cos;
    float b = -sin;
    float c = sx * sin;
    float d = cos;
    float tx = 0.5f - 0.5f * a - 0.5f * b;
    float ty = 0.5f - 0.5f * c - 0.5f * d;

    Arrays.fill(out, 0f);
    out[0] = a;
    out[1] = c;
    out[4] = b;
    out[5] = d;
    out[10] = 1f;
    out[12] = tx;
    out[13] = ty;
    out[15] = 1f;
  }

  /** Multiplies two column-major 4x4 matrices into out (safe even if out aliases lhs). */
  public static void multiply4x4 (float[] out, float[] lhs, float[] rhs) {
    float[] tmp = (out == lhs || out == rhs) ? new float[16] : out;
    for (int col = 0; col < 4; col++) {
      int c = col * 4;
      for (int row = 0; row < 4; row++) {
        tmp[c + row] =
          lhs[row] * rhs[c] +
          lhs[4 + row] * rhs[c + 1] +
          lhs[8 + row] * rhs[c + 2] +
          lhs[12 + row] * rhs[c + 3];
      }
    }
    if (tmp != out) {
      System.arraycopy(tmp, 0, out, 0, 16);
    }
  }

  public static String videoStabShort (int mode) {
    switch (mode) {
      case VIDEO_STAB_PREVIEW: return "Preview EIS";
      case VIDEO_STAB_ON: return "EIS";
      case VIDEO_STAB_OFF:
      default: return null;
    }
  }

  public static String videoStabName (Integer mode) {
    if (mode == null) return "N/A";
    switch (mode) {
      case VIDEO_STAB_OFF: return "OFF";
      case VIDEO_STAB_ON: return "ON (EIS)";
      case VIDEO_STAB_PREVIEW: return "PREVIEW_STABILIZATION";
      default: return "MODE_" + mode;
    }
  }

  public static String oisName (Integer mode) {
    if (mode == null) return "N/A";
    switch (mode) {
      case OIS_OFF: return "OFF";
      case OIS_ON: return "ON (OIS)";
      default: return "MODE_" + mode;
    }
  }

  public static String hardwareLevelName (Integer level) {
    if (level == null) return "UNKNOWN";
    switch (level) {
      case 0: return "LIMITED";
      case 1: return "FULL";
      case 2: return "LEGACY";
      case 3: return "LEVEL_3";
      case 4: return "EXTERNAL";
      default: return "LEVEL_" + level;
    }
  }

  public static String facingName (Integer facing) {
    if (facing == null) return "Unknown";
    switch (facing) {
      case 0: return "Front";
      case 1: return "Rear";
      case 2: return "External";
      default: return "Facing_" + facing;
    }
  }
}
