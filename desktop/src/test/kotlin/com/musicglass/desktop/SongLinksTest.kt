package com.musicglass.desktop

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Parity register, YouTubeMusicProvider albumFor / artistFor: View album and View artist look up a streamed song's ids. */
class SongLinksTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private val watch by lazy { Json.parseToJsonElement(javaClass.getResource("/provider/watch-next-unofficial-video.json")!!.readText()) }
    private val streamed = FixtureTracks.all.first().copy(id = "youtube:fxsong00001", sourcePath = "youtube:fxsong00001", scope = "guest", albumId = null, artistId = null)

    private fun DesktopHost.lookup(answer: suspend (String, String) -> Pair<String?, String?>) {
        val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(this) as HostContext
        context.songLinkLookup = answer
    }

    @Test fun theSongsOwnRowNamesItsAlbumAndArtist() {
        assertEquals("MPREb_fixtureAlbum01" to "UCfixtureArtist00000001", songLinksFrom(watch, "fxsong00001"))
        assertEquals(null to null, songLinksFrom(watch, "notInAnswer"))
    }

    @Test fun viewAlbumOpensTheLookedUpYouTubeMusicAlbum() = runBlocking {
        val asked = mutableListOf<String>()
        val host = hosts.create()
        host.lookup { id, _ -> asked += id; "MPREb_fixtureAlbum01" to "UCfixtureArtist00000001" }
        host.dispatch(DesktopCommand.OpenSongAlbum(streamed))
        withTimeout(10_000) { host.state.first { it.catalogRequest.id == "MPREb_fixtureAlbum01" } }
        host.dispatch(DesktopCommand.OpenSongArtist(streamed))
        withTimeout(10_000) { host.state.first { it.catalogRequest.id == "UCfixtureArtist00000001" } }
        assertEquals(listOf("fxsong00001", "fxsong00001"), asked)
    }

    @Test fun aKnownIdIsUsedAsItIsAndNothingIsAsked() = runBlocking<Unit> {
        val host = hosts.create()
        host.lookup { _, _ -> error("not asked") }
        host.dispatch(DesktopCommand.OpenSongAlbum(streamed.copy(albumId = "MPREb_known")))
        withTimeout(10_000) { host.state.first { it.catalogRequest.id == "MPREb_known" } }
    }

    @Test fun noIdSaysSoInAndroidsWords() = runBlocking<Unit> {
        val host = hosts.create()
        host.lookup { _, _ -> null to null }
        host.dispatch(DesktopCommand.OpenSongArtist(streamed))
        assertEquals(ARTIST_UNAVAILABLE, withTimeout(10_000) { host.state.first { it.notificationMessage == ARTIST_UNAVAILABLE } }.notificationMessage)
        host.lookup { _, _ -> error("offline") }
        host.dispatch(DesktopCommand.OpenSongAlbum(streamed))
        withTimeout(10_000) { host.state.first { it.notificationMessage == ALBUM_UNAVAILABLE } }
    }
}
