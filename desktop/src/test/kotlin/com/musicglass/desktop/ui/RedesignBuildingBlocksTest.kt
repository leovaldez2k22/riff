@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T1.7 focused bounds & contract tests at 1920 × 1080 for every §10 building block (tolerance <= 1 dp).
 */
class RedesignBuildingBlocksTest {
    private fun renderAndMeasure(
        content: @Composable () -> Unit,
    ): Map<String, List<Rect>> {
        val scene = ImageComposeScene(1920, 1080, Density(1f), Dispatchers.Unconfined) {
            CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                RiffTheme(true) {
                    Box(Modifier.fillMaxSize()) { content() }
                }
            }
        }
        return try {
            repeat(4) { Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close() }
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            val result = linkedMapOf<String, MutableList<Rect>>()
            for (node in scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }) {
                val tag = node.config.getOrNull(SemanticsProperties.TestTag) ?: continue
                result.getOrPut(tag) { mutableListOf() } += node.boundsInRoot
            }
            result
        } finally {
            scene.close()
        }
    }

    private fun Map<String, List<Rect>>.byTag(tag: String): Rect =
        getValue(tag).first()

    private fun assertNear(expected: Float, actual: Float, label: String) {
        assertTrue(abs(expected - actual) <= 1f, "$label: expected $expected ± 1 dp, got $actual")
    }

    @Test fun pageTitleRowAndBackButtonMatchShellCssBounds() {
        val rects = renderAndMeasure {
            BackButton(onClick = {})
            Box(Modifier.fillMaxSize().padding(start = RiffRedesignShell.contentLeft, end = RiffRedesignShell.edge)) {
                PageTitleRow(title = "Home", account = AccountState.SignedIn(AccountProfile("Alex")), accountName = "Alex")
            }
        }
        val back = rects.byTag("redesign_back_button")
        assertNear(38f, back.left, "BackButton left")
        assertNear(34f, back.top, "BackButton top")
        assertNear(48f, back.width, "BackButton width")
        assertNear(48f, back.height, "BackButton height")

        val row = rects.byTag("redesign_page_title_row")
        assertNear(140f, row.left, "PageTitleRow left")
        assertNear(1740f, row.width, "PageTitleRow width")
        assertNear(34f, row.top, "PageTitleRow top")
        assertNear(64f, row.height, "PageTitleRow height")

        val avatar = rects.byTag("redesign_page_avatar")
        assertNear(48f, avatar.width, "PageTitleRow avatar width")
        assertNear(48f, avatar.height, "PageTitleRow avatar height")
        assertNear(1880f, avatar.right, "PageTitleRow avatar right")
    }

    @Test fun shelfHeadingButtonsPillsAndSortChipMatchMockupDimensions() {
        val rects = renderAndMeasure {
            Column(Modifier.width(1740.dp)) {
                ShelfHeading(title = "Quick picks", seeAllLabel = "See all", onSeeAll = {})
                Row {
                    RoundPillButton(label = "Play all", icon = RiffIcons.Play, onClick = {})
                    RoundIconButton(icon = RiffIcons.Shuffle, label = "Shuffle", onClick = {})
                    SortChip(label = "Recently added", onClick = {})
                }
                KindPills(
                    options = listOf(
                        KindPillOption("all", "All", 42),
                        KindPillOption("albums", "Albums", 12),
                    ),
                    selectedId = "all",
                    onSelect = {},
                )
            }
        }
        val head = rects.byTag("redesign_shelf_heading")
        assertNear(48f, head.height, "ShelfHeading height")

        val pillBtn = rects.byTag("redesign_round_pill_button")
        assertNear(40f, pillBtn.height, "RoundPillButton height")

        val iconBtn = rects.byTag("redesign_round_icon_button")
        assertNear(48f, iconBtn.width, "RoundIconButton width")
        assertNear(48f, iconBtn.height, "RoundIconButton height")

        val sort = rects.byTag("redesign_sort_chip")
        assertNear(36f, sort.height, "SortChip height")

        val pills = rects.byTag("redesign_kind_pills")
        assertNear(40f, pills.height, "KindPills height")
    }

    @Test fun songRowsPlayingBarsCoverCardShelfAndDividersMatchMockupDimensions() {
        val rects = renderAndMeasure {
            Column(Modifier.width(1740.dp)) {
                SongRow(
                    title = "Signal in the Rain",
                    subtitle = "First Artist",
                    duration = "3:42",
                    playing = true,
                    cover = { Box(Modifier.fillMaxSize().background(Color(0xFF334455))) },
                    onClick = {},
                    onMenu = {},
                )
                CoverShelf(
                    title = "Albums",
                    items = List(10) { it },
                    tileWidth = 220.dp,
                ) { i, w ->
                    CoverCard(
                        title = "Album $i",
                        subtitle = "Artist $i",
                        width = w,
                        onClick = {},
                        onPlay = {},
                        forcedHover = i == 0,
                    ) { Box(Modifier.fillMaxSize().background(Color(0xFF443355))) }
                }
                DayDivider(dayLabel = "Today", meta = "8 plays", onPlayDay = {})
                YearDivider(year = "2026")
            }
        }
        val song = rects.byTag("redesign_song_row")
        assertNear(60f, song.height, "SongRow standard height")
        assertTrue("redesign_playing_bars" in rects)

        val card = rects.byTag("redesign_cover_card")
        assertNear(220f, card.width, "CoverCard width")

        // At 1740 wide, 220 tiles with 16 gap -> floor((1740 + 16) / 236) = 7 tiles across.
        assertEquals(7, shelfColumnCount(1740.dp, 220.dp, 16.dp))
        assertEquals(7, rects["redesign_cover_card"].orEmpty().size)

        val day = rects.byTag("redesign_day_divider")
        assertNear(40f, day.height, "DayDivider height")
        assertTrue("redesign_year_divider" in rects)
    }

    @Test fun playlistRowCollectionHeaderMenuDialogCardsTilesAndAzRailMatchDimensions() {
        val rects = renderAndMeasure {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(900.dp)) {
                    SongRow(
                        title = "Track One",
                        subtitle = "Artist",
                        variant = SongRowVariant.Playlist,
                        albumColumn = "Record",
                        addedColumn = "2 days ago",
                        duration = "4:01",
                        cover = { Box(Modifier.fillMaxSize().background(Color(0xFF223344))) },
                        onClick = {},
                    )
                    CollectionHeader(
                        title = "Midnight Tape",
                        artist = "The Example",
                        metaLines = listOf("Album · 2026", "12 songs · 44 min"),
                        pageColor = Color(0xFF281C3A),
                        onPlay = {},
                        onShuffle = {},
                        onTrailing = {},
                    )
                    GlassCard {
                        SwitchTile(title = "Automix", help = "Blend songs cleanly.", checked = true, onCheckedChange = {}, icon = RiffIcons.GraphicEq)
                        LinkTile(title = "Audio output", value = "Speakers", onClick = {}, icon = RiffIcons.Headphones)
                        SliderTile(title = "Crossfade", valueLabel = "4 s", fraction = 0.4f, onFractionChange = {}, icon = RiffIcons.Timer)
                    }
                }
                Column(Modifier.width(600.dp)) {
                    PopOutMenuPanel(
                        entries = listOf(
                            PopOutMenuEntry.Action("Play next", icon = RiffIcons.Queue),
                            PopOutMenuEntry.Divider,
                            PopOutMenuEntry.Action("Remove", icon = RiffIcons.Close, destructive = true),
                        ),
                    )
                    FrostedDialogPanel(
                        title = "Clear listening history?",
                        body = "Choose how much history to remove from this PC.",
                        confirmLabel = "Clear",
                        onConfirm = {},
                        onDismiss = {},
                        destructive = true,
                    )
                }
                AzRail(activeLetter = "A", availableLetters = setOf("A", "B", "M"), onSelect = {})
            }
        }
        val playlistRow = rects.byTag("redesign_song_row")
        assertNear(64f, playlistRow.height, "SongRow playlist height")

        val play = rects.byTag("redesign_collection_play")
        assertNear(300f, play.width, "CollectionHeader Play pill width")
        assertNear(60f, play.height, "CollectionHeader Play pill height")

        val menu = rects.byTag("redesign_pop_out_menu")
        assertNear(300f, menu.width, "PopOutMenu width")

        val dialog = rects.byTag("redesign_frosted_dialog")
        assertNear(520f, dialog.width, "FrostedDialog width")

        val az = rects.byTag("redesign_az_rail")
        assertNear(28f, az.width, "AzRail inner width")

        assertTrue("redesign_glass_card" in rects)
        assertTrue("redesign_switch_tile" in rects)
        assertTrue("redesign_link_tile" in rects)
        assertTrue("redesign_slider_tile" in rects)
    }
}
