/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.camera;

import android.Manifest;
import android.annotation.TargetApi;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.DynamicRangeProfiles;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Range;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import org.thunderdog.challegram.BuildConfig;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.ui.camera.legacy.Camera2Support;
import org.thunderdog.challegram.ui.camera.legacy.Camera2Support.RoundProfile;
import org.thunderdog.challegram.unsorted.Settings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Camera2 module inspection, live round-video session telemetry, and active probe tests for Developer menu. */
public final class CameraDiagnostics {
  private static final long WARMUP_MS = 250L;
  private static final long MEASURE_MS = 1100L;
  private static final int MAX_LIVE_PROFILES_PER_CAMERA = 4;

  private CameraDiagnostics () { }

  public static final class PhysicalInfo {
    public final String id;
    public final String summary;

    PhysicalInfo (String id, String summary) {
      this.id = id;
      this.summary = summary;
    }
  }

  public static final class ProbeResult {
    public final RoundProfile profile;
    public final String status; // PASS, PARTIAL, FAIL
    public final float measuredFps;
    public final int frameCount;
    public final float maxGapMs;
    public final @Nullable Integer activeVideoStab;
    public final @Nullable Integer activeOis;
    public final @Nullable String activePhysicalId;
    public final @Nullable String error;

    ProbeResult (RoundProfile profile, String status, float measuredFps, int frameCount, float maxGapMs,
                 @Nullable Integer activeVideoStab, @Nullable Integer activeOis,
                 @Nullable String activePhysicalId, @Nullable String error) {
      this.profile = profile;
      this.status = status;
      this.measuredFps = measuredFps;
      this.frameCount = frameCount;
      this.maxGapMs = maxGapMs;
      this.activeVideoStab = activeVideoStab;
      this.activeOis = activeOis;
      this.activePhysicalId = activePhysicalId;
      this.error = error;
    }

    public String formatLine () {
      StringBuilder b = new StringBuilder();
      b.append('[').append(status).append("] ").append(profile.label());
      if (error != null) {
        b.append(" — ").append(error);
        return b.toString();
      }
      b.append(String.format(Locale.US, " · %.1f fps (%d frames, max gap %.0f ms)", measuredFps, frameCount, maxGapMs));
      b.append(" · HAL: EIS=").append(Camera2Support.videoStabName(activeVideoStab));
      b.append(", OIS=").append(Camera2Support.oisName(activeOis));
      if (activePhysicalId != null) {
        b.append(", phys=").append(activePhysicalId);
      }
      return b.toString();
    }
  }

  public static final class CameraReport {
    public final String cameraId;
    public final String facing;
    public final String hardwareLevel;
    public final boolean backwardCompatible;
    public final int sensorOrientation;
    public final boolean hasFlash;
    public final boolean hasVideoStab;
    public final boolean hasPreviewStab;
    public final boolean hasOis;
    public final boolean has60Fps;
    public final boolean hasContinuousVideoAf;
    public final float minZoom;
    public final float maxZoom;
    public final List<String> fpsRanges = new ArrayList<>();
    public final List<String> highSpeedRanges = new ArrayList<>();
    public final List<String> streamMaxFps = new ArrayList<>();
    public final List<String> afModes = new ArrayList<>();
    public final List<PhysicalInfo> physicalCameras = new ArrayList<>();
    public final @Nullable String selectedSize640;
    public final @Nullable String selectedSize480;
    public final List<RoundProfile> candidates = new ArrayList<>();
    public final List<String> dynamicRanges = new ArrayList<>();
    public final @Nullable String focalSummary;
    public final @Nullable String sensorSummary;
    public @Nullable Long openLatencyMs;
    public @Nullable String testError;
    public final List<ProbeResult> probeResults = new ArrayList<>();

