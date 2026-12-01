import java.util.Base64
import java.nio.file.Files
import java.io.File
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
plugins {
    kotlin("jvm")
    alias(libs.plugins.compose.compiler)
    id("org.jetbrains.compose") version "1.12.2"
    id("app.cash.sqldelight") version "2.1.0"
}

kotlin { jvmToolchain(21) }

val hostOsName = System.getProperty("os.name").orEmpty()
val hostIsWindows = hostOsName.startsWith("Windows", ignoreCase = true)
val hostIsLinux = hostOsName.startsWith("Linux", ignoreCase = true)

dependencies {
    implementation(project(":desktop-data"))
    implementation(project(":riff-sync"))
    implementation(libs.zxing.core)
    implementation("com.ibm.icu:icu4j:78.3")
    implementation("com.microsoft.onnxruntime:onnxruntime:1.31.1")
    implementation(compose.desktop.currentOs)
    implementation("net.java.dev.jna:jna:5.19.1")
    implementation("app.cash.sqldelight:sqlite-driver:2.1.0")
    implementation("app.cash.sqldelight:coroutines-extensions:2.1.0")
    implementation("org.xerial:sqlite-jdbc:3.51.3.0")
    implementation(libs.desktop.innertubex)
    // Recovery R3.22 (owner-approved 15 November): Kyant's liquid glass for the spike and Stage C.
    implementation("io.github.kyant0:backdrop-desktop:2.0.1")
    implementation("io.ktor:ktor-client-cio:3.6.0")
    implementation("io.ktor:ktor-client-content-negotiation:3.6.0")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.0")
    // PLAN.md Task 14.1 (D21): Ktor 3.6.0 WebSocket/CIO listener over the shared :riff-sync protocol.
    implementation("io.ktor:ktor-http-cio:3.6.0")
    implementation("io.ktor:ktor-network:3.6.0")
    implementation("io.ktor:ktor-websockets:3.6.0")
    testImplementation(kotlin("test-junit"))
}

// PLAN.md Task 3.8: harnesses leave the shipped jar. They build from src/acceptance, see the module's internals, and
// run only through the JavaExec tasks below, stageSoakRuntime, or a test image (-PriffAcceptanceImage=true).
val acceptance by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
}
kotlin.target.compilations.getByName("acceptance").associateWith(kotlin.target.compilations.getByName("main"))
// PLAN.md Task 11.5: the install helper builds from src/updateHelper and ships nowhere yet; updating stays off until
// Task 11.9 packages it as the signed bootstrapper. Tests reach its internals.
val updateHelper by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
}
kotlin.target.compilations.getByName("updateHelper").associateWith(kotlin.target.compilations.getByName("main"))
kotlin.target.compilations.getByName("test").associateWith(kotlin.target.compilations.getByName("updateHelper"))
val acceptanceImage = providers.gradleProperty("riffAcceptanceImage").map { it.toBoolean() }.getOrElse(false)
val acceptanceJar = tasks.register<Jar>("acceptanceJar") {
    archiveBaseName.set("riff-acceptance")
    from(acceptance.output)
}
// A test image packages the harness jar (Compose packages main's runtime classpath) and gets a RiffAcceptance
// launcher (createDistributable below); a release image never has either.
if (acceptanceImage) dependencies { runtimeOnly(files(acceptanceJar)) }

// Owner, 21 November 2026: Satoshi's licence (ITF FFL) lets the app ship it but not the public repository hold it, so it
// is read from the git-ignored local-fonts folder. Without it the app keeps Inter, and the build says so.
val localSatoshi = rootProject.file("local-fonts/Satoshi-Variable.ttf")
val copyRiffFont = tasks.register<Sync>("copyRiffFont") { // Sync, so a removed local font does not linger in the build
    from(rootProject.file("app/src/main/res/font/inter_variable.ttf"))
    if (localSatoshi.isFile) from(localSatoshi) { rename { "satoshi_variable.ttf" } }
    into(layout.buildDirectory.dir("generated/riffResources/fonts"))
    val missing = !localSatoshi.isFile
    doFirst { if (missing) logger.warn("Riff: local-fonts/Satoshi-Variable.ttf is missing, so this desktop build uses Inter.") }
}
sourceSets.main { resources.srcDir(layout.buildDirectory.dir("generated/riffResources")) }
val copyFontLicense = tasks.register<Copy>("copyFontLicense") {
    from(rootProject.file("licenses/ZXING-APACHE-2.0.txt"),rootProject.file("licenses/INTER-OFL.txt"),rootProject.file("licenses/SATOSHI-ITF-FFL.txt"),rootProject.file("licenses/ICU4J-78.3-LICENSE.txt"),rootProject.file("licenses/ONNXRUNTIME-MIT.txt"),rootProject.file("licenses/BEAT-THIS-MIT.txt"),rootProject.file("licenses/KYANT-BACKDROP-APACHE-2.0.txt"))
    into(layout.buildDirectory.dir("generated/riffResources/META-INF/licenses"))
}
tasks.processResources { dependsOn(copyRiffFont, copyFontLicense) }

// Preserve the existing declared desktop release version; runtime and native package consume this one value.
val riffDesktopVersion = "0.45.0" // D19 (owner, 14 November): the same version as the phone
val desktopIdentityResources = layout.buildDirectory.dir("generated/desktopIdentity")
val generateDesktopBuildIdentity = tasks.register("generateDesktopBuildIdentity") {
    inputs.property("desktopVersion", riffDesktopVersion)
    val lastFmKey=providers.gradleProperty("riffLastfmKey").orElse("")
    val lastFmSecret=providers.gradleProperty("riffLastfmSecret").orElse("")
    inputs.property("lastFmKey",lastFmKey)
    inputs.property("lastFmSecret",lastFmSecret)
    outputs.dir(desktopIdentityResources)
    doLast {
        desktopIdentityResources.get().file("META-INF/riff-desktop.properties").asFile.apply {
            parentFile.mkdirs()
            writeText("version=$riffDesktopVersion\n", Charsets.US_ASCII)
        }
        desktopIdentityResources.get().file("META-INF/riff-lastfm.properties").asFile.apply {
            parentFile.mkdirs()
            val key=Base64.getEncoder().encodeToString(lastFmKey.get().toByteArray(Charsets.UTF_8))
            val secret=Base64.getEncoder().encodeToString(lastFmSecret.get().toByteArray(Charsets.UTF_8))
            writeText("key64=$key\nsecret64=$secret\n",Charsets.US_ASCII)
        }
    }
}
sourceSets.main { resources.srcDir(desktopIdentityResources) }
tasks.processResources { dependsOn(generateDesktopBuildIdentity) }
tasks.test { systemProperty("riff.test.desktopVersion", riffDesktopVersion) }

// PLAN.md Task 1.5: the design tokens are generated from Android's DesignTokens.kt at build time, so they cannot
// drift. The canonical part is everything from RiffSpace up to the doc comment of RiffTheme (a MaterialTheme, which
// desktop does not use), and everything from RiffContrast to the end. It is copied verbatim; only the package line
// changes, and imports the copied part does not use are dropped. -PriffTokenSource=<file> reads another copy (tests).
val riffTokenSource = providers.gradleProperty("riffTokenSource").map { file(it) }
    .orElse(rootProject.layout.projectDirectory.file("app/src/main/java/com/musicglass/personal/DesignTokens.kt").asFile)
