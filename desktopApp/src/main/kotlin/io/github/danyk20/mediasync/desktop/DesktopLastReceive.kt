/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import dev.zacsweers.metro.Inject
import io.github.danyk20.mediasync.sync.android.ReceivedSession
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

/** A session that received photos and videos, as kept across restarts. */
data class StoredReceive(val atMillis: Long, val received: Int, val producerName: String?)

/**
 * Keeps the receiver's last sync in `last-receive.properties` of the data folder, so the tray's status line shows it
 * after a restart, as the sending computer's last sync is shown. A file that cannot be read counts as none; one that
 * cannot be written is kept in memory until the next session writes it.
 */
@Inject
class DesktopLastReceive(paths: AppPaths) {
    private val file = paths.root.resolve(FILE)
    private val _latest = MutableStateFlow(readReceive(file))

    /** The last receiving session: from this run or from the file; `null` if there is none. */
    val latest: StateFlow<StoredReceive?> = _latest.asStateFlow()

    /** Writes each session that received photos and videos as it ends. Collect it on the IO dispatcher. */
    suspend fun keep(sessions: Flow<ReceivedSession?>) {
        sessions.filterNotNull().distinctUntilChanged().collect { session ->
            val stored = StoredReceive(session.atMillis, session.received, session.producerName)
            _latest.value = stored
            writeReceive(file, stored)
        }
    }
}

private const val FILE = "last-receive.properties"
private const val AT = "at_millis"
private const val RECEIVED = "received"
private const val PRODUCER = "producer"

/** The stored session in [file], or `null` if there is none or it cannot be read. */
internal fun readReceive(file: Path): StoredReceive? = runCatching {
    if (!Files.isRegularFile(file)) return@runCatching null
    val properties = Properties().apply { Files.newBufferedReader(file).use(::load) }
    val at = properties.getProperty(AT)?.toLongOrNull() ?: return@runCatching null
    val received = properties.getProperty(RECEIVED)?.toIntOrNull() ?: return@runCatching null
    StoredReceive(at, received, properties.getProperty(PRODUCER))
}.getOrNull()

/** Writes [stored] to [file] atomically, as the other desktop properties files are written. */
internal fun writeReceive(file: Path, stored: StoredReceive) {
    try {
        Files.createDirectories(file.parent)
        val properties = Properties().apply {
            setProperty(AT, stored.atMillis.toString())
            setProperty(RECEIVED, stored.received.toString())
            stored.producerName?.let { setProperty(PRODUCER, it) }
        }
        val temporary = Files.createTempFile(file.parent, file.fileName.toString(), ".tmp")
        try {
            Files.newBufferedWriter(temporary).use { properties.store(it, null) }
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temporary)
        }
    } catch (_: IOException) {
        // Kept in memory until the next session writes the file again.
    }
}
