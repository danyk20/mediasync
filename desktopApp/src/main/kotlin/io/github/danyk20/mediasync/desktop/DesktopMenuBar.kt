/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.desktop.generated.resources.Res
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_about_title
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_check_updates
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_documentation
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_menu_file
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_menu_help
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_menu_view
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_pair_device
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_quit
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_settings_ellipsis
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_sync_now
import io.github.danyk20.mediasync.navigation.Destination
import java.awt.Desktop
import java.net.URI
import org.jetbrains.compose.resources.stringResource

internal const val DOCS_URL = "https://github.com/danyk20/mediasync/blob/main/docs/desktop.md"

private const val MAX_SHORTCUT_ENTRY = 7

/** The number keys of the sidebar shortcuts, in order: entry 1 is the first key. */
private val DIGIT_KEYS = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven)

/**
 * The native menu bar of the window. It lives in the window's content scope (outside [DesktopRoot], which tests
 * compose without a window) and talks to the content through [menu].
 */
@Composable
internal fun FrameWindowScope.DesktopMenuBar(
    menu: DesktopMenuState,
    onSyncNow: () -> Unit,
    onQuit: () -> Unit,
    onOpenUrl: (String) -> Unit = ::openInBrowser,
) {
    val role = menu.role
    val entries = sidebarEntries(role)
    fun go(destination: Destination) {
        menu.navigation.trySend(destination)
    }
    MenuBar {
        Menu(stringResource(Res.string.desktop_menu_file)) {
            if (role == DeviceRole.PRODUCER) {
                Item(stringResource(Res.string.desktop_sync_now), shortcut = shortcut(Key.R), onClick = onSyncNow)
            }
            Item(
                stringResource(Res.string.desktop_pair_device),
                enabled = role != null,
                onClick = {
                    go(if (role == DeviceRole.PRODUCER) Destination.ProducerPairing() else Destination.ConsumerPairing)
                },
            )
            Item(
                stringResource(Res.string.desktop_settings_ellipsis),
                enabled = role != null,
                shortcut = shortcut(Key.Comma),
            ) { go(Destination.Settings) }
            // macOS has Quit in the application menu (Command-Q); elsewhere the File menu has it.
            if (!isMac()) {
                Separator()
                Item(stringResource(Res.string.desktop_quit), shortcut = shortcut(Key.Q), onClick = onQuit)
            }
        }
        if (entries.isNotEmpty()) {
            Menu(stringResource(Res.string.desktop_menu_view)) {
                entries.forEachIndexed { index, entry ->
                    val shortcut = if (index < MAX_SHORTCUT_ENTRY) shortcut(digitKey(index + 1)) else null
                    Item(stringResource(entry.label), shortcut = shortcut) { go(entry.destination) }
                }
            }
        }
        Menu(stringResource(Res.string.desktop_menu_help)) {
            Item(stringResource(Res.string.desktop_documentation), onClick = { onOpenUrl(DOCS_URL) })
            Item(
                stringResource(Res.string.desktop_check_updates),
                enabled = role != null,
                onClick = { go(Destination.Settings) },
            )
            Item(stringResource(Res.string.desktop_about_title), onClick = { menu.showAbout = true })
        }
    }
}

/** The shortcut for [key] with the platform's modifier: Command on macOS, Control elsewhere. */
internal fun shortcut(key: Key, mac: Boolean = isMac()): KeyShortcut = KeyShortcut(key, meta = mac, ctrl = !mac)

/** Whether the app runs on macOS (its `os.name`). */
internal fun isMac(): Boolean = System.getProperty("os.name").orEmpty().lowercase().let {
    "mac" in it || "darwin" in it
}

/** The number key for the 1-based sidebar entry [number] (1 to 7). */
internal fun digitKey(number: Int): Key =
    DIGIT_KEYS.getOrNull(number - 1) ?: error("Only the entries 1 to $MAX_SHORTCUT_ENTRY have a shortcut, not $number")

/** Opens [url] in the browser; a failure is logged, never shown. */
internal fun openInBrowser(url: String) {
    runCatching { Desktop.getDesktop().browse(URI(url)) }
        .onFailure { Diagnostics.log(Area.APP, "Could not open $url: ${it.message}") }
}
