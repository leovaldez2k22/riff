package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.time.LocalDateTime
import com.musicglass.data.RecentSearchRepository
import com.musicglass.data.SqliteLibraryRepository

/**
 * Offscreen gallery for the `redesign-v2` build (`-PriffGallerySection=redesign-v2`).
 * Renders states at 1920x1080 (exact locked PNG names) plus 1280x800 (`@1280`) and 800x600 (`@800`).
 */
internal object RedesignGallery {
    var output: File = File("../artifacts/desktop/gallery/redesign-v2")

    private val sizeFull = IntSize(1920, 1080)
    private val sizeMedium = IntSize(1280, 800)
    private val sizeSmall = IntSize(800, 600)

    // Exact shell.css #ground::before palette (#271044 / #123653 / #742A69 = ambientPalettes[0]) pinned for deterministic comparison.
    private val fixedGlow: LivingGlow = readableGlow(ambientPalettes.first(), RiffOpacity.opaque)

    private fun settled(
        frames: Int = 30,
        atFrame: Int = 10,
        onFrame: ((ImageComposeScene) -> Unit)? = null,
    ): (ImageComposeScene) -> Boolean {
        var count = 0
        var acted = false
        return { scene ->
            if (!acted && onFrame != null && count >= atFrame) {
                acted = true
                onFrame(scene)
            }
            count++ >= frames
        }
    }

    private fun findByTag(scene: ImageComposeScene, tag: String): SemanticsNode? {
        fun walk(node: SemanticsNode): SemanticsNode? {
            if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
            return node.children.firstNotNullOfOrNull(::walk)
        }
        return scene.semanticsOwners.firstNotNullOfOrNull { walk(it.unmergedRootSemanticsNode) }
    }

