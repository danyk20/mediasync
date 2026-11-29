/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import okio.Closeable

/**
 * A [BonjourBrowser] that reports [services] to every browse at once. [Entry.address] is what resolving the service
 * gives (`null` when it can't be reached). Counts the browses opened and closed, and the types browsed.
 */
class FakeBonjourBrowser(private val services: List<Entry> = emptyList()) : BonjourBrowser {
    class Entry(val service: BonjourService, val address: String?)

    var opened = 0
        private set
    var closed = 0
        private set
    var resolves = 0
        private set
    val types = mutableListOf<String>()

    override fun browse(type: String, found: (BonjourService, resolve: suspend () -> String?) -> Unit): Closeable {
        opened++
        types += type
        services.forEach { entry ->
            found(entry.service) {
                resolves++
                entry.address
            }
        }
        return object : Closeable {
            override fun close() {
                closed++
            }
        }
    }
}
