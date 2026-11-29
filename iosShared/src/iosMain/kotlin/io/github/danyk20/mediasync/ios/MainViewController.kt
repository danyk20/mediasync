/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/**
 * The entry point the Swift app calls to show the Compose UI. The plist sanity check stays off until the Xcode project
 * (step 13) declares the keys it checks.
 */
@Suppress("FunctionName", "FunctionNaming")
fun MainViewController(): UIViewController = ComposeUIViewController(
    configure = { enforceStrictPlistSanityCheck = false },
) { App() }
