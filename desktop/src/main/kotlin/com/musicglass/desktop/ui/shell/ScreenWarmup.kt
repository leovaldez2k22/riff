package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/**
 * Owner, 10 December 2026: a section opened for the first time froze the window for 1.0–1.5 s (Podcasts, Radio,
 * Library), against 0.25–0.4 s on a second visit. The UI thread was not doing more work the first time, it was doing
 * it slowly: Riff's and Compose's code was still being loaded and run uncompiled.
 *
 * Shortly after start, each of [WARM_ROUTES] is drawn [WARM_FRAMES] times into an off-screen scene on a low-priority
 * background thread, from the live state, so those classes are loaded and their code compiled before the first click.
 * Nothing is shown and the window's own composition is untouched. A section whose feed is still empty asks for it, as
 * opening it would, so its first visit also finds its shelves ready.
 */
internal val WARM_ROUTES = listOf(WorkspaceRoute.Podcasts, WorkspaceRoute.Radio, WorkspaceRoute.Library)
/**
 * Profile (11 December 2026): 40 album frames took 3-7 s of background CPU while the window was still busy after start.
 * The first frames load the classes and start compiling the hot code, which is most of what a first visit gains.
 */
internal const val WARM_FRAMES = 12
/**
 * The full player's blurred backdrop is slow to draw off-screen: 40 frames took 21 s in the background and saved only
 * 60 ms of its first opening (220 → 157 ms, 10 December 2026). On 11 December even 4 frames took 8-11 s; one frame loads
 * its classes, which is most of that saving.
 */
internal const val WARM_PLAYER_FRAMES = 1
/**
 * Profile (11 December 2026): Riff kept the whole laptop busy for about 8 s after its window appeared, and the warm-up
 * thread was its busiest thread after the compiler. Its drawing now waits until Riff's own CPU use has fallen below this
 * share of the machine for [WARM_QUIET_CHECKS] checks in a row, or [WARM_QUIET_MAX_WAIT_MS] at most. Other programs'
 * load does not count, so a busy laptop does not hold it back for ever.
 */
internal const val WARM_QUIET_PROCESS_LOAD = 0.10
internal const val WARM_QUIET_CHECKS = 3
private const val WARM_QUIET_POLL_MS = 500L
internal const val WARM_QUIET_MAX_WAIT_MS = 30_000L

/** Waits until this process's CPU use is low; returns false if the window moved elsewhere or closed meanwhile. */
private fun awaitProcessQuiet(host: DesktopHost, startEntry: NavEntry): Boolean {
    val bean = java.lang.management.ManagementFactory.getOperatingSystemMXBean() as? com.sun.management.OperatingSystemMXBean
    val deadline = System.currentTimeMillis() + WARM_QUIET_MAX_WAIT_MS
    var quiet = 0
    while (quiet < WARM_QUIET_CHECKS && System.currentTimeMillis() < deadline) {
        Thread.sleep(WARM_QUIET_POLL_MS)
        if (!host.snapshot.running || host.snapshot.navigationEntry != startEntry) return false
        val load = bean?.processCpuLoad ?: 0.0
        quiet = if (load in 0.0..WARM_QUIET_PROCESS_LOAD) quiet + 1 else 0
    }
    return true
}
private const val WARM_FRAME_NANOS = 16_666_667L
/** Between warm frames, so the covers a section asks for are fetched and decoded into the shared cache meanwhile. */
private const val WARM_FRAME_PAUSE_MS = 25L
/** How long a section's feed is awaited before it is drawn with whatever it has. */
private const val WARM_FEED_WAIT_MS = 15_000L
private const val WARM_FEED_POLL_MS = 100L

/**
 * A feed's real content is what the first visit draws; drawn while still loading, only the placeholders were warmed
 * and the visit still loaded the rest (measured 10 December 2026: Podcasts still froze for 0.7 s).
 */
internal fun warmFeedSettled(snapshot: HostSnapshot, route: WorkspaceRoute): Boolean {
    val feed = when (route) {
        WorkspaceRoute.Podcasts -> snapshot.podcastFeed
        WorkspaceRoute.Radio -> snapshot.radioFeed
        else -> return true
    }
    return feed != PageState.Empty && feed != PageState.Loading
}

private fun awaitWarmFeed(host: DesktopHost, route: WorkspaceRoute) {
    val live = host.snapshot
    if (live.podcastFeed == PageState.Empty && route == WorkspaceRoute.Podcasts) host.dispatch(DesktopCommand.LoadPublicFeed(true, live.podcastGenre))
    if (live.radioFeed == PageState.Empty && route == WorkspaceRoute.Radio) host.dispatch(DesktopCommand.LoadPublicFeed(false, live.radioCategory))
    val deadline = System.currentTimeMillis() + WARM_FEED_WAIT_MS
    while (!warmFeedSettled(host.snapshot, route) && System.currentTimeMillis() < deadline) Thread.sleep(WARM_FEED_POLL_MS)
}

