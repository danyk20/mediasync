/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.core.util.ioDispatcher
import io.github.danyk20.mediasync.platform.ios.IosSender
import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.platform.ios.PhotoAccessDenied
import io.github.danyk20.mediasync.sync.android.PairingResult
import io.github.danyk20.mediasync.sync.android.Pending
import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.engine.PairingLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The sender's screens over an [IosSender]: the state for the screens ([ui]) and the actions they start. Photo access
 * and the pending counts are kept here, refreshed when they may have changed: the count after each sync, and when the
 * library changes (debounced, as one change can come in a burst).
 */
@OptIn(FlowPreview::class) // debounce is still marked preview; it is the plain tool for a burst of library changes.
class SenderModel(private val sender: IosSender, private val scope: CoroutineScope) {
    private val photoAccess = MutableStateFlow(PhotoAccess.NOT_DETERMINED)
    private val pending = MutableStateFlow<Pending?>(null)
    private val cloudOnly = MutableStateFlow(0)
    private val queued = MutableStateFlow<QueuedPhotos?>(null)

    /** What the last "Send photos now" queued and left out, for the home screen to say; null when nothing is to say. */
    val queuedNotice: StateFlow<QueuedPhotos?> = queued.asStateFlow()

    private val builder = SenderUiStateBuilder(
        receiverName = sender.peers.observeConsumer().map { it?.name },
        sync = sender.producer.state,
        record = sender.history.record,
        network = sender.network.state,
        photoAccess = photoAccess,
        pending = pending,
        cloudOnly = cloudOnly,
    )

    /** What the screens show. Starts from the sender's current values; the pairing follows as the database answers. */
    val ui: StateFlow<SenderUiState> = builder.state.stateIn(
        scope,
        SharingStarted.Eagerly,
        SenderUiState(
            receiverName = null,
            photoAccess = PhotoAccess.NOT_DETERMINED,
            network = sender.network.state.value,
            sync = sender.producer.state.value,
            record = sender.history.record.value,
            pending = null,
            cloudOnly = 0,
        ),
    )

    init {
        refreshAccess()
        scope.launch { sender.producer.state.filter { it is ProducerState.Idle }.collect { refreshPending() } }
        scope.launch { sender.gateway.changes().debounce(CHANGE_DEBOUNCE_MILLIS).collect { refreshPending() } }
    }

    /** Reads the photo access again (the user may have changed it in Settings). */
    fun refreshAccess() {
        scope.launch(ioDispatcher) {
            photoAccess.value = sender.gateway.access()
            refreshPending()
        }
    }

    /** Asks the user for photo access (once; the system asks only the first time) and then counts what is pending. */
    fun requestAccess() {
        scope.launch(ioDispatcher) {
            photoAccess.value = sender.gateway.requestAccess()
            refreshPending()
        }
    }

    /** Pairs with a receiving phone for the pairing screen. */
    val pairer: Pairer = object : Pairer {
        override suspend fun pair(link: PairingLink): PairingResult = sender.producer.pair(link)
    }

    /** Starts a sync now, or joins the one running. */
    fun syncNow() = sender.producer.syncNow()

    /** Stops the sync running now, after the current file. */
    fun stop() = sender.producer.cancel()

    /**
     * Queues the photos the user picked to go first, then starts a sync. A photo the app cannot read is not queued; the
     * home screen says how many were left out (limited access can hide some).
     */
    fun sendPicked(ids: List<String>) {
        val picked = ids.distinct()
        if (picked.isEmpty()) return
        scope.launch(ioDispatcher) {
            val readable = readableIds(picked)
            sender.shared.add(readable)
            queued.value = queuedPhotos(requested = picked.size, readable = readable.size)
            if (readable.isNotEmpty()) sender.producer.syncNow()
            refreshPending()
        }
    }

    /** Forgets the receiving phone: nothing is sent to it until the user pairs again. What was sent stays recorded. */
    suspend fun unpair() = withContext(ioDispatcher) {
        sender.peers.consumer()?.let { sender.peers.forget(it.id) }
    }

    /** The picked ids the app can read now; one outside a limited access, or gone from the library, is not. */
    private fun readableIds(ids: List<String>): List<String> = try {
        val readable = sender.gateway.assetsById(ids.toSet()).map { it.localId }.toSet()
        ids.filter { it in readable }
    } catch (_: PhotoAccessDenied) {
        emptyList()
    }

    /** Counts what is pending, or clears the count when the library may not be read. */
    private suspend fun refreshPending() {
        val access = photoAccess.value
        if (access == PhotoAccess.DENIED || access == PhotoAccess.NOT_DETERMINED) {
            pending.value = null
            cloudOnly.value = 0
            return
        }
        try {
            pending.value = sender.producer.pendingCount()
            cloudOnly.value = sender.source.skippedInCloud
        } catch (_: PhotoAccessDenied) {
            // Access was taken back since the check above: nothing can be counted now.
            pending.value = null
            cloudOnly.value = 0
        }
    }

    private companion object {
        const val CHANGE_DEBOUNCE_MILLIS = 2_000L
    }
}

/** What "Send photos now" did: how many photos were queued, and how many the app could not read so left out. */
data class QueuedPhotos(val queued: Int, val unreadable: Int)

/** The outcome for [requested] photos of which [readable] could be read: the readable ones are queued. */
fun queuedPhotos(requested: Int, readable: Int): QueuedPhotos {
    val total = requested.coerceAtLeast(0)
    val queued = readable.coerceIn(0, total)
    return QueuedPhotos(queued = queued, unreadable = total - queued)
}
