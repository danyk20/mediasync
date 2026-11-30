/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.producer

/** What the window says after a drop: what was queued, or why nothing was. */
sealed interface DropBanner {
    /** [count] photos and videos are being sent; [skipped] other dropped files were left out. */
    data class Queued(val count: Int, val skipped: Int) : DropBanner

    /** Nothing dropped is a photo or video. */
    data object NothingToSend : DropBanner

    /** No receiver is paired, so nothing was queued. */
    data object NotPaired : DropBanner
}
