/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
@file:Suppress("DEPRECATION") // New ListItem overload not in CMP Material3 1.9.0 yet; remove once it is.

package io.github.danyk20.mediasync.feature.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import dev.zacsweers.metrox.viewmodel.metroViewModel
import io.github.danyk20.mediasync.core.datastore.QuietAlert
import io.github.danyk20.mediasync.core.datastore.SettingsRepository
import io.github.danyk20.mediasync.core.designsystem.component.LocalDesktopLayout
import io.github.danyk20.mediasync.core.designsystem.component.LocalIsComputer
import io.github.danyk20.mediasync.core.designsystem.component.MediaSyncTopBar
import io.github.danyk20.mediasync.core.designsystem.component.ResetDialog
import io.github.danyk20.mediasync.core.designsystem.component.deviceText
import io.github.danyk20.mediasync.core.designsystem.generated.resources.Res as DesignSystemRes
import io.github.danyk20.mediasync.core.designsystem.generated.resources.reset_mediasync
import io.github.danyk20.mediasync.core.designsystem.theme.MediaSyncTheme
import io.github.danyk20.mediasync.core.diagnostics.Area
import io.github.danyk20.mediasync.core.diagnostics.Diagnostics
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.core.model.LogSize
import io.github.danyk20.mediasync.core.model.Release
import io.github.danyk20.mediasync.core.model.isNewer
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.Res
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_animation_intro
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_animation_switch
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_animation_title
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_done
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_log_intro
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_log_intro_computer
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_log_size
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_log_size_hint
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_log_size_invalid
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_log_size_save
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_log_title
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_login_intro
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_login_intro_computer
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_login_intro_sender
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_login_not_installed
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_login_switch
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_login_title
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_manual_only_description
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_manual_only_description_computer
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_manual_only_title
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_notifications_intro
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_notifications_switch
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_notifications_title
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_quiet_days
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_quiet_description
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_quiet_title
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_reset_intro
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_reset_intro_computer
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_reset_title
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_title
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_cancel
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_check
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_checking
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_download
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_downloading
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_downloading_unknown
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_failed
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_install_failed
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_installed
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_installing
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_installing_computer
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_latest
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_newer
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_note
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_open_settings
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_permission
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_title
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_try_again
import io.github.danyk20.mediasync.feature.diagnostics.generated.resources.settings_updates_update_now
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

data class SettingsUiState(
    /** The diagnostic log's size as the user types it, in MB. */
    val logSize: String = "",
    /** The size kept now, in MB. */
    val savedLogSize: String = "",
    /** [logSize] isn't a size from 0.1 to 1024 MB. */
    val logSizeInvalid: Boolean = false,
    /** A sending phone folds each file it sends into a paper airplane, while the user watches a sync they started. */
    val sendAnimation: Boolean = true,
    /** A sending device syncs only when the user asks: no scheduled or folder-change syncs. */
    val manualSyncOnly: Boolean = false,
    /** A receiving device tells the user when a paired sending phone hasn't synced for [quietAlertDays] days. */
    val quietAlert: Boolean = true,
    /** The quiet spell the alert counts: one of [QuietAlert.DAY_CHOICES]. */
    val quietAlertDays: Int = QuietAlert.DEFAULT_DAYS,
    /** Installed from GitHub only: from Google Play, Play updates it. */
    val updates: UpdatesUi? = null,
    /** A computer only: whether MediaSync starts at login. `null` where there is no such setting. */
    val startAtLogin: StartAtLoginState? = null,
    /** This device sends (producer role): the start-at-login text says what it sends. */
    val sends: Boolean = false,
    /** This device receives (consumer role): the quiet-sender alert is for it. */
    val receives: Boolean = false,
    /** A computer only: whether it shows notifications. `null` where there is no such setting. */
    val notifications: Boolean? = null,
) {
    /** A valid size that isn't the one kept now. */
    val canSaveLogSize: Boolean get() = !logSizeInvalid && logSize.isNotBlank() && logSize != savedLogSize
}

/**
 * This copy's version, how checking GitHub for a newer one went, and the update's progress. [canInstall]: the newer
 * release can be installed here; otherwise the screen offers only its download page.
 */
data class UpdatesUi(
    val installed: String,
    val check: UpdateCheck = UpdateCheck.Idle,
    val canInstall: Boolean = false,
    val progress: UpdateProgress = UpdateProgress.Idle,
)

