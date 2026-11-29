/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.background

import io.github.danyk20.mediasync.platform.ios.NetworkMonitor
import io.github.danyk20.mediasync.platform.ios.NetworkState
import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.sync.android.DeviceConditions
import io.github.danyk20.mediasync.sync.android.PauseReason
import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.engine.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest

class BackgroundSyncRunnerTest {

    private class FakeTarget(
        var paired: Boolean = true,
        var access: PhotoAccess = PhotoAccess.FULL,
        var result: ProducerState = ProducerState.Idle(SyncResult(sent = 1)),
    ) : BackgroundSyncTarget {
        var syncs = 0
        var pauseWhen: (() -> Boolean)? = null

        override fun isPaired(): Boolean = paired

        override suspend fun photoAccess(): PhotoAccess = access

        override suspend fun syncAndWait(pauseWhen: () -> Boolean): ProducerState {
            syncs++
            this.pauseWhen = pauseWhen
            return result
        }

        override fun cancel() = Unit
    }

    private class FakeNetwork(wifi: Boolean) : NetworkMonitor {
        override val state = MutableStateFlow(
            NetworkState(satisfied = true, onWifi = wifi, onCellular = !wifi, expensive = false, constrained = false),
        )
    }

    private class FakeConditions(var reason: PauseReason? = null) : DeviceConditions {
        override fun pauseReason(): PauseReason? = reason
    }

    private fun runner(target: FakeTarget, wifi: Boolean = true, conditions: FakeConditions = FakeConditions()) =
        BackgroundSyncRunner(target, conditions, FakeNetwork(wifi))

    @Test
    fun `an unpaired iPhone does not sync`() = runTest {
        val target = FakeTarget(paired = false)
        assertEquals(BackgroundResult.NOT_PAIRED, runner(target).run { false })
        assertEquals(0, target.syncs)
    }

    @Test
    fun `without photo access nothing is read`() = runTest {
        for (access in listOf(PhotoAccess.NOT_DETERMINED, PhotoAccess.DENIED)) {
            val target = FakeTarget(access = access)
            assertEquals(BackgroundResult.NO_ACCESS, runner(target).run { false })
            assertEquals(0, target.syncs)
        }
    }

    @Test
    fun `limited photo access still syncs`() = runTest {
        val target = FakeTarget(access = PhotoAccess.LIMITED)
        assertEquals(BackgroundResult.DONE, runner(target).run { false })
    }

    @Test
    fun `without Wi-Fi nothing is read`() = runTest {
        val target = FakeTarget()
        assertEquals(BackgroundResult.NO_WIFI, runner(target, wifi = false).run { false })
        assertEquals(0, target.syncs)
    }

    @Test
    fun `a finished sync is done`() = runTest {
        val target = FakeTarget(result = ProducerState.Idle(SyncResult(sent = 3)))
        assertEquals(BackgroundResult.DONE, runner(target).run { false })
        assertEquals(1, target.syncs)
    }

    @Test
    fun `a sync stopped part way is incomplete`() = runTest {
        val target = FakeTarget(result = ProducerState.Idle(SyncResult(sent = 1, cancelled = true)))
        assertEquals(BackgroundResult.INCOMPLETE, runner(target).run { false })
    }

    @Test
    fun `a sync that ended without a result is incomplete`() = runTest {
        val target = FakeTarget(result = ProducerState.Idle(null))
        assertEquals(BackgroundResult.INCOMPLETE, runner(target).run { false })
    }

    @Test
    fun `a failed sync is failed`() = runTest {
        val target = FakeTarget(result = ProducerState.Failed(SyncFailure.CONNECTION_LOST))
        assertEquals(BackgroundResult.FAILED, runner(target).run { false })
    }

    @Test
    fun `iOS asking for time back stops the sync after its file`() = runTest {
        val target = FakeTarget(result = ProducerState.Idle(SyncResult(cancelled = true)))
        val expired = true
        assertEquals(BackgroundResult.INCOMPLETE, runner(target).run { expired })
        assertTrue(target.pauseWhen?.invoke() == true)
    }

    @Test
    fun `a sync keeps going while iOS has not asked it to stop`() = runTest {
        val target = FakeTarget()
        runner(target).run { false }
        assertFalse(target.pauseWhen?.invoke() == true)
    }

    @Test
    fun `a hot or low phone pauses the sync`() = runTest {
        val target = FakeTarget()
        val conditions = FakeConditions(reason = PauseReason.HOT)
        assertEquals(BackgroundResult.DONE, runner(target, conditions = conditions).run { false })
        assertTrue(target.pauseWhen?.invoke() == true)
    }
}
