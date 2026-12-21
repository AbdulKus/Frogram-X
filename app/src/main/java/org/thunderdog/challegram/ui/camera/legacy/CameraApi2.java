/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.camera.legacy;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.MeteringRectangle;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.CamcorderProfile;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.SystemClock;
import android.util.Range;
import android.util.Size;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.exifinterface.media.ExifInterface;

import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.config.Device;
import org.thunderdog.challegram.filegen.TdlibFileGenerationManager;
import org.thunderdog.challegram.loader.ImageGalleryFile;
import org.thunderdog.challegram.ui.camera.CameraDiagnostics;
import org.thunderdog.challegram.ui.camera.CameraFeatures;
import org.thunderdog.challegram.ui.camera.legacy.Camera2Support.RoundProfile;
import org.thunderdog.challegram.unsorted.Settings;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import me.vkryl.core.MathUtils;
import me.vkryl.core.lambda.RunnableData;
import me.vkryl.core.unit.ByteUnit;
import okio.BufferedSink;
import okio.Okio;

/** Camera2 implementation of CameraApi with full EIS/Preview EIS/OIS stabilization, 60 FPS fallback and telemetry. */
@TargetApi(Build.VERSION_CODES.LOLLIPOP)
public class CameraApi2 extends CameraApi implements MediaRecorder.OnInfoListener {
  private final CameraManager cameraManager;

  private String[] cameraIds;
  private String activeCameraId;
  private CameraCharacteristics activeCharacteristics;
  private boolean activeFrontFacing;
  private int activeSensorOrientation;
  private Size previewSize, outputPictureSize, outputVideoSize;
  private List<RoundProfile> roundCandidates = Collections.emptyList();
  private volatile RoundProfile activeProfile;

  private CameraDevice cameraDevice;
  private CameraCaptureSession captureSession;
  private Surface previewSurface;
  private ImageReader imageReader;
  private CaptureRequest.Builder previewBuilder;
  private volatile boolean closing;
  private CountDownLatch closeLatch;

  private boolean hasVideoStab, hasPreviewStab, hasOis;
  private int[] availableAfModes;
  private int[] availableAntibandingModes;
  private Rect activeArraySize;
  private float minZoomRatio = 1f, maxZoomRatio = 1f;
  private float currentZoomRatio = 1f;
  private volatile int exposureMin, exposureMax, exposureIndex;
  private int pendingPictureRotation;

  // Live telemetry updated on backgroundThread from CaptureResult.
  private long telemetryWindowStartNs;
  private int telemetryFrames;
  private volatile float measuredFps;
  private volatile Integer reportedVideoStab;
  private volatile Integer reportedOis;
  private volatile String reportedPhysicalId;
  private long lastTelemetryLogMs;
  private final float[] orientMatrix = new float[16];
  private final float[] tempMatrix = new float[16];

  private MediaRecorder videoRecorder;
  private Surface recorderSurface;
  private File videoFile;

  public CameraApi2 (Context context, CameraManagerLegacy manager) {
    super(context, manager);
    this.cameraManager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
  }

  @Override
  public boolean adjustsSurfaceTransform () {
    // Camera2's BufferQueue already bakes SENSOR_ORIENTATION and front MIRROR_MODE_AUTO
    // into SurfaceTexture.getTransformMatrix(); only compensate non-zero display rotation.
    return mDisplayOrientation != 0;
  }

  @Override
  public void adjustSurfaceTransform (float[] matrix) {
    if (mDisplayOrientation == 0) return;
    int deltaDeg = (360 - (mDisplayOrientation % 360)) % 360;
    Camera2Support.fillSurfaceTransform(orientMatrix, deltaDeg, 0, false);
    Camera2Support.multiply4x4(tempMatrix, matrix, orientMatrix);
    System.arraycopy(tempMatrix, 0, matrix, 0, 16);
  }

  private void resetContextualSettings () {
    resetFlashMode();
    resetZoom();
  }

  @Override
  protected void onNextCameraSourceRequested () {
    final boolean wasActive = isCameraActive;
    if (mNumberOfCameras <= 1 || cameraIds == null || cameraIds.length <= 1) return;
    resetContextualSettings();
    manager.resetRenderState(true);
    int nextIndex = getNextCameraIndex();
    boolean forward = nextIndex >= getRequestedCameraIndex();
    boolean toFrontFace = isFrontCamera(cameraIds[nextIndex]);
    manager.onCameraSourceChange(false, forward, toFrontFace);
    if (wasActive) {
      setCameraActive(false);
    }
    setRequestedCameraIndex(nextIndex);
    if (wasActive) {
      setCameraActive(true);
    }
    manager.onCameraSourceChange(true, forward, toFrontFace);
  }

  private boolean isFrontCamera (String id) {
    try {
      CameraCharacteristics cc = cameraManager.getCameraCharacteristics(id);
      Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
      return facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT;
    } catch (Throwable ignored) {
      return false;
    }
  }

  @Override
  protected void onResetRequestedSettings () {
    cameraIds = null;
    currentZoomRatio = 1f;
    exposureIndex = 0;
  }

