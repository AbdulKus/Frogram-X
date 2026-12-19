/*
 * This file is a part of Telegram X
 * Copyright © 2014 (tgx-android@pm.me)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package org.thunderdog.challegram.ui.camera.x;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Range;
import android.util.Rational;
import android.util.SizeF;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.camera2.Camera2Config;
import androidx.camera.camera2.interop.Camera2CameraInfo;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraFilter;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.CameraInfoUnavailableException;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.CameraXConfig;
import androidx.camera.core.ExposureState;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.Preview;
import androidx.camera.core.UseCaseGroup;
import androidx.camera.core.ViewPort;
import androidx.camera.core.ZoomState;
import androidx.camera.core.impl.UseCaseConfigFactory;
import androidx.camera.core.resolutionselector.AspectRatioStrategy;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.FallbackStrategy;
import androidx.camera.video.FileOutputOptions;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;
import androidx.camera.video.Recording;
import androidx.camera.video.VideoCapture;
import androidx.camera.video.VideoRecordEvent;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.Observer;

import com.google.common.util.concurrent.ListenableFuture;

import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.ui.camera.CameraDelegate;
import org.thunderdog.challegram.ui.camera.CameraFeatures;
import org.thunderdog.challegram.ui.camera.CameraLens;
import org.thunderdog.challegram.ui.camera.CameraQrBridge;
import org.thunderdog.challegram.unsorted.Settings;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import me.vkryl.core.MathUtils;

@TargetApi(Build.VERSION_CODES.LOLLIPOP)
public class CameraManagerX extends org.thunderdog.challegram.ui.camera.CameraManager<PreviewView> {
  public CameraManagerX (Context context, CameraDelegate delegate) {
    super(context, delegate);
  }

  @Override
  protected PreviewView onCreateView () {
    PreviewView view = new PreviewView(context);
    view.setScaleType(PreviewView.ScaleType.FILL_CENTER);
    view.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
    view.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
      int w = right - left, h = bottom - top;
      prepareBitmaps(v.getMeasuredWidth(), v.getMeasuredHeight());
      if (isOpen && !isPaused && cameraProvider != null && w > 0 && h > 0) {
        float ratio = (float) Math.max(w, h) / (float) Math.min(w, h);
        if (lastBoundViewRatio == 0f || Math.abs(ratio - lastBoundViewRatio) > .04f) {
          bindPreview();
        }
      }
    });
    return view;
  }

  private boolean isOpen;
  private boolean isPaused;
  private ProcessCameraProvider cameraProvider;
  private ImageCapture imageCapture;
  private VideoCapture<Recorder> videoCapture;
  private Recording videoRecording;
  private VideoRecordEvent videoRecordStatus;
  private Preview preview;
  private int previewRotation;
  private float lastBoundViewRatio;
  private Camera camera;
  private int flashMode = ImageCapture.FLASH_MODE_OFF;
  private boolean originalFacing;
  private CameraQrBridge cameraQrBridge;

  private List<CameraLens> discoveredLenses = Collections.emptyList();
  private @Nullable String activeLensCameraId;
  private float logicalMinZoom = 1f, logicalMaxZoom = 1f;
  private float pendingZoomRatio = 1f;
  private boolean applyPendingZoom;
  private boolean firstFrameReported;
  private int currentExposureIndex;

  private final Observer<ZoomState> zoomObserver = state -> {
    if (state == null) return;
    float zoom = displayZoomFor(state.getZoomRatio());
    if (activeLensCameraId == null) {
      logicalMinZoom = state.getMinZoomRatio();
      logicalMaxZoom = state.getMaxZoomRatio();
    }
    onZoomChanged(zoom);
  };

  private final Runnable firstFrameFallback = () -> {
    if (isOpen && !isPaused && !firstFrameReported) {
      firstFrameReported = true;
      delegate.onRenderedFirstFrame();
    }
  };

  private final Observer<PreviewView.StreamState> streamObserver = state -> {
    if (state == PreviewView.StreamState.STREAMING && !firstFrameReported) {
      firstFrameReported = true;
      UI.removePendingRunnable(firstFrameFallback);
      delegate.onRenderedFirstFrame();
    }
  };

  private Camera boundObservedCamera;

  private void detachObservers () {
    if (boundObservedCamera != null) {
      try {
        boundObservedCamera.getCameraInfo().getZoomState().removeObserver(zoomObserver);
      } catch (Throwable ignored) { }
      boundObservedCamera = null;
    }
    try {
      cameraView.getPreviewStreamState().removeObserver(streamObserver);
    } catch (Throwable ignored) { }
    UI.removePendingRunnable(firstFrameFallback);
  }

  @Override
  public void openCamera () {
    this.isOpen = true;
    this.originalFacing = preferFrontFacingCamera();
    configureCameraX(context);
    ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(context);
    cameraProviderFuture.addListener(() -> {
      try {
        ProcessCameraProvider cameraProvider = cameraProviderFuture.get();
        if (isOpen) {
          this.cameraProvider = cameraProvider;
          this.bindPreview();
        } else {
          cameraProvider.unbindAll();
        }
      } catch (ExecutionException | InterruptedException | RuntimeException e) {
        Log.e(Log.TAG_CAMERA, "Unable to initialize CameraX", e);
        if (isOpen) {
          delegate.displayFatalErrorMessage("Camera unavailable");
        }
      }
    }, ContextCompat.getMainExecutor(context));
  }

  @Override
  protected void onParentSizeChanged (int width, int height) {
    if (!isOpen || isPaused || cameraProvider == null || width <= 0 || height <= 0) return;
    if (Settings.instance().getCameraAspectRatioMode() == Settings.CAMERA_RATIO_FULL_SCREEN) {
      float ratio = (float) Math.max(width, height) / (float) Math.min(width, height);
      if (lastBoundViewRatio == 0f || Math.abs(ratio - lastBoundViewRatio) > .04f) {
        bindPreview();
      }
    }
  }

  @Nullable
  private ViewPort resolveViewPort (int rotation) {
    if (cameraView.getWidth() > 0 && cameraView.getHeight() > 0) {
      ViewPort vp = cameraView.getViewPort(rotation);
      if (vp != null) return vp;
    }
    int w = getParentWidth(), h = getParentHeight();
    if (w <= 0 || h <= 0) return null;
    float maxRatio = Settings.instance().getCameraAspectRatio();
    if (maxRatio > 0f) {
      float current = MathUtils.aspectRatio(w, h);
      if (current > maxRatio) {
        if (w > h) w = Math.round(w / current * maxRatio);
        else h = Math.round(h / current * maxRatio);
      }
    }
    return new ViewPort.Builder(new Rational(w, h), rotation)
      .setScaleType(ViewPort.FILL_CENTER)
      .build();
  }

  private AspectRatioStrategy resolveAspectRatioStrategy (int width, int height) {
    int aspectRatioMode = Settings.instance().getCameraAspectRatioMode();
    switch (aspectRatioMode) {
      case Settings.CAMERA_RATIO_1_1:
      case Settings.CAMERA_RATIO_4_3:
        return AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY;
      case Settings.CAMERA_RATIO_FULL_SCREEN:
        if (width > 0 && height > 0) {
          float ratio = (float) Math.max(width, height) / (float) Math.min(width, height);
          return ratio < 1.55f ? AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY :
            AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY;
        }
        return AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY;
      case Settings.CAMERA_RATIO_16_9:
      default:
        return AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY;
    }
  }

  @SuppressWarnings({"RestrictedApi", "UnsafeOptInUsageError"})
  private CameraSelector buildCameraSelector (int lensFacing) {
    if (activeLensCameraId != null) {
      final String targetId = activeLensCameraId;
      CameraFilter filter = infos -> {
        ArrayList<CameraInfo> matches = new ArrayList<>(1);
        for (CameraInfo info : infos) {
          try {
            if (targetId.equals(Camera2CameraInfo.from(info).getCameraId())) {
              matches.add(info);
              break;
            }
          } catch (Throwable ignored) { }
        }
        return matches;
      };
      CameraSelector physical = new CameraSelector.Builder()
        .addCameraFilter(filter)
        .build();
      try {
        if (cameraProvider.hasCamera(physical)) return physical;
      } catch (CameraInfoUnavailableException ignored) { }
      activeLensCameraId = null;
    }
    CameraSelector cameraSelector = new CameraSelector.Builder()
      .requireLensFacing(lensFacing)
      .build();
    try {
      if (!cameraProvider.hasCamera(cameraSelector)) {
        Log.w(Log.TAG_CAMERA, "No camera with facing: %d", lensFacing);
        cameraSelector = new CameraSelector.Builder().build();
      }
    } catch (CameraInfoUnavailableException e) {
      Log.e(Log.TAG_CAMERA, "Unable to query camera %d", lensFacing);
    }
    return cameraSelector;
  }

  @SuppressWarnings("RestrictedApi")
  private void bindPreview () {
    if (!isOpen || isPaused || cameraProvider == null)
      return;

    detachObservers();
    firstFrameReported = false;
    cameraProvider.unbindAll();

    int viewW = cameraView.getWidth() > 0 ? cameraView.getWidth() : getParentWidth();
    int viewH = cameraView.getHeight() > 0 ? cameraView.getHeight() : getParentHeight();
    lastBoundViewRatio = viewW > 0 && viewH > 0 ? (float) Math.max(viewW, viewH) / (float) Math.min(viewW, viewH) : 0f;

    AspectRatioStrategy aspectRatioStrategy = resolveAspectRatioStrategy(viewW, viewH);
    ResolutionSelector resolutionSelector = new ResolutionSelector.Builder()
      .setAspectRatioStrategy(aspectRatioStrategy)
      .build();

    final int lensFacing = preferFrontFacingCamera() ? CameraSelector.LENS_FACING_FRONT : CameraSelector.LENS_FACING_BACK;
    CameraSelector cameraSelector = buildCameraSelector(lensFacing);
    previewRotation = getSurfaceRotation();

    Preview.Builder previewBuilder = new Preview.Builder()
      .setTargetRotation(previewRotation)
      .setResolutionSelector(resolutionSelector);
    preview = previewBuilder.build();

    // Minimize latency keeps still capture on the preview's active sensor and tone pipeline
    // instead of invoking vendor multi-frame reprocessing that can shift colour or FOV.
    ImageCapture.Builder imageCaptureBuilder = new ImageCapture.Builder()
      .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
      .setFlashMode(flashMode)
      .setJpegQuality(95)
      .setTargetRotation(previewRotation)
      .setResolutionSelector(resolutionSelector);
    imageCapture = imageCaptureBuilder.build();

    QualitySelector qualitySelector = QualitySelector.fromOrderedList(
      Arrays.asList(Quality.FHD, Quality.HD, Quality.SD),
      FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
    );
    Recorder recorder = new Recorder.Builder()
      .setQualitySelector(qualitySelector)
      .build();
    videoCapture = new VideoCapture.Builder<>(recorder)
      .setCaptureType(UseCaseConfigFactory.CaptureType.VIDEO_CAPTURE)
      .setTargetRotation(previewRotation)
      .setResolutionSelector(resolutionSelector)
      .build();

    boolean needQrScanner = delegate.useQrScanner();
    UseCaseGroup.Builder groupBuilder = new UseCaseGroup.Builder()
      .addUseCase(preview);
    if (needQrScanner) {
      ImageAnalysis imageAnalyzer = new ImageAnalysis.Builder()
        .setTargetRotation(previewRotation)
        .setResolutionSelector(resolutionSelector)
        .build();
      if (cameraQrBridge == null) {
        cameraQrBridge = new CameraQrBridge(this);
      }
      imageAnalyzer.setAnalyzer(cameraQrBridge.getBackgroundExecutor(), proxy -> cameraQrBridge.processImage(proxy));
      groupBuilder.addUseCase(imageAnalyzer);
    } else {
      groupBuilder.addUseCase(imageCapture);
      groupBuilder.addUseCase(videoCapture);
    }
    ViewPort viewPort = resolveViewPort(previewRotation);
    if (viewPort != null) {
      groupBuilder.setViewPort(viewPort);
    }

    try {
      this.camera = cameraProvider.bindToLifecycle((LifecycleOwner) context, cameraSelector, groupBuilder.build());
    } catch (Exception e) {
      // Some devices cannot bind Preview + ImageCapture + VideoCapture + ViewPort on auxiliary lenses.
      if (!needQrScanner) {
        try {
          UseCaseGroup.Builder photoOnly = new UseCaseGroup.Builder()
            .addUseCase(preview)
            .addUseCase(imageCapture);
          if (viewPort != null) photoOnly.setViewPort(viewPort);
          this.camera = cameraProvider.bindToLifecycle((LifecycleOwner) context, cameraSelector, photoOnly.build());
        } catch (Exception fallbackError) {
          Log.e(Log.TAG_CAMERA, "Use case binding failed", fallbackError);
          return;
        }
      } else {
        Log.e(Log.TAG_CAMERA, "Use case binding failed", e);
        return;
      }
    }

    preview.setSurfaceProvider(cameraView.getSurfaceProvider());
    LifecycleOwner lifecycleOwner = (LifecycleOwner) context;
    cameraView.getPreviewStreamState().observe(lifecycleOwner, streamObserver);
    boundObservedCamera = camera;
    camera.getCameraInfo().getZoomState().observe(lifecycleOwner, zoomObserver);
    UI.post(firstFrameFallback, 800);

    if (activeLensCameraId == null) {
      ZoomState zoomState = camera.getCameraInfo().getZoomState().getValue();
      if (zoomState != null) {
        logicalMinZoom = zoomState.getMinZoomRatio();
        logicalMaxZoom = zoomState.getMaxZoomRatio();
      }
      discoverLenses(lensFacing);
    }
    if (applyPendingZoom) {
      applyPendingZoom = false;
      float clamped = MathUtils.clamp(pendingZoomRatio, getMinZoom(), getMaxZoom());
      camera.getCameraControl().setZoomRatio(clamped);
    }
    currentExposureIndex = getExposureIndex();
    reportAvailableCameras();
    reportFlashMode();
    delegate.onLensesChanged(discoveredLenses, getDisplayZoom(), activeLensCameraId);
  }

  private void reportAvailableCameras () {
    if (cameraProvider == null) return;
    int count = 0;
    try {
      if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) count++;
      if (cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) count++;
    } catch (CameraInfoUnavailableException ignored) { }
    if (count > 0) delegate.onAvailableCamerasCountChanged(count);
  }

  @SuppressWarnings("UnsafeOptInUsageError")
  private void discoverLenses (int lensFacing) {
    if (camera == null || cameraProvider == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
      discoveredLenses = Collections.emptyList();
      return;
    }
    try {
      CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
      if (cm == null) {
        discoveredLenses = CameraLens.buildLenses(0f, logicalMinZoom, logicalMaxZoom, null);
        return;
      }
      CameraInfo defaultInfo = camera.getCameraInfo();
      String defaultId = Camera2CameraInfo.from(defaultInfo).getCameraId();
      CameraCharacteristics defaultChars = cm.getCameraCharacteristics(defaultId);
      float mainEquiv = computeEquivMm(defaultChars);
      ArrayList<CameraLens> candidates = new ArrayList<>();

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        Set<String> physicalIds = defaultChars.getPhysicalCameraIds();
        if (physicalIds != null && mainEquiv > 0f) {
          for (String physId : physicalIds) {
            try {
              CameraCharacteristics chars = cm.getCameraCharacteristics(physId);
              if (!isUsableColorCamera(chars)) continue;
              float equiv = computeEquivMm(chars);
              if (equiv <= 0f) continue;
              float ratio = equiv / mainEquiv;
              candidates.add(new CameraLens(null, ratio, equiv, true));
            } catch (Throwable ignored) { }
          }
        }
      }

      // Also check standalone CameraInfos of the same facing in case the OEM hides extra lenses from the logical ID.
      if (mainEquiv > 0f) {
        int desiredFacing = lensFacing == CameraSelector.LENS_FACING_FRONT ?
          CameraCharacteristics.LENS_FACING_FRONT : CameraCharacteristics.LENS_FACING_BACK;
        for (CameraInfo info : cameraProvider.getAvailableCameraInfos()) {
          try {
            String id = Camera2CameraInfo.from(info).getCameraId();
            if (defaultId.equals(id)) continue;
            CameraCharacteristics chars = cm.getCameraCharacteristics(id);
            Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
            if (facing == null || facing != desiredFacing || !isUsableColorCamera(chars)) continue;
            float equiv = computeEquivMm(chars);
            if (equiv <= 0f) continue;
            float ratio = equiv / mainEquiv;
            candidates.add(new CameraLens(id, ratio, equiv, false));
          } catch (Throwable ignored) { }
        }
      }

      discoveredLenses = CameraLens.buildLenses(mainEquiv, logicalMinZoom, logicalMaxZoom, candidates);
    } catch (Throwable t) {
      Log.w(Log.TAG_CAMERA, "Unable to inspect camera lenses", t);
      discoveredLenses = CameraLens.buildLenses(0f, logicalMinZoom, logicalMaxZoom, null);
    }
  }

  private static boolean isUsableColorCamera (CameraCharacteristics chars) {
    int[] caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
    if (caps == null) return false;
    for (int cap : caps) {
      if (cap == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE) {
        return true;
      }
    }
    return false;
  }

  private static float computeEquivMm (CameraCharacteristics chars) {
    float[] focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
    SizeF sensor = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
    if (focals == null || focals.length == 0 || sensor == null) return 0f;
    return CameraLens.equivMm(focals[0], sensor.getWidth());
  }

  private float displayZoomFor (float cameraZoom) {
    if (activeLensCameraId != null) {
      for (CameraLens lens : discoveredLenses) {
        if (!lens.isLogicalZoom && activeLensCameraId.equals(lens.cameraId)) {
          return lens.zoomRatio * Math.max(1f, cameraZoom);
        }
      }
    }
    return cameraZoom > 0f ? cameraZoom : 1f;
  }

  private float getDisplayZoom () {
    ZoomState state = camera != null ? camera.getCameraInfo().getZoomState().getValue() : null;
    return displayZoomFor(state != null ? state.getZoomRatio() : 1f);
  }

  private static boolean cameraXConfigured;

  @SuppressWarnings("UnsafeOptInUsageError")
  private static synchronized void configureCameraX (Context context) {
    if (cameraXConfigured) return;
    cameraXConfigured = true;
    try {
      CameraXConfig.Builder builder = CameraXConfig.Builder.fromConfig(Camera2Config.defaultConfig());
      CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
      if (cm != null) {
        boolean hasBack = false, hasFront = false;
        for (String id : cm.getCameraIdList()) {
          Integer facing = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
          if (facing != null) {
            if (facing == CameraCharacteristics.LENS_FACING_BACK) hasBack = true;
            else if (facing == CameraCharacteristics.LENS_FACING_FRONT) hasFront = true;
          }
        }
        // CameraX validator rejects single-lens devices unless constrained to present facings.
        if (hasBack && !hasFront) {
          builder.setAvailableCamerasLimiter(CameraSelector.DEFAULT_BACK_CAMERA);
        } else if (hasFront && !hasBack) {
          builder.setAvailableCamerasLimiter(CameraSelector.DEFAULT_FRONT_CAMERA);
        }
      }
      ProcessCameraProvider.configureInstance(builder.build());
    } catch (IllegalStateException alreadyConfigured) {
      // Another component already configured ProcessCameraProvider.
    } catch (Throwable t) {
      Log.w(Log.TAG_CAMERA, "Unable to preconfigure CameraX limiter", t);
    }
  }

  @Override
  public void closeCamera () {
    if (this.isOpen) {
      detachObservers();
      if (cameraProvider != null) {
        cameraProvider.unbindAll();
        preview = null;
        videoRecordStatus = null;
        if (videoRecording != null) {
          videoRecording.close();
          videoRecording = null;
        }
        videoCapture = null;
        imageCapture = null;
        cameraProvider = null;
        camera = null;
      }
      this.isOpen = false;
      this.lastBoundViewRatio = 0f;
    }
  }

  @Override
  protected void onDisplayRotationChanged (int rotation) {
    if (cameraProvider != null) {
      bindPreview();
    }
  }

  private boolean switchingCamera;

  @Override
  public void switchCamera () {
    if (switchingCamera)
      return;
    if (cameraProvider != null) {
      int facing = !preferFrontFacingCamera() ? CameraSelector.LENS_FACING_FRONT : CameraSelector.LENS_FACING_BACK;
      try {
        long speed = SystemClock.uptimeMillis();
        if (!cameraProvider.hasCamera(new CameraSelector.Builder().requireLensFacing(facing).build())) {
          Log.w(Log.TAG_CAMERA, "Camera is not available, facing: %d", facing);
          return;
        }
        Log.w("checked camera availability in %dms", SystemClock.uptimeMillis() - speed);
      } catch (CameraInfoUnavailableException e) {
        Log.e(Log.TAG_CAMERA, "Camera info unavailable, facing: %d", e, facing);
        return;
      }
      switchingCamera = true;
      activeLensCameraId = null;
      applyPendingZoom = false;
      pendingZoomRatio = 1f;
      currentExposureIndex = 0;
      setPreferFrontFacingCamera(!preferFrontFacingCamera());
      delegate.onCameraSourceChange(false, originalFacing != preferFrontFacingCamera(), preferFrontFacingCamera());
      delegate.onResetRenderState(true, () -> {
        bindPreview();
        delegate.onCameraSourceChange(true, originalFacing != preferFrontFacingCamera(), preferFrontFacingCamera());
        switchingCamera = false;
      });
    }
  }

  @Override
  public List<CameraLens> getLenses () {
    return discoveredLenses;
  }

  @Override
  public @Nullable String getActiveCameraId () {
    return activeLensCameraId;
  }

  @Override
  public float getEffectiveMinZoom () {
    float min = logicalMinZoom > 0f ? logicalMinZoom : 1f;
    for (CameraLens lens : discoveredLenses) {
      if (lens.zoomRatio < min) min = lens.zoomRatio;
    }
    return min;
  }

  @Override
  public float getEffectiveMaxZoom () {
    float max = logicalMaxZoom >= 1f ? logicalMaxZoom : 1f;
    for (CameraLens lens : discoveredLenses) {
      if (lens.zoomRatio > max) max = lens.zoomRatio;
    }
    return max;
  }

  @Override
  public void selectLens (CameraLens lens) {
    if (lens == null || camera == null || cameraProvider == null) return;
    if (lens.isLogicalZoom) {
      if (activeLensCameraId != null) {
        activeLensCameraId = null;
        pendingZoomRatio = lens.zoomRatio;
        applyPendingZoom = true;
        bindPreview();
      } else {
        float clamped = MathUtils.clamp(lens.zoomRatio, getMinZoom(), getMaxZoom());
        camera.getCameraControl().setZoomRatio(clamped);
        onZoomChanged(clamped);
      }
    } else if (lens.cameraId != null) {
      if (!lens.cameraId.equals(activeLensCameraId)) {
        activeLensCameraId = lens.cameraId;
        pendingZoomRatio = 1f;
        applyPendingZoom = true;
        bindPreview();
      } else {
        camera.getCameraControl().setZoomRatio(1f);
        onZoomChanged(lens.zoomRatio);
      }
    }
  }

  @Override
  public void requestLensZoom (float targetZoom) {
    if (camera == null || cameraProvider == null) return;
    float clamped = MathUtils.clamp(targetZoom, getEffectiveMinZoom(), getEffectiveMaxZoom());
    // Switch to a standalone physical lens only when scrubbing past its optical stop outside logical zoom.
    if (clamped < logicalMinZoom - .03f) {
      CameraLens standalone = findStandaloneLens(clamped, true);
      if (standalone != null) {
        float innerZoom = Math.max(1f, clamped / standalone.zoomRatio);
        if (!standalone.cameraId.equals(activeLensCameraId)) {
          activeLensCameraId = standalone.cameraId;
          pendingZoomRatio = innerZoom;
          applyPendingZoom = true;
          bindPreview();
        } else {
          camera.getCameraControl().setZoomRatio(MathUtils.clamp(innerZoom, getMinZoom(), getMaxZoom()));
          onZoomChanged(clamped);
        }
        return;
      }
    } else if (activeLensCameraId != null && clamped >= logicalMinZoom - .01f) {
      activeLensCameraId = null;
      pendingZoomRatio = MathUtils.clamp(clamped, logicalMinZoom, logicalMaxZoom);
      applyPendingZoom = true;
      bindPreview();
      return;
    }
    float ratio = MathUtils.clamp(clamped, getMinZoom(), getMaxZoom());
    camera.getCameraControl().setZoomRatio(ratio);
    onZoomChanged(displayZoomFor(ratio));
  }

  @Nullable
  private CameraLens findStandaloneLens (float zoom, boolean ultrawide) {
    CameraLens best = null;
    for (CameraLens lens : discoveredLenses) {
      if (lens.isLogicalZoom || lens.cameraId == null) continue;
      if (ultrawide && lens.zoomRatio < logicalMinZoom - .03f) {
        if (best == null || Math.abs(zoom - lens.zoomRatio) < Math.abs(zoom - best.zoomRatio)) {
          best = lens;
        }
      }
    }
    return best;
  }

  @Override
  public void focusAt (float viewX, float viewY, int viewWidth, int viewHeight) {
    if (camera == null || viewWidth <= 0 || viewHeight <= 0) return;
    try {
      MeteringPoint point = cameraView.getMeteringPointFactory().createPoint(viewX, viewY);
      FocusMeteringAction action = new FocusMeteringAction.Builder(point,
        FocusMeteringAction.FLAG_AF | FocusMeteringAction.FLAG_AE)
        .setAutoCancelDuration(5, TimeUnit.SECONDS)
        .build();
      camera.getCameraControl().startFocusAndMetering(action);
      if (getExposureMax() > getExposureMin()) {
        setExposureIndex(0);
      }
    } catch (Throwable t) {
      Log.w(Log.TAG_CAMERA, "Cannot start focus and metering", t);
    }
  }

  @Override
  public int getExposureMin () {
    if (camera == null) return 0;
    ExposureState state = camera.getCameraInfo().getExposureState();
    if (!state.isExposureCompensationSupported()) return 0;
    Range<Integer> range = state.getExposureCompensationRange();
    return range != null ? range.getLower() : 0;
  }

  @Override
  public int getExposureMax () {
    if (camera == null) return 0;
    ExposureState state = camera.getCameraInfo().getExposureState();
    if (!state.isExposureCompensationSupported()) return 0;
    Range<Integer> range = state.getExposureCompensationRange();
    return range != null ? range.getUpper() : 0;
  }

  @Override
  public int getExposureIndex () {
    if (camera == null) return 0;
    ExposureState state = camera.getCameraInfo().getExposureState();
    return state.isExposureCompensationSupported() ? state.getExposureCompensationIndex() : 0;
  }

  @Override
  public void setExposureIndex (int index) {
    if (camera == null) return;
    ExposureState state = camera.getCameraInfo().getExposureState();
    if (!state.isExposureCompensationSupported()) return;
    Range<Integer> range = state.getExposureCompensationRange();
    int clamped = Math.max(range.getLower(), Math.min(range.getUpper(), index));
    if (currentExposureIndex != clamped) {
      currentExposureIndex = clamped;
      camera.getCameraControl().setExposureCompensationIndex(clamped);
    }
  }

  @Override
  public void switchFlashMode () {
    if (camera != null) {
      if (camera.getCameraInfo().hasFlashUnit()) {
        switch (flashMode) {
          case ImageCapture.FLASH_MODE_AUTO:
            flashMode = ImageCapture.FLASH_MODE_ON;
            break;
          case ImageCapture.FLASH_MODE_ON:
            flashMode = ImageCapture.FLASH_MODE_OFF;
            break;
          case ImageCapture.FLASH_MODE_OFF:
            flashMode = isCapturingVideo() ? ImageCapture.FLASH_MODE_ON : ImageCapture.FLASH_MODE_AUTO;
            break;
          default:
            return;
        }
        imageCapture.setFlashMode(flashMode);
        reportFlashMode();
      } else if (preferFrontFacingCamera()) {
        this.flashMode = this.flashMode == ImageCapture.FLASH_MODE_OFF ? ImageCapture.FLASH_MODE_ON : ImageCapture.FLASH_MODE_OFF;
        reportFlashMode();
      }
    }
  }

  private void reportFlashMode () {
    if (camera != null) {
      int reportFlashMode;
      if (camera.getCameraInfo().hasFlashUnit()) {
        switch (flashMode) {
          case ImageCapture.FLASH_MODE_AUTO:
            reportFlashMode = CameraFeatures.FEATURE_FLASH_AUTO;
            break;
          case ImageCapture.FLASH_MODE_ON:
            reportFlashMode = CameraFeatures.FEATURE_FLASH_ON;
            break;
          case ImageCapture.FLASH_MODE_OFF:
            reportFlashMode = CameraFeatures.FEATURE_FLASH_OFF;
            break;
          default:
            return;
        }
      } else if (preferFrontFacingCamera()) {
        reportFlashMode = flashMode == ImageCapture.FLASH_MODE_OFF ? CameraFeatures.FEATURE_FLASH_OFF : CameraFeatures.FEATURE_FLASH_FAKE;
      } else {
        reportFlashMode = CameraFeatures.FEATURE_FLASH_OFF;
      }
      delegate.onFlashModeChanged(reportFlashMode);
    }
  }

  @Override
  protected boolean getBitmap (Bitmap bitmap) {
    for (int i = 0; i < cameraView.getChildCount(); i++) {
      View view = cameraView.getChildAt(i);
      if (view instanceof TextureView) {
        if (((TextureView) view).isAvailable()) {
          ((TextureView) view).getBitmap(bitmap);
          return true;
        }
        return false;
      }
    }
    return false;
  }

  @Override
  public boolean isCameraActive () {
    return isOpen && cameraProvider != null;
  }

  @Override
  public float getMaxZoom () {
    ZoomState zoomState = camera != null ? camera.getCameraInfo().getZoomState().getValue() : null;
    return zoomState != null ? zoomState.getMaxZoomRatio() : 1f;
  }

  @Override
  public float getMinZoom () {
    ZoomState zoomState = camera != null ? camera.getCameraInfo().getZoomState().getValue() : null;
    return zoomState != null ? zoomState.getMinZoomRatio() : 1f;
  }

  @Override
  public float getCurrentZoom () {
    return getDisplayZoom();
  }

  @Override
  public float getMinZoomStep () {
    return .1f;
  }

  @Override
  protected void onRequestZoom (float zoom) {
    requestLensZoom(zoom);
  }

  @Override
  protected void onResetPreferences () {
    this.flashMode = ImageCapture.FLASH_MODE_OFF;
    this.activeLensCameraId = null;
    this.pendingZoomRatio = 1f;
    this.applyPendingZoom = false;
    this.currentExposureIndex = 0;
    this.discoveredLenses = Collections.emptyList();
  }

  @Override
  protected void onTakePhoto (int trimWidth, int trimHeight, int outRotation) {
    if (imageCapture != null) {
      final File outFile = getOutputFile(false);
      if (outFile == null) {
        onTakeMediaError(false);
        return;
      }

      boolean ok;
      try {
        ImageCapture.OutputFileOptions.Builder b = new ImageCapture.OutputFileOptions.Builder(outFile);
        if (preferFrontFacingCamera() && !Settings.instance().getNewSetting(Settings.SETTING_FLAG_CAMERA_NO_FLIP)) {
          ImageCapture.Metadata metadata = new ImageCapture.Metadata();
          metadata.setReversedHorizontal(true);
          b.setMetadata(metadata);
        }
        imageCapture.takePicture(b.build(), ContextCompat.getMainExecutor(context), new ImageCapture.OnImageSavedCallback() {
          @Override
          public void onImageSaved (@NonNull ImageCapture.OutputFileResults ignored) {
            U.toGalleryFile(outFile, false, file -> {
              if (file != null) {
                onTakeMediaResult(file, false);
              } else {
                Log.e(Log.TAG_CAMERA, "Output file still does not exist!");
                onTakeMediaError(false);
              }
            });
          }

          @Override
          public void onError (@NonNull ImageCaptureException e) {
            Log.e(Log.TAG_CAMERA, "Cannot take photo", e);
            onTakeMediaError(false);
          }
        });
        ok = true;
      } catch (Throwable t) {
        Log.e(Log.TAG_CAMERA, "Unable to take photo", t);
        onTakeMediaError(false);
        ok = false;
      }
      if (ok) {
        delegate.onPerformSuccessHint(false);
      }
    }
  }

  @Override
  protected boolean onStartVideoCapture (int outRotation) {
    if (videoCapture != null) {
      boolean success;
      File outFile = getOutputFile(true);
      boolean forceEnableTorch = flashMode == ImageCapture.FLASH_MODE_ON && camera.getCameraInfo().hasFlashUnit();
      try {
        if (!outFile.createNewFile()) {
          return false;
        }
      } catch (Throwable t) {
        Log.w(Log.TAG_CAMERA, "Unable to create output file for video", t);
        return false;
      }
      if (forceEnableTorch) {
        forceEnableTorch();
      }
      try {
        AtomicBoolean isFinished = new AtomicBoolean(false);
        videoRecording = videoCapture.getOutput()
          .prepareRecording(context, new FileOutputOptions.Builder(outFile).build())
          .withAudioEnabled()
          .start(ContextCompat.getMainExecutor(context), event -> {
            if (!(event instanceof VideoRecordEvent.Status)) {
              videoRecordStatus = event;
            }
            if (event instanceof VideoRecordEvent.Start) {
              setTakingVideo(true, SystemClock.uptimeMillis());
            } else if (event instanceof VideoRecordEvent.Finalize) {
              if (isFinished.getAndSet(true)) {
                return;
              }
              VideoRecordEvent.Finalize finalize = (VideoRecordEvent.Finalize) event;

              if (finalize.hasError()) {
                if (outFile.exists()) {
                  if (!outFile.delete()) {
                    Log.e(Log.TAG_CAMERA, "Unable to delete video output file");
                  }
                }
                setTakingVideo(false, -1);
                Log.e(Log.TAG_CAMERA, "Failed to capture video: %d", finalize.getCause(), finalize.getError());
                onTakeMediaError(true);
              } else {
                U.toGalleryFile(outFile, true, file -> {
                  setTakingVideo(false, -1);
                  onTakeMediaResult(file, true);
                });
              }
            }
          });
        success = true;
      } catch (Throwable t) {
        Log.e("Cannot start recording video", t);
        success = false;
      }
      if (!success) {
        disableTorch();
      }
      return success;
    }
    return false;
  }

  @SuppressWarnings("RestrictedApi")
  @Override
  protected void onFinishOrCancelVideoCapture () {
    if (videoRecording != null) {
      videoRecording.stop();
      onVideoRecordingFinished();
    }
  }

  private boolean torchForceEnabled;

  private void forceEnableTorch () {
    if (!torchForceEnabled) {
      torchForceEnabled = true;
      camera.getCameraControl().enableTorch(true);
    }
  }

  private void disableTorch () {
    if (torchForceEnabled) {
      torchForceEnabled = false;
      camera.getCameraControl().enableTorch(false);
    }
  }

  private void onVideoRecordingFinished () {
    disableTorch();
    delegate.onVideoCaptureEnded();
  }

  @Override
  public void destroy () {
    detachObservers();
    if (cameraQrBridge != null) {
      cameraQrBridge.destroy();
      cameraQrBridge = null;
    }
  }

  @Override
  public void pauseCamera () {
    isPaused = true;
    detachObservers();
    if (cameraProvider != null) {
      cameraProvider.unbindAll();
    }
  }

  @Override
  public void resumeCamera () {
    isPaused = false;
    if (isOpen) {
      bindPreview();
    }
  }
}
