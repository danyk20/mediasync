/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.engine.Fingerprints
import io.github.danyk20.mediasync.sync.engine.MediaDescriptor
import io.github.danyk20.mediasync.sync.engine.MediaMeta
import io.github.danyk20.mediasync.sync.engine.SourceItem
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.IOException
import okio.buffer
import okio.use

class PhotoKitMediaSourceTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "photokit-test-${Random.nextLong()}"
    private val exports = root / "exports"
    private val gateway = FakePhotoGateway()
    private val dao = FakeFingerprintDao()
    private val shared = SharedAssets(MemoryKeyValueStore())

    /** The query the source reads at each listing; a test changes it to see the next listing follow. */
    private var query = PhotoQuery.Everything
    private val source = PhotoKitMediaSource(gateway, dao, exports, fileSystem, query = { query }, shared = shared)

    @AfterTest
    fun removeTheExports() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    @Test
    fun aLibraryWithoutAccessListsNothingAndThrows() {
        gateway.access = PhotoAccess.DENIED

        shouldThrow<PhotoAccessDenied> { source.items() }
    }

    @Test
    fun aLibraryNotYetAskedForThrowsToo() {
        gateway.access = PhotoAccess.NOT_DETERMINED

        shouldThrow<PhotoAccessDenied> { source.items() }
    }

    @Test
    fun limitedAccessListsTheChosenPhotos() {
        gateway.access = PhotoAccess.LIMITED
        addPhoto("a", bytes(1_000))

        source.items().map { it.key } shouldBe listOf("a")
    }

    @Test
    fun anItemCarriesTheFingerprintSizeAndDetailsOfTheOriginal() {
        val bytes = bytes(3 * 1024 * 1024)
        addPhoto("a", bytes)

        source.items().single() shouldBe SourceItem(
            key = "a",
            descriptor = MediaDescriptor(
                fingerprint = Fingerprints.of(bytes),
                size = bytes.size.toLong(),
                mimeType = "image/jpeg",
                displayName = "a.jpg",
                meta = MediaMeta(
                    capturedAtMillis = 500_000L,
                    utcOffsetMinutes = 120,
                    album = "Holiday",
                    favorite = false,
                    modifiedAtMillis = 1_000L,
                ),
            ),
        )
    }

    @Test
    fun anICloudOnlyOriginalIsSkippedAndCounted() {
        addPhoto("local", bytes(1_000))
        gateway.assets += localPhoto("cloud", bytes(1_000), availableLocally = false)

        source.items().map { it.key } shouldBe listOf("local")
        source.skippedInCloud shouldBe 1
    }

    @Test
    fun aFingerprintIsReadOnlyOnceWhileTheFileIsUnchanged() {
        addPhoto("a", bytes(1_000_000))

        source.items()
        source.items()

        gateway.streams shouldBe 1
    }

    @Test
    fun aChangedModificationTimeReadsTheFileAgain() {
        addPhoto("a", bytes(1_000_000))
        source.items()

        gateway.assets[0] = gateway.assets[0].copy(modifiedAtMillis = 2_000L)
        source.items()

        gateway.streams shouldBe 2
    }

    @Test
    fun aFingerprintSurvivesARestartOfTheSource() {
        addPhoto("a", bytes(1_000_000))
        source.items()

        PhotoKitMediaSource(gateway, dao, exports, fileSystem, shared = shared).items()

        gateway.streams shouldBe 1
    }

    @Test
    fun openReturnsTheExactBytes() {
        val bytes = bytes(700_000)
        addPhoto("a", bytes)
        val item = source.items().single()

        val received = source.open(item).buffer().use { it.readByteArray() }

        received shouldBe bytes
    }

    @Test
    fun openRangesReadsFromAnyOffsetUpToTheEnd() {
        val bytes = bytes(10_000)
        addPhoto("a", bytes)
        val item = source.items().single()

        source.openRanges(item).use { reader ->
            reader.read(0, 10) shouldBe bytes.copyOfRange(0, 10)
            reader.read(9_990, 10) shouldBe bytes.copyOfRange(9_990, 10_000)
        }
    }

    @Test
    fun confirmedDeletesTheCopyAndOpenCopiesItAgain() {
        addPhoto("a", bytes(5_000))
        val item = source.items().single()
        source.open(item).use { }

        source.confirmed(item)

        fileSystem.exists(exportOf("a")) shouldBe false
        source.open(item).use { }
        gateway.exports shouldBe 2
    }

    @Test
    fun withdrawnDeletesTheCopyToo() {
        addPhoto("a", bytes(5_000))
        val item = source.items().single()
        source.open(item).use { }

        source.withdrawn(item)

        fileSystem.exists(exportOf("a")) shouldBe false
    }

    @Test
    fun aCopyIsNotMadeAgainWhileItIsThere() {
        addPhoto("a", bytes(5_000))
        val item = source.items().single()

        source.open(item).use { }
        source.open(item).use { }

        gateway.exports shouldBe 1
    }

    @Test
    fun aCutShortCopyIsNeverServedAndLeavesNoPartFile() {
        addPhoto("a", bytes(5_000))
        val item = source.items().single()
        gateway.failExports = true

        shouldThrow<IOException> { source.open(item) }

        fileSystem.exists(exportOf("a")) shouldBe false
        fileSystem.list(exports) shouldBe emptyList()
    }

    @Test
    fun aCopyOfAPhotoEditedSinceItWasListedIsRefused() {
        addPhoto("a", bytes(5_000))
        val item = source.items().single()
        gateway.contents["a"] = bytes(6_000)

        shouldThrow<IOException> { source.open(item) }
    }

    @Test
    fun staleExportsKeepsOnlyTheListedOnes() {
        addPhoto("keep", bytes(100))
        addPhoto("old", bytes(100))
        source.open(source.items().first { it.key == "keep" }).use { }
        source.open(source.items().first { it.key == "old" }).use { }

        source.staleExports(setOf("keep"))

        fileSystem.exists(exportOf("keep")) shouldBe true
        fileSystem.exists(exportOf("old")) shouldBe false
    }

    @Test
    fun aDefaultQueryListsEveryPhoto() {
        addPhoto("a", bytes(1_000))
        addPhoto("shot", bytes(1_000), screenshot = true)

        source.items().map { it.key } shouldBe listOf("a", "shot")
    }

    @Test
    fun excludeScreenshotsDropsTheScreenshots() {
        addPhoto("a", bytes(1_000))
        addPhoto("shot", bytes(1_000), screenshot = true)
        query = PhotoQuery(excludeScreenshots = true)

        source.items().map { it.key } shouldBe listOf("a")
    }

    @Test
    fun chosenAlbumsListOnlyTheirMembers() {
        addPhoto("a", bytes(1_000), albumIds = setOf("album1"))
        addPhoto("b", bytes(1_000), albumIds = setOf("album2"))
        addPhoto("none", bytes(1_000))
        query = PhotoQuery(albumIds = setOf("album1"))

        source.items().map { it.key } shouldBe listOf("a")
    }

    @Test
    fun anEmptyAlbumChoiceListsNothing() {
        addPhoto("a", bytes(1_000), albumIds = setOf("album1"))
        query = PhotoQuery(albumIds = emptySet())

        source.items() shouldBe emptyList()
    }

    @Test
    fun aRangeKeepsThePhotosTakenInIt() {
        addPhoto("before", bytes(1_000), createdAtMillis = 999L)
        addPhoto("from", bytes(1_000), createdAtMillis = 1_000L)
        addPhoto("inside", bytes(1_000), createdAtMillis = 2_999L)
        addPhoto("until", bytes(1_000), createdAtMillis = 3_000L)
        addPhoto("undated", bytes(1_000), createdAtMillis = null)
        query = PhotoQuery(fromMillis = 1_000L, untilMillis = 3_000L)

        source.items().map { it.key } shouldBe listOf("from", "inside")
    }

    @Test
    fun aPhotoLeftOutIsNeverFingerprinted() {
        addPhoto("shot", bytes(1_000_000), screenshot = true)
        query = PhotoQuery(excludeScreenshots = true)

        source.items()

        gateway.streams shouldBe 0
        dao.rows.containsKey(PhotoKey.of("shot")) shouldBe false
    }

    @Test
    fun aChangedQueryTakesEffectAtTheNextListing() {
        addPhoto("a", bytes(1_000))
        addPhoto("shot", bytes(1_000), screenshot = true)
        source.items().size shouldBe 2

        query = PhotoQuery(excludeScreenshots = true)

        source.items().map { it.key } shouldBe listOf("a")
    }

    @Test
    fun queuedPhotosAreListedFirstAndMarkedShared() {
        addPhoto("a", bytes(1_000))
        addPhoto("q", bytes(1_000))
        shared.add(listOf("q"))

        source.items().map { it.key to it.shared } shouldBe listOf("q" to true, "a" to false)
    }

    @Test
    fun queuedPhotosBypassTheFilters() {
        addPhoto("q", bytes(1_000), albumIds = setOf("album1"), screenshot = true, createdAtMillis = 999L)
        shared.add(listOf("q"))
        query = PhotoQuery(
            albumIds = setOf("other"),
            excludeScreenshots = true,
            fromMillis = 1_000L,
            untilMillis = 2_000L,
        )

        source.items().map { it.key } shouldBe listOf("q")
    }

    @Test
    fun aPhotoSentLeavesTheQueue() {
        addPhoto("q", bytes(1_000))
        shared.add(listOf("q"))
        val item = source.items().single()

        source.confirmed(item)

        shared.all() shouldBe emptyList()
        source.items().single().shared shouldBe false
    }

    @Test
    fun aPhotoWithdrawnLeavesTheQueue() {
        addPhoto("q", bytes(1_000))
        shared.add(listOf("q"))
        val item = source.items().single()

        source.withdrawn(item)

        shared.all() shouldBe emptyList()
    }

    @Test
    fun aQueuedPhotoGoneFromTheLibraryLeavesTheQueue() {
        shared.add(listOf("gone"))

        source.items() shouldBe emptyList()

        shared.all() shouldBe emptyList()
    }

    @Test
    fun aQueuedPhotoAlsoInTheLibraryIsListedOnce() {
        addPhoto("a", bytes(1_000))
        addPhoto("b", bytes(1_000))
        shared.add(listOf("a"))

        source.items().map { it.key to it.shared } shouldBe listOf("a" to true, "b" to false)
    }

    @Test
    fun aQueuedICloudOnlyPhotoStaysQueuedAndIsCountedInCloud() {
        gateway.assets += localPhoto("cloud", bytes(1_000), availableLocally = false)
        gateway.contents["cloud"] = bytes(1_000)
        shared.add(listOf("cloud"))

        source.items() shouldBe emptyList()

        source.skippedInCloud shouldBe 1
        shared.all() shouldBe listOf("cloud")
    }

    private fun addPhoto(
        id: String,
        bytes: ByteArray,
        albumIds: Set<String> = emptySet(),
        screenshot: Boolean = false,
        createdAtMillis: Long? = 500_000L,
    ) {
        gateway.assets += localPhoto(id, bytes).copy(
            albumIds = albumIds,
            screenshot = screenshot,
            createdAtMillis = createdAtMillis,
        )
        gateway.contents[id] = bytes
    }

    private fun bytes(size: Int): ByteArray = Random(size.toLong()).nextBytes(size)

    /** Where the copy of [id] is kept: the file name is the UTF-8 bytes of the id in hex. */
    private fun exportOf(id: String) = exports / id.encodeUtf8().hex()
}
