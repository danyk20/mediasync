/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_nav_home
import io.github.danyk20.mediasync.ios.generated.resources.ios_nav_settings
import io.github.danyk20.mediasync.ios.model.AppModel
import io.github.danyk20.mediasync.ios.model.Screen
import io.github.danyk20.mediasync.ios.ui.HomeScreen
import io.github.danyk20.mediasync.ios.ui.PairingScreen
import io.github.danyk20.mediasync.ios.ui.SettingsScreen
import org.jetbrains.compose.resources.stringResource

/**
 * The root of the iPhone app: the screen the [model] shows. [camera] is the platform's camera view for the pairing
 * screen; it reports each code it reads to its `onCode`.
 */
@Composable
fun App(
    model: AppModel,
    clipboard: ClipboardReader,
    actions: AppActions,
    camera: @Composable (onCode: (String) -> Unit) -> Unit,
) {
    MaterialTheme {
        Surface {
            val screen by model.navigator.screen.collectAsState()
            val paired = model.sender.ui.collectAsState().value.receiverName != null
            val toHome: () -> Unit = { model.navigator.open(Screen.HOME) }
            val navBar: @Composable () -> Unit = {
                NavBar(onHome = toHome, onSettings = { model.navigator.open(Screen.SETTINGS) })
            }
            when (screen) {
                Screen.HOME -> HomeScreen(
                    model = model.sender,
                    localNetwork = model.localNetwork,
                    actions = actions,
                    onPair = { model.navigator.open(Screen.PAIRING) },
                    bottomBar = navBar,
                )

                Screen.PAIRING -> PairingScreen(
                    model = model.pairing,
                    clipboard = clipboard,
                    camera = camera,
                    onBack = if (paired) toHome else null,
                )

                Screen.SETTINGS -> SettingsScreen(
                    model = model.settings,
                    updates = model.updates,
                    actions = actions,
                    clipboard = clipboard,
                    bottomBar = navBar,
                )
            }
        }
    }
}

/** The two places a user goes from the top level: Home and Settings. */
@Composable
private fun NavBar(onHome: () -> Unit, onSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        TextButton(onClick = onHome) { Text(stringResource(Res.string.ios_nav_home)) }
        TextButton(onClick = onSettings) { Text(stringResource(Res.string.ios_nav_settings)) }
    }
}
