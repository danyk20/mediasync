/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import dev.zacsweers.metro.createGraphFactory
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AppRuntimeStopTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun aSecondStopWaitsForTheFirstShutdownToFinish() {
        val paths = AppPaths(directory.resolve("data"), isolated = true)
        val graph = createGraphFactory<DesktopGraph.Factory>().create(paths)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val events = CopyOnWriteArrayList<String>()
        val closing = CountDownLatch(1)
        val release = CountDownLatch(1)
        // The server closes slowly, as a command still answering would make it: the first stop is in the middle of it.
        val slowServer = AutoCloseable {
            closing.countDown()
            release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            events += "server closed"
        }
        val runtime = AppRuntime(graph, scope, slowServer, AutoCloseable { }, withLinks = false)

        val first = Thread { runtime.stop() }
        first.start()
        closing.await(TIMEOUT_SECONDS, TimeUnit.SECONDS) shouldBe true

        val second = Thread {
            runtime.stop()
            events += "second stop returned"
        }
        second.start()
        Thread.sleep(SETTLE_MILLIS)
        // The second stop has not returned while the first shutdown is still running.
        events.isEmpty() shouldBe true
        release.countDown()
        first.join(TIMEOUT_SECONDS * MILLIS)
        second.join(TIMEOUT_SECONDS * MILLIS)
        events shouldBe listOf("server closed", "second stop returned")
        scope.cancel()
    }

    private companion object {
        const val TIMEOUT_SECONDS = 20L
        const val SETTLE_MILLIS = 300L
        const val MILLIS = 1000L
    }
}
