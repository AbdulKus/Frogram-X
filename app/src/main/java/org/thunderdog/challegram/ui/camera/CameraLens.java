/* Copyright © Frogram X contributors. Licensed under GPL-3.0-or-later. */
package org.thunderdog.challegram.ui.camera;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Describes one real rear or front camera lens exposed via logical zoom or physical camera ID. */
public final class CameraLens {
  public final @Nullable String cameraId;
  public final float zoomRatio;
  public final float equivMm;
  public final boolean isLogicalZoom;
  public final String label;

  public CameraLens (@Nullable String cameraId, float zoomRatio, float equivMm, boolean isLogicalZoom) {
    this.cameraId = cameraId;
    this.zoomRatio = Math.max(.1f, zoomRatio);
    this.equivMm = Math.max(0f, equivMm);
    this.isLogicalZoom = isLogicalZoom;
    this.label = formatZoom(this.zoomRatio);
  }

  public static String formatZoom (float zoom) {
    float rounded = Math.round(zoom * 10f) / 10f;
    if (Math.abs(rounded - Math.round(rounded)) < .05f) {
      return Integer.toString(Math.round(rounded));
    }
    return String.format(Locale.US, "%.1f", rounded);
  }

  public static float equivMm (float focalLengthMm, float sensorWidthMm) {
    if (focalLengthMm <= 0f || sensorWidthMm <= 0f) return 0f;
    return 36f * focalLengthMm / sensorWidthMm;
  }

  public static List<CameraLens> buildLenses (float mainEquivMm, float minZoom, float maxZoom, @Nullable List<CameraLens> candidates) {
    float safeMin = minZoom > 0f ? Math.min(minZoom, 1f) : 1f;
    float safeMax = maxZoom >= 1f ? maxZoom : 1f;
    ArrayList<CameraLens> result = new ArrayList<>();
    result.add(new CameraLens(null, 1f, mainEquivMm, true));

    if (candidates != null) {
      ArrayList<CameraLens> sorted = new ArrayList<>(candidates);
      Collections.sort(sorted, Comparator.comparingDouble(l -> l.zoomRatio));
      for (CameraLens candidate : sorted) {
        if (candidate == null || candidate.zoomRatio <= 0f) continue;
        float ratio = candidate.zoomRatio;
        if (ratio >= .90f && ratio <= 1.35f) continue;
        boolean logical = ratio >= safeMin - .04f && ratio <= safeMax + .04f;
        float snapped = logical ? Math.max(safeMin, Math.min(safeMax, ratio)) : ratio;
        if (hasNearby(result, snapped)) continue;
        if (logical) {
          result.add(new CameraLens(null, snapped, candidate.equivMm > 0f ? candidate.equivMm : mainEquivMm * snapped, true));
        } else if (candidate.cameraId != null) {
          result.add(new CameraLens(candidate.cameraId, ratio, candidate.equivMm > 0f ? candidate.equivMm : mainEquivMm * ratio, false));
        }
      }
    }

    // Some multi-camera HALs expose ultrawide via minZoomRatio without listing physical camera IDs.
    if (safeMin < .85f && !hasUltrawide(result)) {
      result.add(new CameraLens(null, safeMin, mainEquivMm > 0f ? mainEquivMm * safeMin : 0f, true));
    }

    Collections.sort(result, Comparator.comparingDouble(l -> l.zoomRatio));
    return result;
  }

  private static boolean hasNearby (List<CameraLens> list, float ratio) {
    for (CameraLens item : list) {
      float rel = (float) Math.abs(Math.log(Math.max(.01f, ratio) / Math.max(.01f, item.zoomRatio)));
      if (rel < .18f) return true;
    }
    return false;
  }

  private static boolean hasUltrawide (List<CameraLens> list) {
    for (CameraLens item : list) {
      if (item.zoomRatio < .88f) return true;
    }
    return false;
  }

  public static float zoomToProgress (float zoom, float minZoom, float maxZoom) {
    if (maxZoom <= minZoom || minZoom <= 0f) return 0f;
    float clamped = Math.max(minZoom, Math.min(maxZoom, zoom));
    return (float) (Math.log(clamped / minZoom) / Math.log(maxZoom / minZoom));
  }

  public static float progressToZoom (float progress, float minZoom, float maxZoom) {
    if (maxZoom <= minZoom || minZoom <= 0f) return Math.max(.1f, minZoom);
    float clamped = Math.max(0f, Math.min(1f, progress));
    return (float) (minZoom * Math.pow(maxZoom / minZoom, clamped));
  }

  public static int activeLensIndex (List<CameraLens> lenses, float currentZoom, @Nullable String activeCameraId) {
    if (lenses == null || lenses.isEmpty()) return -1;
    if (activeCameraId != null) {
      for (int i = 0; i < lenses.size(); i++) {
        CameraLens lens = lenses.get(i);
        if (!lens.isLogicalZoom && activeCameraId.equals(lens.cameraId)) {
          return i;
        }
      }
    }
    float safeZoom = currentZoom > 0f ? currentZoom : 1f;
    int best = 0;
    float bestDist = Float.MAX_VALUE;
    for (int i = 0; i < lenses.size(); i++) {
      CameraLens lens = lenses.get(i);
      if (!lens.isLogicalZoom && activeCameraId == null) continue;
      float dist = (float) Math.abs(Math.log(safeZoom / lens.zoomRatio));
      if (dist < bestDist) {
        bestDist = dist;
        best = i;
      }
    }
    return best;
  }
}
