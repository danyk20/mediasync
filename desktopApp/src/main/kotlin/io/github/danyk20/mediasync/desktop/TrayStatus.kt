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

/** When a sync happened, as the tray's status line says it: the times are already formatted for the locale. */
sealed interface When {
    /** Today, at [time] (e.g. "14:02"). */
    data class Today(val time: String) : When

    /** Yesterday, at [time]. */
    data class Yesterday(val time: String) : When

    /** An older day: its medium [date] (e.g. "30 Nov 2026"), at [time]. */
    data class OnDate(val date: String, val time: String) : When
}

/**
 * The tray's status line as data: what the computer is doing, or when its last sync was. It is turned into words by
 * the resources (TrayLineText.kt), so this model holds no English.
 */
sealed interface TrayLine {
    /** No sync is known yet. */
    data object NotSynced : TrayLine

    /** A sync is sending now. */
    data object Sending : TrayLine

    /** A sync is receiving now. */
    data object Receiving : TrayLine

    /**
     * The last sync at [at], with the photos and videos it moved ([count], when known): sent by a sending computer
     * ([sends]), else received.
     */
    data class LastSync(val at: When, val count: Int?, val sends: Boolean) : TrayLine
}

/**
 * The tray's status line for a computer that [sends] or receives, doing [activity], with its last sync at
 * [lastSyncMillis] (`null` if none) moving [count] photos and videos. Times are read on [time]'s clock and locale.
 */
fun trayLine(
    sends: Boolean,
    activity: TrayActivity,
    lastSyncMillis: Long?,
    count: Int?,
    time: TrayTime = TrayTime(Clock.systemDefaultZone()),
): TrayLine = when {
    activity == TrayActivity.SENDING -> TrayLine.Sending
    activity == TrayActivity.RECEIVING -> TrayLine.Receiving
    lastSyncMillis == null -> TrayLine.NotSynced
    else -> TrayLine.LastSync(syncWhen(Instant.ofEpochMilli(lastSyncMillis), time), count, sends)
}

/** When the tray's times are read: the [clock] (its zone and now), and the [locale] of the clock format. */
data class TrayTime(val clock: Clock, val locale: Locale = Locale.getDefault())

/** Today, yesterday, or else the medium date, with the time of [moment] as [TrayTime]'s clock reads it. */
internal fun syncWhen(moment: Instant, time: TrayTime): When {
    val clock = time.clock
    val locale = time.locale
    val zone = clock.zone
    val local = moment.atZone(zone)
    val today = clock.instant().atZone(zone).toLocalDate()
    val clockTime = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(local)
    return when (local.toLocalDate()) {
        today -> When.Today(clockTime)

        today.minusDays(1) -> When.Yesterday(clockTime)

        else -> When.OnDate(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(local),
            clockTime,
        )
    }
}