    CameraReport (String cameraId, String facing, String hardwareLevel, boolean backwardCompatible,
                  int sensorOrientation, boolean hasFlash, boolean hasVideoStab, boolean hasPreviewStab,
                  boolean hasOis, boolean has60Fps, boolean hasContinuousVideoAf,
                  float minZoom, float maxZoom, @Nullable String selectedSize640,
                  @Nullable String selectedSize480, @Nullable String focalSummary,
                  @Nullable String sensorSummary) {
      this.cameraId = cameraId;
      this.facing = facing;
      this.hardwareLevel = hardwareLevel;
      this.backwardCompatible = backwardCompatible;
      this.sensorOrientation = sensorOrientation;
      this.hasFlash = hasFlash;
      this.hasVideoStab = hasVideoStab;
      this.hasPreviewStab = hasPreviewStab;
      this.hasOis = hasOis;
      this.has60Fps = has60Fps;
      this.hasContinuousVideoAf = hasContinuousVideoAf;
      this.minZoom = minZoom;
      this.maxZoom = maxZoom;
      this.selectedSize640 = selectedSize640;
      this.selectedSize480 = selectedSize480;
      this.focalSummary = focalSummary;
      this.sensorSummary = sensorSummary;
    }

    public String title () {
      return "Camera " + cameraId + " · " + facing + " · " + hardwareLevel;
    }

    public String compactSummary () {
      StringBuilder b = new StringBuilder();
      if (!probeResults.isEmpty()) {
        ProbeResult first = probeResults.get(0);
        b.append(first.status).append(' ')
          .append(String.format(Locale.US, "%.1f fps", first.measuredFps))
          .append(" · ");
      } else if (testError != null) {
        return "Test error: " + testError;
      }
      List<String> stabs = new ArrayList<>();
      if (hasPreviewStab) stabs.add("Preview EIS");
      else if (hasVideoStab) stabs.add("EIS");
      if (hasOis) stabs.add("OIS");
      b.append(stabs.isEmpty() ? "No stab" : join(stabs, " + "));
      b.append(" · 60fps: ").append(has60Fps ? "yes" : "no");
      if (selectedSize640 != null) b.append(" · ").append(selectedSize640);
      if (!backwardCompatible) b.append(" · aux");
      return b.toString();
    }

    public String fullText () {
      StringBuilder b = new StringBuilder();
      b.append(title()).append('\n');
      b.append("Backward compatible: ").append(backwardCompatible ? "yes" : "no")
        .append(" · Orientation: ").append(sensorOrientation).append("°\n");
      if (focalSummary != null) b.append("Optics: ").append(focalSummary).append('\n');
      if (sensorSummary != null) b.append("Sensor: ").append(sensorSummary).append('\n');
      b.append(String.format(Locale.US, "Zoom: %.2fx – %.2fx · Flash/torch: %s\n", minZoom, maxZoom, hasFlash ? "yes" : "no"));
      b.append("Stabilization: Preview EIS=").append(yesNo(hasPreviewStab))
        .append(", Video EIS=").append(yesNo(hasVideoStab))
        .append(", OIS=").append(yesNo(hasOis)).append('\n');
      b.append("AF: ").append(afModes.isEmpty() ? "none" : join(afModes, ", ")).append('\n');
      b.append("FPS ranges: ").append(fpsRanges.isEmpty() ? "none" : join(fpsRanges, ", ")).append('\n');
      if (!highSpeedRanges.isEmpty()) {
        b.append("High-speed FPS: ").append(join(highSpeedRanges, ", ")).append('\n');
      }
      if (!streamMaxFps.isEmpty()) {
        b.append("Stream max FPS: ").append(join(streamMaxFps, ", ")).append('\n');
      }
      if (!dynamicRanges.isEmpty()) {
        b.append("Dynamic ranges: ").append(join(dynamicRanges, ", ")).append('\n');
      }
      if (!physicalCameras.isEmpty()) {
        b.append("Physical modules (").append(physicalCameras.size()).append("):\n");
        for (PhysicalInfo p : physicalCameras) {
          b.append("  • ").append(p.id).append(": ").append(p.summary).append('\n');
        }
      }
      b.append("Round size (HQ/std): ")
        .append(selectedSize640 != null ? selectedSize640 : "—")
        .append(" / ")
        .append(selectedSize480 != null ? selectedSize480 : "—")
        .append('\n');
      if (!candidates.isEmpty()) {
        b.append("Fallback order:\n");
        int shown = Math.min(candidates.size(), 6);
        for (int i = 0; i < shown; i++) {
          b.append("  ").append(i + 1).append(". ").append(candidates.get(i).label()).append('\n');
        }
      }
      if (openLatencyMs != null) {
        b.append("Live probe (open ").append(openLatencyMs).append(" ms):\n");
      } else if (!probeResults.isEmpty() || testError != null) {
        b.append("Live probe:\n");
      }
      if (testError != null) {
        b.append("  [FAIL] ").append(testError).append('\n');
      }
      for (ProbeResult r : probeResults) {
        b.append("  ").append(r.formatLine()).append('\n');
      }
      return b.toString().trim();
    }
  }

