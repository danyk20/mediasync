/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.test.Test
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * A smoke test on the Simulator. PhotoKit access cannot be granted to the test process, so the real reads are checked
 * by hand (M10 steps 13 and 16); the logic is covered by PhotoKitMediaSourceTest through the fake gateway.
 */
class PhotoKitGatewaySmokeTest {
    private val gateway = PhotoKitGateway()

    @Test
    fun theLibraryWithoutAccessListsNothingOrSaysSo() {
        val access = gateway.access()
        if (access == PhotoAccess.NOT_DETERMINED || access == PhotoAccess.DENIED) {
            val outcome = runCatching { gateway.assets() }
            val listed = outcome.getOrNull()
            if (listed != null) {
                listed.shouldBeEmpty()
            } else {
                outcome.exceptionOrNull().shouldBeInstanceOf<PhotoAccessDenied>()
            }
        }
    }

    @Test
    fun theAlbumsAndAFilteredFetchAreRefusedWithoutAccessOrAccepted() {
        // The predicate string is only checked by PhotoKit when it runs, so the filtered fetch runs here too.
        val query = PhotoQuery(excludeScreenshots = true, fromMillis = 0L, untilMillis = 4_000_000_000_000L)
        val failure = runCatching {
            gateway.albums()
            gateway.assets(query)
        }.exceptionOrNull()
        if (failure != null) failure.shouldBeInstanceOf<PhotoAccessDenied>()
    }

    @Test
    fun aQueuedPhotoFetchIsRefusedWithoutAccessOrAccepted() {
        val failure = runCatching { gateway.assetsById(setOf("x")) }.exceptionOrNull()
        if (failure != null) failure.shouldBeInstanceOf<PhotoAccessDenied>()
    }

    @Test
    fun theChangeFlowCanBeCollectedAndCancelled() = runBlocking {
        val job = launch { gateway.changes().collect { } }
        delay(100)
        job.cancelAndJoin()
    }
}
