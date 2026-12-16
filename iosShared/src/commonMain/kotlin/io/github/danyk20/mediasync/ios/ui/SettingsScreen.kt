/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendingOrder
import io.github.danyk20.mediasync.ios.AppActions
import io.github.danyk20.mediasync.ios.ClipboardReader
import io.github.danyk20.mediasync.ios.components.LabeledRow
import io.github.danyk20.mediasync.ios.components.NoticeBanner
import io.github.danyk20.mediasync.ios.components.ScreenScaffold
import io.github.danyk20.mediasync.ios.components.Tone
import io.github.danyk20.mediasync.ios.formatDay
import io.github.danyk20.mediasync.ios.generated.resources.Res
import io.github.danyk20.mediasync.ios.generated.resources.ios_cancel
import io.github.danyk20.mediasync.ios.generated.resources.ios_items
import io.github.danyk20.mediasync.ios.generated.resources.ios_ok
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_about
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_updates
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_updates_check
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_updates_checking
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_updates_failed
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_updates_latest
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_updates_newer
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_updates_note
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_updates_page
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_updates_with
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_background_charging
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_background_charging_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_copy_diagnostics
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_device_name
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_device_name_hint
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_device_name_label
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_device_name_save
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_diagnostics
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_diagnostics_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_diagnostics_copied
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_forget_action
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_forget_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_forget_receiver
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_forget_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_manual_only
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_manual_only_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_mobile_data
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_mobile_data_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_not_paired_row
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_order_automatic
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_order_automatic_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_order_newest
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_order_newest_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_order_oldest
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_order_oldest_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_photo_details
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_photo_keep
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_photo_keep_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_photo_remove_all
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_photo_remove_all_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_photo_remove_location
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_photo_remove_location_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_range_any_day
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_range_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_range_choose
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_range_clear
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_range_from
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_range_invalid
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_range_section
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_range_until
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_receiver_name
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_receiver_section
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_sending_order
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_source_albums
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_source_albums_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_source_all
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_source_all_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_source_no_albums
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_source_none_chosen
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_source_screenshots
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_source_screenshots_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_source_section
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_sync_on_open
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_sync_on_open_body
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_title
import io.github.danyk20.mediasync.ios.generated.resources.ios_settings_version
import io.github.danyk20.mediasync.ios.model.SettingsModel
import io.github.danyk20.mediasync.ios.model.UpdateModel
import io.github.danyk20.mediasync.ios.model.UpdateState
import io.github.danyk20.mediasync.platform.ios.PhotoAlbum
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The settings screen: the receiving device (and forgetting it), the photo details and sending order, the name this
 * iPhone shows, sync at app start, the version, and the diagnostic log to copy for a report.
 */
@Composable
fun SettingsScreen(
    model: SettingsModel,
    updates: UpdateModel,
    actions: AppActions,
    clipboard: ClipboardReader,
    bottomBar: @Composable () -> Unit,
) {
    val details by model.photoDetails.collectAsState()
    val order by model.sendingOrder.collectAsState()
    val receiver by model.receiver.collectAsState()
    val name by model.deviceName.collectAsState()
    var copied by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    ScreenScaffold(title = stringResource(Res.string.ios_settings_title), onBack = null, bottomBar = bottomBar) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            ReceiverSection(receiver = receiver, onForget = { confirmForget = true })
            PhotoDetailsSection(selected = details, onSelect = model::setPhotoDetails)
            SendingOrderSection(selected = order, onSelect = model::setSendingOrder)
            SourceSection(model)
            DeviceNameSection(name = name, onRename = model::renameDevice)
            SyncRows(model)
            MobileDataRow(model)
            Section(stringResource(Res.string.ios_settings_about)) {
                LabeledRow(stringResource(Res.string.ios_settings_version), model.appVersion)
            }
            UpdatesSection(updates = updates, actions = actions)
            DiagnosticsSection(
                copied = copied,
                onCopy = {
                    clipboard.copy(model.diagnostics())
                    copied = true
                },
            )
        }
    }
    receiver?.let { receiverName ->
        if (confirmForget) {
            AlertDialog(
                onDismissRequest = { confirmForget = false },
                title = { Text(stringResource(Res.string.ios_settings_forget_title, receiverName)) },
                text = { Text(stringResource(Res.string.ios_settings_forget_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmForget = false
                        model.forgetReceiver()
                    }) { Text(stringResource(Res.string.ios_settings_forget_action)) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmForget = false }) { Text(stringResource(Res.string.ios_cancel)) }
                },
            )
        }
    }
}

