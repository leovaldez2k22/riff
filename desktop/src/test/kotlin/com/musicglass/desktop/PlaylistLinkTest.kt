package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class PlaylistLinkTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun id(n: Int) = "song%07d".format(n)
    private fun songs(range: IntRange) = range.map { LinkedSong(id(it), "Song $it", "Band", "3:00") }

    @Test fun aLinkIsFoundInWhateverWasPasted() {
        fun list(text: String) = (playlistIn(text) as? PastedLink.Playlist)?.id
        assertEquals("PLabc_-1", list("https://www.youtube.com/playlist?list=PLabc_-1"))
        assertEquals("PLabc", list("Listen: https://music.youtube.com/playlist?list=PLabc&si=x."))
        assertEquals("PLabc", list("youtube.com/watch?v=song0000001&list=PLabc&index=3"))
        assertEquals("PLabc", list("https://youtu.be/song0000001?list=PLabc"))
        assertEquals("PLabc", list("https://music.youtube.com/browse/VLPLabc"))
        assertEquals("RDCLAK5uy_x", list("https://music.youtube.com/playlist?list=RDCLAK5uy_x"), "YouTube Music's own lists have an end")
        assertEquals(PastedLink.Mix, playlistIn("https://www.youtube.com/watch?v=song0000001&list=RDsong0000001"))
        for (nothing in listOf("", "https://www.youtube.com/watch?v=song0000001", "https://evil.example/playlist?list=PLabc", "https://notyoutube.com/playlist?list=PLabc")) assertEquals(PastedLink.None, playlistIn(nothing), nothing)
    }

    private fun old(id: String, title: String, by: String?) = """{"playlistVideoRenderer":{"videoId":"$id","title":{"runs":[{"text":"$title"}]}""" +
        (if (by == null) "" else ""","shortBylineText":{"runs":[{"text":"$by"}]},"lengthText":{"simpleText":"3:05"}""") + "}}"
    private fun new(id: String, title: String, by: String) = """{"lockupViewModel":{"contentId":"$id","contentType":"LOCKUP_CONTENT_TYPE_VIDEO","contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailBottomOverlayViewModel":{"badges":[{"thumbnailBadgeViewModel":{"text":"3:05"}}]}}]}},"metadata":{"lockupMetadataViewModel":{"title":{"content":"$title"},"metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"$by"}}]},{"metadataParts":[{"text":{"content":"1M views"}}]}]}}}}}}"""
    private fun more(token: String) = """{"continuationItemViewModel":{"continuationCommand":{"innertubeCommand":{"continuationCommand":{"token":"$token"}}}}}"""
    /** As YouTube sent it on 27 December 2026: behind the list there is a second word for going on, which leads to proposals. */
    private fun page(vararg rows: String) = parseLinkedPage(Json.parseToJsonElement("""{"contents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[${rows.joinToString(",")}]}},${more("proposals")}]}},"metadata":{"playlistMetadataRenderer":{"title":"Evening"}}}"""))

    @Test fun bothFormsOfAPageAreReadAndLostVideosAreCounted() {
        val first = page(new(id(1), "One", "Band"), new(id(2), "Two", "Other"), more("next"))
        assertEquals(LinkedPage("Evening", listOf(LinkedSong(id(1), "One", "Band", "3:05"), LinkedSong(id(2), "Two", "Other", "3:05")), 0, "next"), first)
        val last = page(old(id(1), "One", "Band"), old(id(2), "[Private video]", null))
        assertEquals(LinkedPage("Evening", listOf(LinkedSong(id(1), "One", "Band", "3:05")), 1, null), last, "what YouTube proposes is not asked for")
        assertEquals(LinkedPage("", emptyList()), parseLinkedPage(Json.parseToJsonElement("""{"alerts":[{"alertRenderer":{"type":"ERROR"}}]}""")))
        val following = parseLinkedPage(Json.parseToJsonElement("""{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[${new(id(3), "Three", "Band")}]}}]}"""))
        assertEquals(listOf(id(3)), following.songs.map { it.id }); assertNull(following.next)
    }

    @Test fun everyPageIsReadOnceAndAnEmptyPlaylistSaysWhy() = runBlocking {
        val asked = mutableListOf<String?>()
        val list = readLinked({ token -> asked += token; when (token) { null -> LinkedPage("Mine", songs(1..3), 1, "a"); "a" -> LinkedPage("", songs(4..5), 0, "a"); else -> error("asked twice") } })
        assertEquals(LinkedPlaylist("Mine", songs(1..5), 1), list); assertEquals(listOf(null, "a"), asked)
        assertEquals(LINK_HIDDEN, assertFailsWith<PlaylistLinkProblem> { readLinked({ LinkedPage("", emptyList()) }) }.message)
        assertEquals(LINK_LOST, assertFailsWith<PlaylistLinkProblem> { readLinked({ LinkedPage("x", emptyList(), 4) }) }.message)
        var n = 0; val long = readLinked({ n++; LinkedPage("Long", songs(n * 100..n * 100 + 99), 0, "t$n") })
        assertEquals(LINKED_MOST, long.songs.size); assertTrue(long.cut)
    }

    @Test fun afterAnUnansweredRequestThePlaylistIsReadBeforeMoreIsSent() = runBlocking {
        val there = mutableListOf<String>(); val sizes = mutableListOf<Int>(); var lose = true; var reads = 0; var made = 0
        val wanted = (1..120).map { id(it % 100) }
        val copy = LinkCopy("Mine", wanted, LinkTarget({ _, ids -> made++; there += ids; Result.success("VLPLx") }, { _, ids -> sizes += ids.size; there += ids
            if (lose) { lose = false; Result.failure(AccountMutationUnconfirmed()) } else Result.success(Unit) }, { reads++; there.toList() })) { true }
        assertFailsWith<AccountMutationUnconfirmed> { copy.run() }
        assertEquals(50, copy.done); copy.run()
        assertEquals(wanted, there); assertEquals(listOf(50, 20), sizes); assertEquals(1, reads); assertEquals(1, made); assertEquals(120, copy.done)
    }

    // ---- in the app

    private suspend fun waitFor(condition: () -> Boolean) = withTimeout(20_000) { while (!condition()) delay(10) }
    private inner class Fixture : AutoCloseable {
        val directory = temporary.newFolder(); val fake = FakeAccountMutations(); lateinit var account: DesktopAccountRuntime
        private val vault = FakeMusicVault(); private val restored = CompletableDeferred<Unit>()
        private val observed = object : MusicSessionVault by vault { override fun load(scope: String, kind: String): ByteArray? = vault.load(scope, kind).also { if (kind == "music_active") restored.complete(Unit) } }
        val host = DesktopHost(directory = directory, audioBridge = testAudioBridge(directory, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }), executor = { it.run() }, audioExecutor = { it.run() },
            accountRuntimeFactory = { d, a, s -> account = DesktopAccountRuntime(d, a, s, FakeMusicBrowser(), observed, acceptingMusicProbe); account }, accountMutationFactory = { fake },
            catalogGateway = { request -> DesktopCatalogPage(fake.lists[request.id].orEmpty().toList().map { ProviderHomeCard(it, "Fixture", null, videoId = it) }, null, editable = true) })
        val view get() = host.snapshot.playlistLink
        fun act(action: PlaylistLinkAction) = host.dispatch(DesktopCommand.PlaylistLink(action))
        suspend fun signIn(id: String = "writer-A") { restored.await(); assertTrue(account.sessions.accept(fakeMusicSession(id))); waitFor { host.snapshot.accountState is AccountState.SignedIn && host.snapshot.accountToken == host.accounts.token.value } }
        fun token() = host.accounts.token.value
        suspend fun look() { host.playlistLinks.pages = { _, _ -> LinkedPage("Evening", songs(1..60), 2) }; act(PlaylistLinkAction.Look("https://youtube.com/playlist?list=PLabc")); waitFor { view.list != null } }
        override fun close() = host.close()
    }

    @Test fun whatIsUntickedStaysOutAndTheCopyGoesToTheAccount(): Unit = runBlocking { Fixture().use { f ->
        f.look(); assertEquals("Evening", f.view.list?.name); assertEquals(2, f.view.list?.lost); assertTrue(f.fake.requests.isEmpty(), "looking changes nothing")
        f.signIn(); waitFor { f.view.list == null }; f.look()
        f.act(PlaylistLinkAction.Turn(0)); f.act(PlaylistLinkAction.Turn(99)); assertEquals(setOf(0), f.view.without); assertEquals(59, f.view.chosen)
        f.fake.lostAnswerAt = 2; f.act(PlaylistLinkAction.Save(" Night ", f.token())); waitFor { !f.view.saving }
        assertNotNull(f.view.problem); assertEquals("Night", f.view.begun); assertEquals(50, f.view.count)
        f.act(PlaylistLinkAction.Turn(1)); assertEquals(setOf(0), f.view.without, "a begun copy keeps its songs")
        f.act(PlaylistLinkAction.Save("Another", f.token())); waitFor { f.view.saved != null }
        assertEquals("VLPLcreated1", f.view.saved); assertEquals(1, f.fake.made); assertEquals(songs(2..60).map { it.id }, f.fake.lists["VLPLcreated1"]?.toList()); assertEquals(listOf(50, 9), f.fake.requests.toList())
        f.act(PlaylistLinkAction.Clear); assertNull(f.view.list)
    } }

    @Test fun anotherAccountNeitherSeesNorFinishesIt(): Unit = runBlocking { Fixture().use { f ->
        f.signIn("A"); val old = f.token(); f.look(); f.signIn("B"); waitFor { f.view.list == null }
        f.look(); f.act(PlaylistLinkAction.Save("Mine", old)); delay(50); assertTrue(f.fake.requests.isEmpty()); assertFalse(f.view.saving)
        f.fake.unknownCreates = true; f.act(PlaylistLinkAction.Save("Mine", f.token())); waitFor { !f.view.saving && f.view.problem != null }
        assertNull(f.view.begun, "nothing was made, so everything can be changed again")
        f.act(PlaylistLinkAction.Look("https://www.youtube.com/watch?v=song0000001&list=RDsong0000001")); assertEquals(LINK_MIX, f.view.problem)
    } }

    @Test fun thePageShowsTheSongsAndSavesUnderTheTypedName() = withOffscreenUi { ui ->
        val commands = mutableListOf<DesktopCommand>(); val list = LinkedPlaylist("Evening", songs(1..3), 1)
        val scene = androidx.compose.ui.ImageComposeScene(1000, 900, androidx.compose.ui.unit.Density(1f), ui) { RiffTheme(true) { ImportStage(PlaylistImportState(), { commands += it }, link = PlaylistLinkView(1, list, setOf(1))) } }
        try {
            repeat(8) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); scene.render(it * 16_000_000L).close(); delay(10) }
            val text = scene.renderedText()
            for (words in listOf("Song 1", "Song 3", "1 video in it is private or deleted and cannot be copied.", "Sign in to save it to your account.")) assertTrue(text.any { it.contains(words) }, "$words in $text")
            assertTrue(text.any { it.startsWith("2 of 3 songs ticked") }); assertFalse(text.any { it.contains("Drop a playlist file") })
        } finally { scene.close() }
    }
}
