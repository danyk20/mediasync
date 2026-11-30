/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** The latest published release of MediaSync on GitHub, as its API answers it. */
const val LATEST_RELEASE_URL = "https://api.github.com/repos/danyk20/mediasync/releases/latest"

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

/** The release in GitHub's answer for the latest release; `null` if it isn't one. */
fun parseRelease(json: String): Release? = try {
    val release = Json.parseToJsonElement(json).jsonObject
    val version = release.text("tag_name")?.removePrefix("v")
    val url = release.text("html_url")
    if (version.isNullOrBlank() || url == null) {
        null
    } else {
        Release(version, url, assets(release))
    }
} catch (_: IllegalArgumentException) {
    null
}

/** The files a release attaches: each has a `name` and a `browser_download_url`; anything else is skipped. */
private fun assets(release: JsonObject): List<ReleaseAsset> =
    (release["assets"] as? JsonArray).orEmpty().mapNotNull { element ->
        val asset = element as? JsonObject ?: return@mapNotNull null
        val name = asset.text("name")
        val url = asset.text("browser_download_url")
        if (name == null || url == null) null else ReleaseAsset(name, url)
    }

/** The string under [key], or `null` if there is none (or it isn't a string). */
private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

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
