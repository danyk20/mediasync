/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.background

import io.github.danyk20.mediasync.platform.ios.IosSender
import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.sync.android.ProducerState

/** The iPhone's [IosSender] as the background run sees it: its pairing, photo library and producer. */
class IosSenderSyncTarget(private val sender: IosSender) : BackgroundSyncTarget {
    override fun isPaired(): Boolean = sender.peers.consumer() != null

    override suspend fun photoAccess(): PhotoAccess = sender.gateway.access()

    override suspend fun syncAndWait(pauseWhen: () -> Boolean): ProducerState =
        sender.producer.syncAndWait(pauseWhen = pauseWhen)

    override fun cancel() = sender.producer.cancel()
}
