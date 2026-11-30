/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.pairing

import io.kotest.matchers.shouldBe
import org.junit.Test

// Fixture numbers, as in QrCodesTest.
@Suppress("FunctionNaming", "MagicNumber")
class QrTextTest {
    private val sample = "mediasync://pair?v=1&id=abc&t=AAAA&a=192.168.1.2:47420&n=Laptop"

    @Test
    fun everyRowHasTheSameWidth() {
        val rows = qrAsText(sample).lines().dropLast(1)
        rows.map { it.length }.distinct().size shouldBe 1
    }

    @Test
    fun aCodeTakesHalfTheRowsAsItsModuleHeight() {
        val rows = qrAsText(sample).lines().dropLast(1)
        // A pairing link needs a version 3 or larger code: at least 29 modules, plus the quiet zone.
        (rows.size >= 16) shouldBe true
    }

    @Test
    fun theSameTextDrawsTheSameCode() {
        qrAsText(sample) shouldBe qrAsText(sample)
    }

    @Test
    fun onlyBlockCharactersAndSpaces() {
        val text = qrAsText(sample).replace("\n", "")
        text.all { it == ' ' || it == '█' || it == '▀' || it == '▄' } shouldBe true
    }
}
