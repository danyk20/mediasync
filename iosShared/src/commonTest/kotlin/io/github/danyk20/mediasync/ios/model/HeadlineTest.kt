/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.NetworkState
import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.android.SyncProblem
import io.github.danyk20.mediasync.sync.android.SyncRecord
import io.github.danyk20.mediasync.sync.engine.TransferProgress
import kotlin.test.Test
import kotlin.test.assertEquals

class HeadlineTest {
    private val wifi =
        NetworkState(satisfied = true, onWifi = true, onCellular = false, expensive = false, constrained = false)

    private fun state(
        receiverName: String? = "Desk",
        photoAccess: PhotoAccess = PhotoAccess.FULL,
        network: NetworkState = wifi,
        sync: ProducerState = ProducerState.Idle(),
        record: SyncRecord = SyncRecord(),
    ) = SenderUiState(
        receiverName = receiverName,
        photoAccess = photoAccess,
        network = network,
        sync = sync,
        record = record,
        pending = null,
        cloudOnly = 0,
    )

    private fun progress(done: Int, total: Int) = TransferProgress(
        itemsDone = done,
        itemsTotal = total,
        bytesDone = 2_000_000L,
        bytesTotal = 8_000_000L,
        currentItem = null,
    )

    @Test
    fun notPairedComesBeforeEverythingElse() {
        val headline = headlineOf(
            state(
                receiverName = null,
                photoAccess = PhotoAccess.DENIED,
                network = NetworkState(false, false, false, false, false),
            ),
        )
        assertEquals(Headline.NotPaired, headline)
    }

    @Test
    fun noPhotoAccessNeedsPhotos() {
        assertEquals(Headline.NeedsPhotos, headlineOf(state(photoAccess = PhotoAccess.NOT_DETERMINED)))
        assertEquals(Headline.NeedsPhotos, headlineOf(state(photoAccess = PhotoAccess.DENIED)))
    }

    @Test
    fun noPhotoAccessComesBeforeWaitingForWifi() {
        val offline =
            NetworkState(satisfied = false, onWifi = false, onCellular = false, expensive = false, constrained = false)
        assertEquals(Headline.NeedsPhotos, headlineOf(state(photoAccess = PhotoAccess.DENIED, network = offline)))
    }

    @Test
    fun cellularOrConstrainedWaitsForWifi() {
        val cellular =
            NetworkState(satisfied = true, onWifi = false, onCellular = true, expensive = true, constrained = false)
        val lowData = wifi.copy(constrained = true)
        assertEquals(Headline.WaitingForWifi, headlineOf(state(network = cellular)))
        assertEquals(Headline.WaitingForWifi, headlineOf(state(network = lowData)))
    }

    @Test
    fun wiredNetworkCountsAsWifi() {
        val wired = wifi.copy(onWifi = true, onCellular = false)
        assertEquals(Headline.Ready, headlineOf(state(network = wired)))
    }

    @Test
    fun waitingForWifiComesBeforeASyncRunning() {
        val sync = ProducerState.Syncing(progress(1, 4))
        assertEquals(Headline.WaitingForWifi, headlineOf(state(network = wifi.copy(onWifi = false), sync = sync)))
    }

    @Test
    fun anInternetSyncOnMobileDataIsSendingOverTheInternetNotWaitingForWifi() {
        val cellular = NetworkState(true, onWifi = false, onCellular = true, expensive = true, constrained = false)
        val sync = ProducerState.Syncing(progress(2, 6), internet = true)

        assertEquals(
            Headline.Sending(2, 6, 2_000_000L, 8_000_000L, internet = true),
            headlineOf(state(network = cellular, sync = sync)),
        )
    }

    @Test
    fun aSyncWithProgressShowsItsProgress() {
        val sync = ProducerState.Syncing(progress(3, 10))
        assertEquals(Headline.Sending(3, 10, 2_000_000L, 8_000_000L), headlineOf(state(sync = sync)))
    }

    @Test
    fun aSyncWithoutProgressIsConnecting() {
        assertEquals(Headline.Connecting, headlineOf(state(sync = ProducerState.Connecting)))
        assertEquals(Headline.Connecting, headlineOf(state(sync = ProducerState.Syncing(progress = null))))
        assertEquals(Headline.Connecting, headlineOf(state(sync = ProducerState.SettingUpTurbo)))
        assertEquals(Headline.Connecting, headlineOf(state(sync = ProducerState.LookingForTurboReceive)))
    }

    @Test
    fun aSyncRunningComesBeforeAFailedOne() {
        val record = SyncRecord(problem = SyncProblem.UNREACHABLE)
        val sync = ProducerState.Syncing(progress(1, 2))
        assertEquals(Headline.Sending(1, 2, 2_000_000L, 8_000_000L), headlineOf(state(sync = sync, record = record)))
    }

    @Test
    fun aFailedSyncShowsItsReason() {
        val sync = ProducerState.Failed(SyncFailure.UNREACHABLE)
        assertEquals(Headline.Failed(SyncFailure.UNREACHABLE), headlineOf(state(sync = sync)))
    }

    @Test
    fun aFailedSyncComesBeforeAStalledSchedule() {
        val record = SyncRecord(problem = SyncProblem.NO_WIFI)
        val sync = ProducerState.Failed(SyncFailure.CONNECTION_LOST)
        assertEquals(Headline.Failed(SyncFailure.CONNECTION_LOST), headlineOf(state(sync = sync, record = record)))
    }

    @Test
    fun aStalledScheduleShowsItsProblem() {
        val record = SyncRecord(problem = SyncProblem.LOW_BATTERY)
        assertEquals(Headline.Stalled(SyncProblem.LOW_BATTERY), headlineOf(state(record = record)))
    }

    @Test
    fun limitedPhotosShowWhenNothingElseIsWrong() {
        assertEquals(Headline.LimitedPhotos, headlineOf(state(photoAccess = PhotoAccess.LIMITED)))
    }

    @Test
    fun aProblemComesBeforeLimitedPhotos() {
        val record = SyncRecord(problem = SyncProblem.UNREACHABLE)
        assertEquals(
            Headline.Stalled(SyncProblem.UNREACHABLE),
            headlineOf(state(photoAccess = PhotoAccess.LIMITED, record = record)),
        )
    }

    @Test
    fun readyWhenNothingHasBeenSentYet() {
        assertEquals(Headline.Ready, headlineOf(state()))
    }

    @Test
    fun doneShowsTheTimeOfTheLastSync() {
        val record = SyncRecord(lastSyncMillis = 1_700_000_000_000L)
        assertEquals(Headline.Done(1_700_000_000_000L), headlineOf(state(record = record)))
    }
}
