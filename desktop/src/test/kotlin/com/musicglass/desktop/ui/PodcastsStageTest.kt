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

class PodcastsStageTest {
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
    fun podcastsPageShowsLockedGenrePillsStageFilmStripAndControls() {
        val sent = mutableListOf<DesktopCommand>()
        val episodes = listOf(
            Episode("ep-1", "First Broadcast", "Signal Desk", showId = "show-1", seconds = 2700, age = "today"),
            Episode("ep-2", "Second Broadcast", "Night Desk", showId = "show-2", seconds = 1800, age = "yesterday"),
        )
        val override = PodcastGalleryOverride(
            stageEpisodes = episodes,
            stageHeardFraction = 0.3f,
            momentTimeText = "12:00",
            momentRestText = "Chapter 1 \u00b7 33 min left",
            carryOn = listOf(PodcastEpisodeRowData("ep-1", "First Broadcast", "Signal Desk \u00b7 33 min left", heardFraction = 0.3f, episode = episodes[0])),
            rulerMinutes = 45,
            rulerEpisodeLengthsMin = listOf(30, 45),
            rulerFits = listOf(PodcastEpisodeRowData("ep-2", "Second Broadcast", "Night Desk \u00b7 30 min", episode = episodes[1])),
            flowShows = listOf(PodcastShowTile("show-1", "Signal Desk", "Science \u00b7 20 episodes")),
            topicTitle = "Tech",
            topicEpisodes = listOf(PodcastWideEpisode("ep-3", "Chips", "Signal Desk", "40 min", episode = episodes[0])),
        )
        val scene = ImageComposeScene(width = 1600, height = 1000) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalPodcastGalleryOverride provides override) {
                    PodcastsStage(
                        feed = PageState.Ready(emptyList()),
                        dispatch = { sent += it },
                    )
                }
            }
        }
        try {
            scene.render()
            assertNotNull(findTag(scene, "podcast_stage"))
            assertNotNull(findTag(scene, "stage_front"))
            assertNotNull(findTag(scene, "film_strip"))
            assertNotNull(findTag(scene, "stage_moment"))
            assertNotNull(findTag(scene, "stage_listen"))
            assertNotNull(findTag(scene, "stage_watch"))
            assertTrue(hasText(scene, "Podcasts"))
            assertTrue(hasText(scene, "For you"))
            assertTrue(hasText(scene, "True crime"))
            assertTrue(hasText(scene, "From the start"))
            assertTrue(hasText(scene, "Carry on"))

            // Clicking a genre pill requests that category feed.
            val techPill = findTag(scene, "podcast_pill:Tech")
            assertNotNull(techPill)
            techPill!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(sent.any { it is DesktopCommand.LoadPublicFeed && it.category == "Tech" })

            // Clicking Listen plays the front episode as audio; Watch plays it as video.
            sent.clear()
            findTag(scene, "stage_listen")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            val playedAudio = sent.filterIsInstance<DesktopCommand.PlayTrack>().single()
            assertTrue(playedAudio.track.id.contains("ep-1"))
            assertEquals("First Broadcast", playedAudio.track.title)
            assertEquals(false, playedAudio.track.isVideo)

            sent.clear()
            findTag(scene, "stage_watch")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            val playedVideo = sent.filterIsInstance<DesktopCommand.PlayTrack>().single()
            assertTrue(playedVideo.track.id.contains("ep-1"))
            assertEquals(true, playedVideo.track.isVideo)
        } finally {
            scene.close()
        }
    }

    /** Owner's bug round, 10 December 2026: PC3 (arrows between episodes and shows) and PC6 (a recommended show opens). */
    @Test
    fun coverFlowsHaveArrowsAndARecommendedShowOpensItsPage() {
        val sent = mutableListOf<DesktopCommand>()
        val episodes = listOf(
            Episode("ep-1", "First Broadcast", "Signal Desk", showId = "show-1", seconds = 2700, age = "today"),
            Episode("ep-2", "Second Broadcast", "Night Desk", showId = "show-2", seconds = 1800, age = "yesterday"),
        )
        val override = PodcastGalleryOverride(
            stageEpisodes = episodes,
            flowShows = listOf(PodcastShowTile("show-9", "Far Away", "Science"), PodcastShowTile("show-8", "Elsewhere", "History")),
            flowCenterIndex = 0,
        )
        val scene = ImageComposeScene(width = 1600, height = 2400) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalPodcastGalleryOverride provides override) {
                    PodcastsStage(feed = PageState.Ready(emptyList()), dispatch = { sent += it })
                }
            }
        }
        try {
            scene.render()
            assertTrue(hasText(scene, "Next episode"))
            assertTrue(hasText(scene, "Previous episode"))
            assertTrue(hasText(scene, "Next show"))
            sent.clear()
            findTag(scene, "podcast_show_center")!!.config.getOrNull(SemanticsActions.OnClick)!!.action!!.invoke()
            assertTrue(sent.toString(), sent.any { it is DesktopCommand.BrowseProvider && it.id == "show-9" })
        } finally {
            scene.close()
        }
    }

    @Test
    fun podcastShowViewShowsHeaderNewestEpisodeAndEpisodeList() {
        val sent = mutableListOf<DesktopCommand>()
        val newest = Episode("ep-new", "Opening Chapter", "Archive Radio", showId = "show-a", seconds = 3000, age = "today")
        val older = Episode("ep-old", "Earlier Chapter", "Archive Radio", showId = "show-a", seconds = 2400, age = "1 week ago")
        val show = PodcastShowViewState(
            title = "Archive Radio",
            byline = "Host Name \u00b7 Stories",
            about = "Recorded in the field every week.",
            newestTitle = newest.title,
            newestMeta = "Newest \u00b7 50 min \u00b7 today",
            newestHeardFraction = 0.25f,
            newestEpisode = newest,
            episodes = listOf(
                PodcastEpisodeRowData(older.id, older.title, "40 min \u00b7 1 week ago", heardFraction = 0.5f, lengthShare = 0.8f, episode = older),
            ),
        )
        val override = PodcastGalleryOverride(stageEpisodes = listOf(newest, older), showPage = show)
        val scene = ImageComposeScene(width = 1600, height = 1000) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalPodcastGalleryOverride provides override) {
                    PodcastsStage(
                        feed = PageState.Ready(emptyList()),
                        dispatch = { sent += it },
                    )
                }
            }
        }
        try {
            scene.render()
            assertNotNull(findTag(scene, "podcast_show_page"))
            assertNotNull(findTag(scene, "podcast_show_back"))
            assertNotNull(findTag(scene, "show_episode"))
            assertTrue(hasText(scene, "Archive Radio"))
            assertTrue(hasText(scene, "Opening Chapter"))
            assertTrue(hasText(scene, "Episodes"))
            assertTrue(hasText(scene, "Earlier Chapter"))

            findTag(scene, "show_episode")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            val played = sent.filterIsInstance<DesktopCommand.PlayTrack>().single()
            assertTrue(played.track.id.contains("ep-old"))
            assertEquals("Earlier Chapter", played.track.title)
        } finally {
            scene.close()
        }
    }

    @Test
    fun podcastsStageAutoLoadsFeedWhenOpenedEmpty() {
        val sent = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(width = 1280, height = 800) {
            RiffTheme(true) {
                PodcastsStage(
                    feed = PageState.Empty,
                    genre = "For you",
                    dispatch = { sent += it },
                )
            }
        }
        try {
            scene.render()
            assertTrue(sent.any { it is DesktopCommand.LoadPublicFeed && it.podcasts && it.category == "For you" })
        } finally {
            scene.close()
        }
    }
}
