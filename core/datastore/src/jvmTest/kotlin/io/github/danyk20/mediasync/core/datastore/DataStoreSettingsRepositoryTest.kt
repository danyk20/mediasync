/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import io.github.danyk20.mediasync.core.model.DeviceRole
import io.github.danyk20.mediasync.core.model.LogSize
import io.github.danyk20.mediasync.core.model.PhotoDetails
import io.github.danyk20.mediasync.core.model.SendRange
import io.github.danyk20.mediasync.core.model.SendingOrder
import io.github.danyk20.mediasync.core.model.SourcePreset
import io.github.danyk20.mediasync.core.model.SourceSelection
import io.github.danyk20.mediasync.core.model.SyncSchedule
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import okio.Path.Companion.toPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class DataStoreSettingsRepositoryTest {

    @TempDir
    lateinit var tempFolder: Path

    @Test
    fun roleIsNullUntilChosen() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())

        repository.role.first().shouldBeNull()
    }

    @Test
    fun storesTheChosenRole() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())

        repository.setRole(DeviceRole.CONSUMER)

        repository.role.first() shouldBe DeviceRole.CONSUMER
    }

    @Test
    fun changingTheRoleReplacesThePreviousOne() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())

        repository.setRole(DeviceRole.CONSUMER)
        repository.setRole(DeviceRole.PRODUCER)

        repository.role.first() shouldBe DeviceRole.PRODUCER
    }

    @Test
    fun clearingTheRoleAsksAgain() {
        runTest {
            val repository = DataStoreSettingsRepository(dataStore())
            repository.setRole(DeviceRole.PRODUCER)

            repository.clearRole()

            repository.role.first().shouldBeNull()
        }
    }

    @Test
    fun treatsAnUnknownStoredRoleAsNotChosen() = runTest {
        val dataStore = dataStore()
        dataStore.edit { it[DataStoreSettingsRepository.RoleKey] = "ROLE_FROM_A_NEWER_VERSION" }

        DataStoreSettingsRepository(dataStore).role.first().shouldBeNull()
    }

    @Test
    fun sendsTheCameraFolderUntilFoldersAreChosen() = runTest {
        DataStoreSettingsRepository(dataStore()).sourceSelection.first() shouldBe SourceSelection.Default
    }

    @Test
    fun storesAPresetOrHandPickedFolders() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())

        repository.setSourceSelection(SourceSelection(SourcePreset.EVERYTHING))
        repository.sourceSelection.first() shouldBe SourceSelection(SourcePreset.EVERYTHING)

        val chosen = SourceSelection.of(setOf("DCIM/Camera/", "Pictures/Screenshots/"))
        repository.setSourceSelection(chosen)
        repository.sourceSelection.first() shouldBe chosen

        repository.setSourceSelection(SourceSelection.of(emptySet()))
        repository.sourceSelection.first() shouldBe SourceSelection.of(emptySet())
    }

    @Test
    fun choosingAPresetForgetsHandPickedFolders() = runTest {
        val dataStore = dataStore()
        val repository = DataStoreSettingsRepository(dataStore)

        repository.setSourceSelection(SourceSelection.of(setOf("DCIM/Camera/")))
        repository.setSourceSelection(SourceSelection(SourcePreset.CAMERA_AND_SCREENSHOTS))

        repository.sourceSelection.first() shouldBe SourceSelection(SourcePreset.CAMERA_AND_SCREENSHOTS)
        dataStore.data.first()[DataStoreSettingsRepository.SourceFoldersKey] shouldBe emptySet()
    }

    @Test
    fun treatsAnUnknownStoredPresetAsTheDefault() = runTest {
        val dataStore = dataStore()
        dataStore.edit { it[DataStoreSettingsRepository.SourcePresetKey] = "PRESET_FROM_A_NEWER_VERSION" }

        DataStoreSettingsRepository(dataStore).sourceSelection.first() shouldBe SourceSelection.Default
    }

    @Test
    fun theScheduleIsDailyAtThreeUntilChanged() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())

        repository.syncSchedule.first() shouldBe SyncSchedule.Default

        repository.setSyncSchedule(SyncSchedule.EveryHours(4, LocalTime(1, 0)))
        repository.syncSchedule.first() shouldBe SyncSchedule.EveryHours(4, LocalTime(1, 0))
    }

    @Test
    fun anUnreadableStoredScheduleFallsBackToTheDefault() = runTest {
        val dataStore = dataStore()
        dataStore.edit { it[DataStoreSettingsRepository.SyncScheduleKey] = "fortnightly@03:00" }

        DataStoreSettingsRepository(dataStore).syncSchedule.first() shouldBe SyncSchedule.Default
    }

    @Test
    fun photosAreSentWithAllTheirDetailsUntilTheUserChooses() = runTest {
        val dataStore = dataStore()
        val repository = DataStoreSettingsRepository(dataStore)
        repository.photoDetails.first() shouldBe PhotoDetails.KEEP_ALL

        repository.setPhotoDetails(PhotoDetails.REMOVE_LOCATION)
        repository.photoDetails.first() shouldBe PhotoDetails.REMOVE_LOCATION

        dataStore.edit { it[DataStoreSettingsRepository.PhotoDetailsKey] = "FROM_A_NEWER_VERSION" }
        repository.photoDetails.first() shouldBe PhotoDetails.KEEP_ALL
    }

    @Test
    fun everythingIsSentUntilTheUserChoosesDays() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())
        repository.sendRange.first() shouldBe SendRange.Everything

        val firstQuarter = SendRange(LocalDate(2025, 1, 1), LocalDate(2025, 3, 31))
        repository.setSendRange(firstQuarter)
        repository.sendRange.first() shouldBe firstQuarter

        repository.setSendRange(firstQuarter.copy(from = null))
        repository.sendRange.first() shouldBe SendRange(until = LocalDate(2025, 3, 31))

        repository.setSendRange(SendRange.Everything)
        repository.sendRange.first().isEverything shouldBe true
    }

    @Test
    fun thePhoneChoosesTheSendingOrderUntilTheUserDoes() = runTest {
        val dataStore = dataStore()
        val repository = DataStoreSettingsRepository(dataStore)
        repository.sendingOrder.first() shouldBe SendingOrder.AUTOMATIC

        repository.setSendingOrder(SendingOrder.OLDEST_FIRST)
        repository.sendingOrder.first() shouldBe SendingOrder.OLDEST_FIRST

        dataStore.edit { it[DataStoreSettingsRepository.SendingOrderKey] = "FROM_A_NEWER_VERSION" }
        repository.sendingOrder.first() shouldBe SendingOrder.AUTOMATIC
    }

    @Test
    fun simpleFileNamesAreOnAtFirstAndCanBeTurnedOff() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())
        repository.simpleFileNames.first() shouldBe true

        repository.setSimpleFileNames(false)

        repository.simpleFileNames.first() shouldBe false
    }

    @Test
    fun theBackupFolderIsNullAtFirstAndCanBeChosenAndCleared() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())
        repository.backupFolder.first().shouldBeNull()

        repository.setBackupFolder("/Volumes/Photos")
        repository.backupFolder.first() shouldBe "/Volumes/Photos"

        repository.setBackupFolder(null)
        repository.backupFolder.first().shouldBeNull()
    }

    @Test
    fun aBlankBackupFolderCountsAsNone() = runTest {
        val dataStore = dataStore()
        val repository = DataStoreSettingsRepository(dataStore)
        repository.setBackupFolder("/Volumes/Photos")

        repository.setBackupFolder("  ")

        repository.backupFolder.first().shouldBeNull()
        dataStore.data.first()[DataStoreSettingsRepository.BackupFolderKey].shouldBeNull()
    }

    @Test
    fun theSendAnimationIsOnAtFirstAndCanBeTurnedOff() = runTest {
        val dataStore = dataStore()
        DataStoreSettingsRepository(dataStore).sendAnimation.first() shouldBe true

        DataStoreSettingsRepository(dataStore).setSendAnimation(false)

        DataStoreSettingsRepository(dataStore).sendAnimation.first() shouldBe false
    }

    @Test
    fun manualSyncOnlyIsOffAtFirstAndCanBeTurnedOn() = runTest {
        val dataStore = dataStore()
        DataStoreSettingsRepository(dataStore).manualSyncOnly.first() shouldBe false

        DataStoreSettingsRepository(dataStore).setManualSyncOnly(true)

        DataStoreSettingsRepository(dataStore).manualSyncOnly.first() shouldBe true
    }

    @Test
    fun theQuietAlertIsOnAtFirstAndCanBeTurnedOff() = runTest {
        val dataStore = dataStore()
        DataStoreSettingsRepository(dataStore).quietAlert.first() shouldBe true

        DataStoreSettingsRepository(dataStore).setQuietAlert(false)

        DataStoreSettingsRepository(dataStore).quietAlert.first() shouldBe false
    }

    @Test
    fun theQuietAlertCountsSevenDaysAtFirstAndKeepsAChosenChoice() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())
        repository.quietAlertDays.first() shouldBe 7

        repository.setQuietAlertDays(14)

        repository.quietAlertDays.first() shouldBe 14
    }

    @Test
    fun aQuietAlertDaysValueOffTheChoicesCountsAsSeven() = runTest {
        val dataStore = dataStore()
        dataStore.edit { it[DataStoreSettingsRepository.QuietAlertDaysKey] = 5 }
        DataStoreSettingsRepository(dataStore).quietAlertDays.first() shouldBe 7

        DataStoreSettingsRepository(dataStore).setQuietAlertDays(9)

        DataStoreSettingsRepository(dataStore).quietAlertDays.first() shouldBe 7
    }

    @Test
    fun internetSyncHasNoWorkerAndStaysOffMobileDataUntilSetUp() = runTest {
        val repository = DataStoreSettingsRepository(dataStore())
        repository.rendezvousUrl.first() shouldBe null
        repository.internetOverMobileData.first() shouldBe false
        repository.videosOverRelay.first() shouldBe false
        repository.mobileDataCapBytes.first() shouldBe null
        repository.setMobileDataCapBytes(2_000_000_000)
        repository.mobileDataCapBytes.first() shouldBe 2_000_000_000
        repository.setMobileDataCapBytes(null)
        repository.mobileDataCapBytes.first() shouldBe null

        repository.setRendezvousUrl("https://mediasync.anna.workers.dev")
        repository.setInternetOverMobileData(true)
        repository.setVideosOverRelay(true)
        repository.videosOverRelay.first() shouldBe true
        repository.rendezvousUrl.first() shouldBe "https://mediasync.anna.workers.dev"
        repository.internetOverMobileData.first() shouldBe true

        repository.setRendezvousUrl(null)
        repository.rendezvousUrl.first() shouldBe null
    }

    @Test
    fun theDiagnosticLogKeepsOneMegabyteUntilTheUserChoosesWithinTheLimits() = runTest {
        val dataStore = dataStore()
        val repository = DataStoreSettingsRepository(dataStore)
        repository.diagnosticsLogBytes.first() shouldBe LogSize.DEFAULT_BYTES

        repository.setDiagnosticsLogBytes(20 * LogSize.MEGABYTE)
        repository.diagnosticsLogBytes.first() shouldBe 20 * LogSize.MEGABYTE

        repository.setDiagnosticsLogBytes(1)
        repository.diagnosticsLogBytes.first() shouldBe LogSize.MIN_BYTES

        dataStore.edit { it[DataStoreSettingsRepository.DiagnosticsLogBytesKey] = Long.MAX_VALUE }
        repository.diagnosticsLogBytes.first() shouldBe LogSize.MAX_BYTES
    }

    @Test
    fun aDismissedSetupCardStaysDismissed() = runTest {
        val dataStore = dataStore()
        val repository = DataStoreSettingsRepository(dataStore)
        repository.dismissedPrompts.first() shouldBe emptySet()

        repository.dismissPrompt(SetupPrompt.NOTIFICATIONS)
        repository.dismissPrompt(SetupPrompt.BATTERY)
        repository.dismissPrompt(SetupPrompt.NOTIFICATIONS)

        repository.dismissedPrompts.first() shouldBe setOf(SetupPrompt.NOTIFICATIONS, SetupPrompt.BATTERY)
    }

    @Test
    fun ignoresSetupCardsItDoesntKnow() = runTest {
        val dataStore = dataStore()
        dataStore.edit {
            it[DataStoreSettingsRepository.DismissedPromptsKey] = setOf("BATTERY", "FROM_A_NEWER_VERSION")
        }

        DataStoreSettingsRepository(dataStore).dismissedPrompts.first() shouldBe setOf(SetupPrompt.BATTERY)
    }

    @Test
    fun storesUnderTheSameKeyNamesAsBefore() = runTest {
        val dataStore = dataStore()
        DataStoreSettingsRepository(dataStore).setRole(DeviceRole.CONSUMER)

        dataStore.data.first().asMap().mapKeys { it.key.name } shouldBe mapOf("device_role" to "CONSUMER")
    }

    private fun TestScope.dataStore(): DataStore<Preferences> = createSettingsDataStore(scope = backgroundScope) {
        tempFolder.resolve("settings.preferences_pb").toString().toPath()
    }
}
