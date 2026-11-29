/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.platform.ios

import io.github.danyk20.mediasync.sync.android.ServiceDiscovery
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.Closeable

/**
 * Finds MediaSync receivers over Bonjour on the iPhone. Same service type, TXT key and `host:port` answer as the
 * desktop's `DesktopServiceDiscovery`, so a receiver is found the same way from either side.
 *
 * The iPhone only sends, so [advertise] announces nothing.
 */
class IosServiceDiscovery(private val browser: BonjourBrowser) : ServiceDiscovery {

    /** Send-only: the iPhone never receives, so this announces nothing and the returned handle does nothing. */
    override fun advertise(port: Int, serviceId: String): Closeable = object : Closeable {
        override fun close() = Unit
    }

    /**
     * The address of the receiver advertising [serviceId], or `null` after [timeoutMillis]. Every matching service is
     * resolved in its own child coroutine, so one that never resolves does not hold up another. The browse is always
     * closed on the way out, also when the caller is cancelled.
     */
    override suspend fun find(serviceId: String, timeoutMillis: Long): String? = coroutineScope {
        val scope: CoroutineScope = this
        val address = CompletableDeferred<String>()
        var browse: Closeable? = null
        try {
            withTimeoutOrNull(timeoutMillis) {
                browse = browser.browse(SERVICE_TYPE) { service, resolve ->
                    if (service.txt[ID_KEY] == serviceId) {
                        scope.launch { resolve()?.let { address.complete(it) } }
                    }
                }
                address.await()
            }
        } finally {
            withContext(NonCancellable) { browse?.close() }
            coroutineContext.cancelChildren()
        }
    }

    internal companion object {
        /** The Bonjour type of a MediaSync receiver, without the `.local.` suffix the desktop's mDNS library adds. */
        const val SERVICE_TYPE = "_mediasync._tcp"

        /** The TXT key that carries the service id. */
        const val ID_KEY = "id"
    }
}
