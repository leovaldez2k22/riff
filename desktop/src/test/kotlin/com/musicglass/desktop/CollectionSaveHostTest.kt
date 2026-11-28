package com.musicglass.desktop

import org.junit.Rule
import org.junit.Test
import kotlin.test.*

class CollectionSaveHostTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @Test fun collectionSaveKeepsEveryOccurrenceInANewLocalPlaylist() {
        val host=hosts.create(enableDataLayer=true)
        fun await(test:()->Boolean)=kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeout(20000) { while(!test())kotlinx.coroutines.delay(10) }
        }
        await{host.snapshot.initialized}
        val song=FixtureTracks.all.first().copy(scope="local")
        host.dispatch(DesktopCommand.CreatePlaylistFromTracks("A saved collection",listOf(song,song),host.accounts.token.value))
        host.awaitIdle().get()
        await{host.snapshot.libraryPlaylists.any{it.name=="A saved collection"&&it.trackCount==2L}}
        val saved=host.snapshot.libraryPlaylists.single{it.name=="A saved collection"}
        assertEquals(2L,saved.trackCount)
        assertEquals("local",saved.scope)
        host.dispatch(DesktopCommand.OpenPlaylistDetail(saved.id))
        host.awaitIdle().get()
        await{host.snapshot.libraryPlaylists.single{it.id==saved.id}.entryIds.size==2}
        assertEquals(2,host.snapshot.libraryPlaylists.single{it.id==saved.id}.entryIds.distinct().size)
    }
}
