/*
 * Copyright 2026 The MediaSync Authors
 * SPDX-License-Identifier: Apache-2.0
 */
import io.github.danyk20.mediasync.buildlogic.configureDetekt
import io.github.danyk20.mediasync.buildlogic.configureDetektAllSourceSets
import io.github.danyk20.mediasync.buildlogic.configureKotlin
import io.github.danyk20.mediasync.buildlogic.configureSpotless
import io.github.danyk20.mediasync.buildlogic.library
import io.github.danyk20.mediasync.buildlogic.libs
import io.github.danyk20.mediasync.buildlogic.pluginId
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * An iOS-only Compose Multiplatform module: the iPhone app's shared UI, built for iPhones and the iOS Simulator on
 * Apple silicon. Nothing is built for Android or the desktop, so it is not `mediasync.kmp.compose`: that one needs a
 * JVM target (Java 17 for Compose's desktop artifacts), and this module has none.
 *
 * Code lives in `src/commonMain` (compiled for iOS only) and `src/iosMain` (Apple adapters); tests in `src/commonTest`
 * and `src/iosTest` run on the Simulator. There is no Kover: it needs a JVM variant, which iOS-only modules do not have.
 */
class IosAppConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply(libs.pluginId("kotlin-multiplatform"))
        pluginManager.apply(libs.pluginId("kotlin-compose"))
        pluginManager.apply(libs.pluginId("compose-multiplatform"))

        val kotlin = extensions.getByType<KotlinMultiplatformExtension>()
        kotlin.apply {
            iosArm64()
            iosSimulatorArm64()
            sourceSets.apply {
                getByName("commonMain").dependencies {
                    implementation(libs.library("compose-multiplatform-runtime"))
                    implementation(libs.library("compose-multiplatform-foundation"))
                    implementation(libs.library("compose-multiplatform-ui"))
                    implementation(libs.library("compose-multiplatform-material3"))
                    implementation(libs.library("compose-multiplatform-resources"))
                }
                getByName("commonTest").dependencies {
                    implementation(libs.library("kotlin-test"))
                    implementation(libs.library("kotest-assertions"))
                    implementation(libs.library("kotlinx-coroutines-test"))
                }
            }
        }
        configureKotlin()
        configureSpotless()
        configureDetekt()
        configureDetektAllSourceSets()
    }
}
