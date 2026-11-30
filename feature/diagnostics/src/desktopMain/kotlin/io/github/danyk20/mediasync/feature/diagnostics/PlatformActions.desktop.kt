/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What *Reset MediaSync* does on a computer: the desktop app provides it (it forgets the role and the paired devices,
 * then closes); `null` where nothing provides it, and the button does nothing.
 */
val LocalResetMediaSync = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Share on a computer: the log goes to the system clipboard, where any app can paste it. */
@Composable
internal actual fun rememberLogSharer(): suspend (text: String) -> Unit = { text ->
    withContext(Dispatchers.IO) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}

/** Save on a computer: a save dialog, then the log is written to the file the user picked. */
@Composable
internal actual fun rememberLogSaver(text: suspend () -> String): () -> Unit {
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(text)
    return {
        scope.launch {
            val file = withContext(Dispatchers.IO) { askForFile() }
            if (file != null) {
                val content = current()
                withContext(Dispatchers.IO) { file.writeText(content) }
            }
        }
    }
}

@Composable
internal actual fun rememberResetMediaSync(): () -> Unit = LocalResetMediaSync.current ?: {}

/** The system's save dialog; `null` when the user cancels. Blocks until it closes: call it off the UI thread. */
private fun askForFile(): File? {
    val dialog = FileDialog(null as Frame?, "Save the diagnostic log", FileDialog.SAVE)
    try {
        dialog.file = FILE_NAME
        dialog.isVisible = true
        val name = dialog.file ?: return null
        return File(dialog.directory, name)
    } finally {
        dialog.dispose()
    }
}

private const val FILE_NAME = "mediasync-diagnostics.txt"
