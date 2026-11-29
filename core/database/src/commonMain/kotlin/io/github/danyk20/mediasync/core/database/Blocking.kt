/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.database

/**
 * Runs [block] to completion on the calling thread: for the sync engine's I/O threads, which call the ledgers
 * without a coroutine. Every platform's actual is `runBlocking`; common code has no such function.
 */
internal expect fun <T> blocking(block: suspend () -> T): T
