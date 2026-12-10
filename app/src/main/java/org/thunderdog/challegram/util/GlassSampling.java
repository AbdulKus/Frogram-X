package org.thunderdog.challegram.util;

/** Area averaging before blur keeps subpixel text from flashing on the coarse grid. */
public final class GlassSampling {
  private static final int RED_BLUE = 0x00ff00ff, GREEN = 0x0000ff00;

  private GlassSampling () { }

  public static void downsample2x (int[] source, int[] target, int width, int height) {
    if (width < 1 || height < 1 || source.length < width * height * 4 || target.length < width * height) throw new IllegalArgumentException();
    int stride = width * 2;
    for (int y = 0, out = 0; y < height; y++) {
      int row = y * 2 * stride;
      for (int i = row, end = row + stride; i < end; i += 2) {
        int a = source[i], b = source[i + 1], c = source[i + stride], d = source[i + stride + 1];
        // The vacant bytes leave room for each four-pixel sum before division.
        int redBlue = ((a & RED_BLUE) + (b & RED_BLUE) + (c & RED_BLUE) + (d & RED_BLUE)) >>> 2;
        int green = ((a & GREEN) + (b & GREEN) + (c & GREEN) + (d & GREEN)) >>> 2;
        target[out++] = 0xff000000 | (redBlue & RED_BLUE) | (green & GREEN);
      }
    }
  }
}
