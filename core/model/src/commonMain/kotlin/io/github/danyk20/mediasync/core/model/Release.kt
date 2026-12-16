/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** The latest published release of MediaSync on GitHub, as its API answers it. */
const val LATEST_RELEASE_URL = "https://api.github.com/repos/danyk20/mediasync/releases/latest"

/**
 * The only place an in-app update may download from (docs/adr/0011-in-app-updates.md). Anything else, or an asset
 * without a SHA-256, is shown as a download link and never run.
 */
const val TRUSTED_DOWNLOAD_PREFIX = "https://github.com/danyk20/mediasync/releases/download/"

/**
 * A published MediaSync release: its version, such as `0.5.0`, and its page. [assets] are the files it attaches (the
 * installers and the iPhone app); empty where the release doesn't list them.
 */
data class Release(val version: String, val url: String, val assets: List<ReleaseAsset> = emptyList())

/**
 * A file attached to a release, such as `MediaSync-0.5.0-macos-arm64.dmg`, and where to download it. [sha256] is the
 * file's SHA-256 in lower-case hex, from GitHub's `digest`; [size] its length in bytes. Both are `null` when GitHub
 * doesn't give them, and then the file can't be trusted.
 */
data class ReleaseAsset(val name: String, val url: String, val sha256: String? = null, val size: Long? = null) {
    /**
     * Whether the file may be downloaded and installed by the app: it has a SHA-256 and comes from this project's
     * GitHub release downloads. A file failing either check is only ever linked.
     */
    val isTrusted: Boolean get() = sha256 != null && url.startsWith(TRUSTED_DOWNLOAD_PREFIX)
}

/** Whether [latest] (`0.5.0`) is a newer version than [installed] (`0.4.0`): numbers compared part by part. */
fun isNewer(latest: String, installed: String): Boolean {
    val new = parts(latest) ?: return false
    val old = parts(installed) ?: return true
    for (i in 0 until maxOf(new.size, old.size)) {
        val a = new.getOrElse(i) { 0 }
        val b = old.getOrElse(i) { 0 }
        if (a != b) return a > b
    }
    return false
}

/** `1.2.3` as [1, 2, 3]; a suffix such as `-debug` is left out. `null` if it isn't a version. */
private fun parts(version: String): List<Int>? =
    version.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: return null }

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
        if (name == null || url == null) {
            null
        } else {
            ReleaseAsset(name, url, sha256 = asset.text("digest")?.let(::sha256Digest), size = asset.size())
        }
    }

/**
 * The hex of a `sha256:<64 hex digits>` digest, lower-cased; `null` for any other algorithm or length. GitHub gives
 * the digest of each asset in this form.
 */
internal fun sha256Digest(digest: String): String? {
    val hex = digest.removePrefix(SHA256_PREFIX)
    return hex.lowercase().takeIf { digest.startsWith(SHA256_PREFIX) && HEX_SHA256.matches(it) }
}

/** The file length under `size`, if it is a whole number of bytes that isn't negative. */
private fun JsonObject.size(): Long? {
    val number = this["size"] as? JsonPrimitive ?: return null
    return if (number.isString) null else number.content.toLongOrNull()?.takeIf { it >= 0 }
}

/** The string under [key], or `null` if there is none (or it isn't a string). */
private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private const val SHA256_PREFIX = "sha256:"
private val HEX_SHA256 = Regex("[0-9a-f]{64}")
