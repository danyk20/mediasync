/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.android.ProducerState
import io.github.danyk20.mediasync.sync.android.ReceiverState
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The tray's status line before any sync is known. */
internal const val NOT_SYNCED = "Not synced yet"

/** What the computer is doing now, as the tray's status line says it. */
enum class TrayActivity { IDLE, SENDING, RECEIVING }

/** A sending computer is sending while its sync runs, from asking the receiver to the last photo. */
internal fun senderActivity(state: ProducerState): TrayActivity = when (state) {
    ProducerState.Connecting, ProducerState.SettingUpTurbo, ProducerState.LookingForTurboReceive,
    is ProducerState.Syncing,
    -> TrayActivity.SENDING

    is ProducerState.Idle, is ProducerState.Failed -> TrayActivity.IDLE
}

/** The photos and videos the last finished sync of a sending computer sent, in this run; `null` if none. */
internal fun senderCount(state: ProducerState): Int? =
    (state as? ProducerState.Idle)?.lastResult?.takeIf { !it.cancelled }?.sent

/** A receiving computer is receiving while a sending computer's transfer or session runs. */
internal fun receiverActivity(state: ReceiverState): TrayActivity =
    if (state.transfers.isNotEmpty() || state.sessions > 0) TrayActivity.RECEIVING else TrayActivity.IDLE

/**
 * The tray's status line, e.g. "Last sync: today 14:02 · 12 sent" (sending computer) or "Receiving…". [count] is the
 * photos and videos of the last sync, when it is known. Times are read on [clock]'s zone; an older date is medium.
 */
fun trayStatus(
    sends: Boolean,
    activity: TrayActivity,
    lastSyncMillis: Long?,
    count: Int?,
    time: TrayTime = TrayTime(Clock.systemDefaultZone()),
): String = when {
    activity == TrayActivity.SENDING -> "Sending…"

    activity == TrayActivity.RECEIVING -> "Receiving…"

    lastSyncMillis == null -> NOT_SYNCED

    else -> {
        val counted = count?.let { " · $it ${if (sends) "sent" else "received"}" }.orEmpty()
        "Last sync: ${syncWhen(Instant.ofEpochMilli(lastSyncMillis), time)}$counted"
    }
}

/** When the tray's times are read: the [clock] (its zone and now), and the [locale] of the clock format. */
data class TrayTime(val clock: Clock, val locale: Locale = Locale.getDefault())

/** "today 14:02", "yesterday 14:02", or else the medium date and the time, for [moment] as [clock] reads it. */
internal fun syncWhen(moment: Instant, time: TrayTime): String {
    val clock = time.clock
    val locale = time.locale
    val zone = clock.zone
    val local = moment.atZone(zone)
    val today = clock.instant().atZone(zone).toLocalDate()
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(local)
    return when (local.toLocalDate()) {
        today -> "today $time"
        today.minusDays(1) -> "yesterday $time"
        else -> "${DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(local)} $time"
    }
}