/** A titled group of rows. */
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        content()
    }
}

@Composable
private fun ReceiverSection(receiver: String?, onForget: () -> Unit) =
    Section(stringResource(Res.string.ios_settings_receiver_section)) {
        LabeledRow(
            stringResource(Res.string.ios_settings_receiver_name),
            receiver ?: stringResource(Res.string.ios_settings_not_paired_row),
        )
        if (receiver != null) {
            OutlinedButton(onClick = onForget, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.ios_settings_forget_receiver))
            }
        }
    }

@Composable
private fun PhotoDetailsSection(selected: PhotoDetails, onSelect: (PhotoDetails) -> Unit) =
    Section(stringResource(Res.string.ios_settings_photo_details)) {
        OptionRow(
            selected == PhotoDetails.KEEP_ALL,
            stringResource(Res.string.ios_settings_photo_keep),
            stringResource(Res.string.ios_settings_photo_keep_body),
        ) {
            onSelect(PhotoDetails.KEEP_ALL)
        }
        OptionRow(
            selected == PhotoDetails.REMOVE_LOCATION,
            stringResource(Res.string.ios_settings_photo_remove_location),
            stringResource(Res.string.ios_settings_photo_remove_location_body),
        ) {
            onSelect(PhotoDetails.REMOVE_LOCATION)
        }
        OptionRow(
            selected == PhotoDetails.REMOVE_ALL,
            stringResource(Res.string.ios_settings_photo_remove_all),
            stringResource(Res.string.ios_settings_photo_remove_all_body),
        ) {
            onSelect(PhotoDetails.REMOVE_ALL)
        }
    }

@Composable
private fun SendingOrderSection(selected: SendingOrder, onSelect: (SendingOrder) -> Unit) =
    Section(stringResource(Res.string.ios_settings_sending_order)) {
        OptionRow(
            selected == SendingOrder.AUTOMATIC,
            stringResource(Res.string.ios_settings_order_automatic),
            stringResource(Res.string.ios_settings_order_automatic_body),
        ) {
            onSelect(SendingOrder.AUTOMATIC)
        }
        OptionRow(
            selected == SendingOrder.NEWEST_FIRST,
            stringResource(Res.string.ios_settings_order_newest),
            stringResource(Res.string.ios_settings_order_newest_body),
        ) {
            onSelect(SendingOrder.NEWEST_FIRST)
        }
        OptionRow(
            selected == SendingOrder.OLDEST_FIRST,
            stringResource(Res.string.ios_settings_order_oldest),
            stringResource(Res.string.ios_settings_order_oldest_body),
        ) {
            onSelect(SendingOrder.OLDEST_FIRST)
        }
    }

/**
 * What is sent from the library: everything, or only the albums ticked; screenshots can be left out. The days to send
 * are below. The albums are read each time the section opens.
 */
@Composable
private fun SourceSection(model: SettingsModel) {
    val filter by model.source.sourceFilter.collectAsState()
    val albums by model.source.albums.collectAsState()
    LaunchedEffect(Unit) { model.source.refreshAlbums() }
    val chosen = filter.albumIds
    Section(stringResource(Res.string.ios_settings_source_section)) {
        OptionRow(
            selected = chosen == null,
            label = stringResource(Res.string.ios_settings_source_all),
            body = stringResource(Res.string.ios_settings_source_all_body),
            onSelect = model.source::chooseAllPhotos,
        )
        OptionRow(
            selected = chosen != null,
            label = stringResource(Res.string.ios_settings_source_albums),
            body = stringResource(Res.string.ios_settings_source_albums_body),
            onSelect = model.source::chooseAlbums,
        )
        if (chosen != null) AlbumRows(albums = albums, chosen = chosen, onToggle = model.source::toggleAlbum)
        SwitchRow(
            label = stringResource(Res.string.ios_settings_source_screenshots),
            body = stringResource(Res.string.ios_settings_source_screenshots_body),
            on = filter.excludeScreenshots,
            onChange = model.source::setExcludeScreenshots,
        )
    }
    DateRangeSection(model)
}

