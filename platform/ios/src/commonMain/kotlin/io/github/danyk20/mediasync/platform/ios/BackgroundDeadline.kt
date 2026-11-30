/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.core.util.Lock

/**
 * When the background run that is going on must be over (M11 F4, BGTaskScheduler): iOS does not say how long a
 * background task has, so the run sets its own end, and the internet connection waits no longer than the time left.
 *
 * Foreground sync has no end here, so connections keep their full timeout.
 */
object BackgroundDeadline {
    /** The margin kept back from the time left, so the run can close the connection and finish. */
    const val MARGIN_MILLIS = 3_000L

    /** The shortest wait a connection gets: a run that is nearly over still asks once. */
    const val MIN_TIMEOUT_MILLIS = 1_000L

    private val lock = Lock()
    private var endsAtMillis: Long? = null

    /** A background run starts now and must be over at [endsAtMillis]. */
    fun begin(endsAtMillis: Long) = lock.withLock { this.endsAtMillis = endsAtMillis }

    /** The run is over: connections are no longer shortened. */
    fun end() = lock.withLock { endsAtMillis = null }

    /**
     * The timeout for one connection at [nowMillis]: [wanted] (the most a connection waits), or less when a background
     * run ends sooner, less [MARGIN_MILLIS] and never below [MIN_TIMEOUT_MILLIS].
     */
    fun connectTimeoutMillis(wanted: Long, nowMillis: Long): Long {
        val ends = lock.withLock { endsAtMillis } ?: return wanted
        return minOf(wanted, ends - nowMillis - MARGIN_MILLIS).coerceAtLeast(MIN_TIMEOUT_MILLIS)
    }
}
