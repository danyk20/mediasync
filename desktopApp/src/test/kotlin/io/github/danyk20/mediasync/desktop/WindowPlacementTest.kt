/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import io.kotest.matchers.shouldBe
import java.awt.Rectangle
import java.nio.file.Path
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class WindowPlacementTest {

    @TempDir
    lateinit var directory: Path

    private val file get() = directory.resolve("window.properties")

    @Test
    fun aSavedWindowLoadsAsItWasSaved() {
        val window = SavedWindow(x = 40, y = 60, width = 1200, height = 800)

        WindowPlacementStore.save(file, window)

        WindowPlacementStore.load(file) shouldBe window
    }

    @Test
    fun aMissingFileLoadsAsNothing() {
        WindowPlacementStore.load(file) shouldBe null
    }

    @Test
    fun garbageLoadsAsNothing() {
        file.toFile().writeText("x=left\ny=10\nwidth=1000\nheight=700\n")

        WindowPlacementStore.load(file) shouldBe null
    }

    @Test
    fun aSizeBelowTheMinimumIsRaisedToIt() {
        file.toFile().writeText("x=1\ny=2\nwidth=300\nheight=200\n")

        WindowPlacementStore.load(file) shouldBe SavedWindow(1, 2, MIN_WIDTH, MIN_HEIGHT)
    }

    @Test
    fun aWindowOnAScreenIsRestored() {
        val saved = SavedWindow(x = 100, y = 100, width = DEFAULT_WIDTH, height = DEFAULT_HEIGHT)

        restorable(saved, listOf(Rectangle(0, 0, 1920, 1080))) shouldBe saved
    }

    @Test
    fun aWindowOffEveryScreenIsNotRestored() {
        val saved = SavedWindow(x = 5000, y = 100, width = DEFAULT_WIDTH, height = DEFAULT_HEIGHT)

        restorable(saved, listOf(Rectangle(0, 0, 1920, 1080))) shouldBe null
        restorable(null, listOf(Rectangle(0, 0, 1920, 1080))) shouldBe null
    }

    @Test
    fun aSizeLargerThanTheScreenIsClampedToIt() {
        val saved = SavedWindow(x = 100, y = 100, width = 3000, height = 2000)

        restorable(saved, listOf(Rectangle(0, 0, 1920, 1080))) shouldBe
            SavedWindow(x = 100, y = 100, width = 1920, height = 1080)
    }

    @Test
    fun theShortcutUsesCommandOnAMacAndControlElsewhere() {
        shortcut(Key.R, mac = true) shouldBe KeyShortcut(Key.R, meta = true, ctrl = false)
        shortcut(Key.R, mac = false) shouldBe KeyShortcut(Key.R, meta = false, ctrl = true)
    }
}
