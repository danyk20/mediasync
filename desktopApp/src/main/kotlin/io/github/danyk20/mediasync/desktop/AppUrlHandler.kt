/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.desktop.AppReopenedListener

/**
 * What the operating system tells a running app through the desktop: a `mediasync://` link opened with it (macOS
 * delivers these to the app, not as arguments) and a click on its Dock icon when the window is hidden.
 * Only the running copy installs these: the command line never touches the desktop integration.
 */
internal object AppUrlHandler {
    fun install(onLink: (String) -> Unit, onReopen: () -> Unit) {
        if (GraphicsEnvironment.isHeadless() || !Desktop.isDesktopSupported()) return
        runCatching {
            val desktop = Desktop.getDesktop()
            if (desktop.isSupported(Desktop.Action.APP_OPEN_URI)) {
                desktop.setOpenURIHandler { event -> onLink(event.uri.toString()) }
            }
            desktop.addAppEventListener(AppReopenedListener { onReopen() })
        }
    }
}
