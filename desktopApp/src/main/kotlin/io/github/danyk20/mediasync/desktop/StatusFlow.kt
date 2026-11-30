/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow

/** The tray's status line as this computer's syncs change it: sending, or receiving, and the last sync. */
internal fun DesktopGraph.trayStatusFlow(sends: Boolean): Flow<String> = combine(
    producerSync.state,
    receiver.state,
    syncRecorder.record,
    lastReceive.latest,
    everyMinute(),
) { sending, receiving, record, stored, _ ->
    if (sends) {
        trayStatus(true, senderActivity(sending), record.lastSyncMillis, senderCount(sending))
    } else {
        // This run's last sync, else the one kept from an earlier run.
        val session = receiving.lastSession
        val at = session?.atMillis ?: stored?.atMillis
        val received = session?.received ?: stored?.received
        trayStatus(false, receiverActivity(receiving), at, received)
    }
}

/** Ticks each minute, so the status line reads "yesterday" after midnight without another sync. */
internal fun everyMinute(): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(MINUTE_MILLIS)
    }
}

private const val MINUTE_MILLIS = 60_000L
