import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.mediasync.kmp.library)
    id("mediasync.interop-server")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.sync.engine)
            api(projects.core.model)
            api(projects.transport.api)
            api(libs.kotlinx.coroutines.core)
            api(libs.okio)
            implementation(projects.core.diagnostics)
            implementation(projects.core.metadata)
            implementation(projects.core.util)
        }
        jvmMain.dependencies {
            // The receiving side and the JVM ports use LanServer/LanClient/IdentityProvider; modules that import
            // transport.lan through the runtime keep it.
            api(projects.transport.lan)
        }
        iosMain.dependencies {
            // NetworkLanLinks opens the TLS links through Network.framework.
            implementation(projects.transport.lanApple)
        }
        commonTest.dependencies {
            implementation(projects.sync.engineTesting)
        }
    }
}

mediasync { iosTargets() }

// The local-network check walks getifaddrs, which is not in the Kotlin/Native platform.posix set: a small C shim.
kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        compilations.named("main") {
            cinterops.create("mediasyncLocal") {
                includeDirs(project.file("src/nativeInterop/cinterop"))
            }
        }
    }
}
