/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

/** What the screens do that only the platform can: opening Settings, choosing the photos a limited library shares. */
interface AppActions {
    /** Opens this app's page in the Settings app, where photo access and Local Network are allowed. */
    fun openSettings()

    /** Opens the system's picker to choose which photos MediaSync may see, when access is limited. */
    fun choosePhotos()

    /** Opens the Photos picker to choose photos and videos to send now; [onPicked] gets their local ids. */
    fun sendPhotosNow(onPicked: (List<String>) -> Unit)

    /** Whether the system can open [url], such as `sidestore://`. Only schemes listed in the app's Info.plist answer. */
    fun canOpen(url: String): Boolean

    /** Opens [url] in the app that handles it, such as a sideloading app's install link, or the browser. */
    fun openUrl(url: String)
}
