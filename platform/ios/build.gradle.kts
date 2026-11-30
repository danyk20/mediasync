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
            implementation(projects.transport.api)
            implementation(projects.transport.channel)
            api(libs.okio)
            api(libs.kotlinx.coroutines.core)
        }
    }
}

kotlin {
    sourceSets {
        iosMain.dependencies {
            implementation(projects.transport.lanApple)
        }
    }
}

mediasync { iosTargets() }
