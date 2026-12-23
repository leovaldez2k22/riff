package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.musicglass.data.PageState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioStageTest {
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
    }

    private fun findTag(scene: ImageComposeScene, tag: String): SemanticsNode? =
        nodes(scene).firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    private fun hasText(scene: ImageComposeScene, text: String): Boolean =
        nodes(scene).any { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.contains(text) } ||
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.contains(text) }
        }

    @Test
    fun radioBuildingRendersSkyFloorPillsWindowsDarkCurtainsAndShop() {
        val sent = mutableListOf<DesktopCommand>()
        var roomOpen = false
        val st1 = RadioStation("st-1", "Evening Beats", "Deck FM", "DeckFM", LOFI, 9200L)
        val st2 = RadioStation("st-2", "Rainy Study", "Porch FM", "PorchFM", LOFI, 2400L)
        val override = RadioGalleryOverride(
            sky = RadioSky.Dusk,
            totalOnAir = 12,
            pillNames = listOf(YOUR_ROOMS, LOFI, JAZZ),
            floors = listOf(
                RadioBuildingFloorData(
                    name = LOFI,
                    onAirCount = 2,
                    items = listOf(
                        RadioWindowEntry(st1.id, st1.title, "Deck FM \u00b7 9.2K", station = st1),
                        RadioWindowEntry(st2.id, st2.title, "Porch FM \u00b7 2.4K", station = st2),
                        RadioWindowEntry("dark-1", "Closed Booth", "Not on air", dark = true),
                    ),
                ),
            ),
            playingStationId = st2.id,
        )
        val scene = ImageComposeScene(width = 1600, height = 1000) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalRadioGalleryOverride provides override) {
                    RadioStage(
                        feed = PageState.Ready(emptyList()),
                        category = "Featured",
                        dispatch = { sent += it },
                        onRoomOpenChanged = { roomOpen = it },
                    )
                }
            }
        }
        try {
            scene.render()
            assertNotNull(findTag(scene, "radio_building"))
            assertNotNull(findTag(scene, "radio_floor_pills"))
            assertNotNull(findTag(scene, "radio_window_hero"))
            assertNotNull(findTag(scene, "radio_window"))
            assertNotNull(findTag(scene, "radio_dark"))
            assertNotNull(findTag(scene, "radio_shop"))
            assertTrue(hasText(scene, "Radio"))
            assertTrue(hasText(scene, "12 stations on air"))
            assertTrue(hasText(scene, "Evening Beats"))
            assertTrue(hasText(scene, "Not on air"))
            assertTrue(hasText(scene, "Find more live stations"))
            assertEquals(false, roomOpen)

            findTag(scene, "radio_shop")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(sent.any { it is DesktopCommand.SetRoute && it.route == WorkspaceRoute.Search })
            assertTrue(sent.any { it is DesktopCommand.SubmitSearch && it.query == "live music" })
        } finally {
            scene.close()
        }
    }

    /** Desktop list, page switching (23 December 2026): the tower lamp's pulse redrew the whole window while Radio was open. */
    @Test
    fun radioStopsDrawingOnceItHasSettled() {
        val station = RadioStation("st-1", "Evening Beats", "Deck FM", "DeckFM", LOFI, 9200L)
        val override = RadioGalleryOverride(
            sky = RadioSky.Dusk,
            totalOnAir = 1,
            pillNames = listOf(LOFI),
            floors = listOf(RadioBuildingFloorData(LOFI, 1, listOf(RadioWindowEntry(station.id, station.title, "Deck FM", station = station)))),
        )
        val scene = ImageComposeScene(width = 1600, height = 1000) {
            RiffTheme(true) {
                CompositionLocalProvider(
                    LocalRadioGalleryOverride provides override,
                    LocalMotionPolicy provides MotionPolicy(reduced = false, scale = 1f),
                ) {
                    RadioStage(feed = PageState.Ready(emptyList()), category = "Featured", dispatch = {}, onRoomOpenChanged = {})
                }
            }
        }
        try {
            var clock = 0L
            fun frame() { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); scene.render(clock).close(); clock += 16_000_000L }
            repeat(200) { frame() }
            assertNotNull(findTag(scene, "radio_building"))
            val busy = (0 until 30).count { frame(); scene.hasInvalidations() }
            assertEquals("frames Radio asked for while nothing was going on", 0, busy)
        } finally {
            scene.close()
        }
    }

    @Test
    fun radioRoomHidesPlayerBarAndExposesControlsOutputAndVolume() {
        val sent = mutableListOf<DesktopCommand>()
        var roomOpen = false
        val st = RadioStation("st-live", "Night Broadcast", "Harbour FM", "HarbourFM", LOFI, 4100L)
        val override = RadioGalleryOverride(
            room = RadioRoomViewState(
                station = st,
                listenersLabel = "4.1K tuned in",
                floorName = LOFI,
                kept = true,
                playing = true,
                outputName = "Speakers (this PC)",
                volumeOverride = 0.6f,
            ),
        )
        val scene = ImageComposeScene(width = 1600, height = 1000) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalRadioGalleryOverride provides override) {
                    RadioStage(
                        feed = PageState.Ready(emptyList()),
                        category = "Featured",
                        dispatch = { sent += it },
                        onRoomOpenChanged = { roomOpen = it },
                    )
                }
            }
        }
        try {
            scene.render()
            assertTrue(roomOpen)
            assertNotNull(findTag(scene, "radio_room"))
            assertNotNull(findTag(scene, "radio_room_close"))
            assertNotNull(findTag(scene, "radio_room_play"))
            assertNotNull(findTag(scene, "listen_watch_pill"))
            assertNotNull(findTag(scene, "radio_output_device"))
            assertNotNull(findTag(scene, "radio_volume"))
            assertTrue(hasText(scene, "Night Broadcast"))
            assertTrue(hasText(scene, "Harbour FM"))
            assertTrue(hasText(scene, "Speakers (this PC)"))

            findTag(scene, "radio_room_play")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(sent.any { it == DesktopCommand.SetPlaying(false) })
        } finally {
            scene.close()
        }
    }

    @Test
    fun radioStageAutoLoadsWhenEmptyAndShowsLoadingInsteadOfDarkWindows() {
        val sent = mutableListOf<DesktopCommand>()
        val emptyScene = ImageComposeScene(width = 1280, height = 800) {
            RiffTheme(true) {
                RadioStage(
                    feed = PageState.Empty,
                    category = "Featured",
                    dispatch = { sent += it },
                )
            }
        }
        try {
            emptyScene.render()
            assertTrue(sent.any { it is DesktopCommand.LoadPublicFeed && !it.podcasts && it.category == "Featured" })
        } finally {
            emptyScene.close()
        }

        val loadingScene = ImageComposeScene(width = 1280, height = 800) {
            RiffTheme(true) {
                RadioStage(
                    feed = PageState.Loading,
                    category = "Featured",
                    dispatch = {},
                )
            }
        }
        try {
            loadingScene.render()
            assertTrue(hasText(loadingScene, "Looking for stations"))
            assertEquals(null, findTag(loadingScene, "radio_dark"))
        } finally {
            loadingScene.close()
        }
    }
}
