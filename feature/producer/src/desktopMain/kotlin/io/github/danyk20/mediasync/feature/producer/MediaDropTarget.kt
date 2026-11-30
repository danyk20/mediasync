/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.producer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.danyk20.mediasync.feature.producer.generated.resources.Res
import io.github.danyk20.mediasync.feature.producer.generated.resources.drop_hint_body
import io.github.danyk20.mediasync.feature.producer.generated.resources.drop_hint_title
import io.github.danyk20.mediasync.feature.producer.generated.resources.drop_not_paired
import io.github.danyk20.mediasync.feature.producer.generated.resources.drop_nothing
import io.github.danyk20.mediasync.feature.producer.generated.resources.drop_queued
import io.github.danyk20.mediasync.feature.producer.generated.resources.drop_skipped
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.io.IOException
import java.nio.file.Path
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** How long a banner stays. */
private const val BANNER_MILLIS = 4_000L

/**
 * Takes the files dropped on the window while [enabled]: they are handed to [onDrop] as paths, and a dashed frame shows
 * while files are dragged over. [results] are shown as a banner for a few seconds. Other drops (text, links) are not
 * taken, so the cursor shows that they can't go here.
 */
@OptIn(ExperimentalComposeUiApi::class) // awtTransferable: the desktop's drag data, stable in practice.
@Composable
fun MediaDropTarget(
    enabled: Boolean,
    results: Flow<DropBanner>,
    onDrop: (List<Path>) -> Unit,
    content: @Composable () -> Unit,
) {
    var hovering by remember { mutableStateOf(false) }
    val currentOnDrop by rememberUpdatedState(onDrop)
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                hovering = true
            }

            override fun onExited(event: DragAndDropEvent) {
                hovering = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                hovering = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                hovering = false
                val paths = filesOf(event.awtTransferable)
                if (paths.isEmpty()) return false
                currentOnDrop(paths)
                return true
            }
        }
    }
    var banner by remember { mutableStateOf<ShownBanner?>(null) }
    LaunchedEffect(results) {
        results.collect { banner = ShownBanner(it) }
    }
    LaunchedEffect(banner) {
        if (banner != null) {
            delay(BANNER_MILLIS)
            banner = null
        }
    }

    Box(
        Modifier.fillMaxSize().dragAndDropTarget(
            shouldStartDragAndDrop = { event ->
                enabled && event.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)
            },
            target = target,
        ),
    ) {
        content()
        if (hovering && enabled) DropFrame()
        banner?.let { Banner(it.result, Modifier.align(Alignment.BottomCenter)) }
    }
}

/** A banner as shown: a new one each time, so that it is shown for its own time. */
private class ShownBanner(val result: DropBanner)

/**
 * The files in a drop, as paths. A drop of anything else (text, a link, an image from a browser) holds none, and so
 * does a drop whose files cannot be read.
 */
fun filesOf(transferable: Transferable): List<Path> {
    if (!transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return emptyList()
    return try {
        val files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>
        files.orEmpty().filterIsInstance<File>().map { it.toPath() }
    } catch (_: UnsupportedFlavorException) {
        emptyList()
    } catch (_: IOException) {
        emptyList()
    }
}

@Composable
private fun DropFrame() {
    val color = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = FRAME_SCRIM))) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = FRAME_INSET.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(inset, inset),
                size = Size(size.width - 2 * inset, size.height - 2 * inset),
                cornerRadius = CornerRadius(FRAME_RADIUS.toPx()),
                style = Stroke(
                    width = FRAME_STROKE.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(24f, 12f)),
                ),
            )
        }
        Column(Modifier.align(Alignment.Center).padding(horizontal = 32.dp)) {
            Text(
                stringResource(Res.string.drop_hint_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(Res.string.drop_hint_body),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Banner(result: DropBanner, modifier: Modifier) {
    Surface(
        modifier = modifier.padding(24.dp),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            when (result) {
                is DropBanner.Queued -> {
                    Text(pluralStringResource(Res.plurals.drop_queued, result.count, result.count))
                    if (result.skipped > 0) {
                        Text(
                            pluralStringResource(Res.plurals.drop_skipped, result.skipped, result.skipped),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                DropBanner.NothingToSend -> Text(stringResource(Res.string.drop_nothing))

                DropBanner.NotPaired -> Text(stringResource(Res.string.drop_not_paired))
            }
        }
    }
}

private const val FRAME_SCRIM = 0.6f
private val FRAME_INSET = 16.dp
private val FRAME_RADIUS = 16.dp
private val FRAME_STROKE = 2.dp
