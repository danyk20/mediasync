/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.webrtc.desktop

import dev.onvoid.webrtc.PeerConnectionFactory

/**
 * Whether webrtc-java's native library loads on this computer. A missing or broken library only turns internet sync off
 * (the app and LAN sync run on): it is loaded lazily, at the first use, and a failure of any kind counts as absent.
 */
object WebRtcNative {
    val available: Boolean by lazy { runCatching { PeerConnectionFactory().dispose() }.isSuccess }
}
