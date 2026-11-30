/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.rememberWindowState
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce

internal const val DEFAULT_WIDTH = 1100
internal const val DEFAULT_HEIGHT = 720
internal const val MIN_WIDTH = 860
internal const val MIN_HEIGHT = 560

/** How much of the window's title bar must lie on a screen for the saved place to be used. */
private const val MIN_VISIBLE_WIDTH = 100
private const val TITLE_BAR_HEIGHT = 40

/** How long the window must stay still before its place is saved. */
private const val SAVE_DELAY_MILLIS = 500L

private const val KEY_X = "x"
private const val KEY_Y = "y"
private const val KEY_WIDTH = "width"
private const val KEY_HEIGHT = "height"

/** The window's place and size, in the same units as the window state (logical pixels). */
internal data class SavedWindow(val x: Int, val y: Int, val width: Int, val height: Int)

/** Reads and writes the window's place in a small properties file. Never throws. */
internal object WindowPlacementStore {
    /** The saved window, or null when the file is missing or unreadable; a size below the minimum is raised to it. */
    fun load(file: Path): SavedWindow? = runCatching { read(file) }.getOrNull()

    private fun read(file: Path): SavedWindow? {
        if (!Files.isRegularFile(file)) return null
        val properties = Properties()
        Files.newInputStream(file).use(properties::load)
        val values = listOf(KEY_X, KEY_Y, KEY_WIDTH, KEY_HEIGHT).map { properties.getProperty(it)?.toInt() }
        if (values.any { it == null }) return null
        val numbers = values.filterNotNull()
        val (x, y) = numbers.take(2)
        val (width, height) = numbers.drop(2)
        return SavedWindow(x, y, maxOf(width, MIN_WIDTH), maxOf(height, MIN_HEIGHT))
    }

    /** Writes [window] to [file], creating its folder; a failure is ignored (the window just opens where it does). */
    fun save(file: Path, window: SavedWindow) {
        runCatching {
            file.parent?.let(Files::createDirectories)
            val properties = Properties()
            properties.setProperty(KEY_X, window.x.toString())
            properties.setProperty(KEY_Y, window.y.toString())
            properties.setProperty(KEY_WIDTH, window.width.toString())
            properties.setProperty(KEY_HEIGHT, window.height.toString())
            Files.newOutputStream(file).use { properties.store(it, "The MediaSync window's place and size") }
        }
    }
}

/**
 * [saved] when its title bar lies on one of the [screens] (so it can be dragged back), else null: a window saved on
 * a monitor that is no longer there opens at the platform's default place instead. Its size is clamped to that screen.
 */
internal fun restorable(saved: SavedWindow?, screens: List<Rectangle>): SavedWindow? {
    saved ?: return null
    val titleBar = Rectangle(saved.x, saved.y, saved.width, TITLE_BAR_HEIGHT)
    val screen = screens.firstOrNull { screen ->
        screen.intersects(titleBar) && screen.intersection(titleBar).width >= MIN_VISIBLE_WIDTH
    } ?: return null
    // A size larger than the screen it is restored on (a monitor since unplugged, say) is cut down to that screen.
    return saved.copy(width = minOf(saved.width, screen.width), height = minOf(saved.height, screen.height))
}

/** The bounds of every screen, in logical pixels. */
internal fun currentScreens(): List<Rectangle> =
    GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { it.defaultConfiguration.bounds }

/**
 * The window's state: at [saved] (or the default size and the platform's place), and its place saved to [file] once
 * it settles. A maximized, full-screen or minimized window does not save: it keeps the last floating place.
 */
@OptIn(FlowPreview::class)
@Composable
internal fun rememberWindowPlacement(file: Path): WindowState {
    // The place and size of the last session, when its title bar is still on a screen.
    val saved = remember(file) { restorable(WindowPlacementStore.load(file), currentScreens()) }
    val windowState = rememberWindowState(
        size = DpSize((saved?.width ?: DEFAULT_WIDTH).dp, (saved?.height ?: DEFAULT_HEIGHT).dp),
        position = saved?.let { WindowPosition(it.x.dp, it.y.dp) } ?: WindowPosition.PlatformDefault,
    )
    LaunchedEffect(windowState) {
        snapshotFlow { Triple(windowState.size, windowState.position, windowState.placement) }
            .debounce(SAVE_DELAY_MILLIS)
            .collect { (size, position, placement) ->
                if (position.isSpecified && placement == WindowPlacement.Floating && !windowState.isMinimized) {
                    WindowPlacementStore.save(
                        file,
                        SavedWindow(
                            x = position.x.value.toInt(),
                            y = position.y.value.toInt(),
                            width = size.width.value.toInt(),
                            height = size.height.value.toInt(),
                        ),
                    )
                }
            }
    }
    return windowState
}
