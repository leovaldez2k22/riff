package com.musicglass.personal.watch

import org.junit.Assert.assertEquals
import org.junit.Test

/** Who stands among the subscriptions, and which searches stand in the search field's list. */
class WatchFollowedTest {
    private fun channel(id: String, subscribed: Boolean? = null) = WatchChannel(id, "Channel $id", subscribed = subscribed)
    private fun video(id: String, channelId: String?, vararg makers: String) = WatchVideo(id, "Video $id", channelId = channelId, makers = makers.toList())

    @Test fun channelsYouTubeRecommendsAreNotSubscriptions() {
        val page = listOf(channel("a", true), channel("b", false), channel("c"), channel("a", true)); assertEquals(listOf("a"), trulyFollowed(page, emptyMap()).map { it.id })
        assertEquals("What was done here since counts first", listOf("b"), trulyFollowed(page, mapOf("a" to false, "b" to true)).map { it.id })
        assertEquals("Where YouTube says nothing, all of them are", listOf("a", "b"), trulyFollowed(listOf(channel("a"), channel("b")), emptyMap()).map { it.id })
    }
    @Test fun aVideoOfSeveralMakersBelongsToTheOneThatIsFollowed() {
        val page = WatchPage(listOf(WatchShelf("", listOf(video("1", "x", "x", "a"), video("2", "a"), video("3", "y"))), WatchShelf("Recommended", listOf(video("4", "y")))))
        val whole = page.ofFollowed(listOf(channel("a")), whole = true); assertEquals(listOf("1" to "a", "2" to "a", "3" to "y"), whole.videos.map { it.id to it.channelId }); assertEquals(1, whole.shelves.size)
        assertEquals("Nothing goes while the list is still coming", 4, page.ofFollowed(listOf(channel("a")), whole = false).videos.size); assertEquals(page, page.ofFollowed(emptyList(), whole = true))
    }
    @Test fun nobodyWritesOnlyBecauseTheyMadeSomethingTogether() {
        assertEquals(listOf("a", "b"), writersOf(listOf(video("1", "x", "x", "a"), video("2", "a", "a", "x"), video("3", "b"), video("4", null)), listOf(channel("a"))))
    }
    @Test fun searchesOfThePhoneAndTheAccountAreOneListInOrder() {
        assertEquals(listOf("new", "Both", "old"), mergedWords(listOf("new", "both"), listOf("Both", "old"))); assertEquals(listOf("x", "new", "Both", "last", "y"), mergedWords(listOf("new", "both", "last"), listOf("x", "Both", "y")))
        assertEquals(listOf("a", "b"), mergedWords(listOf("a"), listOf("b"))); assertEquals(listOf("a"), mergedWords(listOf("a"), emptyList())); assertEquals(2, mergedWords(listOf("a"), listOf("b", "c"), most = 2).size)
    }
}
