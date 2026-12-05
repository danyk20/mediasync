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
import javax.imageio.ImageIO
import kotlinx.coroutines.flow.Flow

/** The tooltip for [status], as the tray shows it. */
internal fun trayTooltip(status: String): String = "MediaSync: $status"

/** The tray tooltip while the OS keychain is locked: the keychain wording of this computer's OS. */
internal val TRAY_WAITING_TOOLTIP: String
    get() = "MediaSync: " + keychainWaitingText(System.getProperty("os.name").orEmpty())

/**
 * The tray icon: a disabled status line, *Sync now* (a sending computer only), *Open MediaSync* and *Quit*. [notices]
 * are shown as system notifications. Only call it where a tray exists. Excluded from coverage (UI).
 */
@Composable
internal fun ApplicationScope.MediaSyncTray(
    tooltip: String,
    status: String,
    sends: Boolean,
    notices: Flow<DesktopNotice>,
    onSyncNow: () -> Unit,
    onShow: () -> Unit,
    onQuit: () -> Unit,
) {
    val trayState = rememberTrayState()
    LaunchedEffect(notices) {
        notices.collect { notice ->
            val (title, message) = notice.text()
            trayState.sendNotification(Notification(title, message, notice.kind()))
        }
    }
    Tray(icon = AppIcon, state = trayState, tooltip = tooltip, onAction = onShow) {
        Item(status, enabled = false, onClick = {})
        if (sends) Item("Sync now", onClick = onSyncNow)
        Item("Open MediaSync", onClick = onShow)
        Item("Quit", onClick = onQuit)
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
