/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.sync.engine.testing

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.sync.engine.Fingerprints
import io.github.danyk20.mediasync.sync.engine.IncomingFile
import io.github.danyk20.mediasync.sync.engine.IncomingTestFile
import io.github.danyk20.mediasync.sync.engine.MediaDescriptor
import io.github.danyk20.mediasync.sync.engine.MediaMeta
import io.github.danyk20.mediasync.sync.engine.MediaSink
import io.github.danyk20.mediasync.sync.engine.MediaSource
import io.github.danyk20.mediasync.sync.engine.PAIR_SECRET_BYTES
import io.github.danyk20.mediasync.sync.engine.PairedPeer
import io.github.danyk20.mediasync.sync.engine.PairingDecision
import io.github.danyk20.mediasync.sync.engine.PairingGate
import io.github.danyk20.mediasync.sync.engine.PairingRequest
import io.github.danyk20.mediasync.sync.engine.PeerRegistry
import io.github.danyk20.mediasync.sync.engine.RangeReader
import io.github.danyk20.mediasync.sync.engine.ReceivedItem
import io.github.danyk20.mediasync.sync.engine.ReceivedLedger
import io.github.danyk20.mediasync.sync.engine.SentLedger
import io.github.danyk20.mediasync.sync.engine.SourceItem
import io.github.danyk20.mediasync.sync.engine.TestFile
import io.github.danyk20.mediasync.sync.engine.TestFileHeld
import io.github.danyk20.mediasync.sync.engine.TestFileOutcome
import io.github.danyk20.mediasync.sync.engine.TestFileQueue
import io.github.danyk20.mediasync.sync.engine.TestFileStore
import kotlin.concurrent.Volatile
import kotlin.random.Random
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.toByteString
import okio.EOFException
import okio.IOException
import okio.Source

/** A photo or video held in memory. */
class FakeMedia(
    val key: String,
    val bytes: ByteArray,
    val displayName: String = "$key.jpg",
    val mimeType: String = "image/jpeg",
    val meta: MediaMeta = MediaMeta(capturedAtMillis = key.hashCode().toLong()),
    val shared: Boolean = false,
) {
    val descriptor = MediaDescriptor(Fingerprints.of(bytes), bytes.size.toLong(), mimeType, displayName, meta)
    val item = SourceItem(key, descriptor, shared)
}

class FakeMediaSource(media: List<FakeMedia> = emptyList()) : MediaSource {
    private val media = GuardedMap(media.associateBy { it.key })
    val opened = GuardedList<String>()

    fun put(item: FakeMedia) {
        media[item.key] = item
    }

    fun remove(key: String) {
        media.remove(key)
    }

    /** The keys of items the consumer confirmed, in order. */
    val confirmed = GuardedList<String>()

    override fun items(): List<SourceItem> = media.values.map { it.item }

    override fun confirmed(item: SourceItem) {
        confirmed += item.key
    }

    override fun open(item: SourceItem): Source {
        val found = media[item.key] ?: throw IOException("${item.key} no longer exists")
        opened += item.key
        return Buffer().write(found.bytes)
    }

    override fun openRanges(item: SourceItem): RangeReader {
        val bytes = media[item.key]?.bytes ?: throw IOException("${item.key} no longer exists")
        return object : RangeReader {
            override fun read(offset: Long, byteCount: Int): ByteArray {
                if (offset < 0 || offset + byteCount > bytes.size) throw EOFException("Past the end")
                return bytes.copyOfRange(offset.toInt(), offset.toInt() + byteCount)
            }

            override fun close() = Unit
        }
    }
}

class FakeSentLedger : SentLedger {
    val entries = GuardedMap<Pair<DeviceId, ByteString>, ByteString>()

    override fun sentFingerprints(consumer: DeviceId): Set<ByteString> =
        entries.keys.filter { it.first == consumer }.map { it.second }.toSet()

    override fun markSent(consumer: DeviceId, fingerprint: ByteString, contentId: ByteString) {
        entries[consumer to fingerprint] = contentId
    }
}

class FakeReceivedLedger(private val failRecords: Boolean = false) : ReceivedLedger {
    val items = GuardedList<ReceivedItem>()

    override fun contentIdOf(fingerprint: ByteString): ByteString? =
        items.firstOrNull { it.descriptor.fingerprint == fingerprint }?.contentId

    override fun record(item: ReceivedItem) {
        check(!failRecords) { "The ledger is down" }
        items += item
    }
}

/** [pairSecrets]: hands out a secret per producer, as the database does; off, the consumer gives none. */
class FakePeerRegistry(vararg paired: PairedPeer, private val pairSecrets: Boolean = false) : PeerRegistry {
    val peers = GuardedMap(paired.associateBy { it.id })

    override fun isPaired(id: DeviceId) = peers.containsKey(id)

    override fun register(peer: PairedPeer) {
        peers[peer.id] = peer
    }

    private val secrets = GuardedMap<DeviceId, ByteString>()

