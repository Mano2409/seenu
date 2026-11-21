plugins {
    id("com.android.application") // AGP 9: Kotlin is built in, no kotlin-android plugin
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.jarvis.assistant"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.jarvis.assistant"
        minSdk = 33
        targetSdk = 35
        versionCode = 2
        versionName = "0.2-seenu"
    }

    buildTypes {
        release {
            // Fast build for daily use: R8 shrinks and optimizes the code.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Personal sideloaded app: signed with the same debug key, so it installs over the debug build.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        // Built-in Kotlin uses this as its jvmTarget too.
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    // Jetpack Compose (Material 3) + adaptive navigation bar/rail
    implementation(platform("androidx.compose:compose-bom:2026.08.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-adaptive-navigation-suite")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")

    // Navigation 3
    implementation("androidx.navigation3:navigation3-runtime:1.2.2")
    implementation("androidx.navigation3:navigation3-ui:1.2.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-navigation3:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-core:1.13.0")

    testImplementation("junit:junit:4.13.2")
}
