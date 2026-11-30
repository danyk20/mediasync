/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** The drop queue, kept in a file in a temporary folder. */
class FileDropQueueTest {

    @TempDir
    lateinit var directory: Path

    private var clock = 1_000L
    private val file: Path get() = directory.resolve("dropped.txt")
    private fun queue() = FileDropQueue(file) { clock }

    private fun photo(name: String): Path = directory.resolve("photos/$name").also {
        Files.createDirectories(it.parent)
        Files.write(it, byteArrayOf(1))
    }

    @Test
    fun `the queue survives a restart, oldest first`() {
        val a = photo("a.jpg")
        val b = photo("b.jpg")
        clock = 1_000L
        queue().add(listOf(b))
        clock = 2_000L
        queue().add(listOf(a))

        queue().all() shouldContainExactly listOf(b, a)
        queue().count.value shouldBe 2
    }

    @Test
    fun `add returns only the paths that were not queued yet`() {
        val a = photo("a.jpg")
        val b = photo("b.jpg")
        val c = photo("c.jpg")
        val queue = queue()

        queue.add(listOf(a, b)) shouldBe 2
        queue.add(listOf(b, c)) shouldBe 1
        queue.add(listOf(a)) shouldBe 0
        queue.all() shouldContainExactly listOf(a, b, c)
        queue.count.value shouldBe 3
    }

    @Test
    fun `entries older than seven days are forgotten`() {
        val old = photo("old.jpg")
        val fresh = photo("fresh.jpg")
        clock = 0L
        queue().add(listOf(old))
        clock = FileDropQueue.EXPIRY_MILLIS - 1
        queue().add(listOf(fresh))

        clock = FileDropQueue.EXPIRY_MILLIS + 1 // Old by now, fresh not yet.
        val queue = queue()
        queue.all() shouldContainExactly listOf(fresh)
        queue.count.value shouldBe 1

        clock = 2 * FileDropQueue.EXPIRY_MILLIS + 1 // Fresh is old too.
        queue().all().shouldBeEmpty()
    }

    @Test
    fun `a corrupt line is skipped and the rest is kept`() {
        val a = photo("a.jpg")
        Files.write(
            file,
            listOf(
                "not a line at all",
                "12\trelative/path.jpg",
                "abc\t${a.toAbsolutePath()}",
                "2000\t${a.toAbsolutePath()}",
                "",
            ),
        )

        queue().all() shouldContainExactly listOf(a)
    }

    @Test
    fun `a missing file is an empty queue, and removing paths persists`() {
        val a = photo("a.jpg")
        val b = photo("b.jpg")
        queue().all().shouldBeEmpty()

        val queue = queue()
        queue.add(listOf(a, b))
        queue.remove(listOf(a, photo("never-queued.jpg")))

        queue().all() shouldContainExactly listOf(b)
        queue().count.value shouldBe 1
    }

    @Test
    fun `nothing is written when nothing changes`() {
        val a = photo("a.jpg")
        queue().add(listOf(a))
        val written = Files.getLastModifiedTime(file)

        clock += 1
        queue().add(listOf(a))
        queue().remove(listOf(photo("other.jpg")))

        Files.getLastModifiedTime(file) shouldBe written
    }
}
