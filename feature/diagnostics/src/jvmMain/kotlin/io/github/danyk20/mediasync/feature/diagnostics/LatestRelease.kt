/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import io.github.danyk20.mediasync.core.model.LATEST_RELEASE_URL
import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.ReleaseAsset
import io.github.danyk20.mediasync.core.model.parseRelease
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** How long GitHub may take to answer, for the Android app and the desktop app alike. */
const val RELEASE_TIMEOUT_MILLIS = 10_000

/** The latest release as GitHub answers it, or `null` if GitHub can't be reached or doesn't answer OK. Blocks. */
fun fetchLatestRelease(get: (url: String) -> String? = ::httpGetText): Release? =
    get(LATEST_RELEASE_URL)?.let(::parseRelease)

/** The text [url] answers with, or `null` if it doesn't answer 200 OK in time or can't be reached. Blocks. */
fun httpGetText(url: String): String? = try {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    connection.connectTimeout = RELEASE_TIMEOUT_MILLIS
    connection.readTimeout = RELEASE_TIMEOUT_MILLIS
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    try {
        readOk(connection)
    } finally {
        connection.disconnect()
    }
} catch (_: IOException) {
    null
}

/** The body of [connection]'s answer, or `null` if it isn't 200 OK. */
private fun readOk(connection: HttpURLConnection): String? = if (connection.responseCode == HttpURLConnection.HTTP_OK) {
    connection.inputStream.bufferedReader().use { it.readText() }
} else {
    null
}

/**
 * The installer of a release for a computer running [osName] on [osArch], by the names the Release workflow gives
 * them (`MediaSync-0.19.0-macos-arm64.dmg`): its download URL, or `null` if the release has none for it.
 */
fun pickInstaller(assets: List<ReleaseAsset>, osName: String, osArch: String, hasDpkg: Boolean): String? {
    val os = osName.lowercase()
    val arch = osArch.lowercase()
    val intel = arch in INTEL_ARCHITECTURES
    val suffix = when {
        "mac" in os || "darwin" in os -> when {
            arch in ARM_ARCHITECTURES -> "-macos-arm64.dmg"
            intel -> "-macos-x64.dmg"
            else -> null
        }

        "windows" in os -> if (intel) "-windows-x64.msi" else null

        "linux" in os -> when {
            !intel -> null
            hasDpkg -> "-linux-amd64.deb"
            else -> "-linux-x86_64.rpm"
        }

        else -> null
    } ?: return null
    return assets.firstOrNull { it.name.endsWith(suffix) }?.url
}

private val INTEL_ARCHITECTURES = setOf("amd64", "x86_64", "x64")
private val ARM_ARCHITECTURES = setOf("aarch64", "arm64")
