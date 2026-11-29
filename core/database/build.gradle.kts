plugins {
    alias(libs.plugins.mediasync.kmp.library)
    alias(libs.plugins.mediasync.di)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

kotlin {
    // MediaSyncDatabaseConstructor is an expect object: the compiler still marks expect/actual classes Beta.
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            api(libs.androidx.room.runtime)
            api(libs.okio)
            api(projects.sync.engine)
            api(projects.sync.runtime)
            implementation(projects.core.util)
        }
        // The iOS database runs on the bundled SQLite, as the desktop one does.
        iosMain.dependencies {
            implementation(libs.androidx.sqlite.bundled)
        }
        // The iOS test makes its own temporary folder.
        iosTest.dependencies {
            implementation(libs.okio)
        }
        jvmTest.dependencies {
            implementation(libs.androidx.room.testing)
            implementation(libs.androidx.sqlite.bundled)
            implementation(projects.sync.engineTesting)
        }
    }
}

mediasync { iosTargets() }

dependencies {
    add("kspJvm", libs.androidx.room.compiler)
    add("kspIosArm64", libs.androidx.room.compiler)
    add("kspIosSimulatorArm64", libs.androidx.room.compiler)
}

room {
    // Exported schemas are committed; MigrationTestHelper checks every migration against them.
    schemaDirectory("$projectDir/schemas")
}

// Room's generated DAO implementations call Room's own restricted API, as they do in every Room module.
extensions.configure<com.android.build.api.dsl.Lint> {
    disable += "RestrictedApi"
}
