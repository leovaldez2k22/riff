package com.musicglass.data

import java.nio.file.Files
import kotlin.test.*

class LibraryCollectionsTest {
    @Test fun inventoriesCoverTheWholeStoreAndKeepIdsScopesAndArtistAlbums() {
        val root=Files.createTempDirectory("collection-inventory").toFile()
        try{SqliteLibraryRepository(root).use{store->
            store.upsertAll((0 until 1200).asSequence().map{n->TrackRecord(Scopes.LOCAL,"track-$n","Title ${n.toString().padStart(4,'0')}","Artist $n","Album $n",artistId="artist-$n",albumId="album-$n")})
            store.upsert(TrackRecord(Scopes.LOCAL,"last-extra","Second song","Artist 1199","Album 1199",artistId="artist-1199",albumId="album-1199"))
            store.upsert(TrackRecord(Scopes.GUEST,"guest","Private scope","Guest artist","Guest album",artistId="guest-artist",albumId="guest-album"))
            val albums=store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ALBUM)
            val artists=store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ARTIST)
            assertEquals(1200,albums.size);assertEquals(1200,artists.size)
            assertFalse(albums.contains("guest-album"));assertFalse(artists.contains("guest-artist"))
            assertTrue("album-1199" in albums);assertTrue("artist-1199" in artists)
            val card=store.collectionRecords(Scopes.LOCAL,LibraryCollectionKind.ALBUM,listOf("album-1199")).single()
            assertEquals("Album 1199",card.title);assertEquals("Artist 1199",card.subtitle);assertEquals(2L,card.trackCount)
            assertEquals("track-1199",card.representative.id)
            assertEquals(listOf("album-1199"),store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ALBUM,"artist-1199"))
            val selected=albums.takeLast(64).reversed()
            assertEquals(selected,store.collectionRecords(Scopes.LOCAL,LibraryCollectionKind.ALBUM,selected).map{it.id})
            assertTrue(store.collectionRecords(Scopes.LOCAL,LibraryCollectionKind.ALBUM,listOf("' OR 1=1 --")).isEmpty())
            assertFailsWith<IllegalArgumentException>{store.collectionRecords(Scopes.LOCAL,LibraryCollectionKind.ALBUM,List(129){"id-$it"})}
        }}finally{root.deleteRecursively()}
    }
    @Test fun metadataRevisionIgnoresHistoryAndRollbacksButTracksCommittedMetadata() {
        val root=Files.createTempDirectory("metadata-revision").toFile()
        try{SqliteLibraryRepository(root).use{store->
            val initial=store.metadataRevisions.value
            store.upsert(TrackRecord(Scopes.LOCAL,"one","One","Artist","Album"))
            assertEquals(initial+1,store.metadataRevisions.value)
            val committed=store.metadataRevisions.value
            store.setPrivacy(Scopes.LOCAL,PrivacyPreferences(retentionDays=0))
            HistoryRepository(store).record(ListeningSpan(Scopes.LOCAL,"span","occurrence","one",System.currentTimeMillis(),5000))
            assertEquals(committed,store.metadataRevisions.value)
            assertFailsWith<IllegalStateException>{store.transaction{upsert(TrackRecord(Scopes.LOCAL,"rollback","Rollback","Other","Other"));error("rollback")}}
            assertEquals(committed,store.metadataRevisions.value);assertNull(store.get(Scopes.LOCAL,"rollback"))
            store.transaction {
                try{savepoint{upsert(TrackRecord(Scopes.LOCAL,"savepoint","Savepoint","Other","Other"));error("savepoint")}}catch(_:IllegalStateException){}
            }
            assertEquals(committed,store.metadataRevisions.value);assertNull(store.get(Scopes.LOCAL,"savepoint"))
            store.upsert(TrackRecord(Scopes.LOCAL,"two","Two","Artist","Album"))
            assertEquals(committed+1,store.metadataRevisions.value)
        }}finally{root.deleteRecursively()}
    }
}
