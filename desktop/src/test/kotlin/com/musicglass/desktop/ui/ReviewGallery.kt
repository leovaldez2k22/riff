package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * The owner's 19 November review: every main screen at window size, with realistic made-up covers and data so a page
 * looks the way it does with a real library. The covers are abstract pictures generated for this gallery
 * (`src/test/resources/review-covers`); nothing is fetched. Test-only: no window, provider or audio.
 */
internal object ReviewGallery {
    var output = File("../artifacts/desktop/review")
    private const val COVERS = 24
    private fun coverUrl(index: Int) = "https://review.invalid/cover/${index % COVERS}.jpg"

    /** Puts each cover in the host's artwork store and points its made-up address at it, so no download is tried. */
    private fun seedCovers(repository: ArtworkRepository) {
        val directory = ArtworkRepository::class.java.getDeclaredField("directory").apply { isAccessible = true }.get(repository) as File
        repeat(COVERS) { index ->
            val bytes = checkNotNull(ReviewGallery::class.java.getResourceAsStream("/review-covers/cover-%02d.jpg".format(index))) { "missing cover $index" }.use { it.readBytes() }
            val key = runBlocking { repository.ingest(bytes) }.key
            File(directory, com.musicglass.data.SqliteLibraryRepository.digest("art-url-v1:${coverUrl(index)}") + ".ref").writeText(key)
        }
    }

    private val songs = listOf(
        "Night drive" to "Riff Soundscapes", "Glass harbour" to "The Synth Collective", "Slow bloom" to "Amber Lane",
        "Paper moons" to "Ivy Hale", "Northern lights" to "Kite Season", "Velvet hour" to "Mara Quinn",
        "Satellite heart" to "The Lowlands", "Golden static" to "Echo Park Radio", "Tidal" to "Noa & the Waves",
        "Afterglow" to "Juniper Row", "Small hours" to "Felix Gray", "Coastline" to "Harbour Lights")
    /** The cover's 6×6 colour grid, as the app derives it from real artwork, so the window's wash matches the cover. */
    private val meshes = HashMap<Int, IntArray>()
    private fun mesh(index: Int): IntArray = meshes.getOrPut(index) {
        val image = ReviewGallery::class.java.getResourceAsStream("/review-covers/cover-%02d.jpg".format(index))!!.use { javax.imageio.ImageIO.read(it) }
        val small = java.awt.image.BufferedImage(6, 6, java.awt.image.BufferedImage.TYPE_INT_RGB)
        small.createGraphics().apply {
            setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY)
            drawImage(image.getScaledInstance(6, 6, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null); dispose()
        }
        IntArray(36) { small.getRGB(it % 6, it / 6) or (0xFF shl 24) }
    }
    private fun song(index: Int): SongItem {
        val base = FixtureTracks.all[index % FixtureTracks.all.size]
        val (title, artist) = songs[index % songs.size]
        return base.copy(id = "review-$index", title = title, artist = artist, album = "$title (Deluxe)",
            artworkUrl = coverUrl(index), artworkKey = null, deckMesh = mesh(index % COVERS),
            dominantColor = Color(mesh(index % COVERS)[14]))
    }
    private val tracks = List(12) { song(it) }
    private val catalog = DesktopCatalog(tracks, tracks, listOf(
        PlaylistItem("review-evening", "Evening rotation", "Alex · 42 songs", Color(0xff9b385a), tracks),
        PlaylistItem("review-focus", "Focus flow", "Alex · 18 songs", Color(0xff234a75), tracks.reversed())))

    private fun card(index: Int, kind: CatalogKind, title: String, subtitle: String) = ProviderHomeCard(title, subtitle, coverUrl(index),
        videoId = if (kind == CatalogKind.Song) "review" + index.toString().padStart(7, '0') else null,
        browseId = if (kind == CatalogKind.Song) null else "VLreview$index", kind = kind)
    private val home = listOf(
        ProviderHomeSection("Listen again", listOf(
            card(0, CatalogKind.Album, "Night drive", "Album · Riff Soundscapes"), card(1, CatalogKind.Playlist, "Evening rotation", "Alex · 42 tracks"),
            card(2, CatalogKind.Song, "Slow bloom", "Song · Amber Lane"), card(3, CatalogKind.Album, "Paper moons", "Album · Ivy Hale"),
            card(4, CatalogKind.Song, "Northern lights", "Song · Kite Season"), card(5, CatalogKind.Playlist, "Focus flow", "Alex · 18 tracks"),
            card(6, CatalogKind.Song, "Satellite heart", "Song · The Lowlands"), card(7, CatalogKind.Album, "Golden static", "Album · Echo Park Radio"))),
        ProviderHomeSection("Albums for you", List(8) { card(8 + it, CatalogKind.Album, songs[(it + 3) % songs.size].first, "Album · " + songs[(it + 3) % songs.size].second) }),
        ProviderHomeSection("Artists you may like", List(6) { card(16 + it, CatalogKind.Artist, songs[(it + 5) % songs.size].second, "2.4M subscribers") }),
        ProviderHomeSection("Quick picks", List(8) { card(it * 3 + 1, CatalogKind.Song, songs[it].first, "Song · " + songs[it].second) }))

