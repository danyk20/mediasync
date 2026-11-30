/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.navigation.Destination
import kotlinx.coroutines.channels.Channel

/** What the native menu bar asks the window content to do: read by [DesktopRoot]'s shell. */
internal class DesktopMenuState {
    /** Destinations requested by the menu or a shortcut; the window opens each one. */
    val navigation = Channel<Destination>(Channel.UNLIMITED)

    /** The role of the window content, so the menu offers the items that apply to it. */
    var role: DeviceRole? by mutableStateOf(null)

    /** Whether the About dialog is shown. */
    var showAbout: Boolean by mutableStateOf(false)
}
