plugins {
    alias(libs.plugins.mediasync.jvm.library)
    alias(libs.plugins.licensee)
}

// The JVM desktop's WebRTC (M11 F1): webrtc-java (Apache-2.0), a JNI wrapper over libwebrtc. Its native library is one
// jar per platform, so the build takes the host's: each installer is built on the OS it runs on. On a host with no
// classifier here, nothing is added, and WebRtcNative.available is false: internet sync stays off, the app runs.
val webRtcNative: String? = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    val intel = arch == "amd64" || arch == "x86_64"
    val arm = arch == "aarch64" || arch == "arm64"
    when {
        os.startsWith("windows") -> if (arm) "windows-aarch64" else "windows-x86_64".takeIf { intel }
        os.startsWith("mac") -> if (arm) "macos-aarch64" else "macos-x86_64".takeIf { intel }
        os.contains("linux") -> if (arm) "linux-aarch64" else "linux-x86_64".takeIf { intel }
        else -> null
    }
}

dependencies {
    api(projects.transport.rendezvous)
    implementation(libs.webrtc.java)
    webRtcNative?.let { implementation("dev.onvoid.webrtc:webrtc-java:${libs.versions.webrtcJava.get()}:$it") }

    testImplementation(projects.transport.rendezvousTesting)
    testImplementation(projects.sync.engineTesting)
}

// Every license on this module's runtime classpath must be explicitly allowed, as in platform:desktop.
licensee {
    allow("Apache-2.0") // webrtc-java, and the rest of the JVM stack
}
