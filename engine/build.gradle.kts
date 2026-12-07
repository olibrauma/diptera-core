plugins {
    alias(libs.plugins.android.library)
}

// Soracom, the tunnel, sensors, sending and storage interfaces. Does not depend on Compose.
android {
    namespace = "com.olibrauma.dipteracore.engine"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        // JVM 11, matching Compose 1.11 and later
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }
    testOptions {
        // Make stubs such as android.util.Log return default values instead of throwing
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // Know when the app moves to the background or returns to the foreground (to pause sending)
    implementation(libs.androidx.lifecycle.process)

    // The Soracom Arc (WireGuard) tunnel. :ui also handles Config, so expose it as api
    api(libs.wireguard.tunnel)

    // Draws the QR code (wg-quick text)
    implementation(libs.zxing.core)

    // Formats for the group's @cbor / @msgpack parsers
    implementation(libs.jackson.cbor)
    implementation(libs.jackson.msgpack)

    // HTTP to Unified Endpoint
    implementation(libs.okhttp)

    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)
    // Checks the architecture rules (ArchitectureTest). A test-only dependency, not in the APK.
    testImplementation(libs.konsist)
    // Android's org.json is a stub in android.jar and throws when called
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)

    // Checks that need a device (run on an emulator; not in CI)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
