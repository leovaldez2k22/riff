package com.musicglass.data

import com.musicglass.data.encore.EncorePeriod
import com.musicglass.data.encore.EncoreRange
import com.musicglass.data.encore.EncoreReadDatabase
import com.musicglass.data.encore.EncoreRepository
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.*

/** Wave A acceptance for DATA-01/02/03/04/06/07/08/09, HOST-02, HOST-07 and NET-08. */
class WaveADataLayerTest {
    private fun withStore(block:(SqliteLibraryRepository,File)->Unit) {
        val dir=kotlin.io.path.createTempDirectory("riff-wave-a-").toFile()
        try{SqliteLibraryRepository(dir).use{block(it,dir)}}finally{dir.deleteRecursively()}
    }
    private fun raw(db:File,action:(java.sql.Connection)->Unit)=java.sql.DriverManager.getConnection("jdbc:sqlite:${File(db,"library.sqlite").path}").use(action)

    @Test fun versionEighteenMigratesToNineteenAndPreservesExistingRows() {
        val dir=kotlin.io.path.createTempDirectory("riff-wave-a-v18-").toFile()
        try{
            SqliteLibraryRepository(dir).use{store->
                store.upsert(TrackRecord(Scopes.LOCAL,"kept","Kept recording","Artist","Album"))
                PlaylistRepository(store).create(Scopes.LOCAL,"Kept playlist")
                HistoryRepository(store).record(ListeningSpan(Scopes.LOCAL,"span","occurrence","kept",System.currentTimeMillis()-1000,1000))
            }
            raw(dir){connection->connection.createStatement().use{statement->
                statement.execute("DROP TABLE episode_progress")
                statement.execute("DROP TABLE recent_search")
                statement.execute("DROP TABLE radio_room")
                statement.execute("PRAGMA user_version=18")
            }}
            SqliteLibraryRepository(dir).use{store->
                assertEquals(19L,store.query("PRAGMA user_version"){it.getLong(1)}.single())
                assertEquals("Kept recording",store.get(Scopes.LOCAL,"kept")!!.title)
                assertEquals("Kept playlist",PlaylistRepository(store).list(Scopes.LOCAL).single().title)
                assertEquals(1000L,HistoryRepository(store).summary(Scopes.LOCAL).listenedMs)
                assertEquals(3L,store.query("SELECT count(*) FROM sqlite_master WHERE type='table' AND name IN('episode_progress','recent_search','radio_room')"){it.getLong(1)}.single())
                assertEquals(2L,store.query("SELECT count(*) FROM sqlite_master WHERE type='index' AND name IN('episode_progress_recent','recent_search_recent')"){it.getLong(1)}.single())
                EpisodeProgressRepository(store).save(EpisodeProgressRecord(Scopes.LOCAL,"ep-1",positionMs=1,durationMs=2))
                assertEquals("ep-1",EpisodeProgressRepository(store).get(Scopes.LOCAL,"ep-1")!!.episodeId)
                assertEquals(1,RecentSearchRepository(store).let{repo->repo.record(RecentSearchRecord(Scopes.LOCAL,"kept","song",title="Kept"));repo.list(Scopes.LOCAL).size})
                assertEquals(1,RadioRoomRepository(store).let{repo->repo.add(RadioRoomRecord(Scopes.LOCAL,"MPRE1","Kept room"));repo.list(listOf(Scopes.LOCAL)).size})
                assertEquals("ok",store.integrity())
            }
        }finally{dir.deleteRecursively()}
    }

    @Test fun freshDatabaseOpensAtVersionNineteenWithTheScopedTablesAndIndexes()=withStore{store,_->
        assertEquals(19L,store.query("PRAGMA user_version"){it.getLong(1)}.single())
        assertEquals(3L,store.query("SELECT count(*) FROM sqlite_master WHERE type='table' AND name IN('episode_progress','recent_search','radio_room')"){it.getLong(1)}.single())
        assertEquals(2L,store.query("SELECT count(*) FROM sqlite_master WHERE type='index' AND name IN('episode_progress_recent','recent_search_recent')"){it.getLong(1)}.single())
    }

