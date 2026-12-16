/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.core.util.ioDispatcher
import io.github.danyk20.mediasync.platform.ios.IosSender
import io.github.danyk20.mediasync.platform.ios.KeyValueStore
import io.github.danyk20.mediasync.sync.android.ProducerState
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/**
 * The whole app's state, built over the [iosSender]: the sender's screens ([sender]), the pairing ([pairing]), which
 * screen shows ([navigator]), the first-run Local Network card ([localNetwork]) and the settings ([settings]). The
 * platform parts come in as parameters: the [scanner] for the camera, [search] for the Local Network check, the [store]
 * for the app's own flags, the app's [appVersion], the [fallbackName] for the iPhone's default name, and the
 * [diagnostics] text of the log.
 */
@Suppress("LongParameterList") // One platform part each, as the iOS entry point hands them over.
class AppModel(
    private val iosSender: IosSender,
    scope: CoroutineScope,
    scanner: CodeScanner,
    search: ReceiverSearch,
    store: KeyValueStore,
    appVersion: String,
    fallbackName: String,
    diagnostics: () -> String,
    /** Runs when manual sync only is turned on: the background requests iOS still holds are cancelled then. */
    manualSyncOnlyTurnedOn: () -> Unit = {},
    /** GitHub's answer to the latest release, for the update check (null when it can't be reached). */
    fetchLatestRelease: suspend () -> String?,
    /** Whether the system can open a URL, to see which sideloading apps are installed. */
    canOpen: (String) -> Boolean,
) {
    private val prefs = AppPreferences(store)
    private val paired: StateFlow<Boolean> = iosSender.peers.observeConsumer()
        .map { it != null }
        .stateIn(scope, SharingStarted.Eagerly, false)
    private val clock = TimeSource.Monotonic.markNow()
    private var lastSyncStart: Long? = null
    private var inForeground = false

    /** The sender's screens: the home screen's state and actions. */
    val sender = SenderModel(iosSender, scope)

    /** The pairing screen's state and actions. */
    val pairing = PairingModel(sender.pairer, scope, scanner)

    /** Which screen shows: paired starts on home, unpaired on pairing. */
    val navigator = Navigator(iosSender.peers.observeConsumer().map { it != null }, LinkInbox, scope)

    /** The first-run card that asks for the Local Network permission. */
    val localNetwork = LocalNetworkModel(prefs, scope, search)

    /** The update check of the settings screen: asked for only when the user taps. */
    val updates = UpdateModel(scope, appVersion, fetchLatestRelease, canOpen)

    /** The settings screen's state and actions. */
    val settings = SettingsModel(
        sending = RepositorySendingPreferences(iosSender.settings),
        prefs = prefs,
        scope = scope,
        receiverName = sender.ui.map { it.receiverName },
        appVersion = appVersion,
        fallbackName = fallbackName,
        forget = { sender.unpair() },
        diagnosticsText = diagnostics,
        manualSyncOnlyTurnedOn = manualSyncOnlyTurnedOn,
        source = SourceSettings(
            sending = RepositorySendingPreferences(iosSender.settings),
            filter = iosSender.sourceFilter,
            scope = scope,
            loadAlbums = { withContext(ioDispatcher) { iosSender.gateway.albums() } },
            sourceChanged = { sender.refreshAccess() },
        ),
    )

    init {
        // A change of the photo library starts a sync only while the app is open: shouldSyncOnLibraryChange decides,
        // once the changes have been quiet for a moment.
        LibraryChangeSync(
            changes = iosSender.gateway.changes(),
            scope = scope,
            shouldSync = {
                shouldSyncOnLibraryChange(
                    paired = paired.value,
                    settingOn = prefs.syncOnOpen,
                    wifiOk = iosSender.network.syncAllowed(),
                    access = sender.ui.value.photoAccess,
                    inForeground = inForeground,
                    manualOnly = prefs.manualSyncOnly,
                )
            },
            sync = { sender.syncNow() },
        ).start()
    }

    /**
     * Runs when the app comes to the foreground: refreshes the photo access and starts a sync when
     * [shouldSyncOnForeground] allows it (paired, the setting on, Wi-Fi, photo access, and not within a minute of the
     * last start).
     */
    fun onForeground() {
        inForeground = true
        sender.refreshAccess()
        val now = clock.elapsedNow().inWholeMilliseconds
        val start = shouldSyncOnForeground(
            paired = paired.value,
            settingOn = prefs.syncOnOpen,
            wifiOk = iosSender.network.syncAllowed(),
            access = sender.ui.value.photoAccess,
            lastStartMillis = lastSyncStart,
            nowMillis = now,
            manualOnly = prefs.manualSyncOnly,
        )
        if (start) {
            lastSyncStart = now
            sender.syncNow()
        }
    }

    /** The app left the foreground: library changes start no sync until it comes back. */
    fun onLeaveForeground() {
        inForeground = false
    }

    /** Suspends until no sync is running (at once when none is): the background grace period ends then. */
    suspend fun awaitSyncIdle() {
        iosSender.producer.state.first { it is ProducerState.Idle }
    }
}
