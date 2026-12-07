plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.oss.licenses)
}

// The Diptera Core app. It only passes CoreEdition to :ui.
android {
    namespace = "com.olibrauma.dipteracore"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.olibrauma.dipteracore"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            // Core builds are not distributed, so sign with the debug key to try them on your own device.
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // wg and wg-quick (GPLv2) from the WireGuard tunnel library. They are for WgQuickBackend, which
            // uses the kernel WireGuard on rooted devices. This app uses only GoBackend and does not
            // need them.
            excludes += "**/libwg.so"
            excludes += "**/libwg-quick.so"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies {
    implementation(project(":ui"))
    implementation(libs.androidx.activity.compose)

    coreLibraryDesugaring(libs.desugar.jdk.libs)
}
