/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.danyk20.mediasync.ios.ClipboardReader
import io.github.danyk20.mediasync.ios.components.CardAction
import io.github.danyk20.mediasync.ios.components.NoticeBanner
import io.github.danyk20.mediasync.ios.components.ScreenScaffold
import io.github.danyk20.mediasync.ios.components.StatusCard
import io.github.danyk20.mediasync.ios.components.Tone
import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_cancel
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_camera_denied
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_check_link
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_confirm_action
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_confirm_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_confirm_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_connection_lost
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_declined
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_expired
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_failed_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_in_progress_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_incompatible
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_instructions
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_link_label
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_no_answer
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_no_camera
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_not_a_code
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_paired_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_paired_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_pairing_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_paste
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_scan_code
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_scan_hint
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_type_instead
import io.github.danyk20.mediasync.ios.generated.resources.ios_pairing_unreachable
import io.github.danyk20.mediasync.ios.generated.resources.ios_try_again
import io.github.danyk20.mediasync.ios.model.CameraProblem
import io.github.danyk20.mediasync.ios.model.PairingModel
import io.github.danyk20.mediasync.ios.model.PairingProblem
import io.github.danyk20.mediasync.ios.model.PairingUi
import org.jetbrains.compose.resources.StringResource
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
    ScreenScaffold(title = stringResource(Res.string.ios_pairing_title), onBack = onBack) {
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
                    title = { Text(stringResource(Res.string.ios_pairing_confirm_title, state.link.consumerName)) },
                    text = { Text(stringResource(Res.string.ios_pairing_confirm_body)) },
                    confirmButton = {
                        TextButton(onClick = model::confirm) {
                            Text(stringResource(Res.string.ios_pairing_confirm_action))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = model::cancel) { Text(stringResource(Res.string.ios_cancel)) }
                    },
                )
            }

            is PairingUi.Pairing -> StatusCard(
                title = stringResource(Res.string.ios_pairing_pairing_title, state.consumerName),
                body = stringResource(Res.string.ios_pairing_in_progress_body),
                tone = Tone.INFO,
            )

            is PairingUi.Paired -> StatusCard(
                title = stringResource(Res.string.ios_pairing_paired_title, state.consumerName),
                body = stringResource(Res.string.ios_pairing_paired_body),
                tone = Tone.OK,
            )

            is PairingUi.Failed -> StatusCard(
                title = stringResource(Res.string.ios_pairing_failed_title),
                body = stringResource(problemText(state.problem)),
                tone = Tone.ERROR,
                action = CardAction(stringResource(Res.string.ios_try_again), model::retry),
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
    val scanHint = stringResource(Res.string.ios_pairing_scan_hint)
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(scanHint, style = MaterialTheme.typography.bodyLarge)
        if (notAPairingCode) NoticeBanner(stringResource(Res.string.ios_pairing_not_a_code), Tone.ERROR)
        // The camera view is one element for VoiceOver, described by the hint above it.
        Box(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                contentDescription = scanHint
            },
        ) { camera(onCode) }
        OutlinedButton(onClick = onTypeInstead, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.ios_pairing_type_instead))
        }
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
        Text(stringResource(Res.string.ios_pairing_instructions), style = MaterialTheme.typography.bodyLarge)
        if (notAPairingCode) NoticeBanner(stringResource(Res.string.ios_pairing_not_a_code), Tone.ERROR)
        cameraProblem?.let { NoticeBanner(stringResource(cameraProblemText(it)), Tone.WARNING) }
        if (cameraProblem != CameraProblem.NO_CAMERA) {
            Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.ios_pairing_scan_code))
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(Res.string.ios_pairing_link_label)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
        )
        OutlinedButton(
            onClick = { clipboard.text()?.let { text = it } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(Res.string.ios_pairing_paste)) }
        Button(
            onClick = { onCheck(text) },
            enabled = text.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(Res.string.ios_pairing_check_link)) }
    }
}

/** Why the camera cannot scan, in plain words: the paste option is always there. */
private fun cameraProblemText(problem: CameraProblem): StringResource = when (problem) {
    CameraProblem.DENIED -> Res.string.ios_pairing_camera_denied
    CameraProblem.NO_CAMERA -> Res.string.ios_pairing_no_camera
}

/** What a failed pairing says, in plain words the user can act on. */
private fun problemText(problem: PairingProblem): StringResource = when (problem) {
    PairingProblem.DECLINED -> Res.string.ios_pairing_declined
    PairingProblem.EXPIRED -> Res.string.ios_pairing_expired
    PairingProblem.NO_ANSWER -> Res.string.ios_pairing_no_answer
    PairingProblem.UNREACHABLE -> Res.string.ios_pairing_unreachable
    PairingProblem.CONNECTION_LOST -> Res.string.ios_pairing_connection_lost
    PairingProblem.INCOMPATIBLE -> Res.string.ios_pairing_incompatible
}
