/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.desktop

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The photos and videos the user dropped on the window and that are not sent yet (see [DroppedMediaSource]). */
interface DropQueue {
    /** Queues the absolute [paths] (see [expandDropped]) that are not queued yet; returns how many were new. */
    fun add(paths: Collection<Path>): Int

    /** What is queued, oldest first. Entries older than [FileDropQueue.EXPIRY_MILLIS] are forgotten first. */
    fun all(): List<Path>

    /** Takes [paths] off the queue: sent, withdrawn or gone. Paths that are not queued are ignored. */
    fun remove(paths: Collection<Path>)

    /** How many files are queued, as [all] lists them. */
    val count: StateFlow<Int>
}

/**
 * The queue in [file]: one line per entry, `<addedAtMillis><TAB><absolute path>`, so it survives a restart. Each change
 * rewrites the whole file, replacing the old one in one step, so a crash keeps the old queue. A line that does not
 * parse
 * is skipped, and a missing file is an empty queue. Dropped files wait for at most [EXPIRY_MILLIS] (a week), as the
 * Android app's shared items do.
 *
 * [now] is the clock the entries are dated by; tests pass their own.
 */
class FileDropQueue(private val file: Path, private val now: () -> Long = System::currentTimeMillis) : DropQueue {
    private val entries = LinkedHashMap<Path, Long>()
    private val _count = MutableStateFlow(0)
    override val count: StateFlow<Int> = _count.asStateFlow()

    init {
        load()
    }

    @Synchronized
    override fun add(paths: Collection<Path>): Int {
        val expired = expire()
        val addedAt = now()
        var added = 0
        for (path in paths) {
            val absolute = path.toAbsolutePath().normalize()
            // A line holds one path: a newline in the name would break the file, so such a file is not queued.
            if (absolute in entries || absolute.toString().any { it == '\n' || it == '\r' }) continue
            entries[absolute] = addedAt
            added++
        }
        if (added > 0 || expired) save()
        return added
    }

    @Synchronized
    override fun all(): List<Path> {
        if (expire()) save()
        return entries.entries.sortedBy { it.value }.map { it.key }
    }

    @Synchronized
    override fun remove(paths: Collection<Path>) {
        val removed = paths.count { entries.remove(it.toAbsolutePath().normalize()) != null }
        if (removed > 0) save()
    }

    /** Forgets the entries older than [EXPIRY_MILLIS]; whether any were forgotten. */
    private fun expire(): Boolean {
        val oldest = now() - EXPIRY_MILLIS
        return entries.values.removeIf { it < oldest }.also { if (it) _count.value = entries.size }
    }

    private fun load() {
        if (!Files.isRegularFile(file)) return
        val lines = try {
            Files.readAllLines(file, StandardCharsets.UTF_8)
        } catch (_: IOException) {
            return // Unreadable: the queue starts empty, and the next change replaces the file.
        }
        for (line in lines) {
            val (addedAt, path) = parse(line) ?: continue
            entries.putIfAbsent(path, addedAt)
        }
        _count.value = entries.size
    }

    private fun save() {
        _count.value = entries.size
        val directory = file.toAbsolutePath().parent
        Files.createDirectories(directory)
        val temporary = directory.resolve("${file.fileName}.tmp")
        Files.write(temporary, entries.map { (path, addedAt) -> "$addedAt\t$path" }, StandardCharsets.UTF_8)
        try {
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        /** A dropped file is sent within a week, or forgotten. */
        const val EXPIRY_MILLIS = 7L * 24 * 60 * 60 * 1000

        private fun parse(line: String): Pair<Long, Path>? {
            val parts = line.split('\t', limit = 2)
            if (parts.size != 2) return null
            val addedAt = parts[0].toLongOrNull() ?: return null
            return try {
                Paths.get(parts[1]).takeIf { it.isAbsolute }?.let { addedAt to it }
            } catch (_: InvalidPathException) {
                null
            }
        }
    }
}
