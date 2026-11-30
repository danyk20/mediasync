/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import java.nio.file.Path
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class InstanceLockTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `the first holder gets the lock, a second one in the same process does not, and closing frees it`() {
        val file = directory.resolve("control.lock")
        val first = InstanceLock.tryAcquire(file)
        first.shouldNotBeNull()

        InstanceLock.tryAcquire(file).shouldBeNull()

        first.close()
        val third = InstanceLock.tryAcquire(file)
        third.shouldNotBeNull()
        third.close()
    }

    @Test
    fun `the folder of the lock is made when it is missing`() {
        val file = directory.resolve("new").resolve("folder").resolve("control.lock")
        val lock = InstanceLock.tryAcquire(file)
        lock.shouldNotBeNull()
        lock.close()
    }
}
