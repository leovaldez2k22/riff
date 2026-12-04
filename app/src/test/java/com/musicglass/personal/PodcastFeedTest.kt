package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 0.46.0, item 5: what stands on the Podcasts page, and the ruler's choices. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PodcastFeedTest {
    private fun e(id: String, show: String? = "MPSP1", minutes: Int = 30) = Episode(id.padEnd(11, 'x'), "Episode $id", show.orEmpty(), show, seconds = minutes * 60)
    private fun shelf(title: String, vararg episodes: Episode) = ProviderHomeSection(title, episodes.map { it.card() })
    private fun show(id: String) = PodcastShow(id, id, "", "https://example.com/$id").card

    @Test fun aCardAndItsEpisodeSayTheSame() { val one = e("a").copy(picture = "p", views = "81K views", age = "2d ago", about = "0:00 Start"); assertEquals(one, one.card().episode()) }
    @Test fun theStageHasTheNewestOfEachShow() {
        val shelves = listOf(ProviderHomeSection("Shows", listOf(show("MPSP2"), show("MPSP1"))), shelf("Tech", e("a"), e("b"), e("c", "MPSP3")))
        val parts = podcastParts(shelves, mapOf("MPSP2" to listOf(e("new", "MPSP2"), e("old", "MPSP2"))))
        assertEquals(listOf("MPSP2", "MPSP1", "MPSP3"), parts.showIds)
        assertEquals(listOf("new", "a", "c").map { it.padEnd(11, 'x') }, parts.front.map { it.id })
        assertEquals(listOf("Tech"), parts.topics.map { it.first }); assertEquals(5, parts.all.size) }
    @Test fun aShowNotAskedYetHasNoPlaceAndAnEmptyFeedHasNone() { assertTrue(podcastParts(listOf(ProviderHomeSection("Shows", listOf(show("MPSP2")))), emptyMap()).front.isEmpty()); assertEquals(PodcastParts(), podcastParts(emptyList(), emptyMap())) }
    @Test fun episodesWithoutAShowStillFillTheStage() { assertEquals(2, podcastParts(listOf(shelf("Tech", e("a", null), e("b", null))), emptyMap()).front.size) }
    @Test fun oneWithoutALengthIsNotOnTheRuler() { assertEquals(1, podcastParts(listOf(shelf("Tech", e("a"), e("b", minutes = 0))), emptyMap()).all.size) }

    @Test fun theRulerTakesTheLongestThatFitFromDifferentShows() {
        val all = listOf(e("a", "MPSP1", 44), e("b", "MPSP1", 43), e("c", "MPSP2", 20), e("d", "MPSP3", 10), e("long", "MPSP4", 90))
        assertEquals(listOf(44, 20, 10), rulerPicks(all, 45).map { it.seconds / 60 }); assertEquals(4, rulerFits(all, 45))
        assertEquals(listOf(10), rulerPicks(all, 12).map { it.seconds / 60 }); assertTrue(rulerPicks(all, 5).isEmpty()); assertEquals(0, rulerFits(all, 5)) }
    @Test fun withFewShowsOneMayGiveSeveral() { assertEquals(listOf(44, 43, 42), rulerPicks(listOf(e("a", minutes = 44), e("b", minutes = 43), e("c", minutes = 42)), 60).map { it.seconds / 60 }) }
    @Test fun halfAMinuteOverStillFits() { assertEquals(1, rulerPicks(listOf(e("a").copy(seconds = 30 * 60 + 30)), 30).size); assertEquals(0, rulerPicks(listOf(e("a").copy(seconds = 30 * 60 + 31)), 30).size) }
    @Test fun lengthsAreWritten() { assertEquals("28 min", episodeSpan(28 * 60)); assertEquals("1 min", episodeSpan(5)); assertEquals("2 h", episodeSpan(7200)) }
    @Test fun theTextLosesItsChapters() { val about = "What it is about.\n\nMore.\n\nChapters:\n0:00 Start\n5:00 End"; assertEquals("What it is about.\n\nMore.", aboutWithout(about, chapters(about, 600_000))); assertEquals("Only words at 5:00", aboutWithout("Only words at 5:00", emptyList())) }
}