val riffTokenOutput = layout.buildDirectory.dir("generated/riffTokens")
val generateCanonicalTokens = tasks.register("generateCanonicalTokens") {
    val source = riffTokenSource
    val output = riffTokenOutput
    inputs.file(source)
    outputs.dir(output)
    doLast {
        val path = source.get()
        val text = path.readText(Charsets.UTF_8).replace("\r\n", "\n")
        fun marker(found: Int, what: String) = found.also { check(it >= 0) { "$path: token marker missing: $what" } }
        check(!Regex("(?m)^import android\\.").containsMatchIn(text)) { "$path imports android.*: desktop cannot use it" }
        val first = marker(text.indexOf("internal object RiffSpace"), "internal object RiffSpace")
        val theme = marker(text.indexOf(" * The one theme"), "the RiffTheme doc comment (\" * The one theme\")")
        val firstEnd = marker(text.lastIndexOf("/**", theme), "the /** before RiffTheme")
        val second = marker(text.indexOf("internal object RiffContrast"), "internal object RiffContrast")
        check(first < firstEnd && firstEnd < second) { "$path: token markers are out of order" }
        // Token objects the desktop declares itself (ui/glass/RiffGlassTokens.kt, recovery R4.2): it ported them before the
        // phone's file had them, with desktop-only values (the owner's 30 x 20 dp slider thumb, 20 Nov) and extras the phone
        // keeps elsewhere. The desktop's copy wins; the phone's object, with its doc comment, is left out of the generated file.
        val desktopOwned = listOf("RiffLiquidSwitch", "RiffLiquidTabs", "RiffLiquidSlider")
        fun withoutDesktopOwned(part: String) = desktopOwned.fold(part) { acc, name ->
            Regex("(?s)(/\\*\\*(?:(?!\\*/).)*\\*/\\n)?internal object $name \\{[^{}]*\\}\\n?").replace(acc, "")
        }
        val body = withoutDesktopOwned(text.substring(first, firstEnd).trim() + "\n\n" + text.substring(second).trim() + "\n")
        val imports = Regex("(?m)^import ([\\w.]+)$").findAll(text).map { it.groupValues[1] }
            .filter { name -> Regex("\\b${Regex.escape(name.substringAfterLast('.'))}\\b").containsMatchIn(body) }
            .joinToString("") { "import $it\n" }
        output.get().file("com/musicglass/desktop/CanonicalTokens.kt").asFile.apply {
            parentFile.mkdirs()
            writeText("// Generated by :desktop:generateCanonicalTokens from app/src/main/java/com/musicglass/personal/DesignTokens.kt.\n" +
                "// Do not edit: change Android's file.\npackage com.musicglass.desktop\n\n$imports\n$body", Charsets.UTF_8)
        }
    }
}
kotlin.sourceSets.main { kotlin.srcDir(generateCanonicalTokens) }

// PLAN.md 12.19 / R3.4 / Task 15.2: the phone's 16 accent presets (ui, icon, partner) generated from Riff+'s
// Appearance.kt, with the 8 Phase-3 colours appended when the local Android tree has not merged them yet.
val riffAccentSource = providers.gradleProperty("riffAccentSource").map { file(it) }
    .orElse(rootProject.layout.projectDirectory.file("app/src/plus/java/com/musicglass/personal/Appearance.kt").asFile)
val riffAccentOutput = layout.buildDirectory.dir("generated/riffAccents")
val generateAccentPresets = tasks.register("generateAccentPresets") {
    val source = riffAccentSource
    val output = riffAccentOutput
    inputs.file(source)
    outputs.dir(output)
    doLast {
        data class RawPreset(val name: String, val key: String, val ui: String, val icon: String, val partnerKey: String?, val partnerIcon: String?)
        val path = source.get()
        val text = path.readText(Charsets.UTF_8)
        val parsed = Regex(
            """(?m)^\s+([A-Z]\w*)\("([a-z]+)",\s*(0x[0-9A-Fa-f]{8}),\s*(0x[0-9A-Fa-f]{8}),\s*(?:"([a-z]+)"|null)(?:,\s*partnerIcon\s*=\s*(0x[0-9A-Fa-f]{8}))?"""
        ).findAll(text).map { m ->
            RawPreset(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4],
                m.groupValues[5].ifEmpty { null }, m.groupValues[6].ifEmpty { null })
        }.toMutableList()
        check(parsed.size >= 8) { "$path: expected at least eight AccentPreset entries, found ${parsed.size}" }
        val phase3Extras = listOf(
            RawPreset("Crimson", "crimson", "0xFFFF787D", "0xFFE5484D", "amber", null),
            RawPreset("Orange", "orange", "0xFFFF9947", "0xFFF7801F", "blue", null),
            RawPreset("Lime", "lime", "0xFFB4E34F", "0xFF9BCB2E", "violet", null),
            RawPreset("Mint", "mint", "0xFF52E5B5", "0xFF2FCF9A", "rose", null),
            RawPreset("Sky", "sky", "0xFF5CC9F5", "0xFF2FB3E8", "orange", null),
            RawPreset("Indigo", "indigo", "0xFF8F9AFF", "0xFF5865F2", "mint", null),
            RawPreset("Magenta", "magenta", "0xFFF275E4", "0xFFD946C8", "sky", null),
            RawPreset("Gold", "gold", "0xFFE5BE55", "0xFFCFA43A", "indigo", null),
        )
        val seen = parsed.map { it.key }.toMutableSet()
        for (extra in phase3Extras) {
            if (seen.add(extra.key)) parsed += extra
        }
        val iconByKey = parsed.associate { it.key to it.icon }
        output.get().file("com/musicglass/desktop/AccentPresets.kt").asFile.apply {
            parentFile.mkdirs()
            writeText(
                "// Generated by :desktop:generateAccentPresets from app/src/plus/java/com/musicglass/personal/Appearance.kt.\n" +
                    "// Do not edit: change Android's file.\npackage com.musicglass.desktop\n\n" +
                    "internal enum class AccentPreset(val key:String,val ui:Long,val icon:Long,val partner:Long) {\n" +
                    parsed.joinToString(",\n") { p ->
                        val partnerHex = p.partnerIcon ?: iconByKey[p.partnerKey] ?: p.icon
                        "    ${p.name}(\"${p.key}\",${p.ui},${p.icon},$partnerHex)"
                    } + ";\n" +
                    "    companion object { fun of(key:String?)=entries.firstOrNull{it.key==key}?:Rose }\n}\n",
                Charsets.UTF_8,
            )
        }
    }
}
kotlin.sourceSets.main { kotlin.srcDir(generateAccentPresets) }

compose.desktop {
    application {
        mainClass = "com.musicglass.desktop.MainKt"
        // Lag audit Fix 7 (27 November 2026): cap the UI JVM heap at 768 MB and let G1 return idle memory to the OS.
        jvmArgs(
            *buildList {
                if (hostIsWindows) {
                    add("--add-modules=jdk.accessibility")
                    add("-Djavax.accessibility.assistive_technologies=com.sun.java.accessibility.AccessBridge")
                }
                add("-Xmx768m")
                add("-XX:+UseG1GC")
                add("-XX:G1PeriodicGCInterval=30000")
            }.toTypedArray(),
        )
        nativeDistributions {
            packageName = "Riff" // D11: the product name
            packageVersion = riffDesktopVersion
            modules(
                *buildList {
                    add("jdk.httpserver")
                    if (hostIsWindows) add("jdk.accessibility")
                    add("jdk.crypto.ec")
                    add("java.sql")
                    add("java.net.http")
                    add("jdk.unsupported")
                    add("java.management")
                }.toTypedArray(),
            )
            targetFormats(
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Exe,
                org.jetbrains.compose.desktop.application.dsl.TargetFormat.Deb,
            )
            windows {
                menuGroup = "Riff"
                perUserInstall = true
                upgradeUuid = "6C31D8DF-8C9B-4F7D-B8D5-A1E2F3B4C5D6"
                iconFile.set(project.file("packaging/riff.ico"))
            }
            linux {
                menuGroup = "AudioVideo"
                appCategory = "Audio"
                iconFile.set(project.file("packaging/riff.png"))
            }
        }
    }
}

