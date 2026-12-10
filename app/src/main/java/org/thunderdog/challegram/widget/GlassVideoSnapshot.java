package org.thunderdog.challegram.widget;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.TextureView;

/** Asynchronous, double-buffered video samples for software glass captures. */
public final class GlassVideoSnapshot {
  private final Handler handler = new Handler(Looper.getMainLooper());
  private HandlerThread copyThread;
  private Handler copyHandler;
  private SurfaceTexture source;
  private Surface surface;
  private Bitmap frame, spare;
  private long generation, capturedRevision = -1, lastRequestTime;
  private boolean pending;
  private Runnable retry;
  private int retryCount;

  /** UI thread only. Drawing always uses the completed sample, never waits for the GPU. */
  public Bitmap frame (TextureView texture, long revision, Runnable onReady) {
    SurfaceTexture nextSource = texture.getSurfaceTexture();
    if (Build.VERSION.SDK_INT < 24 || !texture.isAvailable() || nextSource == null) return null;
    if (source != nextSource) {
      reset();
      source = nextSource;
      surface = new Surface(source);
    }
    long now = SystemClock.uptimeMillis();
    if (pending || capturedRevision == revision) return frame;
    long remaining = 33L - (now - lastRequestTime);
    if (lastRequestTime != 0 && remaining > 0) {
      requestRetry(onReady, remaining);
      return frame;
    }
    cancelRetry();
    if (spare == null) spare = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
    Bitmap destination = spare;
    long requestGeneration = generation;
    Surface requestSurface = surface;
    pending = true;
    lastRequestTime = now;
    Runnable request = () -> {
      try {
        PixelCopy.request(requestSurface, destination, result -> {
          if (requestGeneration != generation) return;
          pending = false;
          if (result == PixelCopy.SUCCESS) {
            spare = frame;
            frame = destination;
            capturedRevision = revision;
            retryCount = 0;
            onReady.run();
          } else if (retryCount++ < 2) {
            requestRetry(onReady, 34L);
          }
        }, handler);
      } catch (IllegalArgumentException | IllegalStateException ignored) {
        // Decoder/PiP transitions can remove the source before the copy starts.
        handler.post(() -> { if (requestGeneration == generation) pending = false; });
      }
    };
    // PixelCopy on some Android versions performs readback before returning.
    if (copyThread == null) {
      copyThread = new HandlerThread("GlassVideoCopy");
      copyThread.start();
      copyHandler = new Handler(copyThread.getLooper());
    }
    copyHandler.post(request);
    return frame;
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
    generation++;
    cancelRetry();
    retryCount = 0;
    if (surface != null) surface.release();
    if (copyThread != null) copyThread.quitSafely();
    copyThread = null;
    copyHandler = null;
    source = null;
    surface = null;
    pending = false;
    frame = spare = null;
    capturedRevision = -1;
    lastRequestTime = 0;
  }
}
