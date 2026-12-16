/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset

/**
 * The APK of [release] for a phone whose CPU types are [abis], most preferred first: the split for the first of them
 * that the release has, else the universal APK, which runs on every phone. `null` if the release has neither. The names
 * are the Release workflow's: `mediasync-v0.5.0-arm64-v8a.apk` and `mediasync-v0.5.0.apk`.
 */
fun pickApk(release: Release, abis: List<String>): ReleaseAsset? {
    val names = abis.map { "mediasync-v${release.version}-$it.apk" } + "mediasync-v${release.version}.apk"
    return names.firstNotNullOfOrNull { name -> release.assets.firstOrNull { it.name == name } }
}
