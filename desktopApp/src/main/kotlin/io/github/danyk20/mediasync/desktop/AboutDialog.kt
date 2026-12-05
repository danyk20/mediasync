/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.desktop

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import io.github.danyk20.mediasync.desktop.generated.resources.Res
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_about_title
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_about_version
import io.github.danyk20.mediasync.desktop.generated.resources.desktop_ok
import org.jetbrains.compose.resources.stringResource

/** The Help menu's About box: the app's name and version. */
@Composable
internal fun AboutDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.desktop_about_title)) },
        text = { Text(stringResource(Res.string.desktop_about_version, AppVersion.current)) },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(Res.string.desktop_ok)) } },
    )
}
