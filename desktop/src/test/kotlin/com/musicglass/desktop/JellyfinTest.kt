package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlinx.coroutines.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

/** All of it against a small server on this computer; nothing else is asked. */
class JellyfinTest {
    @get:Rule val temporary = TemporaryFolder()

    private class Asked(val line: String, val sign: String, val body: String)
    private class Fake(val version: String = "10.11.2", val direct: Boolean = true) : AutoCloseable {
        val asked = CopyOnWriteArrayList<Asked>(); val sound = ByteArray(300_000) { (it % 251).toByte() }
        private val pool = Executors.newCachedThreadPool()
        private val http = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0).apply { executor = pool; createContext("/") { answer(it) }; start() }
        val url = "http://127.0.0.1:${http.address.port}"
        private fun song(n: Int) = """{"Type":"Audio","Id":"s$n","Name":"Song $n","Artists":["Band","Guest"],"Album":"Album","AlbumId":"a1","AlbumPrimaryImageTag":"t1","AlbumArtists":[{"Id":"r1","Name":"Band"}],"RunTimeTicks":2000000000,"IndexNumber":$n}"""
        private fun answer(x: HttpExchange) {
            val body = x.requestBody.readBytes().toString(Charsets.UTF_8); val sign = x.requestHeaders.getFirst("Authorization").orEmpty(); val path = x.requestURI.path; val query = x.requestURI.query.orEmpty()
            asked += Asked("${x.requestMethod} ${x.requestURI}", sign, body)
            fun say(code: Int, text: String) { val b = text.toByteArray(); x.sendResponseHeaders(code, if (b.isEmpty()) -1 else b.size.toLong()); x.responseBody.use { it.write(b) } }
            try {
                when {
                    path == "/System/Info/Public" -> say(200, """{"Id":"srv1","ServerName":"Home","Version":"$version","ProductName":"Jellyfin Server","StartupWizardCompleted":true}""")
                    path == "/Users/AuthenticateByName" -> if ("\"right\"" in body) say(200, """{"User":{"Id":"u1","Name":"Listener"},"AccessToken":"token-12345678"}""") else say(401, "")
                    path == "/QuickConnect/Enabled" -> say(200, "true")
                    path == "/QuickConnect/Initiate" -> say(200, """{"Code":"123456","Secret":"abc"}""")
                    path == "/moved" -> { x.responseHeaders.add("Location", "$url/System/Info/Public"); say(302, "") }
                    "/Images/" in path -> say(404, "")
                    "token-12345678" !in sign -> say(401, "")
                    path == "/Artists/AlbumArtists" -> say(200, """{"Items":[{"Id":"r1","Name":"Band"}],"TotalRecordCount":1}""")
                    path == "/Items" && "searchTerm" in query -> say(200, if ("includeItemTypes=Audio" in query) """{"Items":[${song(1)}]}""" else """{"Items":[{"Type":"MusicAlbum","Id":"a1","Name":"Album"}]}""")
                    path == "/Items" && "MusicAlbum" in query -> say(200, """{"Items":[{"Id":"a1","Name":"Album","AlbumArtist":"Band","ProductionYear":2024,"ImageTags":{"Primary":"t1"}},{"Name":"No id"}],"TotalRecordCount":2}""")
                    path == "/Items" -> say(200, if ("startIndex=2" in query) """{"Items":[${song(3)}],"TotalRecordCount":3}""" else """{"Items":[${song(1)},${song(2)}],"TotalRecordCount":3}""")
                    path.endsWith("/Lyrics") -> if ("/s1/" in path) say(200, """{"Lyrics":[{"Text":"Two","Start":50000000},{"Text":"One","Start":10000000},{"Text":" "}]}""") else say(404, "")
                    path.endsWith("/PlaybackInfo") -> say(200, """{"MediaSources":[{"Id":"m1","SupportsDirectPlay":$direct,"RunTimeTicks":2000000000}]}""")
                    path.endsWith("/stream") -> { val range = Regex("bytes=(\\d+)-(\\d*)").find(x.requestHeaders.getFirst("Range").orEmpty()); val from = range?.groupValues?.get(1)?.toInt() ?: 0; val to = range?.groupValues?.get(2)?.toIntOrNull()?.coerceAtMost(sound.lastIndex) ?: sound.lastIndex
                        x.responseHeaders.add("Accept-Ranges", "bytes"); if (range != null) x.responseHeaders.add("Content-Range", "bytes $from-$to/${sound.size}")
                        x.sendResponseHeaders(if (range != null) 206 else 200, (to - from + 1).toLong()); x.responseBody.use { it.write(sound, from, to - from + 1) } }
                    path.endsWith("/stream.mp3") -> { x.sendResponseHeaders(200, 0); x.responseBody.use { it.write(sound) } }
                    else -> say(204, "")
                }
            } catch (_: java.io.IOException) { } finally { x.close() }
        }
        override fun close() { http.stop(0); pool.shutdownNow() }
    }
    private fun api() = JellyfinApi(JellyfinDevice("pc-1", "My \"PC\"", "0.51.0"))
    private fun signedIn(fake: Fake, folder: File): JellyfinServers = JellyfinServers(folder).also { val server = it.api().find(fake.url); assertTrue(it.add(server, it.api().signIn(server, "Listener", "right"))) }

    @Test fun whatWasTypedBecomesTheAddressesToTry() {
        assertEquals(listOf("http://192.168.1.20:8096", "https://192.168.1.20:8920", "https://192.168.1.20", "http://192.168.1.20"), jellyfinAddresses(" 192.168.1.20/ "))
        assertEquals("https://music.example.com", jellyfinAddresses("music.example.com").first())
        assertEquals(listOf("https://music.example.com/jelly"), jellyfinAddresses("https://Music.example.com/jelly/"))
        for (bad in listOf("", "ftp://x", "http://name:pw@x", "a b", "http://x:99999")) assertEquals(emptyList(), jellyfinAddresses(bad), bad)
        assertTrue(jellyfinNewEnough("10.10.0") && jellyfinNewEnough("12.1") && !jellyfinNewEnough("10.9.11"))
        assertTrue(atHome("nas") && atHome("nas.local") && atHome("172.20.0.1") && !atHome("172.32.0.1") && !atHome("example.com"))
        assertEquals("http://192.168.1.5:8096", jellyfinAnswer("""{"Address":"http://192.168.1.5:8096","Id":"abc","Name":"NAS"}""")?.url); assertNull(jellyfinAnswer("hello"))
        assertEquals(JellyfinId("srv", "it-1"), JellyfinId.of("jf:srv:it-1")); assertNull(JellyfinId.of("jf:srv:../x")); assertNull(JellyfinId.of("youtube:song0000001"))
        assertEquals(JellyfinId("srv", "it-1"), JellyfinId.ofTicket("riff-jf:srv:it-1"))
    }

    @Test fun signingInKeepsNoPasswordAndPutsTheTokenInTheHeaderOnly() { Fake().use { fake ->
        val api = api(); val server = api.find(fake.url); assertEquals(JellyfinServer("srv1", "Home", fake.url, "10.11.2"), server); assertTrue(server.open)
        assertFalse("Token" in fake.asked.single().sign)
        assertEquals(JellyfinTrouble.Refused, assertFailsWith<JellyfinException> { api.signIn(server, "Listener", "wrong") }.trouble)
        assertEquals("123456", api.code(server).code)
        val folder = temporary.newFolder(); val servers = signedIn(fake, folder)
        folder.walkTopDown().filter { it.isFile }.forEach { file -> val text = file.readBytes().toString(Charsets.ISO_8859_1); assertFalse("token-12345678" in text || "right" in text, file.name) }
        val again = JellyfinServers(folder); assertEquals("token-12345678", again.state.value.active?.token); assertEquals(servers.device, again.device)
        JellyfinMusic(again.api(), again.state.value.active!!).songs()
        assertTrue(fake.asked.none { "token-12345678" in it.line }); assertTrue("Token=\"token-12345678\"" in fake.asked.last().sign)
        assertTrue(again.owns("${fake.url}/Items/a1/Images/Primary?tag=t1")); assertFalse(again.owns("http://127.0.0.1:1/Items/a1/Images/Primary")); assertFalse(again.owns("${fake.url}/System/Logs"))
        // A signed-in call is not led anywhere else.
        assertEquals(JellyfinTrouble.Failed, assertFailsWith<JellyfinException> { api.call(fake.url, "/moved", token = "token-12345678") }.trouble)
        again.mix(false); again.remove("srv1"); assertEquals(JellyfinState(mixed = false), JellyfinServers(folder).state.value)
    }
        Fake(version = "10.9.1").use { old -> assertEquals(JellyfinTrouble.TooOld, assertFailsWith<JellyfinException> { api().find(old.url) }.trouble) }
    }

    @Test fun itsMusicBecomesRiffsSongsAndCards() { Fake().use { fake ->
        val servers = signedIn(fake, temporary.newFolder()); val music = JellyfinMusic(servers.api(), servers.state.value.active!!)
        val first = music.songs(0, 2); assertEquals(listOf("jf:srv1:s1", "jf:srv1:s2"), first.items.map { it.id }); assertEquals(2, first.next); assertNull(music.songs(2, 2).next)
        val song = first.items.first(); assertEquals("Band, Guest", song.artist); assertEquals(200_000, song.durationMs); assertEquals("guest", song.scope); assertTrue(song.artworkUrl!!.startsWith("${fake.url}/Items/a1/Images/Primary"))
        assertTrue(song.onJellyfin); assertNull(song.accountVideoId()); assertNull(publicSongId(song)); assertFalse(canDownloadSong(song))
        assertEquals("riff-jf:srv1:s1", audioTicket(song)); assertEquals(DurableAudioSource.Provider("jf:srv1:s1"), describeAudioSource(song.id))
        assertEquals(DurableAudioSource.Provider("jf:srv1:s1"), sourceFromJson(describeAudioSource(song.id).toJson()))
        assertEquals(listOf(JellyfinCard("a1", "Album", "Band \u00b7 2024", "${fake.url}/Items/a1/Images/Primary?maxWidth=720&quality=90&tag=t1", JellyfinShelf.Albums)), music.cards(JellyfinShelf.Albums).items)
        assertEquals("Band", music.cards(JellyfinShelf.Artists).items.single().title)
        val found = music.find("al bum"); assertEquals(1, found.songs.size); assertEquals(JellyfinShelf.Albums, found.cards.single().shelf); assertTrue(fake.asked.any { "searchTerm=al%20bum" in it.line })
        assertEquals(JellyfinCard("r1", "Band", "", null, JellyfinShelf.Artists), music.homeOf("s1", false)); assertEquals("a1", music.homeOf("s1", true)?.id); assertTrue(fake.asked.any { "ids=s1" in it.line })
        val words = music.lyrics("s1", 200_000)!!; assertEquals(listOf(1000L to "One", 5000L to "Two"), words.lines.map { it.startMs to it.text }); assertEquals(5000, words.lines.first().endMs); assertTrue(words.timed)
    } }

    @Test fun itsSoundIsReadInPiecesOrAsItIsConverted() {
        for (direct in listOf(true, false)) Fake(direct = direct).use { fake ->
            val servers = signedIn(fake, temporary.newFolder())
            openJellyfin(JellyfinId("srv1", "s1"), servers, temporary.newFolder()).use { source ->
                assertEquals(200_000, source.durationMs); val got = ByteArray(fake.sound.size); var at = 0
                while (at < got.size) { val n = source.readAt(at.toLong(), got, at, minOf(65_536, got.size - at)); if (n <= 0) break; at += n }
                assertEquals(got.size, at); assertContentEquals(fake.sound, got)
            }
            assertTrue(fake.asked.any { (if (direct) "/stream?static=true" else "/stream.mp3?") in it.line }); assertTrue(fake.asked.none { "token-12345678" in it.line })
            assertFailsWith<JellyfinException> { openJellyfin(JellyfinId("other", "s1"), servers, temporary.newFolder()) }
        }
    }

    @Test fun theServerHearsOfASongThatPlayedAndOfNothingElse() {
        val told = mutableListOf<String>(); val report = JellyfinReport { id, what, at, paused -> told += "${id.item} $what $at $paused" }
        report.tick("jf:srv:a", 0, false, 0); assertTrue(told.isEmpty(), "it only waits")
        report.tick("jf:srv:a", 100, true, 1_000); report.tick("jf:srv:a", 2_100, true, 3_000); report.tick("jf:srv:a", 10_100, true, 11_000); report.tick("jf:srv:a", 10_200, false, 12_000)
        report.tick("youtube:song0000001", 0, true, 13_000); report.tick(null, 0, false, 14_000)
        assertEquals(listOf("a Began 100 false", "a Goes 10100 false", "a Goes 10200 true", "a Over 10200 true"), told)
        val said = JellyfinReport.said("a", 1_500, false).toString(); assertTrue("\"PositionTicks\":15000000" in said, said)
    }

    @Test fun lyricsAreAskedOfTheServerFirst(): Unit = runBlocking {
        val others = LyricsLookup { _, _, _ -> LyricsLoadState.NoLyrics }; val words = LyricsDocument("Jellyfin", "", listOf(LyricLine(0, 1, "La")))
        val lookup = ServerLyricsLookup(others) { song -> if (song.id.endsWith("a")) words else throw JellyfinException(JellyfinTrouble.Failed) }
        val directory = temporary.newFolder(); com.musicglass.data.SqliteLibraryRepository(directory).use { store -> val lyrics = SyncedLyricsRepository(store)
            assertEquals(words, (lookup.load(EmptyDesktopTrack.copy(id = "jf:srv:a"), lyrics, false) as LyricsLoadState.Loaded).document)
            assertEquals(LyricsLoadState.NoLyrics, lookup.load(EmptyDesktopTrack.copy(id = "jf:srv:b"), lyrics, false)); assertEquals(LyricsLoadState.NoLyrics, lookup.load(EmptyDesktopTrack.copy(id = "youtube:song000000a"), lyrics, false)) }
    }

    // ---- in the app

    private suspend fun waitFor(condition: () -> Boolean) = withTimeout(20_000) { while (!condition()) delay(10) }
    private fun host(directory: File) = DesktopHost(directory = directory, audioBridge = testAudioBridge(directory, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }), executor = { it.run() }, audioExecutor = { it.run() })

    @Test fun songsKeptApartNeverShareAQueue(): Unit = runBlocking { Fake().use { fake -> host(temporary.newFolder()).use { host ->
        val server = host.jellyfin.servers.api().find(fake.url); host.jellyfin.servers.add(server, host.jellyfin.servers.api().signIn(server, "Listener", "right"))
        val own = host.jellyfin.ask { songs() }.items; val other = EmptyDesktopTrack.copy(id = "youtube:song0000001", title = "Other", artist = "Band", scope = "guest", durationMs = 1000)
        // Its album is opened on the server, never looked for on YouTube Music.
        host.dispatch(DesktopCommand.OpenSongAlbum(own.first())); waitFor { host.snapshot.navigationEntry.route == WorkspaceRoute.Jellyfin }
        assertEquals("a1", host.snapshot.navigationEntry.args.jellyfin?.id)
        host.dispatch(DesktopCommand.PlayCollection(own, 0)); waitFor { host.snapshot.currentTrack.id == own.first().id }
        host.jellyfin.open(); waitFor { host.jellyfin.state.value?.active?.key == "srv1" } // Also when a song asked for the sign-in before any page did.
        host.jellyfin.servers.mix(false); host.dispatch(DesktopCommand.AddTrackToQueue(other)); host.dispatch(DesktopCommand.AddTracksToQueue(listOf(other)))
        assertTrue(host.snapshot.queueEntries.none { it.song.id == other.id }); assertTrue(host.snapshot.notificationMessage.orEmpty().startsWith("Your server's songs"))
        host.jellyfin.servers.mix(true); host.dispatch(DesktopCommand.AddTrackToQueue(other)); assertTrue(host.snapshot.queueEntries.any { it.song.id == other.id })
    } } }

    @Test fun connectingAndSigningInOnThePageShowsTheAlbums(): Unit = withOffscreenUi { ui -> Fake().use { fake ->
        val job = SupervisorJob(); val jellyfin = JellyfinHost(temporary.newFolder(), CoroutineScope(job)).apply { nearby = { emptyList() } }; val sent = CopyOnWriteArrayList<DesktopCommand>()
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) { RiffTheme(true) { JellyfinStage(jellyfin, null, "", { sent += it }) } }
        fun all(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap { all(it) }
        fun nodes(): List<SemanticsNode> = scene.semanticsOwners.toList().flatMap { all(it.rootSemanticsNode) }
        fun words(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        suspend fun until(what: String, ok: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000L
            while (!ok()) { check(System.nanoTime() < end) { "$what: ${scene.renderedText()}" }; Snapshot.sendApplyNotifications(); scene.render(System.nanoTime()).close(); delay(15) } }
        suspend fun press(label: String) { until("button $label") { nodes().any { label in words(it) && it.config.getOrNull(SemanticsActions.OnClick) != null && SemanticsProperties.Disabled !in it.config } }
            nodes().first { label in words(it) && it.config.getOrNull(SemanticsActions.OnClick) != null }.config[SemanticsActions.OnClick].action!!.invoke() }
        suspend fun type(hint: String, text: String) { until("field $hint") { nodes().any { hint in words(it) && it.config.getOrNull(SemanticsActions.SetText) != null } }
            nodes().first { hint in words(it) && it.config.getOrNull(SemanticsActions.SetText) != null }.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text)) }
        try {
            press("Connect a server"); type("Address, such as 192.168.1.20 or jellyfin.example.com", fake.url); press("Connect")
            until("warning") { scene.renderedText().any { it.startsWith("This connection is not encrypted.") } }
            type("Name", "Listener"); type("Password", "wrong"); press("Sign in"); until("refusal") { "The name or password is not right." in scene.renderedText() }
            assertFalse(scene.renderedText().any { it == "wrong" }, "a password is never shown")
            type("Password", "right"); press("Sign in"); until("albums") { "Album" in scene.renderedText() && "Home" in scene.renderedText() }
            press("Album, Band \u00b7 2024"); assertEquals("a1", (sent.last() as DesktopCommand.OpenJellyfin).card?.id)
        } finally { scene.close(); job.cancel() }
    } }
}
