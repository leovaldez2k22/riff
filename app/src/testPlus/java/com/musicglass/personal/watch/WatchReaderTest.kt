package com.musicglass.personal.watch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Read from YouTube's own answers of 23 December 2026, signed out, cut down by tmp/yt/fixtures.py. */
class WatchReaderTest {
    private fun answer(name: String): JsonElement = Json.parseToJsonElement(javaClass.getResource("/watch/$name.json")!!.readText())

    @Test fun aSignedOutHomeIsEmptyAndDoesNotFail() {
        assertEquals(emptyList<WatchItem>(), readPage(answer("home")).items)
        assertEquals(WatchPage(), readPage(JsonNull))
    }

    @Test fun aSearchHasVideosWithEverythingShownUnderThem() {
        val found = readSearch(answer("search")); val video = found.page.videos.first()
        assertEquals("cMNH4nmOims", video.id); assertEquals("Licet Studios", video.channel); assertEquals("UCoc16w6cfFa8UKMwaMx1GWQ", video.channelId)
        assertEquals("24M views", video.views); assertEquals("6 years ago", video.age); assertEquals(603, video.seconds)
        assertFalse(video.live); assertEquals(listOf("4K", "CC"), video.marks); assertNotNull(video.avatar)
        assertNotNull("more results can be asked for", found.page.next); assertNull(found.correction)
        assertTrue(found.page.items.any { it is WatchShort })
    }

    @Test fun nothingIsListedTwice() = listOf("search", "channel", "next").forEach { name ->
        val keys = (if (name == "next") readDetails(answer(name), "aqz-KE-bpKQ")!!.related else readPage(answer(name))).items.map { it.key }
        assertEquals(name, keys.distinct(), keys)
    }

    @Test fun aLiveVideoIsMarkedAndHasNoLength() {
        val live = readSearch(answer("search_live")).page.videos.first()
        assertTrue(live.live); assertEquals(0, live.seconds); assertEquals("977 watching", live.views)
        assertFalse("LIVE is not a mark as well", "LIVE" in live.marks)
    }

    @Test fun aTypingMistakeGivesWhatWasMeant() =
        assertEquals(WatchCorrection("selling strom", shown = false), readSearch(answer("search_typo")).correction)

    @Test fun aChannelIsFoundByName() {
        val channel = readSearch(answer("search_channel")).page.items.filterIsInstance<WatchChannel>().first()
        assertEquals("Veritasium", channel.name); assertEquals("@veritasium", channel.handle); assertEquals("21.5M subscribers", channel.subscribers)
        assertTrue(channel.avatar!!.startsWith("https://"))
    }

    @Test fun aChannelsHomeKeepsItsRows() {
        val page = readChannel(answer("channel"), "UCBR8-60-B28hp2BmDPdntcQ")!!
        assertEquals("YouTube", page.channel.name); assertEquals("@YouTube", page.channel.handle); assertEquals("46.9M subscribers", page.channel.subscribers)
        assertTrue(page.tabs.map { it.title }.containsAll(listOf("Home", "Videos"))); assertTrue(page.tabs.first { it.title == "Home" }.selected)
        assertTrue(page.page.shelves.count { it.title.isNotBlank() } >= 2)
    }

    @Test fun aChannelsVideosCarryItsName() {
        val page = readChannel(answer("channel_videos"), "UCBR8-60-B28hp2BmDPdntcQ")!!.page
        assertTrue(page.videos.isNotEmpty()); assertNotNull(page.next)
        page.videos.forEach { video -> assertTrue(video.title, video.channel.isNotBlank()); assertTrue(video.title, video.views.isNotBlank() && video.age.isNotBlank() && video.seconds > 0) }
    }

    @Test fun aChannelsShortsAreShorts() {
        val page = readChannel(answer("shorts_channel"), "UCBR8-60-B28hp2BmDPdntcQ")!!.page
        val shorts = page.items.filterIsInstance<WatchShort>()
        assertEquals(page.items.size, shorts.size); assertTrue(shorts.isNotEmpty() && shorts.all { it.title.isNotBlank() && it.views.isNotBlank() && it.channelId != null })
    }

    @Test fun aPlaylistListsItsVideos() = assertTrue(readPage(answer("playlist")).videos.let { list -> list.size >= 4 && list.all { it.seconds > 0 && it.channel.isNotBlank() } })

