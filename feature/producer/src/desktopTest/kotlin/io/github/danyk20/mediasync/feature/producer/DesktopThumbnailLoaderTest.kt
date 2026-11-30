/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:Suppress("MagicNumber")

package io.github.danyk20.mediasync.feature.producer

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DesktopThumbnailLoaderTest {
    private lateinit var folder: File
    private val loader = DesktopThumbnailLoader()

    @BeforeTest
    fun createFolder() {
        folder = Files.createTempDirectory("thumbnails").toFile()
    }

    @AfterTest
    fun deleteFolder() {
        folder.deleteRecursively()
    }

    @Test
    fun aBigPhotoBecomesAThumbnailWithItsAspect() {
        val photo = jpeg("big.jpg", width = 3000, height = 2000)

        val thumbnail = assertNotNull(loader.load(photo.path))

        assertEquals(THUMBNAIL_MAX_SIDE, thumbnail.width)
        assertEquals(171, thumbnail.height) // 2000 / 3000 of 256, rounded
    }

    @Test
    fun aFileImageIoCannotReadHasNoThumbnail() {
        val heic = File(folder, "clip.heic").apply { writeText("not an image") }

        assertNull(loader.load(heic.path))
        assertNull(loader.load(File(folder, "missing.jpg").path))
    }

    @Test
    fun aCachedPhotoIsTheSameBitmap() {
        val photo = jpeg("cached.jpg", width = 800, height = 600)

        val first = assertNotNull(loader.load(photo.path))

        assertSame(first, loader.load(photo.path))
    }

    @Test
    fun aFolderCoverFallsBackToAPhotoWhenTheNewestFileIsNotOne() {
        val older = jpeg("older.jpg", width = 640, height = 480).apply { setLastModified(1_000L) }
        val newest = File(folder, "newest.heic").apply {
            writeText("not an image")
            setLastModified(2_000L)
        }

        val cover = assertNotNull(loader.folderCover(newest.path))

        assertTrue(cover.width <= THUMBNAIL_MAX_SIDE && cover.height <= THUMBNAIL_MAX_SIDE)
        assertNotNull(loader.load(older.path))
    }

    @Test
    fun theExifOrientationOfAJpegIsRead() {
        // A big-endian TIFF block in an APP1 segment: one IFD entry, orientation (0x0112) SHORT 6.
        val tiff = byteArrayOf(
            0x4D, 0x4D, 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08, // "MM", 42, offset of the first IFD
            0x00, 0x01, // one entry
            0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, 0x00, 0x06, 0x00, 0x00, // tag, SHORT, 1, 6
            0x00, 0x00, 0x00, 0x00, // no next IFD
        )
        val exif = byteArrayOf(0x45, 0x78, 0x69, 0x66, 0x00, 0x00) + tiff
        val segmentLength = exif.size + 2
        val jpeg = byteArrayOf(
            0xFF.toByte(),
            0xD8.toByte(), // start of image
            0xFF.toByte(),
            0xE1.toByte(),
            0x00,
            segmentLength.toByte(), // APP1
        ) + exif + byteArrayOf(0xFF.toByte(), 0xDA.toByte()) // start of scan

        assertEquals(6, jpegOrientation(jpeg))
        assertEquals(1, jpegOrientation(byteArrayOf(0x00, 0x01, 0x02, 0x03)))
    }

    @Test
    fun aJpegStoredSidewaysWithOrientationSixDecodesPortrait() {
        val file = File(folder, "sideways.jpg").apply {
            writeBytes(jpegWithOrientation(width = 2, height = 1, orientation = 6))
        }

        val thumbnail = assertNotNull(loader.load(file.path))

        assertTrue(thumbnail.width < thumbnail.height, "portrait, was ${thumbnail.width}x${thumbnail.height}")
    }

    @Test
    fun aJpegWithOrientationOneStaysLandscape() {
        val file = File(folder, "upright.jpg").apply {
            writeBytes(jpegWithOrientation(width = 2, height = 1, orientation = 1))
        }

        val thumbnail = assertNotNull(loader.load(file.path))

        assertTrue(thumbnail.width > thumbnail.height, "landscape, was ${thumbnail.width}x${thumbnail.height}")
    }

    /** A JPEG of [width] by [height] with an EXIF block saying [orientation], spliced in after the start marker. */
    private fun jpegWithOrientation(width: Int, height: Int, orientation: Int): ByteArray {
        val plain = ByteArrayOutputStream().use { out ->
            ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", out)
            out.toByteArray()
        }
        // A big-endian TIFF block: one IFD entry, orientation (0x0112) SHORT 1, then the value.
        val tiff = byteArrayOf(
            0x4D, 0x4D, 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08,
            0x00, 0x01,
            0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, 0x00, orientation.toByte(), 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
        )
        val exif = byteArrayOf(0x45, 0x78, 0x69, 0x66, 0x00, 0x00) + tiff
        val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0x00, (exif.size + 2).toByte()) + exif
        // The start marker (FF D8) stays first; the segment follows it.
        return plain.copyOfRange(0, 2) + app1 + plain.copyOfRange(2, plain.size)
    }

    private fun jpeg(name: String, width: Int, height: Int): File {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val file = File(folder, name)
        ImageIO.write(image, "jpg", file)
        return file
    }
}