  private void enumerateCameras () throws CameraAccessException {
    String[] rawIds = cameraManager.getCameraIdList();
    String primaryFront = null;
    String primaryRear = null;
    List<String> compatible = new ArrayList<>();
    for (String id : rawIds) {
      CameraCharacteristics cc = cameraManager.getCameraCharacteristics(id);
      int[] caps = cc.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
      if (!Camera2Support.containsInt(caps, CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE)) {
        continue;
      }
      compatible.add(id);
      Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
      if (facing != null) {
        if (facing == CameraCharacteristics.LENS_FACING_FRONT && primaryFront == null) {
          primaryFront = id;
        } else if (facing == CameraCharacteristics.LENS_FACING_BACK && primaryRear == null) {
          primaryRear = id;
        }
      }
    }
    List<String> ordered = new ArrayList<>();
    if (primaryFront != null && primaryRear != null) {
      if (manager.preferFrontFacingCamera()) {
        ordered.add(primaryFront);
        ordered.add(primaryRear);
      } else {
        ordered.add(primaryRear);
        ordered.add(primaryFront);
      }
    } else if (!compatible.isEmpty()) {
      ordered.addAll(compatible);
    }
    cameraIds = ordered.toArray(new String[0]);
    setNumberOfCameras(cameraIds.length);
  }

  @Override
  protected boolean prepareCamera () throws Throwable {
    if (cameraManager == null) {
      throw new IllegalStateException("CameraManager unavailable");
    }
    if (cameraIds == null || cameraIds.length == 0) {
      enumerateCameras();
    }
    if (cameraIds.length == 0) {
      manager.showFatalError("No compatible Camera2 devices");
      return false;
    }

    activeCameraId = cameraIds[getRequestedCameraIndex()];
    activeCharacteristics = cameraManager.getCameraCharacteristics(activeCameraId);
    Integer facing = activeCharacteristics.get(CameraCharacteristics.LENS_FACING);
    activeFrontFacing = facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT;
    Integer orientation = activeCharacteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
    activeSensorOrientation = orientation != null ? orientation : 0;
    activeArraySize = activeCharacteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);

    CameraFeatures features = new CameraFeatures(true);
    if (activeFrontFacing) {
      features.add(CameraFeatures.FEATURE_FACING_FRONT);
    }

    availableAfModes = activeCharacteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
    if (Camera2Support.containsInt(availableAfModes, CameraCharacteristics.CONTROL_AF_MODE_AUTO)) {
      features.add(CameraFeatures.FEATURE_FOCUS_AUTO);
    }
    if (Camera2Support.containsInt(availableAfModes, CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_PICTURE)) {
      features.add(CameraFeatures.FEATURE_FOCUS_CONTINUOUS_PICTURE);
    }
    if (Camera2Support.containsInt(availableAfModes, CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
      features.add(CameraFeatures.FEATURE_FOCUS_CONTINUOUS_VIDEO);
    }
    availableAntibandingModes = activeCharacteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES);

    features.add(CameraFeatures.FEATURE_FLASH_OFF);
    if (Boolean.TRUE.equals(activeCharacteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
      features.add(CameraFeatures.FEATURE_FLASH_ON);
      features.add(CameraFeatures.FEATURE_FLASH_AUTO);
      features.add(CameraFeatures.FEATURE_FLASH_TORCH);
    }

    minZoomRatio = 1f;
    Float maxDigital = activeCharacteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
    maxZoomRatio = maxDigital != null ? Math.max(1f, maxDigital) : 1f;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Range<Float> zr = activeCharacteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
      if (zr != null) {
        minZoomRatio = Math.max(0.1f, zr.getLower());
        maxZoomRatio = Math.max(1f, zr.getUpper());
      }
    }
    if (maxZoomRatio > 1.05f) {
      features.add(CameraFeatures.FEATURE_ZOOM);
      features.setMaxZoom(Math.round((maxZoomRatio - 1f) * 10f));
    }
    currentZoomRatio = 1f;

