/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.transport.webrtc.desktop

/**
 * One of WebRTC's statistics: [type] in the W3C names (`candidate-pair`, `local-candidate`), [members] as the report
 * gives them. Plain data, so the relay rules are tested without the native library.
 */
internal class StatEntry(val id: String, val type: String, val members: Map<String, Any?>)
