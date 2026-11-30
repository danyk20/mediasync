/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:Suppress("MagicNumber")

package io.github.danyk20.mediasync.feature.producer

/**
 * The EXIF orientation (1 to 8) of a JPEG given by its first bytes; `1`, the stored orientation, if there is none or
 * the bytes are not a JPEG with an EXIF block. Reads only the segments before the image data, so a truncated file is
 * fine.
 */
@Suppress("ReturnCount") // One per way the bytes can be no EXIF block.
internal fun jpegOrientation(bytes: ByteArray): Int {
    if (bytes.size < 4 || bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return STORED
    var pos = 2
    while (pos + 4 <= bytes.size && bytes[pos] == 0xFF.toByte() && marker(bytes, pos) != START_OF_SCAN) {
        val length = u16(bytes, pos + 2, bigEndian = true) ?: return STORED
        if (marker(bytes, pos) == APP1 && isExifHeader(bytes, pos + 4)) return tiffOrientation(bytes, pos + 10)
        pos += 2 + length
    }
    return STORED
}

private fun marker(bytes: ByteArray, at: Int): Int = bytes[at + 1].toInt() and 0xFF

private const val STORED = 1
private const val APP1 = 0xE1
private const val START_OF_SCAN = 0xDA
private const val ORIENTATION_TAG = 0x0112
private const val TYPE_SHORT = 3
private const val ENTRY_BYTES = 12

/** `Exif` followed by two zero bytes, where the TIFF block starts. */
private val EXIF_HEADER = byteArrayOf(0x45, 0x78, 0x69, 0x66, 0x00, 0x00)

private fun isExifHeader(bytes: ByteArray, at: Int): Boolean = at >= 0 && at + EXIF_HEADER.size <= bytes.size &&
    EXIF_HEADER.indices.all { bytes[at + it] == EXIF_HEADER[it] }

/** The orientation in the TIFF block at [tiff]: its byte order, then the entries of the first image directory. */
@Suppress("ReturnCount") // One per way the TIFF block can be unreadable.
private fun tiffOrientation(bytes: ByteArray, tiff: Int): Int {
    val bigEndian = when (u16(bytes, tiff, bigEndian = true)) {
        0x4949 -> false

        // "II", little endian
        0x4D4D -> true

        // "MM", big endian
        else -> return STORED
    }
    val ifd = tiff + (u32(bytes, tiff + 4, bigEndian) ?: return STORED).toInt()
    val count = u16(bytes, ifd, bigEndian) ?: return STORED
    for (entry in 0 until count) {
        val at = ifd + 2 + entry * ENTRY_BYTES
        if (u16(bytes, at, bigEndian) != ORIENTATION_TAG) continue
        if (u16(bytes, at + 2, bigEndian) != TYPE_SHORT) return STORED
        val value = u16(bytes, at + 8, bigEndian) ?: return STORED
        return if (value in 1..8) value else STORED
    }
    return STORED
}

private fun u16(bytes: ByteArray, at: Int, bigEndian: Boolean): Int? {
    if (at < 0 || at + 2 > bytes.size) return null
    val first = bytes[at].toInt() and 0xFF
    val second = bytes[at + 1].toInt() and 0xFF
    return if (bigEndian) (first shl 8) or second else (second shl 8) or first
}

private fun u32(bytes: ByteArray, at: Int, bigEndian: Boolean): Long? {
    val high = u16(bytes, at, bigEndian) ?: return null
    val low = u16(bytes, at + 2, bigEndian) ?: return null
    return if (bigEndian) (high.toLong() shl 16) or low.toLong() else (low.toLong() shl 16) or high.toLong()
}