    @Composable private fun Shell(host: DesktopHost, snapshot: HostSnapshot, size: IntSize) {
        CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository,
            LocalDesktopCatalog provides catalog, LocalMotionPolicy provides MotionPolicy(true, 1f),
            LocalGlassStyle provides desktopGlassStyle(snapshot.glassQuality)) {
            RiffShellSurface({ snapshot.currentTrack }, snapshot.glassQuality,
                rememberLivingGlow(snapshot.currentTrack, snapshot.homeMood?.title, rememberPausedFor(snapshot.playWhenReady), snapshot.glassQuality),
                ShellBackground.of(snapshot.shellBackground)) {
                Box(Modifier.fillMaxSize()) {
                    val position = remember { mutableStateOf(74_000L) }
                    RiffPlayerHost(snapshot, position, host::dispatch) {
                        Column(Modifier.fillMaxSize()) {
                            DesktopWorkspace(host, snapshot, position, WorkspaceLayoutCalculator.calculate(size.width.dp, size.height.dp, snapshot.inspectorTab),
                                remember { FocusRequester() }, 0, null)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(RiffDesktop.titleBarHeight + RiffEdgeFade.topExtra)
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(*edgeFadeStops(RiffEdgeFade.topPeak))))
                    TitleBar(TitleBarState(snapshot.windowMode != WindowMode.Main, false, canGoBack = snapshot.canNavigateBack,
                        canGoForward = snapshot.canNavigateForward, playerOpen = snapshot.playerOpen), {}, account = snapshot.accountState, accountName = "Alex",
                        search = { m -> TopBarSearch(searchScreenState(host, snapshot, catalog), snapshot.currentRoute, host::dispatch,
                            remember { FocusRequester() }, 0, m) })
                }
            }
        }
    }

    fun render(host: DesktopHost): List<File> {
        seedCovers(checkNotNull(host.artworkRepository) { "the review gallery needs the data layer's artwork store" })
        val files = mutableListOf<File>()
        var settledFrames = 0
        fun screen(name: String, snapshot: HostSnapshot, size: IntSize = IntSize(1440, 900)) {
            settledFrames = 0
            files += OffscreenGallery.renderScreen(name, size, 1f, settled = { settledFrames++ >= 45 }) { Shell(host, snapshot, size) }
        }
        val base = host.state.value.copy(reducedMotion = true, accountState = AccountState.SignedIn(AccountProfile("Alex")),
            homeFeed = com.musicglass.data.PageState.Ready(home), currentTrack = tracks.first(), isPlaying = true, playWhenReady = true,
            queueEntries = tracks.map { QueueEntry(song = it) }, libraryPlaylists = catalog.playlists,
            homeMoods = listOf("Romance", "Feel good", "Party", "Relax", "Energise", "Commute", "Work out", "Sad", "Focus", "Sleep")
                .map { HomeMood(it, "FEmusic_review_${it.lowercase().replace(' ', '_')}", null) })
        fun at(route: WorkspaceRoute, args: RouteArgs = RouteArgs()) =
            base.copy(currentRoute = route, navigationEntry = base.navigationEntry.copy(route = route, args = args))
        screen("01-Home", at(WorkspaceRoute.Home))
        screen("02-Home-Narrow", at(WorkspaceRoute.Home), IntSize(960, 720))
        screen("03-Search", at(WorkspaceRoute.Search))
        screen("04-Library", at(WorkspaceRoute.Library))
        screen("05-Playlist", at(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = "review-evening")))
        screen("06-Podcasts", at(WorkspaceRoute.Podcasts))
        screen("07-Radio", at(WorkspaceRoute.Radio))
        screen("08-Downloads", at(WorkspaceRoute.Downloads))
        screen("09-Encore", at(WorkspaceRoute.Encore))
        screen("10-Settings", at(WorkspaceRoute.Settings))
        screen("11-Account", at(WorkspaceRoute.Account))
        screen("12-Full-Player", at(WorkspaceRoute.Home).copy(playerOpen = true))
        screen("13-Import", at(WorkspaceRoute.ImportPlaylist))
        screen("14-Home-Glow", at(WorkspaceRoute.Home).copy(shellBackground = ShellBackground.Glow.key))
        screen("15-Search-Typed", at(WorkspaceRoute.Search).copy(searchQuery = "night"))
        screen("16-Full-Player-1920", at(WorkspaceRoute.Home).copy(playerOpen = true), IntSize(1920, 1080))
        screen("17-Full-Player-Narrow", at(WorkspaceRoute.Home).copy(playerOpen = true), IntSize(960, 720))
        return files
    }
}
