/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.producer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import java.awt.Desktop
import java.io.File
import java.net.URI
import java.nio.file.Paths
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.withContext

private val NothingToAsk = HomeSystemActions({}, {}, {}, {}, {})

// A desktop has no permission prompts to answer; the desktop app (PLAN M8) opens its own settings.
@Composable
internal actual fun rememberHomeSystemActions(
    onPermissionsChanged: () -> Unit,
    onTurboAnswer: (granted: Boolean) -> Unit,
    onNotificationsDeclined: () -> Unit,
): HomeSystemActions = NothingToAsk

// Opens the file (its key is the absolute path, see FolderMediaSource) with the system's viewer.
@Composable
internal actual fun rememberMediaOpener(): (WaitingMedia) -> Boolean = { media -> openWithSystemViewer(media.key) }

@Suppress("TooGenericExceptionCaught") // Whatever stops the system from opening it: no viewer.
private fun openWithSystemViewer(path: String): Boolean = try {
    val file = File(path)
    val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
    if (desktop != null && file.isFile && desktop.isSupported(Desktop.Action.OPEN)) {
        desktop.open(file)
        true
    } else {
        false
    }
} catch (_: Exception) {
    false
}

@Composable
internal actual fun localizedDay(day: LocalDate, withYear: Boolean): String =
    day.format(DateTimeFormatter.ofPattern(if (withYear) "EEE, MMM d, yyyy" else "EEE, MMM d", Locale.getDefault()))

// Thumbnails are made from the files themselves (see DesktopThumbnailLoader); a video or an unreadable file has none.
private val thumbnails = DesktopThumbnailLoader()

// The cover's uri is the newest file's `file:` uri, from the desktop folder library.
@Composable
internal actual fun rememberFolderCover(coverUri: String?, sizePx: Int): ImageBitmap? {
    val cover by produceState<ImageBitmap?>(null, coverUri, sizePx) {
        val side = sizePx.coerceIn(1, THUMBNAIL_MAX_SIDE)
        value = coverUri?.let { uri ->
            withContext(ThumbnailDispatcher) { thumbnails.folderCover(localPath(uri), side) }
        }
    }
    return cover
}

// The key of a photo is its absolute path (see FolderMediaSource).
@Composable
internal actual fun rememberPhotoThumbnail(uri: String, video: Boolean): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, uri, video) {
        value = if (video) null else withContext(ThumbnailDispatcher) { thumbnails.load(localPath(uri)) }
    }
    return image
}

/** The file's path: a `file:` uri is turned into one, a path is kept. */
private fun localPath(uri: String): String =
    if (uri.startsWith("file:")) runCatching { Paths.get(URI(uri)).toString() }.getOrDefault(uri) else uri

// A desktop has no back gesture.
@Composable
internal actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = Unit
