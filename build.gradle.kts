buildscript {
    dependencies {
        // AGP 9 has built-in Kotlin. Use a newer Kotlin than its default (2.2.10).
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.5.2" apply false
    // Compose compiler and serialization (for Navigation 3 routes) must match the Kotlin version.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
}
