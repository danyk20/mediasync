/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.danyk20.mediasync.ios.ClipboardReader
import io.github.danyk20.mediasync.ios.Strings
import io.github.danyk20.mediasync.ios.components.CardAction
import io.github.danyk20.mediasync.ios.components.NoticeBanner
import io.github.danyk20.mediasync.ios.components.ScreenScaffold
import io.github.danyk20.mediasync.ios.components.StatusCard
import io.github.danyk20.mediasync.ios.components.Tone
import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_cancel
import io.github.danyk20.mediasync.ios.model.CameraProblem
import io.github.danyk20.mediasync.ios.model.PairingModel
import io.github.danyk20.mediasync.ios.model.PairingProblem
import io.github.danyk20.mediasync.ios.model.PairingUi
import org.jetbrains.compose.resources.stringResource

/**
 * The pairing screen: the user scans the receiving device's `mediasync://pair` QR code with the camera, or pastes the
 * link (or opens it from outside the app), confirms the receiving device, and waits for it to accept.
 *
 * @param camera the scanner's view, shown while the camera is on; it reports each code it reads to `onCode`. The
 *   platform supplies it, so this screen needs no UIKit.
 * @param onBack goes back to the home screen; `null` (no Back button) until a receiving device is paired.
 */
@Composable
fun PairingScreen(
    model: PairingModel,
    clipboard: ClipboardReader,
    camera: @Composable (onCode: (String) -> Unit) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val ui by model.ui.collectAsState()
    ScreenScaffold(title = Strings.PAIRING_TITLE, onBack = onBack) {
        when (val state = ui) {
            is PairingUi.Idle -> PasteForm(
                notAPairingCode = state.notAPairingCode,
                cameraProblem = state.camera,
                clipboard = clipboard,
                onCheck = model::submit,
                onScan = model::startScan,
            )

            is PairingUi.Scanning -> ScanPanel(
                notAPairingCode = state.notAPairingCode,
                camera = camera,
                onCode = model::scanned,
                onTypeInstead = model::stopScan,
            )

            is PairingUi.Confirm -> {
                PasteForm(
                    notAPairingCode = false,
                    cameraProblem = null,
                    clipboard = clipboard,
                    onCheck = model::submit,
                    onScan = model::startScan,
                )
                AlertDialog(
                    onDismissRequest = model::cancel,
                    title = { Text(Strings.pairWith(state.link.consumerName)) },
                    text = { Text(Strings.PAIRING_CONFIRM_BODY) },
                    confirmButton = { TextButton(onClick = model::confirm) { Text(Strings.PAIRING_CONFIRM_ACTION) } },
                    dismissButton = {
                        TextButton(onClick = model::cancel) { Text(stringResource(Res.string.ios_cancel)) }
                    },
                )
            }

            is PairingUi.Pairing -> StatusCard(
                title = Strings.pairingWith(state.consumerName),
                body = Strings.PAIRING_IN_PROGRESS_BODY,
                tone = Tone.INFO,
            )

            is PairingUi.Paired -> StatusCard(
                title = Strings.pairedWith(state.consumerName),
                body = Strings.PAIRING_PAIRED_BODY,
                tone = Tone.OK,
            )

            is PairingUi.Failed -> StatusCard(
                title = Strings.PAIRING_FAILED_TITLE,
                body = problemText(state.problem),
                tone = Tone.ERROR,
                action = CardAction(Strings.TRY_AGAIN, model::retry),
            )
        }
    }
}

/** The camera view, a line of hint, and a way back to typing the link. */
@Composable
private fun ScanPanel(
    notAPairingCode: Boolean,
    camera: @Composable (onCode: (String) -> Unit) -> Unit,
    onCode: (String) -> Unit,
    onTypeInstead: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(Strings.SCAN_HINT, style = MaterialTheme.typography.bodyLarge)
        if (notAPairingCode) NoticeBanner(Strings.PAIRING_NOT_A_CODE, Tone.ERROR)
        camera(onCode)
        OutlinedButton(onClick = onTypeInstead, modifier = Modifier.fillMaxWidth()) { Text(Strings.SCAN_TYPE_INSTEAD) }
    }
}

/**
 * The instructions, the scan and paste choices, the link field with Check link, and notices for a text that was not
 * a link or a camera that cannot scan.
 */
@Composable
private fun PasteForm(
    notAPairingCode: Boolean,
    cameraProblem: CameraProblem?,
    clipboard: ClipboardReader,
    onCheck: (String) -> Unit,
    onScan: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(Strings.PAIRING_INSTRUCTIONS, style = MaterialTheme.typography.bodyLarge)
        if (notAPairingCode) NoticeBanner(Strings.PAIRING_NOT_A_CODE, Tone.ERROR)
        cameraProblem?.let { NoticeBanner(cameraProblemText(it), Tone.WARNING) }
        if (cameraProblem != CameraProblem.NO_CAMERA) {
            Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text(Strings.SCAN_CODE) }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(Strings.PAIRING_LINK_LABEL) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
        )
        OutlinedButton(
            onClick = { clipboard.text()?.let { text = it } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(Strings.PAIRING_PASTE) }
        Button(
            onClick = { onCheck(text) },
            enabled = text.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(Strings.PAIRING_CHECK_LINK) }
    }
}

/** Why the camera cannot scan, in plain words: the paste option is always there. */
private fun cameraProblemText(problem: CameraProblem): String = when (problem) {
    CameraProblem.DENIED -> Strings.CAMERA_DENIED
    CameraProblem.NO_CAMERA -> Strings.NO_CAMERA
}

/** What a failed pairing says, in plain words the user can act on. */
private fun problemText(problem: PairingProblem): String = when (problem) {
    PairingProblem.DECLINED -> Strings.PAIRING_DECLINED
    PairingProblem.EXPIRED -> Strings.PAIRING_EXPIRED
    PairingProblem.NO_ANSWER -> Strings.PAIRING_NO_ANSWER
    PairingProblem.UNREACHABLE -> Strings.PAIRING_UNREACHABLE
    PairingProblem.CONNECTION_LOST -> Strings.PAIRING_CONNECTION_LOST
    PairingProblem.INCOMPATIBLE -> Strings.PAIRING_INCOMPATIBLE
}