    @Test fun compositeOrderIndexesServeAlbumAndArtistPages()=withStore{store,_->
        store.upsertAll((0 until 64).asSequence().map{n->TrackRecord(Scopes.LOCAL,"track-$n","Title $n","Artist ${n%4}","Album ${n%8}",artistId="artist-${n%4}",albumId="album-${n%8}",addedMs=n.toLong())})
        val album=store.query("EXPLAIN QUERY PLAN SELECT * FROM track WHERE scope=? AND album_id=? ORDER BY added_ms,id",Scopes.LOCAL,"album-1"){it.getString("detail")}
        val artist=store.query("EXPLAIN QUERY PLAN SELECT * FROM track WHERE scope=? AND artist_id=? ORDER BY added_ms,id",Scopes.LOCAL,"artist-1"){it.getString("detail")}
        assertTrue(album.any{it.contains("track_album_order")},album.toString())
        assertTrue(artist.any{it.contains("track_artist_order")},artist.toString())
        assertEquals(8,store.collection(Scopes.LOCAL,"album","album-1",50).size)
    }

    @Test fun episodeProgressRoundTripsAndIsolatesScopes()=withStore{store,_->
        val repo=EpisodeProgressRepository(store)
        repo.save(EpisodeProgressRecord(Scopes.LOCAL,"ep-1","show-1",positionMs=1000,durationMs=5000,updatedMs=100))
        repo.save(EpisodeProgressRecord(Scopes.LOCAL,"ep-2","show-1",positionMs=2000,durationMs=5000,updatedMs=200))
        repo.save(EpisodeProgressRecord(Scopes.GUEST,"ep-1","show-1",positionMs=3000,durationMs=5000,updatedMs=300))
        assertEquals(1000L,repo.get(Scopes.LOCAL,"ep-1")!!.positionMs)
        assertEquals(listOf("ep-2","ep-1"),repo.recent(listOf(Scopes.LOCAL)).map{it.episodeId})
        assertEquals(listOf("ep-2","ep-1"),repo.forShow(listOf(Scopes.LOCAL),"show-1").map{it.episodeId})
        assertEquals(2,repo.all(listOf(Scopes.LOCAL)).size)
        assertEquals(listOf(Scopes.GUEST,Scopes.LOCAL,Scopes.LOCAL),repo.all(listOf(Scopes.LOCAL,Scopes.GUEST)).map{it.scope}.sorted())
        repo.save(EpisodeProgressRecord(Scopes.LOCAL,"ep-1",showId=null,positionMs=5000,durationMs=5000,completed=true,updatedMs=400))
        val updated=repo.get(Scopes.LOCAL,"ep-1")!!
        assertTrue(updated.completed);assertEquals("show-1",updated.showId)
        repo.clear(Scopes.LOCAL)
        assertTrue(repo.all(listOf(Scopes.LOCAL)).isEmpty());assertEquals(1,repo.all(listOf(Scopes.GUEST)).size)
        assertFailsWith<IllegalArgumentException>{repo.recent(emptyList())}
    }

    @Test fun recentSearchKeepsTheNewestThirtyPerScope()=withStore{store,_->
        val repo=RecentSearchRepository(store)
        repeat(35){index->repo.record(RecentSearchRecord(Scopes.LOCAL,"query-$index","song",itemId="song-$index",title="Title $index",subtitle="Artist",updatedMs=1000L+index))}
        val local=repo.list(Scopes.LOCAL)
        assertEquals(RecentSearchRepository.MAX_PER_SCOPE,local.size)
        assertEquals("query-34",local.first().queryKey);assertTrue(local.none{it.queryKey=="query-4"})
        assertEquals(local.sortedByDescending{it.updatedMs}.map{it.queryKey},local.map{it.queryKey})
        repeat(3){index->repo.record(RecentSearchRecord(Scopes.GUEST,"guest-$index","album",title="Guest $index",updatedMs=2000L+index))}
        assertEquals(RecentSearchRepository.MAX_PER_SCOPE,repo.list(Scopes.LOCAL).size);assertEquals(3,repo.list(Scopes.GUEST).size)
        repo.record(RecentSearchRecord(Scopes.LOCAL,"query-10","artist",title="Moved",updatedMs=9000))
        assertEquals("query-10",repo.list(Scopes.LOCAL).first().queryKey)
        assertEquals(RecentSearchRepository.MAX_PER_SCOPE,repo.list(Scopes.LOCAL).size)
        repo.remove(Scopes.LOCAL,"query-10");assertEquals(29,repo.list(Scopes.LOCAL).size)
        repo.clear(Scopes.LOCAL);assertTrue(repo.list(Scopes.LOCAL).isEmpty());assertEquals(3,repo.list(Scopes.GUEST).size)
        assertFailsWith<IllegalArgumentException>{repo.list(Scopes.LOCAL,31)}
    }

