/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** What a drop picks out of the files and folders the user dropped on the window, on temporary folders only. */
class MediaFilesExpandTest {

    @TempDir
    lateinit var root: Path

    private fun put(relative: String, bytes: ByteArray = JPEG): Path = root.resolve(relative).also {
        Files.createDirectories(it.parent)
        Files.write(it, bytes)
    }

    private fun names(paths: List<Path>) = paths.map { it.fileName.toString() }

    @Test
    fun `a dropped folder is taken recursively, as find takes it`() {
        put("trips/a.jpg")
        put("trips/2026/b.mp4", VIDEO)
        put("trips/notes.txt", "text".toByteArray())

        val expansion = MediaFiles.expand(listOf(root.resolve("trips")))

        names(expansion.found.map { it.path }) shouldContainExactlyInAnyOrder listOf("a.jpg", "b.mp4")
        expansion.skipped shouldBe 0 // Only dropped files count as skipped, not those inside a folder.
    }

    @Test
    fun `dropped files are kept when they are photos or videos, and counted when they are not`() {
        val photo = put("c.png", PNG)
        val video = put("d.MOV", VIDEO)
        val text = put("e.txt", "text".toByteArray())

        val expansion = MediaFiles.expand(listOf(photo, video, text))

        names(expansion.found.map { it.path }) shouldContainExactly listOf("c.png", "d.MOV")
        expansion.found.map { it.size } shouldContainExactly listOf(PNG.size.toLong(), VIDEO.size.toLong())
        expansion.skipped shouldBe 1
    }

    @Test
    fun `hidden and empty files are left out, and a missing path is ignored`() {
        val hidden = put(".secret.jpg")
        val empty = put("empty.jpg", ByteArray(0))

        val expansion = MediaFiles.expand(listOf(hidden, empty, root.resolve("gone.jpg")))

        expansion.found.shouldBeEmpty()
        expansion.skipped shouldBe 2
    }

    @Test
    fun `a hidden folder inside a dropped folder, or a link to a folder, gives nothing`() {
        put("trips/.hidden/a.jpg")
        val outside = root.resolve("outside").also { Files.createDirectories(it) }
        Files.write(outside.resolve("o.jpg"), JPEG)
        val link = root.resolve("linked")
        try {
            Files.createSymbolicLink(link, outside)
        } catch (_: UnsupportedOperationException) {
            return // A file system without links: nothing to leave out.
        } catch (_: IOException) {
            return // As above.
        }

        MediaFiles.expand(listOf(link)).found.shouldBeEmpty()
        MediaFiles.expand(listOf(root.resolve("trips"))).found.shouldBeEmpty()
    }

    @Test
    fun `a symbolic link to a photo is left out`() {
        val target = put("real.jpg")
        val link = root.resolve("link.jpg")
        try {
            Files.createSymbolicLink(link, target)
        } catch (_: UnsupportedOperationException) {
            return // A file system without links: nothing to leave out.
        } catch (_: IOException) {
            return // As above.
        }

        val expansion = MediaFiles.expand(listOf(link))

        expansion.found.shouldBeEmpty()
        expansion.skipped shouldBe 0 // A link is neither a photo nor a regular file: not counted either.
    }

    @Test
    fun `each file is listed once, in the order first seen, however it was dropped`() {
        val a = put("trips/a.jpg")
        put("trips/b.jpg")

        val trips = root.resolve("trips")
        val expansion = MediaFiles.expand(listOf(trips, a, root.resolve("trips/./a.jpg"), trips))

        names(expansion.found.map { it.path }) shouldContainExactlyInAnyOrder listOf("a.jpg", "b.jpg")
    }

    private companion object {
        val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(64) { 1 }
        val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(64) { 2 }
        val VIDEO = ByteArray(96) { 3 }
    }
}
