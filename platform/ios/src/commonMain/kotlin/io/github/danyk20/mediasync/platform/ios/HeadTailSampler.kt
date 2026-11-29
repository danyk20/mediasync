/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.engine.ByteRangeReader
import io.github.danyk20.mediasync.sync.engine.Fingerprints

/**
 * Keeps what [Fingerprints] reads of a file while the file streams past once: its first and last
 * [Fingerprints.SAMPLE_BYTES] and its total length. [reader] then gives the same fingerprint as the whole file would,
 * without holding the file. The last bytes live in a ring: the byte at position p is at index p % SAMPLE.
 */
internal class HeadTailSampler {
    private val head = ByteArray(Fingerprints.SAMPLE_BYTES)
    private val tail = ByteArray(Fingerprints.SAMPLE_BYTES)

    /** The bytes accepted so far. */
    var total: Long = 0L
        private set

    /** Takes the first [byteCount] bytes of [bytes], the next part of the file. */
    fun accept(bytes: ByteArray, byteCount: Int) {
        for (i in 0 until byteCount) {
            val position = total + i
            if (position < Fingerprints.SAMPLE_BYTES) head[position.toInt()] = bytes[i]
            tail[(position % Fingerprints.SAMPLE_BYTES).toInt()] = bytes[i]
        }
        total += byteCount
    }

    /** Reads the kept bytes. Only the first and the last sample are kept, so any other position throws. */
    fun reader(): ByteRangeReader = ByteRangeReader { offset, byteCount ->
        ByteArray(byteCount) { i -> byteAt(offset + i) }
    }

    private fun byteAt(position: Long): Byte {
        val headLength = minOf(total, Fingerprints.SAMPLE_BYTES.toLong())
        val tailStart = total - headLength
        return when (position) {
            in 0L until headLength -> head[position.toInt()]
            in tailStart until total -> tail[(position % Fingerprints.SAMPLE_BYTES).toInt()]
            else -> throw IllegalArgumentException("Byte $position was not kept by the sampler")
        }
    }
}
