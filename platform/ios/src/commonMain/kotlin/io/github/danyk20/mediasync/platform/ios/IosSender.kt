/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.database.LeftOutStore
import io.github.danyk20.mediasync.core.database.MediaSyncDatabase
import io.github.danyk20.mediasync.core.database.PeerStore
import io.github.danyk20.mediasync.core.database.RoomSentLedger
import io.github.danyk20.mediasync.core.datastore.SettingsRepository
import io.github.danyk20.mediasync.sync.android.DeviceConditions
import io.github.danyk20.mediasync.sync.android.InternetLinks
import io.github.danyk20.mediasync.sync.android.LanLinks
import io.github.danyk20.mediasync.sync.android.LeftOutItems
import io.github.danyk20.mediasync.sync.android.ProducerSync
import io.github.danyk20.mediasync.sync.android.SendLinks
import io.github.danyk20.mediasync.sync.android.ServiceDiscovery
import io.github.danyk20.mediasync.sync.android.TurboReceiveSearch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import okio.Path.Companion.toPath

/**
 * The iPhone as a sending phone, wired by hand (no DI): the same collaborators the desktop's graph gives its
 * [ProducerSync], with the iOS adapters. The adapters are passed in, so the graph is built the same way in a test.
 *
 * [close] stops a running sync (cancel [scope] as well to stop it at once), releases the network monitor and closes
 * the database. Call it once; the sender is not reusable after.
 */
@Suppress("LongParameterList") // One collaborator each, as the graph hands them over.
class IosSender(
    paths: IosPaths,
    private val database: MediaSyncDatabase,
    /** The iPhone's settings, for the UI to show and change. */
    val settings: SettingsRepository,
    /** The photo library, for the UI to ask for access. */
    val gateway: PhotoGateway,
    /** What the user chose to send: the albums and the screenshot rule. The dates come from [settings]. */
    val sourceFilter: SourceFilterStore,
    /** The photos queued to send now. They go first and bypass [sourceFilter]. */
    val shared: SharedAssets,
    lan: LanLinks,
    discovery: ServiceDiscovery,
    internet: InternetLinks,
    conditions: DeviceConditions,
    /** The iPhone's sync record, for the UI to show. */
    val history: IosSyncHistory,
    /** The Wi-Fi state. It has no port in [ProducerSync] yet, so the UI reads it. */
    val network: NetworkMonitor,
    deviceName: () -> String,
    /** The name the iPhone has when the user has not set one; the settings screen shows it. */
    val defaultDeviceName: String,
    appVersion: String,
    scope: CoroutineScope,
    private val releaseNetwork: () -> Unit = {},
) {
    val peers = PeerStore(database.peerDao())
    val ledger = RoomSentLedger(database.sentItemDao())
    private val leftOutStore = LeftOutStore(database.leftOutItemDao())

    /** The photos on the phone; copies made for sending go to [IosPaths.exports]. */
    val source = PhotoKitMediaSource(
        gateway,
        database.mediaFingerprintDao(),
        paths.exports.toPath(),
        query = {
            val range = blocking { settings.sendRange.first() }
            sourceFilter.read().toQuery(range, TimeZone.currentSystemDefault())
        },
        shared = shared,
    )

    val leftOut = LeftOutItems(leftOutStore, source)

    val producer = ProducerSync(
        peers,
        ledger,
        source,
        leftOut,
        IosDeviceInfo(deviceName, appVersion, settings, scope),
        SendLinks(lan, discovery, internet = internet),
        history,
        conditions,
        scope,
        TurboReceiveSearch(),
    )

    init {
        // Nothing is being copied yet at start, so no export is kept: leftovers of an earlier run are removed.
        source.staleExports(emptySet())
    }

    /** Stops the producer, releases the network monitor and closes the database. */
    fun close() {
        producer.cancel()
        releaseNetwork()
        database.close()
    }
}