// PLAN.md Task 11.2 (21 November 2026): the installer is built from the finished app image. Compose's packageMsi and
// packageExe build from the jars instead, so their installers miss what createDistributable adds afterwards (the native
// DLLs, RiffAudioWorker.exe and the native folder setting) and could not play anything; they now stop with a pointer here.
// packaging/wix/main.wxs replaces jpackage's template to offer Riff under "Open with" for its audio files without taking
// over any default. Compose's own --resource-dir (passed last, so it would win) cannot carry it.
tasks.matching { it.name == "packageMsi" || it.name == "packageExe" || it.name == "packageDistributionForCurrentOS" }.configureEach {
    doFirst { throw GradleException("Build the Windows installer with :desktop:packageRiffMsi (PLAN.md Task 11.2)") }
}
val packageRiffMsi = tasks.register<Exec>("packageRiffMsi") {
    group = "distribution"
    description = "Builds the per-user MSI from the finished app image, with Open-with registration."
    dependsOn("createDistributable", ":unzipWix")
    val image = layout.buildDirectory.dir("compose/binaries/main/app/Riff")
    val wix = project.file("packaging/wix")
    val wixStaged = layout.buildDirectory.dir("wix-resources")
    val wixTools = rootProject.layout.buildDirectory.dir("wix311")
    val dest = layout.buildDirectory.dir("riff-installer")
    inputs.dir(image); inputs.dir(wix); inputs.file("packaging/riff.ico")
    outputs.dir(dest)
    executable = File(System.getProperty("java.home"), "bin/jpackage.exe").absolutePath
    environment("PATH", wixTools.get().asFile.absolutePath + File.pathSeparator + (System.getenv("PATH") ?: ""))
    args("--type", "msi", "--app-image", image.get().asFile.absolutePath, "--dest", dest.get().asFile.absolutePath,
        "--name", "Riff", "--vendor", "Riff", "--description", "Riff — Glass Music Player",
        "--app-version", riffDesktopVersion, "--resource-dir", wixStaged.get().asFile.absolutePath,
        "--icon", project.file("packaging/riff.ico").absolutePath, "--win-dir-chooser", "--win-per-user-install",
        // Owner, 1 December 2026: never the folder that holds Riff's data (%LOCALAPPDATA%\Riff\stable); see main.wxs.
        "--install-dir", "Riff App",
        "--win-menu", "--win-menu-group", "Riff", "--win-shortcut", "--win-shortcut-prompt",
        "--win-upgrade-uuid", "6C31D8DF-8C9B-4F7D-B8D5-A1E2F3B4C5D6")
    doFirst {
        val root = image.get().asFile
        check(!root.resolve("RiffAcceptance.exe").exists()) { "The app image is an acceptance image; rebuild it without -PriffAcceptanceImage" }
        check(root.resolve("RiffAudioWorker.exe").isFile && root.resolve("app/native/riff_audio.dll").isFile) { "The app image is incomplete" }
        val stagedDir = wixStaged.get().asFile
        stagedDir.deleteRecursively()
        stagedDir.mkdirs()
        wix.resolve("main.wxs").copyTo(stagedDir.resolve("main.wxs"), overwrite = true)
        val banner = wix.resolve("riff-banner.bmp").absolutePath
        val dialog = wix.resolve("riff-dialog.bmp").absolutePath
        check(File(banner).isFile && File(dialog).isFile) { "WiX branding BMPs missing in ${wix.absolutePath}" }
        stagedDir.resolve("overrides.wxi").writeText(
            """<?xml version="1.0" encoding="utf-8"?>
<Include>
  <?define RiffBannerBmp="$banner"?>
  <?define RiffDialogBmp="$dialog"?>
</Include>
""",
            Charsets.UTF_8,
        )
        dest.get().asFile.deleteRecursively()
    }
}

val packageRiffDeb = tasks.register<Exec>("packageRiffDeb") {
    group = "distribution"
    description = "Builds the Linux x64 .deb package from the finished Linux app image."
    onlyIf { hostIsLinux }
    dependsOn("createDistributable")
    val image = layout.buildDirectory.dir("compose/binaries/main/app/Riff")
    val dest = layout.buildDirectory.dir("riff-installer")
    inputs.dir(image)
    inputs.file("packaging/riff.png")
    outputs.dir(dest)
    executable = File(System.getProperty("java.home"), "bin/jpackage").absolutePath
    args(
        "--type", "deb",
        "--app-image", image.get().asFile.absolutePath,
        "--dest", dest.get().asFile.absolutePath,
        "--name", "Riff",
        "--linux-package-name", "riff",
        "--vendor", "Riff",
        "--description", "Riff — Glass Music Player",
        "--app-version", riffDesktopVersion,
        "--icon", project.file("packaging/riff.png").absolutePath,
        "--linux-shortcut",
        "--linux-menu-group", "AudioVideo",
        "--linux-app-category", "Audio",
    )
    doFirst {
        val root = image.get().asFile
        check(root.resolve("bin/RiffAudioWorker").isFile && root.resolve("lib/app/native/libriff_audio.so").isFile) {
            "The Linux app image is incomplete"
        }
        dest.get().asFile.mkdirs()
    }
}





val providerProbe = configurations.create("providerProbe") {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.attribute,
            org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType.jvm)
    }
}
dependencies { add(providerProbe.name, libs.desktop.innertubex) }
// PLAN.md Task 1.7: desktop's provider version is its own catalog entry. Check the probe and the real runtime graph
// both resolve exactly that version, so a transitive or Android-side change can't move it unnoticed.
val desktopProviderVersion = libs.desktop.innertubex.get().version
tasks.register("verifyProviderJvm") {
    val probeFiles = providerProbe
    val runtimeFiles = configurations.named("runtimeClasspath")
    val expected = "innertubex-desktop-$desktopProviderVersion.jar"
    val report = layout.buildDirectory.file("reports/provider-jvm.txt")
    outputs.file(report)
    outputs.upToDateWhen { false }
    doLast {
        val files = probeFiles.resolve()
        check(files.none { it.extension == "aar" }) { "Android AAR leaked into the desktop provider graph" }
        check(files.any { it.name.startsWith("innertubex-desktop-") }) { "No desktop provider artifact" }
        for ((graph, resolved) in listOf("providerProbe" to files, "runtimeClasspath" to runtimeFiles.get().resolve())) {
            val providers = resolved.map { it.name }.filter { it.startsWith("innertubex-desktop-") }
            check(providers == listOf(expected)) {
                "$graph resolves $providers, but gradle/libs.versions.toml desktop-innertubex says $expected"
            }
        }
        report.get().asFile.apply { parentFile.mkdirs(); writeText(files.map { it.name }.sorted().joinToString("\n")) }
    }
}