    @Test fun theVideoPageHasItsPartsAndWhatToWatchNext() {
        val page = readDetails(answer("next"), "aqz-KE-bpKQ")!!
        assertEquals("Big Buck Bunny 60fps 4K - Official Blender Foundation Short Film", page.video.title); assertEquals("23M views", page.video.views)
        assertEquals("Blender", page.channel!!.name); assertEquals("1.26M subscribers", page.channel!!.subscribers); assertEquals("111K", page.likes); assertEquals("5.2K", page.talk)
        assertTrue(page.description.isNotBlank()); assertNotNull(page.comments); assertNull(page.chat); assertFalse(page.video.live)
        assertEquals(3, page.related.videos.size); assertNotNull(page.related.next); assertTrue(page.related.videos.all { it.channel.isNotBlank() }); assertEquals("3M views", page.related.videos.first().views); assertEquals("1 year ago", page.related.videos.first().age)
    }

    @Test fun theOrdersOfTheCommentsComeWithThePage() {
        val page = readDetails(json("""{"contents":{"videoPrimaryInfoRenderer":{"title":{"simpleText":"T"}}},"engagementPanels":[{"engagementPanelSectionListRenderer":{"panelIdentifier":"engagement-panel-comments-section","header":{"engagementPanelTitleHeaderRenderer":{"contextualInfo":{"runs":[{"text":"9.8K"}]},"menu":{"sortFilterSubMenuRenderer":{"subMenuItems":[{"title":"Top","selected":true,"serviceEndpoint":{"continuationCommand":{"token":"a"}}},{"title":"Newest","selected":false,"serviceEndpoint":{"continuationCommand":{"token":"b"}}}]}}}}}}]}"""), "abcdefghijk")!!
        assertEquals("9.8K", page.talk); assertEquals(listOf("Top" to "a", "Newest" to "b"), page.talkOrders.map { it.title to it.token }); assertTrue(page.talkOrders.first().selected)
    }
    @Test fun aLiveVideoHasItsChat() {
        val page = readDetails(answer("next_live"), "lT3xVtEeJyg")!!
        assertTrue(page.video.live); assertNotNull(page.chat)
    }

    @Test fun aVideoOfSeveralChannelsNamesThemAll() {
        val page = readDetails(answer("next_together"), "tWYsfOSY9vY")!!
        assertEquals("MrBeast and Mark Rober", page.channel!!.name); assertEquals("UCX6OQ3DkcsbYNE6H8uQQuVA", page.channel!!.id); assertNotNull(page.channel!!.avatar); assertEquals(page.channel!!.name, page.video.channel)
        assertEquals("MrBeast", page.makers.first().name); assertTrue(page.makers.size > 1); assertEquals("@MrBeast", page.makers.first().handle); assertTrue(page.makers.all { it.id.startsWith("UC") && it.avatar != null && it.subscribers.isNotBlank() })
        assertEquals(100, page.heat.size); assertEquals(1f, page.heat.first().part)
    }
    @Test fun theNextPlaceMostLookAtIsAheadAndStandsOut() {
        val heat = listOf(1f, .3f, .2f, .7f, .4f, .3f, .4f, .5f, .2f).mapIndexed { i, part -> WatchHeat(i * 30_000L, (i + 1) * 30_000L, part) }
        assertEquals(90_000L, heat.ahead(0)); assertEquals("Too near to be worth it", 210_000L, heat.ahead(80_000)); assertNull(heat.ahead(220_000)); assertNull(emptyList<WatchHeat>().ahead(0))
    }
    @Test fun onlyTheSizesAVideoHasAreRead() = assertEquals(mapOf(1080 to "1080p60", 720 to "720p", 144 to "144p"), readHeights(json("""{"streamingData":{"adaptiveFormats":[{"qualityLabel":"1080p60 HDR"},{"qualityLabel":"1080p60"},{"qualityLabel":"720p"},{"qualityLabel":"144p"},{"mimeType":"audio/mp4"}]}}""")).toSortedMap(reverseOrder()).toMap())
    @Test fun repliesHangOnWhatTheyAnswer() {
        fun one(id: String, text: String, level: Int = 1) = WatchComment(id, "@$id", null, null, text, level = level)
        val flat = listOf(one("ann", "First"), one("bob", "Second"), one("cat", "@ann no"), one("dan", "@cat yes"), one("eve", "@nobody hm"))
        assertEquals(listOf("ann" to 1, "cat" to 2, "dan" to 3, "bob" to 1, "eve" to 1), hung(flat).map { it.comment.id to it.deep }); assertEquals(2, hung(flat).first().below)
        assertEquals(listOf("ann", "bob", "eve"), hung(flat) { it == "ann" }.map { it.comment.id })
        assertEquals("What YouTube says counts more than names", listOf(1, 2, 3, 1), hung(listOf(one("a", "x"), one("b", "x", 2), one("c", "@a x", 3), one("d", "@a x"))).map { it.deep })
    }

