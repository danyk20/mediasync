plugins {
    alias(libs.plugins.mediasync.kmp.library)
}

// A message channel (such as WebRTC's data channel) as the byte streams the sync engine reads and writes. Common code,
// so the iPhone's WebRTC bridge can use it too (M11 F4).
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.transport.api)
            api(libs.okio)
            implementation(projects.core.util)
        }
    }
}

mediasync { iosTargets() }
