/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_back
import org.jetbrains.compose.resources.stringResource

/** How a card or banner looks: what it is about, from calm to urgent. */
enum class Tone { INFO, OK, WARNING, ERROR }

/** A button on a [StatusCard]: its [label] and what [onClick] does. */
data class CardAction(val label: String, val onClick: () -> Unit)

/**
 * A titled card with a short [body] and, optionally, one [action]. The main element of the home screen. VoiceOver reads
 * the title and the body as one element; the [action] button stays a separate element. An error card is announced
 * when it appears.
 */
@Composable
fun StatusCard(title: String, body: String, tone: Tone, modifier: Modifier = Modifier, action: CardAction? = null) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = toneContainer(tone)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                Modifier.semantics(mergeDescendants = true) { announceIfError(tone) },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = toneContent(tone))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = toneContent(tone))
            }
            action?.let { Button(onClick = it.onClick) { Text(it.label) } }
        }
    }
}

/**
 * A banner with one notice in [text], for a notice that does not need a card of its own. An error notice is announced
 * when it appears.
 */
@Composable
fun NoticeBanner(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { announceIfError(tone) },
        colors = CardDefaults.cardColors(containerColor = toneContainer(tone)),
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = toneContent(tone),
        )
    }
}

/**
 * A label on the left and its value on the right, as in the settings and the sync details. VoiceOver reads the two as
 * one element.
 */
@Composable
fun LabeledRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A screen: a top bar with [title] and, if [onBack] is given, a Back button, above the [content], with [bottomBar] (if
 * any) under it. The scaffold pads the content so that it clears the notch and the home bar (the safe drawing area).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = bottomBar,
        topBar = {
            TopAppBar(
                title = { Text(title, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    if (onBack != null) TextButton(onClick = onBack) { Text(stringResource(Res.string.ios_back)) }
                },
            )
        },
    ) { padding: PaddingValues ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
        }
    }
}

/** An error is a notice that appears on its own: VoiceOver announces it politely, without interrupting. */
private fun SemanticsPropertyReceiver.announceIfError(tone: Tone) {
    if (tone == Tone.ERROR) liveRegion = LiveRegionMode.Polite
}

/** The background a [Tone] uses. */
@Composable
private fun toneContainer(tone: Tone): Color = when (tone) {
    Tone.INFO -> MaterialTheme.colorScheme.secondaryContainer
    Tone.OK -> MaterialTheme.colorScheme.primaryContainer
    Tone.WARNING -> MaterialTheme.colorScheme.tertiaryContainer
    Tone.ERROR -> MaterialTheme.colorScheme.errorContainer
}

/** The text color that goes on a [Tone]'s background. */
@Composable
private fun toneContent(tone: Tone): Color = when (tone) {
    Tone.INFO -> MaterialTheme.colorScheme.onSecondaryContainer
    Tone.OK -> MaterialTheme.colorScheme.onPrimaryContainer
    Tone.WARNING -> MaterialTheme.colorScheme.onTertiaryContainer
    Tone.ERROR -> MaterialTheme.colorScheme.onErrorContainer
}
