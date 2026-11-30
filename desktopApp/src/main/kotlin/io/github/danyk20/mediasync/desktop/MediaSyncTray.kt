/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.isTraySupported
import javax.imageio.ImageIO

internal const val TRAY_TOOLTIP = "MediaSync: receives photos and videos"
internal const val TRAY_SENDING_TOOLTIP = "MediaSync: sends your photo folders"

/** The tray tooltip while the OS keychain is locked: the keychain wording of this computer's OS. */
internal val TRAY_WAITING_TOOLTIP: String
    get() = "MediaSync: " + keychainWaitingText(System.getProperty("os.name").orEmpty())

/** The tray icon with "Show MediaSync" and "Quit"; only call it where a tray exists. Excluded from coverage (UI). */
@Composable
internal fun ApplicationScope.MediaSyncTray(tooltip: String, onShow: () -> Unit, onQuit: () -> Unit) {
    Tray(icon = AppIcon, tooltip = tooltip, onAction = onShow) {
        Item("Show MediaSync", onClick = onShow)
        Item("Quit", onClick = onQuit)
    }
}

/** Whether this system has a tray at all (some Linux desktops don't). */
internal fun trayAvailable(): Boolean = isTraySupported

/** The app icon (resources/icon.png), used for the window and the tray. */
internal val AppIcon: Painter by lazy {
    val stream = checkNotNull(Painter::class.java.getResourceAsStream("/icon.png")) { "icon.png is missing" }
    BitmapPainter(stream.use { ImageIO.read(it) }.toComposeImageBitmap())
}