    /** Real answers of 24 December 2026 to a client that names YouTube's trials, with made-up names and words. */
    @Test fun repliesComeAsTheTreeYouTubeKeeps() {
        val page = readComments(answer("replies_tree")); val more = page.list.filter { it.repliesToken != null }
        assertEquals(listOf(1, 1, 1, 1, 2, 3, 3, 4, 5, 5), page.list.map { it.level }); assertTrue(page.list.all { it.answer })
        assertEquals("The way to more lies under the reply whose answers go on", listOf(page.list[4].id), more.map { it.id })
        assertNotNull("and the comment's own is another", page.next); assertFalse(page.next == more.single().repliesToken)
        val rows = hung(page.list, setOf(page.list[4].id)); assertEquals(listOf(1, 1, 1, 1, 2, 3, 3, 4, 5, 5, 3), rows.map { it.deep }); assertTrue(rows.last().more); assertEquals(6, rows[3].below)
        assertEquals("Folding a reply takes all that hangs on it", 4, hung(page.list, setOf(page.list[4].id)) { it == page.list[3].id }.size)
    }
    @Test fun moreRepliesGoWhereTheirParentsAre() {
        val page = readComments(answer("replies_tree")); val branch = TalkBranch(WatchComment("top", "@top", null, null, ""), page.list); val parent = page.list[4]
        val further = readComments(answer("replies_more")); assertEquals(listOf(4, 4, 3, 4, 5, 6, 6), further.list.map { it.level }); assertNull(further.next)
        val after = WatchComment("later", "@later", null, null, "", level = 1); branch.all = branch.all + after; branch.put(parent.id, further.list)
        assertEquals(page.list.map { it.id } + further.list.map { it.id } + "later", branch.all.map { it.id })
    }
    @Test fun aLineGoesOnOnlyAsFarAsSomethingHangsOnIt() {
        // One reply with two answers, the last with one of its own; then another reply, and the row that ends the list.
        assertEquals(listOf(0b11, 0b11, 0b101, 0b1, 0b1), rails(listOf(1, 2, 2, 3, 1)))
        assertEquals(emptyList<Int>(), rails(emptyList()))
    }
    @Test fun theNameOfTheTrialsIsTheLongestOfThem() {
        val short = "Cgt" + "a".repeat(300); val long = "CMPJ" + "b".repeat(600) + "%3D%3D"
        assertEquals("CMPJ" + "b".repeat(600) + "==", trialsIn(")]}'\n[[\"x\",\"$short\",[\"$long\"]]]")); assertNull(trialsIn("<html>no</html>"))
    }
    @Test fun whatYouTubeTellsBesidesIsRead() {
        val page = readDetails(json("""{"contents":{"videoPrimaryInfoRenderer":{"title":{"simpleText":"T"},"superTitleLink":{"runs":[{"text":"2.7K hype points","navigationEndpoint":{"showEngagementPanelEndpoint":{"identifier":{"tag":"PAhype_info_panel"}}}}]}},"x":{"infoPanelContentRenderer":{"paragraphs":[{"runs":[{"text":"DW is a German public broadcast service."}]}],"sourceEndpoint":{"urlEndpoint":{"url":"https://en.wikipedia.org/wiki/Deutsche_Welle"}}}}},
            "engagementPanels":[{"engagementPanelSectionListRenderer":{"content":{"structuredDescriptionContentRenderer":{"items":[{"expandableMetadataRenderer":{"header":{"collapsedLabel":{"simpleText":"Summary"}},"expandedContent":{"videoSummaryContentViewModel":{"paragraphs":[{"videoSummaryParagraphViewModel":{"text":{"content":"One."}}},{"videoSummaryParagraphViewModel":{"text":{"content":"Two."}}}]}}}},
            {"videoAttributesSectionViewModel":{"headerTitle":"People mentioned","videoAttributeViewModels":[{"videoAttributeViewModel":{"image":{"sources":[{"url":"https://example.org/a"}]},"title":"Imhotep","subtitle":"Egyptian polymath"}}]}},{"howThisWasMadeSectionViewModel":{"bodyHeader":{"content":"Made with AI"},"bodyText":{"content":"Sounds or visuals were altered.","commandRuns":[{"onTap":{"innertubeCommand":{"urlEndpoint":{"url":"//support.google.com/youtube/answer/1"}}}}]}}}]}}}}]}"""), "aqz-KE-bpKQ")!!
        assertEquals("One.\n\nTwo.", page.summary); assertEquals("2.7K hype points", page.hype)
        assertEquals(listOf(WatchNamed("People mentioned", listOf(WatchNamedOne("Imhotep", "Egyptian polymath", "https://example.org/a")))), page.named)
        assertEquals(listOf(WatchNote("Made with AI", "Sounds or visuals were altered.", "https://support.google.com/youtube/answer/1"), WatchNote("", "DW is a German public broadcast service.", "https://en.wikipedia.org/wiki/Deutsche_Welle")), page.notes)
    }

