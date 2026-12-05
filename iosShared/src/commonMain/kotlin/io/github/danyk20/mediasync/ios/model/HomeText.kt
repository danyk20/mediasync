/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.ios.formatBytes
import io.github.danyk20.mediasync.ios.formatRate
import io.github.danyk20.mediasync.ios.formatRelative
import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_failure_connection_dropped
import io.github.danyk20.mediasync.ios.generated.resources.ios_failure_not_allowed
import io.github.danyk20.mediasync.ios.generated.resources.ios_failure_not_paired
import io.github.danyk20.mediasync.ios.generated.resources.ios_failure_turbo_not_set_up
import io.github.danyk20.mediasync.ios.generated.resources.ios_failure_turbo_unreachable
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_connecting_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_connecting_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_done_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_failed_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_limited_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_limited_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_needs_photos_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_needs_photos_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_not_paired_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_not_paired_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_ready_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_ready_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_sending_internet_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_sending_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_stalled_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_stalled_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_waiting_wifi_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_waiting_wifi_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_items
import io.github.danyk20.mediasync.ios.generated.resources.ios_last_sync_ago
import io.github.danyk20.mediasync.ios.generated.resources.ios_no_media_access_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_note_held_back
import io.github.danyk20.mediasync.ios.generated.resources.ios_note_icloud_only
import io.github.danyk20.mediasync.ios.generated.resources.ios_note_left_out
import io.github.danyk20.mediasync.ios.generated.resources.ios_note_waiting_for_space
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_incompatible
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_unreachable
import io.github.danyk20.mediasync.ios.generated.resources.ios_problem_connection
import io.github.danyk20.mediasync.ios.generated.resources.ios_problem_hot
import io.github.danyk20.mediasync.ios.generated.resources.ios_problem_low_battery
import io.github.danyk20.mediasync.ios.generated.resources.ios_problem_no_wifi
import io.github.danyk20.mediasync.ios.generated.resources.ios_problem_unreachable
import io.github.danyk20.mediasync.ios.generated.resources.ios_sending_progress
import io.github.danyk20.mediasync.ios.generated.resources.ios_sending_progress_speed
import io.github.danyk20.mediasync.ios.generated.resources.ios_sending_progress_speed_left
import io.github.danyk20.mediasync.ios.generated.resources.ios_time_left_minutes
import io.github.danyk20.mediasync.ios.generated.resources.ios_time_left_seconds
import io.github.danyk20.mediasync.ios.generated.resources.ios_waiting_to_send
import io.github.danyk20.mediasync.sync.android.Pending
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.android.SyncProblem
import io.github.danyk20.mediasync.sync.android.SyncRecord
import io.github.danyk20.mediasync.sync.engine.TransferEstimate
import org.jetbrains.compose.resources.StringResource

private const val SECONDS_PER_MINUTE = 60

/** The title of the home screen's status card for [headline]: fixed text, with no arguments. */
fun headlineTitle(headline: Headline): StringResource = when (headline) {
    Headline.NotPaired -> Res.string.ios_home_not_paired_title

    Headline.NeedsPhotos -> Res.string.ios_home_needs_photos_title

    Headline.LimitedPhotos -> Res.string.ios_home_limited_title

    Headline.WaitingForWifi -> Res.string.ios_home_waiting_wifi_title

    Headline.Connecting -> Res.string.ios_home_connecting_title

    is Headline.Sending -> if (headline.internet) {
        Res.string.ios_home_sending_internet_title
    } else {
        Res.string.ios_home_sending_title
    }

    is Headline.Done -> Res.string.ios_home_done_title

    Headline.Ready -> Res.string.ios_home_ready_title

    is Headline.Failed -> Res.string.ios_home_failed_title

    is Headline.Stalled -> Res.string.ios_home_stalled_title
}

/**
 * The body of the status card for [headline], at [nowMillis]. A sync in progress says how far it is and, when [estimate]
 * knows it, how fast it goes and how long is left.
 */