    @Test fun radioRoomsAreScopedMembershipsWithFirstAddedOrder()=withStore{store,_->
        val repo=RadioRoomRepository(store)
        repo.add(RadioRoomRecord(Scopes.LOCAL,"MPRE1","Night Drive",addedMs=100))
        repo.add(RadioRoomRecord(Scopes.LOCAL,"MPRE2","Dawn",addedMs=200))
        repo.add(RadioRoomRecord(Scopes.GUEST,"MPRE1","Shared room",addedMs=50))
        assertTrue(repo.contains(listOf(Scopes.LOCAL),"MPRE1"))
        assertFalse(repo.contains(listOf(Scopes.GUEST),"MPRE2"))
        assertTrue(repo.contains(listOf(Scopes.LOCAL,Scopes.GUEST),"MPRE2"))
        repo.add(RadioRoomRecord(Scopes.LOCAL,"MPRE1","Night Drive (Live)",addedMs=999))
        assertEquals(listOf("MPRE1","MPRE2"),repo.list(listOf(Scopes.LOCAL)).map{it.handle})
        assertEquals("Night Drive (Live)",repo.list(listOf(Scopes.LOCAL)).first().title)
        repo.remove(Scopes.LOCAL,"MPRE2")
        assertFalse(repo.contains(listOf(Scopes.LOCAL),"MPRE2"));assertEquals(1,repo.list(listOf(Scopes.LOCAL)).size)
        assertEquals(1,repo.list(listOf(Scopes.GUEST)).size)
    }

    @Test fun unrelatedWritesKeepTheTrackPageCacheWhileHistoryRevisionsFollowHistoryAndMetadata()=withStore{store,_->
        val track=TrackRecord(Scopes.GUEST,"youtube:abcdefghijk","Recorded music","Artist","Album",durationMs=180_000,sourceKind="youtube")
        store.upsert(track)
        val downloads=DownloadRepository(store);downloads.request(track)
        val history=HistoryRepository(store)
        store.tracks(Scopes.GUEST)
        val clears=store.trackCacheClearCount
        val revision=store.historyRevisions.value
        val queued=downloads.get(Scopes.GUEST,track.id)!!
        downloads.change(queued.copy(state=DownloadState.Transferring,bytes=1024,total=4096),setOf(DownloadState.Queued))
        assertEquals(clears,store.trackCacheClearCount,"download progress must not evict the metadata page cache")
        assertEquals(revision,store.historyRevisions.value,"download progress is not history")
        PlaylistRepository(store).create(Scopes.GUEST,"Unrelated playlist")
        assertEquals(clears,store.trackCacheClearCount,"playlist writes must not evict the metadata page cache")
        assertEquals(revision,store.historyRevisions.value)
        history.record(ListeningSpan(Scopes.GUEST,"span","occurrence",track.id,System.currentTimeMillis()-1000,1000))
        assertTrue(store.historyRevisions.value>revision,"a committed history write bumps historyRevisions")
        assertEquals(clears,store.trackCacheClearCount,"history writes must not evict the metadata page cache")
        val afterHistory=store.historyRevisions.value
        store.upsert(track.copy(title="Refreshed title"))
        assertTrue(store.historyRevisions.value>afterHistory,"track metadata feeds history and Encore")
        assertTrue(store.trackCacheClearCount>clears,"metadata writes still evict the page cache")
        assertEquals("Refreshed title",store.tracks(Scopes.GUEST).single().title)
    }

