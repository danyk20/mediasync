/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.sync.engine.PairingLink
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What the running app lets the rest of the world ask of it: a pairing link to show, and the window to show or quit.
 * Created by `main` and handed to the command line's handler and to the window; not part of the graph.
 */
class AppCommands {
    /** A pairing link waiting for the window to open its confirmation; `null` once the window has taken it. */
    val openedLink = MutableStateFlow<String?>(null)

    /** Shows the window. The window sets this; before it exists, nothing happens. */
    @Volatile
    var showWindow: () -> Unit = {}

    /** Quits the app as the window's Quit does. */
    @Volatile
    var quit: () -> Unit = {}

    fun linkHandled() {
        openedLink.value = null
    }

    /**
     * Offers [link] for the confirmation in the window, and shows the window. Returns `false`, doing nothing, when
     * [link] is not a pairing link. Nothing is paired here: the window's confirmation does that.
     */
    fun openLink(link: String): Boolean {
        if (PairingLink.parse(link) == null) return false
        openedLink.value = link
        showWindow()
        return true
    }
}
