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
 *
 * File created on 28/03/2023
 */
package org.thunderdog.challegram.voip;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.voip.annotation.AudioState;
import org.thunderdog.challegram.voip.annotation.CallNetworkType;
import org.thunderdog.challegram.voip.annotation.VideoState;
import org.webrtc.VideoSink;

@SuppressWarnings("JavaJniMissingFunction")
public class TgCallsController extends VoIPInstance {
  private final String version;
  private volatile long nativePtr;
  private boolean videoEnabled;
  private boolean frontCamera = true;
  public TgCallsController (@NonNull Tdlib tdlib, @NonNull TdApi.Call call, @NonNull CallConfiguration configuration, @NonNull CallOptions options, @NonNull ConnectionStateListener stateListener, String version) {
    super(tdlib, call, configuration, options, stateListener);
    if (configuration.state.encryptionKey.length != 256)
      throw new IllegalArgumentException(Integer.toString(configuration.state.encryptionKey.length));
    this.version = version;
    this.videoEnabled = configuration.isVideo;
    this.nativePtr = newInstance(version, configuration, options);
  }

  private native long newInstance (
    @NonNull String version,
    @NonNull CallConfiguration configuration,
    @NonNull CallOptions options
  );

  private native long preferredConnectionId (long ptr);
  private native @Nullable String lastError (long ptr);
  private native @Nullable String debugLog (long ptr);
  private native void fetchNetworkStats (long ptr, NetworkStats out);

  private native void processIncomingSignalingData (long ptr, byte[] buffer);

  private native void updateNetworkType (long ptr, @CallNetworkType int newType);
  private native void updateMicrophoneDisabled (long ptr, boolean isDisabled);
  private native void updateEchoCancellationStrength (long ptr, int strength);
  private native void updateAudioOutputGainControlEnabled (long ptr, boolean isEnabled);
  private native boolean nativeSupportsVideo (long ptr);
  private native void nativeSetVideoEnabled (long ptr, boolean enabled);
  private native void nativeSetVideoPaused (long ptr, boolean paused);
  private native void nativeSwitchCamera (long ptr);
  private native void nativeSetLocalVideoOutput (long ptr, @Nullable VideoSink sink);
  private native void nativeSetRemoteVideoOutput (long ptr, @Nullable VideoSink sink);
  private native void destroyInstance (long ptr);

  @Override
  public String getLibraryName () {
    return "tgcalls";
  }

  @Override
  public String getLibraryVersion () {
    return version;
  }

  @Override
  public void initializeAndConnect () {
    // Nothing to do?
  }

  @Override
  protected void handleAudioOutputGainControlEnabled (boolean isEnabled) {
    long ptr = nativePtr;
    if (ptr != 0) updateAudioOutputGainControlEnabled(ptr, isEnabled);
  }

  @Override
  protected void handleEchoCancellationStrengthChange (int strength) {
    long ptr = nativePtr;
    if (ptr != 0) updateEchoCancellationStrength(ptr, strength);
  }

  @Override
  protected void handleMicDisabled (boolean isDisabled) {
    long ptr = nativePtr;
    if (ptr != 0) updateMicrophoneDisabled(ptr, isDisabled);
  }

  @Override
  protected void handleNetworkTypeChange (@CallNetworkType int type) {
    long ptr = nativePtr;
    if (ptr != 0) updateNetworkType(ptr, type);
  }

  @Override
  public boolean supportsVideo () {
    long ptr = nativePtr;
    return ptr != 0 && nativeSupportsVideo(ptr);
  }

  @Override
  public boolean isVideoEnabled () {
    return videoEnabled;
  }

  @Override
  public boolean isFrontCamera () {
    return frontCamera;
  }

  @Override
  public void setVideoEnabled (boolean enabled) {
    if (videoEnabled != enabled) {
      videoEnabled = enabled;
      long ptr = nativePtr;
      if (ptr != 0) nativeSetVideoEnabled(ptr, enabled);
    }
  }

  @Override
  public void setVideoPaused (boolean paused) {
    long ptr = nativePtr;
    if (ptr != 0) nativeSetVideoPaused(ptr, paused);
  }

  @Override
  public void switchCamera () {
    frontCamera = !frontCamera;
    long ptr = nativePtr;
    if (ptr != 0) nativeSwitchCamera(ptr);
  }

  @Override
  public void setVideoSinks (@Nullable VideoSink localSink, @Nullable VideoSink remoteSink) {
    long ptr = nativePtr;
    if (ptr != 0) {
      nativeSetLocalVideoOutput(ptr, localSink);
      nativeSetRemoteVideoOutput(ptr, remoteSink);
    }
  }

  @Override
  public long getConnectionId () {
    long ptr = nativePtr;
    return ptr != 0 ? preferredConnectionId(ptr) : 0L;
  }

  @Nullable
  public String getLastError () {
    long ptr = nativePtr;
    return ptr != 0 ? lastError(ptr) : null;
  }

  @Override
  public CharSequence collectDebugLog () {
    long ptr = nativePtr;
    return ptr != 0 ? debugLog(ptr) : "";
  }

  @Override
  public void getNetworkStats (NetworkStats out) {
    long ptr = nativePtr;
    if (ptr != 0) fetchNetworkStats(ptr, out);
  }

  @Override
  public void performDestroy () {
    long ptr = nativePtr;
    if (ptr != 0) {
      nativePtr = 0;
      destroyInstance(ptr);
    }
  }

  // Called from tgvoip.cpp

  @Keep
  protected final void handleRemoteMediaStateChange (@AudioState int audioState, @VideoState int videoState) {
    connectionStateListener.onRemoteMediaStateChanged(this, audioState, videoState);
  }

  @Keep
  protected final void handleAudioLevelChange (float audioLevel) {
    // TODO
  }
  @Keep
  protected final void handleStop (@NonNull NetworkStats totalStats, @Nullable String debugLog) {
    connectionStateListener.onStopped(this, totalStats, debugLog);
  }

  // Called from TDLib

  @Override
  public void handleIncomingSignalingData (byte[] buffer) {
    long ptr = nativePtr;
    if (ptr != 0) processIncomingSignalingData(ptr, buffer);
  }
}
