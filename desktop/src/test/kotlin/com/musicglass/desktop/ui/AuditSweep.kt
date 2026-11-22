@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
import kotlinx.serialization.json.*
import java.io.File

/**
 * Owner, 20–21 November 2026, the overnight audit ("leave no stones unturned"): every screen of the real shell, composed
 * as Main.kt composes the window (theme and text scale, the top bar's band and its hiding over full-bleed pages, the
 * title bar, notices), at three window sizes, three scales and three glass qualities. Each render saves its picture and a
 * JSON of every semantics node in the unmerged tree: bounds, text, description, role, tag and, for text, whether it was
 * cut short. `scripts/desktop/audit_layout.py` measures alignment, overlap, clipping and wording from those files.
 * Test-only: no window, provider or audio.
 */
internal object AuditSweep {
    var output = File("../artifacts/desktop/audit")
    /**
     * Owner, 22 November 2026 ("Home looks a bit empty"): the denser Home options, rendered beside today's (HomeA).
     * B: two rows of 160 dp speed dial. C: B plus 160 dp shelves, 40 dp between shelves and the device's songs in
     * three columns. D: three rows of 140 dp speed dial, 144 dp shelves, 32 dp between shelves, three columns.
     */
    val homeOptions = linkedMapOf(
        "HomeA" to HomeDensity(),
        "HomeB" to HomeDensity(speedTile = 160.dp, speedRows = 2),
        "HomeC" to HomeDensity(tile = 160.dp, speedTile = 160.dp, speedRows = 2, shelfGap = 40.dp, localColumns = 3),
        "HomeD" to HomeDensity(tile = 144.dp, speedTile = 140.dp, speedRows = 3, shelfGap = 32.dp, localColumns = 3))
    private var density = HomeDensity()

