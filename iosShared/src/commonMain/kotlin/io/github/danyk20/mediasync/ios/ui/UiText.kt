/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.ui

import androidx.compose.runtime.Composable
import io.github.danyk20.mediasync.ios.model.UiText
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The text in the user's language, with its arguments filled in. */
@Composable
@Suppress("SpreadOperator") // Compose takes the placeholder values as a vararg; the list is short.
fun UiText.get(): String {
    val formatArgs = args.map { if (it is UiText) it.get() else it }.toTypedArray()
    return when (this) {
        is UiText.Single -> stringResource(res, *formatArgs)
        is UiText.Plural -> pluralStringResource(res, count, *formatArgs)
    }
}
