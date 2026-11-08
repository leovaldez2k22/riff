package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.*

class CollectionNavigationTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @Test fun albumAndArtistOutsideTheLegacyProjectionOpenWithTheirAuthoritativeHeaders():Unit=runBlocking {
        val directory=kotlin.io.path.createTempDirectory("riff-collection-navigation-").toFile()
        try {
            SqliteLibraryRepository(File(directory,"library")).use { store ->
                store.upsertAll((0 until 800).asSequence().map { index ->
                    TrackRecord(Scopes.LOCAL,"track-$index","Track %04d".format(index),artist="Artist %04d".format(index),album="Album %04d".format(index),artistId="artist-$index",albumId="album-$index")
                })
            }
            val host=hosts.create(directory,enableDataLayer=true)
            withTimeout(30_000){host.state.first{it.initialized&&!it.busy&&it.libraryCount==800L}}
            assertFalse(host.snapshot.libraryTracks.any{it.id=="track-799"},"The target must be outside the legacy 500-track projection")
            val pages=assertNotNull(host.collectionPages)
            assertEquals(800,pages.identities(LibraryCollectionKind.ALBUM).size)
            host.dispatch(DesktopCommand.OpenAlbumDetail("album-799"))
            val album=withTimeout(30_000){host.state.first{it.collectionId=="album-799"&&it.collectionState is PageState.Ready}}
            assertEquals("Album 0799",album.collectionHeader?.title)
            assertEquals(listOf("track-799"),album.collectionTracks.map{it.id})
            assertEquals(1L,album.collectionCount)
            host.dispatch(DesktopCommand.OpenArtistDetail("artist-799"))
            val artist=withTimeout(30_000){host.state.first{it.collectionId=="artist-799"&&it.collectionState is PageState.Ready}}
            assertEquals("Artist 0799",artist.collectionHeader?.title)
            assertEquals(listOf("track-799"),artist.collectionTracks.map{it.id})
            assertEquals(listOf("album-799"),pages.identities(LibraryCollectionKind.ALBUM,"artist-799"))
            host.close()
        } finally { directory.deleteRecursively() }
    }
}