/** What the updates section does when the user taps. */
data class UpdateActions(
    val check: () -> Unit,
    val install: () -> Unit,
    val cancel: () -> Unit,
    val openPermissionSettings: () -> Unit,
    val openRelease: (String) -> Unit,
) {
    companion object {
        /** Does nothing: the preview and screens without updates. */
        val None = UpdateActions({}, {}, {}, {}, {})
    }
}

sealed interface UpdateCheck {
    data object Idle : UpdateCheck

    data object Checking : UpdateCheck

    data object Latest : UpdateCheck

    data class Newer(val release: Release) : UpdateCheck

    data object Failed : UpdateCheck
}

@ViewModelKey
@ContributesIntoMap(AppScope::class)
@Inject
@Suppress("TooManyFunctions") // One function for each setting, and one for each update action.
class SettingsViewModel(
    private val settings: SettingsRepository,
    private val releases: Releases,
    private val updater: AppUpdater,
    private val startup: LoginStartup,
    private val notificationsSetting: NotificationsSetting,
) : ViewModel() {
    private val state = MutableStateFlow(SettingsUiState(updates = initialUpdates()))
    val uiState: StateFlow<SettingsUiState> = state.asStateFlow()

    /**
     * This copy's update state when Settings opens. An update still downloading or installing (or failed) comes back as
     * the newer release it installs, so the screen shows its buttons again instead of only *Check for updates*.
     */
    private fun initialUpdates(): UpdatesUi? {
        if (releases.fromPlay()) return null
        val running = updater.installing.value ?: return UpdatesUi(releases.installed())
        return UpdatesUi(releases.installed(), UpdateCheck.Newer(running), canInstall = true)
    }

    /** The user changed the size without saving it: a newly stored size doesn't replace what they typed. */
    private var editing = false

    init {
        viewModelScope.launch {
            updater.progress.collect { progress ->
                state.update { it.copy(updates = it.updates?.copy(progress = progress)) }
            }
        }
        viewModelScope.launch {
            settings.diagnosticsLogBytes.collect { bytes ->
                val saved = LogSize.megabytes(bytes)
                state.update {
                    if (editing) it.copy(savedLogSize = saved) else it.copy(logSize = saved, savedLogSize = saved)
                }
            }
        }
        viewModelScope.launch {
            settings.sendAnimation.collect { on -> state.update { it.copy(sendAnimation = on) } }
        }
        viewModelScope.launch {
            settings.manualSyncOnly.collect { on -> state.update { it.copy(manualSyncOnly = on) } }
        }
        viewModelScope.launch {
            settings.quietAlert.collect { on -> state.update { it.copy(quietAlert = on) } }
        }
        viewModelScope.launch {
            settings.quietAlertDays.collect { days -> state.update { it.copy(quietAlertDays = days) } }
        }
        viewModelScope.launch { state.update { it.copy(startAtLogin = startup.state()) } }
        viewModelScope.launch { state.update { it.copy(notifications = notificationsSetting.enabled()) } }
        viewModelScope.launch {
            settings.role.collect { role ->
                state.update { it.copy(sends = role == DeviceRole.PRODUCER, receives = role == DeviceRole.CONSUMER) }
            }
        }
    }

    fun onStartAtLoginChange(on: Boolean) {
        viewModelScope.launch { state.update { it.copy(startAtLogin = startup.set(on)) } }
    }

    fun onNotificationsChange(on: Boolean) {
        viewModelScope.launch { state.update { it.copy(notifications = notificationsSetting.set(on)) } }
    }

    fun onSendAnimationChange(on: Boolean) {
        state.update { it.copy(sendAnimation = on) }
        viewModelScope.launch { settings.setSendAnimation(on) }
    }

    fun onManualSyncOnlyChange(on: Boolean) {
        state.update { it.copy(manualSyncOnly = on) }
        viewModelScope.launch { settings.setManualSyncOnly(on) }
    }

    fun onQuietAlertChange(on: Boolean) {
        state.update { it.copy(quietAlert = on) }
        viewModelScope.launch { settings.setQuietAlert(on) }
    }

    fun onQuietAlertDaysChange(days: Int) {
        state.update { it.copy(quietAlertDays = days) }
        viewModelScope.launch { settings.setQuietAlertDays(days) }
    }

    fun onLogSizeChange(text: String) {
        editing = true
        state.update { it.copy(logSize = text, logSizeInvalid = LogSize.parseMegabytes(text) == null) }
    }

    /** Keeps the typed size from now on; a smaller one drops the oldest entries at once. */
    fun saveLogSize() {
        val bytes = LogSize.parseMegabytes(state.value.logSize)
        if (bytes == null) {
            state.update { it.copy(logSizeInvalid = true) }
            return
        }
        editing = false
        state.update { it.copy(logSize = LogSize.megabytes(bytes), logSizeInvalid = false) }
        viewModelScope.launch {
            settings.setDiagnosticsLogBytes(bytes)
            Diagnostics.log(Area.APP, "Diagnostic log size set to ${LogSize.megabytes(bytes)} MB")
        }
    }

    /** Asks GitHub for the latest release, only when the user taps *Check for updates*. */
    fun checkForUpdates() {
        val updates = state.value.updates?.takeIf { it.check != UpdateCheck.Checking } ?: return
        val installed = updates.installed
        state.update { it.copy(updates = it.updates?.copy(check = UpdateCheck.Checking)) }
        viewModelScope.launch {
            val latest = releases.latest()
            val check = when {
                latest == null -> UpdateCheck.Failed
                isNewer(latest.version, installed) -> UpdateCheck.Newer(latest)
                else -> UpdateCheck.Latest
            }
            val canInstall = (check as? UpdateCheck.Newer)?.let { updater.canInstall(it.release) } ?: false
            // Only this result changes: progress that arrived while the request ran is kept.
            state.update { it.copy(updates = it.updates?.copy(check = check, canInstall = canInstall)) }
        }
    }

    /** Downloads and installs the newer release the user tapped *Update now* for. */
    fun installUpdate() {
        val release = (state.value.updates?.check as? UpdateCheck.Newer)?.release ?: return
        updater.install(release)
    }

    /** Stops the download the user cancelled. */
    fun cancelUpdate() = updater.cancel()

    /** Opens the Android setting that lets MediaSync install apps. */
    fun openPermissionSettings() = updater.openPermissionSettings()
}

