@file:OptIn(androidx.compose.runtime.InternalComposeTracingApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.io.File
import com.musicglass.data.PageState
import java.lang.management.ManagementFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Measurement, not a check (11 December 2026): how far one HostSnapshot change spreads. The window's workspace is composed
 * off screen exactly as `main()` feeds it (one collected snapshot with the same distinct rule), Home is given a full feed,
 * then fields that the open page never shows are changed one at a time. Compose's own trace hooks count every composable
 * function that runs, and the UI thread's CPU time is taken around the frames. Results go to build/fanout-report.txt.
 */
class StateFanOutMeasurement {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    @After fun clear() { Composer.setTracer(null) }

    private class Counter : CompositionTracer {
        val calls = ConcurrentHashMap<String, Int>()
        @Volatile var on = false
        override fun isTraceInProgress() = on
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            calls.merge(info.substringBefore(" ("), 1, Int::plus)
        }
        override fun traceEventEnd() {}
    }

    private fun feed(tag: Int = 0) = PageState.Ready((1..8).map { s ->
        ProviderHomeSection("Shelf $s.$tag", (1..14).map { c -> ProviderHomeCard("Card $s.$c", "Artist $c", null, videoId = "v$s-$c") })
    })

    @Test fun measureFanOut() = withOffscreenUi { ui ->
        val out = StringBuilder()
        val threads = ManagementFactory.getThreadMXBean()
        for (route in listOf(WorkspaceRoute.Home, WorkspaceRoute.Library, WorkspaceRoute.Settings)) {
            val host = hosts.create()
            host.dispatch(DesktopCommand.SetRoute(route))
            host.writeState(host.snapshot.copy(homeFeed = feed(), podcastFeed = feed(), radioFeed = feed()))
            val constraints = WorkspaceLayoutCalculator.calculate(1440.dp, 900.dp, host.snapshot.inspectorTab)
            val clock = MutableStateFlow(PlaybackClock(epoch = 1, entryId = host.snapshot.currentEntryId, positionMs = 0, anchorNanos = 0, playing = false))
            val counter = Counter(); Composer.setTracer(counter)
            val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
                CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository,
                    LocalDesktopCatalog provides host.catalog.collectAsState().value) {
                    // As main() does since the state split: the workspace is given the collected State, not its value.
                    val snapshot = remember(host) { host.state.distinctUntilChanged { a, b -> a === b || a.copy(encore = b.encore) == b } }.collectAsState(host.snapshot)
                    Column(Modifier.fillMaxSize()) {
                        DesktopWorkspace(host, snapshot, rememberPlaybackPosition(clock), constraints, remember { FocusRequester() }, 0)
                    }
                }
            }
            try {
                var frame = 0L
                fun render() { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close() }
                // Past the kept sections' background build (4 s, then one every 1.5 s), so it is not counted as fan-out.
                repeat(60) { render(); yield() }
                val settleUntil = System.nanoTime() + 12_000_000_000L
                while (System.nanoTime() < settleUntil) { render(); yield(); Thread.sleep(10) }
                counter.on = true; counter.calls.clear()
                repeat(5) { render(); yield() }
                val idle = counter.calls.values.sum()
                out.appendLine("== route $route: composables run in 5 idle frames: $idle")
                var n = 0
                val changes: List<Pair<String, (HostSnapshot) -> HostSnapshot>> = listOf(
                    "cache size (Settings shows it)" to { s -> s.copy(cacheSizeBytes = s.cacheSizeBytes + 1) },
                    "diagnostics status text" to { s -> s.copy(diagnosticsStatus = "status ${n}") },
                    "radio category (Radio page)" to { s -> s.copy(radioCategory = "cat ${n}") },
                    "library scan status" to { s -> s.copy(scanStatus = "scan ${n}") },
                    "a like on another song" to { s -> s.copy(accountLikes = s.accountLikes + ("other$n" to true)) },
                    "podcast feed refreshed (Podcasts page)" to { s -> s.copy(podcastFeed = feed(n)) },
                    "busy flag" to { s -> s.copy(busy = !s.busy) },
                )
                for ((name, change) in changes) {
                    counter.calls.clear()
                    val cpu0 = threads.currentThreadCpuTime
                    repeat(5) { n++; host.writeState(change(host.snapshot)); repeat(3) { render(); yield() } }
                    if (route == WorkspaceRoute.Home && name.startsWith("cache")) out.appendLine("  app composables rerun: " + counter.calls.keys.filter { it.startsWith("com.musicglass") }.map { it.removePrefix("com.musicglass.desktop.") }.sorted().joinToString())
                    val cpuMs = (threads.currentThreadCpuTime - cpu0) / 5 / 1_000_000.0
                    val total = counter.calls.values.sum() / 5
                    val top = counter.calls.entries.filter { it.key.startsWith("com.musicglass") }.sortedByDescending { it.value }.take(10).joinToString { "${it.key.substringAfterLast('.')}×${it.value / 5}" }
                    out.appendLine("  %-40s %5d composables/change  UI CPU %.1f ms/change  top: %s".format(name, total, cpuMs, top))
                }
                // The window's distinct check compares every field of the snapshot on each emission.
                val a = host.snapshot; val b = a.copy(cacheSizeBytes = a.cacheSizeBytes + 1)
                val t0 = System.nanoTime(); var same = 0
                repeat(20_000) { if (a.copy(encore = b.encore) == b) same++ }
                out.appendLine("  distinct check (copy + equals of all 205 fields): %.1f µs each".format((System.nanoTime() - t0) / 20_000 / 1000.0))
            } finally { scene.close(); Composer.setTracer(null) }
        }
        val report = File("build/fanout-report.txt"); report.writeText(out.toString())
        println(out)
    }
}

/** The host keeps its state flow private; the measurement writes it the way a controller does. */
@Suppress("UNCHECKED_CAST")
private fun DesktopHost.writeState(value: HostSnapshot) {
    val field = DesktopHost::class.java.getDeclaredField("mutableState").apply { isAccessible = true }
    (field.get(this) as MutableStateFlow<HostSnapshot>).value = value
}
