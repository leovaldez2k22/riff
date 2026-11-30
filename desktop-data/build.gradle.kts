plugins {
    kotlin("jvm")
    id("app.cash.sqldelight") version "2.1.0"
}
kotlin { jvmToolchain(21) }
dependencies {
    implementation("app.cash.sqldelight:sqlite-driver:2.1.0")
    implementation("org.xerial:sqlite-jdbc:3.51.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
    // The shared sync rules, such as when a received playlist is whole (audit revision, 30 November 2026).
    implementation(project(":riff-sync"))
    testImplementation(kotlin("test-junit"))
}
sqldelight { databases { create("LibraryDb") { packageName.set("com.musicglass.data.db") } } }

tasks.test { systemProperty("riff.data.benchmark",rootProject.file("artifacts/desktop/phase2/sqlite-100k.json").absolutePath) }

tasks.test { systemProperty("riff.data.testClasspath",sourceSets.test.get().runtimeClasspath.asPath) }

tasks.test { systemProperty("riff.encore.benchmark",rootProject.file("artifacts/desktop/phase3/encore-100k.json").absolutePath) }

// Wall-clock acceptance runs after compilation/native tests, never concurrently with other Gradle forks.
// The original 300 ms target remains in the test; compiler-load failures remain in the evidence logs.
tasks.test { exclude("**/EncoreLoadAcceptanceTest.class") }
tasks.register<Test>("encoreLoadAcceptance") {
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("com.musicglass.data.EncoreLoadAcceptanceTest") }
    maxParallelForks=1
    systemProperty("riff.encore.benchmark",rootProject.file("artifacts/desktop/phase3/encore-100k.json").absolutePath)
    mustRunAfter(tasks.test,":desktop:test",":desktop:nativeBackgroundTest",":desktop:encorePlaybackAcceptance")
}

tasks.test { exclude("**/LibraryTableLoadAcceptanceTest.class") }
tasks.register<Test>("libraryTableLoadAcceptance") {
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    filter{includeTestsMatching("com.musicglass.data.LibraryTableLoadAcceptanceTest")}
    maxParallelForks=1
    systemProperty("riff.library.table.benchmark",rootProject.file("artifacts/desktop/phase6/library-table-100k.json").absolutePath)
    mustRunAfter(tasks.test,":desktop:test")
}

// 25 November 2026: the 10 ms warm FTS p95 measured 14 ms in a loaded desktop lane. Like the other wall-clock checks it
// runs alone, after the unit tests; the limit is unchanged.
tasks.test { filter { excludeTestsMatching("*.fullText100kBenchmarkHasSeparateColdAndWarmObservations") } }
tasks.register<Test>("fullTextTimingTest") {
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    filter{includeTestsMatching("com.musicglass.data.LibraryIntegrationTest.fullText100kBenchmarkHasSeparateColdAndWarmObservations")}
    maxParallelForks=1
    systemProperty("riff.data.benchmark",rootProject.file("artifacts/desktop/phase2/sqlite-100k.json").absolutePath)
    mustRunAfter(tasks.test,":desktop:test")
}