@Composable
fun SettingsRoute(onDone: () -> Unit, modifier: Modifier = Modifier, viewModel: SettingsViewModel = metroViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reset = rememberResetMediaSync()
    val links = LocalUriHandler.current
    SettingsScreen(
        state = state,
        onLogSizeChange = viewModel::onLogSizeChange,
        onSaveLogSize = viewModel::saveLogSize,
        onSendAnimation = viewModel::onSendAnimationChange,
        onManualSyncOnly = viewModel::onManualSyncOnlyChange,
        onQuietAlert = viewModel::onQuietAlertChange,
        onQuietAlertDays = viewModel::onQuietAlertDaysChange,
        onStartAtLogin = viewModel::onStartAtLoginChange,
        onNotifications = viewModel::onNotificationsChange,
        updateActions = UpdateActions(
            check = viewModel::checkForUpdates,
            install = viewModel::installUpdate,
            cancel = viewModel::cancelUpdate,
            openPermissionSettings = viewModel::openPermissionSettings,
            openRelease = { links.openUri(it) },
        ),
        onReset = reset,
        onDone = onDone,
        modifier = modifier,
    )
}

/**
 * *Settings* (docs/PLAN.md §3.3), from ⋮ on the home screens: how much of the diagnostic log is kept, the sending
 * animation, updates for a copy installed from GitHub, and *Reset MediaSync*, which asks first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onLogSizeChange: (String) -> Unit,
    onSaveLogSize: () -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    updateActions: UpdateActions = UpdateActions.None,
    onSendAnimation: (Boolean) -> Unit = {},
    onManualSyncOnly: (Boolean) -> Unit = {},
    onQuietAlert: (Boolean) -> Unit = {},
    onQuietAlertDays: (Int) -> Unit = {},
    onStartAtLogin: (Boolean) -> Unit = {},
    onNotifications: (Boolean) -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            MediaSyncTopBar(
                title = { Text(stringResource(Res.string.settings_title)) },
                actions = {
                    if (!LocalDesktopLayout.current) {
                        TextButton(onClick = onDone) {
                            Text(stringResource(Res.string.settings_done))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LogSizeSection(state, onLogSizeChange, onSaveLogSize)
            if (state.sends) {
                HorizontalDivider()
                ManualSyncOnlySection(state.manualSyncOnly, onManualSyncOnly)
            }
            if (state.receives) {
                HorizontalDivider()
                QuietAlertSection(state.quietAlert, state.quietAlertDays, onQuietAlert, onQuietAlertDays)
            }
            // The animation plays over a phone's send only: a computer has none to play it over.
            if (!LocalIsComputer.current) {
                HorizontalDivider()
                SendAnimationSection(state.sendAnimation, onSendAnimation)
            }
            state.startAtLogin?.let {
                HorizontalDivider()
                StartAtLoginSection(it, state.sends, onStartAtLogin)
            }
            state.notifications?.let {
                HorizontalDivider()
                NotificationsSection(it, onNotifications)
            }
            state.updates?.let {
                HorizontalDivider()
                UpdatesSection(it, updateActions)
            }
            HorizontalDivider()
            ResetSection(onReset)
        }
    }
}

/** How much of the diagnostic log is kept: typed in MB; when full, the oldest entries make room. */
@Composable
private fun LogSizeSection(state: SettingsUiState, onChange: (String) -> Unit, onSave: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(Res.string.settings_log_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(deviceText(Res.string.settings_log_intro, Res.string.settings_log_intro_computer)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = state.logSize,
            onValueChange = onChange,
            label = { Text(stringResource(Res.string.settings_log_size)) },
            supportingText = {
                val text = when {
                    state.logSizeInvalid -> Res.string.settings_log_size_invalid
                    else -> Res.string.settings_log_size_hint
                }
                Text(stringResource(text))
            },
            isError = state.logSizeInvalid,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (state.canSaveLogSize) onSave() }),
            // On the desktop the field is a short box, not the whole pane.
            modifier = if (LocalDesktopLayout.current) Modifier.widthIn(max = 320.dp) else Modifier.fillMaxWidth(),
        )
        Button(onClick = onSave, enabled = state.canSaveLogSize) {
            Text(stringResource(Res.string.settings_log_size_save))
        }
    }
}

