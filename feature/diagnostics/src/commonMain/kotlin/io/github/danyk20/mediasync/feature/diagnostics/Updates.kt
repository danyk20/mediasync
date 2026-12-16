/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.feature.diagnostics

import io.github.danyk20.mediasync.core.model.Release

/**
 * Updates for a MediaSync installed from GitHub (docs/PLAN.md §14.4). Installed from Google Play, Play updates it, and
 * MediaSync never asks GitHub. The check runs only when the user asks for it: nothing contacts GitHub on its own.
 */
interface Releases {
    /** Whether this copy came from Google Play, which then updates it. */
    fun fromPlay(): Boolean

    /** This copy's version, such as `0.4.0`. */
    fun installed(): String

    /** The latest published release; `null` if GitHub couldn't be reached. */
    suspend fun latest(): Release?
}
