package com.musicglass.personal.watch

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Hashtags, sounds, YouTube's places, films and games: what is read of them, and which addresses lead there. Every answer here is made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchPlacesTest {
    private fun json(text: String) = Json.parseToJsonElement(text)
    @Test fun theGamingPageHasCardsOfItsOwn() {
        fun head(title: String, params: String) = """"header":{"richListHeaderRenderer":{"title":{"runs":[{"text":"$title"}]},"endpoint":{"browseEndpoint":{"browseId":"UCgaming","params":"$params"}}}}"""
        val (page, facts) = readPlace(json("""{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
            {"itemSectionRenderer":{"contents":[{"horizontalCardListRenderer":{"cards":[{"gameCardRenderer":{"game":{"gameDetailsRenderer":{"title":{"simpleText":"Boat race"},"boxArt":{"thumbnails":[{"url":"//yt3.googleusercontent.com/a"}]},"endpoint":{"browseEndpoint":{"browseId":"UCbbbbbbbbbbbbbbbbbbbbbb","params":"EgRsaXZl"}},"liveViewersText":{"runs":[{"text":"266K"}]}}}}}],${head("Top live games", "games")}}}]}},
            {"itemSectionRenderer":{"contents":[{"horizontalCardListRenderer":{"cards":[{"videoCardRenderer":{"videoId":"aaaaaaaaaaa","title":{"runs":[{"text":"Harbour"}]},"bylineText":{"runs":[{"text":"A maker ","navigationEndpoint":{"browseEndpoint":{"browseId":"UCaaaaaaaaaaaaaaaaaaaaaa"}}}]},"metadataText":{"simpleText":"623K views · 1 day ago"},"lengthText":{"simpleText":"10:00"}}}],${head("Trending videos", "trending")}}}]}}]}}}}]}}}"""))
        assertEquals(listOf("Top live games", "Trending videos"), page.shelves.map { it.title }); val game = page.shelves[0].items.single() as WatchChannel; assertEquals("Boat race", game.name); assertTrue(game.subscribers.startsWith("266K"))
        val video = page.shelves[1].items.single() as WatchVideo; assertEquals(listOf("Harbour", "A maker", "UCaaaaaaaaaaaaaaaaaaaaaa", "623K views", "1 day ago", 600, false), listOf(video.title, video.channel, video.channelId, video.views, video.age, video.seconds, video.live))
        assertEquals(mapOf("Top live games" to PlaceRef("UCgaming", "games"), "Trending videos" to PlaceRef("UCgaming", "trending")), facts.all)
    }
    private fun page(text: String?) = (watchLinkOf(text) as? WatchLink.Page)?.route

    @Test fun aHashtagAndASoundAreAskedForAsTheSiteDoes() {
        assertEquals("6gURCgt3b29kd29ya2luZxAAGAE%3D", hashtagRef("woodworking").params); assertEquals("6gURCgt3b29kd29ya2luZxAAGAM%3D", hashtagRef("woodworking", shorts = true).params); assertEquals("6gULCgVkYW5jZRAAGAM%3D", hashtagRef("dance", shorts = true).params)
        assertEquals("8gUeChwSGgoLTHA0YUJjYVFEVUkSC0xwNGFCY2FRRFVJ", soundRef("Lp4aBcaQDUI").params)
    }
    @Test fun aPlaceSurvivesBeingWrittenDown() {
        listOf(PlaceRef("FEx", "a%3D", "Gaming"), PlaceRef("UCx"), PlaceRef("FEx", null, "News"), PlaceRef("FEx", "b")).forEach { assertEquals(it, PlaceRef.of(it.saved)); assertEquals(it, PlaceRef.ofToken(it.asToken)) }
        assertNull(PlaceRef.of("")); assertNull(PlaceRef.ofToken("4qmFsgI"))
    }
    @Test fun linksOpenTheSmallerPages() {
        assertEquals(WatchRoute.More(WatchPageKind.Hashtag, "tea"), page("https://www.youtube.com/hashtag/tea")); assertEquals("tea shorts", page("see https://m.youtube.com/hashtag/tea/shorts?x=1")?.id); assertEquals("café", page("https://youtube.com/hashtag/caf%C3%A9")?.id)
        assertEquals(WatchRoute.More(WatchPageKind.Sound, "aaaaaaaaaaa"), page("https://www.youtube.com/source/aaaaaaaaaaa/shorts")); assertEquals(WatchPageKind.Games, page("https://www.youtube.com/playables")?.page)
        assertEquals(WatchRoute.More(WatchPageKind.Game, "Ugkxabcdefghijkl"), page("https://www.youtube.com/playables/Ugkxabcdefghijkl")); assertEquals(WatchPageKind.Films, page("https://www.youtube.com/feed/storefront")?.page); assertEquals(WatchPageKind.Place, page("https://www.youtube.com/gaming")?.page)
        assertNull(page("https://www.youtube.com/playables/a.b")); assertNull(page("https://www.youtube.com/hashtag/")); assertNull(page("https://music.youtube.com/hashtag/tea")); assertNull(page("https://example.com/hashtag/tea"))
        assertTrue(watchLinkOf("https://www.youtube.com/watch?v=aaaaaaaaaaa") is WatchLink.Video)
    }
    @Test fun channelsAreOpenedByTheirNamesToo() { fun path(link: String) = (watchLinkOf(link) as? WatchLink.Named)?.path
        assertEquals("@boats", path("https://www.youtube.com/@boats")); assertEquals("@boats.and-knots", path("see https://m.youtube.com/@boats.and-knots/videos?x=1")); assertEquals("c/Boats", path("https://youtube.com/c/Boats/featured")); assertEquals("user/boats", path("https://www.youtube.com/user/boats"))
        assertNull(path("https://www.youtube.com/@")); assertNull(path("https://www.youtube.com/c/a%2Fb")); assertNull(path("https://music.youtube.com/@boats")); assertNull(path("https://example.com/@boats")) }
    @Test fun hashtagsAreFoundWhereTheyAreWrittenAndNowhereElse() {
        fun found(text: String) = hashtagsIn(text).map { text.substring(it) }
        assertEquals(listOf("#tea", "#Grün_tee", "#茶"), found("My #tea, (#Grün_tee) and #茶!")); assertEquals(emptyList<String>(), found("We are #1, a#b, https://a.b/#part &#39;x"))
        val went = ArrayList<Any>(); val text = "0:10 #tea https://a.b/#c"; val made = written(text, emptyList(), went::add, went::add); val links = made.getLinkAnnotations(0, text.length); assertEquals(3, links.size)
        links.forEach { link -> (link.item as LinkAnnotation.Clickable).let { it.linkInteractionListener!!.onClick(it) } }; assertEquals(listOf<Any>(10, "https://www.youtube.com/hashtag/tea", "https://a.b/#c"), went)
        val title = tagged("Boil water #tea", Color.White) { went += it }; assertEquals("Boil water #tea", title.text); assertEquals(1, title.getLinkAnnotations(0, title.length).size)
    }
    @Test fun aChannelNamedInATitleByItsHandleIsAWayToIt() {
        fun found(text: String) = mentionsIn(text).map { text.substring(it) }
        assertEquals(listOf("@boats", "@Boats.and-Knots"), found("Remastered @boats and (@Boats.and-Knots)!")); assertEquals(emptyList<String>(), found("write to me@boats.co, @ab or @"))
        val went = ArrayList<Any>(); val title = tagged("Retold by @boats #tea", Color.White) { went += it }
        assertEquals("Retold by @boats #tea", title.text); val links = title.getLinkAnnotations(0, title.length); assertEquals(2, links.size)
        links.forEach { link -> (link.item as LinkAnnotation.Clickable).let { it.linkInteractionListener!!.onClick(it) } }
        assertEquals(listOf<Any>("https://www.youtube.com/@boats", "https://www.youtube.com/hashtag/tea"), went)
    }
    @Test fun aHashtagTheSiteMadeALinkOfKeepsItsAddress() {
        val links = linksIn(json("""{"content":"#tea","commandRuns":[{"startIndex":0,"length":4,"onTap":{"innertubeCommand":{"commandMetadata":{"webCommandMetadata":{"url":"/hashtag/tea"}},"browseEndpoint":{"browseId":"FEhashtag"}}}}]}"""))
        assertEquals(listOf(WatchTextLink(0, 4, "https://www.youtube.com/hashtag/tea")), links); assertEquals(1, written("#tea", links, {}, {}).getLinkAnnotations(0, 4).size)
    }
    @Test fun theGuideSaysWherePlacesAreAndLeavesOutWhatIsNone() {
        fun entry(title: String, sign: String, id: String) = """{"guideEntryRenderer":{"formattedTitle":{"simpleText":"$title"},"icon":{"iconType":"$sign"},"navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}"""
        val guide = readGuide(json("""{"items":[{"guideSectionRenderer":{"items":[${entry("Mine", "CLAPPERBOARD", "FEmine")},${entry("Later", "WATCH_LATER", "VLWL")}]}},
            {"guideSectionRenderer":{"items":[${entry("Gaming", "GAMING_LOGO_CAIRO", "UCnew")},{"guideCollapsibleEntryRenderer":{"expandableItems":[${entry("Live", "LIVE_CAIRO", "UClive")},${entry("Charts", "TRENDING_UP", "FEcharts")},${entry("Memberships", "SPONSORSHIP_STAR", "FEchannel_memberships")}]}}]}}]}"""))
        assertEquals(listOf(PlaceKind.Gaming, PlaceKind.Live, null), guide.map { it.kind }); val places = placesOf(guide); assertEquals(PlaceKind.entries.size + 1, places.size)
        assertEquals("UCnew  Gaming", places.first { it.tag == "Gaming" }.route.id); assertEquals("FEcharts", places.last().route.id); assertEquals(WatchPageKind.Films, places.first { it.tag == "Movies" }.route.page); assertEquals(emptyList<GuidePlace>(), readGuide(json("{}")))
    }
    @Test fun aPlaceHasItsNameItsTabsAndTheWayToAllOfAShelf() {
        val (page, facts) = readPlace(json("""{"header":{"pageHeaderRenderer":{"pageTitle":"#tea","content":{"pageHeaderViewModel":{"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"4K videos"}}]}]}}}}}},
            "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"title":"Browse","selected":true,"endpoint":{"browseEndpoint":{"browseId":"FEx","params":"one"}},"content":{"sectionListRenderer":{"contents":[
            {"shelfRenderer":{"title":{"runs":[{"text":"New films"}]},"endpoint":{"browseEndpoint":{"browseId":"FEx","params":"all"}},"content":{"horizontalMovieListRenderer":{"items":[{"gridMovieRenderer":{"videoId":"aaaaaaaaaaa","title":{"runs":[{"text":"A film"}]},"lengthText":{"simpleText":"1:40:00"},"metadata":{"simpleText":"Drama"},
            "thumbnail":{"thumbnails":[{"url":"https://p.example/1.jpg","width":2}]},"badges":[{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_YPC","label":"Buy or rent"}},{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_SIMPLE","label":"12"}}]}}]}}}}]}}}},
            {"tabRenderer":{"title":"Live","endpoint":{"browseEndpoint":{"browseId":"FEx","params":"two"}}}}]}}}"""))
        assertEquals("#tea", facts.name); assertEquals("4K videos", facts.line); assertEquals(listOf("Browse", "Live"), facts.tabs.map { it.title }); assertEquals(PlaceRef("FEx", "all"), facts.all["New films"])
        val film = page.items.single() as WatchPlaylist; assertTrue(film.upright); assertEquals("Drama · 12 · 1:40:00", film.channel); assertEquals("Buy or rent", film.count); assertEquals(WatchPage() to PlaceFacts(), readPlace(json("{}")))
    }
    @Test fun gamesAndHashtagsAmongOtherThings() {
        val game = readGame(json("""{"title":"Blocks","metadataText":"2M plays","genre":"Puzzle","image":{"sources":[{"url":"https://p.example/2.jpg","width":1}]},"onTap":{"innertubeCommand":{"commandMetadata":{"webCommandMetadata":{"url":"/playables/Ugkxabcdefghijkl?x=1"}}}}}"""))!!
        assertEquals("game:Ugkxabcdefghijkl", game.id); assertNull(readGame(json("""{"title":"Blocks"}""")))
        val tile = readPage(json("""{"contents":[{"hashtagTileRenderer":{"hashtag":{"simpleText":"#tea"},"hashtagInfoText":{"simpleText":"4K videos"}}}]}""")).items.single() as WatchPlaylist
        assertEquals("hashtag:tea", tile.id); assertTrue(tile.special); assertFalse(tile.upright); assertFalse(WatchPlaylist("PLx", "Mine").special)
    }
    @Test fun whatATestBuildSaysOfAnAnswerHoldsNumbersAndNoWords() {
        val page = WatchPage(listOf(WatchShelf("Secret shelf", listOf(WatchVideo("aaaaaaaaaaa", "Secret"), WatchPlaylist("hashtag:secret", "#secret"), WatchPlaylist("film:bbbbbbbbbbb", "Secret"))), WatchShelf("", listOf(WatchVideo("ccccccccccc", "Secret")))), "secret", listOf(WatchTopic("Secret", "secret")))
        assertEquals("shelves=2 films=1 hashtags=1 videos=2 topics=1 more=true", countsOf(page)); assertEquals("shelves=0 topics=0 more=false", countsOf(WatchPage()))
    }
    @Test fun aGameStaysWithYouTube() {
        assertEquals(GameWay.Here, gameWay("https://m.youtube.com/playables/x", whole = true, tapped = false)); assertEquals(GameWay.Nowhere, gameWay("https://ads.example/x", whole = true, tapped = false)); assertEquals(GameWay.Outside, gameWay("https://ads.example/x", whole = true, tapped = true))
        assertEquals(GameWay.Nowhere, gameWay("intent://x#Intent;end", whole = true, tapped = true)); assertEquals(GameWay.Here, gameWay("https://game.example/x", whole = false, tapped = false)); assertEquals(GameWay.Nowhere, gameWay("file:///x", whole = false, tapped = false)); assertEquals(GameWay.Nowhere, gameWay("https://youtube.com.example/x", whole = true, tapped = false))
        // The window has the cookies Riff is signed in with.
        listOf("https://www.youtube.com/logout", "https://m.youtube.com/logout?x=1").forEach { assertEquals(GameWay.Nowhere, gameWay(it, whole = true, tapped = false)); assertEquals(GameWay.Nowhere, gameWay(it, whole = true, tapped = true)) }
        assertEquals(GameWay.Nowhere, gameWay("https://www.youtube.com/signin?authuser=1", whole = true, tapped = true)); assertEquals(GameWay.Here, gameWay("https://www.youtube.com/signin?next=x", whole = true, tapped = false))
        assertTrue(isGameId("Ugkxabcdefghijkl")); assertFalse(isGameId("../watch?v=1")); assertFalse(isGameId(""))
    }
    @Test fun theSoundOfAShortAndThePageOfIt() {
        assertEquals(ShortSound("A song", "https://p.example/3.jpg"), readShortSound(json("""{"overlay":{"x":[{"pivotButtonViewModel":{"thumbnail":{"sources":[{"url":"https://p.example/3.jpg"}]},"soundAttributionTitle":{"content":"A song"}}}]}}"""))); assertEquals(ShortSound(), readShortSound(json("{}")))
        val (page, facts) = readSoundPage(json("""{"header":{"pageHeaderRenderer":{"content":{"pageHeaderViewModel":{"title":{"dynamicTextViewModel":{"text":{"content":"A song"},"rendererContext":{"onTap":{"watchEndpoint":{"videoId":"bbbbbbbbbbb"}}}}},"metadata":{"contentMetadataViewModel":{"metadataRows":[
            {"metadataParts":[{"avatarStack":{"avatarStackViewModel":{"text":{"content":"@Rosa"},"rendererContext":{"browseEndpoint":{"browseId":"UCrosa"}}}}}]},{"metadataParts":[{"text":{"content":"93K Shorts"}}]}]}}}}}},
            "onResponseReceivedActions":[{"reloadContinuationItemsCommand":{"continuationItems":[{"richItemRenderer":{"content":{"shortsLockupViewModel":{"accessibilityText":"Tea, hot, 6 million views - play Short","onTap":{"innertubeCommand":{"reelWatchEndpoint":{"videoId":"ccccccccccc"}}}}}}}]}}]}"""))
        assertEquals(SoundFacts("A song", "@Rosa", "UCrosa", null, "93K Shorts", "bbbbbbbbbbb"), facts); assertEquals("Tea, hot", (page.items.single() as WatchShort).title)
        assertEquals("Tea", shortName("Tea, 1,234 views - play Short")); assertEquals("Only a name", shortName("Only a name")); assertNull(readSoundPage(json("{}")).second)
    }
    @Test fun onlyAFilmsOwnTrailerCounts() {
        val right = WatchVideo("aaaaaaaaaaa", "The Tea House | Official Trailer", seconds = 130); val found = listOf(WatchVideo("bbbbbbbbbbb", "The Tea House full film", seconds = 6000), WatchVideo("ccccccccccc", "Another Trailer", seconds = 90), right)
        assertEquals(right, trailerAmong(found, "The Tea House")); assertNull(trailerAmong(found, "Coffee")); assertEquals(listOf("ddddddddddd"), readTrailer(json("""{"playabilityStatus":{"errorScreen":{"playerLegacyDesktopYpcTrailerRenderer":{"trailerVideoId":"ddddddddddd"}}}}""")))
    }
    @Test fun aFeedOfHomeWithoutATokenIsStillATopic() {
        val topics = readTopics(json("""{"contents":{"feedFilterChipBarRenderer":{"contents":[{"chipCloudChipRenderer":{"text":{"simpleText":"All"},"isSelected":true}},{"chipCloudChipRenderer":{"text":{"simpleText":"Calm things"},"navigationEndpoint":{"browseEndpoint":{"browseId":"FEwhat_to_watch","params":"mine"}}}},{"chipCloudChipRenderer":{"text":{"simpleText":"Music"},"navigationEndpoint":{"continuationCommand":{"token":"M"}}}}]}}}"""))
        assertEquals(listOf(null, "place:FEwhat_to_watch mine", "M"), topics.map { it.token })
    }
}
