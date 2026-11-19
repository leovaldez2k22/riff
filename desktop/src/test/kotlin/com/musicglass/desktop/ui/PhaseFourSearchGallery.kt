@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Recovery R4.12 (vision 2.2): search's images. The drop-down while typing "dua" with a highlighted suggestion, the
 * empty box showing past searches, the results page, and M52's unfold. Offscreen; no window, no provider.
 */
internal object PhaseFourSearchGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val top = ProviderHomeCard("Levitating", "Dua Lipa", null, videoId = "gal-drop-1", kind = CatalogKind.Song)
    private val suggestions = SearchSuggestions(listOf("dua lipa levitating", "dua lipa don't start now",
        "dua saleh", "dua lipa live"), listOf(top))
    private val history = listOf("dua old", "cinnamon girl", "blue in green", "vienna")

    private val resultsTop = ProviderHomeCard("Levitating", "Dua Lipa", null, videoId = "gal-dua-1",
        kind = CatalogKind.Song, durationMs = 203_000)
    private val resultSongs = listOf(
        resultsTop,
        ProviderHomeCard("Don't Start Now", "Dua Lipa", null, videoId = "gal-dua-2", kind = CatalogKind.Song,
            durationMs = 183_000),
        ProviderHomeCard("Houdini", "Dua Lipa", null, videoId = "gal-dua-3", kind = CatalogKind.Song,
            durationMs = 185_000),
        ProviderHomeCard("Training Season", "Dua Lipa", null, videoId = "gal-dua-4", kind = CatalogKind.Song,
            durationMs = 209_000),
        ProviderHomeCard("One Kiss", "Calvin Harris, Dua Lipa", null, videoId = "gal-dua-5", kind = CatalogKind.Song,
            durationMs = 214_000))
    private val album = ProviderHomeCard("Future Nostalgia", "Dua Lipa", null, browseId = "VL-future-gallery",
        kind = CatalogKind.Album)
    private val artist = ProviderHomeCard("Dua Lipa", "Artist", null, browseId = "UC-dua-gallery", kind = CatalogKind.Artist)
    private val playlist = ProviderHomeCard("Dua Lipa Radio", "Playlist", null, browseId = "VL-dua-radio",
        kind = CatalogKind.Playlist)

    private fun waitAction(frames: Int, action: (ImageComposeScene) -> Unit): (ImageComposeScene) -> Boolean {
        var count = 0
        var done = false
        return { scene ->
            if (count++ >= frames && !done) { action(scene); done = true }
            count >= frames + 1
        }
    }

    @Composable
    private fun SearchInputDemo(query: String, historyRows: List<String>, focus: FocusRequester,
        cover: Int = 0xFF151823.toInt(), hour: Int = 21) {
        CompositionLocalProvider(LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                val glow = remember {
                    glowFor(LocalDateTime.of(2026, 11, 16, hour, 30), null, null, Duration.ZERO, GlassQuality.Full)
                }
                RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = IntArray(36) { cover }) },
                    GlassQuality.Full, remember { mutableStateOf(glow) }) {
                    Box(Modifier.fillMaxSize()) {
                        SearchInput(modifier=Modifier.width(680.dp).padding(20.dp),
                            searchQuery = query, onSearchQuery = {}, onSubmitSearch = {}, searchFocus = focus,
                            searchSuggestions = suggestions, searchTopResult = top, recentSearches = historyRows)
                    }
                    LaunchedEffect(focus) { focus.requestFocus() }
                }
            }
        }
    }

    fun render(): List<File> {
        val files = mutableListOf<File>()
        val size = IntSize(1000, 720)
        for ((name, cover) in listOf("Dark" to 0xFF151823.toInt(), "White" to 0xFFFFFFFF.toInt())) {
            val focus = FocusRequester()
            files += OffscreenGallery.renderScreen("12-search/Search-DropDown-$name", size, 1f,
                settled = waitAction(12) { scene ->
                    scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyDown))
                    scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyUp))
                    scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyDown))
                    scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyUp))
                }) { SearchInputDemo("dua", history, focus, cover, if (name == "White") 13 else 21) }
        }
        val historyFocus = FocusRequester()
        files += OffscreenGallery.renderScreen("12-search/Search-History", size, 1f,
            settled = waitAction(12) { scene ->
                scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(Key.DirectionDown, KeyEventType.KeyUp))
            }) { SearchInputDemo("", history, historyFocus) }
        files += OffscreenGallery.renderScreen("12-search/Search-Results", IntSize(1440, 1200), 1f,
            settled = waitAction(12) { scene ->
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(Key.Enter, KeyEventType.KeyUp))
            }) {
            CompositionLocalProvider(LocalArtworkRepository provides null,
                LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                RiffTheme(true) {
                    val glow = remember {
                        glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Full)
                    }
                    RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = IntArray(36) { 0xFF151823.toInt() }) },
                        GlassQuality.Full, remember { mutableStateOf(glow) }) {
                        val state = SearchScreenState("dua", DesktopCatalog(emptyList(), emptyList(), emptyList()),
                            SearchSuggestions(), history, null, resultsTop, resultSongs + listOf(album, artist, playlist))
                        SearchPage(state, {})
                    }
                }
            }
        }
        files += PhaseFourGallery.renderMotionStrip("M52-dropdown", IntSize(760, 560), durationMs = 900,
            folder = "12-search") { trigger -> M52Demo(trigger) }
        return files
    }

    /** M52: the panel unfolding from the box's bottom edge, its rows rising in behind. */
    @Composable
    private fun M52Demo(trigger: Boolean) {
        CompositionLocalProvider(LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(false) {
                val glow = remember {
                    glowFor(LocalDateTime.of(2026, 11, 16, 21, 30), null, null, Duration.ZERO, GlassQuality.Full)
                }
                RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = IntArray(36) { 0xFF151823.toInt() }) },
                    GlassQuality.Full, remember { mutableStateOf(glow) }) {
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.width(300.dp).fillMaxHeight().padding(RiffSpace.screenEdge)) {
                            RiffText("Search", color = RiffColors.muted)
                        }
                        SearchDropDown(expanded = trigger, anchor = Rect(20f, 20f, 300f, 64f),
                            rows = searchRows("dua", suggestions, top, history), highlight = 1, query = "dua",
                            onDismiss = {}, onActivate = {}, onPlay = {}, onFill = {}, onRemoveHistory = {})
                    }
                }
            }
        }
    }
}
