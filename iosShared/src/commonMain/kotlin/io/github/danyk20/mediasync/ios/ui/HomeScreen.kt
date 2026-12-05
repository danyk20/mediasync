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
import io.github.danyk20.mediasync.ios.components.CardAction
import io.github.danyk20.mediasync.ios.components.NoticeBanner
import io.github.danyk20.mediasync.ios.components.ScreenScaffold
import io.github.danyk20.mediasync.ios.components.StatusCard
import io.github.danyk20.mediasync.ios.components.Tone
import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_allow_access
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_choose_photos
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_open_settings
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_pair_now
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_send_photos
import io.github.danyk20.mediasync.ios.generated.resources.ios_home_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_local_network_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_local_network_find
import io.github.danyk20.mediasync.ios.generated.resources.ios_local_network_found
import io.github.danyk20.mediasync.ios.generated.resources.ios_local_network_not_found
import io.github.danyk20.mediasync.ios.generated.resources.ios_local_network_searching
import io.github.danyk20.mediasync.ios.generated.resources.ios_local_network_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_send_queued
import io.github.danyk20.mediasync.ios.generated.resources.ios_send_unreadable
import io.github.danyk20.mediasync.ios.generated.resources.ios_stop
import io.github.danyk20.mediasync.ios.generated.resources.ios_sync_now
import io.github.danyk20.mediasync.ios.generated.resources.ios_try_again
import io.github.danyk20.mediasync.ios.model.Headline
import io.github.danyk20.mediasync.ios.model.LocalNetworkModel
import io.github.danyk20.mediasync.ios.model.LocalNetworkPhase
import io.github.danyk20.mediasync.ios.model.QueuedPhotos
import io.github.danyk20.mediasync.ios.model.SenderModel
import io.github.danyk20.mediasync.ios.model.UiText
import io.github.danyk20.mediasync.ios.model.headlineBody
import io.github.danyk20.mediasync.ios.model.headlineOf
import io.github.danyk20.mediasync.ios.model.headlineTitle
import io.github.danyk20.mediasync.ios.model.homeNotices
import io.github.danyk20.mediasync.platform.ios.PhotoAccess
import io.github.danyk20.mediasync.sync.android.ProducerState
import org.jetbrains.compose.resources.stringResource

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
    val queued by model.queuedNotice.collectAsState()
    val canSendNow = ui.receiverName != null &&
        (ui.photoAccess == PhotoAccess.FULL || ui.photoAccess == PhotoAccess.LIMITED)
    ScreenScaffold(title = stringResource(Res.string.ios_home_title), onBack = null, bottomBar = bottomBar) {
        if (localShown) LocalNetworkCard(phase = localPhase, onFind = localNetwork::find)
        StatusCard(
            title = stringResource(headlineTitle(headline)),
            body = headlineBody(headline, currentTimeMillis(), estimate).get(),
            tone = toneOf(headline),
            action = actionOf(headline, model, actions, onPair),
        )
        (headline as? Headline.Sending)?.let { sending ->
            val fraction = if (sending.total > 0) sending.done.toFloat() / sending.total else 0f
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
        homeNotices(ui.pending, ui.cloudOnly, ui.record).forEach { NoticeBanner(it.get(), Tone.INFO) }
        queued?.let { QueuedNotices(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (syncing) {
                OutlinedButton(onClick = model::stop) { Text(stringResource(Res.string.ios_stop)) }
            } else {
                Button(onClick = model::syncNow) { Text(stringResource(Res.string.ios_sync_now)) }
            }
            OutlinedButton(onClick = { actions.sendPhotosNow(model::sendPicked) }, enabled = canSendNow) {
                Text(stringResource(Res.string.ios_home_send_photos))
            }
        }
    }
}

/** What "Send photos now" queued, and what it left out because the app could not read those photos. */
@Composable
private fun QueuedNotices(queued: QueuedPhotos) {
    if (queued.queued > 0) {
        val text = UiText.Plural(Res.plurals.ios_send_queued, queued.queued, listOf(queued.queued))
        NoticeBanner(text.get(), Tone.INFO)
    }
    if (queued.unreadable > 0) {
        val text = UiText.Plural(Res.plurals.ios_send_unreadable, queued.unreadable, listOf(queued.unreadable))
        NoticeBanner(text.get(), Tone.WARNING)
    }
}

/** The first-run card: one button that starts the Local Network search, and what the search found. */
@Composable
private fun LocalNetworkCard(phase: LocalNetworkPhase, onFind: () -> Unit) {
    val body = when (phase) {
        LocalNetworkPhase.IDLE -> stringResource(Res.string.ios_local_network_body)
        LocalNetworkPhase.SEARCHING -> stringResource(Res.string.ios_local_network_searching)
        LocalNetworkPhase.FOUND -> stringResource(Res.string.ios_local_network_found)
        LocalNetworkPhase.NOT_FOUND -> stringResource(Res.string.ios_local_network_not_found)
    }
    val tone = if (phase == LocalNetworkPhase.NOT_FOUND) Tone.WARNING else Tone.INFO
    val action = if (phase == LocalNetworkPhase.IDLE || phase == LocalNetworkPhase.NOT_FOUND) {
        CardAction(stringResource(Res.string.ios_local_network_find), onFind)
    } else {
        null
    }
    StatusCard(title = stringResource(Res.string.ios_local_network_title), body = body, tone = tone, action = action)
}

/** The colour of the status card for [headline]: calm for what runs, a warning for what needs the user. */
private fun toneOf(headline: Headline): Tone = when (headline) {
    Headline.NeedsPhotos, Headline.WaitingForWifi, is Headline.Stalled -> Tone.WARNING
    is Headline.Failed -> Tone.ERROR
    is Headline.Done -> Tone.OK
    else -> Tone.INFO
}

/** The one button on the status card, where the headline has a step the user can take. */
@Composable
private fun actionOf(headline: Headline, model: SenderModel, actions: AppActions, onPair: () -> Unit): CardAction? =
    when (headline) {
        Headline.NotPaired -> CardAction(stringResource(Res.string.ios_home_pair_now), onPair)

        Headline.NeedsPhotos -> if (model.ui.value.photoAccess == PhotoAccess.DENIED) {
            CardAction(stringResource(Res.string.ios_home_open_settings), actions::openSettings)
        } else {
            CardAction(stringResource(Res.string.ios_home_allow_access), model::requestAccess)
        }

        Headline.LimitedPhotos -> CardAction(stringResource(Res.string.ios_home_choose_photos), actions::choosePhotos)

        is Headline.Failed, is Headline.Stalled -> CardAction(stringResource(Res.string.ios_try_again), model::syncNow)

        else -> null
    }
