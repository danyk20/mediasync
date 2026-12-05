plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.android.lint) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.metro) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.licensee) apply false
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.kover)
    alias(libs.plugins.spotless)
}

// Modules format themselves (build-logic convention); this covers the root scripts and build-logic.
spotless {
    kotlin {
        target("build-logic/**/*.kt")
        targetExclude("**/build/**")
        ktlint(libs.versions.ktlint.get())
        licenseHeader("/*\n * Copyright \$YEAR The MediaSync Authors\n * SPDX-License-Identifier: Apache-2.0\n */\n")
    }
    kotlinGradle {
        target("*.kts", "gradle/*.kts", "build-logic/**/*.kts")
        targetExclude("**/build/**")
        ktlint(libs.versions.ktlint.get())
    }
}

// Aggregated coverage over every module: `./gradlew :koverXmlReportCi :koverVerifyCi`.
dependencies {
    kover(projects.app)
    kover(projects.connector.android)
    kover(projects.connector.api)
    kover(projects.connector.contractTests)
    kover(projects.connector.folder)
    kover(projects.core.crypto)
    kover(projects.core.database)
    kover(projects.core.datastore)
    kover(projects.core.diagnostics)
    kover(projects.core.designsystem)
    kover(projects.core.media)
    kover(projects.core.metadata)
    kover(projects.core.model)
    kover(projects.core.util)
    kover(projects.desktopApp)
    kover(projects.feature.consumer)
    kover(projects.feature.diagnostics)
    kover(projects.feature.onboarding)
    kover(projects.feature.pairing)
    kover(projects.feature.producer)
    kover(projects.platform.desktop)
    kover(projects.sync.android)
    kover(projects.sync.engine)
    kover(projects.sync.protocol)
    kover(projects.sync.runtime)
    kover(projects.transport.lan)
    kover(projects.transport.rendezvous)
}

kover {
    currentProject {
        createVariant("ci") {}
    }
    reports {
        filters {
            excludes {
                classes(
                    "*.BuildConfig",
                    "*.ComposableSingletons*",
                    "*_Impl",
                    "*_Impl$*",
                    "*MetroFactory*",
                    "*\$\$Metro*",
                    "metro.hints.*",
                    "*.MainActivity",
                    "*.MediaSyncApplication",
                )
                annotatedBy(
                    "androidx.compose.ui.tooling.preview.Preview",
                    "dev.zacsweers.metro.BindingContainer",
                    "dev.zacsweers.metro.DependencyGraph",
                    // Tested on emulators instead; see the annotation's documentation.
                    "io.github.danyk20.mediasync.core.model.ExercisedOnDevice",
                )
            }
        }
        variant("ci") {
            verify {
                rule("Overall line coverage") {
                    minBound(70)
                }
            }
        }
    }
}