  public interface ProgressListener {
    void onProgress (@NonNull String status, @NonNull List<CameraReport> reports);
    void onComplete (@NonNull List<CameraReport> reports, @Nullable String error);
  }

  private static volatile String lastLiveSummary = "No round-video session yet";
  private static volatile boolean legacyFallbackTriggered;
  private static volatile @Nullable String legacyFallbackReason;
  private static volatile List<CameraReport> lastReports = Collections.emptyList();
  private static final AtomicBoolean testRunning = new AtomicBoolean(false);

  public static boolean isTestRunning () {
    return testRunning.get();
  }

  public static boolean isLegacyFallbackTriggered () {
    return legacyFallbackTriggered;
  }

  public static @Nullable String getLegacyFallbackReason () {
    return legacyFallbackReason;
  }

  public static void recordLegacyFallback (@Nullable String reason) {
    legacyFallbackTriggered = true;
    legacyFallbackReason = reason;
  }

  public static void resetLegacyFallback () {
    legacyFallbackTriggered = false;
    legacyFallbackReason = null;
  }

  public static String getLastLiveSummary () {
    return lastLiveSummary;
  }

  public static void recordLiveSession (String backend, @Nullable String cameraId, boolean frontFacing,
                                        int width, int height, @Nullable RoundProfile requested,
                                        @Nullable Integer activeVideoStab, @Nullable Integer activeOis,
                                        float measuredFps, @Nullable String activePhysicalId) {
    StringBuilder b = new StringBuilder();
    b.append(backend);
    if (cameraId != null) b.append(" cam ").append(cameraId);
    b.append(frontFacing ? " (Front)" : " (Rear)");
    if (width > 0 && height > 0) b.append(" · ").append(width).append('x').append(height);
    if (requested != null) b.append(" · req ").append(requested.label());
    if (measuredFps > 0f) b.append(String.format(Locale.US, " · real %.1f fps", measuredFps));
    if (activeVideoStab != null || activeOis != null) {
      b.append(" · HAL EIS=").append(Camera2Support.videoStabName(activeVideoStab))
        .append(", OIS=").append(Camera2Support.oisName(activeOis));
    }
    if (activePhysicalId != null) b.append(" · phys=").append(activePhysicalId);
    lastLiveSummary = b.toString();
  }

  public static List<CameraReport> getLastReports () {
    return lastReports;
  }

  public static boolean hasCameraPermission (Context context) {
    return ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
  }

  public static String activeRoundBackendName () {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return "Camera1 (API < 21)";
    if (legacyFallbackTriggered) return "Camera1 fallback (" + (legacyFallbackReason != null ? legacyFallbackReason : "error") + ")";
    return "Camera2 API";
  }

