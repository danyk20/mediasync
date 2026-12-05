/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.runtime.Composable
import io.github.danyk20.mediasync.desktop.generated.resources.Res
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_status_last_sync
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_status_last_sync_received
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_status_last_sync_sent
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_status_not_synced
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_status_receiving
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_status_sending
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_when_date
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_when_today
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_when_yesterday
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** The tray's status line in the computer's language, for the window's tray and tooltip (composable). */
@Composable
internal fun TrayLine.render(): String = when (this) {
    TrayLine.NotSynced -> stringResource(Res.string.desktop_status_not_synced)

    TrayLine.Sending -> stringResource(Res.string.desktop_status_sending)

    TrayLine.Receiving -> stringResource(Res.string.desktop_status_receiving)

    is TrayLine.LastSync -> {
        val at = at.render()
        when {
            count == null -> stringResource(Res.string.desktop_status_last_sync, at)
            sends -> stringResource(Res.string.desktop_status_last_sync_sent, at, count)
            else -> stringResource(Res.string.desktop_status_last_sync_received, at, count)
        }
    }
}

@Composable
private fun When.render(): String = when (this) {
    is When.Today -> stringResource(Res.string.desktop_when_today, time)
    is When.Yesterday -> stringResource(Res.string.desktop_when_yesterday, time)
    is When.OnDate -> stringResource(Res.string.desktop_when_date, date, time)
}

/** The tray's status line in the computer's language, read through the resources (suspend; tests, non-UI code). */
internal suspend fun TrayLine.text(): String = when (this) {
    TrayLine.NotSynced -> getString(Res.string.desktop_status_not_synced)

    TrayLine.Sending -> getString(Res.string.desktop_status_sending)

    TrayLine.Receiving -> getString(Res.string.desktop_status_receiving)

    is TrayLine.LastSync -> {
        val at = at.text()
        when {
            count == null -> getString(Res.string.desktop_status_last_sync, at)
            sends -> getString(Res.string.desktop_status_last_sync_sent, at, count)
            else -> getString(Res.string.desktop_status_last_sync_received, at, count)
        }
    }
}

private suspend fun When.text(): String = when (this) {
    is When.Today -> getString(Res.string.desktop_when_today, time)
    is When.Yesterday -> getString(Res.string.desktop_when_yesterday, time)
    is When.OnDate -> getString(Res.string.desktop_when_date, date, time)
}

/**
 * The tray's status line in English, for `mediasync status`. The command line is English by design (scripts parse it),
 * so this is plain text. The wording is the English strings.xml values: TrayLineTextTest checks they match.
 */
internal fun TrayLine.englishText(): String = when (this) {
    TrayLine.NotSynced -> "Not synced yet"

    TrayLine.Sending -> "Sending…"

    TrayLine.Receiving -> "Receiving…"

    is TrayLine.LastSync -> {
        val at = at.englishText()
        when {
            count == null -> "Last sync: $at"
            sends -> "Last sync: $at · $count sent"
            else -> "Last sync: $at · $count received"
        }
    }
}

private fun When.englishText(): String = when (this) {
    is When.Today -> "today $time"
    is When.Yesterday -> "yesterday $time"
    is When.OnDate -> "$date $time"
}