    @Test fun chaptersAreReadInOrder() {
        val chapters = readDetails(answer("next_chapters"), "HGl75kurxok")!!.chapters
        assertTrue(chapters.size > 2); assertEquals(0, chapters.first().startSeconds); assertEquals(chapters.sortedBy { it.startSeconds }, chapters)
    }

    @Test fun commentsJoinTheirWordsAndTheirPlace() {
        val page = readComments(answer("comments")); val first = page.list.first()
        assertEquals("5,283", page.count); assertTrue(page.list.size >= 4); assertNotNull(page.next); assertEquals(2, page.sorts.size)
        assertTrue(first.author.startsWith("@viewer")); assertTrue(first.text.startsWith("Comment number")); assertEquals("2K", first.likes)
        assertEquals(16, first.replies); assertNotNull(first.repliesToken); assertEquals("3 years ago", first.age)
    }

    @Test fun timesAreRead() {
        assertEquals(65, clockSeconds("1:05")); assertEquals(3723, clockSeconds("1:02:03")); assertEquals(0, clockSeconds("LIVE")); assertEquals(0, clockSeconds(null))
    }

    @Test fun theEndlessRowOfShortsGoesOn() {
        val page = readShorts(answer("reel")); val short = page.items.single() as WatchShort
        assertEquals("ToPuVvVi6Sg", short.id); assertTrue(!page.next.isNullOrBlank())
    }
    @Test fun aShortAmongTheVideosIsKnownAsOne() {
        fun listed(more: String) = readPage(kotlinx.serialization.json.Json.parseToJsonElement("""{"contents":[{"videoRenderer":{"videoId":"ToPuVvVi6Sg","title":{"simpleText":"Waves"}$more}}]}""")).items.single() as WatchVideo
        assertTrue(listed(""","thumbnailOverlays":[{"thumbnailOverlayTimeStatusRenderer":{"style":"SHORTS","text":{"simpleText":"SHORTS"}}}]""").short)
        assertTrue(listed(""","navigationEndpoint":{"reelWatchEndpoint":{"videoId":"ToPuVvVi6Sg"}}""").short); assertTrue(!listed("").short)
    }
    @Test fun suggestionsAreReadOutOfTheScriptTheyComeIn() {
        val script = """window.google.ac.h(["sail",[["sailing",0,[512]],["sailing storm",0],["sailing",0]],{"k":1}])"""
        assertEquals(listOf("sailing", "sailing storm"), readSuggestions(kotlinx.serialization.json.Json, script)); assertTrue(readSuggestions(kotlinx.serialization.json.Json, "<html>").isEmpty())
    }

