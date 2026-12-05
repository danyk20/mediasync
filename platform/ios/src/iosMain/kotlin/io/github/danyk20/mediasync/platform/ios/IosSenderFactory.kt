/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.database.iosDatabase
import io.github.danyk20.mediasync.core.datastore.DataStoreSettingsRepository
import io.github.danyk20.mediasync.core.datastore.createSettingsDataStore
import io.github.danyk20.mediasync.sync.android.InternetLinks
import io.github.danyk20.mediasync.sync.android.LanLinks
import io.github.danyk20.mediasync.sync.android.NetworkLanLinks
import io.github.danyk20.mediasync.sync.android.ServiceDiscovery
import io.github.danyk20.mediasync.transport.lan.apple.AppleIdentityProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import okio.FileSystem
import okio.Path.Companion.toPath
/**
 * Builds the iPhone's sender on the device: the database, settings and Keychain identity under Application Support,
 * the photo exports under Caches, PhotoKit, Bonjour and Network.framework. Nothing is sent until a sync is asked for.
 *
 * The phone's name is the stored override when the user set one, otherwise [IosDeviceName.default] (decision D4); it is
 * read at each sync, so a change in settings applies to the next one.
 *
 * [identity], [gateway], [lan] and [discovery] can be replaced (a test does); [paths] points elsewhere for a test.
 *
 * [internetBridge] is the Swift side of internet sync (M11 F4); without it, the sender never sends over the internet.
 */
@Suppress("LongParameterList") // The composition root: one parameter per replaceable piece.
fun createIosSender(
    scope: CoroutineScope,
    paths: IosPaths = IosPaths(applicationSupportPath(), cachesPath()),
    gateway: PhotoGateway = PhotoKitGateway(),
    identity: AppleIdentityProvider = AppleIdentityProvider.forThisApp(),
    lan: LanLinks = NetworkLanLinks(identity),
    discovery: ServiceDiscovery = IosServiceDiscovery(NwBonjourBrowser()),
    internetBridge: IosInternetBridge? = null,
): IosSender {
    paths.ensure(FileSystem.SYSTEM)
    val database = iosDatabase(paths.database)
    val settings = DataStoreSettingsRepository(
        createSettingsDataStore(scope = scope, producePath = { paths.settingsFile.toPath() }),
    )
    val network = NwNetworkMonitor()
    val appleIdentity = identity.identity()
    val deviceId = appleIdentity.id
    val names = UserDefaultsStore()
    val sourceFilter = SourceFilterStore(names)
    val shared = SharedAssets(names)
    // The shared "internet sync over mobile data" setting, read without suspending (allowed() is not a suspend call).
    val mobileData = settings.internetOverMobileData.stateIn(scope, SharingStarted.Eagerly, false)
    val internet = internetBridge?.let {
        IosInternetLinks(
            network = network,
            bridge = it,
            signer = AppleRequestSigner(appleIdentity),
            scope = scope,
            mobileDataAllowed = { mobileData.value },
        )
    } ?: InternetLinks.None
    return IosSender(
        paths = paths,
        database = database,
        settings = settings,
        gateway = gateway,
        sourceFilter = sourceFilter,
        shared = shared,
        lan = lan,
        discovery = discovery,
        internet = internet,
        conditions = IosDeviceConditions(AppleBatteryProbe()),
        history = IosSyncHistory(names),
        network = network,
        deviceName = { IosDeviceName.resolve(names, deviceId) },
        defaultDeviceName = IosDeviceName.default(deviceId),
        appVersion = appVersion(),
        scope = scope,
        releaseNetwork = network::close,
    )
}
