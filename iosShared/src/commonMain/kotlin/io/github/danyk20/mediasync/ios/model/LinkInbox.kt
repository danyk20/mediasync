/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where links opened from outside the app (the `mediasync://` scheme) wait until the pairing screen takes them. */
interface LinkSource {
    /** The link text waiting to be taken, or `null`. */
    val opened: StateFlow<String?>

    /** Marks the waiting link as taken, so it is applied once. */
    fun take()
}

/** The app's inbox for opened links. Swift calls [offer] from its URL handler (step 13). */
object LinkInbox : LinkSource {
    private val waiting = MutableStateFlow<String?>(null)

    override val opened: StateFlow<String?> = waiting.asStateFlow()

    /** Puts an opened link, as its full text, in the inbox. */
    fun offer(url: String) {
        waiting.value = url
    }

    override fun take() {
        waiting.value = null
    }
}
