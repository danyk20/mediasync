/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.desktop.generated.resources.Res
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_folder_picker_title
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.swing.JFileChooser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

/** Lets the user pick a folder; a seam so tests choose without a dialog. */
fun interface FolderPicker {
    /**
     * The folder the user chose, starting from [current], or `null` if they cancelled. [title] is the dialog's title,
     * already in the computer's language.
     */
    suspend fun pick(current: Path?, title: String): Path?
}

/** The folder dialog's title in the computer's language. */
internal suspend fun folderPickerTitle(): String = getString(Res.string.desktop_folder_picker_title)

/**
 * The system's folder dialog: AWT's native one on macOS (the only one that looks right there, switched to folders
 * by `apple.awt.fileDialogForDirectories`), Swing's `JFileChooser` elsewhere. Neither runs on the Compose thread.
 */
class AwtFolderPicker : FolderPicker {
    override suspend fun pick(current: Path?, title: String): Path? {
        val chosen = if (isMac()) {
            withContext(Dispatchers.IO) { pickWithFileDialog(current, title) }
        } else {
            withContext(Dispatchers.Swing) { pickWithChooser(current, title) }
        }
        return chosen?.takeIf { Files.isDirectory(it) }
    }

    private fun isMac() = System.getProperty("os.name").orEmpty().lowercase().let { "mac" in it || "darwin" in it }

    private fun pickWithFileDialog(current: Path?, title: String): Path? {
        System.setProperty(DIRECTORIES_PROPERTY, "true")
        try {
            val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
            current?.parent?.let { dialog.directory = it.toString() }
            dialog.isVisible = true
            val file = dialog.file ?: return null
            return Paths.get(dialog.directory.orEmpty(), file)
        } finally {
            System.clearProperty(DIRECTORIES_PROPERTY)
        }
    }

    private fun pickWithChooser(current: Path?, title: String): Path? {
        val chooser = JFileChooser(current?.toFile()).apply {
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            dialogTitle = title
        }
        return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.toPath() else null
    }

    private companion object {
        const val DIRECTORIES_PROPERTY = "apple.awt.fileDialogForDirectories"
    }
}
