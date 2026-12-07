@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.Scopes
import kotlinx.coroutines.yield
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Redesign v2 History (`15-history.html`, `LOCKED.md` "History"):
 * privacy subtitle per scope, YouTube Music / On this PC scope isolation, 14-day strip, day groups with Play this day,
 * search matching with hit count, and frosted Clear dialog dispatching scoped ClearHistoryRange. Offscreen.
 */
class HistoryStageTest {
    private val today = LocalDate.of(2026, 12, 7)
    private fun song(id: String, title: String, artist: String, album: String) = SongItem(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = 210_000L,
        dominantColor = RiffColors.raised,
        deckMesh = IntArray(36) { 0xFF1E1E28.toInt() },
        lyrics = emptyList(),
    )

    private fun fixture(): HistoryFixtureData {
        val s1 = song("s1", "Midnight Harbor", "River Band", "Coast")
        val s2 = song("s2", "Lantern Light", "Night Owl", "Glow")
        val p1 = song("p1", "Local Song", "Home Artist", "Tape")
        return HistoryFixtureData(
            ytTotalPlays = 42,
            pcTotalPlays = 9,
            ytDays = listOf(
                HistoryDaySummary(today, "Today", "35 m", 0.8f, s1),
                HistoryDaySummary(today.minusDays(1), "Sun 6", "", 0f, null),
            ),
            pcDays = listOf(
                HistoryDaySummary(today, "Today", "10 m", 0.5f, p1),
            ),
            ytGroups = listOf(
                HistoryDayGroup(
                    date = today,
                    heading = "Today",
                    metaLine = "Monday 7 December \u00b7 2 plays \u00b7 35 m",
                    searchDateLine = "Monday 7 December",
                    entries = listOf(
                        HistoryEntryRow("k1", s1, "14:32", 1, HistoryOriginKind.Album, "Album \u00b7 Coast"),
                        HistoryEntryRow("k2", s2, "14:10", 3, HistoryOriginKind.Radio, "Radio \u00b7 Night Owl"),
                    ),
                ),
            ),
            pcGroups = listOf(
                HistoryDayGroup(
                    date = today,
                    heading = "Today",
                    metaLine = "Monday 7 December \u00b7 1 play \u00b7 10 m",
                    searchDateLine = "Monday 7 December",
                    entries = listOf(
                        HistoryEntryRow("pk1", p1, "09:40", 2, HistoryOriginKind.Pc, "D:\\Music \u00b7 Tape"),
                    ),
                ),
            ),
            hasOlder = true,
        )
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
    }

    private fun tagged(scene: ImageComposeScene, tag: String): SemanticsNode? =
        nodes(scene).firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    private suspend fun settle(scene: ImageComposeScene, frames: Int = 12) {
        var f = 1L
        repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(f++ * 16_000_000L).close() }
    }

    @Test fun scopesSwitchPrivacyCopy14DayStripPlayDayAndClearDialog() { withOffscreenUi { ui ->
        val calls = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full), LocalArtworkRepository provides null) {
                    HistoryStage(
                        source = null,
                        accountScope = "account_test1",
                        accountState = AccountState.SignedOut,
                        accountName = null,
                        avatarKey = null,
                        initialScope = null,
                        dispatch = { calls += it },
                        modifier = Modifier.fillMaxSize(),
                        fixtureOverride = fixture(),
                    )
                }
            }
        }
        try {
            settle(scene)
            val ytText = scene.renderedText().joinToString("\n")
            assertTrue("History" in ytText, ytText)
            assertTrue("42 plays kept on this PC only \u00b7 never sent anywhere" in ytText, ytText)
            assertTrue("Midnight Harbor" in ytText && "\u00d73" in ytText, ytText)
            assertNotNull(tagged(scene, "history_14_days"), "14-day strip visible")

            // Play this day dispatches PlayCollection for Today's songs.
            tagged(scene, "history_play_day:Today")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertTrue(calls.any { it is DesktopCommand.PlayCollection && it.tracks.size == 2 }, "Play this day queues day songs: $calls")

            // Switch to On this PC scope and verify scope isolation & copy.
            tagged(scene, "history_scope:onthispc")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            val pcText = scene.renderedText().joinToString("\n")
            assertTrue("9 plays of songs on this PC, kept on this PC only" in pcText, pcText)
            assertTrue("Local Song" in pcText && "Midnight Harbor" !in pcText, pcText)

            // Open Clear dialog on On this PC scope, pick Today, and confirm scoped ClearHistoryRange.
            tagged(scene, "history_clear_button")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            assertNotNull(tagged(scene, "history_clear_dialog"), "Clear dialog opened")
            val dlgText = scene.renderedText().joinToString("\n")
            assertTrue("Clear On this PC history?" in dlgText && "All 9 plays" in dlgText, dlgText)
            tagged(scene, "history_clear_opt:today")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            tagged(scene, "history_clear_confirm")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            settle(scene)
            val clearCmd = calls.filterIsInstance<DesktopCommand.ClearHistoryRange>().singleOrNull()
            assertNotNull(clearCmd, "ClearHistoryRange dispatched: $calls")
            assertEquals(Scopes.LOCAL, clearCmd.scope)
            assertNotNull(clearCmd.sinceMs, "Today range passes a non-null cutoff")
        } finally { scene.close() }
    } }

    @Test fun searchHides14DayStripAndShowsMatchCount() { withOffscreenUi { ui ->
        val scene = ImageComposeScene(1440, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full), LocalArtworkRepository provides null) {
                    HistoryStage(
                        source = null,
                        accountScope = Scopes.GUEST,
                        accountState = AccountState.SignedOut,
                        accountName = null,
                        avatarKey = null,
                        initialScope = null,
                        dispatch = {},
                        modifier = Modifier.fillMaxSize(),
                        fixtureOverride = fixture().copy(initialQuery = "lantern"),
                    )
                }
            }
        }
        try {
            settle(scene)
            assertNull(tagged(scene, "history_14_days"), "14-day strip hides during search")
            val text = scene.renderedText().joinToString("\n")
            assertTrue("3 plays match \u201clantern\u201d" in text, text)
            assertTrue("Lantern Light" in text && "Midnight Harbor" !in text, text)
        } finally { scene.close() }
    } }
}
