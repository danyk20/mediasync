/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** The screens of the app. */
enum class Screen { HOME, PAIRING, SETTINGS }

/**
 * Which screen is shown. The app starts on [Screen.HOME] when a receiving phone is paired and on [Screen.PAIRING] when
 * none is; it goes to [Screen.PAIRING] when a link opens from outside the app, and when the pairing is forgotten.
 */
class Navigator(paired: Flow<Boolean>, links: LinkSource, scope: CoroutineScope) {
    private val state = MutableStateFlow(Screen.HOME)

    /** The screen to show. */
    val screen: StateFlow<Screen> = state.asStateFlow()

    init {
        var wasPaired: Boolean? = null
        scope.launch {
            paired.collect { isPaired ->
                val before = wasPaired
                wasPaired = isPaired
                when {
                    before == null -> state.value = if (isPaired) Screen.HOME else Screen.PAIRING
                    before && !isPaired -> state.value = Screen.PAIRING
                }
            }
        }
        scope.launch { links.opened.filterNotNull().collect { state.value = Screen.PAIRING } }
    }

    /** Shows [target]. */
    fun open(target: Screen) {
        state.value = target
    }
}
