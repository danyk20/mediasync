/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import io.github.danyk20.mediasync.desktop.generated.resources.Res
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_open_app
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_quit
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_sync_now
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_tray_tooltip
import javax.imageio.ImageIO
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource

/** The tooltip for [status] (the status line or the keychain wording), in the computer's language. */
@Composable
internal fun trayTooltip(status: String): String = stringResource(Res.string.desktop_tray_tooltip, status)

/**
 * The tray icon: a disabled status line, *Sync now* (a sending computer only), *Open MediaSync* and *Quit*. [notices]
 * are shown as system notifications. Only call it where a tray exists. Excluded from coverage (UI).
 */
@Composable
internal fun ApplicationScope.MediaSyncTray(
    line: TrayLine,
    waitingForKeychain: Boolean,
    sends: Boolean,
    notices: Flow<DesktopNotice>,
    onSyncNow: () -> Unit,
    onShow: () -> Unit,
    onQuit: () -> Unit,
) {
    val trayState = rememberTrayState()
    val status = line.render()
    val tooltip = trayTooltip(if (waitingForKeychain) stringResource(keychainWaitingText(osName())) else status)
    LaunchedEffect(notices) {
        notices.collect { notice ->
            val (title, message) = notice.text()
            trayState.sendNotification(Notification(title, message, notice.kind()))
        }
    }
    Tray(icon = AppIcon, state = trayState, tooltip = tooltip, onAction = onShow) {
        Item(status, enabled = false, onClick = {})
        if (sends) Item(stringResource(Res.string.desktop_sync_now), onClick = onSyncNow)
        Item(stringResource(Res.string.desktop_open_app), onClick = onShow)
        Item(stringResource(Res.string.desktop_quit), onClick = onQuit)
    }
}

/** How the system shows [this] notice: a failure as an error, a relay or quiet-sender warning as a warning. */
private fun DesktopNotice.kind(): Notification.Type = when (this) {
    is DesktopNotice.SyncFailed -> Notification.Type.Error
    is DesktopNotice.RelayLow, is DesktopNotice.QuietSender -> Notification.Type.Warning
    is DesktopNotice.Sent, is DesktopNotice.Received -> Notification.Type.Info
}

/** Whether this system has a tray at all (some Linux desktops don't). */
internal fun trayAvailable(): Boolean = isTraySupported

/** The app icon (resources/icon.png), used for the window and the tray. */
internal val AppIcon: Painter by lazy {
    val stream = checkNotNull(Painter::class.java.getResourceAsStream("/icon.png")) { "icon.png is missing" }
    BitmapPainter(stream.use { ImageIO.read(it) }.toComposeImageBitmap())
}
