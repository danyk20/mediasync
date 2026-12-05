/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_ago_hours
import io.github.danyk20.mediasync.ios.generated.resources.ios_failure_not_paired
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_not_paired_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_stalled_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_stalled_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_items
import io.github.danyk20.mediasync.ios.generated.resources.ios_last_sync_ago
import io.github.danyk20.mediasync.ios.generated.resources.ios_note_held_back
import io.github.danyk20.mediasync.ios.generated.resources.ios_note_icloud_only
import io.github.danyk20.mediasync.ios.generated.resources.ios_problem_hot
import io.github.danyk20.mediasync.ios.generated.resources.ios_sending_progress
import io.github.danyk20.mediasync.ios.generated.resources.ios_sending_progress_speed_left
import io.github.danyk20.mediasync.ios.generated.resources.ios_waiting_to_send
import io.github.danyk20.mediasync.sync.android.Pending
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.android.SyncProblem
import io.github.danyk20.mediasync.sync.android.SyncRecord
import io.github.danyk20.mediasync.sync.engine.TransferEstimate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HomeTextTest {
    private val now = 10_000_000_000L
    private val hour = 3_600_000L

    @Test
    fun theTitleNamesTheHeadline() {
        assertEquals(Res.string.ios_home_not_paired_title, headlineTitle(Headline.NotPaired))
        assertEquals(Res.string.ios_home_stalled_title, headlineTitle(Headline.Stalled(SyncProblem.NO_WIFI)))
    }

    @Test
    fun theDoneBodySaysWhenTheLastSyncWas() {
        val body = headlineBody(Headline.Done(now - 2 * hour), now, null)
        assertEquals(
            UiText.Single(Res.string.ios_last_sync_ago, listOf(UiText.Single(Res.string.ios_ago_hours, listOf(2)))),
            body,
        )
    }

    @Test
    fun aSyncWithoutAnEstimateSaysHowFarItIs() {
        val body = headlineBody(Headline.Sending(2, 5, 1_000_000, 4_000_000), now, null)
        assertEquals(UiText.Plural(Res.plurals.ios_sending_progress, 5, listOf(2, 5, "1.0 MB", "4.0 MB")), body)
    }

    @Test
    fun aSyncInProgressSaysHowFarItIsAndHowFastItGoes() {
        val estimate = TransferEstimate(bytesPerSecond = 2_000_000, remainingMillis = 150_000)
        val body = headlineBody(Headline.Sending(2, 5, 1_000_000, 4_000_000), now, estimate)
        assertIs<UiText.Plural>(body)
        assertEquals(Res.plurals.ios_sending_progress_speed_left, body.res)
        assertEquals(5, body.count)
        assertEquals(listOf<Any>(2, 5, "1.0 MB", "4.0 MB", "2.0 MB/s"), body.args.take(5))
        assertIs<UiText>(body.args[5])
    }

    @Test
    fun aFailedSyncSaysWhy() {
        assertEquals(
            UiText.Single(Res.string.ios_failure_not_paired),
            headlineBody(Headline.Failed(SyncFailure.NOT_PAIRED), now, null),
        )
    }

    @Test
    fun aStalledTryNamesTheProblemAndSaysItIsTriedAgain() {
        val body = headlineBody(Headline.Stalled(SyncProblem.HOT), now, null)
        assertEquals(
            UiText.Single(Res.string.ios_home_stalled_body, listOf(UiText.Single(Res.string.ios_problem_hot))),
            body,
        )
    }

    @Test
    fun theNoticesCountWhatWaitsAndWhatIsOnlyInICloud() {
        val pending = Pending(toSend = 3, withheld = 1, bytes = 2_500_000, leftOut = 0)
        val notices = homeNotices(pending, cloudOnly = 2, record = SyncRecord())
        assertEquals(
            listOf(
                UiText.Single(
                    Res.string.ios_waiting_to_send,
                    listOf(UiText.Plural(Res.plurals.ios_items, 3, listOf(3)), "2.5 MB"),
                ),
                UiText.Plural(Res.plurals.ios_note_held_back, 1, listOf(1)),
                UiText.Plural(Res.plurals.ios_note_icloud_only, 2, listOf(2)),
            ),
            notices,
        )
    }

    @Test
    fun noNoticesWhenNothingWaits() {
        assertTrue(homeNotices(null, cloudOnly = 0, record = SyncRecord()).isEmpty())
    }
}
