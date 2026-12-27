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
// D6, D13 (23 December 2026): the app's 6,100 lambdas are compiled as classes. By default the JVM builds each one the first
// time it is used, about 0.5 ms apiece on the owner's laptop and most of the garbage a first page visit left behind, and
// the installer's quick-start archive (PackagedClassArchive.prepare) can only hold what exists as a class.
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileKotlin") {
    compilerOptions.freeCompilerArgs.addAll("-Xlambdas=class", "-Xsam-conversions=class")
}

val hostOsName = System.getProperty("os.name").orEmpty()
val hostIsWindows = hostOsName.startsWith("Windows", ignoreCase = true)

dependencies {
    implementation(project(":desktop-data"))
    implementation(project(":riff-sync"))
    implementation(libs.zxing.core)
    implementation("com.ibm.icu:icu4j:78.3")
    implementation("com.microsoft.onnxruntime:onnxruntime:1.31.1")
    implementation(compose.desktop.currentOs) {
        // T10.1 (SIZE-05): Riff Desktop uses its own kit (no Compose Material or Preview tooling).
        exclude(group = "org.jetbrains.compose.material", module = "material")
        exclude(group = "org.jetbrains.compose.material", module = "material-desktop")
        exclude(group = "org.jetbrains.compose.material", module = "material-ripple")
        exclude(group = "org.jetbrains.compose.material", module = "material-ripple-desktop")
        exclude(group = "org.jetbrains.compose.ui", module = "ui-tooling-preview")
        exclude(group = "org.jetbrains.compose.ui", module = "ui-tooling-preview-desktop")
    }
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

// Redesign v2 (T1.1): bundle SF Pro Display (Regular, Medium, Bold) from app/src/main/res/font/, replacing Satoshi/Inter.
val copyRiffFont = tasks.register<Sync>("copyRiffFont") { // Sync, so removed fonts do not linger in the build
    from(
        rootProject.file("app/src/main/res/font/sf_pro_display_regular.otf"),
        rootProject.file("app/src/main/res/font/sf_pro_display_medium.otf"),
        rootProject.file("app/src/main/res/font/sf_pro_display_bold.otf"),
    )
    into(layout.buildDirectory.dir("generated/riffResources/fonts"))
}
sourceSets.main { resources.srcDir(layout.buildDirectory.dir("generated/riffResources")) }
val copyFontLicense = tasks.register<Copy>("copyFontLicense") {
    from(rootProject.file("licenses/ZXING-APACHE-2.0.txt"),rootProject.file("licenses/INTER-OFL.txt"),rootProject.file("licenses/SATOSHI-ITF-FFL.txt"),rootProject.file("licenses/ICU4J-78.3-LICENSE.txt"),rootProject.file("licenses/ONNXRUNTIME-MIT.txt"),rootProject.file("licenses/BEAT-THIS-MIT.txt"),rootProject.file("licenses/KYANT-BACKDROP-APACHE-2.0.txt"))
    into(layout.buildDirectory.dir("generated/riffResources/META-INF/licenses"))
}
tasks.processResources { dependsOn(copyRiffFont, copyFontLicense) }

// Preserve the existing declared desktop release version; runtime and native package consume this one value.
val riffDesktopVersion = "0.51.0" // Owner, 27 December 2026: ahead of the phone, which D19 used to keep it level with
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
// -PriffBench=cold|warm runs the first-visit navigation measurement (NavigationFirstVisitMeasurement), -PriffBench=startup the
// start-up path one (StartupPathMeasurement, -PriffBenchProfile=<data folder> to copy a library); both are skipped otherwise.
tasks.test { (findProperty("riffBench") as String?)?.let { systemProperty("riff.bench", it); outputs.upToDateWhen { false } }; (findProperty("riffBenchProfile") as String?)?.let { systemProperty("riff.bench.profile", it) } }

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
        val typeScale = text.indexOf("internal const val RIFF_TYPE_SCALE")
        val riffSpace = marker(text.indexOf("internal object RiffSpace"), "internal object RiffSpace")
        val first = if (typeScale in 0 until riffSpace) typeScale else riffSpace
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
        // T10.6 (SIZE-02): ProGuard 7.8.0 shrinking for release distributions (unshrunk createDistributable stays intact).
        // optimize = false avoids ProGuard 7.8.0 stack-map VerifyError on Kotlin 2.4 / JDK 21 lambdas while keeping full tree-shaking.
        buildTypes.release.proguard {
            isEnabled.set(true)
            version.set("7.8.0")
            obfuscate.set(false)
            optimize.set(false)
            joinOutputJars.set(true)
            configurationFiles.from(project.file("proguard-rules.pro"))
        }
        // Lag audit Fix 7 (27 November 2026): cap the UI JVM heap at 768 MB and let G1 return idle memory to the OS.
        jvmArgs(
            *buildList {
                if (hostIsWindows) {
                    // Lag audit (11 December 2026): the Java Access Bridge is no longer always loaded at start; main() asks
                    // for it only when Windows reports a running screen reader (ScreenReaderBridge.kt).
                    add("--add-modules=jdk.accessibility")
                }
                add("-Xmx768m")
                // Owner's bug round, 10 December 2026 (LS2): the UI crashed three times with a native stack overflow
                // (0xC00000FD, no hs_err), twice recorded by Windows inside skiko-windows-x64.dll. Skia draws on Java
                // threads whose default stack is 1 MiB, already deep in Compose calls. Thread stacks are reserved, not
                // committed, on Windows, so 4 MiB costs address space only.
                add("-Xss4m")
                add("-XX:+UseG1GC")
                add("-XX:MaxHeapFreeRatio=40")
                add("-XX:MinHeapFreeRatio=15")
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
            )
            windows {
                menuGroup = "Riff"
                perUserInstall = true
                upgradeUuid = "6C31D8DF-8C9B-4F7D-B8D5-A1E2F3B4C5D6"
                iconFile.set(project.file("packaging/riff.ico"))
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
    description = "Builds the per-user MSI from the finished ProGuard-shrunk release app image, with Open-with registration."
    dependsOn("createReleaseDistributable", ":unzipWix")
    val image = layout.buildDirectory.dir("compose/binaries/main-release/app/Riff")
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
        // A class archive left by a smoke run of the image belongs to that folder's session; the installed app writes its own.
        listOf("app/riff-app.jsa", "app/riff-app.jsa.key").map(root::resolve).forEach { if (it.exists()) { it.setWritable(true); check(it.delete()) { "Could not remove ${it.name}" } } }
        val requiredNativeDlls = listOf(
            "riff_webview.dll", "WebView2Loader.dll", "riff_windows.dll", "riff_audio.dll",
            "avutil-60.dll", "swresample-6.dll", "avcodec-62.dll", "avformat-62.dll",
        )
        val missingDlls = requiredNativeDlls.filterNot { root.resolve("app/native/$it").isFile }
        check(root.resolve("RiffAudioWorker.exe").isFile && missingDlls.isEmpty()) {
            "The app image is incomplete (missing native DLLs: $missingDlls)"
        }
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
// Owner, 9 December 2026: the video picture, signed out, in an isolated folder. -PvideoProbeId=ID -PvideoProbeHeight=N
tasks.register<JavaExec>("probeDesktopVideo") {
    classpath = acceptance.runtimeClasspath
    dependsOn(buildWindowsNative)
    mainClass.set("com.musicglass.desktop.DesktopVideoProbe")
    systemProperty("riff.windows.native.dir", layout.buildDirectory.dir("native").get().asFile.absolutePath)
    args(layout.buildDirectory.dir("video-probe").get().asFile.absolutePath, (findProperty("videoProbeId") as String?) ?: "dQw4w9WgXcQ",
        (findProperty("videoProbeHeight") as String?) ?: "720", (findProperty("videoProbeMode") as String?) ?: "file")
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
    onlyIf { hostIsWindows }
    workingDir(rootProject.projectDir)
    commandLine("python", "scripts/desktop/build-phase1-native.py")
    inputs.file(rootProject.file("native/riff-audio/riff_audio.cpp"))
    inputs.file(rootProject.file("native/riff-audio/vendor/soundtouch-2.4.1.tar.gz"))
    inputs.file(rootProject.file(".toolchain/desktop-native/download-manifest.json"))
    inputs.file(rootProject.file("native/riff-audio/dependencies.json"))
    outputs.file(layout.buildDirectory.file("native/riff_audio.dll"))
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
// BOOT-03: jlink also dumps the class-data-sharing archive the packaged runtime maps at start-up.
tasks.withType<org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask>().configureEach {
    freeArgs.addAll("--strip-debug", "--no-header-files", "--no-man-pages", "--compress=zip-9")
    // BOOT-03: Compose's jlink task always passes --strip-native-commands, which omits bin/java.exe so jlink's own
    // --generate-cds-archive plugin cannot exec it. Temporarily place the matching JDK's java.exe into the linked
    // runtime, run `-Xshare:dump` to create runtime/bin/server/classes.jsa, and remove java.exe immediately.
    doLast {
        val runtime = destinationDir.get().asFile
        val srcJava = File(System.getProperty("java.home"), "bin/java.exe")
        val tmpJava = runtime.resolve("bin/java.exe")
        if (srcJava.isFile) {
            srcJava.copyTo(tmpJava, overwrite = true)
            try {
                val proc = ProcessBuilder(tmpJava.absolutePath, "-Xshare:dump")
                    .redirectErrorStream(true)
                    .start()
                val out = proc.inputStream.bufferedReader().readText()
                check(proc.waitFor() == 0) { "CDS archive generation (-Xshare:dump) failed:\n$out" }
            } finally {
                check(!tmpJava.exists() || tmpJava.delete()) { "Could not remove temporary java.exe after CDS dump" }
            }
        }
    }
}
tasks.matching { it.name == "createDistributable" || it.name == "createReleaseDistributable" }.configureEach {
    val isReleaseImage = name == "createReleaseDistributable"
    dependsOn(buildDesktopNative, buildWindowsNative)
    // A release image and a test image share one output folder, so switching kinds must rebuild it.
    inputs.property("riffAcceptanceImage", acceptanceImage)
    inputs.property("stripNonWinX64Jars", true)
    inputs.property("stripIcuData", true)
    inputs.property("preExtractJna", true)
    inputs.property("stripRuntimeLeftovers", true)
    inputs.dir(layout.buildDirectory.dir("native"))
    inputs.files(rootProject.file("licenses/CPPWINRT-MIT.txt"), rootProject.file("licenses/FFMPEG-LGPL-3.0.txt"), rootProject.file("LICENSE"), rootProject.file("native/riff-audio/README.md"), rootProject.file("native/riff-audio/dependencies.json"))
    doLast {
        val image = layout.buildDirectory.dir(if (isReleaseImage) "compose/binaries/main-release/app/Riff" else "compose/binaries/main/app/Riff").get().asFile
        val appDir = image.resolve("app")
        val nativeDir = appDir.resolve("native").apply { mkdirs() }
        // App size prep (Track 4 + T10.3 + T10.4): strip foreign native binaries, pre-extract jnidispatch.dll, and
        // strip unused icudata (coll/brkitr/zone/curr/unit/lang/region/rbnf/unames.icu) from both unjoined & joined JARs.
        val jnaNativeDir = Regex("^com/sun/jna/(?:win32-|darwin-|linux-|sunos-|freebsd-|openbsd-|dragonflybsd-|aix-|netbsd-|w32ce-)[^/]*/.*")
        val icuDataPrefix = "com/ibm/icu/impl/data/icudata/"
        val icuDropDirs = listOf("coll/", "zone/", "curr/", "unit/", "lang/", "region/", "rbnf/")
        val icuDropFiles = setOf("unames.icu", "zoneinfo64.res", "metaZones.res", "timezoneTypes.res", "windowsZones.res")
        fun keepIcuEntry(name: String): Boolean {
            if (!name.startsWith(icuDataPrefix)) return true
            val rel = name.removePrefix(icuDataPrefix)
            if (rel.startsWith("translit/")) return true
            if (rel.startsWith("brkitr/")) {
                val file = rel.removePrefix("brkitr/")
                return file == "root.res" || file == "res_index.res" || file == "word.brk" || file == "thaidict.dict" || file.startsWith("th")
            }
            if (icuDropDirs.any { rel.startsWith(it) }) return false
            if (rel in icuDropFiles || rel.endsWith("/cjdict.dict") || rel == "cjdict.dict") return false
            return true
        }
        var extractedJna = false
        var verifiedIcuTranslit = false
        var verifiedOnnxWin = false
        var verifiedSqliteWin = false
        fun filterJar(jar: File) {
            var needsRewrite = false
            ZipFile(jar).use { z ->
                val entries = z.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    // Start-up audit (11 December 2026): sqlite-jdbc copied its DLL out of the jar into the temp folder and
                    // compared the two byte for byte on every launch, before the library could open. The app's own copy is
                    // taken from the same jar here, and Riff.cfg points sqlite-jdbc at it (org.sqlite.lib.path).
                    if (name == "org/sqlite/native/Windows/x86_64/sqlitejdbc.dll") {
                        z.getInputStream(z.getEntry(name)).use { input ->
                            nativeDir.resolve("sqlitejdbc.dll").outputStream().use { input.copyTo(it) }
                        }
                    }
                    if (name == "com/sun/jna/win32-x86-64/jnidispatch.dll") {
                        z.getInputStream(z.getEntry(name)).use { input ->
                            nativeDir.resolve("jnidispatch.dll").outputStream().use { input.copyTo(it) }
                        }
                        extractedJna = true
                    }
                    if (name == "ai/onnxruntime/native/win-x64/onnxruntime.dll") verifiedOnnxWin = true
                    if (name == "org/sqlite/native/Windows/x86_64/sqlitejdbc.dll") verifiedSqliteWin = true
                    if (name.startsWith("${icuDataPrefix}translit/")) verifiedIcuTranslit = true
                    val dropOnnx = name.startsWith("ai/onnxruntime/native/") && !name.startsWith("ai/onnxruntime/native/win-x64/")
                    val dropSqlite = name.startsWith("org/sqlite/native/") && !name.startsWith("org/sqlite/native/Windows/x86_64/")
                    val dropJna = jnaNativeDir.matches(name) && !name.startsWith("com/sun/jna/win32-x86-64/")
                    val dropIcu = !keepIcuEntry(name)
                    if (dropOnnx || dropSqlite || dropJna || dropIcu) needsRewrite = true
                }
            }
            if (!needsRewrite) return
            val tmp = File(jar.parentFile, jar.name + ".stripped.tmp")
            ZipFile(jar).use { src ->
                ZipOutputStream(tmp.outputStream().buffered()).use { dst ->
                    dst.setLevel(Deflater.BEST_COMPRESSION)
                    val entries = src.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        val name = e.name
                        if (name.startsWith("ai/onnxruntime/native/") && !name.startsWith("ai/onnxruntime/native/win-x64/")) continue
                        if (name.startsWith("org/sqlite/native/") && !name.startsWith("org/sqlite/native/Windows/x86_64/")) continue
                        if (jnaNativeDir.matches(name) && !name.startsWith("com/sun/jna/win32-x86-64/")) continue
                        if (!keepIcuEntry(name)) continue
                        val outEntry = ZipEntry(name).apply { time = e.time }
                        dst.putNextEntry(outEntry)
                        if (!e.isDirectory) src.getInputStream(e).use { it.copyTo(dst) }
                        dst.closeEntry()
                    }
                }
            }
            if (!jar.delete() || !tmp.renameTo(jar)) {
                tmp.copyTo(jar, overwrite = true)
                tmp.delete()
            }
        }
        val appJars = appDir.listFiles { f -> f.isFile && f.extension == "jar" }?.toList().orEmpty()
        appJars.forEach(::filterJar)
        check(verifiedOnnxWin) { "Expected win-x64 onnxruntime.dll missing from packaged JARs" }
        check(verifiedSqliteWin) { "Expected Windows/x86_64 sqlitejdbc.dll missing from packaged JARs" }
        check(nativeDir.resolve("sqlitejdbc.dll").isFile) { "Expected sqlitejdbc.dll was not pre-extracted into app/native" }
        check(extractedJna && nativeDir.resolve("jnidispatch.dll").isFile) { "Expected jnidispatch.dll was not pre-extracted into app/native (BOOT-09)" }
        check(verifiedIcuTranslit) { "Expected ICU4J translit data missing after icudata stripping (SIZE-03)" }
        // Guard against ever stripping JNA's com/sun/jna/win32/*.class package needed by Native.initIDs().
        check(appJars.any { jar -> ZipFile(jar).use { it.getEntry("com/sun/jna/win32/DLLCallback.class") != null } }) {
            "JNA win32 Java classes missing from packaged JARs"
        }
        val requiredNativeDlls = listOf(
            "riff_webview.dll", "WebView2Loader.dll", "riff_windows.dll", "riff_audio.dll",
            "avutil-60.dll", "swresample-6.dll", "avcodec-62.dll", "avformat-62.dll",
        )
        copy {
            from(layout.buildDirectory.dir("native"))
            include(requiredNativeDlls)
            into(nativeDir)
        }
        val missingNativeDlls = requiredNativeDlls.filterNot { nativeDir.resolve(it).isFile }
        check(missingNativeDlls.isEmpty()) { "Required native DLLs missing from app/native: $missingNativeDlls" }
        copy { from(rootProject.file("licenses/CPPWINRT-MIT.txt"));from(rootProject.file("LICENSE"));from(rootProject.file("licenses/FFMPEG-LGPL-3.0.txt"));from(rootProject.file("licenses/SOUNDTOUCH-LGPL-2.1.txt"));from(rootProject.file("native/riff-audio/vendor/soundtouch-2.4.1.tar.gz"));from(rootProject.file("native/riff-audio/README.md"));from(rootProject.file("native/riff-audio/dependencies.json"));into(appDir.resolve("native/licenses")) }
        copy { from(rootProject.file("native/riff-windows/README.md"));from(rootProject.file("native/riff-windows/dependencies.json"));into(appDir.resolve("native/licenses/riff-windows")) }
        val cfg = appDir.resolve("Riff.cfg")
        check(cfg.isFile) { "Packaged launcher configuration missing" }
        val content = cfg.readText().lineSequence()
            .filterNot { it.startsWith("java-options=-Driff.native.dir=") || it.startsWith("java-options=-Djna.boot.library.path=") }
            .joinToString("\n") + "\njava-options=-Driff.native.dir=$" + "APPDIR/native\njava-options=-Djna.boot.library.path=$" + "APPDIR/native\n"
        cfg.writeText(content)
        val mainBin = image.resolve("Riff.exe")
        val workerBin = image.resolve("RiffAudioWorker.exe")
        mainBin.copyTo(workerBin, overwrite = true)
        // Keep the audio worker launcher separate from the UI's heap/stack/accessibility flags (BOOT-06) and bound its
        // own heap cleanly so a ~43 MB live worker does not commit 350+ MB by JVM ergonomics default.
        val workerContent = content.lineSequence()
            .filterNot { it.startsWith("java-options=-Xms") || it.startsWith("java-options=-Xmx") || it.startsWith("java-options=-Xss")
                || it.startsWith("java-options=-XX:+UseG1GC") || it.startsWith("java-options=-XX:G1PeriodicGCInterval=")
                || it.startsWith("java-options=-XX:MaxHeapFreeRatio=") || it.startsWith("java-options=-XX:MinHeapFreeRatio=")
                || it.startsWith("java-options=--add-modules=jdk.accessibility") || it.startsWith("java-options=-Djavax.accessibility.assistive_technologies=")
                || it.startsWith("java-options=-XX:+ExitOnOutOfMemoryError") }
            .joinToString("\n") + "\n" + listOf(
                "-Xms24m",
                "-Xmx256m",
                "-XX:+UseG1GC",
                "-XX:MaxHeapFreeRatio=30",
                "-XX:MinHeapFreeRatio=10",
                "-XX:G1PeriodicGCInterval=30000",
                "-XX:+ExitOnOutOfMemoryError",
            ).joinToString("") { "java-options=$it\n" }
        appDir.resolve("RiffAudioWorker.cfg").writeText(workerContent.replace("com.musicglass.desktop.MainKt", "com.musicglass.desktop.AudioWorkerMain"))
        // Start-up audit (11 December 2026), the UI launcher only (the soaked worker's launcher is left as it was):
        // - an application class-data archive beside the jars, written by the first whole session as it exits and mapped by
        //   later launches; main() removes one made for other jars or by an early exit (PackagedClassArchive.kt);
        // - sqlite-jdbc loads the DLL extracted above instead of extracting and comparing its own copy on every launch.
        // A smoke run of this image may leave an archive behind; it is made for this folder's jars, never shipped
        // (packageRiffMsi removes it), and the installed app writes its own.
        appDir.resolve("riff-app.jsa").let { if (it.exists()) { it.setWritable(true); it.delete() } }
        appDir.resolve("riff-app.jsa.key").delete()
        cfg.writeText(content + listOf(
            "-XX:+AutoCreateSharedArchive",
            "-XX:SharedArchiveFile=$" + "APPDIR/riff-app.jsa",
            "-Driff.cds.archive=$" + "APPDIR/riff-app.jsa",
            "-Dorg.sqlite.lib.path=$" + "APPDIR/native",
            "-Dorg.sqlite.lib.name=sqlitejdbc.dll",
        ).joinToString("") { "java-options=$it\n" })
        // G5a = (i) (owner, 7 December 2026), NEW-01: the release image must not carry YAMNet (4.75 MiB, no caller).
        appJars.forEach { jar ->
            ZipFile(jar).use { z -> check(z.getEntry("models/yamnet-int8.onnx") == null) { "YAMNet must not be bundled in the release image (G5a)" } }
        }
        // BOOT-03: jlink's --generate-cds-archive writes classes.jsa beside the java launcher; a JDK 21 image on Windows
        // lays it out under lib/server instead. Either location must be there, or the packaged runtime loses the
        // class-data-sharing start-up win this build asks jlink for.
        val cdsArchive = listOf("runtime/bin/server/classes.jsa", "runtime/lib/server/classes.jsa")
            .map { image.resolve(it) }.firstOrNull { it.isFile }
        checkNotNull(cdsArchive) { "The packaged runtime has no classes.jsa; jlink --generate-cds-archive did not run" }
        // T10.2 (SIZE-06): strip 4 build-time runtime/ leftovers strictly AFTER CDS generation, preserving runtime/legal/.
        listOf("runtime/lib/jvm.lib", "runtime/lib/jrt-fs.jar", "runtime/lib/classlist", "runtime/bin/splashscreen.dll")
            .map { image.resolve(it) }.forEach { leftover -> if (leftover.isFile) check(leftover.delete()) { "Could not delete ${leftover.name}" } }
        if (acceptanceImage) {
            image.resolve("Riff.exe").copyTo(image.resolve("RiffAcceptance.exe"), overwrite = true)
            appDir.resolve("RiffAcceptance.cfg").writeText(content.replace("com.musicglass.desktop.MainKt", "com.musicglass.desktop.RiffAcceptance"))
        }
    }
}
tasks.withType<JavaExec>().configureEach {
    systemProperty("riff.native.dir", layout.buildDirectory.dir("native").get().asFile.absolutePath)
}
// Owner, 10 December 2026 (start-up lag): the window's first frame waited about 10 s, most of it the JVM loading and
// verifying classes on the UI thread. The dev run keeps an application class-data archive: the first run writes it as
// it exits, later runs map those classes ready-made.
tasks.withType<JavaExec>().matching { it.name == "run" && !project.hasProperty("riffNoCds") }.configureEach {
    val archive = layout.buildDirectory.file("cds/riff-app.jsa").get().asFile
    // A JVM that finds the archive out of date runs without it but does not write a new one, so an archive older than
    // any jar is deleted first (it is written read-only).
    doFirst {
        archive.parentFile.mkdirs()
        if (archive.isFile && classpath.files.any { it.lastModified() > archive.lastModified() }) { archive.setWritable(true); archive.delete() }
    }
    // An argument provider, because the Compose plugin replaces the run task's jvmArgs after this block.
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-XX:+AutoCreateSharedArchive", "-XX:SharedArchiveFile=${archive.absolutePath}") +
            // Start-up profiling (11 December 2026): -PriffJfr=<file.jfr> records the dev run with Java Flight Recorder.
            listOfNotNull((findProperty("riffJfr") as String?)?.let { "-XX:StartFlightRecording=filename=$it,settings=profile" }) +
            // -PriffRecomposeLog prints how many composables run every five seconds (RecompositionLog.kt).
            listOfNotNull(if (findProperty("riffRecomposeLog") != null) "-Driff.recomposeLog=true" else null) + listOfNotNull((findProperty("riffRecomposeTop") as String?)?.let { "-Driff.recomposeTop=$it" })
    })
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
tasks.matching{it.name=="run"||it.name=="createDistributable"||it.name=="createReleaseDistributable"}.configureEach{dependsOn(buildWebView2Native)}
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

// G5a = (i) (owner, 7 December 2026), NEW-01: Google Research YAMNet int8 (4.75 MiB, Apache 2.0) is no longer bundled.
// "Sounds like this" has no production caller and the image never carried YAMNet's Apache-2.0 notice, so the model
// leaves the distribution. The retired copy task's outputs are deleted, and this task runs while either survives, so
// a stale build folder cannot keep shipping it in desktop-*.jar.
val staleDesktopYamnet = layout.buildDirectory.file("generated/riffResources/models/yamnet-int8.onnx")
val bundledDesktopYamnet = layout.buildDirectory.file("resources/main/models/yamnet-int8.onnx")
tasks.processResources {
    outputs.upToDateWhen { !staleDesktopYamnet.get().asFile.exists() && !bundledDesktopYamnet.get().asFile.exists() }
    doFirst {
        for (provider in listOf(staleDesktopYamnet, bundledDesktopYamnet)) {
            val stale = provider.get().asFile
            stale.delete()
            val folder = stale.parentFile
            if (folder != null && folder.isDirectory && folder.listFiles()?.isEmpty() == true) folder.delete()
        }
    }
}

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
