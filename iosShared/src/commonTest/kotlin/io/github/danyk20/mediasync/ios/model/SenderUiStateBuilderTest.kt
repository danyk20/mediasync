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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class SenderUiStateBuilderTest {
    private val wifi =
        NetworkState(satisfied = true, onWifi = true, onCellular = false, expensive = false, constrained = false)

    @Test
    fun theStartingValuesComeOutTogether() = runTest {
        val builder = builderOver(
            receiverName = MutableStateFlow("Desk"),
            photoAccess = MutableStateFlow(PhotoAccess.FULL),
            pending = MutableStateFlow(Pending(toSend = 3, withheld = 1, bytes = 500L, leftOut = 2)),
            cloudOnly = MutableStateFlow(4),
        )
        val state = builder.state.first()
        assertEquals("Desk", state.receiverName)
        assertEquals(PhotoAccess.FULL, state.photoAccess)
        assertEquals(Pending(toSend = 3, withheld = 1, bytes = 500L, leftOut = 2), state.pending)
        assertEquals(4, state.cloudOnly)
        assertEquals(wifi, state.network)
    }

    @Test
    fun aChangedInputShowsInTheNextState() = runTest {
        val receiverName = MutableStateFlow<String?>("Desk")
        val sync = MutableStateFlow<ProducerState>(ProducerState.Idle())
        val builder = builderOver(receiverName = receiverName, sync = sync)

        assertEquals("Desk", builder.state.first().receiverName)

        receiverName.value = null
        sync.value = ProducerState.Connecting
        val state = builder.state.first()
        assertEquals(null, state.receiverName)
        assertEquals(ProducerState.Connecting, state.sync)
    }

    @Test
    fun theRecordAndNetworkPassThrough() = runTest {
        val record = SyncRecord(lastSyncMillis = 99L, waitingForSpace = 2)
        val network = MutableStateFlow(wifi.copy(onWifi = false))
        val builder = builderOver(record = MutableStateFlow(record), network = network)

        val state = builder.state.first()
        assertEquals(record, state.record)
        assertEquals(false, state.network.onWifi)
    }

    @Test
    fun aNullPendingStaysNull() = runTest {
        val builder = builderOver(pending = MutableStateFlow(null))
        assertEquals(null, builder.state.first().pending)
    }

    @Suppress("LongParameterList") // One flow per input, with defaults: a test names only the inputs it changes.
    private fun builderOver(
        receiverName: MutableStateFlow<String?> = MutableStateFlow("Desk"),
        sync: MutableStateFlow<ProducerState> = MutableStateFlow(ProducerState.Idle()),
        record: MutableStateFlow<SyncRecord> = MutableStateFlow(SyncRecord()),
        network: MutableStateFlow<NetworkState> = MutableStateFlow(wifi),
        photoAccess: MutableStateFlow<PhotoAccess> = MutableStateFlow(PhotoAccess.FULL),
        pending: MutableStateFlow<Pending?> = MutableStateFlow(null),
        cloudOnly: MutableStateFlow<Int> = MutableStateFlow(0),
    ) = SenderUiStateBuilder(
        receiverName = receiverName,
        sync = sync,
        record = record,
        network = network,
        photoAccess = photoAccess,
        pending = pending,
        cloudOnly = cloudOnly,
    )
}
