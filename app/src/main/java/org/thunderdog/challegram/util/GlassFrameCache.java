package org.thunderdog.challegram.util;

/** Owns the completed blur independently of the scratch capture and its view lifetime. */
public final class GlassFrameCache {
  private final GlassBlur blur = new GlassBlur();
  private int[] output = new int[0];
  private int[] previousInput = new int[0];
  private int width, height;
  private boolean ready;

  public void clear () { ready = false; }
  public int[] pixels () { return output; }

  public boolean update (int[] source, int width, int height, boolean force) {
    if (width < 1 || height < 1 || source.length < width * height) throw new IllegalArgumentException();
    int size = width * height;
    if (ready && !force && this.width == width && this.height == height && samePixels(source, size)) return false;
    if (output.length < size) {
      output = new int[size];
      previousInput = new int[size];
    }
    System.arraycopy(source, 0, previousInput, 0, size);
    System.arraycopy(source, 0, output, 0, size);
    blur.blur(output, width, height);
    this.width = width;
    this.height = height;
    ready = true;
    return true;
  }

  private boolean samePixels (int[] source, int size) {
    for (int i = 0; i < size; i++) {
      if (source[i] != previousInput[i]) return false;
    }
    return true;
  }
}