    override fun pairSecret(producer: DeviceId): ByteString? = if (!pairSecrets) {
        null
    } else {
        secrets.getOrPut(producer) { Random.nextBytes(PAIR_SECRET_BYTES).toByteString() }
    }
}

/** Accepts exactly one token, like the consumer's QR screen; records what was asked. */
class FakePairingGate(private val validToken: ByteString, private val userAccepts: Boolean = true) : PairingGate {
    val requests = mutableListOf<PairingRequest>()

    override fun decide(request: PairingRequest): PairingDecision {
        requests += request
        return when {
            request.token != validToken -> PairingDecision.INVALID_TOKEN
            userAccepts -> PairingDecision.ACCEPTED
            else -> PairingDecision.DECLINED
        }
    }
}

/**
 * Stores files in memory. Committed files are visible in [stored]; interrupted ones stay in [partials]
 * until resumed, like MediaStore's IS_PENDING items.
 */
class FakeMediaSink(
    var availableBytes: Long = Long.MAX_VALUE,
    /** When set, writing fails after this many bytes, like a full or broken disk. */
    var failWritesAfter: Long? = null,
) : MediaSink {
    val stored = GuardedMap<String, ByteArray>()
    val partials = GuardedMap<Pair<DeviceId, ByteString>, Buffer>()

    /** When set, committing a file throws this, like a storage bug would. */
    var failCommitWith: RuntimeException? = null

    /** Files opened and not closed yet: there should never be any once a session ended. */
    val openFiles = GuardedSet<IncomingFile>()
    private var nextLocation = 0

    override fun availableBytes() = availableBytes

    override fun partialSize(producer: DeviceId, fingerprint: ByteString): Long =
        partials[producer to fingerprint]?.size ?: 0

    override fun open(producer: DeviceId, descriptor: MediaDescriptor, offset: Long): IncomingFile {
        val key = producer to descriptor.fingerprint
        val partial = partials.getOrPut(key) { Buffer() }
        require(offset <= partial.size) { "Can't resume at $offset; only ${partial.size} bytes kept" }
        val kept = Buffer().write(partial.snapshot().substring(0, offset.toInt()))
        partials[key] = kept
        val file = object : IncomingFile {
            private var done = false

            override fun existingBytes(): Source = Buffer().write(kept.snapshot())

            override fun write(bytes: ByteArray, offset: Int, byteCount: Int) {
                val limit = failWritesAfter
                if (limit != null && kept.size + byteCount > limit) throw IOException("Disk full")
                kept.write(bytes, offset, byteCount)
            }

            override fun commit(): String {
                failCommitWith?.let { throw it }
                val location = "content://fake/${nextLocation++}/${descriptor.displayName}"
                stored[location] = kept.readByteArray()
                partials.remove(key)
                done = true
                return location
            }

            override fun discard() {
                partials.remove(key)
                done = true
            }

            override fun close() {
                // Uncommitted bytes stay in `partials` so a later session can resume.
                openFiles.remove(this)
            }
        }
        openFiles.add(file)
        return file
    }

    fun storedContents(): Set<ByteString> = stored.values.map { it.toByteString() }.toSet()
}

/** Test files (docs/PLAN.md §7, *Test file*) a receiving phone checks, in memory. */
class FakeTestFileStore(
    /** When set, writing fails after this many bytes, like a full or broken disk. */
    var failWritesAfter: Long? = null,
    var failOpen: Boolean = false,
) : TestFileStore {
    /** Every test file opened, by the order it was opened in, with what was written to it until it was deleted. */
    val files = GuardedList<Buffer>()

    /** Of [files], those deleted. */
    val deleted = GuardedSet<Int>()
    val checked = GuardedList<Pair<DeviceId, TestFileOutcome>>()

    /** Test files opened and not deleted: there should never be any once a session ended. */
    fun leftovers(): Int = files.size - deleted.size

    override fun open(): IncomingTestFile {
        if (failOpen) throw IOException("No room for a test file")
        val buffer = Buffer()
        val index = files.addIndexed(buffer)
        return object : IncomingTestFile {
            override fun write(bytes: ByteArray, offset: Int, byteCount: Int) {
                val limit = failWritesAfter
                if (limit != null && buffer.size + byteCount > limit) throw IOException("Disk full")
                buffer.write(bytes, offset, byteCount)
            }

            override fun delete() {
                deleted += index
            }

            override fun close() = Unit
        }
    }

    override fun checked(producer: DeviceId, outcome: TestFileOutcome) {
        checked += producer to outcome
    }
}

/** The test file waiting on a sending phone, and what became of it. */
class FakeTestFileQueue(@Volatile var file: TestFile? = null) : TestFileQueue {
    val checked = GuardedList<TestFileOutcome>()
    val held = GuardedList<TestFileHeld>()

    override fun waiting(): TestFile? = file

    override fun checked(file: TestFile, outcome: TestFileOutcome) {
        checked += outcome
        if (this.file == file) this.file = null
    }

    override fun held(file: TestFile, reason: TestFileHeld) {
        held += reason
    }
}