// Media3SilenceOracleTest runs Android's own silence-skipping bytecode as the reference. Its two AARs are resolved
// here, test-only and non-transitive, so the test does not depend on the Android build having filled the Gradle cache
// first (the desktop CI job never builds Android). Nothing from this configuration reaches the desktop app.
val media3Oracle = configurations.create("media3Oracle") {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
}
dependencies {
    val media3 = libs.versions.media3.get()
    add(media3Oracle.name, "androidx.media3:media3-exoplayer:$media3@aar")
    add(media3Oracle.name, "androidx.media3:media3-common:$media3@aar")
}
tasks.test {
    val aars = media3Oracle
    inputs.files(aars).withPropertyName("media3OracleAars").withNormalizer(ClasspathNormalizer::class)
    doFirst { systemProperty("riff.test.media3.aars", aars.files.joinToString(File.pathSeparator) { it.absolutePath }) }
}



sqldelight {
    databases {
        create("DesktopSessionDb") {
            packageName.set("com.musicglass.desktop.storage")
        }
    }
}


tasks.test { exclude("**/NativeAudioIntegrationTest*","**/DownloadIntegrationTest*") }
// The native tests start child JVMs on these classpaths. Passed as files, not as -D values: two full classpaths on the
// test JVM's own command line exceed Windows' 32K limit from a worktree's longer path (found in PLAN.md Task 3.9).
fun Test.childClasspaths() {
    val runtime = sourceSets.test.get().runtimeClasspath
    val production = sourceSets.main.get().runtimeClasspath
    val directory = layout.buildDirectory.dir("native-test-classpaths/$name").get().asFile
    systemProperty("riff.test.runtime.classpath.file", directory.resolve("runtime.txt").absolutePath)
    systemProperty("riff.test.production.classpath.file", directory.resolve("production.txt").absolutePath)
    doFirst {
        directory.mkdirs()
        directory.resolve("runtime.txt").writeText(runtime.asPath)
        directory.resolve("production.txt").writeText(production.asPath)
    }
}
tasks.test { childClasspaths() }

tasks.register<Test>("nativeAudioTest") {
    childClasspaths()
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("com.musicglass.desktop.NativeAudioIntegrationTest");includeTestsMatching("com.musicglass.desktop.DownloadIntegrationTest") }
    systemProperty("riff.native.dir", layout.buildDirectory.dir("native").get().asFile.absolutePath)
    systemProperty("riff.corpus.dir", rootProject.file("artifacts/desktop/phase1/corpus").absolutePath)
}
tasks.register<JavaExec>("probeDesktopProvider") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.DesktopProviderProbe")
    args(rootProject.file("artifacts/desktop/phase1/provider-probe").absolutePath, "dQw4w9WgXcQ")
}
// Playback startup speed plan, Phase 0 (25 November 2026): paired timing runs, read-only and signed out, in an
// isolated data folder. -PstartupProbeRuns=N sets the run count.
tasks.register<JavaExec>("probeDesktopStartup") {
    classpath = acceptance.runtimeClasspath
    dependsOn("buildDesktopNative")
    mainClass.set("com.musicglass.desktop.DesktopStartupTimingProbe")
    systemProperty("riff.data.dir", layout.buildDirectory.dir("startup-probe").get().asFile.absolutePath)
    args("dQw4w9WgXcQ", (findProperty("startupProbeRuns") as String?) ?: "5", (findProperty("startupProbeCases") as String?) ?: "basic")
}


val buildDesktopNative = tasks.register<Exec>("buildDesktopNative") {
    workingDir(rootProject.projectDir)
    if (hostIsWindows) {
        commandLine("python", "scripts/desktop/build-phase1-native.py")
        inputs.file(rootProject.file("native/riff-audio/riff_audio.cpp"))
        inputs.file(rootProject.file("native/riff-audio/vendor/soundtouch-2.4.1.tar.gz"))
        inputs.file(rootProject.file(".toolchain/desktop-native/download-manifest.json"))
        inputs.file(rootProject.file("native/riff-audio/dependencies.json"))
        outputs.file(layout.buildDirectory.file("native/riff_audio.dll"))
    } else {
        commandLine("python3", "scripts/desktop/build-linux-native.py")
        inputs.file(rootProject.file("native/riff-audio/riff_audio_linux.cpp"))
        inputs.file(rootProject.file("native/riff-audio/vendor/soundtouch-2.4.1.tar.gz"))
        inputs.file(rootProject.file("scripts/desktop/build-linux-native.py"))
        outputs.file(layout.buildDirectory.file("native/libriff_audio.so"))
    }
}
val buildWindowsNative = tasks.register<Exec>("buildWindowsNative") {
    onlyIf { hostIsWindows }
    workingDir(rootProject.projectDir)
    commandLine("python", "scripts/desktop/build-windows-native.py")
    inputs.dir(rootProject.file("native/riff-windows"))
    inputs.file(rootProject.file("scripts/desktop/build-windows-native.py"))
    if (hostIsWindows) {
        inputs.dir(File(System.getenv("WINDIR") ?: "C:/Windows", "SysWOW64/WinMetadata"))
    }
    outputs.file(layout.buildDirectory.file("native/riff_windows.dll"))
    outputs.file(rootProject.file("artifacts/desktop/phase4/windows-observer.exe"))
}
tasks.register<JavaExec>("windowsPlatformAcceptance") {
    dependsOn("acceptanceClasses",buildWindowsNative)
    classpath=acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.WindowsPlatformAcceptance")
    args(rootProject.file("artifacts/desktop/phase4").absolutePath)
}

