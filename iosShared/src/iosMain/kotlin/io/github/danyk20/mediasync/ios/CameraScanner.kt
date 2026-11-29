/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class)

package io.github.danyk20.mediasync.ios

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIView
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/**
 * The camera's picture, reading QR codes for as long as it is shown. Each code the camera reads is reported to
 * [onCode] on the main queue; the caller decides what a code means (the pairing flow parses it).
 */
@Composable
fun CameraScanner(onCode: (String) -> Unit) {
    val latestOnCode by rememberUpdatedState(onCode)
    val camera = remember { CameraSession { code -> latestOnCode(code) } }
    UIKitView(
        factory = { camera.createView().also { camera.start() } },
        modifier = Modifier.fillMaxWidth().height(CAMERA_HEIGHT_DP.dp),
        onRelease = { camera.stop() },
    )
}

private const val CAMERA_HEIGHT_DP = 260

/** The AVFoundation session behind [CameraScanner]: the camera's input, a QR code output and the preview layer. */
private class CameraSession(onCode: (String) -> Unit) {
    private val session = AVCaptureSession()

    // AVFoundation holds its delegate weakly, so the session keeps it alive for as long as it lives.
    private val delegate = QrCodeDelegate(onCode)
    private val preview = AVCaptureVideoPreviewLayer(session = session)
    private val hasInput: Boolean

    init {
        val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
        val input = device?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, null) }
        hasInput = input != null && session.canAddInput(input)
        if (input != null && hasInput) session.addInput(input)

        val output = AVCaptureMetadataOutput()
        if (session.canAddOutput(output)) {
            session.addOutput(output)
            output.setMetadataObjectsDelegate(delegate, dispatch_get_main_queue())
            output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)
        }
        preview.videoGravity = AVLayerVideoGravityResizeAspectFill
    }

    /** The view that shows the camera's picture. */
    fun createView(): UIView = PreviewView(preview)

    /** Starts the session off the main thread, as Apple asks: starting blocks until the camera is up. */
    fun start() {
        if (!hasInput) return
        dispatch_async(dispatch_get_global_queue(QUEUE_PRIORITY_DEFAULT, 0UL)) { session.startRunning() }
    }

    /** Stops the session off the main thread, as Apple asks. */
    fun stop() {
        if (!hasInput) return
        dispatch_async(dispatch_get_global_queue(QUEUE_PRIORITY_DEFAULT, 0UL)) { session.stopRunning() }
    }

    private companion object {
        /** The default global queue priority, the queue the session is started on. */
        const val QUEUE_PRIORITY_DEFAULT = 0L
    }
}

/** Receives the codes the camera reads and reports each QR code's text. */
private class QrCodeDelegate(private val onCode: (String) -> Unit) :
    NSObject(),
    AVCaptureMetadataOutputObjectsDelegateProtocol {
    override fun captureOutput(
        output: AVCaptureOutput,
        didOutputMetadataObjects: List<*>,
        fromConnection: AVCaptureConnection,
    ) {
        val text = didOutputMetadataObjects
            .filterIsInstance<AVMetadataMachineReadableCodeObject>()
            .firstNotNullOfOrNull { it.stringValue }
        if (text != null) onCode(text)
    }
}

/** The view that holds the camera's preview layer and keeps it the size of the view. */
private class PreviewView(private val preview: AVCaptureVideoPreviewLayer) :
    UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init {
        layer.addSublayer(preview)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        preview.frame = bounds
    }
}
