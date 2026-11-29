/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.NetworkState
import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.sync.android.Pending
import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.SyncRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Combines the sender's flows into one [SenderUiState] flow. Takes the flows as parameters (not the sender itself),
 * so the combination is tested with plain flows; [SenderModel] passes the real ones.
 */
class SenderUiStateBuilder(
    private val receiverName: Flow<String?>,
    private val sync: Flow<ProducerState>,
    private val record: Flow<SyncRecord>,
    private val network: Flow<NetworkState>,
    private val photoAccess: Flow<PhotoAccess>,
    private val pending: Flow<Pending?>,
    private val cloudOnly: Flow<Int>,
) {
    /** The state, as any of its inputs changes. */
    val state: Flow<SenderUiState> = combine(
        sync,
        record,
        network,
        combine(receiverName, photoAccess, pending, cloudOnly, ::Library),
    ) { producer, history, link, library ->
        SenderUiState(
            receiverName = library.receiverName,
            photoAccess = library.photoAccess,
            network = link,
            sync = producer,
            record = history,
            pending = library.pending,
            cloudOnly = library.cloudOnly,
        )
    }

    /** The inputs that change with the photo library and the pairing, grouped to keep [combine] within its arity. */
    private class Library(
        val receiverName: String?,
        val photoAccess: PhotoAccess,
        val pending: Pending?,
        val cloudOnly: Int,
    )
}
