package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Owner, 11 December 2026: a song's title alone ("after dark", "everything is romantic") missed the song meant. */
class SearchTitleRescueTest {
    private fun song(id: String, title: String, by: String) = ProviderHomeCard(title, by, null, videoId = id)
    private fun artist(name: String) = ProviderHomeCard(name, "Artist", null, browseId = "UC$name", kind = CatalogKind.Artist)
    private fun album(name: String, by: String) = ProviderHomeCard(name, "Album • $by", null, browseId = "MPRE$name", kind = CatalogKind.Album)

    private val kitty = song("kitty", "After Dark", "Song • Mr.Kitty • Time • 4:17")
    private val charli = song("charli", "Everything is romantic", "Song • Charli xcx • BRAT • 3:23")

    private class Calls { val asked = mutableListOf<String>() }

    private fun rescue(query: String, cards: List<ProviderHomeCard>, suggestions: List<String>?, songs: Map<String, List<ProviderHomeCard>> = emptyMap(),
        videos: List<ProviderHomeCard>? = null, known: Set<String> = emptySet(), calls: Calls = Calls(), suggestionsOn: Boolean = true) = runBlocking {
        rescueTitleSearch(query, cards, known,
            suggest = if (suggestionsOn) ({ calls.asked += "suggest:$it"; suggestions }) else null,
            songs = { calls.asked += "songs:$it"; songs[it] },
            videos = { calls.asked += "videos:$it"; videos })
    }

    @Test fun titlesCompareWithoutCaseAccentsBracketsFeaturingOrPunctuation() {
        assertEquals(titleKey("after dark"), titleKey("After Dark (Official Audio)"))
        assertEquals(titleKey("after dark"), titleKey("After-Dark!"))
        assertEquals(titleKey("everything is romantic"), titleKey("Everything is romantic feat. Caroline Polachek"))
        assertEquals(titleKey("everything is romantic"), titleKey("Everything Is Romantic (feat. Caroline Polachek)"))
        assertEquals(titleKey("cafe"), titleKey("Café [Remastered]"))
        assertTrue(matchesTitle(kitty, "AFTER DARK!"))
        assertTrue(matchesTitle(kitty, "after dark mr kitty"))
        assertTrue(matchesTitle(kitty, "mr kitty after dark"))
        assertFalse(matchesTitle(kitty, "after dark asian kung fu"))
        assertFalse(matchesTitle(song("x", "After Dark Hours", "Song • A"), "after dark"))
        assertFalse(matchesTitle(song("x", "Darkness", "Song • After Dark Band"), "after dark"))
        assertTrue(matchesTitle(song("x", "Mr.Kitty - After Dark", "Video • Mr.Kitty"), "after dark"))
    }

    @Test fun theSuggestionNamingTheArtistIsUsedNotAVersion() {
        val suggestions = listOf("after dark lyrics", "after dark slowed", "after dark mr kitty", "after dark asian kung fu")
        assertEquals("after dark mr kitty", titleRescueQuery(suggestions, "After Dark"))
        assertNull(titleRescueQuery(listOf("after dark lyrics", "before dark"), "after dark"))
        assertNull(titleRescueQuery(listOf("after dark"), "after dark"))
    }

    @Test fun afterDarkFindsMrKittyThroughTheSuggestion() {
        val shown = listOf(song("y", "Darkness", "Song • Y"), artist("Dark"), song("z", "After the Dark", "Song • Z"))
        val calls = Calls()
        val result = rescue("after dark", shown, listOf("after dark lyrics", "after dark mr kitty"),
            mapOf("after dark mr kitty" to listOf(kitty, song("k2", "Kitty", "Song • Mr.Kitty"))), calls = calls)
        assertEquals(listOf("kitty", "y", null, "z"), result.map { it.videoId })
        // Two extra requests: the suggestions and the suggested search. The Videos answer was not needed.
        assertEquals(listOf("suggest:after dark", "songs:after dark mr kitty"), calls.asked)
    }

