/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

/** The camera permission, as the system has it. */
enum class CameraAccess { GRANTED, DENIED, NOT_DETERMINED }

/**
 * The camera that reads the receiving device's QR code. Its preview and session are shown by the platform view; this
 * interface holds only what the pairing flow asks: whether there is a camera and whether it may be used. The iPhone's
 * implementation is AVFoundation; tests use a fake.
 */
interface CodeScanner {
    /** Whether this device has a camera to scan with (the Simulator has none). */
    fun hasCamera(): Boolean

    /** The camera permission now, without asking. */
    fun access(): CameraAccess

    /** Asks for the camera permission; the system asks only once, so later calls answer at once. */
    suspend fun requestAccess(): CameraAccess
}
