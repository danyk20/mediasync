/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.engine.Fingerprints
import io.kotest.assertions.throwables.shouldThrow
import kotlin.random.Random
import kotlin.test.Test

class HeadTailSamplerTest {
    private val sample = Fingerprints.SAMPLE_BYTES
    private val mib = 1024 * 1024

    @Test
    fun aSamplerGivesTheFingerprintOfTheWholeFileForAnySizeAndChunking() {
        val sizes = listOf(0, 1, sample * 2, sample * 2 + 1, 5 * mib)
        val chunkSizes = listOf(1, 7, 64 * 1024, mib)
        for (size in sizes) {
            val bytes = Random(size.toLong()).nextBytes(size)
            for (chunk in chunkSizes) {
                // One byte at a time over 5 MiB is 5 million calls: keep that case to the small files.
                if (chunk == 1 && size > sample * 2 + 1) continue
                val sampler = HeadTailSampler()
                var offset = 0
                while (offset < size) {
                    val n = minOf(chunk, size - offset)
                    sampler.accept(bytes.copyOfRange(offset, offset + n), n)
                    offset += n
                }
                val fingerprint = Fingerprints.of(sampler.total, sampler.reader())

                check(sampler.total == size.toLong()) { "size $size chunk $chunk: counted ${sampler.total}" }
                check(fingerprint == Fingerprints.of(bytes)) { "size $size chunk $chunk: fingerprint differs" }
            }
        }
    }

    @Test
    fun aSamplerRefusesABytePositionItDidNotKeep() {
        val sampler = HeadTailSampler()
        val bytes = Random(1).nextBytes(5 * mib)
        sampler.accept(bytes, bytes.size)

        shouldThrow<IllegalArgumentException> { sampler.reader().read(sample.toLong(), 1) }
    }
}
