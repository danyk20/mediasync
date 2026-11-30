/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.NetworkState
import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.sync.android.Pending
import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.android.SyncProblem
import io.github.danyk20.mediasync.sync.android.SyncRecord

/**
 * Everything the sender's screens show, gathered from the sender: [receiverName] is `null` while not paired; [pending]
 * is `null` until it has been counted (or when the photo library may not be read); [cloudOnly] counts the originals
 * that are only in iCloud and are not sent.
 */
data class SenderUiState(
    val receiverName: String?,
    val photoAccess: PhotoAccess,
    val network: NetworkState,
    val sync: ProducerState,
    val record: SyncRecord,
    val pending: Pending?,
    val cloudOnly: Int,
)

/** The one thing the home screen says first, from the most urgent to the least. */
sealed interface Headline {
    /** No receiving phone is paired yet. */
    data object NotPaired : Headline

    /** The user has not allowed the photo library (or has denied it). */
    data object NeedsPhotos : Headline

    /** The user allowed only some photos: the sync sends those. */
    data object LimitedPhotos : Headline

    /** Not on Wi-Fi, or on a constrained (Low Data Mode) path: a sync waits for it. */
    data object WaitingForWifi : Headline

    /** A sync is starting: connecting to the receiving phone, no file has moved yet. */
    data object Connecting : Headline

    /** A sync is moving files: [done] of [total] items, [bytesDone] of [bytesTotal] bytes. */
    data class Sending(
        val done: Int,
        val total: Int,
        val bytesDone: Long,
        val bytesTotal: Long,
        /** Over the internet, through the receiving phone's Worker, rather than the local network. */
        val internet: Boolean = false,
    ) : Headline

    /** The last sync ended with everything sent that could be, at [lastSyncMillis]. */
    data class Done(val lastSyncMillis: Long) : Headline

    /** Paired and allowed, and no sync has run yet. */
    data object Ready : Headline

    /** The last sync stopped with [reason]. */
    data class Failed(val reason: SyncFailure) : Headline

    /** The last scheduled try did not get through, for [problem]; it is tried again while the phone is charging. */
    data class Stalled(val problem: SyncProblem) : Headline
}

/**
 * The headline for [state], in priority order: not paired, then no photo access, then no usable Wi-Fi, then a sync
 * running, then a failed sync, then a stalled schedule, then limited access, then done or ready.
 */
fun headlineOf(state: SenderUiState): Headline {
    val network = state.network
    val access = state.photoAccess
    val noAccess = access == PhotoAccess.DENIED || access == PhotoAccess.NOT_DETERMINED
    val wifiUsable = network.satisfied && network.onWifi && !network.constrained
    // A sync over the internet runs on whatever network the phone has (mobile data included), so it is not waiting for Wi-Fi.
    val overInternet = (state.sync as? ProducerState.Syncing)?.internet == true
    return when {
        state.receiverName == null -> Headline.NotPaired
        noAccess -> Headline.NeedsPhotos
        !wifiUsable && !overInternet -> Headline.WaitingForWifi
        else -> syncHeadline(state)
    }
}

/** The headline once pairing, photo access and the network are fine: what the sync is doing, or did last. */
private fun syncHeadline(state: SenderUiState): Headline {
    val sync = state.sync
    // Local vals: the fields of the sync classes are in another module, so they cannot be smart cast.
    val syncing = sync as? ProducerState.Syncing
    val progress = syncing?.progress
    val problem = state.record.problem
    val lastSync = state.record.lastSyncMillis
    return when {
        progress != null -> Headline.Sending(
            progress.itemsDone,
            progress.itemsTotal,
            progress.bytesDone,
            progress.bytesTotal,
            internet = syncing.internet,
        )

        sync is ProducerState.Syncing || sync is ProducerState.Connecting ||
            sync is ProducerState.SettingUpTurbo || sync is ProducerState.LookingForTurboReceive -> Headline.Connecting

        sync is ProducerState.Failed -> Headline.Failed(sync.reason)

        problem != null -> Headline.Stalled(problem)

        state.photoAccess == PhotoAccess.LIMITED -> Headline.LimitedPhotos

        lastSync != null -> Headline.Done(lastSync)

        else -> Headline.Ready
    }
}