tasks.named("nativeAudioTest") { dependsOn(buildDesktopNative) }
// App size prep (Track 4): strip debug symbols, headers, man pages and use zip-9 compression in jlink.
tasks.withType<org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask>().configureEach {
    freeArgs.addAll("--strip-debug", "--no-header-files", "--no-man-pages", "--compress=zip-9")
}
tasks.matching { it.name == "createDistributable" }.configureEach {
    dependsOn(buildDesktopNative,buildWindowsNative)
    // A release image and a test image share one output folder, so switching kinds must rebuild it.
    inputs.property("riffAcceptanceImage", acceptanceImage)
    inputs.property("stripNonWinX64Jars", true)
    inputs.dir(layout.buildDirectory.dir("native"))
    inputs.files(rootProject.file("licenses/CPPWINRT-MIT.txt"),rootProject.file("licenses/FFMPEG-LGPL-3.0.txt"),rootProject.file("LICENSE"),rootProject.file("native/riff-audio/README.md"),rootProject.file("native/riff-audio/dependencies.json"))
    doLast {
        val image = layout.buildDirectory.dir("compose/binaries/main/app/Riff").get().asFile
        val appDir = if (hostIsWindows) image.resolve("app") else image.resolve("lib/app")
        // App size prep (Track 4): strip foreign native binaries from onnxruntime, sqlite-jdbc, and jna JARs.
        fun stripJarEntries(jar: File, keep: (String) -> Boolean, requiredEntry: String) {
            val tmp = File(jar.parentFile, jar.name + ".stripped.tmp")
            var keptRequired = false
            ZipFile(jar).use { src ->
                ZipOutputStream(tmp.outputStream().buffered()).use { dst ->
                    dst.setLevel(Deflater.BEST_COMPRESSION)
                    val entries = src.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        val name = e.name
                        if (!keep(name)) continue
                        if (name == requiredEntry) keptRequired = true
                        val outEntry = ZipEntry(name).apply { time = e.time }
                        dst.putNextEntry(outEntry)
                        if (!e.isDirectory) src.getInputStream(e).use { it.copyTo(dst) }
                        dst.closeEntry()
                    }
                }
            }
            check(keptRequired) { "Expected native entry '$requiredEntry' missing after stripping ${jar.name}" }
            if (!jar.delete() || !tmp.renameTo(jar)) {
                tmp.copyTo(jar, overwrite = true)
                tmp.delete()
            }
        }
        val jnaNativeDir = Regex("^com/sun/jna/(?:win32-|darwin-|linux-|sunos-|freebsd-|openbsd-|dragonflybsd-|aix-|netbsd-|w32ce-)[^/]*/.*")
        appDir.listFiles { f -> f.isFile && f.extension == "jar" }?.forEach { jar ->
            if (hostIsWindows) {
                when {
                    jar.name.startsWith("onnxruntime-") -> stripJarEntries(
                        jar,
                        keep = { name -> name.endsWith(".class") || !name.startsWith("ai/onnxruntime/native/") || name.startsWith("ai/onnxruntime/native/win-x64/") },
                        requiredEntry = "ai/onnxruntime/native/win-x64/onnxruntime.dll",
                    )
                    jar.name.startsWith("sqlite-jdbc-") -> stripJarEntries(
                        jar,
                        keep = { name -> name.endsWith(".class") || !name.startsWith("org/sqlite/native/") || name.startsWith("org/sqlite/native/Windows/x86_64/") },
                        requiredEntry = "org/sqlite/native/Windows/x86_64/sqlitejdbc.dll",
                    )
                    jar.name.startsWith("jna-") && !jar.name.startsWith("jna-platform-") -> {
                        stripJarEntries(
                            jar,
                            keep = { name -> name.endsWith(".class") || !jnaNativeDir.matches(name) || name.startsWith("com/sun/jna/win32-x86-64/") },
                            requiredEntry = "com/sun/jna/win32-x86-64/jnidispatch.dll",
                        )
                        // Guard against ever stripping JNA's com/sun/jna/win32/*.class package needed by Native.initIDs().
                        ZipFile(jar).use { z ->
                            check(z.getEntry("com/sun/jna/win32/DLLCallback.class") != null) {
                                "JNA win32 Java classes missing after stripping ${jar.name}"
                            }
                        }
                    }
                }
            } else if (hostIsLinux) {
                when {
                    jar.name.startsWith("onnxruntime-") -> stripJarEntries(
                        jar,
                        keep = { name -> name.endsWith(".class") || !name.startsWith("ai/onnxruntime/native/") || name.startsWith("ai/onnxruntime/native/linux-x64/") },
                        requiredEntry = "ai/onnxruntime/native/linux-x64/libonnxruntime.so",
                    )
                    jar.name.startsWith("sqlite-jdbc-") -> stripJarEntries(
                        jar,
                        keep = { name -> name.endsWith(".class") || !name.startsWith("org/sqlite/native/") || name.startsWith("org/sqlite/native/Linux/x86_64/") },
                        requiredEntry = "org/sqlite/native/Linux/x86_64/libsqlitejdbc.so",
                    )
                    jar.name.startsWith("jna-") && !jar.name.startsWith("jna-platform-") -> stripJarEntries(
                        jar,
                        keep = { name -> name.endsWith(".class") || !jnaNativeDir.matches(name) || name.startsWith("com/sun/jna/linux-x86-64/") },
                        requiredEntry = "com/sun/jna/linux-x86-64/libjnidispatch.so",
                    )
                }
            }
        }
        copy {
            from(layout.buildDirectory.dir("native"))
            if (hostIsWindows) {
                include("riff_webview.dll", "WebView2Loader.dll", "riff_windows.dll", "riff_audio.dll", "avutil-60.dll", "swresample-6.dll", "avcodec-62.dll", "avformat-62.dll")
            } else {
                include("libriff_audio.so")
            }
            into(appDir.resolve("native"))
        }
        copy { from(rootProject.file("licenses/CPPWINRT-MIT.txt"));from(rootProject.file("LICENSE"));from(rootProject.file("licenses/FFMPEG-LGPL-3.0.txt"));from(rootProject.file("licenses/SOUNDTOUCH-LGPL-2.1.txt"));from(rootProject.file("native/riff-audio/vendor/soundtouch-2.4.1.tar.gz"));from(rootProject.file("native/riff-audio/README.md"));from(rootProject.file("native/riff-audio/dependencies.json"));into(appDir.resolve("native/licenses")) }
        if (hostIsWindows) {
            copy { from(rootProject.file("native/riff-windows/README.md"));from(rootProject.file("native/riff-windows/dependencies.json"));into(appDir.resolve("native/licenses/riff-windows")) }
        }
        val cfg = appDir.resolve("Riff.cfg")
        check(cfg.isFile) { "Packaged launcher configuration missing" }
        val content = cfg.readText().lineSequence().filterNot { it.startsWith("java-options=-Driff.native.dir=") }.joinToString("\n") + "\njava-options=-Driff.native.dir=$" + "APPDIR/native\n"
        cfg.writeText(content)
        val mainBin = if (hostIsWindows) image.resolve("Riff.exe") else image.resolve("bin/Riff")
        val workerBin = if (hostIsWindows) image.resolve("RiffAudioWorker.exe") else image.resolve("bin/RiffAudioWorker")
        mainBin.copyTo(workerBin, overwrite = true)
        if (!hostIsWindows) workerBin.setExecutable(true)
        // Keep the soaked audio worker launcher untouched by UI heap/GC flags (Lag audit Fix 7).
        val workerContent = content.lineSequence()
            .filterNot { it.startsWith("java-options=-Xmx") || it.startsWith("java-options=-XX:+UseG1GC") || it.startsWith("java-options=-XX:G1PeriodicGCInterval=") }
            .joinToString("\n") + "\n"
        appDir.resolve("RiffAudioWorker.cfg").writeText(workerContent.replace("com.musicglass.desktop.MainKt", "com.musicglass.desktop.AudioWorkerMain"))
        if (acceptanceImage && hostIsWindows) {
            image.resolve("Riff.exe").copyTo(image.resolve("RiffAcceptance.exe"), overwrite = true)
            appDir.resolve("RiffAcceptance.cfg").writeText(content.replace("com.musicglass.desktop.MainKt", "com.musicglass.desktop.RiffAcceptance"))
        }
    }
}
tasks.withType<JavaExec>().configureEach {
    systemProperty("riff.native.dir", layout.buildDirectory.dir("native").get().asFile.absolutePath)
}

val prepareNativeCorpus=tasks.register<Exec>("prepareNativeCorpus") {
    workingDir(rootProject.projectDir)
    commandLine("python","scripts/desktop/prepare-phase1-corpus.py")
    dependsOn(buildDesktopNative)
}
tasks.named("nativeAudioTest") { dependsOn(prepareNativeCorpus) }

tasks.register<JavaExec>("phaseTwoAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.PhaseTwoAcceptance")
    dependsOn(buildDesktopNative,prepareNativeCorpus)
    args(rootProject.file("artifacts/desktop/phase2/acceptance").absolutePath,rootProject.file("artifacts/desktop/phase1/corpus").absolutePath)
}

