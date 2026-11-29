/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.database.iosDatabase
import io.github.danyk20.mediasync.core.datastore.DataStoreSettingsRepository
import io.github.danyk20.mediasync.core.datastore.createSettingsDataStore
import io.github.danyk20.mediasync.sync.android.LanLinks
import io.github.danyk20.mediasync.sync.android.NetworkLanLinks
import io.github.danyk20.mediasync.sync.android.ServiceDiscovery
import io.github.danyk20.mediasync.transport.lan.apple.AppleIdentityProvider
import kotlinx.coroutines.CoroutineScope
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.UIKit.UIDevice

/**
 * Builds the iPhone's sender on the device: the database, settings and Keychain identity under Application Support,
 * the photo exports under Caches, PhotoKit, Bonjour and Network.framework. Nothing is sent until a sync is asked for.
 *
 * [gateway], [lan] and [discovery] can be replaced (a test does); [paths] points elsewhere for a test.
 */
fun createIosSender(
    scope: CoroutineScope,
    paths: IosPaths = IosPaths(applicationSupportPath(), cachesPath()),
    gateway: PhotoGateway = PhotoKitGateway(),
    lan: LanLinks = NetworkLanLinks(AppleIdentityProvider.forThisApp()),
    discovery: ServiceDiscovery = IosServiceDiscovery(NwBonjourBrowser()),
): IosSender {
    paths.ensure(FileSystem.SYSTEM)
    val database = iosDatabase(paths.database)
    val settings = DataStoreSettingsRepository(
        createSettingsDataStore(scope = scope, producePath = { paths.settingsFile.toPath() }),
    )
    val network = NwNetworkMonitor()
    return IosSender(
        paths = paths,
        database = database,
        settings = settings,
        gateway = gateway,
        lan = lan,
        discovery = discovery,
        conditions = IosDeviceConditions(AppleBatteryProbe()),
        history = IosSyncHistory(UserDefaultsStore()),
        network = network,
        deviceName = { UIDevice.currentDevice.name },
        appVersion = appVersion(),
        scope = scope,
        releaseNetwork = network::close,
    )
}
