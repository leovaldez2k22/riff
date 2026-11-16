package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.PageState
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Recovery R4.13 (vision 2.3, 2.4): Podcasts and Radio. The podcast page with the phone's chip row and end link, and
 * Radio with the LIVE badges on its stations. Offscreen; no provider.
 */
internal object PhaseFourCatalogGallery {
    var output = File("../artifacts/desktop/gallery/phase4")
    val renderTimes = linkedMapOf<String, Long>()

    private val podcasts = listOf(
        ProviderHomeCard("The Daily", "The New York Times", null, browseId = "UC-daily", kind = CatalogKind.Podcast),
        ProviderHomeCard("Hard Fork", "The New York Times", null, browseId = "UC-fork", kind = CatalogKind.Podcast),
        ProviderHomeCard("Science Vs", "Gimlet", null, browseId = "UC-science", kind = CatalogKind.Podcast),
        ProviderHomeCard("Planet Money", "NPR", null, browseId = "UC-money", kind = CatalogKind.Podcast),
        ProviderHomeCard("Radiolab", "WNYC Studios", null, browseId = "UC-radiolab", kind = CatalogKind.Podcast))
    private val episodes = listOf(
        ProviderHomeCard("The Sunday Read", "The Daily", null, videoId = "pod-ep-1", kind = CatalogKind.Episode),
        ProviderHomeCard("A turning point", "Hard Fork", null, videoId = "pod-ep-2", kind = CatalogKind.Episode),
        ProviderHomeCard("The science of sleep", "Science Vs", null, videoId = "pod-ep-3", kind = CatalogKind.Episode))
    private val stations = listOf(
        ProviderHomeCard("Lofi Girl", "Lofi Girl", null, videoId = "live-lofi", kind = CatalogKind.Live),
        ProviderHomeCard("Chillhop Music", "Chillhop", null, videoId = "live-chillhop", kind = CatalogKind.Live),
        ProviderHomeCard("Jazz and Blues Experience", "Jazz", null, videoId = "live-jazz", kind = CatalogKind.Live),
        ProviderHomeCard("Monstercat", "Monstercat", null, videoId = "live-monster", kind = CatalogKind.Live),
        ProviderHomeCard("DW News", "DW News", null, videoId = "live-dw", kind = CatalogKind.Live))

    @Composable
    private fun CatalogDemo(title: String, subtitle: String, chips: List<String>, feed: PageState<ProviderHomeSection>,
        endLink: String, time: LocalDateTime) {
        CompositionLocalProvider(LocalArtworkRepository provides null,
            LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
            RiffTheme(true) {
                val glow = remember { glowFor(time, null, null, Duration.ZERO, GlassQuality.Full) }
                RiffShellSurface({ FixtureTracks.all.first().copy(deckMesh = IntArray(36) { 0xFF151823.toInt() }) },
                    GlassQuality.Full, remember { mutableStateOf(glow) }) {
                    Box(Modifier.fillMaxSize()) {
                        CatalogPage(title, subtitle, chips, 0, {}, feed, {}, DesktopCommand.LoadPublicFeed(true),
                            endLink, {})
                    }
                }
            }
        }
    }

    fun render(): List<File> {
        val files = mutableListOf<File>()
        val day = LocalDateTime.of(2026, 11, 16, 13, 0)
        val night = LocalDateTime.of(2026, 11, 16, 21, 30)
        files += OffscreenGallery.renderScreen("13-catalog/Podcasts-Dark", IntSize(1440, 1400), 1f) {
            CatalogDemo("Podcasts", "Shows and episodes for you", podcastChips,
                PageState.Ready(listOf(ProviderHomeSection("Shows for you", podcasts),
                    ProviderHomeSection("Episodes for you", episodes))), "Find a podcast", night)
        }
        files += OffscreenGallery.renderScreen("13-catalog/Radio-Dark", IntSize(1440, 950), 1f) {
            CatalogDemo("Radio", "Live now on YouTube", radioCategories,
                PageState.Ready(listOf(ProviderHomeSection("Live now", stations))), "Find more live stations", night)
        }
        files += OffscreenGallery.renderScreen("13-catalog/Radio-White", IntSize(1440, 950), 1f) {
            CatalogDemo("Radio", "Live now on YouTube", radioCategories,
                PageState.Ready(listOf(ProviderHomeSection("Live now", stations))), "Find more live stations", day)
        }
        return files
    }
}
