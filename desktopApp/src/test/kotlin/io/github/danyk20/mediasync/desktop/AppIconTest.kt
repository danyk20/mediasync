/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.ui.graphics.painter.Painter
import io.kotest.matchers.booleans.shouldBeTrue
import org.junit.jupiter.api.Test

class AppIconTest {
    @Test
    fun iconResourceIsBundled() {
        (Painter::class.java.getResource("/icon.png") != null).shouldBeTrue()
    }

    @Test
    fun appIconHasASize() {
        (AppIcon.intrinsicSize.width > 0f).shouldBeTrue()
    }
}
