/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:OptIn(ExperimentalForeignApi::class)

package io.github.danyk20.mediasync.platform.ios

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

/** This app's Application Support folder, created if missing: the database, settings and identity live here. */
fun applicationSupportPath(): String = folderPath(NSApplicationSupportDirectory)

/** This app's Caches folder, created if missing: photo exports go here, and the system may clear them. */
fun cachesPath(): String = folderPath(NSCachesDirectory)

/** The app's version as its Info.plist says it, for the device's introduction. */
fun appVersion(): String =
    NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "unknown"

private fun folderPath(directory: NSSearchPathDirectory): String = NSFileManager.defaultManager
    .URLForDirectory(directory, NSUserDomainMask, null, true, null)
    ?.path
    ?: error("iOS gave this app no folder to keep its files in")
