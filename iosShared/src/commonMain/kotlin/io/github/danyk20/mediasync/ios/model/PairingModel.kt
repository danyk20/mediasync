/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.sync.android.PairingResult
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.engine.PairingDecision
import io.github.danyk20.mediasync.sync.engine.PairingLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** What the pairing screen shows. */
sealed interface PairingUi {
    /**
     * Waiting for a link to be pasted; [notAPairingCode] after text that is not one, and [camera] why the camera
     * cannot scan the code, if it cannot.
     */
    data class Idle(val notAPairingCode: Boolean = false, val camera: CameraProblem? = null) : PairingUi

    /** The camera is on, reading the receiving device's QR code; [notAPairingCode] after a code that is not one. */
    data class Scanning(val notAPairingCode: Boolean = false) : PairingUi

    /** A link to confirm before pairing: anyone could have sent it, so the user sees the receiving device first. */
    data class Confirm(val link: PairingLink) : PairingUi

    /** Waiting for the receiving device to accept. */
    data class Pairing(val consumerName: String) : PairingUi

    /** Paired: the sender sends to the receiving device from now on. */
    data class Paired(val consumerName: String) : PairingUi

    /** Pairing did not work, for [problem]. */
    data class Failed(val problem: PairingProblem) : PairingUi
}

/** Why the camera cannot scan the code: the user denied it, or the device has none. */
enum class CameraProblem { DENIED, NO_CAMERA }

/** Why pairing did not work, as the user can act on it. */
enum class PairingProblem { DECLINED, EXPIRED, NO_ANSWER, UNREACHABLE, CONNECTION_LOST, INCOMPATIBLE }

/** Pairs with a receiving device. The sender's `ProducerSync` is the one implementation; tests use a fake. */
interface Pairer {
    suspend fun pair(link: PairingLink): PairingResult
}

/**
 * The pairing screen's state and actions. A link is pasted with [submit], scanned with [scanned] while [startScan] has
 * the camera on, or arrives from outside the app through [links]; either way the user confirms it with [confirm]
 * before this iPhone pairs.
 */
class PairingModel(
    private val pairer: Pairer,
    private val scope: CoroutineScope,
    private val scanner: CodeScanner,
    links: LinkSource = LinkInbox,
) {
    private val state = MutableStateFlow<PairingUi>(PairingUi.Idle())

    /** What the screen shows. */
    val ui: StateFlow<PairingUi> = state.asStateFlow()

    init {
        scope.launch {
            links.opened.filterNotNull().collect { text ->
                links.take()
                submit(text)
            }
        }
    }

    /** Reads the text the user pasted or a link opened from outside: a valid link asks for confirmation. */
    fun submit(text: String) {
        if (state.value is PairingUi.Pairing) return
        val link = PairingLink.parse(text)
        state.value = if (link == null) PairingUi.Idle(notAPairingCode = true) else PairingUi.Confirm(link)
    }

    /**
     * Turns the camera on to read the receiving device's QR code, asking for the camera permission first if the user
     * was never asked. Without a camera, or without permission, the entry stays and says why.
     */
    fun startScan() {
        if (state.value !is PairingUi.Idle) return
        scope.launch {
            state.value = if (!scanner.hasCamera()) {
                PairingUi.Idle(camera = CameraProblem.NO_CAMERA)
            } else {
                val access = scanner.access().let {
                    if (it ==
                        CameraAccess.NOT_DETERMINED
                    ) {
                        scanner.requestAccess()
                    } else {
                        it
                    }
                }
                when (access) {
                    CameraAccess.GRANTED -> PairingUi.Scanning()
                    CameraAccess.DENIED, CameraAccess.NOT_DETERMINED -> PairingUi.Idle(camera = CameraProblem.DENIED)
                }
            }
        }
    }

    /** A code the camera read: a pairing code asks for confirmation, any other code keeps the camera on. */
    fun scanned(text: String) {
        if (state.value !is PairingUi.Scanning) return
        val link = PairingLink.parse(text)
        state.value = if (link == null) PairingUi.Scanning(notAPairingCode = true) else PairingUi.Confirm(link)
    }

    /** The user chose to type or paste the link instead: the camera goes off. */
    fun stopScan() {
        if (state.value is PairingUi.Scanning) state.value = PairingUi.Idle()
    }

    /** The user confirmed the receiving device: pairs with it and shows the outcome. */
    fun confirm() {
        val link = (state.value as? PairingUi.Confirm)?.link ?: return
        state.value = PairingUi.Pairing(link.consumerName)
        scope.launch {
            state.value = when (val result = pairer.pair(link)) {
                is PairingResult.Paired -> PairingUi.Paired(result.consumerName)
                is PairingResult.Refused -> PairingUi.Failed(result.decision.toProblem())
                is PairingResult.Failed -> PairingUi.Failed(result.reason.toProblem())
            }
        }
    }

    /** The user dropped the link before confirming it. */
    fun cancel() {
        if (state.value is PairingUi.Confirm) state.value = PairingUi.Idle()
    }

    /** Back to the entry after a failure. */
    fun retry() {
        if (state.value is PairingUi.Failed) state.value = PairingUi.Idle()
    }

    private fun PairingDecision.toProblem(): PairingProblem = when (this) {
        PairingDecision.INVALID_TOKEN -> PairingProblem.EXPIRED
        PairingDecision.TIMED_OUT -> PairingProblem.NO_ANSWER
        PairingDecision.ACCEPTED, PairingDecision.DECLINED -> PairingProblem.DECLINED
    }

    private fun SyncFailure.toProblem(): PairingProblem = when (this) {
        SyncFailure.CONNECTION_LOST -> PairingProblem.CONNECTION_LOST

        SyncFailure.INCOMPATIBLE -> PairingProblem.INCOMPATIBLE

        SyncFailure.NOT_ALLOWED -> PairingProblem.DECLINED

        SyncFailure.NOT_PAIRED,
        SyncFailure.UNREACHABLE,
        SyncFailure.TURBO_UNREACHABLE,
        SyncFailure.TURBO_NOT_SET_UP,
        SyncFailure.NO_MEDIA_ACCESS, // Pairing reads no photos, so this never comes from it.
        -> PairingProblem.UNREACHABLE
    }
}
