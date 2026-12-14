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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.asContextElement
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
/** After the warm-up thread starts, how long before the player is drawn (start-up's own work goes first). */
internal const val WARM_PLAYER_DELAY_MS = 200L
/**
 * Profile (11 December 2026): Riff kept the whole laptop busy for about 8 s after its window appeared, and the warm-up
 * thread was its busiest thread after the compiler. Its drawing now waits until Riff's own CPU use has fallen below this
 * share of the machine for [WARM_QUIET_CHECKS] checks in a row, or [WARM_QUIET_MAX_WAIT_MS] at most. Other programs'
 * load does not count, so a busy laptop does not hold it back for ever.
 */
internal const val WARM_QUIET_PROCESS_LOAD = 0.10
internal const val WARM_QUIET_CHECKS = 2
private const val WARM_QUIET_POLL_MS = 350L
internal const val WARM_QUIET_MAX_WAIT_MS = 3_500L

/**
 * Waits until Riff's background startup work ([PlayerGhostDraw] and [RouteHostPrebuild]) has settled and JVM thread
 * CPU usage drops below [WARM_QUIET_PROCESS_LOAD] (or [WARM_QUIET_MAX_WAIT_MS] elapses), using only standard
 * `java.management` APIs (never `com.sun.management.OperatingSystemMXBean`, which is absent from the jlink MSI runtime).
 */
