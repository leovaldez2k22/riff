@file:OptIn(androidx.compose.runtime.InternalComposeTracingApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.musicglass.data.PageState
import jdk.jfr.Recording
import jdk.jfr.consumer.RecordingFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.lang.management.ManagementFactory
import java.time.Instant

/**
 * Measurement, not a check (11 December 2026): what the first visit to each page costs against the second, in a fresh JVM,
 * with the workspace composed off screen exactly as `main()` feeds it. No window opens.
 *
 * For each route the visit is the command the rail (or a card) sends, then 30 frames 16.7 ms apart through the page
 * transition. Per visit it records the frames' wall time, the longest frame, frames over 16.7 ms, the composables run and
 * the time spent composing them (Compose's own trace hooks, lazy rows included), class loads and the time they took on the
 * UI thread (an in-process JFR recording of `jdk.ClassLoad`), the JIT's compile time over the visit, and the bytes the UI
 * thread allocated. Draw here is Skia's CPU raster: what the window's Direct3D drawing and shader compiles add is not seen.
 *
 * Run alone, so the JVM is cold: `:desktop:test -PriffDesktop=true -PriffBench=cold --tests "...NavigationFirstVisitMeasurement"`.
 * `-PriffBench=warm` first runs [warmScreens] (the start-up warm-up the app runs once it is quiet), then measures.
 * Report: `build/nav-bench-<mode>.txt`. Skipped unless `-PriffBench` is given, so the lane's warm JVM does not run it.
 */
class NavigationFirstVisitMeasurement {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @After fun clear() { Composer.setTracer(null) }

    private class Tracer : CompositionTracer {
        @Volatile var on = false
        var depth = 0; var started = 0L; var composeNanos = 0L; var calls = 0
        override fun isTraceInProgress() = on
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            if (depth++ == 0) started = System.nanoTime()
            calls++
        }
        override fun traceEventEnd() { if (--depth == 0) composeNanos += System.nanoTime() - started }
        fun reset() { composeNanos = 0; calls = 0 }
    }

    private fun feed(tag: String) = PageState.Ready((1..8).map { s ->
        ProviderHomeSection("$tag shelf $s", (1..14).map { c -> ProviderHomeCard("$tag $s.$c", "Artist $c", null, videoId = "$tag$s-$c") })
    })

    private fun page(request: DesktopCommand.BrowseProvider): DesktopCatalogPage {
        val songs = (1..14).map { n -> ProviderHomeCard("Song $n", "Artist", null, videoId = "bench%05d".format(n), trackNumber = n) }
        return if (request.id.startsWith("UC")) DesktopCatalogPage(emptyList(), null, title = "Artist",
            sections = listOf(ProviderHomeSection("Top songs", songs.take(5)), ProviderHomeSection("Albums", (1..8).map { ProviderHomeCard("Album $it", "2024", null, browseId = "MPREb_a$it", kind = CatalogKind.Album) })),
            artist = null)
        else DesktopCatalogPage(songs, null, title = "Album", subtitle = "Artist • 2024", artistName = "Artist", albumTracks = songs)
    }

    private data class Visit(val route: String, val visit: Int, val frames: List<Double>, val composeMs: Double, val composables: Int,
                             val classes: Long, val uiStart: Long, val uiEnd: Long, val jitMs: Long, val allocMb: Double, val cpuMs: Double,
                             var classLoadMs: Double = 0.0, var classLoadAllMs: Double = 0.0)

    @Test fun measureFirstVisits() {
        val mode = System.getProperty("riff.bench")
        Assume.assumeTrue("Run with -PriffBench=cold|warm", mode == "cold" || mode == "warm")
        val jfrFile = File("build/nav-bench-$mode.jfr")
        val recording = Recording().apply {
            enable("jdk.ClassLoad").withThreshold(java.time.Duration.ZERO).withoutStackTrace()
            enable("jdk.ClassDefine").withoutStackTrace()
            enable("jdk.GarbageCollection")
            setToDisk(true); destination = jfrFile.toPath()
        }
        recording.start()
        val visits = mutableListOf<Visit>()
        val out = StringBuilder()
        val jvmStart = ManagementFactory.getRuntimeMXBean().startTime
        out.appendLine("mode=$mode jvm-uptime-at-start=${System.currentTimeMillis() - jvmStart} ms classes-at-start=${ManagementFactory.getClassLoadingMXBean().loadedClassCount}")
        withOffscreenUi { ui ->
            val host = hosts.create(catalogGateway = { page(it) })
            host.writeState(host.snapshot.copy(homeFeed = feed("home"), podcastFeed = feed("pod"), radioFeed = feed("radio")))
            val constraints = WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, host.snapshot.inspectorTab)
            val clock = MutableStateFlow(PlaybackClock(epoch = 1, entryId = host.snapshot.currentEntryId, positionMs = 0, anchorNanos = 0, playing = false))
            val tracer = Tracer(); Composer.setTracer(tracer)
            val uiThread = Thread.currentThread()
            val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
            val compiler = ManagementFactory.getCompilationMXBean()
            val classes = ManagementFactory.getClassLoadingMXBean()
            val t0 = System.nanoTime()
            val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
                CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides host.catalog.collectAsState().value) {
                    val snapshot = remember(host) { host.state.distinctUntilChanged { a, b -> a === b || a.copy(encore = b.encore) == b } }.collectAsState(host.snapshot)
                    RiffTheme(false, MotionPace.Calm) {
                        val position = rememberPlaybackPosition(clock)
                        val focus = remember { FocusRequester() }
                        val workspace: @androidx.compose.runtime.Composable () -> Unit = remember { {
                            Column(Modifier.fillMaxSize()) { DesktopWorkspace(host, snapshot, position, constraints, focus, 0) }
                        } }
                        RiffPlayerHost(snapshot.value, position, host::dispatch, overlayBackdrop = rememberRiffBackdrop(), content = workspace)
                    }
                }
            }
            try {
                var frame = 0L
                fun render(): Double {
                    Snapshot.sendApplyNotifications()
                    val s = System.nanoTime(); scene.render(frame++ * 16_666_667L).close()
                    return (System.nanoTime() - s) / 1e6
                }
                val firstFrameMs = render()
                out.appendLine("first workspace frame (Home, cold): %.0f ms; scene setup to first frame %.0f ms".format(firstFrameMs, (System.nanoTime() - t0) / 1e6))
                // Past the kept sections' build (4 s, then one every 1.5 s), as a listener who clicks ten seconds after start.
                val settleUntil = System.nanoTime() + 11_000_000_000L
                while (System.nanoTime() < settleUntil) { render(); yield(); Thread.sleep(8) }
                if (mode == "warm") {
                    val w0 = System.nanoTime()
                    val position = androidx.compose.runtime.mutableLongStateOf(0L)
                    val thread = Thread({
                        ScreenWarmupGate.enter()
                        warmPages(host, position, constraints, 1440, 900, Density(1f))
                    }, "RiffScreenWarmup").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }
                    while (thread.isAlive) { render(); yield(); Thread.sleep(16) }
                    out.appendLine("warm-up took %.0f ms (background thread, UI thread kept rendering)".format((System.nanoTime() - w0) / 1e6))
                }
                suspend fun settle() { repeat(20) { render() }; val until = System.nanoTime() + 300_000_000L; while (System.nanoTime() < until) { render(); yield(); Thread.sleep(8) } }
                val home = DesktopCommand.SetRoute(WorkspaceRoute.Home)
                val routes: List<Pair<String, List<DesktopCommand>>> = listOf(
                    "Search" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Search)),
                    "Podcasts(kept)" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts)),
                    "Radio(kept)" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Radio)),
                    "Library(kept)" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Library)),
                    "Settings" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Settings)),
                    "Encore" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Encore)),
                    "Downloads" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Downloads)),
                    "History" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.History)),
                    "ThisPc" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.ThisPc)),
                    "WifiSync" to listOf(DesktopCommand.OpenWifiSync),
                    "Account" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Account)),
                    "Charts" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Charts)),
                    "Diagnostics" to listOf(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics)),
                    "Album" to listOf(DesktopCommand.BrowseProvider("MPREb_bench")),
                    "Artist" to listOf(DesktopCommand.BrowseProvider("UCbench")),
                    "FullPlayer" to listOf(DesktopCommand.OpenFocusedPlayer),
                )
                for (visit in 1..2) for ((name, commands) in routes) {
                    tracer.on = true; tracer.reset()
                    val cls0 = classes.loadedClassCount; val jit0 = compiler.totalCompilationTime
                    val alloc0 = threads.getThreadAllocatedBytes(uiThread.id); val cpu0 = threads.currentThreadCpuTime
                    val start = System.currentTimeMillis()
                    commands.forEach { host.dispatch(it) }
                    val frames = (1..30).map { render() }
                    val end = System.currentTimeMillis()
                    visits += Visit(name, visit, frames, tracer.composeNanos / 1e6, tracer.calls, (classes.loadedClassCount - cls0).toLong(), start, end,
                        compiler.totalCompilationTime - jit0, (threads.getThreadAllocatedBytes(uiThread.id) - alloc0) / 1e6,
                        (threads.currentThreadCpuTime - cpu0) / 1e6)
                    tracer.on = false
                    if (name == "FullPlayer") host.dispatch(DesktopCommand.CloseFocusedPlayer)
                    host.dispatch(home); settle()
                    val landed = host.snapshot.currentRoute
                    check(landed == WorkspaceRoute.Home) { "did not return Home from $name: $landed" }
                }
            } finally { scene.close(); Composer.setTracer(null) }
        }
        recording.stop(); recording.close()
        // Class-load time on the UI thread per visit: the union of the thread's jdk.ClassLoad intervals (a load nests the
        // loads of its supertypes), so nested loads are not counted twice.
        val loads = RecordingFile.readAllEvents(jfrFile.toPath()).filter { it.eventType.name == "jdk.ClassLoad" }
        for (v in visits) {
            val inside = loads.filter { val t = it.startTime.toEpochMilli(); t >= v.uiStart && t <= v.uiEnd }
            v.classLoadAllMs = unionMs(inside.map { it.startTime to it.endTime })
            v.classLoadMs = unionMs(inside.filter { it.thread?.javaName == "RiffOffscreenUi" }.map { it.startTime to it.endTime })
        }
        out.appendLine()
        out.appendLine("%-15s %-3s %8s %8s %7s %6s %8s %7s %8s %8s %7s %7s %7s".format("route", "v", "sum ms", "max ms", ">16.7", "comp", "compMs", "class", "clsUI ms", "clsAll", "jit ms", "alloc", "cpu ms"))
        for (v in visits.sortedWith(compareBy({ it.route }, { it.visit }))) {
            out.appendLine("%-15s %-3d %8.0f %8.0f %7d %6d %8.0f %7d %8.0f %8.0f %7d %6.0fM %7.0f".format(v.route, v.visit, v.frames.sum(), v.frames.max(),
                v.frames.count { it > 16.7 }, v.composables, v.composeMs, v.classes, v.classLoadMs, v.classLoadAllMs, v.jitMs, v.allocMb, v.cpuMs))
        }
        val first = visits.filter { it.visit == 1 }; val second = visits.filter { it.visit == 2 }
        out.appendLine("TOTAL visit 1: frames %.0f ms, max-frame sum %.0f ms, janky frames %d, classes %d, class-load on UI %.0f ms".format(
            first.sumOf { it.frames.sum() }, first.sumOf { it.frames.max() }, first.sumOf { v -> v.frames.count { it > 16.7 } }, first.sumOf { it.classes }, first.sumOf { it.classLoadMs }))
        out.appendLine("TOTAL visit 2: frames %.0f ms, max-frame sum %.0f ms, janky frames %d, classes %d, class-load on UI %.0f ms".format(
            second.sumOf { it.frames.sum() }, second.sumOf { it.frames.max() }, second.sumOf { v -> v.frames.count { it > 16.7 } }, second.sumOf { it.classes }, second.sumOf { it.classLoadMs }))
        out.appendLine("heap used at end: %d MB".format((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1_000_000))
        File("build/nav-bench-$mode.txt").writeText(out.toString())
        println(out)
    }

    private fun unionMs(spans: List<Pair<Instant, Instant>>): Double {
        var total = 0L; var curStart = -1L; var curEnd = -1L
        for ((a, b) in spans.map { it.first.toEpochMilli() * 1_000_000 + it.first.nano % 1_000_000 to it.second.toEpochMilli() * 1_000_000 + it.second.nano % 1_000_000 }.sortedBy { it.first }) {
            if (a > curEnd) { if (curEnd > curStart) total += curEnd - curStart; curStart = a; curEnd = b } else if (b > curEnd) curEnd = b
        }
        if (curEnd > curStart) total += curEnd - curStart
        return total / 1e6
    }
}

@Suppress("UNCHECKED_CAST")
private fun DesktopHost.writeState(value: HostSnapshot) {
    val field = DesktopHost::class.java.getDeclaredField("mutableState").apply { isAccessible = true }
    (field.get(this) as MutableStateFlow<HostSnapshot>).value = value
}
