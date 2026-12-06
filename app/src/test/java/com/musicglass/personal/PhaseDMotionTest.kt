package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase D focused tests:
 * - 3.2, 4.5: Draggable Listen / Watch pill in liquid glass (solid fallback on API 30 / Solid glass, TalkBack toggle).
 * - 3.3: Shared-element move from mini player to episode player (art and title).
 * - 6.3: Large artist name crossfades into sticky title over a tone-to-transparent gradient.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class PhaseDMotionTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var world: ProviderWorld? = null

    @After fun close() {
        world?.close()
        PlaybackModes.watch = false
    }

    // ---- 3.2, 4.5: Draggable Listen / Watch pill

    @Test fun listenWatchCornerAndTargetMath() {
        assertEquals("Resting pill is a pure stadium/oval", 50, listenWatchCornerPercent(pressProgress = 0f, velocity = 0f))
        assertEquals("Pressed pill keeps pure stadium/oval shape", 50, listenWatchCornerPercent(pressProgress = 1f, velocity = 0f))
        assertEquals("Fast drag keeps pure stadium/oval shape", 50, listenWatchCornerPercent(pressProgress = 1f, velocity = 20f))
        assertTrue("Inner pill expands beyond outer pill inset boundaries on touch", LISTEN_WATCH_SCALE > 1.2f)
        assertTrue("Drag past half switches to Watch", listenWatchTarget(fraction = 0.6f, dragged = true, currentWatch = false))
        assertFalse("Drag under half stays on Listen", listenWatchTarget(fraction = 0.35f, dragged = true, currentWatch = false))
        assertFalse("Drag past half back to left switches to Listen", listenWatchTarget(fraction = 0.4f, dragged = true, currentWatch = true))
        assertTrue("No drag keeps current choice", listenWatchTarget(fraction = 0.2f, dragged = false, currentWatch = true))
    }

    @Test fun bottomPillStaysFrostedAtRestAndLibraryUsesDefaultDarkGlow() {
        assertFalse("Library page must use default dark glow, not cover extraction", LIBRARY_USES_COVER_BACKGROUND)
        val defaultLook = kyantGlassLook(GLASS_INTENSITY_DEFAULT, FROSTED_GLASS_DEFAULT, FROSTED_INTENSITY_DEFAULT)
        assertTrue("Active bottom pill enforces strong frost blur even at low frost setting", bottomPillBlurDp(defaultLook) >= BOTTOM_PILL_MIN_FROST_BLUR_DP)
        val (restFrost, restSheen) = bottomPillSurfaceAlphas(0f)
        assertTrue("Active bottom pill must have frosted tint at rest (not fully transparent)", restFrost >= 0.25f)
        assertTrue("Active bottom pill must have subtle sheen at rest", restSheen > 0.1f)
    }

    @Test fun listenWatchDragPastHalfSwitchesAndShortDragSnapsBack() {
        var watch by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(
                LocalMotionPolicy provides MotionPolicy(reduced = false, scale = 1f),
                LocalGlassStyle provides GlassStyle(quality = GlassQuality.Full),
            ) {
                RiffTheme {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ListenWatch(watch) { watch = it }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("mode_listen").assertIsSelected()

        // Short drag (< half of pill): snaps back to Listen.
        compose.onNodeWithTag("listen_watch_pill").performTouchInput {
            down(Offset(width * 0.2f, height * 0.5f))
            moveBy(Offset(width * 0.14f, 0f))
            up()
        }
        compose.waitForIdle()
        assertFalse("Short drag under half must snap back to Listen", watch)
        compose.onNodeWithTag("mode_listen").assertIsSelected()

        // Drag past half of pill: switches to Watch.
        compose.onNodeWithTag("listen_watch_pill").performTouchInput {
            down(Offset(width * 0.2f, height * 0.5f))
            moveBy(Offset(width * 0.45f, 0f))
            up()
        }
        compose.waitForIdle()
        assertTrue("Drag past half must switch to Watch", watch)
        compose.onNodeWithTag("mode_watch").assertIsSelected()

        // Drag back left past half: switches back to Listen.
        compose.onNodeWithTag("listen_watch_pill").performTouchInput {
            down(Offset(width * 0.8f, height * 0.5f))
            moveBy(Offset(-width * 0.45f, 0f))
            up()
        }
        compose.waitForIdle()
        assertFalse("Drag left past half must switch back to Listen", watch)
        compose.onNodeWithTag("mode_listen").assertIsSelected()
    }

    @Test @Config(sdk = [30], qualifiers = "w393dp-h873dp")
    fun listenWatchUsesSolidFallbackOnAndroid11AndTogglesOnTap() {
        var watch by mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalGlassStyle provides GlassStyle(quality = GlassQuality.Solid)) {
                RiffTheme {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ListenWatch(watch) { watch = it }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("mode_watch").performClick()
        compose.waitForIdle()
        assertTrue(watch)
        compose.onNodeWithTag("mode_watch").assertIsSelected()
        compose.onNodeWithTag("mode_listen").performClick()
        compose.waitForIdle()
        assertFalse(watch)
        compose.onNodeWithTag("mode_listen").assertIsSelected()
    }

    // ---- 3.3: Shared-element move from mini player to episode player

    @Test fun sharedRectInterpolationStartsAtMiniAndEndsAtFull() {
        val from = Rect(24f, 740f, 64f, 780f)
        val to = Rect(40f, 120f, 353f, 296f)
        val start = interpolateSharedRect(from, to, 0f)
        assertEquals(from.left - to.left, start.translationX, 0.01f)
        assertEquals(from.top - to.top, start.translationY, 0.01f)
        assertEquals(from.width / to.width, start.scaleX, 0.001f)
        assertEquals(from.height / to.height, start.scaleY, 0.001f)

        val end = interpolateSharedRect(from, to, 1f)
        assertEquals(0f, end.translationX, 0.001f)
        assertEquals(0f, end.translationY, 0.001f)
        assertEquals(1f, end.scaleX, 0.001f)
        assertEquals(1f, end.scaleY, 0.001f)
    }

    @Test fun episodePlayerMorphsTitleAndArtFromMiniBoundsAndHandsOffWhenSettled() {
        world = ProviderWorld(context).apply { route = { ProviderWorld.Reply("{}") } }
        val player = RecordingGateway(
            PlaybackUiState(
                mediaId = "yt:aaaaaaaaaaa",
                title = "Episode Shared Element",
                artist = "The Show",
                albumId = "MPSPPLone",
                playing = true,
                wantsPlayback = true,
                durationMs = 1_800_000L,
                positionMs = 120_000L,
            )
        )
        val model = ShellModel().apply { sheet = "mini" }
        var progress by mutableFloatStateOf(0.5f)
        val miniBounds = Rect(16f, 740f, 377f, 802f)
        val miniElements = mapOf(
            "art" to Rect(28f, 751f, 68f, 791f),
            "title" to Rect(80f, 750f, 260f, 770f),
            "artist" to Rect(80f, 771f, 220f, 787f),
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalAccessibilitySettings provides AccessibilitySettings(context),
                LocalMotionPolicy provides MotionPolicy(reduced = false, scale = 1f),
            ) {
                RiffTheme {
                    val scope = rememberCoroutineScope()
                    val rooms = remember { RadioRooms(scope) }
                    EpisodePlayerHost(
                        progress = { progress },
                        model = model,
                        rooms = rooms,
                        playback = player.gateway,
                        provider = world!!.provider,
                        miniBounds = miniBounds,
                        miniElementBounds = miniElements,
                        onFailureAction = {},
                        onNotice = {},
                        onDrag = { _, _ -> },
                        onRelease = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        // Mid-transition: flying shared title copy is active.
        compose.onNodeWithTag("episode_morph_title").assertExists()

        // Settled at 1.0: flying copy hands over cleanly to the real episode title.
        progress = 1f
        compose.waitForIdle()
        compose.onNodeWithTag("episode_morph_title").assertDoesNotExist()
        compose.onNodeWithTag("episode_title").assertIsDisplayed().assertTextEquals("Episode Shared Element")
    }

    // ---- 6.3: Large artist name crossfades into sticky title

    @Test fun artistNameCrossfadeOverlapsSmoothlyWithoutABlankGap() {
        assertEquals(1f, heroNameAlpha(0f), 0.001f)
        assertEquals(0f, stickyTitleAlpha(0f), 0.001f)
        assertTrue("Mid-scroll both titles overlap during crossfade", heroNameAlpha(0.5f) > 0f && stickyTitleAlpha(0.5f) > 0f)
        assertEquals(0f, heroNameAlpha(1f), 0.001f)
        assertEquals(1f, stickyTitleAlpha(1f), 0.001f)
    }

    @Test fun artistPageCrossfadesLargeNameIntoStickyTitleOnScroll() {
        val abba = catalogPage(
            Json.parseToJsonElement(
                requireNotNull(javaClass.getResourceAsStream("/quality/artists/abba.json")).reader().readText()
            )
        )
        val model = ShellModel()
        val provider = YouTubeMusicProvider(context).also { it.close() }
        val player = RecordingGateway()
        compose.setContent {
            RiffTheme {
                ArtistPage(model, 120.dp, "UCfixture", abba, provider, player.gateway, {})
            }
        }
        compose.waitForIdle()
        // At top: sticky bar title is absent.
        compose.onNodeWithTag("artist_bar_title").assertDoesNotExist()
        compose.onNodeWithTag("artist_name").assertIsDisplayed()

        // Scroll past the hero: sticky title appears in ArtistBar.
        compose.onNodeWithTag("artist_list").performScrollToNode(hasTestTag("record_stage"))
        compose.waitForIdle()
        compose.onNodeWithTag("artist_bar_title").assertIsDisplayed().assertTextEquals(abba.title)
    }
}
