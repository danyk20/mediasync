/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.datastore.SettingsRepository
import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendingOrder
import io.github.danyk20.mediasync.sync.android.DeviceInfo
import io.github.danyk20.mediasync.sync.engine.LocalDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/**
 * What the iPhone tells about itself as a sending phone. The settings are kept current in [scope] as they change, so
 * a sync can read them without suspending (as the Android source does).
 *
 * [name] is the phone's name as the app shows it; the caller decides where it comes from.
 */
class IosDeviceInfo(
    private val name: () -> String,
    private val appVersion: String,
    settings: SettingsRepository,
    scope: CoroutineScope,
) : DeviceInfo {
    private val details = settings.photoDetails.stateIn(scope, SharingStarted.Eagerly, PhotoDetails.Default)
    private val order = settings.sendingOrder.stateIn(scope, SharingStarted.Eagerly, SendingOrder.Default)

    override fun local(): LocalDevice = LocalDevice(name(), appVersion)

    override fun photoDetails(): PhotoDetails = details.value

    override fun sendingOrder(): SendingOrder = order.value
}
