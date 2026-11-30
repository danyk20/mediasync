/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import io.github.danyk20.mediasync.core.model.SendRange
import io.github.danyk20.mediasync.sync.engine.SourceItem
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Dropped photos and videos as a source: queued, sent once, and taken off the queue when they are sent. */
class DroppedMediaSourceTest {

    @TempDir
    lateinit var root: Path

    private val longAgo = Instant.parse("2026-02-02T08:00:00Z")
    private var chosen: Set<Path> = emptySet()
    private var range = SendRange.Everything
    private var clock = 0L
    private val queue by lazy { FileDropQueue(root.resolve("dropped.txt")) { clock } }
    private val folders by lazy {
        FolderMediaSource(
            folders = { chosen },
            range = { range },
            zone = { ZoneOffset.UTC },
            clock = { Instant.parse("2026-11-22T12:00:00Z").toEpochMilli() },
            settleMillis = 5_000,
        )
    }
    private val source by lazy { DroppedMediaSource(queue, folders, zone = { ZoneOffset.UTC }) }

    private fun put(relative: String, fill: Int, folder: Path = root): Path = folder.resolve(relative).also {
        Files.createDirectories(it.parent)
        Files.write(it, JPEG + ByteArray(FILL_BYTES) { fill.toByte() })
        Files.setLastModifiedTime(it, FileTime.from(longAgo))
    }

    private fun drop(vararg paths: Path) = queue.add(paths.toList())

    private fun names(items: List<SourceItem>) = items.map { it.descriptor.displayName }

    @Test
    fun `dropped items are shared, including a file outside the range`() {
        val photo = put("trips/a.jpg", fill = 1)
        drop(photo)
        range = SendRange(from = LocalDate(2026, 3, 1), until = LocalDate(2026, 3, 2)) // Not the photo's day.

        val items = source.items()

        names(items) shouldContainExactly listOf("a.jpg")
        items.single().shared shouldBe true
        items.single().key shouldBe photo.toString()
    }

    @Test
    fun `dropped items come first, then the chosen folders, each file once`() {
        val dropped = put("drop/b.jpg", fill = 2)
        put("chosen/a.jpg", fill = 1)
        val both = put("chosen/c.jpg", fill = 3)
        chosen = setOf(root.resolve("chosen"))
        drop(dropped, both)

        val items = source.items()

        names(items) shouldContainExactly listOf("b.jpg", "c.jpg", "a.jpg")
        items.map { it.shared } shouldContainExactly listOf(true, true, false)
        items.count { it.key == both.toString() } shouldBe 1
    }

    @Test
    fun `a file that is gone, or no longer a photo or video, leaves the queue`() {
        val gone = put("gone.jpg", fill = 1)
        val text = root.resolve("notes.txt").also { Files.write(it, "hello".toByteArray()) }
        val kept = put("kept.jpg", fill = 2)
        drop(gone, text, kept)
        Files.delete(gone)

        names(source.items()) shouldContainExactly listOf("kept.jpg")
        queue.all() shouldContainExactly listOf(kept)
    }

    @Test
    fun `confirmed and withdrawn files leave the queue`() {
        val sent = put("sent.jpg", fill = 1)
        val left = put("left.jpg", fill = 2)
        drop(sent, left)
        val items = source.items().associateBy { it.descriptor.displayName }

        source.confirmed(items.getValue("sent.jpg"))
        source.withdrawn(items.getValue("left.jpg"))

        queue.all().shouldBeEmpty()
        source.items().shouldBeEmpty()
    }

    @Test
    fun `forgetSent takes off the files the consumer already has, by fingerprint`() {
        val have = put("have.jpg", fill = 1)
        val new = put("new.jpg", fill = 2)
        drop(have, new)
        val haveItem = source.items().single { it.descriptor.displayName == "have.jpg" }

        source.forgetSent(setOf(haveItem.descriptor.fingerprint)) shouldBe 1

        queue.all() shouldContainExactly listOf(new)
    }

    @Test
    fun `a queued path that is no longer a file leaves the queue`() {
        val folder = root.resolve("dir.jpg").also { Files.createDirectories(it) }
        drop(folder)

        source.items().shouldBeEmpty()
        queue.all().shouldBeEmpty()
    }

    private companion object {
        val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        const val FILL_BYTES = 300
    }
}
