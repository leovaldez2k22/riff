package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Lag audit Fix 5 (27 November 2026): Home shelves are virtualized in the outer LazyColumn. */
class LagFix5LazyHomeTest {
    @Test
    fun offscreenHomeShelvesAreNotComposedUntilScrolledIntoView() = withOffscreenUi { ui ->
        val shelves = (1..18).map { i ->
            ProviderHomeSection(
                title = "Discovery Shelf $i",
                cards = (1..6).map { j ->
                    ProviderHomeCard(
                        title = "Album $i-$j",
                        subtitle = "Artist $j",
                        artworkUrl = null,
                        browseId = "MPRE-$i-$j",
                        kind = CatalogKind.Album,
                    )
                },
            )
        }
        val state = HomeScreenState(PageState.Ready(shelves), emptyList(), null, emptyList(), true, emptyList())
        val scene = ImageComposeScene(1200, 800, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    HomeStage(state, {}, null)
                }
            }
        }
        try {
            repeat(15) { frame ->
                Snapshot.sendApplyNotifications()
                yield()
                scene.render(frame * 16_666_667L).close()
            }
            val text = scene.renderedText()
            assertTrue("Discovery Shelf 1" in text, "First shelf should be visible: $text")
            assertFalse("Discovery Shelf 18" in text, "Far off-screen shelf 18 must stay virtualized: $text")
        } finally {
            scene.close()
        }
    }
}