    Integer maxAfRegions = activeCharacteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF);
    Integer maxAeRegions = activeCharacteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE);
    if (maxAfRegions != null && maxAfRegions > 0) features.add(CameraFeatures.FEATURE_AREA_FOCUS);
    if (maxAeRegions != null && maxAeRegions > 0) features.add(CameraFeatures.FEATURE_AREA_METERING);

    Range<Integer> aeComp = activeCharacteristics.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
    exposureMin = aeComp != null ? aeComp.getLower() : 0;
    exposureMax = aeComp != null ? aeComp.getUpper() : 0;
    exposureIndex = 0;

    int[] videoStabModes = activeCharacteristics.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
    hasVideoStab = Camera2Support.containsInt(videoStabModes, Camera2Support.VIDEO_STAB_ON);
    hasPreviewStab = Build.VERSION.SDK_INT >= 33
      && Camera2Support.containsInt(videoStabModes, Camera2Support.VIDEO_STAB_PREVIEW);
    int[] oisModes = activeCharacteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION);
    hasOis = Camera2Support.containsInt(oisModes, Camera2Support.OIS_ON);

    setCameraDeviceFeatures(features);
    setupSizes();

    Range<Integer>[] ranges = activeCharacteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
    List<int[]> fpsList = new ArrayList<>();
    if (ranges != null) {
      for (Range<Integer> r : ranges) {
        fpsList.add(new int[] {r.getLower(), r.getUpper()});
      }
    }
    roundCandidates = Camera2Support.buildCandidates(
      fpsList,
      Settings.instance().prefer60FpsRoundVideos(),
      hasVideoStab,
      hasPreviewStab,
      hasOis
    );
    activeProfile = roundCandidates.isEmpty() ? null : roundCandidates.get(0);
    roundFrameRate = activeProfile != null ? Math.min(60, Math.max(30, activeProfile.maxFps)) : 30;
    return previewSize != null;
  }

  private void setupSizes () {
    StreamConfigurationMap map = activeCharacteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
    if (map == null) return;
    Size[] stSizes = map.getOutputSizes(SurfaceTexture.class);
    if (stSizes == null || stSizes.length == 0) return;

    int displayOrientation = calculateDisplayOrientation();
    boolean isRotated = U.isRotated(displayOrientation);
    int reqW = mPreviewWidth > 0 ? mPreviewWidth : 1280;
    int reqH = mPreviewHeight > 0 ? mPreviewHeight : 720;
    if (isRotated) {
      int t = reqW;
      reqW = reqH;
      reqH = t;
    }

    int maxResolution = manager.getMaxResolution();
    if (manager.useRoundRender() && maxResolution > 0) {
      List<int[]> list = new ArrayList<>(stSizes.length);
      for (Size s : stSizes) list.add(new int[] {s.getWidth(), s.getHeight()});
      int[] picked = Camera2Support.chooseRoundSize(list, maxResolution);
      previewSize = picked != null ? new Size(picked[0], picked[1]) : stSizes[0];
    } else {
      float desiredRatio = (float) reqW / Math.max(1f, (float) reqH);
      long desiredSquare = maxResolution > 0 ? (long) maxResolution * maxResolution : (long) reqW * reqH;
      Size best = stSizes[0];
      for (Size s : stSizes) {
        if (comparePreviewSizes(s.getWidth(), s.getHeight(), best.getWidth(), best.getHeight(), desiredSquare, desiredRatio) < 0) {
          best = s;
        }
      }
      previewSize = best;
    }

    if (!manager.useRoundRender()) {
      Size[] jpegSizes = map.getOutputSizes(ImageFormat.JPEG);
      if (jpegSizes != null && jpegSizes.length > 0) {
        float desiredRatio = MathUtils.aspectRatio(previewSize.getWidth(), previewSize.getHeight());
        float ratio = 1f / Math.max(1f, desiredRatio);
        long targetSquare = 1280L * Math.max(1L, (long) (1280f * ratio));
        Size best = jpegSizes[0];
        for (Size s : jpegSizes) {
          if (comparePreviewSizes(s.getWidth(), s.getHeight(), best.getWidth(), best.getHeight(), targetSquare, desiredRatio) < 0) {
            best = s;
          }
        }
        outputPictureSize = best;
      }
      Size[] videoSizes = map.getOutputSizes(MediaRecorder.class);
      if (videoSizes != null && videoSizes.length > 0) {
        float desiredRatio = MathUtils.aspectRatio(reqW, reqH);
        Size best = videoSizes[0];
        for (Size s : videoSizes) {
          if (compareOutputSizes(s.getWidth(), s.getHeight(), best.getWidth(), best.getHeight(), desiredRatio, manager.getMaxResolution()) < 0) {
            best = s;
          }
        }
        outputVideoSize = best;
      }
    }

    manager.setAspectRatio(
      isRotated ? previewSize.getHeight() : previewSize.getWidth(),
      isRotated ? previewSize.getWidth() : previewSize.getHeight()
    );
  }

  @Override
  protected int getCameraOutputWidth () {
    return previewSize != null ? previewSize.getWidth() : 0;
  }

  @Override
  protected int getCameraOutputHeight () {
    return previewSize != null ? previewSize.getHeight() : 0;
  }

  @SuppressLint("MissingPermission")
  @Override
  protected boolean openCamera (SurfaceTexture texture) throws Throwable {
    if (activeCameraId == null || previewSize == null) return false;
    closing = false;
    telemetryWindowStartNs = 0L;
    telemetryFrames = 0;
    measuredFps = 0f;
    reportedVideoStab = null;
    reportedOis = null;
    reportedPhysicalId = null;
    lastTelemetryLogMs = 0L;

    texture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
    previewSurface = new Surface(texture);

    AtomicReference<CameraDevice> devRef = new AtomicReference<>();
    AtomicReference<Throwable> errRef = new AtomicReference<>();
    CountDownLatch openLatch = new CountDownLatch(1);
    CountDownLatch currentCloseLatch = new CountDownLatch(1);
    closeLatch = currentCloseLatch;
    cameraManager.openCamera(activeCameraId, new CameraDevice.StateCallback() {
      @Override public void onOpened (@NonNull CameraDevice camera) {
        devRef.set(camera);
        openLatch.countDown();
      }
      @Override public void onDisconnected (@NonNull CameraDevice camera) {
        camera.close();
        if (!closing) {
          errRef.compareAndSet(null, new IllegalStateException("Camera2 disconnected"));
          if (openLatch.getCount() == 0) {
            handleRuntimeFailure("Camera2 disconnected");
          }
        }
        openLatch.countDown();
      }
      @Override public void onError (@NonNull CameraDevice camera, int error) {
        camera.close();
        String msg = "Camera2 error " + error;
        if (!closing) {
          errRef.compareAndSet(null, new IllegalStateException(msg));
          if (openLatch.getCount() == 0) {
            handleRuntimeFailure(msg);
          }
        }
        openLatch.countDown();
      }
      @Override public void onClosed (@NonNull CameraDevice camera) {
        currentCloseLatch.countDown();
      }
    }, getBackgroundHandler());

    if (!openLatch.await(5, TimeUnit.SECONDS)) {
      CameraDiagnostics.recordLegacyFallback("Camera2 open timeout");
      throw new IllegalStateException("Camera2 open timeout");
    }
    cameraDevice = devRef.get();
    if (cameraDevice == null) {
      Throwable err = errRef.get();
      String reason = err != null ? err.getMessage() : "Camera2 open failed";
      CameraDiagnostics.recordLegacyFallback(reason);
      throw err != null ? err : new IllegalStateException(reason);
    }

    List<Surface> surfaces = new ArrayList<>(2);
    surfaces.add(previewSurface);
    if (!manager.useRoundRender() && outputPictureSize != null) {
      imageReader = ImageReader.newInstance(outputPictureSize.getWidth(), outputPictureSize.getHeight(), ImageFormat.JPEG, 2);
      imageReader.setOnImageAvailableListener(this::onImageAvailable, getBackgroundHandler());
      surfaces.add(imageReader.getSurface());
    }

    return createSessionAndStart(surfaces, null);
  }

  private boolean createSessionAndStart (List<Surface> surfaces, @Nullable Surface extraTarget) throws Throwable {
    if (cameraDevice == null) return false;
    AtomicReference<CameraCaptureSession> sessRef = new AtomicReference<>();
    CountDownLatch sessLatch = new CountDownLatch(1);
    cameraDevice.createCaptureSession(surfaces, new CameraCaptureSession.StateCallback() {
      @Override public void onConfigured (@NonNull CameraCaptureSession session) {
        sessRef.set(session);
        sessLatch.countDown();
      }
      @Override public void onConfigureFailed (@NonNull CameraCaptureSession session) {
        sessLatch.countDown();
      }
    }, getBackgroundHandler());

    if (!sessLatch.await(5, TimeUnit.SECONDS) || sessRef.get() == null) {
      CameraDiagnostics.recordLegacyFallback("Camera2 session configure failed");
      throw new IllegalStateException("Camera2 session configure failed");
    }
    captureSession = sessRef.get();

    int template = (manager.useRoundRender() || extraTarget != null)
      ? CameraDevice.TEMPLATE_RECORD : CameraDevice.TEMPLATE_PREVIEW;
    previewBuilder = cameraDevice.createCaptureRequest(template);
    previewBuilder.addTarget(previewSurface);
    if (extraTarget != null) {
      previewBuilder.addTarget(extraTarget);
    }
    applyBaseControls(previewBuilder);

    if (manager.useRoundRender() && !roundCandidates.isEmpty()) {
      for (RoundProfile candidate : roundCandidates) {
        applyRoundProfile(previewBuilder, candidate);
        try {
          captureSession.setRepeatingRequest(previewBuilder.build(), captureCallback, getBackgroundHandler());
          activeProfile = candidate;
          roundFrameRate = candidate.maxFps >= 60 ? 60 : 30;
          Log.i(Log.TAG_CAMERA, "Camera2 cam=%s (%s) %dx%d using %s",
            activeCameraId, activeFrontFacing ? "Front" : "Rear",
            previewSize.getWidth(), previewSize.getHeight(), candidate.label());
          CameraDiagnostics.recordLiveSession("Camera2", activeCameraId, activeFrontFacing,
            previewSize.getWidth(), previewSize.getHeight(), candidate, null, null, 0f, null);
          return true;
        } catch (IllegalArgumentException | CameraAccessException unsupported) {
          Log.w(Log.TAG_CAMERA, "Camera2 rejected profile %s on cam=%s", candidate.label(), activeCameraId);
        }
      }
      CameraDiagnostics.recordLegacyFallback("No accepted Camera2 profile");
      throw new IllegalStateException("No accepted Camera2 round profile");
    }

    if (hasPreviewStab) {
      previewBuilder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, Camera2Support.VIDEO_STAB_PREVIEW);
    } else if (hasVideoStab && extraTarget != null) {
      previewBuilder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, Camera2Support.VIDEO_STAB_ON);
    }
    if (hasOis) {
      previewBuilder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, Camera2Support.OIS_ON);
    }
    captureSession.setRepeatingRequest(previewBuilder.build(), captureCallback, getBackgroundHandler());
    if (!manager.useRoundRender()) {
      manager.applyTextureTransform(activeSensorOrientation, mDisplayOrientation, activeFrontFacing, previewSize.getWidth(), previewSize.getHeight());
      manager.onRenderedFirstFrame();
    } else {
      manager.clearTextureTransform();
    }
    return true;
  }

  private void applyBaseControls (CaptureRequest.Builder builder) {
    builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
    builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO);
    if (Camera2Support.containsInt(availableAntibandingModes, CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO)) {
      builder.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO);
    }
    if (manager.useRoundRender() && Camera2Support.containsInt(availableAfModes, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
      builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
    } else if (Camera2Support.containsInt(availableAfModes, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)) {
      builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
    } else if (Camera2Support.containsInt(availableAfModes, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
      builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
    } else if (Camera2Support.containsInt(availableAfModes, CaptureRequest.CONTROL_AF_MODE_AUTO)) {
      builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO);
    }
    applyFlashToBuilder(builder);
    applyZoomToBuilder(builder);
    if (exposureMin != 0 || exposureMax != 0) {
      builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, Math.max(exposureMin, Math.min(exposureMax, exposureIndex)));
    }
  }

  private void applyRoundProfile (CaptureRequest.Builder builder, RoundProfile profile) {
    builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range.create(profile.minFps, profile.maxFps));
    builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, profile.videoStabMode);
    builder.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, profile.oisMode);
  }

  private void applyFlashToBuilder (CaptureRequest.Builder builder) {
    boolean hasFlash = mFeatures != null && mFeatures.has(CameraFeatures.FEATURE_FLASH_TORCH);
    if (!hasFlash) {
      builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
      builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
      return;
    }
    switch (mFlashMode) {
      case CameraFeatures.FEATURE_FLASH_TORCH:
        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
        break;
      case CameraFeatures.FEATURE_FLASH_ON:
        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH);
        builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
        break;
      case CameraFeatures.FEATURE_FLASH_AUTO:
        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH);
        builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
        break;
      case CameraFeatures.FEATURE_FLASH_OFF:
      default:
        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
        break;
    }
  }

  private void applyZoomToBuilder (CaptureRequest.Builder builder) {
    float clamped = Math.max(minZoomRatio, Math.min(maxZoomRatio, currentZoomRatio));
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clamped);
    } else if (activeArraySize != null && clamped > 1f) {
      int w = Math.round(activeArraySize.width() / clamped);
      int h = Math.round(activeArraySize.height() / clamped);
      int left = activeArraySize.left + (activeArraySize.width() - w) / 2;
      int top = activeArraySize.top + (activeArraySize.height() - h) / 2;
      builder.set(CaptureRequest.SCALER_CROP_REGION, new Rect(left, top, left + w, top + h));
    } else if (activeArraySize != null) {
      builder.set(CaptureRequest.SCALER_CROP_REGION, activeArraySize);
    }
  }

  private void updateRepeatingRequest () {
    if (captureSession == null || previewBuilder == null || closing) return;
    try {
      captureSession.setRepeatingRequest(previewBuilder.build(), captureCallback, getBackgroundHandler());
    } catch (Throwable t) {
      Log.w(Log.TAG_CAMERA, "Camera2: failed to update repeating request", t);
    }
  }

  private final CameraCaptureSession.CaptureCallback captureCallback = new CameraCaptureSession.CaptureCallback() {
    @Override public void onCaptureCompleted (@NonNull CameraCaptureSession session,
                                              @NonNull CaptureRequest request,
                                              @NonNull TotalCaptureResult result) {
      if (!manager.useRoundRender() && !closing) {
        manager.onRenderedFirstFrame();
      }
      Long ts = result.get(CaptureResult.SENSOR_TIMESTAMP);
      if (ts != null) {
        if (telemetryWindowStartNs == 0L) {
          telemetryWindowStartNs = ts;
          telemetryFrames = 0;
        } else {
          telemetryFrames++;
          long elapsedNs = ts - telemetryWindowStartNs;
          if (elapsedNs >= 1_000_000_000L) {
            measuredFps = telemetryFrames * 1_000_000_000f / elapsedNs;
            telemetryWindowStartNs = ts;
            telemetryFrames = 0;
          }
        }
      }
      Integer vs = result.get(CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE);
      Integer ois = result.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE);
      if (vs != null) reportedVideoStab = vs;
      if (ois != null) reportedOis = ois;
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        String phys = result.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID);
        if (phys != null) reportedPhysicalId = phys;
      }
      long now = SystemClock.elapsedRealtime();
      if (now - lastTelemetryLogMs >= 500L && manager.useRoundRender() && previewSize != null) {
        lastTelemetryLogMs = now;
        CameraDiagnostics.recordLiveSession("Camera2", activeCameraId, activeFrontFacing,
          previewSize.getWidth(), previewSize.getHeight(), activeProfile,
          reportedVideoStab, reportedOis, measuredFps, reportedPhysicalId);
      }
    }
  };

  private void handleRuntimeFailure (String reason) {
    Log.w(Log.TAG_CAMERA, "Camera2 runtime failure: %s — switching to legacy", reason);
    CameraDiagnostics.recordLegacyFallback(reason);
    manager.switchToLegacyApi();
  }

  @Override
  protected void onFlashModeChange (int newFlashMode) {
    if (previewBuilder != null && captureSession != null) {
      int prev = mFlashMode;
      mFlashMode = newFlashMode;
      applyFlashToBuilder(previewBuilder);
      updateRepeatingRequest();
      mFlashMode = prev;
    }
  }

  @Override
  protected void onZoomChanged (float zoom) {
    float next = 1f + Math.max(0f, zoom) / 10f;
    currentZoomRatio = Math.max(minZoomRatio, Math.min(maxZoomRatio, next));
    if (previewBuilder != null && captureSession != null) {
      applyZoomToBuilder(previewBuilder);
      updateRepeatingRequest();
    }
  }

  @Override
  protected void onDisplayOrientationChanged () {
    if (!manager.useRoundRender() && isCameraActive && previewSize != null) {
      manager.applyTextureTransform(activeSensorOrientation, mDisplayOrientation, activeFrontFacing, previewSize.getWidth(), previewSize.getHeight());
    }
    // RoundVideoRecorder queries adjustSurfaceTransform() per frame with updated mDisplayOrientation.
  }

  @Override
  protected void onForcedOrientationChange () { }

  @Override
  protected int calculateDisplayOrientation () {
    return Camera2Support.calculateDisplayOrientation(activeSensorOrientation, mDisplayOrientation, activeFrontFacing);
  }

  @Override
  protected int getSensorOrientation () {
    return activeSensorOrientation;
  }

  private int calculateOutputRotation () {
    int orientation = mForcedOutputOrientation != -1 ? mForcedOutputOrientation : mDisplayOrientation;
    return Camera2Support.calculateOutputRotation(activeSensorOrientation, orientation, activeFrontFacing);
  }

  @Override
  protected void closeCamera () {
    closing = true;
    manager.resetRenderState(false);
    if (captureSession != null) {
      try { captureSession.stopRepeating(); } catch (Throwable ignored) { }
      try { captureSession.abortCaptures(); } catch (Throwable ignored) { }
      try { captureSession.close(); } catch (Throwable ignored) { }
      captureSession = null;
    }
    if (cameraDevice != null) {
      try { cameraDevice.close(); } catch (Throwable ignored) { }
      CountDownLatch latch = closeLatch;
      if (latch != null) {
        try { latch.await(1500, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) {
          Thread.currentThread().interrupt();
        }
      }
      cameraDevice = null;
    }
    closeLatch = null;
    if (imageReader != null) {
      try { imageReader.close(); } catch (Throwable ignored) { }
      imageReader = null;
    }
    if (previewSurface != null) {
      previewSurface.release();
      previewSurface = null;
    }
    if (recorderSurface != null) {
      recorderSurface.release();
      recorderSurface = null;
    }
    previewBuilder = null;
    activeProfile = null;
    setCameraDeviceFeatures(null);
  }

  @Override
  protected void onTakePhoto (int trimWidth, int trimHeight, int orientation) {
    if (!isCameraActive || cameraDevice == null || captureSession == null || imageReader == null) {
      manager.onTakeMediaError(false);
      return;
    }
    try {
      pendingPictureRotation = orientation;
      CaptureRequest.Builder still = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
      still.addTarget(imageReader.getSurface());
      applyBaseControls(still);
      still.set(CaptureRequest.JPEG_ORIENTATION, calculateOutputRotation());
      still.set(CaptureRequest.JPEG_QUALITY, (byte) 96);
      captureSession.capture(still.build(), new CameraCaptureSession.CaptureCallback() {
        @Override public void onCaptureStarted (@NonNull CameraCaptureSession session,
                                                @NonNull CaptureRequest request,
                                                long timestamp, long frameNumber) {
          manager.onPerformSuccessHint(false);
        }
      }, getBackgroundHandler());
    } catch (Throwable t) {
      Log.w(Log.TAG_CAMERA, "Camera2: takePhoto failed", t);
      manager.onTakeMediaError(false);
    }
  }

  private void onImageAvailable (ImageReader reader) {
    Image image = null;
    byte[] data = null;
    try {
      image = reader.acquireLatestImage();
      if (image != null && image.getPlanes().length > 0) {
        ByteBuffer buffer = image.getPlanes()[0].getBuffer();
        data = new byte[buffer.remaining()];
        buffer.get(data);
      }
    } catch (Throwable t) {
      Log.e(Log.TAG_CAMERA, "Camera2: failed reading JPEG", t);
    } finally {
      if (image != null) image.close();
    }
    if (data == null) {
      manager.onTakeMediaError(false);
      return;
    }
    savePicture(data);
  }

  private void savePicture (byte[] data) {
    final int[] exifOffset = new int[3];
    int inputOrientation = U.getExifOrientation(data, exifOffset);
    final int outputOrientation;
    if (activeFrontFacing && !Settings.instance().getNewSetting(Settings.SETTING_FLAG_CAMERA_NO_FLIP)) {
      outputOrientation = U.flipExifHorizontally(U.rotateExifOrientation(inputOrientation, 360 - pendingPictureRotation));
    } else if (activeFrontFacing) {
      outputOrientation = U.rotateExifOrientation(inputOrientation, 360 - pendingPictureRotation);
    } else {
      outputOrientation = U.rotateExifOrientation(inputOrientation, pendingPictureRotation);
    }
    if (outputOrientation != inputOrientation && U.setExifOrientation(data, exifOffset, outputOrientation)) {
      inputOrientation = outputOrientation;
    }
    File file = manager.getOutputFile(false);
    boolean saved = false;
    switch (outputOrientation) {
      case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
      case ExifInterface.ORIENTATION_FLIP_VERTICAL:
      case ExifInterface.ORIENTATION_TRANSPOSE:
      case ExifInterface.ORIENTATION_TRANSVERSE:
        try {
          Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
          if (bitmap != null) {
            bitmap = TdlibFileGenerationManager.orientBitmap(bitmap, outputOrientation);
            try (FileOutputStream out = new FileOutputStream(file)) {
              saved = bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out);
            }
          }
        } catch (Throwable t) {
          Log.e(Log.TAG_CAMERA, "Camera2: unable to orient picture", t);
        }
        break;
    }
    if (!saved) {
      try (BufferedSink sink = Okio.buffer(Okio.sink(file))) {
        sink.write(data);
      } catch (IOException e) {
        Log.e(Log.TAG_CAMERA, "Camera2: unable to save picture", e);
        manager.onTakeMediaError(false);
        return;
      }
      if (outputOrientation != inputOrientation) {
        U.putExifOrientation(file, outputOrientation);
      }
    }
    U.toGalleryFile(file, false, galleryFile -> manager.onTakeMediaResult(galleryFile, false));
  }

  @Override
  public boolean isVideoRecordSupported () {
    return true;
  }

  @Override
  protected void onStartVideoCapture () throws Throwable {
    if (!isCameraActive || cameraDevice == null || previewSurface == null) {
      throw new IllegalStateException("!isCameraActive");
    }
    if (outputVideoSize == null) {
      throw new IllegalStateException("No video size");
    }
    if (captureSession != null) {
      try { captureSession.stopRepeating(); } catch (Throwable ignored) { }
      try { captureSession.close(); } catch (Throwable ignored) { }
      captureSession = null;
    }
    videoRecorder = new MediaRecorder();
    videoRecorder.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
    videoRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
    int orientation = mForcedOutputOrientation;
    if (activeFrontFacing) {
      orientation = (activeSensorOrientation + orientation) % 360;
      orientation = (360 - orientation) % 360;
      if (orientation == 90) orientation = 270;
    } else {
      orientation = (activeSensorOrientation - orientation + 360) % 360;
    }
    videoRecorder.setOrientationHint(orientation);
    int camIdNum = 0;
    try { camIdNum = Integer.parseInt(activeCameraId); } catch (NumberFormatException ignored) { }
    int highProfile = Device.PRODUCT == Device.LGE_G3 ? CamcorderProfile.QUALITY_480P : CamcorderProfile.QUALITY_HIGH;
    if (CamcorderProfile.hasProfile(camIdNum, highProfile)) {
      videoRecorder.setProfile(CamcorderProfile.get(camIdNum, highProfile));
    } else {
      videoRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
      videoRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
      videoRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
    }
    videoFile = manager.getOutputFile(true);
    if (!videoFile.exists() && !videoFile.createNewFile()) {
      throw new IllegalStateException("Could not create video output file");
    }
    videoRecorder.setOutputFile(videoFile.getAbsolutePath());
    videoRecorder.setMaxFileSize(ByteUnit.GIB.toBytes(1));
    videoRecorder.setVideoFrameRate(30);
    videoRecorder.setMaxDuration(0);
    videoRecorder.setVideoEncodingBitRate(1800000);
    videoRecorder.setVideoSize(outputVideoSize.getWidth(), outputVideoSize.getHeight());
    videoRecorder.setOnInfoListener(this);
    videoRecorder.prepare();
    recorderSurface = videoRecorder.getSurface();

    List<Surface> targets = Arrays.asList(previewSurface, recorderSurface);
    createSessionAndStart(targets, recorderSurface);
    videoRecorder.start();
  }

  @Override
  protected void onFinishVideoCapture (boolean saveFile, RunnableData<ImageGalleryFile> callback) {
    if (videoRecorder != null) {
      try { videoRecorder.stop(); } catch (Throwable t) { Log.w(Log.TAG_CAMERA, "Camera2: stop MediaRecorder", t); }
      try { videoRecorder.release(); } catch (Throwable t) { Log.w(Log.TAG_CAMERA, "Camera2: release MediaRecorder", t); }
      videoRecorder = null;
    }
    if (recorderSurface != null) {
      recorderSurface.release();
      recorderSurface = null;
    }
    if (videoFile != null) {
      if (saveFile && videoFile.exists()) {
        U.toGalleryFile(videoFile, true, callback);
      } else if (videoFile.exists()) {
        //noinspection ResultOfMethodCallIgnored
        videoFile.delete();
      }
      videoFile = null;
    }
    if (isCameraActive && cameraDevice != null && previewSurface != null && !closing) {
      try {
        List<Surface> surfaces = new ArrayList<>(2);
        surfaces.add(previewSurface);
        if (!manager.useRoundRender() && imageReader != null) surfaces.add(imageReader.getSurface());
        createSessionAndStart(surfaces, null);
      } catch (Throwable t) {
        Log.w(Log.TAG_CAMERA, "Camera2: failed restoring preview after video", t);
      }
    }
  }

  @Override
  public void onInfo (MediaRecorder mr, int what, int extra) {
    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED
      || what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED
      || what == MediaRecorder.MEDIA_RECORDER_INFO_UNKNOWN) {
      finishOrCancelVideoCapture();
    }
  }

  @Override
  protected void onPreviewSizeChanged (int newWidth, int newHeight) {
    if (isCameraActive && activeCharacteristics != null) {
      setupSizes();
    }
  }

  @Override
  public int getExposureMin () {
    return exposureMin;
  }

  @Override
  public int getExposureMax () {
    return exposureMax;
  }

  @Override
  public int getExposureIndex () {
    return exposureIndex;
  }

  @Override
  public void setExposureIndex (int index) {
    int clamped = Math.max(exposureMin, Math.min(exposureMax, index));
    exposureIndex = clamped;
    post(() -> {
      if (!isCameraActive || previewBuilder == null || captureSession == null) return;
      if (exposureMin == 0 && exposureMax == 0) return;
      previewBuilder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, clamped);
      updateRepeatingRequest();
    }, 0);
  }

  @Override
  public void focusAt (float viewX, float viewY, int viewWidth, int viewHeight) {
    if (viewWidth <= 0 || viewHeight <= 0) return;
    post(() -> {
      if (!isCameraActive || cameraDevice == null || captureSession == null
        || previewBuilder == null || activeArraySize == null) return;
      try {
        float nx = viewX / viewWidth;
        float ny = viewY / viewHeight;
        if (activeFrontFacing) nx = 1f - nx;
        int rot = calculateDisplayOrientation();
        float sx = nx, sy = ny;
        if (rot == 90) { sx = ny; sy = 1f - nx; }
        else if (rot == 180) { sx = 1f - nx; sy = 1f - ny; }
        else if (rot == 270) { sx = 1f - ny; sy = nx; }
        int cx = activeArraySize.left + Math.round(sx * activeArraySize.width());
        int cy = activeArraySize.top + Math.round(sy * activeArraySize.height());
        int half = Math.max(60, Math.min(activeArraySize.width(), activeArraySize.height()) / 12);
        int left = Math.max(activeArraySize.left, cx - half);
        int top = Math.max(activeArraySize.top, cy - half);
        int right = Math.min(activeArraySize.right, cx + half);
        int bottom = Math.min(activeArraySize.bottom, cy + half);
        if (right <= left || bottom <= top) return;

        MeteringRectangle[] regions = new MeteringRectangle[] {
          new MeteringRectangle(left, top, right - left, bottom - top, MeteringRectangle.METERING_WEIGHT_MAX)
        };
        if (mFeatures != null && mFeatures.has(CameraFeatures.FEATURE_AREA_FOCUS)) {
          previewBuilder.set(CaptureRequest.CONTROL_AF_REGIONS, regions);
        }
        if (mFeatures != null && mFeatures.has(CameraFeatures.FEATURE_AREA_METERING)) {
          previewBuilder.set(CaptureRequest.CONTROL_AE_REGIONS, regions);
        }
        exposureIndex = 0;
        if (exposureMin != 0 || exposureMax != 0) {
          previewBuilder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, 0);
        }
        previewBuilder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE);
        updateRepeatingRequest();

        CaptureRequest.Builder trigger = cameraDevice.createCaptureRequest(
          manager.useRoundRender() ? CameraDevice.TEMPLATE_RECORD : CameraDevice.TEMPLATE_PREVIEW);
        trigger.addTarget(previewSurface);
        applyBaseControls(trigger);
        if (activeProfile != null && manager.useRoundRender()) {
          applyRoundProfile(trigger, activeProfile);
        }
        if (mFeatures != null && mFeatures.has(CameraFeatures.FEATURE_AREA_FOCUS)) {
          trigger.set(CaptureRequest.CONTROL_AF_REGIONS, regions);
        }
        if (mFeatures != null && mFeatures.has(CameraFeatures.FEATURE_AREA_METERING)) {
          trigger.set(CaptureRequest.CONTROL_AE_REGIONS, regions);
        }
        trigger.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START);
        captureSession.capture(trigger.build(), null, getBackgroundHandler());
      } catch (Throwable t) {
        Log.w(Log.TAG_CAMERA, "Camera2: focusAt failed", t);
      }
    }, 0);
  }
}
