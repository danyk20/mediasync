/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.database

import io.github.danyk20.mediasync.core.model.DeviceId
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.sync.android.ConsumerFacts
import io.github.danyk20.mediasync.sync.engine.PAIR_SECRET_BYTES
import io.github.danyk20.mediasync.sync.engine.PairedPeer
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem

/** The ledgers and the peer store on the Simulator: the same rules as the JVM tests, on the bundled SQLite. */
class LedgersIosTest {

    private fun id(digit: Char) = DeviceId(digit.toString().repeat(64))

    private fun fingerprint(index: Int): ByteString = "fp-$index".encodeUtf8()

    /** Runs [block] on a database in a fresh folder, and closes it afterwards. */
    private fun withDatabase(block: suspend (MediaSyncDatabase) -> Unit) = runTest {
        val directory = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "mediasync-ledgers-${Random.nextLong()}"
        FileSystem.SYSTEM.createDirectories(directory)
        val database = iosDatabase(directory.toString())
        try {
            block(database)
        } finally {
            database.close()
        }
    }

    @Test
    fun registeredPeerIsTheConsumer() = withDatabase { database ->
        val store = PeerStore(database.peerDao())

        store.register(PairedPeer(id('a'), "iPhone", DeviceRole.CONSUMER), address = "192.168.1.20:47420")

        store.isPaired(id('a')) shouldBe true
        store.consumer()?.name shouldBe "iPhone"
        store.consumer()?.lastAddress shouldBe "192.168.1.20:47420"
    }

    @Test
    fun recordConsumerKeepsWhatItsFactsLeaveNull() = withDatabase { database ->
        val store = PeerStore(database.peerDao())
        store.register(PairedPeer(id('a'), "iPhone", DeviceRole.CONSUMER), address = "192.168.1.20:47420")

        store.recordConsumer(id('a'), ConsumerFacts(address = null, rendezvousUrl = "https://example.invalid"))

        store.consumer()?.lastAddress shouldBe "192.168.1.20:47420"
        store.consumer()?.rendezvousUrl shouldBe "https://example.invalid"
        store.consumer()?.name shouldBe "iPhone"
    }

    @Test
    fun pairSecretIsStableAndOnlyForPairedDevices() = withDatabase { database ->
        val store = PeerStore(database.peerDao())
        store.register(PairedPeer(id('b'), "Mac", DeviceRole.PRODUCER))

        val first = store.pairSecret(id('b'))
        first?.size shouldBe PAIR_SECRET_BYTES
        store.pairSecret(id('b')) shouldBe first
        store.pairSecret(id('c')) shouldBe null
    }

    @Test
    fun keepOnlyConsumerForgetsTheOtherConsumer() = withDatabase { database ->
        val store = PeerStore(database.peerDao())
        store.register(PairedPeer(id('a'), "Old", DeviceRole.CONSUMER))
        store.register(PairedPeer(id('b'), "New", DeviceRole.CONSUMER))

        store.keepOnlyConsumer(id('b'))

        store.isPaired(id('a')) shouldBe false
        store.consumer()?.name shouldBe "New"
    }

    @Test
    fun sentLedgerRemembersMarkedFingerprints() = withDatabase { database ->
        val ledger = RoomSentLedger(database.sentItemDao())

        ledger.markSent(id('a'), fingerprint(1), contentId = fingerprint(2))

        ledger.sentFingerprints(id('a')) shouldContain fingerprint(1)
        ledger.sentFingerprints(id('b')).shouldBeEmpty()
    }

    @Test
    fun leftOutStoreAddsAndRemovesInChunks() = withDatabase { database ->
        val store = LeftOutStore(database.leftOutItemDao())
        val many = (1..1200).map(::fingerprint)

        store.add(many)
        store.fingerprints() shouldBe many.toSet()

        store.remove(many)
        store.fingerprints().shouldBeEmpty()
    }

    @Test
    fun leftOutStoreRemovesOnlyTheGivenFingerprints() = withDatabase { database ->
        val store = LeftOutStore(database.leftOutItemDao())
        store.add(listOf(fingerprint(1), fingerprint(2)))

        store.remove(listOf(fingerprint(1)))

        store.fingerprints() shouldBe setOf(fingerprint(2))
    }
}