    fun render(host: DesktopHost): List<File> {
        val previousOutput = OffscreenGallery.output
        OffscreenGallery.output = output
        output.mkdirs()
        val only = (System.getProperty("riff.gallery.only") ?: System.getenv("RIFF_GALLERY_ONLY"))
            ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
        val files = mutableListOf<File>()
        val recentsDir = Files.createTempDirectory("riff-redesign-recents").toFile()
        val recentsStore = SqliteLibraryRepository(recentsDir)
        val recentsRepo = RecentSearchRepository(recentsStore)
        try {
            RedesignFixtures.seedSearchRecentFinds(host, recentsRepo, host.accounts.token.value.scope)
            val glow = fixedGlow
            fun include(name: String): Boolean = only == null || name in only
            fun renderState(
                name: String,
                snapshot: HostSnapshot,
                positionMs: Long = 78_000L,
                scrollOffsetPx: Int = 0,
                includeResponsive: Boolean = true,
                catalog: DesktopCatalog? = null,
                downloadsExtra: DownloadsExtraState? = null,
                historyFixture: HistoryFixtureData? = null,
                collectionOverride: CollectionGalleryOverride? = null,
                seeAllOverride: SeeAllScreenState? = null,
                browseOverride: BrowseScreenState? = null,
                artistOverride: ArtistGalleryOverride? = null,
                podcastOverride: PodcastGalleryOverride? = null,
                radioOverride: RadioGalleryOverride? = null,
                playerOverride: FullPlayerGalleryOverride? = null,
                settingsOverride: SettingsGalleryOverride? = null,
                wifiSyncOverride: WifiSyncGalleryOverride? = null,
                encoreOverride: EncoreGalleryOverride? = null,
                videoOverride: VideoGalleryOverride? = null,
                onInteract: ((ImageComposeScene) -> Unit)? = null,
            ) {
                if (!include(name)) return
                files += OffscreenGallery.renderScreen(name, sizeFull, 1f, settled = settled(onFrame = onInteract), exactName = true) {
                    RiffTheme(true) {
                        CompositionLocalProvider(
                            LocalRedesignScrollOffset provides scrollOffsetPx,
                            LocalHomeGreetingHour provides 21,
                            LocalRecentSearches provides recentsRepo,
                            LocalDownloadsExtra provides downloadsExtra,
                            LocalHistoryFixture provides historyFixture,
                            LocalCollectionGalleryOverride provides collectionOverride,
                            LocalSeeAllGalleryOverride provides seeAllOverride,
                            LocalBrowseGalleryOverride provides browseOverride,
                            LocalArtistGalleryOverride provides artistOverride,
                            LocalPodcastGalleryOverride provides podcastOverride,
                            LocalRadioGalleryOverride provides radioOverride,
                            LocalFullPlayerGalleryOverride provides playerOverride,
                            LocalSettingsGalleryOverride provides settingsOverride,
                            LocalWifiSyncGalleryOverride provides wifiSyncOverride,
                            LocalEncoreGalleryOverride provides encoreOverride,
                            LocalVideoGalleryOverride provides videoOverride,
                        ) {
                            if (catalog != null) {
                                OffscreenGallery.Shell(
                                    host = host,
                                    snapshot = snapshot,
                                    size = sizeFull,
                                    position = remember { mutableStateOf(positionMs) },
                                    glow = glow,
                                    catalog = catalog,
                                )
                            } else {
                                OffscreenGallery.Shell(
                                    host = host,
                                    snapshot = snapshot,
                                    size = sizeFull,
                                    position = remember { mutableStateOf(positionMs) },
                                    glow = glow,
                                )
                            }
                        }
                    }
                }
                if (includeResponsive) {
                    for ((suffix, size) in listOf("@1280" to sizeMedium, "@800" to sizeSmall)) {
                        files += OffscreenGallery.renderScreen("$name$suffix", size, 1f, settled = settled(onFrame = onInteract), exactName = true) {
                            RiffTheme(true) {
                                CompositionLocalProvider(
                                    LocalRedesignScrollOffset provides scrollOffsetPx,
                                    LocalHomeGreetingHour provides 21,
                                    LocalRecentSearches provides recentsRepo,
                                    LocalDownloadsExtra provides downloadsExtra,
                                    LocalHistoryFixture provides historyFixture,
                                    LocalCollectionGalleryOverride provides collectionOverride,
                                    LocalSeeAllGalleryOverride provides seeAllOverride,
                                    LocalBrowseGalleryOverride provides browseOverride,
                                    LocalArtistGalleryOverride provides artistOverride,
                                    LocalPodcastGalleryOverride provides podcastOverride,
                                    LocalRadioGalleryOverride provides radioOverride,
                                    LocalFullPlayerGalleryOverride provides playerOverride,
                                    LocalSettingsGalleryOverride provides settingsOverride,
                                    LocalWifiSyncGalleryOverride provides wifiSyncOverride,
                                    LocalEncoreGalleryOverride provides encoreOverride,
                                    LocalVideoGalleryOverride provides videoOverride,
                                ) {
                                    if (catalog != null) {
                                        OffscreenGallery.Shell(
                                            host = host,
                                            snapshot = snapshot,
                                            size = size,
                                            position = remember { mutableStateOf(positionMs) },
                                            glow = glow,
                                            catalog = catalog,
                                        )
                                    } else {
                                        OffscreenGallery.Shell(
                                            host = host,
                                            snapshot = snapshot,
                                            size = size,
                                            position = remember { mutableStateOf(positionMs) },
                                            glow = glow,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // T1.7: test-only kit sheet showing every §10 building block and variant at 1920 × 1080.
            if (include("00-kit")) {
                files += OffscreenGallery.renderScreen("00-kit", sizeFull, 1f, settled = settled(10), exactName = true) {
                    RiffTheme(true) {
                        CompositionLocalProvider(
                            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                            LocalMotionPolicy provides MotionPolicy(true, 1f),
                        ) {
                            KitSheetPreview()
                        }
                    }
                }
            }

            // Track 2 (T2.1): Home states (top, scroll 770 px, mood).
            val homeTop = RedesignFixtures.homeSnapshot(host)
            renderState("01-home-top", homeTop)
            renderState("01-home-scroll", homeTop, scrollOffsetPx = 770, includeResponsive = false)
            renderState("01-home-mood", RedesignFixtures.homeMoodSnapshot(host))

            // Track 3 (T3.1–T3.4): Search landing, typing, results, and charts shelf states.
            val searchEmpty = RedesignFixtures.searchEmptySnapshot(host)
            renderState("02-search-empty", searchEmpty)
            renderState("02-search-typing", RedesignFixtures.searchTypingSnapshot(host), includeResponsive = false)
            renderState("02-search-results", RedesignFixtures.searchResultsSnapshot(host))
            renderState("02-search-charts", searchEmpty, scrollOffsetPx = 660, includeResponsive = false)

            // Track 3 (T3.5): Charts page (`11-charts-top`, `11-charts-scroll`, `11-charts-country`).
            val chartsSnap = RedesignFixtures.chartsSnapshot(host)
            renderState(
                "11-charts-top",
                chartsSnap,
                onInteract = { scene ->
                    findByTag(scene, "charts_row:4")?.let { node ->
                        if (node.boundsInRoot.width > 0f && node.boundsInRoot.left > 140f) {
                            scene.sendPointerEvent(PointerEventType.Move, node.boundsInRoot.center)
                        }
                    }
                },
            )
            renderState("11-charts-scroll", chartsSnap, scrollOffsetPx = 802, includeResponsive = false)
            renderState(
                "11-charts-country",
                chartsSnap,
                includeResponsive = false,
                onInteract = { scene ->
                    findByTag(scene, "charts_row:4")?.let { node ->
                        scene.sendPointerEvent(PointerEventType.Move, node.boundsInRoot.center)
                    }
                    findByTag(scene, "charts_country_pill")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                },
            )

            // Track 4 (T4.1): Library (`05-library-field`, `playlists`, `podcasts`, `artists`, `list`).
            fun clickByLabel(scene: ImageComposeScene, label: String) {
                fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
                val target = scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }.firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == label } ||
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                }
                target?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            }
            val (libSnap, libCatalog) = RedesignFixtures.libraryFixture(host)
            renderState("05-library-field", libSnap, catalog = libCatalog)
            renderState(
                "05-library-playlists",
                libSnap,
                includeResponsive = false,
                catalog = libCatalog,
                onInteract = { scene -> clickByLabel(scene, "Playlists") },
            )
            renderState(
                "05-library-podcasts",
                libSnap,
                includeResponsive = false,
                catalog = libCatalog,
                onInteract = { scene -> clickByLabel(scene, "Podcasts") },
            )
            renderState(
                "05-library-artists",
                libSnap,
                includeResponsive = false,
                catalog = libCatalog,
                onInteract = { scene -> clickByLabel(scene, "Artists") },
            )
            renderState(
                "05-library-list",
                libSnap,
                catalog = libCatalog,
                onInteract = { scene ->
                    clickByLabel(scene, "Playlists")
                    findByTag(scene, "library_view_list")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                },
            )

            // Track 4 (T4.2): On this PC (`14-this-pc-songs`, `albums`, `menu`, `empty`).
            val (pcSnap, pcCatalog) = RedesignFixtures.thisPcFixture(host)
            val (pcEmptySnap, pcEmptyCatalog) = RedesignFixtures.thisPcEmptyFixture(host)
            renderState(
                "14-this-pc-songs",
                pcSnap,
                catalog = pcCatalog,
                onInteract = { scene ->
                    findByTag(scene, "this_pc_row:3")?.let { node ->
                        if (node.boundsInRoot.width > 0f && node.boundsInRoot.left > 140f) {
                            scene.sendPointerEvent(PointerEventType.Move, node.boundsInRoot.center)
                        }
                    }
                },
            )
            renderState(
                "14-this-pc-albums",
                pcSnap,
                includeResponsive = false,
                catalog = pcCatalog,
                onInteract = { scene ->
                    findByTag(scene, "this_pc_pill:Albums")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                },
            )
            renderState(
                "14-this-pc-menu",
                pcSnap,
                includeResponsive = false,
                catalog = pcCatalog,
                onInteract = { scene ->
                    findByTag(scene, "this_pc_row_more:7")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                },
            )
            renderState("14-this-pc-empty", pcEmptySnap, catalog = pcEmptyCatalog)

            // Track 4 (T4.3): Downloads (`13-downloads-songs`, `albums`, `menu`, `undo`, `empty`).
            val (dlSnap, dlExtra) = RedesignFixtures.downloadsFixture(host)
            val (dlUndoSnap, dlUndoExtra) = RedesignFixtures.downloadsFixture(host, undoSlowLane = true)
            val (dlEmptySnap, dlEmptyExtra) = RedesignFixtures.downloadsEmptyFixture(host)
            renderState("13-downloads-songs", dlSnap, downloadsExtra = dlExtra)
            renderState(
                "13-downloads-albums",
                dlSnap,
                includeResponsive = false,
                downloadsExtra = dlExtra,
                onInteract = { scene ->
                    findByTag(scene, "downloads_pill:Albums")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                },
            )
            renderState(
                "13-downloads-menu",
                dlSnap,
                includeResponsive = false,
                downloadsExtra = dlExtra,
                onInteract = { scene ->
                    findByTag(scene, "downloads_row_more:3")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                },
            )
            renderState("13-downloads-undo", dlUndoSnap, includeResponsive = false, downloadsExtra = dlUndoExtra)
            renderState("13-downloads-empty", dlEmptySnap, downloadsExtra = dlEmptyExtra)

            // Track 4 (T4.4): History (`15-history-list`, `pc`, `search`, `clear`).
            val (histListSnap, histListFix) = RedesignFixtures.historyFixture(host)
            val (histPcSnap, histPcFix) = RedesignFixtures.historyFixture(host, tab = HistoryScopeTab.OnThisPc)
            val (histSearchSnap, histSearchFix) = RedesignFixtures.historyFixture(host, query = "lantern")
            val (histClearSnap, histClearFix) = RedesignFixtures.historyFixture(host, clearOpen = true)
            renderState("15-history-list", histListSnap, historyFixture = histListFix)
            renderState("15-history-pc", histPcSnap, includeResponsive = false, historyFixture = histPcFix)
            renderState("15-history-search", histSearchSnap, includeResponsive = false, historyFixture = histSearchFix)
            renderState("15-history-clear", histClearSnap, includeResponsive = false, historyFixture = histClearFix)

            // Track 5 (T5.1): Album (`06-album-top`, `06-album-scroll`, `06-album-menu`).
            val (albSnap, albCatalog, albOverride) = RedesignFixtures.albumFixture(host)
            val (albMenuSnap, albMenuCatalog, albMenuOverride) = RedesignFixtures.albumFixture(host, hoveredRowIndex = 4)
            renderState("06-album-top", albSnap, catalog = albCatalog, collectionOverride = albOverride)
            renderState(
                "06-album-scroll",
                albSnap,
                scrollOffsetPx = 600,
                includeResponsive = false,
                catalog = albCatalog,
                collectionOverride = albOverride,
            )
            renderState(
                "06-album-menu",
                albMenuSnap,
                includeResponsive = false,
                catalog = albMenuCatalog,
                collectionOverride = albMenuOverride,
                onInteract = { scene ->
                    findByTag(scene, "collection_row_more:4")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                },
            )

            // Track 5 (T5.2): Playlist (`07-playlist-top`, `07-playlist-sort`, `07-playlist-menu`).
            val (plSnap, plCatalog, plOverride) = RedesignFixtures.playlistFixture(host)
            renderState("07-playlist-top", plSnap, catalog = plCatalog, collectionOverride = plOverride)
            renderState(
                "07-playlist-sort",
                plSnap,
                includeResponsive = false,
                catalog = plCatalog,
                collectionOverride = plOverride,
                onInteract = { scene ->
                    findByTag(scene, "collection_sort")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                },
            )
            renderState(
                "07-playlist-menu",
                plSnap,
                includeResponsive = false,
                catalog = plCatalog,
                collectionOverride = plOverride,
                onInteract = { scene ->
                    findByTag(scene, "collection_cover_more")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
                },
            )

            // Track 5 (T5.3): See all (`18-see-all-albums`, `songs`, `videos`, `artist`).
            val (saAlbSnap, saAlbState) = RedesignFixtures.seeAllAlbumsFixture(host)
            val (saSongSnap, saSongState) = RedesignFixtures.seeAllSongsFixture(host)
            val (saVidSnap, saVidState) = RedesignFixtures.seeAllVideosFixture(host)
            val (saArtSnap, saArtState) = RedesignFixtures.seeAllArtistFixture(host)
            renderState("18-see-all-albums", saAlbSnap, seeAllOverride = saAlbState)
            renderState("18-see-all-songs", saSongSnap, seeAllOverride = saSongState)
            renderState("18-see-all-videos", saVidSnap, includeResponsive = false, seeAllOverride = saVidState)
            renderState("18-see-all-artist", saArtSnap, includeResponsive = false, seeAllOverride = saArtState)

            // Track 5 (T5.4): Mood and genre (`17-mood-mood`, `17-mood-scroll`, `17-mood-genre`).
            val (moodSnap, moodState) = RedesignFixtures.browseMoodFixture(host)
            val (genreSnap, genreState) = RedesignFixtures.browseGenreFixture(host)
            renderState("17-mood-mood", moodSnap, browseOverride = moodState)
            renderState("17-mood-scroll", moodSnap, scrollOffsetPx = 982, includeResponsive = false, browseOverride = moodState)
            renderState("17-mood-genre", genreSnap, browseOverride = genreState)

            // Track 6 (T6.1): Artist (`08-artist-top`, `08-artist-turned`, `08-artist-scroll`).
            val (artTopSnap, artTopOverride) = RedesignFixtures.artistFixture(host, turned = false)
            val (artTurnedSnap, artTurnedOverride) = RedesignFixtures.artistFixture(host, turned = true)
            renderState("08-artist-top", artTopSnap, artistOverride = artTopOverride)
            renderState("08-artist-turned", artTurnedSnap, includeResponsive = false, artistOverride = artTurnedOverride)
            renderState("08-artist-scroll", artTopSnap, scrollOffsetPx = 860, includeResponsive = false, artistOverride = artTopOverride)

            // Track 7 (T7.1): Podcasts (`03-podcasts-top`, `03-podcasts-scroll`, `03-podcasts-show`).
            val (podSnap, podOverride) = RedesignFixtures.podcastFixture(host)
            val (podShowSnap, podShowOverride) = RedesignFixtures.podcastShowFixture(host)
            renderState("03-podcasts-top", podSnap, podcastOverride = podOverride)
            renderState("03-podcasts-scroll", podSnap, scrollOffsetPx = 860, includeResponsive = false, podcastOverride = podOverride)
            renderState("03-podcasts-show", podShowSnap, podcastOverride = podShowOverride)

            // Track 7 (T7.2): Radio (`04-radio-building`, `04-radio-scroll`, `04-radio-room`).
            val (radSnap, radOverride) = RedesignFixtures.radioBuildingFixture(host)
            val (radRoomSnap, radRoomOverride) = RedesignFixtures.radioRoomFixture(host)
            renderState("04-radio-building", radSnap, radioOverride = radOverride)
            renderState("04-radio-scroll", radSnap, scrollOffsetPx = 640, includeResponsive = false, radioOverride = radOverride)
            renderState("04-radio-room", radRoomSnap, radioOverride = radRoomOverride)

            // Track 8 (T8.1): Full player (`10-player-player`, `10-player-menu`).
            val (fpSnap, fpOverride) = RedesignFixtures.fullPlayerFixture(host)
            val (fpMenuSnap, fpMenuOverride) = RedesignFixtures.fullPlayerFixture(host, menuOpen = true, toolsSubmenuOpen = true)
            renderState("10-player-player", fpSnap, positionMs = 105_000L, playerOverride = fpOverride)
            renderState("10-player-menu", fpMenuSnap, positionMs = 105_000L, includeResponsive = false, playerOverride = fpMenuOverride)

            // Track 8 (T8.2): Full player lyrics & queue (`10-player-lyrics`, `10-player-queue`).
            val (fpLyricsSnap, fpLyricsOverride) = RedesignFixtures.fullPlayerLyricsFixture(host)
            val (fpQueueSnap, fpQueueOverride) = RedesignFixtures.fullPlayerQueueFixture(host)
            renderState("10-player-lyrics", fpLyricsSnap, positionMs = 105_000L, playerOverride = fpLyricsOverride)
            renderState("10-player-queue", fpQueueSnap, positionMs = 105_000L, playerOverride = fpQueueOverride)

            // Track 8 (T8.3): Wi-Fi sync in the full player (`10-player-phone*`, `devices`, `handoff`).
            val (fpPhoneSnap, fpPhoneOverride) = RedesignFixtures.fullPlayerPhoneFixture(host)
            val (fpPhoneQueueSnap, fpPhoneQueueOverride) = RedesignFixtures.fullPlayerPhoneQueueFixture(host)
            val (fpDevicesSnap, fpDevicesOverride) = RedesignFixtures.fullPlayerDevicesFixture(host)
            val (fpHandoffSnap, fpHandoffOverride) = RedesignFixtures.fullPlayerHandoffFixture(host)
            val (fpPhoneLyricsSnap, fpPhoneLyricsOverride) = RedesignFixtures.fullPlayerPhoneLyricsFixture(host)
            renderState("10-player-phone", fpPhoneSnap, positionMs = 141_000L, playerOverride = fpPhoneOverride)
            renderState("10-player-phone-queue", fpPhoneQueueSnap, positionMs = 141_000L, includeResponsive = false, playerOverride = fpPhoneQueueOverride)
            renderState("10-player-devices", fpDevicesSnap, positionMs = 105_000L, includeResponsive = false, playerOverride = fpDevicesOverride)
            renderState("10-player-handoff", fpHandoffSnap, positionMs = 105_000L, includeResponsive = false, playerOverride = fpHandoffOverride)
            renderState("10-player-phone-lyrics", fpPhoneLyricsSnap, positionMs = 105_000L, includeResponsive = false, playerOverride = fpPhoneLyricsOverride)

            // Track 9 (T9.1): Settings (`09-settings-sound`, `09-settings-playback`, `09-settings-search`).
            val (setSoundSnap, setSoundOverride) = RedesignFixtures.settingsFixture(host, SettingsTile.Sound)
            val (setPlaybackSnap, setPlaybackOverride) = RedesignFixtures.settingsFixture(host, SettingsTile.Playback)
            val (setSearchSnap, setSearchOverride) = RedesignFixtures.settingsFixture(host, SettingsTile.Playback, initialQuery = "silence")
            renderState("09-settings-sound", setSoundSnap, settingsOverride = setSoundOverride)
            renderState("09-settings-playback", setPlaybackSnap, includeResponsive = false, settingsOverride = setPlaybackOverride)
            renderState("09-settings-search", setSearchSnap, includeResponsive = false, settingsOverride = setSearchOverride)

            // Track 9 (T9.2): Wi-Fi sync (`19-wifi-sync-page`, `pair`, `sheet`, `remote`).
            val (wsPageSnap, wsPageOverride) = RedesignFixtures.wifiSyncFixture(host)
            val (wsPairSnap, wsPairOverride) = RedesignFixtures.wifiSyncFixture(host, pairOpen = true)
            val (wsSheetSnap, wsSheetOverride) = RedesignFixtures.wifiSyncFixture(host, sheetOpen = true)
            val (wsRemoteSnap, wsRemoteOverride) = RedesignFixtures.wifiSyncFixture(host, remoteControl = true)
            renderState("19-wifi-sync-page", wsPageSnap, wifiSyncOverride = wsPageOverride)
            renderState("19-wifi-sync-pair", wsPairSnap, includeResponsive = false, wifiSyncOverride = wsPairOverride)
            renderState("19-wifi-sync-sheet", wsSheetSnap, includeResponsive = false, wifiSyncOverride = wsSheetOverride)
            renderState("19-wifi-sync-remote", wsRemoteSnap, positionMs = 93_000L, includeResponsive = false, wifiSyncOverride = wsRemoteOverride)

            // Track 10 (T10.1): Encore (`12-encore-top`, `close`, `middle`, `facts`, `list`, `end`).
            val (encTopSnap, encTopOverride) = RedesignFixtures.encoreFixture(host, EncoreGalleryBand.Top)
            val (encCloseSnap, encCloseOverride) = RedesignFixtures.encoreFixture(host, EncoreGalleryBand.Top, closeOpen = true)
            val (encMidSnap, encMidOverride) = RedesignFixtures.encoreFixture(host, EncoreGalleryBand.Middle)
            val (encFactsSnap, encFactsOverride) = RedesignFixtures.encoreFixture(host, EncoreGalleryBand.Facts)
            val (encListSnap, encListOverride) = RedesignFixtures.encoreFixture(host, EncoreGalleryBand.List)
            val (encEndSnap, encEndOverride) = RedesignFixtures.encoreFixture(host, EncoreGalleryBand.End)
            renderState("12-encore-top", encTopSnap, encoreOverride = encTopOverride)
            renderState("12-encore-close", encCloseSnap, includeResponsive = false, encoreOverride = encCloseOverride)
            renderState("12-encore-middle", encMidSnap, includeResponsive = false, encoreOverride = encMidOverride)
            renderState("12-encore-facts", encFactsSnap, includeResponsive = false, encoreOverride = encFactsOverride)
            renderState("12-encore-list", encListSnap, includeResponsive = false, encoreOverride = encListOverride)
            renderState("12-encore-end", encEndSnap, includeResponsive = false, encoreOverride = encEndOverride)

            // Track 11 (T11.1): Video player (`16-video-watch`, `lyrics`, `theater`, `clean`, `settings`).
            val (vidWatchSnap, vidWatchOverride) = RedesignFixtures.videoPlayerFixture(host, VideoPlayerMode.Watch, VideoSideTab.UpNext)
            val (vidLyricsSnap, vidLyricsOverride) = RedesignFixtures.videoPlayerFixture(host, VideoPlayerMode.Watch, VideoSideTab.Lyrics)
            val (vidTheaterSnap, vidTheaterOverride) = RedesignFixtures.videoPlayerFixture(host, VideoPlayerMode.Theater, showStoryboardPreview = true)
            val (vidCleanSnap, vidCleanOverride) = RedesignFixtures.videoPlayerFixture(host, VideoPlayerMode.Theater, cleanMode = true)
            val (vidSettingsSnap, vidSettingsOverride) = RedesignFixtures.videoPlayerFixture(host, VideoPlayerMode.Theater, settingsOpen = true)
            renderState("16-video-watch", vidWatchSnap, positionMs = 121_000L, videoOverride = vidWatchOverride)
            renderState("16-video-lyrics", vidLyricsSnap, positionMs = 121_000L, includeResponsive = false, videoOverride = vidLyricsOverride)
            renderState("16-video-theater", vidTheaterSnap, positionMs = 121_000L, includeResponsive = false, videoOverride = vidTheaterOverride)
            renderState("16-video-clean", vidCleanSnap, positionMs = 121_000L, includeResponsive = false, videoOverride = vidCleanOverride)
            renderState("16-video-settings", vidSettingsSnap, positionMs = 121_000L, includeResponsive = false, videoOverride = vidSettingsOverride)
        } finally {
            runCatching { recentsStore.close() }
            runCatching { recentsDir.deleteRecursively() }
            OffscreenGallery.output = previousOutput
        }
        return files
    }

    @Composable
    private fun KitSheetPreview() {
        val sampleCover: @Composable (Color, Color) -> Unit = { a, b ->
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(a, b))))
        }
        PageGround(PageGroundSpec.DarkGlow, Modifier.fillMaxSize(), drawDarkGlow = true) {
            BackButton(onClick = {})
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = RiffRedesignShell.contentLeft, end = RiffRedesignShell.edge),
            ) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    PageTitleRow(
                        title = "Kit sheet",
                        account = AccountState.SignedIn(AccountProfile("Nova")),
                        accountName = "Nova",
                    ) {
                        RoundPillButton(label = "Play all", icon = RiffIcons.Play, onClick = {})
                        RoundPillButton(label = "Play", icon = RiffIcons.Play, variant = RoundPillVariant.White, onClick = {})
                        RoundPillButton(label = "Listen", icon = RiffIcons.Play, variant = RoundPillVariant.Pink, onClick = {})
                        RoundIconButton(icon = RiffIcons.Shuffle, label = "Shuffle", onClick = {})
                        SortChip(label = "Recently added", onClick = {})
                    }

                    KindPills(
                        options = listOf(
                            KindPillOption("all", "All", 42),
                            KindPillOption("songs", "Songs", 18),
                            KindPillOption("albums", "Albums", 12),
                            KindPillOption("artists", "Artists", 7),
                            KindPillOption("playlists", "Playlists", 5),
                        ),
                        selectedId = "all",
                        onSelect = {},
                        trailing = {
                            RoundPillButton(label = "Lyrics in downloads", icon = RiffIcons.Lyrics, onClick = {})
                        },
                    )

                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        // Left column: Song rows, Cover cards, Dividers
                        Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ShelfHeading(title = "Songs & variants", seeAllLabel = "See all", onSeeAll = {})
                            SongRow(
                                title = "Harbour Lights",
                                subtitle = "Kito Mae · Playing",
                                duration = "3:42",
                                playing = true,
                                cover = { sampleCover(Color(0xFF742A69), Color(0xFF123653)) },
                                onClick = {},
                                onMenu = {},
                            )
                            SongRow(
                                title = "Paper Lanterns",
                                subtitle = "Odessa Vale",
                                variant = SongRowVariant.AlbumTrack,
                                trackNumber = 2,
                                duration = "4:15",
                                onClick = {},
                                onMenu = {},
                            )
                            SongRow(
                                title = "Night Ferry",
                                subtitle = "Glass Harbour",
                                variant = SongRowVariant.Playlist,
                                albumColumn = "Lantern Season",
                                addedColumn = "2 days ago",
                                duration = "5:08",
                                cover = { sampleCover(Color(0xFF1E5552), Color(0xFF10204C)) },
                                onClick = {},
                                onMenu = {},
                            )
                            SongRow(
                                title = "Local Tape (FLAC)",
                                subtitle = "On this PC",
                                variant = SongRowVariant.Compact,
                                duration = "2:54",
                                cover = { sampleCover(Color(0xFF653E17), Color(0xFF280D25)) },
                                onClick = {},
                                onMenu = {},
                            )
                            DayDivider(dayLabel = "Today", meta = "8 plays", onPlayDay = {})
                            YearDivider(year = "2026")
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                CoverCard(
                                    title = "Lantern Season",
                                    subtitle = "Album · 2026",
                                    width = 160.dp,
                                    onClick = {},
                                    onPlay = {},
                                    forcedHover = true,
                                ) { sampleCover(Color(0xFF823432), Color(0xFF280D25)) }
                                CoverCard(
                                    title = "Odessa Vale",
                                    subtitle = "Artist",
                                    width = 160.dp,
                                    round = true,
                                    onClick = {},
                                ) { sampleCover(Color(0xFF395669), Color(0xFF1B1931)) }
                                Box(Modifier.width(240.dp).height(210.dp)) {
                                    CollectionPicture(
                                        pageColor = RiffPageColour.downloadsTeal,
                                        gridColumns = 2,
                                        tiles = listOf(
                                            { sampleCover(Color(0xFF742A69), Color(0xFF271044)) },
                                            { sampleCover(Color(0xFF185B59), Color(0xFF092F43)) },
                                            { sampleCover(Color(0xFF823721), Color(0xFF280814)) },
                                            { sampleCover(Color(0xFF322D72), Color(0xFF101E69)) },
                                        ),
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }

                        // Middle column: Settings tiles, GlassCard, CollectionHeader
                        Column(Modifier.weight(0.95f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            GlassCard {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SwitchTile(
                                        title = "Automix",
                                        help = "Smooth transitions between tracks.",
                                        checked = true,
                                        onCheckedChange = {},
                                        icon = RiffIcons.GraphicEq,
                                        highlightWhenOn = true,
                                    )
                                    LinkTile(
                                        title = "Output device",
                                        help = "Windows audio endpoint.",
                                        value = "Speakers",
                                        onClick = {},
                                        icon = RiffIcons.Headphones,
                                    )
                                    SliderTile(
                                        title = "Crossfade",
                                        valueLabel = "4 s",
                                        fraction = 0.4f,
                                        onFractionChange = {},
                                        icon = RiffIcons.Timer,
                                    )
                                }
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .background(pageTone(Color(0xFF541969)))
                                    .padding(16.dp),
                            ) {
                                CollectionHeader(
                                    title = "Lantern Season",
                                    artist = "Glass Harbour",
                                    metaLines = listOf("Album · 2026 · 12 songs · 44 min"),
                                    pageColor = pageTone(Color(0xFF541969)),
                                    onPlay = {},
                                    onShuffle = {},
                                    onTrailing = {},
                                )
                            }
                            UndoToast(message = "Removed from downloads", undoLabel = "Undo", onUndo = {}, onDismiss = {})
                        }

                        // Right column: PopOutMenu, FrostedDialog, AzRail
                        Column(Modifier.width(540.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            PopOutMenuPanel(
                                entries = listOf(
                                    PopOutMenuEntry.Action("Play next", icon = RiffIcons.Queue),
                                    PopOutMenuEntry.Action("Recently added", selected = true),
                                    PopOutMenuEntry.Action("Quality", icon = RiffIcons.Settings, value = "Auto", hasSubmenu = true),
                                    PopOutMenuEntry.Action("By date added", subtitle = "No dates on this playlist", enabled = false),
                                    PopOutMenuEntry.Divider,
                                    PopOutMenuEntry.Action("Remove download", icon = RiffIcons.Close, destructive = true),
                                ),
                            )
                            FrostedDialogPanel(
                                title = "Clear listening history?",
                                body = "Remove plays saved on this PC. Your YouTube Music history stays untouched.",
                                confirmLabel = "Clear",
                                onConfirm = {},
                                onDismiss = {},
                                destructive = true,
                            )
                        }
                    }
                }
            }
            AzRail(
                activeLetter = "G",
                availableLetters = setOf("#", "A", "B", "G", "K", "L", "M", "O", "P", "S"),
                onSelect = {},
                modifier = Modifier.align(Alignment.CenterEnd),
            )
            PageEdgeFades(scrolled = false, showBottomFade = true)
        }
    }
}
