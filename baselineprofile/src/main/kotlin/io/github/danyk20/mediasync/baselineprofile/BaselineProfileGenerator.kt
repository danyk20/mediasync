/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.danyk20.mediasync.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the app's startup journey for the baseline profile: a cold start, the role choice if the onboarding shows,
 * then the home screen. Run with `./gradlew :app:generateBaselineProfile` on a managed device; the result is committed
 * under app/src/main/generated/baselineProfiles, and CI never generates it.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generateBaselineProfile() = baselineProfileRule.collect(packageName = PACKAGE_NAME) {
        pressHome()
        startActivityAndWait()

        // The onboarding shows only until a role is chosen; a device that chose one before goes straight home.
        if (device.wait(Until.hasObject(By.text(ONBOARDING_SENDS)), SCREEN_TIMEOUT_MS)) {
            device.findObject(By.text(ONBOARDING_SENDS)).click()
        }

        // The sending phone's home, or the receiving phone's if the device had chosen that role before.
        check(
            device.wait(Until.hasObject(By.text(PRODUCER_HOME)), SCREEN_TIMEOUT_MS) ||
                device.wait(Until.hasObject(By.text(CONSUMER_HOME)), SCREEN_TIMEOUT_MS),
        ) { "The home screen did not appear after the cold start" }
    }

    private companion object {
        const val PACKAGE_NAME = "io.github.danyk20.mediasync"

        // Compose strings, as MainActivityTest finds them (English: the emulator's default language).
        const val ONBOARDING_SENDS = "This phone sends"
        const val PRODUCER_HOME = "Not paired yet"
        const val CONSUMER_HOME = "Ready to receive"

        const val SCREEN_TIMEOUT_MS = 15_000L
    }
}
