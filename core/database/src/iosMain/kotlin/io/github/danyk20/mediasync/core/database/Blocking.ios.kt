/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.database

import kotlinx.coroutines.runBlocking

internal actual fun <T> blocking(block: suspend () -> T): T = runBlocking { block() }
