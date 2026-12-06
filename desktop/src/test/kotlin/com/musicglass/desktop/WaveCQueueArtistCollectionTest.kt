@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave C verification for the 0.50.0 master plan: T6.1 queue time/progressive rows and unequal-height drags, T6.2 the
 * artist page's play bars and Record Shelf, T6.3 the "See all" Drift/Posters screen, and T6.4 collection play counts.
 * Offscreen; no window, provider, audio or network.
 */
class WaveCQueueArtistCollectionTest {
    private val base = FixtureTracks.all.first()
    private fun entry(id: String, ms: Long = 180_000, automatic: Boolean = false, live: Boolean = false) =
        QueueEntry(id, base.copy(id = "youtube:$id", title = "Track $id", artist = "Artist $id", durationMs = ms, isLive = live), automatic)

    private class Rig(val scene: ImageComposeScene) {
        private var frame = 0L
        suspend fun settle(frames: Int = 24) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667L).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun tagged(tag: String) = nodes().filter { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun described(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d.toString() == label }
        }
        fun text(label: String) = nodes().filter {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    // ---------------------------------------------------------------- T6.1 Queue

    @Test
    fun queueStartTimesFollowThePlaybackSpeedAndHideWhenNothingIsHonest() {
        val after = listOf(entry("a", 100_000), entry("b", 200_000))
        val normal = queueStartTimes(after, endsAt = 1_000_000, speed = 1f)
        assertEquals(listOf(1_000_000L, 1_100_000L), normal)
        assertEquals(listOf(1_000_000L, 1_050_000L), queueStartTimes(after, 1_000_000, 2f))
        assertEquals(listOf(1_000_000L, 1_200_000L), queueStartTimes(after, 1_000_000, .5f))
        // A song with no length makes every later time unknown; nothing is guessed.
        assertEquals(listOf(1_000_000L, 1_100_000L, 1_300_000L, null),
            queueStartTimes(after + entry("c", 0) + entry("d", 90_000), 1_000_000, 1f))

        // Paused, repeat-one and an unknown duration each mean no wall-clock window at all.
        assertNull(queuePlaybackEndsAt(isPlaying = false, repeatOne = false, durationMs = 200_000, positionMs = 0,
            nowMs = 5_000, speed = 1f))
        assertNull(queuePlaybackEndsAt(isPlaying = true, repeatOne = true, durationMs = 200_000, positionMs = 0,
            nowMs = 5_000, speed = 1f))
        assertNull(queuePlaybackEndsAt(isPlaying = true, repeatOne = false, durationMs = 0, positionMs = 0,
            nowMs = 5_000, speed = 1f))
        assertEquals(80_000L, queuePlaybackEndsAt(true, false, 200_000, 50_000, 5_000, 2f))

        // The queue's end needs every length known, nothing repeating and autoplay adding nothing.
        assertEquals(1_300_000L, queueEndsAt(after, 1_000_000, 1f, repeats = false))
        assertNull(queueEndsAt(after, 1_000_000, 1f, repeats = true))
        assertNull(queueEndsAt(after + entry("auto", 100_000, automatic = true), 1_000_000, 1f, false))
        assertNull(queueEndsAt(listOf(entry("x", 0)), 1_000_000, 1f, false))
        assertEquals("in 2 min", queueInLabel(nowMs = 1_000_000, startMs = 1_100_000))
        assertNull(queueInLabel(null, 1_000_000))
    }

    @Test
    fun progressiveRowsAndUnequalHeightsPickTheRecordUnderThePointer() {
        assertEquals(156, queueCoverDp(0))
        assertEquals(112, queueCoverDp(1))
        assertEquals(88, queueCoverDp(2))
        assertEquals(72, queueCoverDp(3))
        assertEquals(60, queueCoverDp(9))
        assertEquals(3, queueRowAway(queueIndex = 8, currentIndex = 5))

        val rows = listOf(
            QueueRowPlace("a", 0, 120),
            QueueRowPlace("b", 120, 80),
            QueueRowPlace("c", 200, 56),
        )
        assertEquals("a", queueDropTargetAtViewportY("x", 10f, rows))
        assertEquals("b", queueDropTargetAtViewportY("x", 120f, rows))
        assertEquals("b", queueDropTargetAtViewportY("x", 199f, rows))
        assertEquals("c", queueDropTargetAtViewportY("x", 201f, rows))
        assertEquals("a", queueDropTargetAtViewportY("x", -100f, rows), "above the top: the nearest row")
        assertEquals("c", queueDropTargetAtViewportY("x", 900f, rows), "below the bottom: the nearest row")
        assertNull(queueDropTargetAtViewportY("a", 40f, rows), "a row over itself is not a move")
        assertEquals("c", queueDropTarget("b", 90f, rows), "the dragged row's own height moves its centre")
    }

    @Test
    fun autoplayHeadingSitsBeforeTheFirstSongAutoplayAdded() {
        val rows = listOf(entry("mine1"), entry("mine2"), entry("auto1", automatic = true), entry("auto2", automatic = true))
        assertEquals(2, queueAutoplayAt(rows))
        assertEquals(2, queueAutoplayAt(rows, held = 2, heldStays = true))
        assertEquals(3, queueAutoplayAt(rows, held = 2, heldStays = false), "moved below its neighbour, the heading follows")
        assertNull(queueAutoplayAt(listOf(entry("mine1"), entry("mine2"))))
    }

    @Test
    fun aThousandRowQueueComposesWithoutGivingUpItsList() = withOffscreenUi { ui ->
        val entries = (0 until 1_000).map { entry(it.toString()) }
        val scene = ImageComposeScene(600, 700, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    QueueView(currentTrack = entries.first().song, queueEntries = entries, queueRevision = 1,
                        currentEntryId = entries.first().queueId, lastRemovedItem = null,
                        position = remember { mutableStateOf(0L) },
                        onPlayQueueEntry = { _, _ -> }, onReorder = { _, _ -> }, onReorderEntry = { _, _, _ -> },
                        onMoveEntryToPosition = { _, _, _ -> }, onRemoveEntry = {}, onUndoRemove = {},
                        onOpenAlbum = {}, onOpenArtist = {})
                }
            }
        }
        try {
            val rig = Rig(scene)
            rig.settle(12)
            assertTrue(rig.scene.renderedText().any { it == "Track 1" }, "the first up-next row is drawn")
            assertTrue(rig.tagged("queue_footer").isNotEmpty(), "the footer stays under a thousand rows")
        } finally { scene.close() }
    }

    // ---------------------------------------------------------------- T6.2 Artist

    @Test
    fun playSharesSizeTheTopFiveBarsAgainstTheMostPlayed() {
        fun card(title: String, plays: Long) = ProviderHomeCard(title, "Artist", null, videoId = "abcdefghij$title".take(11),
            kind = CatalogKind.Song, facts = CardFacts(count = "$plays plays", number = plays))
        val cards = listOf(card("0", 100), card("1", 50), card("2", 25), card("3", 10), card("4", 5), card("5", 2))
        val shares = assertNotNull(playShares(cards))
        assertEquals(1f, shares[0], .0001f)
        assertEquals(.5f, shares[1], .0001f)
        assertEquals(.25f, shares[2], .0001f)
        assertEquals(6, shares.size)
        assertNull(playShares(cards.take(1)), "one song has nothing to compare with")
        assertNull(playShares(cards.map { it.copy(facts = null) }), "a missing count means no bar at all")

        assertEquals(450f, artistSongBarWidth(totalWidth = 1000f, startX = 100f, share = .5f), .0001f)
        assertEquals(0f, artistSongBarWidth(100f, 100f, 1f), .0001f)
        assertEquals(3, artistSongBarColors(Color(0xFFC75D78)).size)
        assertTrue(artistSongBarColors(Color(0xFFC75D78))[0].alpha < 1f)
    }

    @Test
    fun topSongsShowTheMostPlayedBadgeAndOnlyTheFirstFiveBars() = withOffscreenUi { ui ->
        val cards = (0 until 10).map { index ->
            ProviderHomeCard("Song $index", "Artist", null, videoId = "vvvvvvvvv${index % 10}",
                kind = CatalogKind.Song, album = "Album", durationMs = 180_000,
                facts = CardFacts(count = "${100 - index}M plays", number = (100 - index) * 1_000_000L))
        }
        val state = CollectionScreenState("artist-bars", "artist", "Bars Artist", "2.1M subscribers", emptyList(),
            PageState.Ready(emptyList()), 0, 0, shelves = listOf(ProviderHomeSection("Top songs", cards)))
        assertEquals(ARTIST_PLAY_BARS, 5)
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    ArtistPage(state, emptyList(), {}, Modifier.fillMaxSize())
                }
            }
        }
        try {
            val rig = Rig(scene); rig.settle(30)
            assertTrue(rig.text("Most played").isNotEmpty(), "the first song carries the badge")
            assertTrue(rig.tagged("artist_song_0").isNotEmpty())
            assertTrue(rig.tagged("artist_song_9").isNotEmpty())
            assertTrue(rig.scene.renderedText().contains("Song 0"))
        } finally { scene.close() }
    }

    @Test
    fun recordShelfTogglesAlbumsAndSinglesAndFlipsToItsSongs() = withOffscreenUi { ui ->
        val tracks = listOf("First", "Second", "Third").mapIndexed { index, title ->
            base.copy(id = "youtube:record0000$index".take(19), title = title, artist = "Artist", album = "Album A",
                albumId = "MPREalbumA", durationMs = 200_000)
        }
        fun trackCard(song: SongItem) = ProviderHomeCard(song.title, song.artist, null,
            videoId = song.id.removePrefix("youtube:"), kind = CatalogKind.Song, albumId = song.albumId,
            album = song.album, durationMs = song.durationMs)
        val album = ProviderHomeCard("Album A", "Artist", null, browseId = "MPREalbumA", kind = CatalogKind.Album,
            facts = CardFacts(count = "5M plays", number = 5_000_000, year = 2020))
        val single = ProviderHomeCard("Single B", "Single • 2024", null, browseId = "MPREsingleB", kind = CatalogKind.Album)
        val details = RecordDetails(load = { id ->
            Result.success(DesktopCatalogPage(emptyList(), null, title = "Album A",
                albumTracks = tracks.map(::trackCard), headerSongCount = tracks.size))
        })
        val scene = ImageComposeScene(1200, 760, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    Box(Modifier.fillMaxSize()) {
                        ArtistRecordShelf(albums = ProviderHomeSection("Albums", listOf(album)),
                            singles = ProviderHomeSection("Singles & EPs", listOf(single)), details = details,
                            owner = "guest", localTracks = tracks, playingId = null, playing = false,
                            onPlay = { _, _ -> }, onOpen = {})
                    }
                }
            }
        }
        try {
            val rig = Rig(scene); rig.settle(20)
            assertTrue(rig.text("Records").isNotEmpty())
            assertTrue(rig.text("Singles & EPs").isNotEmpty(), "the shelf offers both sides")

            rig.click(assertNotNull(rig.described("Singles & EPs"))); rig.settle(10)
            assertTrue(rig.scene.renderedText().contains("Single B"), "the singles side shows its record")

            rig.click(assertNotNull(rig.described("Albums"))); rig.settle(10)
            assertTrue(rig.scene.renderedText().contains("Album A"), "the albums side comes back")

            rig.click(assertNotNull(rig.tagged("record_card:Album A").firstOrNull())); rig.settle(30)
            assertTrue(rig.scene.renderedText().contains("All 3 songs"), "the flipped record says how many songs it has")
            assertTrue(rig.scene.renderedText().contains("First"), "and lists them")
        } finally { scene.close() }
    }

    // ---------------------------------------------------------------- T6.3 "See all"

    @Test
    fun aToZIsRestrictedToPostersAndTheCountSaysOneHundredPlus() {
        assertFalse(RecordOrder.Title in recordOrderOptions(posters = false))
        assertTrue(RecordOrder.Title in recordOrderOptions(posters = true))
        assertEquals(listOf(RecordOrder.Popular, RecordOrder.Newest, RecordOrder.Colour),
            recordOrderOptions(posters = false))
        assertEquals("100+", artistShelfCountLabel(loaded = 100, hasMore = true))
        assertEquals("100+", artistShelfCountLabel(loaded = 140, hasMore = true))
        assertEquals("99+", artistShelfCountLabel(loaded = 99, hasMore = true))
        assertEquals("42", artistShelfCountLabel(loaded = 42, hasMore = false))
        assertEquals("", artistShelfCountLabel(loaded = 0, hasMore = true))
        assertTrue(artistShelfPostersDefault(keyboardOnly = true))
        assertTrue(artistShelfPostersDefault(keyboardOnly = false, screenReader = true))
        assertFalse(artistShelfPostersDefault(keyboardOnly = false))
    }

    private fun shelfState(count: Int = 4) = CatalogScreenState("Albums · Wall Artist", "Artist", null, emptyList(),
        PageState.Ready((0 until count).map { index ->
            ProviderHomeCard("Record $index", "Album • 202${index % 10}", null, browseId = "MPRErecord$index",
                kind = CatalogKind.Album)
        }, cursor = "page-2"), DesktopCommand.BrowseProvider("UCwallartist", params = "albums"))

    @Test
    fun keyboardOnlyAndScreenReaderUsersOpenOnPosters() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    ArtistShelfStage(shelfState(), {}, Modifier.fillMaxSize(), keyboardOnly = true)
                }
            }
        }
        try {
            val rig = Rig(scene); rig.settle(20)
            assertTrue(rig.tagged("artist_shelf_posters").isNotEmpty(), "the plain Posters list is the default")
            assertTrue(rig.tagged("drift_field").isEmpty(), "the drifting field is not composed for a keyboard")
            assertTrue(rig.text("A to Z").isNotEmpty(), "Posters offers the A to Z order")
            assertTrue(rig.tagged("artist_shelf_count").isNotEmpty(), "the count chip is shown")
        } finally { scene.close() }
    }

    @Test
    fun pointerUsersOpenOnDriftAndSwitchingToPostersAddsAToZ() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    ArtistShelfStage(shelfState(), {}, Modifier.fillMaxSize(), keyboardOnly = false)
                }
            }
        }
        try {
            val rig = Rig(scene); rig.settle(24)
            assertTrue(rig.tagged("drift_field").isNotEmpty(), "a pointer opens on Drift")
            assertTrue(rig.text("A to Z").isEmpty(), "Drift has no list-only order")
            rig.click(assertNotNull(rig.described("Posters"))); rig.settle(24)
            assertTrue(rig.tagged("artist_shelf_posters").isNotEmpty())
            assertTrue(rig.text("A to Z").isNotEmpty(), "Posters adds A to Z")
        } finally { scene.close() }
    }

    // ---------------------------------------------------------------- T6.4 Collection

    @Test
    fun collectionRowsShowTrackLengthAndFetchedPlayCountsInTheNineSevenPage() = withOffscreenUi { ui ->
        val song = base.copy(id = "youtube:playcount01", title = "Counted Song", artist = "Artist",
            album = "Album", durationMs = 218_000)
        val model = CollectionPageModel("album", "Album", "Artist", listOf(song), "", Color(0xFFC75D78),
            1, ownPlaylist = false)
        val counts = mapOf("playcount01" to "1.7B plays")
        assertEquals("1.7B plays", collectionPlayCountLabel(counts, song))
        assertEquals("playcount01", collectionPlayCountKey(song))
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    CollectionPage(model, {}, {}, { _, _ -> }, modifier = Modifier.fillMaxSize(), playCounts = counts)
                }
            }
        }
        try {
            val rig = Rig(scene); rig.settle(24)
            assertTrue(rig.scene.renderedText().contains("1.7B plays"), "the public play count is rendered")
            assertTrue(rig.scene.renderedText().contains(formatDuration(song.durationMs)), "the track length stays")
            assertTrue(rig.tagged("collection_plays:${song.id}").isNotEmpty(), "the row owns its play-count column")
            val cover = rig.tagged("collection_cover").firstOrNull() ?: error("the cover")
            val list = rig.tagged("collection_list").firstOrNull() ?: error("the list")
            assertTrue(abs(cover.boundsInRoot.width - 1440f * 9f / 16f) <= 2f, "the 9:7 page is unchanged")
            assertTrue(abs(list.boundsInRoot.width - 1440f * 7f / 16f) <= 2f, "the list keeps its 7/16")
        } finally { scene.close() }
    }
}
