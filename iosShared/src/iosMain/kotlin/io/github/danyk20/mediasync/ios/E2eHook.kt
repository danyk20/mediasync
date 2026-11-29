/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package io.github.danyk20.mediasync.ios

import io.github.danyk20.mediasync.ios.model.E2eReport
import io.github.danyk20.mediasync.ios.model.E2eStep
import io.github.danyk20.mediasync.ios.model.E2eSyncPort
import io.github.danyk20.mediasync.ios.model.runEndToEnd
import io.github.danyk20.mediasync.platform.ios.IosSender
import io.github.danyk20.mediasync.platform.ios.PhotoGateway
import io.github.danyk20.mediasync.sync.android.PairingResult
import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.ProducerSync
import io.github.danyk20.mediasync.sync.engine.PairingLink
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.launch
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSHomeDirectory
import platform.posix.getenv

/**
 * The launch hook of the end-to-end test (scripts/ios-e2e.sh), for debug builds only. With the environment variable
 * `MEDIASYNC_E2E_LINK` set to the receiver's pairing link, the app pairs with it, syncs twice and writes the report to
 * `Documents/e2e-result.json`. No taps are needed: the script starts the app with the link in its environment.
 */
internal object E2eHook {
    private const val LINK_VARIABLE = "MEDIASYNC_E2E_LINK"

    /** The test's own photo library, when it asks for it: the fixtures in `Documents/e2e-photos`. */
    fun gatewayIfRequested(): PhotoGateway? {
        if (getenv(LINK_VARIABLE) == null || !Platform.isDebugBinary) return null
        return E2eFolderGateway("${NSHomeDirectory()}/Documents/e2e-photos".toPath())
    }

    /** Runs the sequence in the app's scope when the test asks for it. */
    fun runIfRequested(sender: IosSender) {
        val link = getenv(LINK_VARIABLE)?.toKString() ?: return
        if (!Platform.isDebugBinary) return
        AppHost.scope.launch {
            val report = runEndToEnd(ProducerPort(sender.producer), link)
            writeReport(report)
        }
    }

    private fun writeReport(report: E2eReport) {
        FileSystem.SYSTEM.write("${NSHomeDirectory()}/Documents/e2e-result.json".toPath()) {
            writeUtf8(report.toJson() + "\n")
        }
    }
}

/** The end-to-end test's port over the iPhone's [ProducerSync]: the same pairing and sync the app does by hand. */
private class ProducerPort(private val producer: ProducerSync) : E2eSyncPort {
    override suspend fun pair(link: String): String? {
        val parsed = PairingLink.parse(link) ?: return "the link is not a pairing link"
        return when (val result = producer.pair(parsed)) {
            is PairingResult.Paired -> null
            is PairingResult.Refused -> "the receiver refused the pairing: ${result.decision}"
            is PairingResult.Failed -> "the pairing failed: ${result.reason}"
        }
    }

    override suspend fun sync(): E2eStep {
        val state = producer.syncAndWait()
        if (state !is ProducerState.Idle) return E2eStep.Problem("the sync ended as $state")
        val last = state.lastResult ?: return E2eStep.Problem("the sync left no result")
        return E2eStep.Done(sent = last.sent, bytes = last.bytesSent)
    }
}
