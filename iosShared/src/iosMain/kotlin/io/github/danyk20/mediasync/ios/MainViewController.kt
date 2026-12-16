/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import androidx.compose.ui.window.ComposeUIViewController
import io.github.danyk20.mediasync.ios.background.cancelBackgroundRequests
import io.github.danyk20.mediasync.ios.model.AppModel
import io.github.danyk20.mediasync.ios.model.ReceiverSearch
import io.github.danyk20.mediasync.platform.ios.IosPaths
import io.github.danyk20.mediasync.platform.ios.IosSender
import io.github.danyk20.mediasync.platform.ios.IosServiceDiscovery
import io.github.danyk20.mediasync.platform.ios.NwBonjourBrowser
import io.github.danyk20.mediasync.platform.ios.UserDefaultsStore
import io.github.danyk20.mediasync.platform.ios.appVersion
import io.github.danyk20.mediasync.platform.ios.applicationSupportPath
import io.github.danyk20.mediasync.platform.ios.cachesPath
import platform.UIKit.UIViewController

/** The name the Local Network check searches for: no receiving device has it, so only the permission matters. */
private const val LOCAL_NETWORK_CHECK_ID = "local-network-check"

/** How long the Local Network check browses for a receiving device. */
private const val LOCAL_NETWORK_TIMEOUT_MILLIS = 3_000L

/**
 * The entry point the Swift app calls to show the Compose UI, over the [sender] it has made.
 */
@Suppress("FunctionName", "FunctionNaming")
fun MainViewController(sender: IosSender): UIViewController {
    val model = AppModel(
        iosSender = sender,
        scope = AppHost.scope,
        scanner = AvCodeScanner,
        search = ReceiverSearch {
            IosServiceDiscovery(NwBonjourBrowser()).find(LOCAL_NETWORK_CHECK_ID, LOCAL_NETWORK_TIMEOUT_MILLIS) != null
        },
        store = UserDefaultsStore(),
        appVersion = appVersion(),
        fallbackName = sender.defaultDeviceName,
        diagnostics = { readDiagnostics(IosPaths(applicationSupportPath(), cachesPath()).diagnostics) },
        manualSyncOnlyTurnedOn = { cancelBackgroundRequests() },
        fetchLatestRelease = ::fetchLatestReleaseJson,
        canOpen = { IosAppActions.canOpen(it) },
    )
    AppHost.attach(model)
    return ComposeUIViewController {
        App(
            model = model,
            clipboard = UIKitClipboard,
            actions = IosAppActions,
            camera = { onCode -> CameraScanner(onCode) },
        )
    }
}