    @Test fun everythingIsRomanticFindsCharliXcxInTheVideosWhenNoSongHasTheTitle() {
        val shown = listOf(song("a", "Romantic", "Song • A"), artist("Everything Everything"))
        val video = song("charliVideo", "Charli xcx - Everything is romantic (official audio)", "Video • Charli xcx")
        val plain = song("charliAudio", "Everything is romantic (Official Audio)", "Video • Charli xcx • 1.2M views")
        val calls = Calls()
        // The suggestions name no artist, so the Videos answer is asked (still two extra requests).
        val result = rescue("everything is romantic", shown, listOf("everything is romantic lyrics"),
            videos = listOf(song("n", "Nothing", "Video • N"), plain, video), calls = calls)
        assertEquals(listOf("charliAudio", "charliVideo", "a"), result.take(3).map { it.videoId })
        assertEquals(listOf("suggest:everything is romantic", "videos:everything is romantic"), calls.asked)
        assertEquals(4, result.size, "the two shown rows and the two title-matching videos; the unrelated video is not added")
    }

    @Test fun neverMoreThanTwoExtraRequests() {
        val shown = listOf(song("y", "Darkness", "Song • Y"))
        val calls = Calls()
        // The suggested search finds nothing; the Videos answer would be a third request, so it is not asked.
        assertSame(shown, rescue("after dark", shown, listOf("after dark mr kitty"), songs = mapOf("after dark mr kitty" to emptyList()),
            videos = listOf(kitty), calls = calls))
        assertEquals(listOf("suggest:after dark", "songs:after dark mr kitty"), calls.asked)
    }

    @Test fun nothingIsAskedOrMovedWhenTheTitleIsAlreadyShown() {
        val shown = listOf(song("b", "Brat", "Song • Charli xcx"), charli)
        val calls = Calls()
        val result = rescue("everything is romantic", shown, listOf("everything is romantic charli xcx"), calls = calls)
        assertSame(shown, result)
        assertTrue(calls.asked.isEmpty())
    }

    @Test fun anArtistOrAlbumTypedByNameLeavesTheAnswerAlone() {
        val calls = Calls()
        val shown = listOf(artist("Mr.Kitty"), song("k2", "Kitty", "Song • Mr.Kitty"))
        assertSame(shown, rescue("mr kitty", shown, listOf("mr kitty after dark"), calls = calls))
        val albumFirst = listOf(album("BRAT", "Charli xcx"), song("x", "360", "Song • Charli xcx"))
        assertSame(albumFirst, rescue("brat", albumFirst, listOf("brat charli xcx"), calls = calls))
        assertTrue(calls.asked.isEmpty())
    }

    @Test fun aFailedRequestLeavesTheAnswerAsItWas() {
        val shown = listOf(song("y", "Darkness", "Song • Y"))
        assertSame(shown, rescue("after dark", shown, null, videos = null))
        assertSame(shown, rescue("after dark", shown, listOf("after dark mr kitty"), songs = emptyMap(), videos = null))
    }

    @Test fun withSuggestionsOffOnlyTheVideosAnswerIsAsked() {
        val shown = listOf(song("y", "Darkness", "Song • Y"))
        val calls = Calls()
        val result = rescue("after dark", shown, listOf("after dark mr kitty"), videos = listOf(kitty), calls = calls, suggestionsOn = false)
        assertEquals(listOf("kitty", "y"), result.map { it.videoId })
        assertEquals(listOf("videos:after dark"), calls.asked)
    }

    @Test fun aSongThisPcKnowsGoesFirstAmongTitleMatchesAndNothingIsDropped() {
        val shown = listOf(song("y", "Darkness", "Song • Y"))
        val other = song("other", "After Dark", "Video • Someone Else")
        val result = rescue("after dark", shown, null, videos = listOf(other, kitty), known = setOf("kitty"))
        assertEquals(listOf("kitty", "other", "y"), result.map { it.videoId })
        assertEquals((shown + other + kitty).map { it.videoId }.toSet(), result.map { it.videoId }.toSet())
    }

    @Test fun aSingleLetterIsNeverRescued() {
        val shown = listOf(song("y", "Darkness", "Song • Y"))
        val calls = Calls()
        assertSame(shown, rescue("a", shown, listOf("a ha"), calls = calls))
        assertTrue(calls.asked.isEmpty())
    }
}
