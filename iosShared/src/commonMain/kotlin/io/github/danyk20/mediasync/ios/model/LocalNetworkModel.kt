/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where the first-run *Find receivers* card is: waiting, looking, or done with an answer. */
enum class LocalNetworkPhase { IDLE, SEARCHING, FOUND, NOT_FOUND }

/** Looks for a receiving device on the local network; true when one answered. The platform supplies it. */
fun interface ReceiverSearch {
    suspend fun search(): Boolean
}

/**
 * The first-run card that asks for the Local Network permission on purpose: [find] starts one Bonjour search, which is
 * what makes iOS show its question, so the question is not asked in the middle of a sync. The card stays on screen
 * while it is in use; once the question has been asked it is not shown again on the next start.
 */
class LocalNetworkModel(
    private val prefs: AppPreferences,
    private val scope: CoroutineScope,
    private val search: ReceiverSearch,
) {
    private val phase = MutableStateFlow(LocalNetworkPhase.IDLE)
    private val shown = MutableStateFlow(!prefs.localNetworkAsked)

    /** The phase of the search, for the card's text. */
    val state: StateFlow<LocalNetworkPhase> = phase.asStateFlow()

    /** Whether the card is on the home screen. */
    val visible: StateFlow<Boolean> = shown.asStateFlow()

    /** Starts the search, once at a time; the answer shows on the card. */
    fun find() {
        if (phase.value == LocalNetworkPhase.SEARCHING) return
        prefs.localNetworkAsked = true
        phase.value = LocalNetworkPhase.SEARCHING
        scope.launch {
            phase.value = if (search.search()) LocalNetworkPhase.FOUND else LocalNetworkPhase.NOT_FOUND
        }
    }
}
