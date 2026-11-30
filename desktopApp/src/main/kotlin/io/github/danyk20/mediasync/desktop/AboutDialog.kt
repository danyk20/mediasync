/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/** The Help menu's About box: the app's name and version. */
@Composable
internal fun AboutDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("About MediaSync") },
        text = { Text("MediaSync ${AppVersion.current}") },
        confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
    )
}