    private fun json(text: String) = kotlinx.serialization.json.Json.parseToJsonElement(text)
    @Test fun aPostKeepsItsLinksPicturesAndPoll() {
        val page = readPage(json("""{"backstagePostRenderer":{"postId":"P1","authorText":{"runs":[{"text":"Maker"}]},"authorEndpoint":{"browseEndpoint":{"browseId":"UCmaker"}},"publishedTimeText":{"simpleText":"2 days ago"},"voteCount":{"simpleText":"12K"},
            "contentText":{"runs":[{"text":"Look: "},{"text":"here","navigationEndpoint":{"urlEndpoint":{"url":"https://example.org/a"}}}]},
            "backstageAttachment":{"postMultiImageRenderer":{"images":[{"backstageImageRenderer":{"image":{"thumbnails":[{"url":"//a/1","width":9}]}}},{"backstageImageRenderer":{"image":{"thumbnails":[{"url":"https://a/2","width":9}]}}}]}}}}"""))
        val post = page.items.single() as WatchPost
        assertEquals("Look: here", post.text); assertEquals("UCmaker", post.authorId); assertEquals("12K", post.likes); assertEquals(listOf("https://a/1", "https://a/2"), post.pictures); assertEquals(listOf(WatchTextLink(6, 10, "https://example.org/a")), post.links)
        val poll = readPage(json("""{"backstagePostRenderer":{"postId":"P2","backstageAttachment":{"pollRenderer":{"choices":[{"text":{"runs":[{"text":"Yes"}]}},{"text":{"runs":[{"text":"No"}]}}],"totalVotes":{"simpleText":"3K votes"}}}}}""")).items.single() as WatchPost
        assertEquals(listOf("Yes", "No"), poll.answers); assertEquals("3K votes", poll.votes)
    }
    @Test fun aChannelTellsItsOrdersAndLeavesOutItsShop() {
        fun tab(name: String, params: String, on: Boolean, inside: String = "{}") = """{"tabRenderer":{"title":"$name","selected":$on,"endpoint":{"browseEndpoint":{"params":"$params"}},"content":$inside}}"""
        fun chip(name: String, on: Boolean) = """{"chipViewModel":{"text":"$name","selected":$on,"tapCommand":{"innertubeCommand":{"continuationCommand":{"token":"T$name"}}}}}"""
        val page = readChannel(json("""{"header":{"pageHeaderViewModel":{"title":{"dynamicTextViewModel":{"text":{"content":"Maker"}}},"description":{"descriptionPreviewViewModel":{"onTap":{"continuationCommand":{"token":"ABOUT"}}}},
            "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"@maker"}}]},{"metadataParts":[{"text":{"content":"2M subscribers"}},{"text":{"content":"1.8K videos"}}]}]}}}},
            "contents":{"tabs":[${tab("Videos", "EgZ2", true, """{"chipBarViewModel":{"chips":[${chip("Latest", true)},${chip("Popular", false)}]}}""")},${tab("Store", "EgVzdG9yZfIGBAoCGgA%3D", false)}]}}"""), "UCmaker")!!
        assertEquals("2M subscribers", page.channel.subscribers); assertEquals("1.8K videos", page.channel.videos); assertEquals("ABOUT", page.more)
        assertEquals(listOf("Videos"), page.tabs.map { it.title }); assertEquals(listOf("TLatest", "TPopular"), page.page.topics.map { it.token }); assertTrue(page.page.topics.first().selected)
    }
    @Test fun onItsHomeAChannelsVideoKeepsItsViewsAndAge() {
        val video = readPage(json("""{"lockupViewModel":{"contentId":"abcdefghijk","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","metadata":{"lockupMetadataViewModel":{"title":{"content":"T"},"image":{"browseId":"UCmaker"},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"5.8M views"}},{"text":{"content":"4 days ago"}}]}]}}}}}}""")).videos.single()
        assertEquals("", video.channel); assertEquals("5.8M views", video.views); assertEquals("4 days ago", video.age)
    }
    @Test fun aChannelTellsOfItself() {
        val about = readAbout(json("""{"aboutChannelViewModel":{"description":"Hello","country":"Norway","subscriberCountText":"2M subscribers","joinedDateText":{"content":"Joined Mar 21, 2008"},"links":[{"channelExternalLinkViewModel":{"title":{"content":"Site"},"link":{"content":"a.org","commandRuns":[{"onTap":{"innertubeCommand":{"urlEndpoint":{"url":"https://a.org"}}}}]}}}]}}"""))!!
        assertEquals("Hello", about.text); assertEquals(listOf("2M subscribers", "Joined Mar 21, 2008", "Norway"), about.facts); assertEquals(listOf("Site" to "https://a.org"), about.links)
    }
    @Test fun aPlaylistSaysWhoMadeIt() {
        val head = readPage(json("""{"metadata":{"playlistMetadataRenderer":{"title":"Talks","description":"Good ones"}},"header":{"pageHeaderViewModel":{"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"avatarStack":{"avatarStackViewModel":{"text":{"content":"by Maker","commandRuns":[{"onTap":{"browseEndpoint":{"browseId":"UCmaker"}}}]}}}}]},{"metadataParts":[{"text":{"content":"Playlist"}},{"text":{"content":"2 videos"}},{"text":{"content":"863,676 views"}}]}]}}}}}""")).head!!
        assertEquals("by Maker", head.by); assertEquals("UCmaker", head.channelId); assertEquals(listOf("2 videos", "863,676 views"), head.facts); assertEquals("Good ones", head.about)
    }
    private fun said(json: String): JsonElement = Json.parseToJsonElement(json)
    @Test fun aPollKeepsWhatEachChoiceGotAndHowToVote() {
        val poll = checkNotNull(readPage(said(POLL)).items.filterIsInstance<WatchPost>().single().poll); assertEquals(listOf("Tea", "Coffee"), poll.choices.map { it.text }); assertEquals("1.2K votes", poll.total)
        assertEquals("take-tea", poll.choices[0].vote); assertEquals("leave-tea", poll.choices[0].unvote); assertEquals("https://i.ytimg.com/tea.jpg", poll.choices[0].picture); assertFalse(poll.voted)
        val voted = poll.chose(0); assertTrue(voted.voted); assertEquals(0, voted.chosen); assertEquals("61%", voted.share(0)!!.words); assertEquals("39%", voted.share(1)!!.words)
        val moved = voted.chose(1); assertEquals(1, moved.chosen); assertEquals("59%", moved.share(0)!!.words); assertEquals("41%", moved.share(1)!!.words); assertEquals(-1, moved.chose(-1).chosen)
    }
    @Test fun aQuizSaysWhatIsRightAndSignedOutThereIsNothingToVoteWith() {
        val quiz = checkNotNull(readPoll(said("""{"quizRenderer":{"choices":[{"text":{"runs":[{"text":"Helium"}]},"isCorrect":true,"explanation":{"simpleText":"It stays liquid"}},{"text":{"runs":[{"text":"Neon"}]}}],"totalVotes":{"simpleText":"107K answered"}}}""")))
        assertTrue(quiz.quiz); assertEquals(listOf(true, false), quiz.choices.map { it.right }); assertEquals("It stays liquid", quiz.choices[0].why); assertNull(quiz.choices[0].vote); assertNull(quiz.share(0))
        assertNull(readPoll(said("{}"))); assertNull(readPoll(said("""{"pollRenderer":{"choices":[]}}""")))
    }
    @Test fun aTickIsReadWhereYouTubePutsIt() {
        fun card(badge: String) = readPage(said("""{"contents":[{"videoRenderer":{"videoId":"dQw4w9WgXcQ","title":{"simpleText":"Boats"},"ownerText":{"runs":[{"text":"A maker"}]},"ownerBadges":[$badge]}}]}""")).videos.single()
        assertTrue(card("""{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_VERIFIED"}}""").verified); assertTrue(card("""{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_VERIFIED_ARTIST"}}""").verified)
        assertTrue(card("""{"metadataBadgeRenderer":{"icon":{"iconType":"CHECK_CIRCLE_THICK"}}}""").verified); assertFalse(card("""{"metadataBadgeRenderer":{"style":"BADGE_STYLE_TYPE_SIMPLE","label":"4K"}}""").verified)
    }
    @Test fun anUpcomingVideoSaysWhenItStarts() {
        val video = readPage(said("""{"contents":[{"videoRenderer":{"videoId":"dQw4w9WgXcQ","title":{"simpleText":"Boats"},"upcomingEventData":{"startTime":"1798196400"}}}]}""")).videos.single()
        assertTrue(video.upcoming); assertEquals(1_798_196_400_000L, video.startsAt)
        // Lists say it only in words, in the zone of someone YouTube does not know and as their language writes it.
        for ((words, tag) in listOf("Scheduled for 12/25/26, 3:00\u202fAM" to "en-US", "Scheduled for 25/12/2026, 03:00" to "en-GB", "25/12/26, 3:00" to "en-IN", "25/12/2026 03:00" to "fr-FR", "25.12.26, 03:00" to "de-DE")) assertEquals(tag, 1_798_196_400_000L, startIn(words, java.util.Locale.forLanguageTag(tag)))
        for (words in listOf("1.2M views", "5 days ago", "4:05", "")) assertEquals(words, 0L, startIn(words, java.util.Locale.US))
    }
    @Test fun aListedVideoOnItsMakersPageKeepsItsAgeAndItsStart() {
        fun row(vararg parts: String) = """{"metadataParts":[${parts.joinToString { """{"text":{"content":"$it"}}""" }}]}"""
        fun card(rows: String) = readPage(said("""{"contents":[{"lockupViewModel":{"contentId":"dQw4w9WgXcQ","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","metadata":{"lockupMetadataViewModel":{"title":{"content":"Boats"},"image":{"decoratedAvatarViewModel":{}},"metadata":{"contentMetadataViewModel":{"metadataRows":[$rows]}}}}}}]}""")).videos.single()
        val members = card(row("10 hours ago")); assertEquals("", members.channel); assertEquals("10 hours ago", members.age)
        val named = card(row("A maker") + "," + row("1.2M views", "3 days ago")); assertEquals("A maker", named.channel); assertEquals("1.2M views", named.views); assertEquals("3 days ago", named.age)
    }
    @Test fun theChapterThatMatchesASearchComesWithItsTime() {
        val card = """{"contents":[{"videoRenderer":{"videoId":"dQw4w9WgXcQ","title":{"simpleText":"Oil"},"expandableMetadata":{"expandableMetadataRenderer":{"header":{"collapsedTitle":{"simpleText":"Matching chapter"}},"expandedContent":{"horizontalCardListRenderer":{"cards":[
            {"macroMarkersListItemRenderer":{"title":{"simpleText":"Start"},"timeDescription":{"simpleText":"0:00"},"onTap":{"watchEndpoint":{"startTimeSeconds":0}}}},{"macroMarkersListItemRenderer":{"title":{"simpleText":"Drain plug"},"timeDescription":{"simpleText":"7:08"},"onTap":{"watchEndpoint":{"startTimeSeconds":428}},"isHighlighted":true}}]}}}}}}]}"""
        val moment = checkNotNull(readPage(said(card)).videos.single().moment); assertEquals("Drain plug", moment.title); assertEquals(428, moment.startSeconds)
        assertNull(readPage(said(card.replace("\"isHighlighted\":true", "\"isHighlighted\":false"))).videos.single().moment)
    }
    @Test fun theAccountsOwnSearchesAreToldFromWhatEveryoneIsOffered() {
        val script = """window.google.ac.h(["",[["boats",0,[512,433]],["Sails",35,[39],{"du":"/complete/deleteitems?delq=sails"}],["knots",0,[35]],["sails",35,[]]],{"k":1}])"""
        assertEquals(listOf(AskedBefore("Sails", "/complete/deleteitems?delq=sails"), AskedBefore("knots")), readSearched(Json, script)); assertEquals(emptyList<AskedBefore>(), readSearched(Json, """window.google.ac.h(["",[],{"k":1}])"""))
    }
    private companion object {
        const val POLL = """{"contents":[{"backstagePostThreadRenderer":{"post":{"backstagePostRenderer":{"postId":"p1","authorText":{"runs":[{"text":"A maker"}]},"contentText":{"runs":[{"text":"Which?"}]},"backstageAttachment":{"pollRenderer":{"totalVotes":{"simpleText":"1.2K votes"},"choices":[
            {"text":{"runs":[{"text":"Tea"}]},"image":{"thumbnails":[{"url":"https://i.ytimg.com/tea.jpg","width":400,"height":400}]},"selected":false,"voteRatioIfSelected":0.61,"votePercentageIfSelected":{"simpleText":"61%"},"voteRatioIfNotSelected":0.59,"votePercentageIfNotSelected":{"simpleText":"59%"},"selectServiceEndpoint":{"performCommentActionEndpoint":{"action":"take-tea"}},"deselectServiceEndpoint":{"performCommentActionEndpoint":{"action":"leave-tea"}}},
            {"text":{"runs":[{"text":"Coffee"}]},"selected":false,"voteRatioIfSelected":0.41,"votePercentageIfSelected":{"simpleText":"41%"},"voteRatioIfNotSelected":0.39,"votePercentageIfNotSelected":{"simpleText":"39%"},"selectServiceEndpoint":{"performCommentActionEndpoint":{"action":"take-coffee"}},"deselectServiceEndpoint":{"performCommentActionEndpoint":{"action":"leave-coffee"}}}]}}}}}}]}"""
    }
}