    @Composable internal fun Window(host: DesktopHost, snapshot: HostSnapshot, size: IntSize, positionMs: Long) {
        val catalog = ReviewGallery.catalog
        val topBarTone = remember { TopBarTone() }
        CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository, LocalHomeDensity provides density,
            LocalDesktopCatalog provides catalog, LocalTopBarTone provides topBarTone,
            LocalGlassStyle provides desktopGlassStyle(snapshot.glassQuality, snapshot.glassIntensity, snapshot.frostedGlass, snapshot.frostIntensity)) {
            RiffTheme(true) {
                RiffShellSurface({ snapshot.currentTrack }, snapshot.glassQuality,
                    rememberLivingGlow(snapshot.currentTrack, snapshot.homeMood?.title, rememberPausedFor(snapshot.playWhenReady), snapshot.glassQuality),
                    ShellBackground.of(snapshot.shellBackground)) {
                    Box(Modifier.fillMaxSize()) {
                        val position = remember { mutableStateOf(positionMs) }
                        RiffPlayerHost(snapshot, position, host::dispatch) {
                            Column(Modifier.fillMaxSize()) {
                                DesktopWorkspace(host, snapshot, position, WorkspaceLayoutCalculator.calculate(size.width.dp, size.height.dp,
                                    snapshot.inspectorTab, snapshot.sidebarWidthDp.dp), remember { FocusRequester() }, 0, null)
                            }
                        }
                        if (snapshot.windowMode == WindowMode.Main) {
                            val pageUnder = topBarTone.color != null && !snapshot.playerOpen
                            Box(Modifier.fillMaxWidth().height((if (snapshot.playerOpen || pageUnder) RiffDesktop.captionRowHeight else RiffDesktop.titleBarHeight) + RiffEdgeFade.topExtra)
                                .background(androidx.compose.ui.graphics.Brush.verticalGradient(*edgeFadeStops(RiffEdgeFade.topPeak,
                                    if (pageUnder) androidx.compose.ui.graphics.Color.Transparent else androidx.compose.ui.graphics.Color.Black))))
                            TitleBar(TitleBarState(false, false, canGoBack = snapshot.canNavigateBack, canGoForward = snapshot.canNavigateForward,
                                playerOpen = snapshot.playerOpen, pageUnder = pageUnder), {}, account = snapshot.accountState, accountName = "Alex",
                                search = { m -> TopBarSearch(searchScreenState(host, snapshot, catalog), snapshot.currentRoute, host::dispatch,
                                    remember { FocusRequester() }, 0, m) })
                        }
                        RiffNotice(snapshot.notificationMessage, undoLabel = null, onUndo = {}, onDismiss = {},
                            modifier = Modifier.align(Alignment.BottomCenter).padding(
                                bottom = noticeClearance(null, snapshot.windowMode == WindowMode.Main) + RiffDesktop.rowInset))
                    }
                }
            }
        }
    }

    private fun Rect4(node: SemanticsNode) = node.boundsInRoot.let { JsonArray(listOf(it.left, it.top, it.right, it.bottom).map { v -> JsonPrimitive(Math.round(v * 10) / 10.0) }) }

    internal fun dump(scene: ImageComposeScene): JsonArray {
        val rows = mutableListOf<JsonObject>()
        fun walk(node: SemanticsNode, parent: Int, depth: Int) {
            val id = rows.size
            val config = node.config
            val text = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
            var overflow: Boolean? = null; var lines: Int? = null
            if (text != null) config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.let { get ->
                val results = mutableListOf<TextLayoutResult>()
                if (runCatching { get(results) }.getOrDefault(false)) results.firstOrNull()?.let { overflow = it.hasVisualOverflow; lines = it.lineCount }
            }
            rows += buildJsonObject {
                put("id", id); put("parent", parent); put("depth", depth); put("b", Rect4(node))
                text?.let { put("text", it) }
                config.getOrNull(SemanticsProperties.ContentDescription)?.let { put("desc", it.joinToString(" ")) }
                config.getOrNull(SemanticsProperties.Role)?.let { put("role", it.toString()) }
                config.getOrNull(SemanticsProperties.TestTag)?.let { put("tag", it) }
                if (config.contains(SemanticsActions.OnClick)) put("click", true)
                if (config.contains(SemanticsProperties.HorizontalScrollAxisRange) || config.contains(SemanticsProperties.VerticalScrollAxisRange)) put("scroll", true)
                overflow?.let { put("overflow", it) }; lines?.let { put("lines", it) }
            }
            node.children.forEach { walk(it, id, depth + 1) }
        }
        scene.semanticsOwners.forEach { walk(it.unmergedRootSemanticsNode, -1, 0) }
        return JsonArray(rows)
    }

    private fun shot(host: DesktopHost, name: String, snapshot: HostSnapshot, size: IntSize, scale: Float, positionMs: Long = 74_000L): File? =
        withOffscreenUi { ui ->
            density = homeOptions[name] ?: HomeDensity()
            val scene = ImageComposeScene((size.width * scale).toInt(), (size.height * scale).toInt(), Density(scale), ui) {
                Window(host, snapshot, size, positionMs)
            }
            try {
                var frame = 0L
                repeat(50) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); delay(8) }
                repeat(2) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); yield() }
                val stem = "$name-${size.width}x${size.height}@${(scale * 100).toInt()}"
                val png = File(output, "$stem.png").apply { parentFile.mkdirs() }
                scene.render(frame * 16_000_000L).use { image -> image.encodeToData()!!.use { png.writeBytes(it.bytes) } }
                File(output, "$stem.json").writeText(buildJsonObject {
                    put("name", name); put("width", size.width); put("height", size.height); put("scale", scale)
                    put("quality", snapshot.glassQuality.name); put("nodes", dump(scene))
                }.toString())
                println("AUDIT $stem")
                png
            } catch (error: Throwable) {
                println("AUDIT-FAILED $name ${size.width}x${size.height}@$scale: ${error.message}")
                null
            } finally { scene.close() }
        }

    /** Every screen the sweep renders, by name; the overnight walk (AuditWalk) clicks through the same ones. */
    fun screens(host: DesktopHost): LinkedHashMap<String, HostSnapshot> {
        ReviewGallery.seedCovers(checkNotNull(host.artworkRepository))
        val tracks = ReviewGallery.tracks
        val catalog = ReviewGallery.catalog
        val base = host.state.value.copy(reducedMotion = true, notificationMessage = null, accountState = AccountState.SignedIn(AccountProfile("Alex")),
            homeFeed = com.musicglass.data.PageState.Ready(ReviewGallery.home), currentTrack = tracks.first(), isPlaying = true, playWhenReady = true,
            queueEntries = tracks.map { QueueEntry(song = it) }, libraryPlaylists = catalog.playlists, libraryTracks = tracks,
            homeMoods = listOf("Romance", "Feel good", "Party", "Relax", "Energise", "Commute", "Work out", "Sad", "Focus", "Sleep")
                .map { HomeMood(it, "FEmusic_review_${it.lowercase().replace(' ', '_')}", null) },
            lyricsTrackId = tracks.first().id, lyricsTrackScope = tracks.first().scope,
            lyricsState = LyricsLoadState.Loaded(LyricsDocument("audit", "", List(24) { i ->
                LyricLine(i * 4_000L, i * 4_000L + 3_600L, listOf("Night drive under the glass", "Every light a little slower",
                    "Hold the line and let it fade", "We were never really over")[i % 4], knownEnd = true) })))
        fun at(route: WorkspaceRoute, args: RouteArgs = RouteArgs()) =
            base.copy(currentRoute = route, navigationEntry = base.navigationEntry.copy(route = route, args = args))
        val album = catalog.albums.first(); val artist = catalog.artists.first()
        val screens = linkedMapOf(
            "Home" to at(WorkspaceRoute.Home),
            "Search" to at(WorkspaceRoute.Search),
            "SearchTyped" to at(WorkspaceRoute.Search).copy(searchQuery = "night"),
            "SearchLanding" to at(WorkspaceRoute.Search).copy(recentSearches = mapOf(com.musicglass.data.Scopes.GUEST to listOf("night drive", "dua lipa", "lofi beats")),
                homeMoods = listOf("Chill", "Focus", "Workout", "Party", "Romance", "Sleep", "Energize", "Commute").map { HomeMood(it, "FEmusic_moods", it) }),
            "SearchResults" to at(WorkspaceRoute.Search).copy(searchQuery = "night", searchTopResult = ReviewGallery.searchTop,
                searchCards = ReviewGallery.searchCards),
            "Library" to at(WorkspaceRoute.Library),
            "Podcasts" to at(WorkspaceRoute.Podcasts),
            "Radio" to at(WorkspaceRoute.Radio),
            "PodcastsFilled" to at(WorkspaceRoute.Podcasts).copy(podcastFeed = com.musicglass.data.PageState.Ready(ReviewGallery.podcasts)),
            "RadioFilled" to at(WorkspaceRoute.Radio).copy(radioFeed = com.musicglass.data.PageState.Ready(ReviewGallery.radio)),
            "Downloads" to at(WorkspaceRoute.Downloads),
            "DownloadsFilled" to at(WorkspaceRoute.Downloads).copy(downloads = ReviewGallery.downloads(tracks), downloadFolder = "D:/Music/Riff"),
            "Encore" to at(WorkspaceRoute.Encore),
            "Settings" to at(WorkspaceRoute.Settings),
            "Account" to at(WorkspaceRoute.Account),
            "Import" to at(WorkspaceRoute.ImportPlaylist),
            "Diagnostics" to at(WorkspaceRoute.Diagnostics),
            "Playlist" to at(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = "review-evening")),
            "Album" to at(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = album.id)),
            "Artist" to at(WorkspaceRoute.ArtistDetail, RouteArgs(artistId = artist.id)),
            "HomeRail" to at(WorkspaceRoute.Home).copy(sidebarWidthDp = 72f),
            // The whole of Home in one picture, down to its last shelf.
            "HomeTall" to at(WorkspaceRoute.Home),
            *homeOptions.keys.map { it to at(WorkspaceRoute.Home).copy(speedDialPins = ReviewGallery.fullSpeedDial) }.toTypedArray(),
            "LibraryTall" to at(WorkspaceRoute.Library),
            "PlaylistRail" to at(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = "review-evening")).copy(sidebarWidthDp = 72f),
            "Player" to at(WorkspaceRoute.Home).copy(playerOpen = true),
            "PlayerLight" to at(WorkspaceRoute.Home).copy(playerOpen = true, currentTrack = ReviewGallery.lightTrack),
            *ShellBackground.gradients.map { "Gradient${it.label}" to at(WorkspaceRoute.Home).copy(shellBackground = it.key) }.toTypedArray(),
            "PlayerQueue" to at(WorkspaceRoute.Home).copy(playerOpen = true, playerPanel = PlayerPanel.Queue),
            "PlayerLyrics" to at(WorkspaceRoute.Home).copy(playerOpen = true, playerPanel = PlayerPanel.Lyrics),
            "PlayerDj" to at(WorkspaceRoute.Home).copy(playerOpen = true, playerPanel = PlayerPanel.DjOrder),
            "Notice" to at(WorkspaceRoute.Home).copy(notificationMessage = "Added 3 songs to the queue"),
            "HomeLoading" to at(WorkspaceRoute.Home).copy(homeFeed = com.musicglass.data.PageState.Loading),
            "HomeFailed" to at(WorkspaceRoute.Home).copy(homeFeed = com.musicglass.data.PageState.Failed("offline", true)),
            "HomeEmpty" to at(WorkspaceRoute.Home).copy(homeFeed = com.musicglass.data.PageState.Empty),
            "SignedOut" to at(WorkspaceRoute.Home).copy(accountState = AccountState.SignedOut),
            "AccountOut" to at(WorkspaceRoute.Account).copy(accountState = AccountState.SignedOut),
            "MiniCompact" to at(WorkspaceRoute.Home).copy(windowMode = WindowMode.MiniCompact),
            "MiniExpanded" to at(WorkspaceRoute.Home).copy(windowMode = WindowMode.MiniExpanded),
        )
        return screens
    }

    fun render(host: DesktopHost, only: String? = null): List<File> {
        val screens = screens(host).filterKeys { only == null || it in only.split(',') }
        val files = mutableListOf<File>()
        val sizes = listOf(IntSize(800, 600), IntSize(1280, 800), IntSize(1920, 1080))
        val mini = mapOf("MiniCompact" to IntSize(360, 160), "MiniExpanded" to IntSize(360, 460))
        for ((name, snapshot) in screens) {
            if (name in homeOptions) { shot(host, name, snapshot, IntSize(1920, 1080), 1f)?.let(files::add); continue }
            if (name == "HomeTall" || name == "LibraryTall") { shot(host, name, snapshot, IntSize(1920, 2400), 1f)?.let(files::add); continue }
            val own = mini[name]
            if (own != null) { for (scale in listOf(1f, 1.25f, 1.5f)) shot(host, name, snapshot, own, scale)?.let(files::add); continue }
            for (size in sizes) for (scale in listOf(1f, 1.25f, 1.5f)) shot(host, name, snapshot, size, scale)?.let(files::add)
            for (quality in listOf(GlassQuality.Frost, GlassQuality.Solid))
                shot(host, "$name-${quality.name}", snapshot.copy(glassQuality = quality), IntSize(1280, 800), 1.25f)?.let(files::add)
        }
        return files
    }

    @JvmStatic fun main(args: Array<String>) {
        output = File(args.first()); output.mkdirs()
        val fixtures = DesktopHostTestFixture(); fixtures.before()
        try { render(fixtures.create(enableDataLayer = true), args.getOrNull(1)) } finally { fixtures.after() }
        println("AUDIT-DONE windows=${java.awt.Window.getWindows().size}")
        kotlin.system.exitProcess(0)
    }
}
