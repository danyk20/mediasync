import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.mediasync.desktop.application)
}

// The desktop app (docs/PLAN.md §9, M8): receives photos and videos from paired phones. `:desktopApp:run` starts the
// app from Gradle; the installers (docs/desktop.md) are built by the Release workflow, unsigned (no paid certificates).

// 0.10.2 -> 0.10.2; 1.2.3-rc1 -> 1.2.3. Windows MSI wants MAJOR.MINOR.BUILD, all numbers.
val appVersion: String = rootProject.file("version.txt").readText().trim().substringBefore('-')

// The version the app shows (Settings, Diagnostics, the update check) is its jar's Implementation-Version: the full
// version.txt, so 0.10.2 stays 0.10.2 even where the installer's own number differs (macOS).
// The real update (RealUpdateTest) runs only with -Pmediasync.realUpdate.launcher=<an installed MediaSync launcher>.
tasks.withType<Test>().configureEach {
    systemProperty(
        "mediasync.realUpdate.launcher",
        providers.gradleProperty("mediasync.realUpdate.launcher").getOrElse(""),
    )
}

tasks.withType<Jar>().configureEach {
    manifest { attributes("Implementation-Version" to rootProject.file("version.txt").readText().trim()) }
}

compose.desktop {
    application {
        mainClass = "io.github.danyk20.mediasync.desktop.MainKt"

        // The Java modules of the installed app's trimmed runtime (jlink). The first line is what
        // `./gradlew :desktopApp:suggestRuntimeModules` finds; the second is what libraries load by reflection, which
        // that check can't see: java.naming for JmDNS, jdk.crypto.ec for the P-256 keys and TLS 1.3, java.management
        // for the libraries' MBeans. A missing module only fails at run time: add it here.
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "MediaSync"
            packageVersion = appVersion
            vendor = "The MediaSync Authors"
            description = "Receives photos and videos from your phones and backs them up on this computer."
            copyright = "Copyright 2026 The MediaSync Authors"
            // No licenseFile: jpackage turns it into a license agreement inside the DMG, which current macOS can no
            // longer show — Finder then calls the disk image "corrupted". Apache-2.0 needs no click-through.
            modules("java.instrument", "java.sql", "jdk.security.auth", "jdk.unsupported")
            modules("java.naming", "jdk.crypto.ec", "java.management")
            // What `suggestRuntimeModules` finds for the WebRTC library's Java side (M11 F1-B).
            modules("java.net.http")

            // Files copied into the installed app's resources: `windows/mediasync.cmd` is the Windows command line
            // (docs/desktop.md). Not checked on Windows from macOS: the Release workflow's dry run checks the layout.
            appResourcesRootDir.set(project.layout.projectDirectory.dir("packaging/resources"))

            macOS {
                bundleID = "io.github.danyk20.mediasync.desktop"
                iconFile.set(project.file("packaging/icon.icns"))
                // jpackage refuses a version starting with 0 on macOS: 0.10.2 is 1.10.2 there (only the DMG's number).
                packageVersion = appVersion.replaceFirst(Regex("^0\\."), "1.")
                // macOS asks for Local Network access when the app first talks to phones on the Wi-Fi.
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSLocalNetworkUsageDescription</key>
                        <string>MediaSync receives photos and videos from your phones on this network.</string>
                        <key>NSBonjourServices</key>
                        <array>
                            <string>_mediasync._tcp</string>
                        </array>
                        <key>CFBundleURLTypes</key>
                        <array>
                            <dict>
                                <key>CFBundleURLName</key>
                                <string>MediaSync pairing link</string>
                                <key>CFBundleURLSchemes</key>
                                <array>
                                    <string>mediasync</string>
                                </array>
                            </dict>
                        </array>
                    """.trimIndent()
                }
            }
            windows {
                iconFile.set(project.file("packaging/icon.ico"))
                perUserInstall = true
                menuGroup = "MediaSync"
                shortcut = true
                dirChooser = true
                // Never change: it is how Windows recognizes a new version as an upgrade of the installed one.
                upgradeUuid = "6f5b2c1e-8d4a-4e7b-9a31-52c0f7d0b6a4"
            }
            linux {
                iconFile.set(project.file("packaging/icon.png"))
                menuGroup = "Utility"
                appCategory = "Utility"
                packageName = "mediasync"
                debMaintainer = "The MediaSync Authors"
                rpmLicenseType = "Apache-2.0"
                // Internet sync (webrtc-java) needs libX11, libXext, libXfixes, libXdamage, libXtst, libXrandr,
                // libXcomposite, libgbm and libdrm. They are not declared as package dependencies: without them
                // the app and LAN sync run, and only internet sync is off (WebRtcNative.available is false).
            }
        }
    }
}

// The desktop's own strings (notifications, relay, failure messages): src/main/composeResources. Feature modules keep
// theirs in their own Res classes, which are internal; the desktop reads its copies from io...desktop.generated.resources.
compose.resources {
    packageOfResClass = "io.github.danyk20.mediasync.desktop.generated.resources"
}

// The Worker that internet sync deploys (DesktopInternetSetup): the committed bundle the Android app carries, copied in
// as resources so that it is not kept twice in git.
val workerResources = layout.buildDirectory.dir("generated/worker-resources")
val copyWorkerBundle by tasks.registering(Copy::class) {
    from(rootProject.file("sync/android/src/main/assets/rendezvous")) { include("worker.js", "worker.json") }
    into(workerResources.map { it.dir("rendezvous") })
}
tasks.named("processResources") { dependsOn(copyWorkerBundle) }
sourceSets.main { resources.srcDir(workerResources) }

// Signing in with Cloudflare (infra/rendezvous/README.md, "Sign in with Cloudflare"): MediaSync's OAuth client ID, from a
// Gradle property or the environment, the same setting the Android build reads. Blank: sign-in is off, as before.
val cloudflareClientId: String = providers.gradleProperty("CLOUDFLARE_OAUTH_CLIENT_ID")
    .orElse(providers.environmentVariable("CLOUDFLARE_OAUTH_CLIENT_ID"))
    .getOrElse("").trim()
require(cloudflareClientId.all { it.isLetterOrDigit() || it in "-_.~" }) {
    "CLOUDFLARE_OAUTH_CLIENT_ID isn't an OAuth client ID: $cloudflareClientId"
}
val generatedBuildConfig: File = layout.buildDirectory.dir("generated/build-config").get().asFile
val writeBuildConfig by tasks.registering {
    // Only plain values are captured here, so the configuration cache can store the task.
    val outDir = generatedBuildConfig
    val clientId = cloudflareClientId
    inputs.property("cloudflareClientId", clientId)
    outputs.dir(outDir)
    doLast {
        val dir = outDir.resolve("io/github/danyk20/mediasync/desktop")
        dir.mkdirs()
        dir.resolve("DesktopBuildConfig.kt").writeText(
            """
            |package io.github.danyk20.mediasync.desktop
            |
            |/** Generated by desktopApp/build.gradle.kts from the build's settings. Don't edit. */
            |internal object DesktopBuildConfig {
            |    const val CLOUDFLARE_OAUTH_CLIENT_ID = "$clientId"
            |}
            |
            """.trimMargin(),
        )
    }
}
sourceSets.main { java.srcDir(generatedBuildConfig) }
tasks.named("compileKotlin") { dependsOn(writeBuildConfig) }

dependencies {
    implementation(projects.connector.api)
    implementation(projects.connector.folder)
    implementation(projects.core.database)
    implementation(projects.core.datastore)
    implementation(projects.core.designsystem)
    implementation(projects.core.diagnostics)
    implementation(projects.core.model)
    implementation(projects.feature.backup)
    implementation(projects.feature.consumer)
    implementation(projects.feature.diagnostics)
    implementation(projects.feature.navigation)
    implementation(projects.feature.onboarding)
    implementation(projects.feature.pairing)
    implementation(projects.feature.producer)
    implementation(projects.platform.desktop)
    implementation(projects.sync.runtime)
    implementation(projects.transport.rendezvous)
    implementation(libs.jetbrains.navigation3.ui) // the sidebar reads the navigation keys (Destination)

    implementation(compose.desktop.currentOs)
    implementation(libs.androidx.datastore.preferences.core)
    implementation(libs.compose.multiplatform.material3)
    implementation(libs.compose.multiplatform.resources) // the desktop's own strings (src/main/composeResources)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.sqlite.bundled)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.metrox.viewmodel.compose)
    // The Windows registry (WindowsRegistry.kt). Already on the runtime classpath through the keyring library, at the
    // same version: declared here because the app uses it directly.
    implementation("net.java.dev.jna:jna-platform:5.13.0")

    testImplementation(libs.compose.multiplatform.ui.test)
    testImplementation(projects.transport.rendezvousTesting) // the Worker that internet sync tests fake
    testImplementation(libs.mockk) // stands in for ProducerSync, which is final, in the Turbo sender test
    testImplementation(libs.kotlinx.coroutines.test) // the quiet-sender check runs on virtual time
}

// The receiving side of the iPhone end-to-end test (scripts/ios-e2e.sh; E2eReceiver.kt in the test sources):
// ./gradlew :desktopApp:runE2eReceiver -Pe2e.args="<workdir> <expectedFiles> <timeoutSeconds>"
tasks.register<JavaExec>("runE2eReceiver") {
    group = "verification"
    description = "Runs the receiving computer of the iPhone end-to-end test (scripts/ios-e2e.sh)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.danyk20.mediasync.desktop.E2eReceiverKt")
    args(providers.gradleProperty("e2e.args").orElse("").get().split(" ").filter { it.isNotBlank() })
}
