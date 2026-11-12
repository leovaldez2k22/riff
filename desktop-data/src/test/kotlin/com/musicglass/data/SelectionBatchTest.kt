package com.musicglass.data

import org.junit.Test
import java.io.File
import kotlin.test.*

class SelectionBatchTest {
    private fun rig(block:(SqliteLibraryRepository)->Unit){val root=kotlin.io.path.createTempDirectory("riff-selection-data-").toFile();try{SqliteLibraryRepository(root).use(block)}finally{root.deleteRecursively()}}
    @Test fun batchReadsTheWholePlaylistAndPreservesOrderWithoutDuplicates()=rig{store->
        val lists=PlaylistRepository(store);val id=lists.create("local","Local")
        val existing=List(501){TrackRecord("local","s$it","Song $it")};lists.addBatchLocal(id,existing)
        val revision=store.revisions.value
        val picks=listOf(existing.last(),TrackRecord("guest","new-b","B"),TrackRecord("guest","new-d","D"),TrackRecord("guest","new-c","C"),TrackRecord("guest","new-b","B"))
        assertEquals(3 to 2,lists.addBatchLocal(id,picks));assertEquals(revision+1,store.revisions.value)
        assertEquals(listOf("new-b","new-d","new-c"),lists.entries("local",id,500,501).map{it.track.id})
        assertEquals(0 to 5,lists.addBatchLocal(id,picks));assertEquals(504L,lists.count("local",id))
    }
    @Test fun failedBatchRollsBackAndRemoteDestinationIsRefused()=rig{store->
        val lists=PlaylistRepository(store);val id=lists.create("local","Local")
        assertFails{lists.addBatchLocal(id,listOf(TrackRecord("guest","good","Good"),TrackRecord("guest","bad","Bad",sourceKind="invalid")))}
        assertEquals(0L,lists.count("local",id));assertNull(store.get("local","good"))
        store.transaction{execute("UPDATE playlist SET remote_id='remote' WHERE scope='local' AND id=?",id)}
        assertFails{lists.addBatchLocal(id,listOf(TrackRecord("guest","good","Good")))}
    }
    @Test fun historyRowsAreOccurrencesAndNeverLeakAnotherOwner()=rig{store->
        val history=HistoryRepository(store);store.upsert(TrackRecord("guest","song","Song"));store.upsert(TrackRecord("account_other","other","Other"))
        history.record(ListeningSpan("guest","a","first","song",10000,5000));history.record(ListeningSpan("guest","b","second","song",20000,5000));history.record(ListeningSpan("account_other","c","private","other",30000,5000))
        assertEquals(listOf("second","first"),history.recentOccurrences(listOf("local","guest")).map{it.occurrence})
        assertEquals(listOf("first"),history.recentOccurrences(listOf("guest"),1,1).map{it.occurrence})
    }
}
