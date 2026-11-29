/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class)

package io.github.danyk20.mediasync.ios

import io.github.danyk20.mediasync.ios.model.CameraAccess
import io.github.danyk20.mediasync.ios.model.CodeScanner
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType

/** The iPhone's camera: AVFoundation's default video device and its permission. The picture is [CameraScanner]. */
object AvCodeScanner : CodeScanner {
    override fun hasCamera(): Boolean = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) != null

    override fun access(): CameraAccess = when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
        AVAuthorizationStatusAuthorized -> CameraAccess.GRANTED
        AVAuthorizationStatusNotDetermined -> CameraAccess.NOT_DETERMINED
        else -> CameraAccess.DENIED
    }

    override suspend fun requestAccess(): CameraAccess = suspendCancellableCoroutine { continuation ->
        AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
            continuation.resume(if (granted) CameraAccess.GRANTED else CameraAccess.DENIED)
        }
    }
}