    @Test fun rebuildingOneScopesPhraseIndexKeepsTheOtherScopeSearchable()=withStore{store,_->
        val index=LyricsPhraseCandidates(store)
        index.replace(Scopes.GUEST,sequenceOf("guest-one" to LyricsPhraseCandidates.songTokens(listOf("copper","moon","rising"))))
        LyricsPhraseCandidates(store).replace(Scopes.LOCAL,sequenceOf("local-one" to LyricsPhraseCandidates.songTokens(listOf("silver","river"))))
        assertEquals(listOf("guest-one"),index.candidates(Scopes.GUEST,"coppermoon"))
        assertEquals(listOf("local-one"),index.candidates(Scopes.LOCAL,"silverriver"))
        index.replace(Scopes.GUEST,sequenceOf("guest-two" to LyricsPhraseCandidates.songTokens(listOf("another","signal"))))
        assertTrue(index.candidates(Scopes.GUEST,"coppermoon").isEmpty())
        assertEquals(listOf("local-one"),index.candidates(Scopes.LOCAL,"silverriver"),"a guest rebuild must not wipe the local scope")
        assertEquals(1L,store.query("SELECT count(*) FROM lyrics_phrase_fts WHERE scope=?","guest"){it.getLong(1)}.single())
    }

    @Test fun repeatedEncoreSummaryHitsTheCacheAndInvalidatesAfterANewPlay()=withStore{store,_->
        store.upsert(TrackRecord(Scopes.LOCAL,"track","Recording","Artist","Album",durationMs=180_000))
        val history=HistoryRepository(store,ZoneOffset.UTC)
        val start=Instant.parse("2026-11-03T12:00:00Z").toEpochMilli()
        val day=Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC).toLocalDate()
        history.record(ListeningSpan(Scopes.LOCAL,"s1","play-1","track",start,5000,true))
        EncoreRepository(EncoreReadDatabase(store),zone={ZoneOffset.UTC}).use{encore->
            val period=EncorePeriod.containing(EncoreRange.Day,day,DayOfWeek.MONDAY,null)
            val first=encore.summary(listOf(Scopes.LOCAL),period,start+60_000,DayOfWeek.MONDAY)
            val second=encore.summary(listOf(Scopes.LOCAL),period,start+62_000,DayOfWeek.MONDAY)
            assertEquals(5000L,first.listenedMs)
            assertSame(first,second,"an unchanged history must reuse the cached summary")
            history.record(ListeningSpan(Scopes.LOCAL,"s2","play-1","track",start+60_000,5000,true))
            val third=encore.summary(listOf(Scopes.LOCAL),period,start+64_000,DayOfWeek.MONDAY)
            assertNotSame(first,third,"a committed play must invalidate the summary")
            assertEquals(10000L,third.listenedMs)
            encore.invalidateSummaryCache()
            val fourth=encore.summary(listOf(Scopes.LOCAL),period,start+64_000,DayOfWeek.MONDAY)
            assertNotSame(third,fourth)
            assertEquals(10000L,fourth.listenedMs)
        }
    }

    @Test fun collectionIdentitiesPagesWithoutChangingTheWholeInventory()=withStore{store,_->
        // Two tracks per album: a regression of SQLite's OFFSET-over-EXISTS semi-join would skip child rows.
        store.upsertAll((0 until 20).asSequence().map{n->TrackRecord(Scopes.LOCAL,"track-$n","Title $n","Artist","Album %02d".format(n/2),artistId="artist-${(n/2)%3}",albumId="album-%02d".format(n/2))})
        val all=store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ALBUM)
        assertEquals(10,all.size)
        assertEquals(all.subList(2,5),store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ALBUM,limit=3,offset=2))
        assertEquals(all.take(3),store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ALBUM,limit=3))
        assertTrue(store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ALBUM,limit=3,offset=1000).isEmpty())
        assertEquals(all,store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ALBUM))
        assertEquals(listOf("album-00","album-03","album-06","album-09"),store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ALBUM,"artist-0"))
        val artists=store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ARTIST)
        assertEquals(3,artists.size)
        assertEquals(artists.subList(1,3),store.collectionIdentities(Scopes.LOCAL,LibraryCollectionKind.ARTIST,limit=2,offset=1))
    }
}
