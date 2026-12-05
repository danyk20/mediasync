/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
import androidx.baselineprofile.gradle.producer.BaselineProfileProducerExtension
import com.android.build.api.dsl.TestExtension
import io.github.danyk20.mediasync.buildlogic.configureDetekt
import io.github.danyk20.mediasync.buildlogic.configureJava
import io.github.danyk20.mediasync.buildlogic.configureKotlin
import io.github.danyk20.mediasync.buildlogic.configureManagedDevices
import io.github.danyk20.mediasync.buildlogic.configureSpotless
import io.github.danyk20.mediasync.buildlogic.library
import io.github.danyk20.mediasync.buildlogic.libs
import io.github.danyk20.mediasync.buildlogic.pluginId
import io.github.danyk20.mediasync.buildlogic.version
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/**
 * The baseline profile producer: a test module that runs the app's startup journey on a Gradle managed device and
 * records what the app loads. The app itself is set up by [BaselineProfileConsumerConventionPlugin].
 */
class BaselineProfileProducerConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply(libs.pluginId("android-test"))
        pluginManager.apply(libs.pluginId("androidx-baselineprofile"))

        extensions.configure<TestExtension> {
            namespace = "io.github.danyk20.mediasync.baselineprofile"
            compileSdk {
                version = release(libs.version("compileSdk").toInt()) {
                    // Compose 1.13 needs compile against 37.1+ (AAR metadata check).
                    minorApiLevel = libs.version("compileSdkMinor").toInt()
                }
            }
            defaultConfig {
                minSdk = libs.version("minSdk").toInt()
                targetSdk = libs.version("targetSdk").toInt()
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }
            targetProjectPath = ":app"
            compileOptions.configureJava()
            testOptions.configureManagedDevices()
        }

        // Generation runs on a managed device only, never on a phone plugged into the computer, and never in CI.
        extensions.configure<BaselineProfileProducerExtension> {
            useConnectedDevices = false
            managedDevices = mutableListOf("api34")
        }

        dependencies {
            "implementation"(libs.library("androidx-benchmark-macro-junit4"))
            "implementation"(libs.library("androidx-test-uiautomator"))
            "implementation"(libs.library("androidx-test-ext-junit"))
            "implementation"(libs.library("androidx-test-runner"))
        }

        configureKotlin()
        configureSpotless()
        configureDetekt()
    }
}
