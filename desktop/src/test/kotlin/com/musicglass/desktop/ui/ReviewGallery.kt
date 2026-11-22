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
    internal fun seedCovers(repository: ArtworkRepository) {
        val directory = ArtworkRepository::class.java.getDeclaredField("directory").apply { isAccessible = true }.get(repository) as File
        repeat(COVERS) { index ->
            val bytes = checkNotNull(ReviewGallery::class.java.getResourceAsStream("/review-covers/cover-%02d.jpg".format(index))) { "missing cover $index" }.use { it.readBytes() }
            val key = runBlocking { repository.ingest(bytes) }.key
            File(directory, com.musicglass.data.SqliteLibraryRepository.digest("art-url-v1:${coverUrl(index)}") + ".ref").writeText(key)
        }
        val light = checkNotNull(ReviewGallery::class.java.getResourceAsStream("/review-covers/cover-light.jpg")) { "missing light cover" }.use { it.readBytes() }
        File(directory, com.musicglass.data.SqliteLibraryRepository.digest("art-url-v1:$LIGHT_COVER") + ".ref")
            .writeText(runBlocking { repository.ingest(light) }.key)
    }
    /** A pale cover (owner, 22 November 2026: the player's right half was unreadable over a light one). */
    internal const val LIGHT_COVER = "https://review.invalid/cover/light.jpg"
    internal val lightTrack get() = tracks.first().copy(id = "review-light", title = "Paper planes", artist = "Ivy Hale",
        artworkUrl = LIGHT_COVER, deckMesh = IntArray(36) { 0xFFE6E0D8.toInt() }, dominantColor = Color(0xFFE6E0D8))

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
    internal val tracks = List(12) { song(it) }
    internal val catalog = DesktopCatalog(tracks, tracks, listOf(
        PlaylistItem("review-evening", "Evening rotation", "Alex · 42 songs", Color(0xff9b385a), tracks),
        PlaylistItem("review-focus", "Focus flow", "Alex · 18 songs", Color(0xff234a75), tracks.reversed())))

    private fun card(index: Int, kind: CatalogKind, title: String, subtitle: String) = ProviderHomeCard(title, subtitle, coverUrl(index),
        videoId = if (kind == CatalogKind.Song) "review" + index.toString().padStart(7, '0') else null,
        browseId = if (kind == CatalogKind.Song) null else "VLreview$index", kind = kind)
    /** A full speed dial (27, as the app holds), for the Home density options of 22 November 2026. */
    internal val fullSpeedDial = List(SPEED_DIAL_SIZE) { card(100 + it, CatalogKind.Song, songs[it % songs.size].first, "Song · " + songs[it % songs.size].second) }
    /** A search for "night": a top result, songs, albums, artists and playlists, as the provider sends them. */
    internal val searchTop = card(0, CatalogKind.Song, "Night drive", "Song · Riff Soundscapes")
    internal val searchCards = List(6) { card(it * 3 + 1, CatalogKind.Song, songs[it].first, "Song · " + songs[it].second) } +
        List(6) { card(8 + it, CatalogKind.Album, songs[(it + 3) % songs.size].first, "Album · " + songs[(it + 3) % songs.size].second) } +
        List(5) { card(16 + it, CatalogKind.Artist, songs[(it + 5) % songs.size].second, "Artist · 2.4M subscribers") } +
        List(4) { card(24 + it, CatalogKind.Playlist, listOf("Night moves", "Late night jazz", "Night shift", "Midnight city")[it], "Playlist · Riff") }
    /** Podcasts and Radio as the provider sends them: shows, episodes and live stations. */
    internal val podcasts = listOf(
        ProviderHomeSection("Shows for you", List(8) { card(30 + it, CatalogKind.Podcast, listOf("The Deep End", "Signal & Noise", "Night Owls", "Slow Science", "Long Story", "Field Notes", "Small Hours", "Two Coffees")[it], "Podcast · Riff Studios") }),
        ProviderHomeSection("Latest episodes", List(8) { card(38 + it, CatalogKind.Episode, "Episode ${120 - it}: " + listOf("Sound of cities", "Why we hum", "Tape culture", "The quiet loud", "Night radio", "Folk revival", "Synth history", "Studio lore")[it], "Episode · 48 min") }),
        ProviderHomeSection("Trending in Tech", List(8) { card(46 + it, CatalogKind.Podcast, listOf("Bits Daily", "Patch Notes", "Kernel", "Byte Size", "Open Source", "Latency", "Dev Hour", "Stack")[it], "Podcast · Tech") }))
    internal val radio = listOf(
        ProviderHomeSection("Live now", List(8) { card(54 + it, CatalogKind.Live, listOf("lofi beats to study to", "jazz café radio", "synthwave 24/7", "deep house live", "rain & piano", "ambient drift", "chillhop", "classical calm")[it], "${(it + 2) * 3}K watching") }),
        ProviderHomeSection("Lofi & chill", List(8) { card(62 + it, CatalogKind.Live, "Lofi station ${it + 1}", "${it + 1}K watching") }))
    /** Downloads as they stand mid-session: two arriving, one paused, one failed and six ready offline. */
    internal fun downloads(tracks: List<SongItem>): List<DesktopDownloadItem> = tracks.take(10).mapIndexed { index, song ->
        val state = when (index) { 0 -> com.musicglass.data.DownloadState.Transferring; 1 -> com.musicglass.data.DownloadState.Queued
            2 -> com.musicglass.data.DownloadState.Paused; 3 -> com.musicglass.data.DownloadState.Failed
            else -> com.musicglass.data.DownloadState.Complete }
        val total = 6_000_000L + index * 700_000L
        val bytes = when (index) { 0 -> total * 42 / 100; 1 -> 0L; 2 -> total / 5; 3 -> 0L; else -> total }
        DesktopDownloadItem(com.musicglass.data.DownloadJob(song.scope, song.id, state, bytes, total), song)
    }
    internal val home = listOf(
        ProviderHomeSection("Listen again", listOf(
            card(0, CatalogKind.Album, "Night drive", "Album · Riff Soundscapes"), card(1, CatalogKind.Playlist, "Evening rotation", "Alex · 42 tracks"),
            card(2, CatalogKind.Song, "Slow bloom", "Song · Amber Lane"), card(3, CatalogKind.Album, "Paper moons", "Album · Ivy Hale"),
            card(4, CatalogKind.Song, "Northern lights", "Song · Kite Season"), card(5, CatalogKind.Playlist, "Focus flow", "Alex · 18 tracks"),
            card(6, CatalogKind.Song, "Satellite heart", "Song · The Lowlands"), card(7, CatalogKind.Album, "Golden static", "Album · Echo Park Radio"))),
        ProviderHomeSection("Albums for you", List(8) { card(8 + it, CatalogKind.Album, songs[(it + 3) % songs.size].first, "Album · " + songs[(it + 3) % songs.size].second) }),
        ProviderHomeSection("Artists you may like", List(6) { card(16 + it, CatalogKind.Artist, songs[(it + 5) % songs.size].second, "2.4M subscribers") }),
        ProviderHomeSection("Quick picks", List(8) { card(it * 3 + 1, CatalogKind.Song, songs[it].first, "Song · " + songs[it].second) }))

    /**
     * A made-up pop song's shape for each review song (owner, 19 November, part 2): quiet intro, verses, louder choruses,
     * a quiet bridge and an outro, at its own tempo. The parts and their names come from the real section finder.
     */
    private fun reviewShape(song: SongItem): com.musicglass.desktop.automix.SongShape {
        val index = song.id.substringAfter("review-").toIntOrNull() ?: 0
        val seconds = (song.durationMs / 1000).toInt().coerceAtLeast(60)
        val plan = listOf(.08f to -30f, .17f to -20f, .14f to -13f, .16f to -20f, .14f to -13f, .1f to -25f, .14f to -13f, .07f to -30f)
        val db = FloatArray(seconds)
        var at = 0
        plan.forEachIndexed { k, (share, level) ->
            val end = if (k == plan.lastIndex) seconds else (at + seconds * share).toInt()
            for (s in at until end.coerceAtMost(seconds)) db[s] = level + ((s * 7 + index) % 5) * .3f
            at = end
        }
        return com.musicglass.desktop.automix.SongShape(song.durationMs, 92.0 + index * 9, db,
            com.musicglass.desktop.automix.songSections(db, song.durationMs))
    }

    @Composable internal fun Shell(host: DesktopHost, snapshot: HostSnapshot, size: IntSize, positionMs: Long = 74_000L) {
        CompositionLocalProvider(LocalDesktopHost provides host, LocalArtworkRepository provides host.artworkRepository,
            LocalSongShapes provides { song -> reviewShape(song) },
            LocalDesktopCatalog provides catalog, LocalMotionPolicy provides MotionPolicy(true, 1f),
            LocalGlassStyle provides desktopGlassStyle(snapshot.glassQuality)) {
            RiffShellSurface({ snapshot.currentTrack }, snapshot.glassQuality,
                rememberLivingGlow(snapshot.currentTrack, snapshot.homeMood?.title, rememberPausedFor(snapshot.playWhenReady), snapshot.glassQuality),
                ShellBackground.of(snapshot.shellBackground)) {
                Box(Modifier.fillMaxSize()) {
                    val position = remember { mutableStateOf(positionMs) }
                    RiffPlayerHost(snapshot, position, host::dispatch) {
                        Column(Modifier.fillMaxSize()) {
                            DesktopWorkspace(host, snapshot, position, WorkspaceLayoutCalculator.calculate(size.width.dp, size.height.dp, snapshot.inspectorTab, snapshot.sidebarWidthDp.dp),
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
        fun screen(name: String, snapshot: HostSnapshot, size: IntSize = IntSize(1440, 900), positionMs: Long = 74_000L) {
            settledFrames = 0
            files += OffscreenGallery.renderScreen(name, size, 1f, settled = { settledFrames++ >= 45 }) { Shell(host, snapshot, size, positionMs) }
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
        screen("21-Library-Narrow", at(WorkspaceRoute.Library), IntSize(960, 720))
        // Library's Albums and Artists tabs, close up: square album tiles, round artist tiles.
        for (tab in listOf("Albums", "Artists")) {
            var tabFrames = 0
            files += OffscreenGallery.renderScreen("22-Library-$tab", IntSize(1180, 760), 1f, settled = { tabFrames++ >= 30 }) {
                CompositionLocalProvider(LocalArtworkRepository provides host.artworkRepository, LocalMotionPolicy provides MotionPolicy(true, 1f)) {
                    RiffTheme(true) {
                        Box(Modifier.fillMaxSize().background(RiffColors.ink)) {
                            LibraryStage(LibraryScreenState(catalog, emptyList(), null, null, null, AccountLibraryView(), false),
                                {}, {}, modifier = Modifier.fillMaxSize(), initialTab = tab)
                        }
                    }
                }
            }
        }
        screen("05-Playlist", at(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = "review-evening")))
        // Owner, 20 November 2026: the floating liquid-glass dock over a cover, wide and collapsed to its rail.
        screen("23-Playlist-Dock", at(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = "review-evening")))
        screen("24-Playlist-Dock-Collapsed", at(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = "review-evening")).copy(sidebarWidthDp = 72f))
        screen("25-Home-Dock-Collapsed", at(WorkspaceRoute.Home).copy(sidebarWidthDp = 72f))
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
        screen("20-Playlist-Narrow", at(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = "review-evening")), IntSize(960, 720))
        // Part 2: an Automix blend half-way through its six seconds, the next song coming in on the right.
        val queue = base.queueEntries
        screen("18-Full-Player-Blend", at(WorkspaceRoute.Home).copy(playerOpen = true, currentEntryId = queue[0].queueId,
            secondaryEntryId = queue[1].queueId, secondaryPositionMs = 3_000, blendMode = com.musicglass.desktop.automix.BlendMode.Automix, blendLengthMs = 6_000),
            positionMs = tracks[0].durationMs - 3_000)
        // Part 2: a close-up of the record with the pointer over the chorus's ring, which names it.
        val shape = reviewShape(tracks[0])
        val chorus = shape.sections.first { it.name == "Chorus" }
        var hoverFrames = 0
        files += OffscreenGallery.renderScreen("19-Record-Rings", IntSize(900, 900), 1f, settled = { scene ->
            if (hoverFrames == 3) {
                val deck = DeckGeometry.of(androidx.compose.ui.geometry.Size(900f, 900f))
                val share = RiffTurntable.needleStart + (RiffTurntable.needleEnd - RiffTurntable.needleStart) * chorus.startMs / tracks[0].durationMs
                scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move,
                    deck.centre - androidx.compose.ui.geometry.Offset(deck.radius * share, 0f))
            }
            hoverFrames++ >= 20
        }) {
            CompositionLocalProvider(LocalArtworkRepository provides host.artworkRepository, LocalMotionPolicy provides MotionPolicy(true, 1f)) {
                RiffTheme(true) {
                    Box(Modifier.fillMaxSize().background(RiffTurntable.mat)) {
                        Turntable(tracks[0], null, true, false, remember { mutableStateOf(74_000L) }, {}, {}, {}, {}, {},
                            Modifier.fillMaxSize(), shape = shape)
                    }
                }
            }
        }
        return files
    }
}
