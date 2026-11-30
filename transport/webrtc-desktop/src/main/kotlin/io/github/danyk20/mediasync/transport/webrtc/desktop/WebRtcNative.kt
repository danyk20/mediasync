/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.webrtc.desktop

import dev.onvoid.webrtc.PeerConnectionFactory
import dev.onvoid.webrtc.media.audio.AudioDeviceModule
import dev.onvoid.webrtc.media.audio.AudioLayer

/**
 * Whether webrtc-java's native library loads on this computer. A missing or broken library only turns internet sync off
 * (the app and LAN sync run on): it is loaded lazily, at the first use, and a failure of any kind counts as absent.
 */
object WebRtcNative {
    private val loadResult: Result<Unit> by lazy { runCatching { newFactory().dispose() } }

    /**
     * A factory with the dummy audio device: MediaSync only uses data channels, and the default device fails on a
     * computer without an audio system (a headless Linux server, a CI runner).
     */
    fun newFactory(): PeerConnectionFactory = PeerConnectionFactory(AudioDeviceModule(AudioLayer.kDummyAudio))

    val available: Boolean get() = loadResult.isSuccess

    /** Why the library did not load (for example a missing system library on Linux), or null when it did. */
    val failure: Throwable? get() = loadResult.exceptionOrNull()
}