tasks.register<JavaExec>("phaseTwoCatalogProbe") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.PhaseTwoCatalogProbe")
    args(rootProject.file("artifacts/desktop/phase2/catalog-probe").absolutePath)
}

tasks.test { exclude("**/CodecAcceptanceTest*","**/M4aCodecTest*") }
val prepareCodecCorpus=tasks.register<Exec>("prepareCodecCorpus") {
    workingDir(rootProject.projectDir)
    commandLine("python","scripts/desktop/prepare-phase3-corpus.py")
}
tasks.register<Test>("nativeCodecTest") {
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    filter{includeTestsMatching("com.musicglass.desktop.CodecAcceptanceTest");includeTestsMatching("com.musicglass.desktop.M4aCodecTest")}
    systemProperty("riff.repo.root",rootProject.projectDir.absolutePath)
    systemProperty("riff.native.dir",layout.buildDirectory.dir("native").get().asFile.absolutePath)
    dependsOn(buildDesktopNative,prepareCodecCorpus)
}

tasks.register("stageSoakRuntime") {
    dependsOn(tasks.jar,"acceptanceClasses",":desktop-data:jar",buildDesktopNative)
    doLast {
        val root=rootProject.file("artifacts/desktop/phase3/soak").apply{mkdirs()}
        val destination=Files.createTempDirectory(root.toPath(),"runtime-").toFile()
        val libraries=destination.resolve("lib").apply{mkdirs()}
        val classes=destination.resolve("classes").apply{mkdirs()}
        acceptance.runtimeClasspath.files.filter{it.exists()}.forEach{entry->if(entry.isDirectory)copy{from(entry);into(classes)}else entry.copyTo(libraries.resolve(entry.name))}
        copy{from(layout.buildDirectory.dir("native"));include("riff_audio.dll","avutil-60.dll","swresample-6.dll","avcodec-62.dll","avformat-62.dll","codec-capabilities.json");into(destination.resolve("native"))}
        val evidence=destination.resolve("evidence").apply{mkdirs()}
        fun quote(value:String)="\""+value.replace("\\","\\\\").replace("\"","\\\"")+"\""
        destination.resolve("launch.args").writeText(listOf(quote("-Driff.native.dir="+destination.resolve("native").absolutePath),"-cp",quote(classes.absolutePath+File.pathSeparator+libraries.absolutePath+"/*"),"com.musicglass.desktop.PhaseThreeSoak",quote(rootProject.file("artifacts/desktop/phase3/corpus").absolutePath),quote(evidence.absolutePath),"28800","--queue-edits","--blends").joinToString("\n"))
        root.resolve("latest-runtime.txt").writeText(destination.absolutePath)
        destination.resolve("native-sha256.txt").writeText(MessageDigest.getInstance("SHA-256").digest(destination.resolve("native/riff_audio.dll").readBytes()).joinToString(""){"%02x".format(it)})
        destination.resolve("runtime-sha256.txt").writeText(destination.walkTopDown().filter{it.isFile&&it.name!="runtime-sha256.txt"}.sortedBy{it.relativeTo(destination).invariantSeparatorsPath}.joinToString("\n"){file->
            MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}+"  "+file.relativeTo(destination).invariantSeparatorsPath
        })
        println("Staged isolated soak runtime: "+destination.absolutePath)
    }
}

tasks.register<JavaExec>("phaseThreeAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.PhaseThreeAcceptance")
    dependsOn(buildDesktopNative,prepareCodecCorpus)
    args(rootProject.file("artifacts/desktop/phase3/corpus").absolutePath,rootProject.file("artifacts/desktop/phase3/acceptance").absolutePath)
}

tasks.register<JavaExec>("remoteStreamDecodeAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.RemoteStreamDecodeAcceptance")
    dependsOn(buildDesktopNative)
    // khnokW3Mw24 reports "This track is unavailable" since 11 November (R1.7); dQw4w9WgXcQ resolves and decodes in full.
    args(rootProject.file("artifacts/desktop/phase3/remote-full-decode").absolutePath,"dQw4w9WgXcQ")
}

tasks.register<JavaExec>("phaseTwoHistoryAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.PhaseTwoHistoryAcceptance")
    dependsOn(buildDesktopNative,prepareNativeCorpus)
    args(rootProject.file("artifacts/desktop/phase3/history-acceptance").absolutePath,rootProject.file("artifacts/desktop/phase1/corpus/reference-long.flac").absolutePath)
}

tasks.register<JavaExec>("remotePlaybackEnduranceAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.RemotePlaybackEnduranceAcceptance")
    dependsOn(buildDesktopNative)
    args(rootProject.file("artifacts/desktop/phase3/remote-playback-endurance").absolutePath,"khnokW3Mw24","180")
}

tasks.register<JavaExec>("codecLifecycleAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.CodecLifecycleAcceptance")
    dependsOn(buildDesktopNative,prepareCodecCorpus)
    args(rootProject.file("artifacts/desktop/phase3/corpus").absolutePath,rootProject.file("artifacts/desktop/phase3/codec-lifecycle.json").absolutePath)
}

tasks.register<JavaExec>("recorderHandleDiagnostic") {
    classpath=sourceSets.test.get().runtimeClasspath
    mainClass.set("com.musicglass.desktop.RecorderHandleDiagnostic")
    dependsOn(tasks.testClasses,buildDesktopNative)
    maxHeapSize="128m"
    jvmArgs("-XX:FlightRecorderOptions=maxchunksize=1m")
    args(rootProject.file("artifacts/desktop/phase3/soak/recorder-handle-diagnostic.json").absolutePath)
}


tasks.register<JavaExec>("downloadPlaybackAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.DownloadPlaybackAcceptance")
    dependsOn(buildDesktopNative)
    maxHeapSize="256m"
    args(rootProject.file("artifacts/desktop/phase3/download-playback-acceptance").absolutePath,"khnokW3Mw24")
}


tasks.register<JavaExec>("playbackIntentAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.PlaybackIntentAcceptance")
    dependsOn(buildDesktopNative,prepareNativeCorpus)
    args(rootProject.file("artifacts/desktop/phase3/playback-intent-acceptance").absolutePath,rootProject.file("artifacts/desktop/phase1/corpus/reference-long.flac").absolutePath)
}


tasks.register<JavaExec>("canonicalEqualizerAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.CanonicalEqualizerAcceptance")
    dependsOn(buildDesktopNative,prepareNativeCorpus)
    args(rootProject.file("artifacts/desktop/phase3/canonical-equalizer-acceptance").absolutePath,rootProject.file("artifacts/desktop/phase1/corpus/reference-long.flac").absolutePath)
}


tasks.register<JavaExec>("playbackSpeedAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.PlaybackSpeedAcceptance")
    dependsOn(buildDesktopNative,prepareNativeCorpus)
    args(rootProject.file("artifacts/desktop/phase3/playback-speed-acceptance").absolutePath,rootProject.file("artifacts/desktop/phase1/corpus/reference-long.flac").absolutePath)
}

tasks.register<Test>("nativeBackgroundTest") {
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    filter {
        includeTestsMatching("com.musicglass.desktop.NativeAudioIntegrationTest")
        includeTestsMatching("com.musicglass.desktop.DownloadIntegrationTest")
        excludeTestsMatching("*.actualDualDeckPipelineReachesWindowsLoopback")
    }
    childClasspaths()
    systemProperty("riff.native.dir",layout.buildDirectory.dir("native").get().asFile.absolutePath)
    systemProperty("riff.corpus.dir",rootProject.file("artifacts/desktop/phase1/corpus").absolutePath)
    dependsOn(buildDesktopNative,prepareNativeCorpus)
}


