package org.thunderdog.challegram.ui.camera.legacy;

import java.util.List;

final class RoundCapture {
  private RoundCapture () { }

  static int compare (int w, int h, int otherW, int otherH, int target) {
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
