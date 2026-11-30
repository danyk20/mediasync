/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.github.danyk20.mediasync.feature.producer.filesOf
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.nio.file.Paths
import org.junit.jupiter.api.Test

/** What a drop on the window is read as: the files it holds, and nothing for any other drop. */
class MediaDropTargetTest {

    /** A drop with the given [flavors] and [data], as the desktop's drag-and-drop hands it over. */
    private class FakeTransferable(private val flavors: Array<DataFlavor>, private val data: Any) : Transferable {
        override fun getTransferDataFlavors(): Array<DataFlavor> = flavors

        override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavors.contains(flavor)

        override fun getTransferData(flavor: DataFlavor): Any {
            if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
            return data
        }
    }

    @Test
    fun `the files of a drop are its paths`() {
        val drop = FakeTransferable(
            arrayOf(DataFlavor.javaFileListFlavor),
            listOf(File("/photos/a.jpg"), File("/photos/trip")),
        )

        filesOf(drop) shouldContainExactly listOf(Paths.get("/photos/a.jpg"), Paths.get("/photos/trip"))
    }

    @Test
    fun `a drop with no file list holds no files`() {
        val text = FakeTransferable(arrayOf(DataFlavor.stringFlavor), "https://example.com/photo.jpg")

        filesOf(text).shouldBeEmpty()
    }

    @Test
    fun `a file list of something else than files holds no files`() {
        val odd = FakeTransferable(arrayOf(DataFlavor.javaFileListFlavor), listOf("not a file"))

        filesOf(odd).shouldBeEmpty()
    }
}
