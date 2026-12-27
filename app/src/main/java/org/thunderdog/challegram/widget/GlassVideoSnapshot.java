package org.thunderdog.challegram.widget;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.TextureView;

import androidx.annotation.Nullable;

/** Rate-limited (20 FPS) live TextureView frame sampler for software glass captures. */
public final class GlassVideoSnapshot {
  static final int SAMPLE_SIZE = 96;
  static final long REFRESH_INTERVAL_MS = 50L;

  private final Handler handler = new Handler(Looper.getMainLooper());
  private SurfaceTexture source;
  private Bitmap frame;
  private boolean hasFrame;
  private long capturedRevision = -1, lastCaptureTime;
  private Runnable retry;

  /** UI thread only. Captures a tiny sample from the active TextureView at most every 50ms. */
  @Nullable
  public Bitmap frame (TextureView texture, long revision, Runnable onReady) {
    SurfaceTexture nextSource = texture.getSurfaceTexture();
    if (!texture.isAvailable() || nextSource == null || texture.getWidth() <= 0 || texture.getHeight() <= 0) {
      return hasFrame ? frame : null;
    }
    if (source != nextSource) {
      reset();
      source = nextSource;
    }
    if (hasFrame && capturedRevision == revision) {
      cancelRetry();
      return frame;
    }
    long now = SystemClock.uptimeMillis();
    long remaining = REFRESH_INTERVAL_MS - (now - lastCaptureTime);
    if (hasFrame && lastCaptureTime != 0 && remaining > 0) {
      requestRetry(onReady, remaining);
      return frame;
    }
    cancelRetry();
    if (frame == null) {
      frame = Bitmap.createBitmap(SAMPLE_SIZE, SAMPLE_SIZE, Bitmap.Config.ARGB_8888);
    }
    try {
      // TextureView.getBitmap reads the current frame from TextureView's own SurfaceTexture
      // consumer, avoiding the stale-buffer / failure trap of PixelCopy on a wrapped Surface.
      Bitmap copied = texture.getBitmap(frame);
      if (copied != null) {
        frame = copied;
        hasFrame = true;
        capturedRevision = revision;
        lastCaptureTime = now;
      }
    } catch (Throwable ignored) {
      // Decoder/PiP teardown can detach the layer mid-draw; retry on the next tick.
      lastCaptureTime = now;
      requestRetry(onReady, REFRESH_INTERVAL_MS);
    }
    return hasFrame ? frame : null;
  }

  private void requestRetry (Runnable onReady, long delay) {
    if (retry == null) {
      retry = () -> {
        retry = null;
        onReady.run();
      };
      handler.postDelayed(retry, delay);
    }
  }

  private void cancelRetry () {
    if (retry != null) {
      handler.removeCallbacks(retry);
      retry = null;
    }
  }

  public void reset () {
    cancelRetry();
    source = null;
    frame = null;
    hasFrame = false;
    capturedRevision = -1;
    lastCaptureTime = 0;
  }
}
