/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import io.github.danyk20.mediasync.core.model.ReleaseAsset
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A download that didn't give the file the release promised. The message is for the diagnostic log, not the user. */
class DownloadException(message: String) : IOException(message)

/** The answer to a download request: its HTTP [status] and the file's [body]. */
class DownloadResponse(val status: Int, val body: InputStream) : Closeable {
    override fun close() = body.close()
}

/** Asks for a download. A `fun interface`, so tests replace the network with their own bytes. */
fun interface DownloadOpener {
    /** Starts the download of [url]; the caller closes the answer. */
    fun open(url: String): DownloadResponse
}

/**
 * Opens a download over HTTPS. Redirects are followed: GitHub sends the file from its own file host. Same connect
 * timeout as the release check; the read timeout is longer, since a large file arrives in many reads.
 */
val httpDownloadOpener = DownloadOpener { url ->
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    connection.connectTimeout = RELEASE_TIMEOUT_MILLIS
    connection.readTimeout = DOWNLOAD_READ_TIMEOUT_MILLIS
    val status = connection.responseCode
    val body = if (status == HttpURLConnection.HTTP_OK) connection.inputStream else connection.errorStream
    DownloadResponse(status, body ?: ByteArrayInputStream(ByteArray(0)))
}

/**
 * Downloads [asset] to [target], and only then makes it a file that may run: the bytes are hashed while they arrive,
 * and [target] appears once its SHA-256 and its size match what GitHub promised (docs/adr/0011-in-app-updates.md).
 *
 * Bytes go to `<target>.part` first. Any failure, and a cancellation, deletes that file, so nothing unverified is left
 * behind. An asset that isn't trusted is refused before anything is fetched. [onPercent] reports progress, `null` while
 * the size is unknown. Blocks on [Dispatchers.IO]; the caller empties the folder of [target] first.
 */
suspend fun downloadVerified(
    asset: ReleaseAsset,
    target: File,
    opener: DownloadOpener = httpDownloadOpener,
    onPercent: (Int?) -> Unit = {},
): File = withContext(Dispatchers.IO) {
    if (!asset.isTrusted) throw DownloadException("${asset.name} isn't a trusted download")
    val part = File(target.path + PART_SUFFIX)
    var finished = false
    try {
        part.parentFile?.mkdirs()
        fetchVerified(asset, opener, part, onPercent)
        Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        finished = true
    } finally {
        // Anything but a finished move, a failure or a cancellation alike, leaves no partial file behind.
        if (!finished) part.delete()
    }
    target
}

/** Writes the download of [asset] to [part], and throws unless it has the promised SHA-256. */
private suspend fun fetchVerified(asset: ReleaseAsset, opener: DownloadOpener, part: File, onPercent: (Int?) -> Unit) {
    opener.open(asset.url).use { response ->
        if (response.status != HttpURLConnection.HTTP_OK) {
            throw DownloadException("${asset.name} answered HTTP ${response.status}")
        }
        val sha256 = copyHashed(asset, response.body, part, onPercent)
        if (sha256 != asset.sha256) throw DownloadException("${asset.name} doesn't match its SHA-256")
    }
}

/**
 * Copies [body] to [part] while hashing it, and returns the SHA-256 in hex. Stops as soon as more bytes than the
 * promised size arrive, and throws when fewer arrive.
 */
private suspend fun copyHashed(asset: ReleaseAsset, body: InputStream, part: File, onPercent: (Int?) -> Unit): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val expected = asset.size
    var received = 0L
    part.outputStream().use { out ->
        val buffer = ByteArray(BUFFER_BYTES)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = body.read(buffer)
            // A cancelled download may have been blocked in that read: stop before writing what came after it.
            currentCoroutineContext().ensureActive()
            if (count < 0) break
            received += count
            if (expected != null && received > expected) {
                throw DownloadException("${asset.name} is longer than its $expected bytes")
            }
            digest.update(buffer, 0, count)
            out.write(buffer, 0, count)
            onPercent(expected?.takeIf { it > 0 }?.let { (received * PERCENT / it).toInt() })
        }
    }
    if (expected != null && received != expected) {
        throw DownloadException("${asset.name} has $received of $expected bytes")
    }
    return digest.digest().toHex()
}

/** The bytes as lower-case hex, two digits each. */
private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and BYTE_MASK) }

private const val PART_SUFFIX = ".part"
private const val BUFFER_BYTES = 64 * 1024
private const val PERCENT = 100
private const val BYTE_MASK = 0xff

/** How long one read of a download may wait for bytes; a large file arrives in many reads. */
const val DOWNLOAD_READ_TIMEOUT_MILLIS = 30_000
