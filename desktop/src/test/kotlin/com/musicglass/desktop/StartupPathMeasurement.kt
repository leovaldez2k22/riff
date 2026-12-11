package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.management.ManagementFactory

/**
 * Measurement, not a check (11 December 2026): the parts of a cold start that need no window, in a fresh JVM, in the
 * order `main()` runs them: the bootstrap read, building [DesktopHost] (what the window's composition waits for at
 * `hostLoad.join()`), the host's actor reaching `initialized` (settings, audio handshake, library database), and the
 * workspace's first frame (Home) composed off screen. With `-PriffBenchProfile=<data folder>` the library database,
 * session and settings are copied from that folder (never its account or credential files); otherwise the folder is new.
 * The audio worker is the in-process test runtime, and no network page is fetched.
 *
 * `:desktop:test -PriffDesktop=true -PriffBench=startup --tests "...StartupPathMeasurement"`; report in
 * `build/startup-bench.txt`. Skipped unless `-PriffBench=startup`.
 */
class StartupPathMeasurement {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun measureStartupPath() {
        Assume.assumeTrue("Run with -PriffBench=startup", System.getProperty("riff.bench") == "startup")
        val out = StringBuilder()
        val classes = ManagementFactory.getClassLoadingMXBean()
        fun since() = ManagementFactory.getRuntimeMXBean().uptime
        out.appendLine("JVM uptime at test start: ${since()} ms, classes ${classes.loadedClassCount}")
        val dir = temporary.newFolder("profile")
        System.getProperty("riff.bench.profile")?.let(::File)?.takeIf { it.isDirectory }?.let { source ->
            listOf("settings.json", "session.sqlite", "library/library.sqlite").forEach { name ->
                val from = File(source, name); if (from.isFile) from.copyTo(File(dir, name).apply { parentFile.mkdirs() })
            }
            out.appendLine("profile copied: library ${File(dir, "library/library.sqlite").length() / 1_000_000} MB, session ${File(dir, "session.sqlite").length() / 1000} KB")
        }
        fun <T> timed(label: String, block: () -> T): T {
            val c0 = classes.loadedClassCount; val t0 = System.nanoTime()
            val value = block()
            out.appendLine("%-48s %7.0f ms  %6d classes  (at %d ms since JVM start)".format(label, (System.nanoTime() - t0) / 1e6, classes.loadedClassCount - c0, since()))
            return value
        }
        val bootstrap = timed("readDesktopBootstrap") {
            readDesktopBootstrap(windowState = { WindowGeometryRecord() }, settings = { SettingsStore(dir).load() })
        }
        val jfr = File("build/startup-bench.jfr")
        val recording = jdk.jfr.Recording().apply {
            enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(2))
            enable("jdk.NativeMethodSample").withPeriod(java.time.Duration.ofMillis(2))
            enable("jdk.ClassLoad").withThreshold(java.time.Duration.ZERO).withoutStackTrace()
            setToDisk(true); destination = jfr.toPath()
        }
        recording.start()
        val ctorThread = Thread.currentThread().name
        val ctorStart = java.time.Instant.now()
        val host = timed("DesktopHost(...) constructor (window waits for this)") {
            DesktopHost(audioBridge = testAudioBridge(dir), directory = dir, replayPeaks = ReplayPeaks(), preloadedSettings = bootstrap.settings,
                catalogGateway = { DesktopCatalogPage(emptyList(), null) }, searchProvider = { emptyList() })
        }
        val ctorEnd = java.time.Instant.now()
        recording.stop(); recording.close()
        run {
            val events = jdk.jfr.consumer.RecordingFile.readAllEvents(jfr.toPath()).filter { it.startTime >= ctorStart && it.startTime <= ctorEnd && (if (it.hasField("sampledThread")) it.getThread("sampledThread") else it.thread)?.javaName == ctorThread }
            val samples = events.filter { it.eventType.name == "jdk.ExecutionSample" || it.eventType.name == "jdk.NativeMethodSample" }
            val byOwner = samples.groupingBy { e ->
                val frames = e.stackTrace?.frames.orEmpty()
                // The deepest Riff frame below DesktopHost's constructor names the field being built.
                frames.lastOrNull { it.method.type.name.startsWith("com.musicglass") && !it.method.type.name.endsWith("HostContext") && !it.method.type.name.endsWith("DesktopHost") && !it.method.type.name.contains("StartupPathMeasurement") }
                    ?.let { it.method.type.name.substringAfterLast('.') + "." + it.method.name } ?: (frames.firstOrNull()?.let { it.method.type.name.substringAfterLast('.') + "." + it.method.name } ?: "?")
            }.eachCount().entries.sortedByDescending { it.value }.take(15)
            val loads = events.filter { it.eventType.name == "jdk.ClassLoad" }
            out.appendLine("  constructor samples on its thread: ${samples.size} (2 ms period); class loads ${loads.size}")
            byOwner.forEach { (k, v) -> out.appendLine("    %4d  %s".format(v, k)) }
        }
        try {
            timed("actor: until initialized (settings, handshake, library)") {
                val deadline = System.nanoTime() + 60_000_000_000L
                while (!host.snapshot.initialized && System.nanoTime() < deadline) Thread.sleep(2)
            }
            timed("actor: until idle (rest of start-up wiring)") { host.awaitIdle().get(60, java.util.concurrent.TimeUnit.SECONDS) }
            out.appendLine("actor marks: ${StartupTrace.summary()}")
            withOffscreenUi { ui ->
                val clock = MutableStateFlow(PlaybackClock(epoch = 1, entryId = host.snapshot.currentEntryId, positionMs = 0, anchorNanos = 0, playing = false))
                val constraints = WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, host.snapshot.inspectorTab)
                val scene = timed("ImageComposeScene + workspace composition set up") {
                    ImageComposeScene(1440, 900, Density(1f), ui) {
                        CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository,
                            LocalDesktopCatalog provides host.catalog.collectAsState().value) {
                            val state = host.state.collectAsState(host.snapshot)
                            RiffTheme(false) { Column(Modifier.fillMaxSize()) {
                                DesktopWorkspace(host, state, rememberPlaybackPosition(clock), constraints, remember { FocusRequester() }, 0)
                            } }
                        }
                    }
                }
                try {
                    timed("workspace first frame (Home), cold") { scene.render(0).close() }
                    timed("workspace second frame") { scene.render(16_666_667L).close() }
                } finally { scene.close() }
            }
        } finally { host.close() }
        out.appendLine("classes at end ${classes.loadedClassCount}; JIT ${ManagementFactory.getCompilationMXBean().totalCompilationTime} ms")
        File("build/startup-bench.txt").writeText(out.toString())
        println(out)
    }
}
