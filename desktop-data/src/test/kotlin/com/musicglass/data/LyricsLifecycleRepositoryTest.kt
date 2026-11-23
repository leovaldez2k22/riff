package com.musicglass.data

import java.io.File
import kotlin.test.*

/** Storage-only receipts are fakes; these tests make no codec/playback claim. */
class LyricsLifecycleRepositoryTest {
    private fun withStore(body:(SqliteLibraryRepository)->Unit){val root=kotlin.io.path.createTempDirectory("riff-lyric-life-").toFile();try{SqliteLibraryRepository(root).use(body)}finally{root.deleteRecursively()}}
    private fun payload(words:String="saved words")="""{"v":1,"raw":"$words","format":"txt","source":"fixture","url":"","offset":350,"romanMode":"Both","romanized":true}"""
    private fun complete(db:SqliteLibraryRepository,id:String="youtube:abcdefghijk",sha:String="a".repeat(64)) {
        val downloads=DownloadRepository(db,{100L});downloads.request(TrackRecord(Scopes.GUEST,id,"Recording",sourceKind="youtube"))
        val job=downloads.get(Scopes.GUEST,id)!!;assertTrue(downloads.change(job.copy(state=DownloadState.Complete,bytes=10,total=10,sha256=sha),setOf(job.state)))
    }
    @Test fun lyricsBeforeAndAfterCompletionArePinnedOutsideTheEightyDocumentCache()=withStore{db->
        val cache=LyricsCacheRepository(db,{100L});val id="youtube:abcdefghijk"
        cache.put(Scopes.GUEST,id,payload(),1);assertNull(cache.downloaded(Scopes.GUEST,id));complete(db)
        assertEquals(payload(),cache.downloaded(Scopes.GUEST,id)!!.payload)
        cache.put(Scopes.GUEST,id,payload("upgraded"),2)
        repeat(90){cache.put(Scopes.GUEST,"other-$it",payload("other $it"),10L+it)}
        assertNull(cache.get(Scopes.GUEST,id));assertEquals(80L,db.query("SELECT count(*) FROM lyrics_cache WHERE scope='guest'"){it.getLong(1)}.single())
        assertEquals(payload("upgraded"),cache.downloaded(Scopes.GUEST,id)!!.payload)
        assertEquals(payload("upgraded"),DownloadedLyricsRepository(db).snapshot(Scopes.GUEST).rows.single().payload)
    }
    @Test fun changedAudioReceiptCannotReuseOldLyricsOrErasePreferencesAndScopesStayIsolated()=withStore{db->
        val cache=LyricsCacheRepository(db);val id="youtube:abcdefghijk";complete(db)
        cache.put(Scopes.GUEST,id,payload());cache.setPreferences(Scopes.GUEST,id,LyricsCacheRepository.documentId(Scopes.GUEST,id,payload()),450,"Both")
        db.upsert(TrackRecord("owner_one",id,"Other recording",sourceKind="youtube"))
        db.transaction{execute("INSERT INTO download_job VALUES(?,?,'Complete',10,10,?,NULL,1)","owner_one",id,"c".repeat(64))}
        cache.put("owner_one",id,payload("private words"))
        val downloads=DownloadRepository(db);val job=downloads.get(Scopes.GUEST,id)!!
        downloads.change(job.copy(sha256="b".repeat(64)),setOf(DownloadState.Complete))
        assertNull(cache.downloaded(Scopes.GUEST,id));assertNull(cache.get(Scopes.GUEST,id));assertEquals(450,cache.preferences(Scopes.GUEST,id)!!.offsetMs)
        assertEquals(payload("private words"),cache.downloaded("owner_one",id)!!.payload)
        cache.put(Scopes.GUEST,id,payload("new receipt words"));assertEquals(payload("new receipt words"),cache.downloaded(Scopes.GUEST,id)!!.payload)
        downloads.change(downloads.get(Scopes.GUEST,id)!!.copy(state=DownloadState.Removing),setOf(DownloadState.Complete));downloads.forget(Scopes.GUEST,id)
        assertEquals(0L,db.query("SELECT count(*) FROM downloaded_lyrics WHERE scope='guest'"){it.getLong(1)}.single())
        assertNotNull(cache.preferences(Scopes.GUEST,id));assertNotNull(cache.downloaded("owner_one",id))
    }
    @Test fun retryMarkersAreBoundedIdentitySpecificAndNotNetworkCacheEntries()=withStore{db->
        val cache=LyricsCacheRepository(db)
        repeat(90){cache.markChecked(Scopes.GUEST,"song-$it","recording-$it",it.toLong())}
        assertEquals(80L,db.query("SELECT count(*) FROM lyrics_retry"){it.getLong(1)}.single())
        assertNull(cache.checkedAt(Scopes.GUEST,"song-0","recording-0"));assertEquals(89,cache.checkedAt(Scopes.GUEST,"song-89","recording-89"))
        assertNull(cache.checkedAt(Scopes.GUEST,"song-89","changed recording"));assertNull(cache.checkedAt("owner_one","song-89","recording-89"))
        cache.clearNetwork(Scopes.GUEST);assertEquals(89,cache.checkedAt(Scopes.GUEST,"song-89","recording-89"))
    }
    @Test fun documentBoundUsesUtf8BytesAndPreferencesDoNotRefreshFetchAge()=withStore{db->
        val cache=LyricsCacheRepository(db);val id="song"
        assertFailsWith<IllegalArgumentException>{cache.put(Scopes.GUEST,id,"é".repeat(LyricsCacheRepository.MAX_PAYLOAD_BYTES/2+1))}
        cache.put(Scopes.GUEST,id,payload(),123)
        cache.setPreferences(Scopes.GUEST,id,LyricsCacheRepository.documentId(Scopes.GUEST,id,payload()),400,"Romanized")
        assertEquals(123,cache.get(Scopes.GUEST,id)!!.fetchedMs)
        cache.put(Scopes.GUEST,id,payload("replacement"),456)
        assertFailsWith<IllegalStateException>{cache.setPreferences(Scopes.GUEST,id,LyricsCacheRepository.documentId(Scopes.GUEST,id,payload()),0,"Original")}
        assertEquals(400,cache.preferences(Scopes.GUEST,id)!!.offsetMs)
    }
    @Test fun schemaFifteenPromotesCompleteLegacyLyricsBeforePruningAndKeepsPreferences(){
        val root=kotlin.io.path.createTempDirectory("riff-lyric-v15-").toFile();val id="youtube:abcdefghijk"
        try{
            SqliteLibraryRepository(root).use{db->complete(db);db.transaction{
                execute("INSERT INTO lyrics_cache VALUES(?,?,'document-v1',?,1)",Scopes.GUEST,id,payload())
                repeat(100){execute("INSERT INTO lyrics_cache VALUES(?,?,'document-v1',?,?)",Scopes.GUEST,"newer-$it",payload(),10L+it)}
            }}
            java.sql.DriverManager.getConnection("jdbc:sqlite:${File(root,"library.sqlite")}").use{c->c.createStatement().use{it.dropLyricsLifecycle();it.execute("PRAGMA user_version=15")}}
            SqliteLibraryRepository(root).use{db->val cache=LyricsCacheRepository(db)
                assertEquals(17L,db.query("PRAGMA user_version"){it.getLong(1)}.single());assertNull(cache.get(Scopes.GUEST,id));assertEquals(payload(),cache.downloaded(Scopes.GUEST,id)!!.payload)
                assertEquals(LyricsCacheRepository.Preferences(350,"Both"),cache.preferences(Scopes.GUEST,id));assertEquals(80L,db.query("SELECT count(*) FROM lyrics_cache"){it.getLong(1)}.single());assertEquals("ok",db.integrity())
            }
        }finally{root.deleteRecursively()}
    }
    @Test fun interruptedSchemaFifteenMigrationRollsBackAndCanBeRetried(){
        val root=kotlin.io.path.createTempDirectory("riff-lyric-v15-rollback-").toFile()
        try{
            SqliteLibraryRepository(root).use{LyricsCacheRepository(it).put(Scopes.GUEST,"kept",payload())}
            val url="jdbc:sqlite:${File(root,"library.sqlite")}";java.sql.DriverManager.getConnection(url).use{c->c.createStatement().use{it.dropLyricsLifecycle();it.execute("PRAGMA user_version=15")}}
            assertFails{SqliteLibraryRepository(root){if(it==LibraryMigrationCheckpoint.AFTER_DDL)error("Injected migration failure")}.close()}
            java.sql.DriverManager.getConnection(url).use{c->c.createStatement().use{s->
                s.executeQuery("PRAGMA user_version").use{it.next();assertEquals(15,it.getInt(1))}
                s.executeQuery("SELECT count(*) FROM sqlite_master WHERE name='downloaded_lyrics'").use{it.next();assertEquals(0,it.getInt(1))}
            }}
            SqliteLibraryRepository(root).use{db->assertEquals(payload(),LyricsCacheRepository(db).get(Scopes.GUEST,"kept")!!.payload);assertEquals("ok",db.integrity())}
        }finally{root.deleteRecursively()}
    }
}