tasks.register<JavaExec>("episodeSpeedAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.EpisodeSpeedAcceptance")
    dependsOn(buildDesktopNative,prepareNativeCorpus)
    args(rootProject.file("artifacts/desktop/phase3/episode-speed-acceptance").absolutePath,rootProject.file("artifacts/desktop/phase1/corpus/reference-long.flac").absolutePath)
}


tasks.register<JavaExec>("encorePlaybackAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.EncorePlaybackAcceptance")
    dependsOn(buildDesktopNative,prepareNativeCorpus)
    args(rootProject.file("artifacts/desktop/phase3/encore-playback-acceptance").absolutePath,rootProject.file("artifacts/desktop/phase1/corpus/reference-long.flac").absolutePath)
}


tasks.register<JavaExec>("genreLookupAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.GenreLookupAcceptance")
    args(rootProject.file("artifacts/desktop/phase3/genre-lookup-acceptance").absolutePath)
}

val copyDesktopBeatModel=tasks.register<Copy>("copyDesktopBeatModel"){
    val model=rootProject.file("app/src/plus/assets/automix/beat-this-small0-int8.onnx")
    from(model);into(layout.buildDirectory.dir("generated/riffResources/automix"))
    doFirst{
        check(model.length()==4655416L)
        check(MessageDigest.getInstance("SHA-256").digest(model.readBytes()).joinToString(""){"%02x".format(it)}=="0e8b1cf3608dba5459826e940df4f15982a06e420e7a4d2b0a1a04acc587e32c"){"Beat model differs from the owner-approved Android asset"}
    }
}
tasks.processResources{dependsOn(copyDesktopBeatModel)}

tasks.register<JavaExec>("automixAnalysisAcceptance"){
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.automix.DesktopAutomixAnalysisAcceptance")
    maxHeapSize="256m"
    args(rootProject.file("artifacts/automix/pcm").absolutePath,rootProject.file("artifacts/desktop/phase3/automix-analysis").absolutePath)
}

// This explicit acceptance needs the retained owner-selected PCM excerpts; never a normal unit-test fixture.
tasks.test { exclude("**/AutomixRecordedIntegrationTest*") }
val prepareAutomixRecordedCorpus=tasks.register<Exec>("prepareAutomixRecordedCorpus") {
    workingDir(rootProject.projectDir)
    commandLine("python","scripts/desktop/prepare-automix-recorded-corpus.py")
}
tasks.register<Test>("automixRecordedTest") {
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    filter{includeTestsMatching("com.musicglass.desktop.AutomixRecordedIntegrationTest")}
    systemProperty("riff.native.dir",layout.buildDirectory.dir("native").get().asFile.absolutePath)
    systemProperty("riff.recorded.dir",rootProject.file("artifacts/desktop/phase3/automix-recorded-corpus").absolutePath)
    dependsOn(buildDesktopNative,prepareAutomixRecordedCorpus)
}

// Recovery R1.4: the 50k-row library timing (under 100 ms) failed at 112 ms in a loaded unit lane and passed at 35 ms
// alone. It is a wall-clock check, so it runs by itself after the unit tests, never alongside other Gradle forks.
tasks.test { exclude("**/LargeLibraryBenchmarkTest*") }
tasks.register<Test>("largeLibraryTimingTest") {
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    filter{includeTestsMatching("com.musicglass.desktop.LargeLibraryBenchmarkTest")}
    maxParallelForks=1
    mustRunAfter(tasks.test,":desktop-data:test")
}

tasks.register<JavaExec>("remoteSeekTimingAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.RemoteSeekTimingAcceptance")
    dependsOn(buildDesktopNative)
    // Network-only cold-seek timing (PLAN 2.15, recovery R1.11); opens no audio endpoint.
    args(rootProject.file("artifacts/desktop/phase3/remote-seek-timing").absolutePath,"dQw4w9WgXcQ","180")
}

tasks.register<JavaExec>("remoteRestartAcceptance") {
    classpath = acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.RemoteRestartAcceptance")
    dependsOn(buildDesktopNative)
    // khnokW3Mw24 is unavailable since 11 November (R1.7); dQw4w9WgXcQ resolves. Plays through WASAPI, so it waits for the listening hold.
    args(rootProject.file("artifacts/desktop/phase3/remote-restart-acceptance").absolutePath,"dQw4w9WgXcQ")
}

tasks.processResources { from(rootProject.file("app/src/main/res/drawable/ic_launcher_foreground.xml")) { rename { "riff-launcher.xml" } } }

tasks.matching { it.name == "run" }.configureEach { dependsOn(buildWindowsNative,buildDesktopNative) }

// Test-source gallery; independent of the audio and visible-window acceptance tasks.
tasks.register<JavaExec>("renderGallery") {
    dependsOn(tasks.testClasses)
    classpath=sourceSets.test.get().runtimeClasspath
    mainClass.set("com.musicglass.desktop.OffscreenGallery")
    args(providers.gradleProperty("riffGalleryOutput").getOrElse(rootProject.file("artifacts/desktop/gallery/current").absolutePath))
    providers.gradleProperty("riffGallerySection").orNull?.let{args(it)}
    maxHeapSize="1536m"
}

tasks.processResources { from(rootProject.file("licenses/MATERIAL-ICONS-APACHE-2.0.txt")) { into("META-INF/licenses") } }

// These background tests and renderers must fail rather than opening an AWT window.
tasks.test { systemProperty("java.awt.headless","true") }
tasks.named<JavaExec>("renderGallery") { systemProperty("java.awt.headless","true") }

// Owner, 21 November 2026: the overnight UI audit's offscreen sweep (pictures plus every node's bounds), test-only.
// Owner, 22 November 2026: the overnight walk presses every clickable of the sweep's screens, offscreen and offline.
tasks.register<JavaExec>("auditWalk") {
    dependsOn(tasks.testClasses)
    classpath=sourceSets.test.get().runtimeClasspath
    mainClass.set("com.musicglass.desktop.AuditWalk")
    args(providers.gradleProperty("riffAuditOutput").getOrElse(rootProject.file("artifacts/desktop/audit/walk").absolutePath))
    providers.gradleProperty("riffAuditOnly").orNull?.let{args(it)}
    systemProperty("java.awt.headless","true")
    maxHeapSize="2048m"
}

tasks.register<JavaExec>("auditSweep") {
    dependsOn(tasks.testClasses)
    classpath=sourceSets.test.get().runtimeClasspath
    mainClass.set("com.musicglass.desktop.AuditSweep")
    args(providers.gradleProperty("riffAuditOutput").getOrElse(rootProject.file("artifacts/desktop/audit/sweep").absolutePath))
    providers.gradleProperty("riffAuditOnly").orNull?.let{args(it)}
    systemProperty("java.awt.headless","true")
    maxHeapSize="2048m"
}

tasks.processResources { from(rootProject.file("NOTICE.md")) { into("META-INF") } }

tasks.processResources { from(rootProject.file("CHANGELOG.md")) }

