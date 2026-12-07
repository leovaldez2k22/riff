package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Redesign v2 T3.5: Charts page rendering, country selection, Play all, and §8 movement omission. */
class ChartsStageTest {
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
    }

    private suspend fun settle(scene: ImageComposeScene, frames: Int = 12) {
        var f = 0L
        repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++f * 16_666_667).close() }
    }

    @Test
    fun chartsPageRendersHeroRowsAndCountryPickerDispatchesSetChartsCountry() = withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>()
        val data = ChartsData(
            countryCode = "IN",
            countryName = "India",
            updatedSubtitle = "This week",
            topSongs = listOf(
                ChartEntry(1, ProviderHomeCard("Alpha", "Artist A", null, videoId = "vid00000001"), ChartMove.Same, "10M plays", "2nd week at number one"),
                ChartEntry(2, ProviderHomeCard("Beta", "Artist B", null, videoId = "vid00000002"), ChartMove.Up(3), "8M plays"),
                ChartEntry(3, ProviderHomeCard("Gamma", "Artist C", null, videoId = "vid00000003"), ChartMove.New, "6M plays"),
            ),
            countries = DEFAULT_CHART_COUNTRIES,
        )
        val scene = ImageComposeScene(1600, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    ChartsStage(ChartsScreenState(data), dispatch = { commands += it })
                }
            }
        }
        try {
            settle(scene)
            val text = scene.renderedText().joinToString("\n")
            assertTrue("Charts" in text, text)
            assertTrue("Alpha" in text, text)
            assertTrue("Beta" in text, text)
            assertTrue("NEW" in text, text)

            val pill = assertNotNull(nodes(scene).firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "charts_country_pill" })
            pill.config[SemanticsActions.OnClick].action?.invoke()
            settle(scene)

            val jp = assertNotNull(nodes(scene).firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "charts_country_option:JP" })
            jp.config[SemanticsActions.OnClick].action?.invoke()
            settle(scene)
            assertTrue(commands.any { it == DesktopCommand.SetChartsCountry("JP") }, "Expected SetChartsCountry(JP), got $commands")
        } finally {
            scene.close()
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test
    fun chartsHidesMovementAndOptionalMetadataWhenProviderOmitsThem() = withOffscreenUi { ui ->
        val data = ChartsData(
            countryCode = "ZZ",
            countryName = "Global",
            updatedSubtitle = null,
            topSongs = listOf(
                ChartEntry(1, ProviderHomeCard("First Song", "Solo", null, videoId = "vid00000011"), move = null, statText = null, numberOneLine = null),
                ChartEntry(2, ProviderHomeCard("Second Song", "Duo", null, videoId = "vid00000012"), move = null, statText = null),
            ),
        )
        val scene = ImageComposeScene(1600, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    ChartsStage(ChartsScreenState(data), dispatch = {})
                }
            }
        }
        try {
            settle(scene)
            val text = scene.renderedText().joinToString("\n")
            assertTrue("First Song" in text)
            assertTrue("Second Song" in text)
            assertFalse("NEW" in text, "No invented NEW badge")
            assertFalse("\u2013" in text, "No invented unchanged dash when move is null")
            assertFalse("updated" in text.lowercase(), "No invented update date")
            assertEquals("Global", chartCountryName("ZZ"))
        } finally {
            scene.close()
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
