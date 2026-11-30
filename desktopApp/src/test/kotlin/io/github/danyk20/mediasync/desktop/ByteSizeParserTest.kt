/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// Fixture sizes, as the test file sizes are written.
@Suppress("MagicNumber")
class ByteSizeParserTest {
    @Test
    fun aBareNumberIsMegabytes() {
        ByteSizeParser.parse("10") shouldBe 10L * MIB
    }

    @Test
    fun unitsAreBinaryAndCaseInsensitive() {
        ByteSizeParser.parse("1k") shouldBe 1024L
        ByteSizeParser.parse("5M") shouldBe 5L * MIB
        ByteSizeParser.parse("100mb") shouldBe 100L * MIB
        ByteSizeParser.parse("1G") shouldBe GIB
        ByteSizeParser.parse("2GB") shouldBe 2L * GIB
    }

    @Test
    fun fractionsWork() {
        ByteSizeParser.parse("0.5g") shouldBe GIB / 2
    }

    @Test
    fun zeroNegativeAndWordsAreNoSize() {
        ByteSizeParser.parse("0").shouldBeNull()
        ByteSizeParser.parse("-5").shouldBeNull()
        ByteSizeParser.parse("abc").shouldBeNull()
        ByteSizeParser.parse("").shouldBeNull()
        ByteSizeParser.parse("10 tons").shouldBeNull()
    }

    private companion object {
        const val MIB = 1024L * 1024
        const val GIB = MIB * 1024
    }
}
