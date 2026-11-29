/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** The root of the iPhone app. A placeholder until the screens of step 12 are added. */
@Composable
fun App() {
    MaterialTheme {
        Surface {
            Text(Strings.APP_NAME)
        }
    }
}
