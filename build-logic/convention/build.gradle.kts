plugins {
    `kotlin-dsl`
}

group = "io.github.danyk20.mediasync.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.baselineprofile.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.compose.multiplatform.gradlePlugin)
    compileOnly(libs.detekt.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.kover.gradlePlugin)
    compileOnly(libs.ksp.gradlePlugin)
    compileOnly(libs.licensee.gradlePlugin)
    compileOnly(libs.roborazzi.gradlePlugin)
    compileOnly(libs.spotless.gradlePlugin)
}

tasks {
    validatePlugins {
        enableStricterValidation = true
        failOnWarning = true
    }
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = libs.plugins.mediasync.android.application.get().pluginId
            implementationClass = "AndroidApplicationConventionPlugin"
        }
        register("baselineProfileProducer") {
            id = libs.plugins.mediasync.baseline.profile.producer.get().pluginId
            implementationClass = "BaselineProfileProducerConventionPlugin"
        }
        register("baselineProfileConsumer") {
            id = libs.plugins.mediasync.baseline.profile.consumer.get().pluginId
            implementationClass = "BaselineProfileConsumerConventionPlugin"
        }
        register("androidLibrary") {
            id = libs.plugins.mediasync.android.library.get().pluginId
            implementationClass = "AndroidLibraryConventionPlugin"
        }
        register("androidCompose") {
            id = libs.plugins.mediasync.android.compose.get().pluginId
            implementationClass = "AndroidComposeConventionPlugin"
        }
        register("androidFeature") {
            id = libs.plugins.mediasync.android.feature.get().pluginId
            implementationClass = "AndroidFeatureConventionPlugin"
        }
        register("di") {
            id = libs.plugins.mediasync.di.get().pluginId
            implementationClass = "MetroConventionPlugin"
        }
        register("kmpLibrary") {
            id = libs.plugins.mediasync.kmp.library.get().pluginId
            implementationClass = "KmpLibraryConventionPlugin"
        }
        register("kmpFeature") {
            id = libs.plugins.mediasync.kmp.feature.get().pluginId
            implementationClass = "KmpFeatureConventionPlugin"
        }
        register("kmpCompose") {
            id = libs.plugins.mediasync.kmp.compose.get().pluginId
            implementationClass = "KmpComposeConventionPlugin"
        }
        register("iosApp") {
            id = libs.plugins.mediasync.ios.app.get().pluginId
            implementationClass = "IosAppConventionPlugin"
        }
        register("desktopApplication") {
            id = libs.plugins.mediasync.desktop.application.get().pluginId
            implementationClass = "DesktopApplicationConventionPlugin"
        }
        register("jvmLibrary") {
            id = libs.plugins.mediasync.jvm.library.get().pluginId
            implementationClass = "JvmLibraryConventionPlugin"
        }
    }
}
