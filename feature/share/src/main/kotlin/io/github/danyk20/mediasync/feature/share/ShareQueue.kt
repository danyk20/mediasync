/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.share

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import dev.zacsweers.metro.Inject
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.media.SharedItems
import io.github.danyk20.mediasync.sync.android.SyncScheduler
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/** How queueing shared photos and videos went. */
data class Queued(val items: Int, val unreadable: Int = 0)

/**
 * Queues photos and videos shared to MediaSync, to send now (docs/PLAN.md, M6): gallery items as they are, other
 * files as copies. Must run while the share's read permission lasts, that is, while the share screen is open.
 */
@Inject
class ShareQueue(private val context: Context, private val shared: SharedItems, private val scheduler: SyncScheduler) {
    private val resolver: ContentResolver = context.contentResolver

    /** The largest file copied; tests lower it. */
    internal var maxCopyBytes: Long = MAX_COPY_BYTES

    /** Queues [uris] and starts a sync. [progress] hears how many are done. Blocking: call it off the main thread. */
    fun queue(uris: List<Uri>, progress: (done: Int) -> Unit = {}): Queued {
        val locations = mutableListOf<String>()
        uris.forEachIndexed { index, uri ->
            val location = if (isOwnProvider(uri)) {
                Diagnostics.log(Area.SEND, "A shared item was refused")
                null
            } else {
                galleryItem(uri) ?: copy(uri)
            }
            location?.let(locations::add)
            progress(index + 1)
        }
        shared.add(locations)
        if (locations.isNotEmpty()) scheduler.syncNow()
        Diagnostics.log(Area.SEND, "Shared to send now: ${locations.size} of ${uris.size}")
        return Queued(locations.size, unreadable = uris.size - locations.size)
    }

    /** Whether [uri] is one of MediaSync's own providers: never read, so its own files can't be sent back to it. */
    private fun isOwnProvider(uri: Uri): Boolean {
        // Uri.authority keeps any `userinfo@` part, which ContentResolver strips before reaching the provider.
        val authority = (uri.authority ?: return false).substringAfterLast('@').substringBefore(':')
        val own = context.packageName
        if (authority.startsWith("$own.", ignoreCase = true) || authority.equals(own, ignoreCase = true)) return true
        // Not null-checked as a refusal: an app the system hides from this one resolves to null.
        return context.packageManager.resolveContentProvider(authority, 0)?.packageName == own
    }

    /** The gallery item behind [uri], if MediaSync may read it: it reads the gallery itself later. */
    private fun galleryItem(uri: Uri): String? {
        val gallery = galleryUriOf(uri) ?: documentGalleryUri(uri) ?: return null
        val readable = try {
            resolver.query(gallery, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.moveToFirst() }
        } catch (_: SecurityException) {
            false
        }
        return gallery.toString().takeIf { readable == true }
    }

    /** A document from the Files app that is a gallery item (Android 11+). */
    private fun documentGalleryUri(uri: Uri): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !DocumentsContract.isDocumentUri(context, uri)) return null
        return try {
            MediaStore.getMediaUri(context, uri)?.let(::galleryUriOf)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    /**
     * Copies a photo or video that isn't in the gallery, under its own name; `null` if it isn't one, can't be read,
     * or is too big for the free space.
     */
    // Plain free space, not the cache the system could clear: the stricter number is the one to keep.
    @SuppressLint("UsableSpace")
    private fun copy(uri: Uri): String? {
        if (!isPhotoOrVideo(uri)) return null
        val folder = File(shared.copies, UUID.randomUUID().toString())
        return try {
            folder.mkdirs()
            val size = sizeOf(uri) ?: 0L
            val free = folder.usableSpace
            if (size > maxCopyBytes || free - size < RESERVE_BYTES) throw IOException("Too large")
            val limit = minOf(maxCopyBytes, free - RESERVE_BYTES)
            val file = File(folder, nameOf(uri))
            val input = resolver.openInputStream(uri) ?: throw IOException("Nothing to read")
            input.use { from -> copyBounded(from, file, limit) }
            Uri.fromFile(file).toString()
        } catch (e: IOException) {
            Diagnostics.log(Area.SEND, "A shared file couldn't be read", e)
            folder.deleteRecursively()
            null
        } catch (e: SecurityException) {
            Diagnostics.log(Area.SEND, "A shared file couldn't be read", e)
            folder.deleteRecursively()
            null
        }
    }

    /** Whether the sharing app says [uri] is a photo or a video. Unknown, denied or failing counts as no. */
    private fun isPhotoOrVideo(uri: Uri): Boolean {
        val type = typeOf(uri)
        return type?.startsWith("image/", ignoreCase = true) == true ||
            type?.startsWith("video/", ignoreCase = true) == true
    }

    /** The MIME type the sharing app reports for [uri]; `null` when it reports none or fails. */
    // A sharing app is untrusted: whatever its provider throws, the app must not crash.
    @Suppress("TooGenericExceptionCaught") // Any failure of a foreign provider means "unknown", never a crash.
    private fun typeOf(uri: Uri): String? = try {
        resolver.getType(uri)
    } catch (_: RuntimeException) {
        null
    }

    /** The size the sharing app reports for [uri], if it reports one. */
    @Suppress("TooGenericExceptionCaught") // Any failure of a foreign provider means "unknown", never a crash.
    private fun sizeOf(uri: Uri): Long? = try {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            val column = it.getColumnIndex(OpenableColumns.SIZE)
            if (column >= 0 && it.moveToFirst() && !it.isNull(column)) it.getLong(column) else null
        }
    } catch (_: RuntimeException) {
        null
    }

    /** Copies [from] to [to], failing with an [IOException] once more than [limit] bytes come through. */
    private fun copyBounded(from: InputStream, to: File, limit: Long) {
        to.outputStream().use { out ->
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            var total = 0L
            while (true) {
                val read = from.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) throw IOException("Too large")
                out.write(buffer, 0, read)
            }
        }
    }

    /** The file's name as the sharing app gives it, safe as a file name; made up from its type otherwise. */
    @Suppress("TooGenericExceptionCaught") // Any failure of a foreign provider means "unknown", never a crash.
    private fun nameOf(uri: Uri): String {
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
            }
        } catch (_: RuntimeException) {
            null
        }
        val safe = name?.substringAfterLast('/')?.takeIf { it.isNotBlank() && it != "." && it != ".." }
        if (safe != null) return safe
        val extension = typeOf(uri)?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        return "shared" + (extension?.let { ".$it" } ?: "")
    }

    private companion object {
        const val MAX_COPY_BYTES = 8L * 1024 * 1024 * 1024
        const val RESERVE_BYTES = 256L * 1024 * 1024
        const val COPY_BUFFER_BYTES = 64 * 1024
    }
}
