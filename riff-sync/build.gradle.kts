// Wi-Fi sync (docs/wifi-sync-and-remote-plan-2026-11-14.md): the protocol both the phone and the desktop app build
// (owner, 14 November 2026, desktop decision D17). Plain Kotlin and the JDK only: no android.* and no library, so the
// phone's APK gains nothing but this code.
plugins {
    // No version: the Kotlin plugin the root build loads for Android carries the JVM one too (as :desktop-data does).
    kotlin("jvm")
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    testImplementation("junit:junit:4.13.2")
}
