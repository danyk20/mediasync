/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import io.github.danyk20.mediasync.core.model.LATEST_RELEASE_URL
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setValue
import platform.posix.memcpy

/** How long GitHub may take to answer the update check, in seconds. */
private const val CHECK_TIMEOUT_SECONDS = 10.0

/**
 * GitHub's answer to the latest release, as text, or `null` if it doesn't answer 200 OK in time. Only called when the
 * user asks for a check (docs/adr/0011-in-app-updates.md).
 */
suspend fun fetchLatestReleaseJson(): String? = suspendCancellableCoroutine { continuation ->
    val url = NSURL.URLWithString(LATEST_RELEASE_URL)
    if (url == null) {
        continuation.resume(null)
        return@suspendCancellableCoroutine
    }
    val request = NSMutableURLRequest.requestWithURL(url)
    request.setTimeoutInterval(CHECK_TIMEOUT_SECONDS)
    request.setValue("application/vnd.github+json", forHTTPHeaderField = "Accept")
    val task = NSURLSession.sharedSession.dataTaskWithRequest(request) { data, response, error ->
        val ok = error == null && (response as? NSHTTPURLResponse)?.statusCode == HTTP_OK
        continuation.resume(if (ok && data != null) data.utf8Text() else null)
    }
    continuation.invokeOnCancellation { task.cancel() }
    task.resume()
}

private const val HTTP_OK = 200L

/** The bytes as UTF-8 text. */
@OptIn(ExperimentalForeignApi::class)
private fun NSData.utf8Text(): String {
    if (length == 0UL) return ""
    val buffer = ByteArray(length.toInt())
    buffer.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
    return buffer.decodeToString()
}
