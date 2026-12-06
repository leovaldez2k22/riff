package com.musicglass.personal

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase F focused tests:
 * - 7.1: Song length and YouTube public play counts on album and playlist pages.
 * - 2.2: All text styles scaled by 0.88 across DesignTokens, PageTokens, and GlassTypography.
 * - 1.6: Wrapped holds one top song across a run of scenes (30-45 s audio-only clip) without counting as a play,
 *        crossfades at the next change, falls back to WebAudio only while no song plays, and fades on hold-pause
 *        (1.4), Share (1.5) and leave.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class PhaseFEverywhereTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null

    @After fun close() {
        world?.close()
    }

    // ---- 7.1: Song length and YouTube public plays on album & playlist pages

    @Test fun albumRowsShowSongLengthAndPublicPlayCount() {
        world = ProviderWorld(context).apply { route = { ProviderWorld.Reply("{}") } }
        val player = RecordingGateway()
        val model = ShellModel().apply {
            openCollection("MPREb_test", "Test Album")
        }
        val tracks = listOf(
            ProviderHomeCard("Hit Song", "The Band", null, videoId = "aaaaaaaaaaa", kind = CatalogKind.Song, durationMs = 225_000L, facts = CardFacts("1.2B plays", 1_200_000_000L)),
            ProviderHomeCard("Deep Cut", "The Band", null, videoId = "bbbbbbbbbbb", kind = CatalogKind.Song, durationMs = 185_000L),
        )
        val page = CatalogPage(emptyList(), title = "Test Album", artistName = "The Band", albumTracks = tracks)
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme { ImmersiveCollectionDetail(model, 0.dp, page, world!!.provider, player.gateway, {}) }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("album_track_0").performScrollTo()
        compose.onNodeWithTag("album_plays_0", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("1.2B plays")
        compose.onNodeWithTag("album_length_0", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("3:45")
        compose.onNodeWithTag("album_track_1").performScrollTo()
        compose.onNodeWithTag("album_plays_1", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("album_length_1", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("3:05")
    }

    @Test fun playlistRowsShowArtistPublicPlaysAndSongLength() {
        world = ProviderWorld(context).apply { route = { ProviderWorld.Reply("{}") } }
        val player = RecordingGateway()
        val model = ShellModel().apply {
            openCollection("VL_test", "Test Playlist")
        }
        val tracks = listOf(
            ProviderHomeCard("Playlist Track", "Artist Name", null, videoId = "ccccccccccc", kind = CatalogKind.Song, durationMs = 242_000L, facts = CardFacts("45M plays", 45_000_000L)),
        )
        val page = CatalogPage(emptyList(), title = "Test Playlist", albumTracks = tracks)
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilitySettings provides AccessibilitySettings(context)) {
                RiffTheme { ImmersiveCollectionDetail(model, 0.dp, page, world!!.provider, player.gateway, {}) }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("album_track_0").performScrollTo()
        compose.onNodeWithTag("playlist_artist_0", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("Artist Name · 45M plays")
        compose.onNodeWithTag("album_length_0", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("4:02")
    }

    @Test fun cardFactsExtractsPlayCountsFromBulletCombinedFixedSimpleAndViewCountFields() {
        val json = kotlinx.serialization.json.Json
        // Bullet-prefixed & combined single run ("Artist • 45M plays • 3:45")
        val combined = json.parseToJsonElement("""{
            "flexColumns": [
                {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Song"}]}}},
                {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Artist • 45M plays • 3:45"}]}}}
            ]
        }""") as kotlinx.serialization.json.JsonObject
        assertEquals("45M plays", cardFacts(combined)?.count)
        assertEquals(45_000_000L, cardFacts(combined)?.number)

        // simpleText in shortViewCountText and lowercase k/m/b
        val viewCount = json.parseToJsonElement("""{
            "shortViewCountText": {"simpleText": "850k views"}
        }""") as kotlinx.serialization.json.JsonObject
        assertEquals("850k views", cardFacts(viewCount)?.count)
        assertEquals(850_000L, cardFacts(viewCount)?.number)

        // Play count in fixedColumns with a trailing plain number that must not overwrite it
        val fixed = json.parseToJsonElement("""{
            "fixedColumns": [
                {"musicResponsiveListItemFixedColumnRenderer": {"text": {"simpleText": "1.2B plays"}}},
                {"musicResponsiveListItemFixedColumnRenderer": {"text": {"simpleText": "3:20"}}}
            ]
        }""") as kotlinx.serialization.json.JsonObject
        assertEquals("1.2B plays", cardFacts(fixed)?.count)
        assertEquals(1_200_000_000L, cardFacts(fixed)?.number)

        // Non-live lockupViewModel keeps its view count
        val lockup = json.parseToJsonElement("""{
            "lockupViewModel": {
                "contentId": "aaaaaaaaaaa",
                "metadata": {
                    "lockupMetadataViewModel": {
                        "title": {"content": "Track"},
                        "metadata": {"contentMetadataViewModel": {"metadataRows": [{"metadataParts": [{"text": {"content": "12M views"}}]}]}}
                    }
                }
            }
        }""")
        val parsed = parseCatalogCards(lockup).single()
        assertEquals("12M views", parsed.facts?.count)
        assertEquals(12_000_000L, parsed.facts?.number)
    }

    // ---- 2.2: All text styles scaled by 0.88

    @Test fun allTextStylesAreScaledByZeroPointEightEight() {
        assertEquals(0.88f, RIFF_TYPE_SCALE, 0.0001f)
        assertEquals(34f * 0.88f, RiffText.largeTitle.fontSize.value, 0.05f)
        assertEquals(15f * 0.88f, RiffText.body.fontSize.value, 0.05f)
        assertEquals(13f * 0.88f, RiffText.subtitle.fontSize.value, 0.05f)
        assertEquals(34f * 0.88f, RiffType.screenTitle.value, 0.05f)
        assertEquals(14f * 0.88f, RiffType.body.value, 0.05f)
        assertEquals(34f * 0.88f, RiffSearch.title.fontSize.value, 0.05f)
        assertEquals(44f * 0.88f, RiffArtist.name.fontSize.value, 0.05f)
        assertEquals(26f * 0.88f, RiffEncorePage.title.fontSize.value, 0.05f)
        assertEquals(17f * 0.88f, RiffFullPlayer.title.fontSize.value, 0.05f)
        assertEquals(16f * 0.88f, GlassTypography.bodyLarge.fontSize.value, 0.05f)
    }

    // ---- 1.6: Wrapped plays a different top song per category

    @Test fun assignCategorySongsGivesEachCategoryADifferentSongWithTopSongOnSongCategory() {
        val keys = (1..10).map { "yt:song${it.toString().padStart(7, '0')}" }
        val assigned = assignCategorySongs(TOYBOX_CATEGORIES, keys)
        assertEquals("Top song (#1) belongs to the 'song' category", "song0000001", assigned["song"])
        assertEquals("Every category has an assigned song", TOYBOX_CATEGORIES.size, assigned.size)
        assertEquals("Every category gets a distinct song", TOYBOX_CATEGORIES.size, assigned.values.distinct().size)
    }

    @Test fun toyboxClipWindowStaysBetweenThirtyAndFortyFiveSeconds() {
        val (start, end) = toyboxClipWindow(210_000L)
        val length = end - start
        assertTrue("Clip length $length must be in 30..45 s", length in TOYBOX_CLIP_MIN_MS..TOYBOX_CLIP_MAX_MS)
        assertTrue("Starts inside track", start > 0L && end <= 210_000L)

        // Short track (< 30 s) plays cleanly from 0 to duration.
        val (s2, e2) = toyboxClipWindow(20_000L)
        assertEquals(0L, s2)
        assertEquals(20_000L, e2)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun soundtrackHoldsThroughRunsCrossfadesAndStopsOnPauseShareLeave() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val events = mutableListOf<String>()
        var failResolve = false
        val fakeEngine = object : ToyboxAudioEngine {
            override fun play(stream: ProviderStream, startMs: Long, endMs: Long, onError: () -> Unit) {
                events += "play:${stream.sourceVideoId}:${endMs - startMs}"
            }
            override fun preload(stream: ProviderStream, startMs: Long, endMs: Long, onError: () -> Unit) {
                events += "preload:${stream.sourceVideoId}"
            }
            override fun pause() { events += "pause" }
            override fun resume() { events += "resume" }
            override fun stop() { events += "stop" }
            override fun release() { events += "release" }
        }
        val externalFlags = mutableListOf<Boolean>()
        val keys = listOf("vid00000001", "vid00000002", "vid00000003").map { "yt:$it" }
        val controller = ToyboxSoundtrackController(
            scope = this,
            io = dispatcher,
            songKeys = keys,
            resolveAudio = { id ->
                if (failResolve) Result.failure(IllegalStateException("offline"))
                else Result.success(ProviderStream("https://example.invalid/$id.m4a", emptyMap(), "audio/mp4", sourceVideoId = id, durationMs = 200_000L))
            },
            engine = fakeEngine,
            onExternalSound = { externalFlags += it },
        )

        controller.onSoundEnabled(true)
        controller.onSceneList(listOf("open", "min", "quirk", "song", "art", "who", "true", "card", "gift"))
        controller.onScene("0|open")
        advanceUntilIdle()
        // The story opens on the second song, held through the next scene.
        assertTrue(events.any { it.startsWith("play:vid00000002:") })
        assertEquals(true, externalFlags.last())
        val firstPlays = events.count { it.startsWith("play:") }
        controller.onScene("1|min")
        advanceUntilIdle()
        assertEquals("a run of scenes keeps its song", firstPlays, events.count { it.startsWith("play:") })

        // The scene before the #1 song buffers it; the song scene plays it without another resolve.
        controller.onScene("2|quirk")
        advanceUntilIdle()
        assertTrue(events.any { it.startsWith("preload:vid00000001") })
        controller.onScene("3|song")
        advanceUntilIdle()
        assertTrue(events.any { it.startsWith("play:vid00000001:") })

        // Hold-pause (1.4) fades and returns; Share (1.5) dips out and comes back.
        controller.onHoldPaused(true)
        assertEquals("pause", events.last())
        controller.onHoldPaused(false)
        assertEquals("resume", events.last())
        controller.onShareStarted()
        assertEquals("pause", events.last())
        controller.onShareFinished()
        assertEquals("resume", events.last())

        // Offline on a change keeps the song already playing rather than falling back to the page's loop.
        failResolve = true
        controller.onScene("6|true")
        advanceUntilIdle()
        assertEquals(true, externalFlags.last())
        assertFalse("no fallback tune while a song plays", events.contains("stop"))

        // Leave releases engine cleanly.
        controller.release()
        assertEquals("release", events.last())
    }
}