private fun awaitProcessQuiet(host: DesktopHost): Boolean {
    val threads = runCatching { java.lang.management.ManagementFactory.getThreadMXBean() }.getOrNull()
    val cpuSupported = runCatching { threads?.isThreadCpuTimeSupported == true && threads.isThreadCpuTimeEnabled }.getOrDefault(false)
    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    fun totalThreadCpuNs(): Long {
        if (!cpuSupported || threads == null) return -1L
        var sum = 0L
        for (id in threads.allThreadIds) {
            val t = threads.getThreadCpuTime(id)
            if (t > 0L) sum += t
        }
        return sum
    }
    val deadline = System.currentTimeMillis() + WARM_QUIET_MAX_WAIT_MS
    while ((!PlayerGhostDraw.finished() || !RouteHostPrebuild.finished()) && System.currentTimeMillis() < deadline) {
        if (!host.snapshot.running) return false
        Thread.sleep(WARM_QUIET_POLL_MS)
    }
    var quiet = 0
    var lastWall = System.nanoTime()
    var lastCpu = totalThreadCpuNs()
    while (quiet < WARM_QUIET_CHECKS && System.currentTimeMillis() < deadline) {
        Thread.sleep(WARM_QUIET_POLL_MS)
        if (!host.snapshot.running) return false
        if (host.snapshot.playerOpen) {
            quiet = 0
            lastWall = System.nanoTime()
            lastCpu = totalThreadCpuNs()
            continue
        }
        val nowWall = System.nanoTime()
        val nowCpu = totalThreadCpuNs()
        val load = if (lastCpu >= 0L && nowCpu >= lastCpu && nowWall > lastWall) {
            (nowCpu - lastCpu).toDouble() / ((nowWall - lastWall).toDouble() * cores)
        } else 0.0
        lastWall = nowWall
        lastCpu = nowCpu
        quiet = if (load in 0.0..WARM_QUIET_PROCESS_LOAD) quiet + 1 else 0
    }
    return true
}
private const val WARM_FRAME_NANOS = 16_666_667L
/** Between warm frames, so the covers a section asks for are fetched and decoded into the shared cache meanwhile. */
private const val WARM_FRAME_PAUSE_MS = 45L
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
    if (route == WorkspaceRoute.Library && (live.accountState is AccountState.SignedIn || live.accountState is AccountState.Expired) && live.accountLibrary.pages.isEmpty()) {
        host.dispatch(DesktopCommand.LoadAccountLibrary)
    }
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
    ScreenWarmupGate.enter()
    fun warm(name: String, frames: Int = WARM_FRAMES, content: @androidx.compose.runtime.Composable (HostSnapshot) -> Unit) {
        val started = System.nanoTime()
        val outcome = runCatching {
            val live = host.snapshot
            if (!live.running) return@runCatching
            // The scene's own work (effects, recomposition after a state change) runs on this thread's event loop only.
            // With the default unconfined dispatcher a state change made on the UI thread resumed it there, alongside
            // this thread ("multithreaded access to SnapshotStateObserver", 10 December 2026).
            runBlocking(ScreenWarmupGate.element()) {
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
                try { for (frame in 0 until frames) {
                    if (!host.snapshot.running) break
                    scene.render(frame * WARM_FRAME_NANOS).close(); delay(WARM_FRAME_PAUSE_MS)
                } } finally { scene.close() }
            }
        }
        System.err.println("RIFF_WARMUP $name ms=${(System.nanoTime() - started) / 1_000_000}" +
            (outcome.exceptionOrNull()?.let { " failed=${it.javaClass.simpleName}: ${it.message?.take(160)}" } ?: ""))
    }
    // Profile (13 December 2026): off-screen software warm("player") burned 5.6 s holding Compose's global snapshot
    // lock on a MIN_PRIORITY thread while colliding with RiffPlayerGhost and the user's first player open.
    // RiffPlayerGhost now warms the real GPU player exclusively; this thread only warms non-kept pages (Album, Settings,
    // etc.) after both RiffPlayerGhost and RouteHost's kept-page prebuild finish, at NORM_PRIORITY - 1 to avoid
    // priority inversion on the snapshot lock.
    val initial = host.snapshot
    if (initial.running) {
        if (initial.podcastFeed == PageState.Empty) host.dispatch(DesktopCommand.LoadPublicFeed(true, initial.podcastGenre))
        if (initial.radioFeed == PageState.Empty) host.dispatch(DesktopCommand.LoadPublicFeed(false, initial.radioCategory))
        if ((initial.accountState is AccountState.SignedIn || initial.accountState is AccountState.Expired) && initial.accountLibrary.pages.isEmpty()) {
            host.dispatch(DesktopCommand.LoadAccountLibrary)
        }
        if (initial.exploreMoods.isEmpty() && initial.exploreNewReleases.isEmpty()) {
            host.dispatch(DesktopCommand.LoadExplore)
        }
    }
    val waitStarted = System.nanoTime()
    if (!awaitProcessQuiet(host)) return@Thread
    System.err.println("RIFF_WARMUP quiet-wait ms=${(System.nanoTime() - waitStarted) / 1_000_000}")
    // Warm Album/Playlist browser first (the most common non-kept first click from Home), then secondary non-kept pages.
    warm("album") { CatalogBrowserStage(warmAlbumState(), {}) }
    warmPages(host, playbackPosition, constraints, widthPx, heightPx, density)
} finally { } }, "RiffScreenWarmup").apply { isDaemon = true; priority = (Thread.NORM_PRIORITY - 1).coerceAtLeast(Thread.MIN_PRIORITY); start() }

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
internal const val SCREEN_WARMUP_DELAY_MS = 350L

/** The sidebar's main sections are built and kept this long after the window opens (RouteHost.kt), one every [KEEP_PREBUILD_GAP_MS]. */
internal const val KEEP_PREBUILD_DELAY_MS = 400L

internal const val KEEP_PREBUILD_GAP_MS = 200L

/**
 * First-visit measurement (11 December 2026, NavigationFirstVisitMeasurement, cold JVM, off screen): the first visit to a
 * page that is not kept took 3-8 times the second visit's worst frame (Album 838 against 188 ms, ThisPc 743 against 155,
 * Settings 615 against 207, Search 577 against 172) while composing the same number of composables both times: the cost is
 * the page's code being loaded (up to 1,067 classes and 0.5 s of class loading on the UI thread for Search) and run
 * uncompiled, not the size of its tree. These pages are drawn here, off screen, in the real workspace, so their classes
 * are loaded and their code starts compiling before the first click. Kept pages (including Search) are built in the window (RouteHost).
 */
