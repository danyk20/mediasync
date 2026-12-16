plugins {
    alias(libs.plugins.mediasync.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.datetime)
            // Reads GitHub's answer for the latest release (Release.kt): the same JSON library the other modules use.
            implementation(libs.kotlinx.serialization.json)
        }
    }
}

mediasync { iosTargets() }
