/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

/**
 * Runs [block] to completion on the calling thread: the sync engine's I/O threads call the media source without a
 * coroutine. Every platform's actual is `runBlocking`, as in core:database.
 */
internal expect fun <T> blocking(block: suspend () -> T): T
