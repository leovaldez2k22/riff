package com.musicglass.data

import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

class PlaylistImportsTest {
    private fun test(block:(File,SqliteLibraryRepository)->Unit){val root=kotlin.io.path.createTempDirectory("riff-import-lists-").toFile();try{SqliteLibraryRepository(root).use{block(root,it)}}finally{root.deleteRecursively()}}
    private fun songs()=listOf("song0000001","song0000002","song0000001").map{TrackRecord("guest","youtube:$it",it,sourceKind="youtube")}
    @Test fun ownersAndOccurrencesSurviveAReopenAndUnverifiedIsRejected()=test{root,db->
        val repo=PlaylistImportRepository(db);val id=UUID.randomUUID().toString();repo.save("account_a",id,"Mix",songs())
        assertEquals(3,repo.entries("account_a",id).map{it.entryId}.distinct().size);assertTrue(PlaylistRepository(db).list("account_b").isEmpty())
        assertFailsWith<IllegalArgumentException>{repo.save("unverified",UUID.randomUUID().toString(),"No",songs())}
        assertEquals(listOf("youtube:song0000001","youtube:song0000002","youtube:song0000001"),repo.entries("account_a",id).map{it.track.id})
        repo.writeDraft("account_a",id,"{}");assertEquals(PlaylistDraft(id,"{}"),repo.draft("account_a"));assertNull(repo.draft("account_b"))
        SqliteLibraryRepository(root).use{reopened->assertEquals(3,PlaylistImportRepository(reopened).entries("account_a",id).size)}
        PlaylistRepository(db).delete("account_a",id);assertTrue(PlaylistRepository(db).list("account_a").isEmpty())
    }
    @Test fun interruptedSaveRollsBackAndCommitBeforeDraftRemovalResumesWithoutADuplicate()=test{_,db->
        val id=UUID.randomUUID().toString();val repo=PlaylistImportRepository(db);repo.writeDraft("guest",id,"preview")
        assertFailsWith<IllegalStateException>{PlaylistImportRepository(db){if(it=="entry:1")error("power loss")}.save("guest",id,"Mix",songs())}
        assertTrue(PlaylistRepository(db).list("guest").isEmpty());assertEquals("preview",repo.draft("guest")?.payload)
        repo.save("guest",id,"Mix",songs());repo.save("guest",repo.draft("guest")!!.id,"Mix",songs())
        assertEquals(1,PlaylistRepository(db).list("guest").size);assertEquals(3,repo.entries("guest",id).size);assertEquals("ok",db.integrity())
    }
    @Test fun confirmedCopyReadsTheAccountOnResumeAndPreservesRepeats()=test{_,db->runBlocking {
        val store=PlaylistImportRepository(db);val id=UUID.randomUUID().toString();store.save("account_c",id,"Mix",songs());val service=PlaylistCopyService(store)
        val account=mutableListOf<String>();var made=0;var failAt=2;var reads=0
        val target=PlaylistCopyTarget({made++;Result.success("PLfixture")},{reads++;Result.success(account.toList())},{_,v->account+=v;if(account.size==failAt)Result.failure(java.io.IOException("lost reply"))else Result.success(Unit)})
        assertNotNull(service.copy("account_c",id,false,target,{true}).error);assertEquals(0,made)
        val first=service.copy("account_c",id,true,target,{true});assertEquals(1,first.added);assertNotNull(first.error)
        assertEquals("PLfixture",store.copyState("account_c",id).remoteId);assertEquals(1,store.copyState("account_c",id).copied.size)
        failAt=-1
        val second=PlaylistCopyService(store).copy("account_c",id,true,target,{true});assertNull(second.error);assertEquals(1,second.added);assertEquals(1,made);assertEquals(1,reads)
        assertEquals(listOf("song0000001","song0000002","song0000001"),account)
        val other=UUID.randomUUID().toString();store.save("account_c",other,"Other",songs());assertNotNull(service.copy("account_c",other,true,target,{false}).error);assertEquals(1,made)
    }}
    @Test fun schemaTenMigrationRetainsPlaylistsAndAddsOnlyImportCopyMetadata() {
        val root=kotlin.io.path.createTempDirectory("riff-import-migrate-").toFile()
        try {val id=UUID.randomUUID().toString();SqliteLibraryRepository(root).use{PlaylistImportRepository(it).save("guest",id,"Kept",songs())}
            java.sql.DriverManager.getConnection("jdbc:sqlite:${File(root,"library.sqlite")}").use{c->c.createStatement().use{s->for(t in listOf("playlist_copied","playlist_copy","playlist_import"))s.execute("DROP TABLE $t");s.dropTransitionFacts();s.execute("PRAGMA user_version=10")}}
            SqliteLibraryRepository(root).use{db->assertEquals(17L,db.query("PRAGMA user_version"){it.getLong(1)}.single());assertEquals(3,PlaylistImportRepository(db).entries("guest",id).size);assertEquals("ok",db.integrity())}
        }finally{root.deleteRecursively()}
    }
    @Test fun scopedBatchSortAndUndoPreserveOtherOwnersAndCopyReceipts()=test{_,db->
        val id=UUID.randomUUID().toString();val imported=PlaylistImportRepository(db);imported.save("guest",id,"Guest",songs());imported.save("account_a",id,"Account",songs())
        imported.bindCopy("account_a",id,"PLfixture");imported.markCopied("account_a",id,imported.entries("account_a",id).first().entryId)
        val repo=PlaylistRepository(db);val before=repo.snapshotLocal(id,"account_a")
        assertEquals(1 to 1,repo.addBatchLocal(id,listOf(songs().first(),TrackRecord("guest","youtube:song0000003","Added",sourceKind="youtube")),"account_a"))
        repo.sortLocal(id,TrackSort.TITLE,true,"account_a");assertEquals(4,repo.entries("account_a",id).size);assertEquals(3,repo.entries("guest",id).size)
        repo.delete("account_a",id);repo.restoreLocal(before);assertEquals(3,repo.entries("account_a",id).size)
        assertEquals("PLfixture",imported.copyState("account_a",id).remoteId);assertEquals(1,imported.copyState("account_a",id).copied.size);assertEquals("Guest",repo.list("guest").single().title)
    }
}
