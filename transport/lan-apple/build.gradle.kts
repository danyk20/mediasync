import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.mediasync.kmp.library)
    id("mediasync.interop-server")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.core.model)
            api(projects.transport.api)
            api(libs.okio)
        }
        iosMain.dependencies {
            // The identity log (which store was chosen, corruption) goes to the diagnostic log; the provider's lock.
            implementation(projects.core.diagnostics)
            implementation(projects.core.util)
        }
        commonTest.dependencies {
            implementation(projects.sync.protocol)
        }
        iosTest.dependencies {
            // The closing test closes a connection from another thread while a read is blocked.
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}

mediasync { iosTargets() }
// context Network.framework passes on cancel away from Kotlin/Native, which aborts on it.
kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        compilations.named("main") {
            cinterops.create("mediasyncNw") {
                includeDirs(project.file("src/nativeInterop/cinterop"))
            }
        }
    }
}