fun headlineBody(headline: Headline, nowMillis: Long, estimate: TransferEstimate?): UiText = when (headline) {
    Headline.NotPaired -> UiText.Single(Res.string.ios_home_not_paired_body)

    Headline.NeedsPhotos -> UiText.Single(Res.string.ios_home_needs_photos_body)

    Headline.LimitedPhotos -> UiText.Single(Res.string.ios_home_limited_body)

    Headline.WaitingForWifi -> UiText.Single(Res.string.ios_home_waiting_wifi_body)

    Headline.Connecting -> UiText.Single(Res.string.ios_home_connecting_body)

    is Headline.Sending -> sendingBody(headline, estimate)

    is Headline.Done -> UiText.Single(
        Res.string.ios_last_sync_ago,
        listOf(formatRelative(nowMillis, headline.lastSyncMillis)),
    )

    Headline.Ready -> UiText.Single(Res.string.ios_home_ready_body)

    is Headline.Failed -> failureText(headline.reason)

    is Headline.Stalled -> UiText.Single(Res.string.ios_home_stalled_body, listOf(problemText(headline.problem)))
}

/** The notices under the status card: what waits, what is held back, what is only in iCloud, what did not fit. */
fun homeNotices(pending: Pending?, cloudOnly: Int, record: SyncRecord): List<UiText> = buildList {
    if (pending != null && pending.toSend > 0) {
        add(UiText.Single(Res.string.ios_waiting_to_send, listOf(items(pending.toSend), formatBytes(pending.bytes))))
    }
    if (pending != null && pending.withheld > 0) add(count(Res.plurals.ios_note_held_back, pending.withheld))
    if (pending != null && pending.leftOut > 0) add(count(Res.plurals.ios_note_left_out, pending.leftOut))
    if (cloudOnly > 0) add(count(Res.plurals.ios_note_icloud_only, cloudOnly))
    if (record.waitingForSpace > 0) add(count(Res.plurals.ios_note_waiting_for_space, record.waitingForSpace))
}

private fun sendingBody(sending: Headline.Sending, estimate: TransferEstimate?): UiText {
    val progress =
        listOf<Any>(sending.done, sending.total, formatBytes(sending.bytesDone), formatBytes(sending.bytesTotal))
    if (estimate == null) return UiText.Plural(Res.plurals.ios_sending_progress, sending.total, progress)
    val speed = formatRate(estimate.bytesPerSecond)
    val left = estimate.secondsLeft()?.let { timeLeft(it) }
    return if (left == null) {
        UiText.Plural(Res.plurals.ios_sending_progress_speed, sending.total, progress + speed)
    } else {
        UiText.Plural(Res.plurals.ios_sending_progress_speed_left, sending.total, progress + listOf<Any>(speed, left))
    }
}

/** The time left of a sync, for [seconds]: "30 seconds left", or "about 3 min left" from a minute on. */
private fun timeLeft(seconds: Int): UiText = if (seconds < SECONDS_PER_MINUTE) {
    UiText.Plural(Res.plurals.ios_time_left_seconds, seconds, listOf(seconds))
} else {
    UiText.Single(Res.string.ios_time_left_minutes, listOf(seconds / SECONDS_PER_MINUTE))
}

private fun items(count: Int): UiText = UiText.Plural(Res.plurals.ios_items, count, listOf(count))

private fun count(res: org.jetbrains.compose.resources.PluralStringResource, count: Int): UiText =
    UiText.Plural(res, count, listOf(count))

/** What a failed sync says, in plain words the user can act on. */
private fun failureText(reason: SyncFailure): UiText = UiText.Single(
    when (reason) {
        SyncFailure.NOT_PAIRED -> Res.string.ios_failure_not_paired
        SyncFailure.UNREACHABLE -> Res.string.ios_pairing_unreachable
        SyncFailure.CONNECTION_LOST -> Res.string.ios_failure_connection_dropped
        SyncFailure.NOT_ALLOWED -> Res.string.ios_failure_not_allowed
        SyncFailure.INCOMPATIBLE -> Res.string.ios_pairing_incompatible
        SyncFailure.TURBO_UNREACHABLE -> Res.string.ios_failure_turbo_unreachable
        SyncFailure.TURBO_NOT_SET_UP -> Res.string.ios_failure_turbo_not_set_up
        SyncFailure.NO_MEDIA_ACCESS -> Res.string.ios_no_media_access_body
    },
)

private fun problemText(problem: SyncProblem): UiText = UiText.Single(
    when (problem) {
        SyncProblem.NO_WIFI -> Res.string.ios_problem_no_wifi
        SyncProblem.UNREACHABLE -> Res.string.ios_problem_unreachable
        SyncProblem.CONNECTION_LOST -> Res.string.ios_problem_connection
        SyncProblem.HOT -> Res.string.ios_problem_hot
        SyncProblem.LOW_BATTERY -> Res.string.ios_problem_low_battery
    },
)
