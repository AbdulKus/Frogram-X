package org.thunderdog.challegram.util;

/** Reusable, separable blur for the small opaque chat backdrops. Works with one-pixel edges too. */
public final class GlassBlur {
  private static final int RED_BLUE = 0x00ff00ff;
  private int[] scratch = new int[0];

  public void blur (int[] pixels, int width, int height) {
    if (width < 1 || height < 1 || pixels.length < width * height) throw new IllegalArgumentException();
    if (scratch.length < width * height) scratch = new int[width * height];
    for (int pass = 0; pass < 2; pass++) {
      filter(pixels, scratch, width, height, true);
      filter(scratch, pixels, width, height, false);
    }
  }

  private static void filter (int[] source, int[] target, int width, int height, boolean horizontal) {
    final int radius = 3, count = radius * 2 + 1;
    int length = horizontal ? width : height;
    int lines = horizontal ? height : width;
    int step = horizontal ? 1 : width;
    int lastOffset = (length - 1) * step;
    int enteringOffset = Math.min(length - 1, radius + 1) * step;
    for (int line = 0; line < lines; line++) {
      int base = horizontal ? line * width : line;
      // Each lane can fit a seven-pixel sum with room to spare. Subtract the
      // leaving pixel before adding the next one so neither lane can borrow.
      int redBlue = 0, green = 0;
      for (int k = -radius; k <= radius; k++) {
        int color = source[base + Math.max(0, Math.min(length - 1, k)) * step];
        redBlue += color & RED_BLUE;
        green += color >>> 8 & 255;
      }
      int leaving = base, entering = base + enteringOffset, last = base + lastOffset;
      for (int x = 0, targetIndex = base; x < length; x++, targetIndex += step) {
        target[targetIndex] = 0xff000000 | ((redBlue >>> 16) / count << 16)
          | (green / count << 8) | ((redBlue & 0xffff) / count);
        int old = source[leaving], next = source[entering];
        redBlue = redBlue - (old & RED_BLUE) + (next & RED_BLUE);
        green = green - (old >>> 8 & 255) + (next >>> 8 & 255);
        if (x >= radius) leaving += step;
        if (entering < last) entering += step;
      }
    }
  }
}