/** The state [route] would be drawn from: the live one, showing [route] instead of the current section. */
internal fun warmSnapshot(live: HostSnapshot, route: WorkspaceRoute): HostSnapshot =
    live.copy(currentRoute = route, navigationEntry = NavEntry(route, RouteArgs(), "warm-${route.name}"), playerOpen = false)

internal fun startScreenWarmup(
    host: DesktopHost,
    playbackPosition: State<Long>,
    constraints: WorkspaceConstraints,
    widthPx: Int,
    heightPx: Int,
    density: Density,
    routes: List<WorkspaceRoute> = WARM_ROUTES,
): Thread = Thread({ try {
    val startEntry = host.snapshot.navigationEntry
    fun warm(name: String, frames: Int = WARM_FRAMES, content: @androidx.compose.runtime.Composable (HostSnapshot) -> Unit) {
        val started = System.nanoTime()
        val outcome = runCatching {
            val live = host.snapshot
            if (!live.running) return@runCatching
            // The scene's own work (effects, recomposition after a state change) runs on this thread's event loop only.
            // With the default unconfined dispatcher a state change made on the UI thread resumed it there, alongside
            // this thread ("multithreaded access to SnapshotStateObserver", 10 December 2026).
            runBlocking {
                val confined = coroutineContext.minusKey(Job)
                val scene = ImageComposeScene(widthPx, heightPx, density, coroutineContext = confined) {
                    CompositionLocalProvider(
                        LocalDesktopHost provides host,
                        LocalArtworkRepository provides host.artworkRepository,
                        LocalDesktopCatalog provides host.catalog.value,
                    ) {
                        RiffTheme(live.reducedMotion, motionPaceFrom(live.motionPace)) { content(live) }
                    }
                }
                try { repeat(frames) { frame ->
                    if (host.snapshot.navigationEntry != startEntry) return@runBlocking
                    scene.render(frame * WARM_FRAME_NANOS).close(); delay(WARM_FRAME_PAUSE_MS)
                } } finally { scene.close() }
            }
        }
        System.err.println("RIFF_WARMUP $name ms=${(System.nanoTime() - started) / 1_000_000}" +
            (outcome.exceptionOrNull()?.let { " failed=${it.javaClass.simpleName}: ${it.message?.take(160)}" } ?: ""))
    }
    // Lag audit (11 December 2026): the kept sections are no longer drawn here. Drawn in software off screen (164
    // frames over 35-45 s) they could not prepare the window's own GPU drawing and competed with the window for the
    // processor; RouteHost now builds them in the window itself a few seconds after start. Their feeds are still
    // asked for here, so a first visit finds them loaded. The rest stops as soon as the listener moves elsewhere.
    for (route in routes) {
        runCatching { awaitWarmFeed(host, route) }
        if (!host.snapshot.running) return@Thread
    }
    if (host.snapshot.navigationEntry != startEntry) return@Thread
    val waitStarted = System.nanoTime()
    if (!awaitProcessQuiet(host, startEntry)) return@Thread
    System.err.println("RIFF_WARMUP quiet-wait ms=${(System.nanoTime() - waitStarted) / 1_000_000}")
    // The music player over a plain song (never the episode, video or radio players, which would open a picture), and
    // an album page from made-up rows: drawn only, with a dispatch that does nothing.
    if (host.snapshot.currentTrack.id.isNotBlank()) warm("player", WARM_PLAYER_FRAMES) { live ->
        RiffPlayerHost(warmPlayerSnapshot(live), playbackPosition, {}, overlayBackdrop = rememberRiffBackdrop()) {}
    }
    warm("album") { CatalogBrowserStage(warmAlbumState(), {}) }
} finally { } }, "RiffScreenWarmup").apply { isDaemon = true; priority = Thread.MIN_PRIORITY; start() }

/** Paused and without the animated cover, which would fetch and decode a video for the song. */
internal fun warmPlayerSnapshot(live: HostSnapshot): HostSnapshot = live.copy(
    playerOpen = true, animatedCovers = false, isPlaying = false, playWhenReady = false,
    currentTrack = live.currentTrack.copy(isEpisode = false, isLive = false, isVideo = false),
)

private const val WARM_ALBUM_ROWS = 12
internal fun warmAlbumState(): CatalogScreenState = CatalogScreenState(
    title = "Album", subtitle = "Album", artwork = null, sections = emptyList(),
    page = PageState.Ready(List(WARM_ALBUM_ROWS) { n ->
        ProviderHomeCard("Song ${n + 1}", "Artist", null, videoId = "warmup%05d".format(n), trackNumber = n + 1)
    }),
    request = DesktopCommand.BrowseProvider(id = "MPREb_warmup"),
)

/** Started this long after the startup animation ends, so it never competes with the first frames of Home. */
internal const val SCREEN_WARMUP_DELAY_MS = 1_500L

/** The sidebar's main sections are built and kept this long after the window opens (RouteHost.kt), one every [KEEP_PREBUILD_GAP_MS]. */
internal const val KEEP_PREBUILD_DELAY_MS = 4_000L

internal const val KEEP_PREBUILD_GAP_MS = 1_500L
