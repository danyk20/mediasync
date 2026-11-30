/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.producer

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import org.jetbrains.skia.Bitmap as SkiaBitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

/** The thumbnails' decoding, at most three at a time, so a folder of big photos can't swamp the computer. */
internal val ThumbnailDispatcher = Dispatchers.IO.limitedParallelism(3)

private const val INT_BYTES = 4

/** The longest side of a thumbnail, in pixels, unless the caller asks for another size. */
internal const val THUMBNAIL_MAX_SIDE = 256

/** How many entries the memory cache keeps (least recently used go first). */
private const val CACHE_ENTRIES = 200

/** The most of a folder's files tried for its cover, and the most listed. */
private const val COVER_LIST_LIMIT = 200
private const val COVER_TRIES = 8

/** The bytes read to find an EXIF orientation: the APP1 segment comes before the image data. */
private const val EXIF_SCAN_BYTES = 128 * 1024

/**
 * Makes thumbnails of photo files on the desktop with ImageIO. Blocking: call it off the UI thread. Formats ImageIO
 * can't read (HEIC, videos, ...) give `null`, and so do files that are missing or broken. The results are kept in
 * memory only, least recently used first out, keyed by path, modification time and size, so a changed file is
 * decoded again. Thumbnails are never written next to the user's photos.
 */
internal class DesktopThumbnailLoader(private val capacity: Int = CACHE_ENTRIES) {
    private val cache = object : LinkedHashMap<String, ImageBitmap>(16, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > capacity
    }

    /** The thumbnail of the photo at [path], its longest side at most [maxSide]; `null` if it can't be made. */
    @Suppress("ReturnCount") // Missing, cached or undecodable: each ends the search.
    fun load(path: String, maxSide: Int = THUMBNAIL_MAX_SIDE): ImageBitmap? {
        val file = File(path)
        if (!file.isFile) return null
        val key = "$maxSide|${file.path}|${file.lastModified()}|${file.length()}"
        synchronized(cache) { cache[key] }?.let { return it }
        val bitmap = decode(file, maxSide)?.toImageBitmap() ?: return null
        synchronized(cache) { cache[key] = bitmap }
        return bitmap
    }

    /**
     * The thumbnail of the folder cover [newest], the newest file of its folder. If that can't be made (a video, a
     * HEIC), the newest files of the folder that can are tried, so the folder still shows a photo.
     */
    fun folderCover(newest: String, maxSide: Int = THUMBNAIL_MAX_SIDE): ImageBitmap? {
        load(newest, maxSide)?.let { return it }
        val folder = File(newest).absoluteFile.parentFile ?: return null
        return folder.listFiles()
            ?.take(COVER_LIST_LIMIT)
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.take(COVER_TRIES)
            ?.firstNotNullOfOrNull { load(it.path, maxSide) }
    }

    @Suppress("TooGenericExceptionCaught", "ReturnCount") // ImageIO throws what the file's bytes make it throw.
    private fun decode(file: File, maxSide: Int): BufferedImage? {
        return try {
            ImageIO.createImageInputStream(file)?.use { stream ->
                val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: return null
                try {
                    reader.input = stream
                    // Read every n-th pixel, so a big photo is never decoded whole.
                    val longest = max(reader.getWidth(0), reader.getHeight(0))
                    val step = max(1, longest / maxSide)
                    val param = reader.defaultReadParam
                    param.setSourceSubsampling(step, step, 0, 0)
                    val image = reader.read(0, param)
                    scaled(image, jpegOrientation(readHead(file)), maxSide)
                } finally {
                    reader.dispose()
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun readHead(file: File): ByteArray = file.inputStream().use { it.readNBytes(EXIF_SCAN_BYTES) }

    /** [image] turned by [orientation] and scaled so its longest side is at most [maxSide], bilinear. */
    private fun scaled(image: BufferedImage, orientation: Int, maxSide: Int): BufferedImage {
        val swap = orientation in SWAPPED_ORIENTATIONS
        val width = if (swap) image.height else image.width
        val height = if (swap) image.width else image.height
        val factor = min(1.0, maxSide.toDouble() / max(width, height))
        val outWidth = max(1, (width * factor).roundToInt())
        val outHeight = max(1, (height * factor).roundToInt())
        val transform = AffineTransform.getScaleInstance(
            outWidth.toDouble() / width,
            outHeight.toDouble() / height,
        )
        transform.concatenate(orientationTransform(orientation, image.width, image.height))
        val out = BufferedImage(outWidth, outHeight, BufferedImage.TYPE_INT_ARGB)
        val graphics = out.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            graphics.drawImage(image, transform, null)
        } finally {
            graphics.dispose()
        }
        return out
    }

    private companion object {
        const val LOAD_FACTOR = 0.75f
        val SWAPPED_ORIENTATIONS = setOf(5, 6, 7, 8)
    }
}

/**
 * The image as a Compose bitmap, its pixels copied straight over (no encoding). ARGB ints in memory are BGRA bytes
 * on little-endian machines, the byte order of [ColorType.BGRA_8888].
 */
private fun BufferedImage.toImageBitmap(): ImageBitmap {
    val pixels = (raster.dataBuffer as DataBufferInt).data
    val bytes = ByteBuffer.allocate(pixels.size * INT_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    bytes.asIntBuffer().put(pixels)
    val bitmap = SkiaBitmap()
    bitmap.installPixels(
        ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL),
        bytes.array(),
        width * INT_BYTES,
    )
    return bitmap.asComposeImageBitmap()
}

/**
 * Maps the stored [width] by [height] image onto the upright image of EXIF [orientation], for the pixels of the
 * stored image (x to the right, y down).
 */
@Suppress("MagicNumber") // The eight EXIF orientations, each a matrix of 0, 1 and the image's sides.
private fun orientationTransform(orientation: Int, width: Int, height: Int): AffineTransform = when (orientation) {
    2 -> AffineTransform(-1.0, 0.0, 0.0, 1.0, width.toDouble(), 0.0)

    // mirrored
    3 -> AffineTransform(-1.0, 0.0, 0.0, -1.0, width.toDouble(), height.toDouble())

    // upside down
    4 -> AffineTransform(1.0, 0.0, 0.0, -1.0, 0.0, height.toDouble())

    // mirrored upside down
    5 -> AffineTransform(0.0, 1.0, 1.0, 0.0, 0.0, 0.0)

    // transposed
    6 -> AffineTransform(0.0, 1.0, -1.0, 0.0, height.toDouble(), 0.0)

    // a quarter turn clockwise
    7 -> AffineTransform(0.0, -1.0, -1.0, 0.0, height.toDouble(), width.toDouble())

    // transverse
    8 -> AffineTransform(0.0, -1.0, 1.0, 0.0, 0.0, width.toDouble())

    // a quarter turn counter-clockwise
    else -> AffineTransform()
}