/** The albums to tick, each with its count; an empty list says why there are none. */
@Composable
private fun AlbumRows(albums: List<PhotoAlbum>, chosen: Set<String>, onToggle: (String) -> Unit) {
    if (albums.isEmpty()) {
        Text(stringResource(Res.string.ios_settings_source_no_albums), style = MaterialTheme.typography.bodyMedium)
    }
    albums.forEach { album ->
        val ticked = album.id in chosen
        Row(
            modifier = Modifier.fillMaxWidth()
                .toggleable(value = ticked, role = Role.Checkbox, onValueChange = { onToggle(album.id) }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = ticked, onCheckedChange = null)
            Column(Modifier.padding(start = 8.dp).weight(1f)) {
                Text(album.title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    pluralStringResource(Res.plurals.ios_items, album.itemCount, album.itemCount),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    if (chosen.isEmpty()) NoticeBanner(stringResource(Res.string.ios_settings_source_none_chosen), Tone.INFO)
}

private const val MILLIS_PER_DAY = 86_400_000L

/** The first and last day to send: each shows its day or "Any day", with buttons to choose or clear it. */
@Composable
private fun DateRangeSection(model: SettingsModel) {
    val range by model.source.range.collectAsState()
    val invalid by model.source.rangeInvalid.collectAsState()
    Section(stringResource(Res.string.ios_settings_range_section)) {
        Text(stringResource(Res.string.ios_settings_range_body), style = MaterialTheme.typography.bodyMedium)
        DateRow(
            label = stringResource(Res.string.ios_settings_range_from),
            day = range.from,
            onPick = model.source::setRangeFrom,
        )
        DateRow(
            label = stringResource(Res.string.ios_settings_range_until),
            day = range.until,
            onPick = model.source::setRangeUntil,
        )
        if (invalid) NoticeBanner(stringResource(Res.string.ios_settings_range_invalid), Tone.WARNING)
    }
}

/**
 * One day of the range: its [label] and value read as one, then a button to pick a day with a date picker, and one to
 * clear it. [onPick] gets null when the day is cleared.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRow(label: String, day: LocalDate?, onPick: (LocalDate?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val value = day?.let { formatDay(it) } ?: stringResource(Res.string.ios_settings_range_any_day)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = { picking = true }) { Text(stringResource(Res.string.ios_settings_range_choose)) }
        if (day != null) {
            TextButton(onClick = { onPick(null) }) { Text(stringResource(Res.string.ios_settings_range_clear)) }
        }
    }
    if (picking) {
        val state =
            rememberDatePickerState(
                initialSelectedDateMillis = day?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds(),
            )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    picking = false
                    // The picker reports midnight UTC of the chosen day, so the day is read in UTC.
                    state.selectedDateMillis?.let { millis ->
                        onPick(LocalDate.fromEpochDays((millis / MILLIS_PER_DAY).toInt()))
                    }
                }) { Text(stringResource(Res.string.ios_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(Res.string.ios_cancel)) }
            },
        ) {
            DatePicker(state = state)
        }
    }
}

/** The name field: the user's own name for this iPhone, saved with the button; empty means the default. */
@Composable
private fun DeviceNameSection(name: String, onRename: (String) -> Unit) =
    Section(stringResource(Res.string.ios_settings_device_name)) {
        var text by remember(name) { mutableStateOf(name) }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(Res.string.ios_settings_device_name_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(Res.string.ios_settings_device_name_hint), style = MaterialTheme.typography.bodySmall)
        Button(onClick = {
            onRename(text)
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.ios_settings_device_name_save)) }
    }

/** The switch that lets internet sync use mobile data: the shared setting, off at first. */
@Composable
private fun MobileDataRow(model: SettingsModel) {
    val on by model.internetOverMobileData.collectAsState()
    SwitchRow(
        label = stringResource(Res.string.ios_settings_mobile_data),
        body = stringResource(Res.string.ios_settings_mobile_data_body),
        on = on,
        onChange = model::setInternetOverMobileData,
    )
}

/** One on/off choice: its [label] and what it does, with a switch. */
@Composable
private fun SyncRows(model: SettingsModel) {
    val manualOnly by model.manualSyncOnly.collectAsState()
    val syncOn by model.syncOnOpen.collectAsState()
    val chargingOnly by model.backgroundOnlyWhileCharging.collectAsState()
    SwitchRow(
        label = stringResource(Res.string.ios_settings_manual_only),
        body = stringResource(Res.string.ios_settings_manual_only_body),
        on = manualOnly,
        onChange = model::setManualSyncOnly,
    )
    // Manual sync only leaves these two with nothing to do, so they are shown but cannot change.
    SwitchRow(
        label = stringResource(Res.string.ios_settings_sync_on_open),
        body = stringResource(Res.string.ios_settings_sync_on_open_body),
        on = syncOn,
        onChange = model::setSyncOnOpen,
        enabled = !manualOnly,
    )
    SwitchRow(
        label = stringResource(Res.string.ios_settings_background_charging),
        body = stringResource(Res.string.ios_settings_background_charging_body),
        on = chargingOnly,
        onChange = model::setBackgroundOnlyWhileCharging,
        enabled = !manualOnly,
    )
}

@Composable
private fun SwitchRow(label: String, body: String, on: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) =
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(body, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }

/**
 * Updates from GitHub, asked for only when the user taps. iPhones can't install an app themselves: a newer version is
 * handed to SideStore or AltStore, when one is installed, else the download page (docs/adr/0011-in-app-updates.md).
 */
@Composable
private fun UpdatesSection(updates: UpdateModel, actions: AppActions) {
    val state by updates.update.collectAsState()
    Section(stringResource(Res.string.ios_settings_updates)) {
        when (val current = state) {
            UpdateState.Idle -> OutlinedButton(onClick = updates::check, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.ios_settings_updates_check))
            }

            UpdateState.Checking -> Text(stringResource(Res.string.ios_settings_updates_checking))

            UpdateState.Latest -> Text(stringResource(Res.string.ios_settings_updates_latest))

            UpdateState.Failed -> {
                Text(stringResource(Res.string.ios_settings_updates_failed), color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = updates::check, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.ios_settings_updates_check))
                }
            }

            is UpdateState.Newer -> NewerRelease(current, actions)
        }
        Text(stringResource(Res.string.ios_settings_updates_note), style = MaterialTheme.typography.bodyMedium)
    }
}