/** A sending device's *Manual sync only* (docs/PLAN.md §10.2): it syncs only when the user asks. */
@Composable
private fun ManualSyncOnlySection(on: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        // The whole row toggles, and reads out as one switch.
        modifier = Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange),
        headlineContent = { Text(stringResource(Res.string.settings_manual_only_title)) },
        supportingContent = {
            Text(
                stringResource(
                    deviceText(
                        Res.string.settings_manual_only_description,
                        Res.string.settings_manual_only_description_computer,
                    ),
                ),
            )
        },
        trailingContent = { Switch(checked = on, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** A receiving device's *Tell me when a device stops syncing*: on, and how many quiet days count. */
@Composable
private fun QuietAlertSection(on: Boolean, days: Int, onChange: (Boolean) -> Unit, onDaysChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ListItem(
            // The whole row toggles, and reads out as one switch.
            modifier = Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange),
            headlineContent = { Text(stringResource(Res.string.settings_quiet_title)) },
            supportingContent = { Text(stringResource(Res.string.settings_quiet_description)) },
            trailingContent = { Switch(checked = on, onCheckedChange = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
        if (on) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.selectableGroup(),
            ) {
                QuietAlert.DAY_CHOICES.forEach { choice ->
                    FilterChip(
                        selected = choice == days,
                        onClick = { onDaysChange(choice) },
                        label = { Text(pluralStringResource(Res.plurals.settings_quiet_days, choice, choice)) },
                    )
                }
            }
        }
    }
}

/** The sending animation (docs/PLAN.md §3.3): a paper airplane for each file a sync the user started sends. */
@Composable
private fun SendAnimationSection(on: Boolean, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(Res.string.settings_animation_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        ListItem(
            // The whole row toggles, and reads out as one switch.
            modifier = Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange),
            headlineContent = { Text(stringResource(Res.string.settings_animation_switch)) },
            supportingContent = { Text(stringResource(Res.string.settings_animation_intro)) },
            trailingContent = { Switch(checked = on, onCheckedChange = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

/** A computer's *Start at login*: on by default once installed; a copy that is not installed says why it cannot. */
@Composable
private fun StartAtLoginSection(login: StartAtLoginState, sends: Boolean, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(Res.string.settings_login_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        ListItem(
            modifier = if (login.canChange) {
                Modifier.toggleable(value = login.on, role = Role.Switch, onValueChange = onChange)
            } else {
                Modifier
            },
            headlineContent = { Text(stringResource(Res.string.settings_login_switch)) },
            supportingContent = {
                val intro = if (sends) {
                    Res.string.settings_login_intro_sender
                } else {
                    deviceText(Res.string.settings_login_intro, Res.string.settings_login_intro_computer)
                }
                val why = Res.string.settings_login_not_installed
                Text(stringResource(if (login.canChange) intro else why))
            },
            trailingContent = { Switch(checked = login.on, onCheckedChange = null, enabled = login.canChange) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

/** A computer's notifications: on by default; off, MediaSync shows none. */
@Composable
private fun NotificationsSection(on: Boolean, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(Res.string.settings_notifications_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        ListItem(
            modifier = Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange),
            headlineContent = { Text(stringResource(Res.string.settings_notifications_switch)) },
            supportingContent = { Text(stringResource(Res.string.settings_notifications_intro)) },
            trailingContent = { Switch(checked = on, onCheckedChange = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

/** A copy installed from GitHub: its version, and a check for a newer one, only when asked (docs/PLAN.md §14.4). */
@Composable
private fun UpdatesSection(updates: UpdatesUi, actions: UpdateActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(Res.string.settings_updates_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(Res.string.settings_updates_installed, updates.installed))
        when (val check = updates.check) {
            UpdateCheck.Idle -> OutlinedButton(onClick = actions.check) {
                Text(stringResource(Res.string.settings_updates_check))
            }

            UpdateCheck.Checking -> Text(stringResource(Res.string.settings_updates_checking))

            UpdateCheck.Latest -> Text(stringResource(Res.string.settings_updates_latest))

            is UpdateCheck.Newer -> NewerRelease(check.release, updates, actions)

            UpdateCheck.Failed -> {
                Text(stringResource(Res.string.settings_updates_failed), color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = actions.check) { Text(stringResource(Res.string.settings_updates_check)) }
            }
        }
        Text(
            text = stringResource(Res.string.settings_updates_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * A newer release. Where the app can install it, the buttons follow the update's [UpdateProgress]; elsewhere, and only
 * then, the download page is the way to get it.
 */
@Composable
private fun NewerRelease(release: Release, updates: UpdatesUi, actions: UpdateActions) {
    Text(stringResource(Res.string.settings_updates_newer, release.version))
    if (!updates.canInstall) {
        Button(onClick = { actions.openRelease(release.url) }) {
            Text(stringResource(Res.string.settings_updates_download))
        }
        return
    }
    when (val progress = updates.progress) {
        UpdateProgress.Idle -> Button(onClick = actions.install) {
            Text(stringResource(Res.string.settings_updates_update_now))
        }

        is UpdateProgress.Downloading -> Downloading(progress.percent, actions.cancel)

        UpdateProgress.Installing -> Text(
            stringResource(
                if (LocalIsComputer.current) {
                    Res.string.settings_updates_installing_computer
                } else {
                    Res.string.settings_updates_installing
                },
            ),
        )

        UpdateProgress.NeedsPermission -> {
            Text(stringResource(Res.string.settings_updates_permission))
            Button(onClick = actions.openPermissionSettings) {
                Text(stringResource(Res.string.settings_updates_open_settings))
            }
            OutlinedButton(onClick = actions.install) { Text(stringResource(Res.string.settings_updates_update_now)) }
        }

        UpdateProgress.Failed -> {
            Text(stringResource(Res.string.settings_updates_install_failed), color = MaterialTheme.colorScheme.error)
            Button(onClick = actions.install) { Text(stringResource(Res.string.settings_updates_try_again)) }
            OutlinedButton(onClick = { actions.openRelease(release.url) }) {
                Text(stringResource(Res.string.settings_updates_download))
            }
        }
    }
}

/** The download so far: a bar that fills when the size is known, and Cancel. */
@Composable
private fun Downloading(percent: Int?, onCancel: () -> Unit) {
    if (percent == null) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Text(stringResource(Res.string.settings_updates_downloading_unknown))
    } else {
        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(Res.string.settings_updates_downloading, "$percent%"))
    }
    TextButton(onClick = onCancel) { Text(stringResource(Res.string.settings_updates_cancel)) }
}

/** *Reset MediaSync*: asks first, and says what it removes and what stays. */
@Composable
private fun ResetSection(onReset: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(Res.string.settings_reset_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(
                deviceText(Res.string.settings_reset_intro, Res.string.settings_reset_intro_computer),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            onClick = { confirm = true },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
            Text(stringResource(DesignSystemRes.string.reset_mediasync))
        }
    }
    if (confirm) {
        ResetDialog(
            onReset = {
                confirm = false
                onReset()
            },
            onCancel = { confirm = false },
        )
    }
}

@Preview
@Composable
private fun SettingsScreenPreview() {
    MediaSyncTheme(dynamicColor = false) {
        SettingsScreen(
            state = SettingsUiState(logSize = "1", savedLogSize = "1", updates = UpdatesUi("0.9.6")),
            onLogSizeChange = {},
            onSaveLogSize = {},
            onReset = {},
            onDone = {},
        )
    }
}
