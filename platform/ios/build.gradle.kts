import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.mediasync.kmp.library)
}

// The iPhone's platform code for the sync ports (docs/PLAN.md, M10). Logic lives in commonMain, so it is tested on the
// JVM and the Simulator alike; iosMain holds only the thin Apple adapters (UIKit, Foundation, Network.framework).
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.sync.runtime)
            api(projects.sync.engine)
            api(projects.core.model)
            api(projects.core.database)
            implementation(projects.core.metadata)
            implementation(projects.core.util)
            implementation(projects.core.diagnostics)
            implementation(projects.core.datastore)
            api(libs.okio)
            api(libs.kotlinx.coroutines.core)
        }
    }
}

mediasync { iosTargets() }

// The thermal state and Low Power Mode, which the Kotlin binding of the SDK does not export (a C shim reads them, see
// src/nativeInterop/cinterop/mediasync_power.h).
kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        compilations.named("main") {
            cinterops.create("mediasyncPower") {
                includeDirs(project.file("src/nativeInterop/cinterop"))
            }
        }
    }
}
