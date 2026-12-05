/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.model

import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource

/**
 * A text the iPhone app shows, in the user's language: a string or a plural of the iPhone app's resources, with the
 * arguments its placeholders take. An argument may itself be a [UiText] (a count, or a sentence inside a sentence);
 * the screen resolves it with `UiText.get()`.
 */
sealed interface UiText {
    /** The placeholder arguments, in order. */
    val args: List<Any>

    /** A string with [args] in its placeholders. */
    data class Single(val res: StringResource, override val args: List<Any> = emptyList()) : UiText

    /** The plural form for [count]; [args] are the placeholders, usually starting with the count itself. */
    data class Plural(val res: PluralStringResource, val count: Int, override val args: List<Any> = emptyList()) :
        UiText
}
