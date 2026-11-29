/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.danyk20.mediasync.core.util.currentTimeMillis
import io.github.danyk20.mediasync.ios.AppActions
import io.github.danyk20.mediasync.ios.Strings
import io.github.danyk20.mediasync.ios.components.CardAction
import io.github.danyk20.mediasync.ios.components.NoticeBanner
import io.github.danyk20.mediasync.ios.components.ScreenScaffold
import io.github.danyk20.mediasync.ios.components.StatusCard
import io.github.danyk20.mediasync.ios.components.Tone
import io.github.danyk20.mediasync.ios.model.Headline
import io.github.danyk20.mediasync.ios.model.LocalNetworkModel
import io.github.danyk20.mediasync.ios.model.LocalNetworkPhase
import io.github.danyk20.mediasync.ios.model.SenderModel
import io.github.danyk20.mediasync.ios.model.headlineBody
import io.github.danyk20.mediasync.ios.model.headlineOf
import io.github.danyk20.mediasync.ios.model.headlineTitle
import io.github.danyk20.mediasync.ios.model.homeNotices
import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.sync.android.ProducerState

/**
 * The home screen: what this iPhone is doing or did last, what waits, and the buttons to sync or stop. The first-run
 * card asks for the Local Network permission (see [LocalNetworkModel]).
 *
 * @param onPair opens the pairing screen, from the card when no receiving device is paired.
 */
@Composable
fun HomeScreen(
    model: SenderModel,
    localNetwork: LocalNetworkModel,
    actions: AppActions,
    onPair: () -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    val ui by model.ui.collectAsState()
    val localShown by localNetwork.visible.collectAsState()
    val localPhase by localNetwork.state.collectAsState()
    val headline = headlineOf(ui)
    val estimate = (ui.sync as? ProducerState.Syncing)?.estimate
    val syncing = ui.sync is ProducerState.Syncing || ui.sync is ProducerState.Connecting ||
        ui.sync is ProducerState.SettingUpTurbo || ui.sync is ProducerState.LookingForTurboReceive
    ScreenScaffold(title = Strings.HOME_TITLE, onBack = null, bottomBar = bottomBar) {
        if (localShown) LocalNetworkCard(phase = localPhase, onFind = localNetwork::find)
        StatusCard(
            title = headlineTitle(headline),
            body = headlineBody(headline, currentTimeMillis(), estimate),
            tone = toneOf(headline),
            action = actionOf(headline, model, actions, onPair),
        )
        (headline as? Headline.Sending)?.let { sending ->
            val fraction = if (sending.total > 0) sending.done.toFloat() / sending.total else 0f
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
        homeNotices(ui.pending, ui.cloudOnly, ui.record).forEach { NoticeBanner(it, Tone.INFO) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (syncing) {
                OutlinedButton(onClick = model::stop) { Text(Strings.STOP) }
            } else {
                Button(onClick = model::syncNow) { Text(Strings.SYNC_NOW) }
            }
        }
    }
}

/** The first-run card: one button that starts the Local Network search, and what the search found. */
@Composable
private fun LocalNetworkCard(phase: LocalNetworkPhase, onFind: () -> Unit) {
    val body = when (phase) {
        LocalNetworkPhase.IDLE -> Strings.LOCAL_NETWORK_BODY
        LocalNetworkPhase.SEARCHING -> Strings.FIND_SEARCHING
        LocalNetworkPhase.FOUND -> Strings.FIND_FOUND
        LocalNetworkPhase.NOT_FOUND -> Strings.FIND_NOT_FOUND
    }
    val tone = if (phase == LocalNetworkPhase.NOT_FOUND) Tone.WARNING else Tone.INFO
    val action = if (phase == LocalNetworkPhase.IDLE || phase == LocalNetworkPhase.NOT_FOUND) {
        CardAction(Strings.FIND_RECEIVERS, onFind)
    } else {
        null
    }
    StatusCard(title = Strings.LOCAL_NETWORK_TITLE, body = body, tone = tone, action = action)
}

/** The colour of the status card for [headline]: calm for what runs, a warning for what needs the user. */
private fun toneOf(headline: Headline): Tone = when (headline) {
    Headline.NeedsPhotos, Headline.WaitingForWifi, is Headline.Stalled -> Tone.WARNING
    is Headline.Failed -> Tone.ERROR
    is Headline.Done -> Tone.OK
    else -> Tone.INFO
}

/** The one button on the status card, where the headline has a step the user can take. */
private fun actionOf(headline: Headline, model: SenderModel, actions: AppActions, onPair: () -> Unit): CardAction? =
    when (headline) {
        Headline.NotPaired -> CardAction(Strings.PAIR_NOW, onPair)

        Headline.NeedsPhotos -> if (model.ui.value.photoAccess == PhotoAccess.DENIED) {
            CardAction(Strings.OPEN_SETTINGS, actions::openSettings)
        } else {
            CardAction(Strings.ALLOW_ACCESS, model::requestAccess)
        }

        Headline.LimitedPhotos -> CardAction(Strings.CHOOSE_PHOTOS, actions::choosePhotos)

        is Headline.Failed, is Headline.Stalled -> CardAction(Strings.TRY_AGAIN, model::syncNow)

        else -> null
    }
