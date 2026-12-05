import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.mediasync.ios.app)
}

compose.resources {
    // The iPhone's own strings (src/commonMain/composeResources), read through Res.string in this module.
    packageOfResClass = "io.github.danyk20.mediasync.ios.generated.resources"
}

// The shared UI of the iPhone app (docs/PLAN.md, M10). Built as the static framework MediaSyncShared, which the Xcode
// project (step 13) links and calls through MainViewController(). Only the sync modules the iPhone uses are depended on.
kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "MediaSyncShared"
            isStatic = true
            // Swift creates the sender (createIosSender, through createAppSender) and passes it to MainViewController.
            export(projects.platform.ios)
        }
    }
    sourceSets {
        commonTest.dependencies {
            // Compose UI tests of the iPhone screens' semantics (what VoiceOver reads), see AccessibilityTest.
            implementation(libs.compose.multiplatform.ui.test)
        }
        commonMain.dependencies {
            api(projects.platform.ios)
            implementation(projects.sync.runtime)
            implementation(projects.sync.engine)
            implementation(projects.core.model)
            implementation(projects.core.datastore)
            implementation(projects.core.util)
        }
        iosMain.dependencies {
            // Reads the diagnostic log files for the settings screen's Copy diagnostics.
            implementation(libs.okio)
            // Writes the background runs' lines to the diagnostic log the settings screen copies.
            implementation(projects.core.diagnostics)
        }
    }
}
