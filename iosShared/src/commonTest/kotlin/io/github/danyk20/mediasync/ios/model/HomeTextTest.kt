/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.ios.Strings
import io.github.danyk20.mediasync.sync.android.Pending
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.android.SyncProblem
import io.github.danyk20.mediasync.sync.android.SyncRecord
import io.github.danyk20.mediasync.sync.engine.TransferEstimate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeTextTest {
    private val now = 10_000_000_000L
    private val hour = 3_600_000L

    @Test
    fun theTitleNamesTheHeadline() {
        assertEquals(Strings.NOT_PAIRED_TITLE, headlineTitle(Headline.NotPaired))
        assertEquals(Strings.STALLED_TITLE, headlineTitle(Headline.Stalled(SyncProblem.NO_WIFI)))
    }

    @Test
    fun theDoneBodySaysWhenTheLastSyncWas() {
        val body = headlineBody(Headline.Done(now - 2 * hour), now, null)
        assertEquals("Last sync 2 h ago.", body)
    }

    @Test
    fun aSyncInProgressSaysHowFarItIsAndHowFastItGoes() {
        val estimate = TransferEstimate(bytesPerSecond = 2_000_000, remainingMillis = 150_000)
        val body = headlineBody(Headline.Sending(2, 5, 1_000_000, 4_000_000), now, estimate)
        assertTrue(body.startsWith("2 of 5 items, 1.0 MB of 4.0 MB"), body)
        assertTrue(body.contains("2.0 MB/s"), body)
    }

    @Test
    fun aSyncWithoutAnEstimateSaysHowFarItIs() {
        val body = headlineBody(Headline.Sending(2, 5, 1_000_000, 4_000_000), now, null)
        assertEquals("2 of 5 items, 1.0 MB of 4.0 MB", body)
    }

    @Test
    fun theTimeLeftIsSecondsUnderAMinuteAndMinutesAfter() {
        assertEquals("30 seconds left", Strings.timeLeft(30))
        assertEquals("about 3 min left", Strings.timeLeft(180))
    }

    @Test
    fun aFailedSyncSaysWhy() {
        assertEquals(Strings.NOT_PAIRED_FAILED, headlineBody(Headline.Failed(SyncFailure.NOT_PAIRED), now, null))
    }

    @Test
    fun aStalledTryNamesTheProblemAndSaysItIsTriedAgain() {
        val body = headlineBody(Headline.Stalled(SyncProblem.HOT), now, null)
        assertEquals("${Strings.PROBLEM_HOT} ${Strings.STALLED_LATER}", body)
    }

    @Test
    fun theNoticesCountWhatWaitsAndWhatIsOnlyInICloud() {
        val pending = Pending(toSend = 3, withheld = 1, bytes = 2_500_000, leftOut = 0)
        val notices = homeNotices(pending, cloudOnly = 2, record = SyncRecord())
        assertEquals(
            listOf(
                "3 items waiting to send, 2.5 MB.",
                "1 item ${Strings.HELD_BACK_NOTE}.",
                "2 photos ${Strings.ICLOUD_ONLY_NOTE}.",
            ),
            notices,
        )
    }

    @Test
    fun noNoticesWhenNothingWaits() {
        assertTrue(homeNotices(null, cloudOnly = 0, record = SyncRecord()).isEmpty())
    }
}