  public static List<CameraReport> inspectAll (Context context) {
    List<CameraReport> reports = new ArrayList<>();
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
      return reports;
    }
    inspectAllApi21(context, reports);
    lastReports = reports;
    return reports;
  }

  @TargetApi(Build.VERSION_CODES.LOLLIPOP)
  private static void inspectAllApi21 (Context context, List<CameraReport> out) {
    CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
    if (cm == null) return;
    String[] ids;
    try {
      ids = cm.getCameraIdList();
    } catch (Throwable t) {
      Log.w(Log.TAG_CAMERA, "CameraDiagnostics: cannot list cameras", t);
      return;
    }
    boolean prefer60 = Settings.instance().prefer60FpsRoundVideos();
    for (String id : ids) {
      try {
        CameraCharacteristics cc = cm.getCameraCharacteristics(id);
        out.add(buildReport(cm, id, cc, prefer60));
      } catch (Throwable t) {
        Log.w(Log.TAG_CAMERA, "CameraDiagnostics: failed inspecting camera %s", t, id);
      }
    }
  }

  @TargetApi(Build.VERSION_CODES.LOLLIPOP)
  private static CameraReport buildReport (CameraManager cm, String id, CameraCharacteristics cc, boolean prefer60) {
    Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
    Integer hwLevel = cc.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL);
    int orientation = nonNull(cc.get(CameraCharacteristics.SENSOR_ORIENTATION), 0);
    int[] caps = cc.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
    boolean backward = Camera2Support.containsInt(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE);
    boolean hasFlash = Boolean.TRUE.equals(cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));

    int[] videoStabModes = cc.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
    boolean hasVideoStab = Camera2Support.containsInt(videoStabModes, Camera2Support.VIDEO_STAB_ON);
    boolean hasPreviewStab = Build.VERSION.SDK_INT >= 33
      && Camera2Support.containsInt(videoStabModes, Camera2Support.VIDEO_STAB_PREVIEW);

    int[] oisModes = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION);
    boolean hasOis = Camera2Support.containsInt(oisModes, Camera2Support.OIS_ON);

    int[] afModesRaw = cc.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
    boolean hasContVideoAf = Camera2Support.containsInt(afModesRaw, CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_VIDEO);

    Range<Integer>[] ranges = cc.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
    List<int[]> fpsFps = new ArrayList<>();
    boolean has60 = false;
    List<String> fpsLabels = new ArrayList<>();
    if (ranges != null) {
      for (Range<Integer> r : ranges) {
        fpsFps.add(new int[] {r.getLower(), r.getUpper()});
        fpsLabels.add(r.getLower() + "-" + r.getUpper());
        if (r.getUpper() >= 60) has60 = true;
      }
    }

    float minZoom = 1f;
    Float maxDigital = cc.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
    float maxZoom = maxDigital != null ? maxDigital : 1f;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Range<Float> zoomRange = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
      if (zoomRange != null) {
        minZoom = zoomRange.getLower();
        maxZoom = zoomRange.getUpper();
      }
    }

    StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
    String size640 = null, size480 = null;
    List<String> hsLabels = new ArrayList<>();
    List<String> minDurLabels = new ArrayList<>();
    if (map != null) {
      Size[] stSizes = map.getOutputSizes(SurfaceTexture.class);
      if (stSizes != null && stSizes.length > 0) {
        List<int[]> sizeList = new ArrayList<>(stSizes.length);
        for (Size s : stSizes) sizeList.add(new int[] {s.getWidth(), s.getHeight()});
        int[] p640 = Camera2Support.chooseRoundSize(sizeList, 640);
        int[] p480 = Camera2Support.chooseRoundSize(sizeList, 480);
        if (p640 != null) size640 = p640[0] + "x" + p640[1];
        if (p480 != null) size480 = p480[0] + "x" + p480[1];
        for (int[] candidate : new int[][] {p640, {1920, 1080}}) {
          if (candidate == null) continue;
          try {
            Size s = new Size(candidate[0], candidate[1]);
            long minNs = map.getOutputMinFrameDuration(SurfaceTexture.class, s);
            if (minNs > 0L) {
              float maxFps = 1_000_000_000f / minNs;
              minDurLabels.add(candidate[0] + "x" + candidate[1] + "~" + String.format(Locale.US, "%.0f", maxFps));
            }
          } catch (Throwable ignored) { }
        }
      }
      try {
        Range<Integer>[] hs = map.getHighSpeedVideoFpsRanges();
        if (hs != null) {
          for (Range<Integer> r : hs) {
            hsLabels.add(r.getLower() + "-" + r.getUpper());
          }
        }
      } catch (Throwable ignored) { }
    }

    String focalSummary = buildOpticsSummary(cc);
    String sensorSummary = buildSensorSummary(cc);

    CameraReport report = new CameraReport(
      id,
      Camera2Support.facingName(facing),
      Camera2Support.hardwareLevelName(hwLevel),
      backward,
      orientation,
      hasFlash,
      hasVideoStab,
      hasPreviewStab,
      hasOis,
      has60,
      hasContVideoAf,
      minZoom,
      maxZoom,
      size640,
      size480,
      focalSummary,
      sensorSummary
    );
    report.fpsRanges.addAll(fpsLabels);
    report.highSpeedRanges.addAll(hsLabels);
    report.streamMaxFps.addAll(minDurLabels);
    if (afModesRaw != null) {
      for (int mode : afModesRaw) report.afModes.add(afModeName(mode));
    }
    report.candidates.addAll(Camera2Support.buildCandidates(fpsFps, prefer60, hasVideoStab, hasPreviewStab, hasOis));

    if (Build.VERSION.SDK_INT >= 33) {
      try {
        DynamicRangeProfiles drp = cc.get(CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES);
        if (drp != null) {
          for (long profile : drp.getSupportedProfiles()) {
            report.dynamicRanges.add(dynamicRangeName(profile));
          }
        }
      } catch (Throwable ignored) { }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      try {
        Set<String> physIds = cc.getPhysicalCameraIds();
        if (physIds != null && !physIds.isEmpty()) {
          for (String pid : physIds) {
            try {
              CameraCharacteristics pcc = cm.getCameraCharacteristics(pid);
              String optics = buildOpticsSummary(pcc);
              String sensor = buildSensorSummary(pcc);
              int[] pois = pcc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION);
              boolean pHasOis = Camera2Support.containsInt(pois, Camera2Support.OIS_ON);
              Range<Integer>[] pFps = pcc.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
              boolean pHas60 = false;
              if (pFps != null) {
                for (Range<Integer> r : pFps) {
                  if (r.getUpper() >= 60) { pHas60 = true; break; }
                }
              }
              String info = (optics != null ? optics : "n/a")
                + (sensor != null ? " · " + sensor : "")
                + (pHasOis ? " · OIS" : "")
                + (pHas60 ? " · 60fps" : "");
              report.physicalCameras.add(new PhysicalInfo(pid, info));
            } catch (Throwable ignored) {
              report.physicalCameras.add(new PhysicalInfo(pid, "characteristics unavailable"));
            }
          }
        }
      } catch (Throwable ignored) { }
    }

    return report;
  }

  @TargetApi(Build.VERSION_CODES.LOLLIPOP)
  private static @Nullable String buildOpticsSummary (CameraCharacteristics cc) {
    float[] focals = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
    float[] apertures = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
    SizeF phys = cc.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
    StringBuilder b = new StringBuilder();
    if (focals != null && focals.length > 0) {
      b.append(String.format(Locale.US, "%.2f mm", focals[0]));
      if (phys != null && phys.getWidth() > 0f) {
        float eq = CameraLens.equivMm(focals[0], phys.getWidth());
        if (eq > 0f) b.append(String.format(Locale.US, " (~%.0f mm eq)", eq));
      }
    }
    if (apertures != null && apertures.length > 0) {
      if (b.length() > 0) b.append(" · ");
      b.append(String.format(Locale.US, "f/%.2f", apertures[0]));
    }
    return b.length() > 0 ? b.toString() : null;
  }

  @TargetApi(Build.VERSION_CODES.LOLLIPOP)
  private static @Nullable String buildSensorSummary (CameraCharacteristics cc) {
    Size active = cc.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
    SizeF phys = cc.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
    StringBuilder b = new StringBuilder();
    if (active != null) {
      float mp = (active.getWidth() * (float) active.getHeight()) / 1_000_000f;
      b.append(active.getWidth()).append('x').append(active.getHeight())
        .append(String.format(Locale.US, " (%.1f MP)", mp));
    }
    if (phys != null) {
      if (b.length() > 0) b.append(" · ");
      b.append(String.format(Locale.US, "%.2fx%.2f mm", phys.getWidth(), phys.getHeight()));
    }
    return b.length() > 0 ? b.toString() : null;
  }

  public static void runLiveTests (Context context, ProgressListener listener) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
      listener.onComplete(Collections.emptyList(), "Camera2 requires Android 5.0+");
      return;
    }
    if (!hasCameraPermission(context)) {
      listener.onComplete(inspectAll(context), "Camera permission required");
      return;
    }
    if (!testRunning.compareAndSet(false, true)) {
      return;
    }
    Context appContext = context.getApplicationContext();
    HandlerThread workerThread = new HandlerThread("CameraDiagWorker");
    HandlerThread callbackThread = new HandlerThread("CameraDiagCallback");
    workerThread.start();
    callbackThread.start();
    Handler workerHandler = new Handler(workerThread.getLooper());
    Handler callbackHandler = new Handler(callbackThread.getLooper());
    workerHandler.post(() -> {
      List<CameraReport> reports = inspectAll(appContext);
      String fatalError = null;
      try {
        // Callbacks MUST run on a separate looper so openLatch/sessLatch/closeLatch never block onOpened.
        runLiveTestsApi21(appContext, reports, callbackHandler, listener);
      } catch (Throwable t) {
        fatalError = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
        Log.e(Log.TAG_CAMERA, "CameraDiagnostics live test failed", t);
      } finally {
        lastReports = reports;
        testRunning.set(false);
        String finalError = fatalError;
        listener.onComplete(reports, finalError);
        callbackThread.quitSafely();
        workerThread.quitSafely();
      }
    });
  }

  @TargetApi(Build.VERSION_CODES.LOLLIPOP)
  private static void runLiveTestsApi21 (Context context, List<CameraReport> reports,
                                         Handler handler, ProgressListener listener) {
    CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
    if (cm == null) return;
    int targetSize = Settings.instance().needHqRoundVideos() ? 640 : 480;

    for (CameraReport report : reports) {
      if (!report.backwardCompatible) continue;
      listener.onProgress("Testing Camera " + report.cameraId + " (" + report.facing + ")...", reports);
      CameraCharacteristics cc;
      try {
        cc = cm.getCameraCharacteristics(report.cameraId);
      } catch (Throwable t) {
        report.testError = describeError(t);
        continue;
      }

      Size previewSize = pickProbeSize(cc, targetSize);
      if (previewSize == null) {
        report.testError = "No SurfaceTexture output sizes";
        continue;
      }

      List<RoundProfile> toTest = selectProbeProfiles(report.candidates);
      if (toTest.isEmpty()) {
        report.testError = "No candidate FPS/stabilization profiles";
        continue;
      }

      SurfaceTexture st = new SurfaceTexture(0);
      st.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
      Surface surface = new Surface(st);

      CameraDevice device = null;
      CameraCaptureSession session = null;
      CountDownLatch closeLatch = new CountDownLatch(1);
      try {
        long openStart = SystemClock.elapsedRealtime();
        AtomicReference<CameraDevice> devRef = new AtomicReference<>();
        AtomicReference<String> openErr = new AtomicReference<>();
        CountDownLatch openLatch = new CountDownLatch(1);
        try {
          cm.openCamera(report.cameraId, new CameraDevice.StateCallback() {
            @Override public void onOpened (@NonNull CameraDevice camera) {
              devRef.set(camera);
              openLatch.countDown();
            }
            @Override public void onDisconnected (@NonNull CameraDevice camera) {
              openErr.compareAndSet(null, "Disconnected");
              camera.close();
              openLatch.countDown();
            }
            @Override public void onError (@NonNull CameraDevice camera, int error) {
              openErr.compareAndSet(null, "CameraDevice error " + error);
              camera.close();
              openLatch.countDown();
            }
            @Override public void onClosed (@NonNull CameraDevice camera) {
              closeLatch.countDown();
            }
          }, handler);
        } catch (SecurityException se) {
          report.testError = "SecurityException: " + se.getMessage();
          continue;
        }
        if (!openLatch.await(5, TimeUnit.SECONDS)) {
          report.testError = "Open timed out (5s)";
          continue;
        }
        device = devRef.get();
        if (device == null) {
          report.testError = openErr.get() != null ? openErr.get() : "Open failed";
          continue;
        }
        report.openLatencyMs = SystemClock.elapsedRealtime() - openStart;

        AtomicReference<CameraCaptureSession> sessRef = new AtomicReference<>();
        AtomicReference<String> sessErr = new AtomicReference<>();
        CountDownLatch sessLatch = new CountDownLatch(1);
        device.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
          @Override public void onConfigured (@NonNull CameraCaptureSession s) {
            sessRef.set(s);
            sessLatch.countDown();
          }
          @Override public void onConfigureFailed (@NonNull CameraCaptureSession s) {
            sessErr.set("Session configure failed");
            sessLatch.countDown();
          }
        }, handler);
        if (!sessLatch.await(5, TimeUnit.SECONDS)) {
          report.testError = "Session configure timed out (5s)";
          continue;
        }
        session = sessRef.get();
        if (session == null) {
          report.testError = sessErr.get() != null ? sessErr.get() : "Session null";
          continue;
        }

        for (RoundProfile profile : toTest) {
          listener.onProgress("Cam " + report.cameraId + ": " + profile.label() + "...", reports);
          ProbeResult res = probeProfile(device, session, surface, cc, profile, handler);
          report.probeResults.add(res);
        }
      } catch (Throwable t) {
        report.testError = describeError(t);
      } finally {
        if (session != null) {
          try { session.stopRepeating(); } catch (Throwable ignored) { }
          try { session.close(); } catch (Throwable ignored) { }
        }
        if (device != null) {
          try { device.close(); } catch (Throwable ignored) { }
          try { closeLatch.await(1500, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
          }
        }
        surface.release();
        st.release();
      }
    }
  }

  @TargetApi(Build.VERSION_CODES.LOLLIPOP)
  private static ProbeResult probeProfile (CameraDevice device, CameraCaptureSession session,
                                           Surface surface, CameraCharacteristics cc,
                                           RoundProfile profile, Handler handler) {
    try {
      CaptureRequest.Builder builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
      builder.addTarget(surface);
      builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
      builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
      builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO);
      int[] afModes = cc.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
      if (Camera2Support.containsInt(afModes, CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
        builder.set(CaptureRequest.CONTROL_AF_MODE, CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
      }
      builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range.create(profile.minFps, profile.maxFps));
      builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, profile.videoStabMode);
      builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, profile.oisMode);

      long startAt = SystemClock.elapsedRealtime();
      long warmupEnd = startAt + WARMUP_MS;
      AtomicInteger frames = new AtomicInteger();
      AtomicLong firstTs = new AtomicLong(-1L);
      AtomicLong lastTs = new AtomicLong(-1L);
      AtomicLong maxGapNs = new AtomicLong(0L);
      AtomicReference<Integer> halVideoStab = new AtomicReference<>();
      AtomicReference<Integer> halOis = new AtomicReference<>();
      AtomicReference<String> halPhys = new AtomicReference<>();

      session.setRepeatingRequest(builder.build(), new CameraCaptureSession.CaptureCallback() {
        @Override public void onCaptureCompleted (@NonNull CameraCaptureSession s,
                                                  @NonNull CaptureRequest req,
                                                  @NonNull TotalCaptureResult result) {
          if (SystemClock.elapsedRealtime() < warmupEnd) return;
          Long ts = result.get(CaptureResult.SENSOR_TIMESTAMP);
          if (ts != null) {
            long prev = lastTs.getAndSet(ts);
            firstTs.compareAndSet(-1L, ts);
            if (prev > 0L && ts > prev) {
              long gap = ts - prev;
              while (true) {
                long cur = maxGapNs.get();
                if (gap <= cur || maxGapNs.compareAndSet(cur, gap)) break;
              }
            }
          }
          frames.incrementAndGet();
          Integer vs = result.get(CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE);
          if (vs != null) halVideoStab.set(vs);
          Integer ois = result.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE);
          if (ois != null) halOis.set(ois);
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            String phys = result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID);
            if (phys != null) halPhys.set(phys);
          }
        }
      }, handler);

      Thread.sleep(WARMUP_MS + MEASURE_MS);
      try { session.stopRepeating(); } catch (Throwable ignored) { }

      int count = frames.get();
      long f = firstTs.get(), l = lastTs.get();
      float fps = (count > 1 && l > f) ? ((count - 1) * 1_000_000_000f) / (l - f) : 0f;
      float maxGapMs = maxGapNs.get() / 1_000_000f;
      boolean fpsOk = fps >= profile.minFps - 3f;
      boolean stabOk = (profile.videoStabMode == Camera2Support.VIDEO_STAB_OFF
          || (halVideoStab.get() != null && halVideoStab.get() == profile.videoStabMode))
        && (profile.oisMode == Camera2Support.OIS_OFF
          || (halOis.get() != null && halOis.get() == profile.oisMode));
      String status = count == 0 ? "FAIL" : (fpsOk && stabOk ? "PASS" : "PARTIAL");
      return new ProbeResult(profile, status, fps, count, maxGapMs,
        halVideoStab.get(), halOis.get(), halPhys.get(),
        count == 0 ? "No frames received" : null);
    } catch (Throwable t) {
      return new ProbeResult(profile, "FAIL", 0f, 0, 0f, null, null, null, describeError(t));
    }
  }

  @TargetApi(Build.VERSION_CODES.LOLLIPOP)
  private static @Nullable Size pickProbeSize (CameraCharacteristics cc, int target) {
    StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
    if (map == null) return null;
    Size[] sizes = map.getOutputSizes(SurfaceTexture.class);
    if (sizes == null || sizes.length == 0) return null;
    List<int[]> list = new ArrayList<>(sizes.length);
    for (Size s : sizes) list.add(new int[] {s.getWidth(), s.getHeight()});
    int[] picked = Camera2Support.chooseRoundSize(list, target);
    return picked != null ? new Size(picked[0], picked[1]) : sizes[0];
  }

  private static List<RoundProfile> selectProbeProfiles (List<RoundProfile> candidates) {
    List<RoundProfile> out = new ArrayList<>();
    if (candidates.isEmpty()) return out;
    out.add(candidates.get(0));
    boolean has60Plain = false;
    boolean has30Stab = false;
    for (int i = 1; i < candidates.size() && out.size() < MAX_LIVE_PROFILES_PER_CAMERA; i++) {
      RoundProfile p = candidates.get(i);
      if (p.maxFps >= 60 && p.videoStabMode == Camera2Support.VIDEO_STAB_OFF && !has60Plain) {
        out.add(p);
        has60Plain = true;
      } else if (p.maxFps == 30 && p.videoStabMode != Camera2Support.VIDEO_STAB_OFF && !has30Stab) {
        out.add(p);
        has30Stab = true;
      } else if (p.maxFps == candidates.get(0).maxFps && p.videoStabMode != candidates.get(0).videoStabMode) {
        out.add(p);
      }
    }
    if (out.size() < 2 && candidates.size() > 1) {
      out.add(candidates.get(candidates.size() - 1));
    }
    return out;
  }

  public static String buildFullReport (Context context, List<CameraReport> reports) {
    StringBuilder b = new StringBuilder();
    b.append("Frogram X Camera Diagnostics\n");
    b.append("App: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n");
    b.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
      .append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
    b.append("Round backend: ").append(activeRoundBackendName()).append('\n');
    b.append("Round prefs: ").append(Settings.instance().needHqRoundVideos() ? "640px (HQ)" : "480px (std)")
      .append(", 60fps=").append(Settings.instance().prefer60FpsRoundVideos() ? "on" : "off").append('\n');
    b.append("Last live session: ").append(lastLiveSummary).append("\n\n");
    if (reports.isEmpty()) {
      b.append("No Camera2 modules reported.");
      return b.toString();
    }
    for (int i = 0; i < reports.size(); i++) {
      if (i > 0) b.append("\n\n");
      b.append(reports.get(i).fullText());
    }
    return b.toString();
  }

  private static String afModeName (int mode) {
    switch (mode) {
      case 0: return "OFF";
      case 1: return "AUTO";
      case 2: return "MACRO";
      case 3: return "CONTINUOUS_VIDEO";
      case 4: return "CONTINUOUS_PICTURE";
      case 5: return "EDOF";
      default: return "AF_" + mode;
    }
  }

  private static String dynamicRangeName (long profile) {
    if (profile == 1L) return "SDR";
    if (profile == 2L) return "HLG10";
    if (profile == 4L) return "HDR10";
    if (profile == 8L) return "HDR10+";
    if (profile == 16L) return "DOLBY_10B";
    if (profile == 32L) return "DOLBY_8B";
    return "DR_" + profile;
  }

  private static String describeError (Throwable t) {
    if (t instanceof CameraAccessException) {
      return "CameraAccessException(" + ((CameraAccessException) t).getReason() + "): " + t.getMessage();
    }
    String msg = t.getMessage();
    return msg != null && !msg.isEmpty() ? (t.getClass().getSimpleName() + ": " + msg) : t.getClass().getSimpleName();
  }

  private static String yesNo (boolean value) {
    return value ? "yes" : "no";
  }

  private static int nonNull (@Nullable Integer value, int fallback) {
    return value != null ? value : fallback;
  }

  private static String join (List<String> items, String sep) {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < items.size(); i++) {
      if (i > 0) b.append(sep);
      b.append(items.get(i));
    }
    return b.toString();
  }
}