internal val WARM_PAGE_ROUTES = listOf(
    WorkspaceRoute.Settings, WorkspaceRoute.ThisPc, WorkspaceRoute.WifiSync, WorkspaceRoute.Charts,
    WorkspaceRoute.Encore, WorkspaceRoute.Downloads, WorkspaceRoute.History, WorkspaceRoute.Account, WorkspaceRoute.Diagnostics,
)
/** Frames each warmed page is drawn: the first builds it, the next two run its first effects and lazy rows. */
internal const val WARM_PAGE_FRAMES = 3
/** Long enough for the page transition to finish, so the page before is disposed and only one page is held at a time. */
private const val WARM_PAGE_SETTLE_NANOS = 2_000_000_000L

/**
 * While the warm-up draws, a command its off-screen pages send (a page loading its data, a focus or scroll report) is
 * dropped: the warm-up must never change what the listener has. The flag follows the warm-up's coroutines to any thread
 * they move to (`asContextElement`), and [DesktopHost.dispatch] checks it.
 */
internal object ScreenWarmupGate {
    private val warming = ThreadLocal<Boolean>()
    val active: Boolean get() = warming.get() == true
    fun enter() = warming.set(true)
    fun element() = warming.asContextElement(true)
}

/**
 * Draws each of [routes] off screen in the real workspace ([DesktopWorkspace]), from the live state with only the route
 * changed ([warmSnapshot]), [WARM_PAGE_FRAMES] frames each, on the calling thread. Returns the milliseconds it took.
 */
internal fun warmPages(
    host: DesktopHost,
    playbackPosition: State<Long>,
    constraints: WorkspaceConstraints,
    widthPx: Int,
    heightPx: Int,
    density: Density,
    routes: List<WorkspaceRoute> = WARM_PAGE_ROUTES,
): Long {
    if (routes.isEmpty() || !host.snapshot.running) return 0L
    val started = System.nanoTime()
    val outcome = runCatching { runBlocking(ScreenWarmupGate.element()) {
        val live = host.snapshot
        val confined = coroutineContext.minusKey(Job)
        val shown = mutableStateOf(warmSnapshot(live, routes.first()))
        val scene = ImageComposeScene(widthPx, heightPx, density, coroutineContext = confined) {
            CompositionLocalProvider(
                LocalDesktopHost provides host,
                LocalArtworkRepository provides host.artworkRepository,
                LocalDesktopCatalog provides host.catalog.value,
            ) {
                RiffTheme(live.reducedMotion, motionPaceFrom(live.motionPace)) {
                    Column(Modifier.fillMaxSize()) {
                        DesktopWorkspace(host, shown, playbackPosition, constraints, remember { FocusRequester() }, 0)
                    }
                }
            }
        }
        try {
            var time = 0L
            for (route in routes) {
                if (!host.snapshot.running) break
                val routeStarted = System.nanoTime()
                shown.value = warmSnapshot(host.snapshot, route)
                Snapshot.sendApplyNotifications()
                repeat(WARM_PAGE_FRAMES) { scene.render(time).close(); time += WARM_FRAME_NANOS; delay(WARM_FRAME_PAUSE_MS) }
                time += WARM_PAGE_SETTLE_NANOS
                scene.render(time).close()
                System.err.println("RIFF_WARMUP page=${route.name} ms=${(System.nanoTime() - routeStarted) / 1_000_000}")
            }
        } finally { scene.close() }
    } }
    val ms = (System.nanoTime() - started) / 1_000_000
    System.err.println("RIFF_WARMUP pages ms=$ms" + (outcome.exceptionOrNull()?.let { " failed=${it.javaClass.simpleName}: ${it.message?.take(160)}" } ?: ""))
    return ms
}
