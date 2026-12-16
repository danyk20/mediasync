plugins {
    alias(libs.plugins.mediasync.kmp.feature)
}

kotlin {
    android {
        namespace = "io.github.danyk20.mediasync.feature.diagnostics"
    }
    sourceSets {
        commonMain.dependencies {
            // DiagnosticsReport's Fact, ProducerSync, TestFileState, ... live here, in package sync.android.
            implementation(projects.sync.runtime)
            implementation(projects.core.datastore)
            implementation(projects.core.database)
            implementation(projects.core.diagnostics)
            // Release, ReleaseAsset and isNewer: the release model shared with the iPhone app (core/model Release.kt).
            implementation(projects.core.model)
        }
        // The JVM code both the Android app and the desktop app run: the GitHub release check and its parsing.
        val jvmShared = maybeCreate("jvmMain")
        jvmShared.dependsOn(getByName("commonMain"))
        getByName("androidMain").dependsOn(jvmShared)
        getByName("desktopMain").dependsOn(jvmShared)
        jvmShared.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        androidMain.dependencies {
            // The Android side of DiagnosticsDevice: DiagnosticsReport and TestFiles.
            implementation(projects.sync.android)
            // BroadcastReceiverKey: UpdateResultReceiver is contributed to the app's receiver map (AndroidAppUpdater.kt).
            implementation(libs.metrox.android)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
        }
        androidHostTest.dependencies {
            implementation(projects.sync.android)
            implementation(libs.androidx.test.core)
        }
    }
}

compose.resources {
    packageOfResClass = "io.github.danyk20.mediasync.feature.diagnostics.generated.resources"
}