/** A newer release: one install button per sideloading app that is installed, else the download page. */
@Composable
private fun NewerRelease(newer: UpdateState.Newer, actions: AppActions) {
    Text(stringResource(Res.string.ios_settings_updates_newer, newer.release.version))
    val ipa = newer.ipaUrl
    if (ipa != null) {
        newer.sideloaders.forEach { sideloader ->
            Button(onClick = { actions.openUrl(sideloader.installLink(ipa)) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.ios_settings_updates_with, sideloader.label))
            }
        }
    }
    if (ipa == null || newer.sideloaders.isEmpty()) {
        OutlinedButton(onClick = { actions.openUrl(newer.release.url) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.ios_settings_updates_page))
        }
    }
}

@Composable
private fun DiagnosticsSection(copied: Boolean, onCopy: () -> Unit) =
    Section(stringResource(Res.string.ios_settings_diagnostics)) {
        Text(stringResource(Res.string.ios_settings_diagnostics_body), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = onCopy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.ios_settings_copy_diagnostics))
        }
        if (copied) NoticeBanner(stringResource(Res.string.ios_settings_diagnostics_copied), Tone.OK)
    }

/** One choice of a radio group: its [label] and what it does, and the tap that picks it. */
@Composable
private fun OptionRow(selected: Boolean, label: String, body: String, onSelect: () -> Unit) = Row(
    modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
    verticalAlignment = Alignment.Top,
) {
    RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(top = 2.dp))
    Column(Modifier.padding(start = 8.dp).weight(1f)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium)
    }
}
