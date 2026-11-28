package com.musicglass.data

import kotlin.test.*

class DownloadedLyricsRepositoryTest {
    private fun withStore(block:(SqliteLibraryRepository)->Unit){val dir=kotlin.io.path.createTempDirectory("riff-lyric-search-").toFile();try{SqliteLibraryRepository(dir).use(block)}finally{dir.deleteRecursively()}}
    @Test fun onlyCompleteDownloadsWithSavedLyricsBelongToTheCurrentScope()=withStore{store->
        val downloads=DownloadRepository(store);val cache=LyricsCacheRepository(store);val source=DownloadedLyricsRepository(store)
        fun seed(id:String,state:DownloadState,lyric:Boolean=true){val track=TrackRecord(Scopes.GUEST,"youtube:$id","Song $id",sourceKind="youtube");downloads.request(track)
            val row=downloads.get(track.scope,track.id)!!;downloads.change(row.copy(state=state,bytes=10,total=10,sha256="a".repeat(64)),setOf(row.state));if(lyric)cache.put(track.scope,track.id,"saved")}
        seed("abcdefghijk",DownloadState.Complete);seed("bcdefghijkl",DownloadState.Paused);seed("cdefghijklm",DownloadState.Failed);seed("defghijklmn",DownloadState.Transferring);seed("efghijklmno",DownloadState.Complete,false)
        assertEquals(listOf("youtube:abcdefghijk"),source.snapshot(Scopes.GUEST).rows.map{it.track.id})
        assertTrue(source.snapshot(Scopes.LOCAL).rows.isEmpty())
        store.transaction {
            upsert(TrackRecord("owner_one","youtube:abcdefghijk","Other owner"))
            execute("INSERT INTO download_job VALUES(?,?,?,10,10,?,NULL,?)","owner_one","youtube:abcdefghijk","Complete","b".repeat(64),1L)
            cache.put("owner_one","youtube:abcdefghijk","other owner words")
        }
        assertEquals("other owner words",source.snapshot("owner_one").rows.single().payload)
        assertEquals("saved",source.snapshot(Scopes.GUEST).rows.single().payload)
        val complete=downloads.get(Scopes.GUEST,"youtube:abcdefghijk")!!
        val revision=source.revisions.value;downloads.change(complete.copy(state=DownloadState.Removing),setOf(DownloadState.Complete))
        assertTrue(source.revisions.value>revision);assertTrue(source.snapshot(Scopes.GUEST).rows.isEmpty())
    }
    @Test fun revisionTracksSavedWordsAndMembershipButNotTransferProgressOrRolledBackWrites()=withStore{store->
        val repo=DownloadRepository(store);val cache=LyricsCacheRepository(store)
        val track=TrackRecord(Scopes.GUEST,"youtube:abcdefghijk","Song",sourceKind="youtube");repo.request(track)
        val start=store.lyricsSearchRevisions.value
        val row=repo.get(track.scope,track.id)!!
        repo.change(row.copy(state=DownloadState.Transferring,bytes=5,total=10),setOf(DownloadState.Queued))
        assertEquals(start,store.lyricsSearchRevisions.value)
        cache.put(track.scope,track.id,"first words");assertTrue(store.lyricsSearchRevisions.value>start)
        val changed=store.lyricsSearchRevisions.value
        HistoryRepository(store).record(ListeningSpan(track.scope,"span","occurrence",track.id,System.currentTimeMillis()-1000,1000))
        assertEquals(changed,store.lyricsSearchRevisions.value)
        assertFails {store.transaction {cache.put(track.scope,track.id,"bad words");error("rollback")}}
        assertEquals(changed,store.lyricsSearchRevisions.value);assertEquals("first words",cache.get(track.scope,track.id)!!.payload)
        store.transaction{execute("UPDATE download_job SET bytes=6 WHERE scope=? AND track_id=?",track.scope,track.id)}
        assertEquals(changed,store.lyricsSearchRevisions.value)
    }
    @Test fun candidatesAreOrderedScopedAndCannotInterpretQuerySyntax()=withStore{store->
        val fts=LyricsPhraseCandidates(store)
        fts.replace(Scopes.GUEST,sequenceOf("one" to LyricsPhraseCandidates.songTokens(listOf("copper","moon","rising")),"two" to LyricsPhraseCandidates.songTokens(listOf("coppermoon")),"three" to LyricsPhraseCandidates.songTokens(listOf("夜空に光る星"))))
        assertEquals(listOf("one","two"),fts.candidates(Scopes.GUEST,"coppermoon"))
        assertTrue(fts.candidates(Scopes.LOCAL,"coppermoon").isEmpty());assertEquals(listOf("one"),fts.candidates(Scopes.GUEST,"coppermoonrising")) // Confirmation must reject this three-line candidate.
        assertEquals(listOf("three"),fts.candidates(Scopes.GUEST,"光る"))
        assertTrue(fts.candidates(Scopes.GUEST,"\" OR *").isEmpty())
        // Another writer makes the old ranking hints stale. Necessary terms must still admit the new song.
        LyricsPhraseCandidates(store).replace(Scopes.GUEST,sequenceOf("new" to LyricsPhraseCandidates.songTokens(listOf("unseennewwords"))))
        assertEquals(listOf("new"),fts.candidates(Scopes.GUEST,"unseennewwords"))
        fts.clear();assertTrue(fts.candidates(Scopes.GUEST,"coppermoon").isEmpty())
    }
}
