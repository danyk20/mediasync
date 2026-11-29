/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import okio.Closeable

/** A service found by a Bonjour browse: its name and its TXT records. */
data class BonjourService(val name: String, val txt: Map<String, String>)

/**
 * Browses for Bonjour services on the local network. The Apple implementation is `NwBonjourBrowser`; the logic above
 * it is tested with a fake.
 */
interface BonjourBrowser {
    /**
     * Calls [found] for each service of [type] as it appears. [resolve] turns the service into `ip:port`, or `null`
     * when it cannot be reached. Browsing stops when the returned handle is closed.
     */
    fun browse(type: String, found: (BonjourService, resolve: suspend () -> String?) -> Unit): Closeable
}
