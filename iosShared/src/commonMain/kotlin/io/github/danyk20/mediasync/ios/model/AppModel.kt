/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import io.github.danyk20.mediasync.platform.ios.IosSender
import io.github.danyk20.mediasync.platform.ios.KeyValueStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.map

/**
 * The whole app's state, built over the [iosSender]: the sender's screens ([sender]), the pairing ([pairing]), which
 * screen shows ([navigator]), the first-run Local Network card ([localNetwork]) and the settings ([settings]). The
 * platform parts come in as parameters: the [scanner] for the camera, [search] for the Local Network check, the [store]
 * for the app's own flags, the app's [appVersion], the [fallbackName] for the iPhone's default name, and the
 * [diagnostics] text of the log.
 */
@Suppress("LongParameterList") // One platform part each, as the iOS entry point hands them over.
class AppModel(
    iosSender: IosSender,
    scope: CoroutineScope,
    scanner: CodeScanner,
    search: ReceiverSearch,
    store: KeyValueStore,
    appVersion: String,
    fallbackName: String,
    diagnostics: () -> String,
) {
    private val prefs = AppPreferences(store)

    /** The sender's screens: the home screen's state and actions. */
    val sender = SenderModel(iosSender, scope)

    /** The pairing screen's state and actions. */
    val pairing = PairingModel(sender.pairer, scope, scanner)

    /** Which screen shows: paired starts on home, unpaired on pairing. */
    val navigator = Navigator(iosSender.peers.observeConsumer().map { it != null }, LinkInbox, scope)

    /** The first-run card that asks for the Local Network permission. */
    val localNetwork = LocalNetworkModel(prefs, scope, search)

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
    )
}
