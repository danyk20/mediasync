/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.ios.Strings
import io.github.danyk20.mediasync.ios.formatBytes
import io.github.danyk20.mediasync.ios.formatRate
import io.github.danyk20.mediasync.ios.formatRelative
import io.github.danyk20.mediasync.sync.android.Pending
import io.github.danyk20.mediasync.sync.android.SyncFailure
import io.github.danyk20.mediasync.sync.android.SyncProblem
import io.github.danyk20.mediasync.sync.android.SyncRecord
import io.github.danyk20.mediasync.sync.engine.TransferEstimate

/** The title of the home screen's status card for [headline]. */
fun headlineTitle(headline: Headline): String = when (headline) {
    Headline.NotPaired -> Strings.NOT_PAIRED_TITLE
    Headline.NeedsPhotos -> Strings.NEEDS_PHOTOS_TITLE
    Headline.LimitedPhotos -> Strings.LIMITED_TITLE
    Headline.WaitingForWifi -> Strings.WAITING_WIFI_TITLE
    Headline.Connecting -> Strings.CONNECTING_TITLE
    is Headline.Sending -> if (headline.internet) Strings.SENDING_INTERNET_TITLE else Strings.SENDING_TITLE
    is Headline.Done -> Strings.DONE_TITLE
    Headline.Ready -> Strings.READY_TITLE
    is Headline.Failed -> Strings.FAILED_TITLE
    is Headline.Stalled -> Strings.STALLED_TITLE
}

/**
 * The body of the status card for [headline], at [nowMillis]. A sync in progress says how far it is and, when [estimate]
 * knows it, how fast it goes and how long is left.
 */
fun headlineBody(headline: Headline, nowMillis: Long, estimate: TransferEstimate?): String = when (headline) {
    Headline.NotPaired -> Strings.NOT_PAIRED_BODY
    Headline.NeedsPhotos -> Strings.NEEDS_PHOTOS_BODY
    Headline.LimitedPhotos -> Strings.LIMITED_BODY
    Headline.WaitingForWifi -> Strings.WAITING_WIFI_BODY
    Headline.Connecting -> Strings.CONNECTING_BODY
    is Headline.Sending -> sendingBody(headline, estimate)
    is Headline.Done -> Strings.lastSyncAgo(formatRelative(nowMillis, headline.lastSyncMillis))
    Headline.Ready -> Strings.READY_BODY
    is Headline.Failed -> failureText(headline.reason)
    is Headline.Stalled -> "${problemText(headline.problem)} ${Strings.STALLED_LATER}"
}

/** The notices under the status card: what waits, what is held back, what is only in iCloud, what did not fit. */
fun homeNotices(pending: Pending?, cloudOnly: Int, record: SyncRecord): List<String> = buildList {
    if (pending != null && pending.toSend > 0) {
        add(Strings.waitingToSend(Strings.items(pending.toSend), formatBytes(pending.bytes)))
    }
    if (pending != null && pending.withheld > 0) add("${Strings.items(pending.withheld)} ${Strings.HELD_BACK_NOTE}.")
    if (pending != null && pending.leftOut > 0) add("${Strings.items(pending.leftOut)} ${Strings.LEFT_OUT_NOTE}.")
    if (cloudOnly > 0) add("${Strings.photos(cloudOnly)} ${Strings.ICLOUD_ONLY_NOTE}.")
    if (record.waitingForSpace > 0) {
        add("${Strings.items(record.waitingForSpace)} ${Strings.WAITING_FOR_SPACE_NOTE}.")
    }
}

private fun sendingBody(sending: Headline.Sending, estimate: TransferEstimate?): String {
    val progress = Strings.sendingProgress(sending.done, sending.total, sending.bytesDone, sending.bytesTotal)
    if (estimate == null) return progress
    val speed = formatRate(estimate.bytesPerSecond)
    val left = estimate.secondsLeft()?.let { Strings.timeLeft(it) }
    return listOfNotNull(progress, speed, left).joinToString(", ")
}

/** What a failed sync says, in plain words the user can act on. */
private fun failureText(reason: SyncFailure): String = when (reason) {
    SyncFailure.NOT_PAIRED -> Strings.NOT_PAIRED_FAILED
    SyncFailure.UNREACHABLE -> Strings.PAIRING_UNREACHABLE
    SyncFailure.CONNECTION_LOST -> Strings.CONNECTION_DROPPED_KEPT
    SyncFailure.NOT_ALLOWED -> Strings.NOT_ALLOWED_BODY
    SyncFailure.INCOMPATIBLE -> Strings.PAIRING_INCOMPATIBLE
    SyncFailure.TURBO_UNREACHABLE -> Strings.TURBO_UNREACHABLE_BODY
    SyncFailure.TURBO_NOT_SET_UP -> Strings.TURBO_NOT_SET_UP_BODY
    SyncFailure.NO_MEDIA_ACCESS -> Strings.NO_MEDIA_ACCESS_BODY
}

private fun problemText(problem: SyncProblem): String = when (problem) {
    SyncProblem.NO_WIFI -> Strings.PROBLEM_NO_WIFI
    SyncProblem.UNREACHABLE -> Strings.PROBLEM_UNREACHABLE
    SyncProblem.CONNECTION_LOST -> Strings.PROBLEM_CONNECTION
    SyncProblem.HOT -> Strings.PROBLEM_HOT
    SyncProblem.LOW_BATTERY -> Strings.PROBLEM_LOW_BATTERY
}