tasks.register<JavaExec>("phaseSixCatalogProbe") {
    classpath=acceptance.runtimeClasspath
    mainClass.set("com.musicglass.desktop.PhaseSixCatalogProbe")
    args(rootProject.file("artifacts/desktop/phase6/live-catalog").absolutePath)
    systemProperty("java.awt.headless","true")
}

// R2.16: the 10,000-song warm-query budget is measured by itself, never under the desktop lane's load.
tasks.test { exclude("**/LyricsSearchTimingTest*") }
tasks.register<Test>("lyricsSearchTimingTest") {
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("com.musicglass.desktop.LyricsSearchTimingTest") }
    systemProperty("java.awt.headless","true")
    systemProperty("riff.lyrics.memoryBaseline",providers.gradleProperty("riffLyricsMemoryBaseline").getOrElse("false"))
    testLogging.showStandardStreams=true
}

// R2.18 validation: keep selection correctness in test; measure the existing 100 ms wall-clock budget alone.
tasks.test { exclude("**/PreparedNextTimingTest*") }
tasks.register<Test>("preparedNextTimingTest") {
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("com.musicglass.desktop.PreparedNextTimingTest") }
    systemProperty("java.awt.headless","true")
    testLogging.showStandardStreams=true
}

// The release always uses the single Android asset. Verification-only input permits a negative integrity check.
fun verifyAutoEqAsset(file:File) {
    check(file.length()==454000L){"AutoEq asset size changed"}
    check(MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}=="82dedbc015f9178e5e259aa07f83d73bb986f9b1138512baee71af9684e2b027"){"AutoEq asset differs from the approved Android snapshot"}
}
val copyDesktopAutoEq=tasks.register<Copy>("copyDesktopAutoEq") {
    val asset=rootProject.file("app/src/plus/assets/autoeq/profiles.tsv")
    from(asset);into(layout.buildDirectory.dir("generated/riffResources/autoeq"))
    doFirst{verifyAutoEqAsset(asset)}
}
tasks.register("verifyDesktopAutoEqAsset") {
    doLast{verifyAutoEqAsset(providers.gradleProperty("riffAutoEqVerificationFile").orNull?.let{rootProject.file(it)}?:rootProject.file("app/src/plus/assets/autoeq/profiles.tsv"))}
}
tasks.processResources {
    dependsOn(copyDesktopAutoEq)
    from(rootProject.file("licenses/AUTOEQ-MIT.txt")){into("META-INF/licenses")}
}

// Approved pinned WebView2 SDK; normal builds use only the verified offline cache.
val buildWebView2Native=tasks.register<Exec>("buildWebView2Native") {
    onlyIf { hostIsWindows }
    workingDir(rootProject.projectDir)
    commandLine("python","scripts/desktop/build-webview2-native.py")
    inputs.files(rootProject.fileTree("native/riff-webview"),rootProject.file("scripts/desktop/build-webview2-native.py"),rootProject.file("scripts/desktop/prepare-webview2-sdk.py"))
    outputs.files(layout.buildDirectory.file("native/riff_webview.dll"),layout.buildDirectory.file("native/WebView2Loader.dll"))
}
tasks.matching{it.name=="run"||it.name=="createDistributable"}.configureEach{dependsOn(buildWebView2Native)}
tasks.processResources{from(rootProject.file("licenses/WEBVIEW2-BSD-3-CLAUSE.txt")){into("META-INF/licenses")}}

// R2.27: owner approved bundling Android's exact Spleeter asset, 14 November 2026.
val copyDesktopSingModel=tasks.register<Copy>("copyDesktopSingModel"){
    val model=rootProject.file("app/src/plus/assets/sing/spleeter-2stems.onnx")
    from(model);into(layout.buildDirectory.dir("generated/riffResources/sing"))
    doFirst{
        check(model.length()==78610631L)
        val hash=MessageDigest.getInstance("SHA-256")
        model.inputStream().use{input->val bytes=ByteArray(65536);while(true){val n=input.read(bytes);if(n<0)break;hash.update(bytes,0,n)}}
        check(hash.digest().joinToString(""){"%02x".format(it)}=="6fab07d704beb79a562f4f2244583400a688d34606e3108a8d6ff05a1640e4ce"){"Sing model differs from the owner-approved Android asset"}
    }
}
tasks.processResources{dependsOn(copyDesktopSingModel);from(rootProject.file("licenses/SPLEETER-MIT.txt")){into("META-INF/licenses")}}

// PLAN.md Task 15.16: bundle Google Research YAMNet int8 (4.75 MiB, Apache 2.0) for "Sounds like this" & mood tags.
val copyDesktopYamnetModel = tasks.register<Copy>("copyDesktopYamnetModel") {
    val androidModel = rootProject.file("app/src/plus/assets/audio/yamnet-int8.onnx")
    val desktopModel = project.file("models/yamnet-int8.onnx")
    val chosen = if (androidModel.isFile) androidModel else desktopModel
    from(chosen)
    into(layout.buildDirectory.dir("generated/riffResources/models"))
}
tasks.processResources { dependsOn(copyDesktopYamnetModel) }

// Decode + CPU inference only. This never opens a WASAPI endpoint or app window.
tasks.register<JavaExec>("singBenchmark"){
    dependsOn(tasks.testClasses)
    classpath=sourceSets.test.get().runtimeClasspath
    mainClass.set("com.musicglass.desktop.SingBenchmark")
    maxHeapSize="1536m"
    systemProperty("java.awt.headless","true")
    systemProperty("riff.native.dir",layout.buildDirectory.dir("native").get().asFile.absolutePath)
    args(providers.gradleProperty("riffSingSource").getOrElse(rootProject.file("artifacts/desktop/phase1/corpus/reference-long.flac").absolutePath),providers.gradleProperty("riffSingEvidence").getOrElse(rootProject.file("artifacts/desktop/r2-27-sing/benchmark").absolutePath))
}

// Actual prepared model PCM + FFmpeg/SoundTouch, with an injected memory output only.
tasks.register<JavaExec>("singPipelineProbe"){
    dependsOn(tasks.testClasses)
    classpath=sourceSets.test.get().runtimeClasspath
    mainClass.set("com.musicglass.desktop.SingPipelineProbe")
    maxHeapSize="1024m"
    systemProperty("java.awt.headless","true")
    systemProperty("riff.native.dir",layout.buildDirectory.dir("native").get().asFile.absolutePath)
    args(rootProject.file("artifacts/desktop/r2-27-sing/full-song-vocals/source.m4a").absolutePath,rootProject.file("artifacts/desktop/r2-27-sing/full-song-vocals-benchmark").absolutePath,rootProject.file("artifacts/desktop/r2-27-sing/pipeline").absolutePath)
}

tasks.processResources{from(rootProject.file("licenses/MEDIA3-APACHE-2.0.txt")){into("META-INF/licenses")}}

// R2.30: explicit local decode-only sparse Smart probe; never opens a PCM output.
tasks.register<JavaExec>("transitionAnalysisProbe"){
    dependsOn(tasks.testClasses,buildDesktopNative)
    classpath=sourceSets.test.get().runtimeClasspath
    mainClass.set("com.musicglass.desktop.TransitionAnalysisProbe")
    systemProperty("java.awt.headless","true")
    args(providers.gradleProperty("riffTransitionInput").getOrElse(""),rootProject.file("artifacts/desktop/r2-30-transitions/real-sparse").absolutePath,providers.gradleProperty("riffTransitionExpectFallback").getOrElse("false"))
}
