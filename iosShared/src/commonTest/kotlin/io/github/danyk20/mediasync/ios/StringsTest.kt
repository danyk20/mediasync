/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import kotlin.test.Test
import kotlin.test.assertEquals

class StringsTest {
    @Test
    fun theAppNameIsMediaSync() {
        assertEquals("MediaSync", Strings.APP_NAME)
    }
}
