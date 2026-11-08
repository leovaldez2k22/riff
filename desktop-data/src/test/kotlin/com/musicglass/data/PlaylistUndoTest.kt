package com.musicglass.data

import java.nio.file.Files
import kotlin.test.*

class PlaylistUndoTest {
    @Test fun sortRemoveAndDeleteRestoreExactDuplicateOccurrences() {
        val root=Files.createTempDirectory("playlist-undo").toFile()
        try{SqliteLibraryRepository(root).use{store->
            val repo=PlaylistRepository(store);val id=repo.create(Scopes.LOCAL,"Duplicates")
            val first=TrackRecord(Scopes.LOCAL,"a","Zebra");val second=TrackRecord(Scopes.LOCAL,"b","Apple")
            val original=listOf(repo.add(Scopes.LOCAL,id,first),repo.add(Scopes.LOCAL,id,second),repo.add(Scopes.LOCAL,id,first))
            val before=repo.snapshotLocal(id)
            repo.sortLocal(id,TrackSort.TITLE)
            assertEquals(listOf(original[1],original[0],original[2]),repo.entries(Scopes.LOCAL,id).map{it.entryId})
            repo.restoreLocal(before);assertEquals(original,repo.entries(Scopes.LOCAL,id).map{it.entryId})
            repo.remove(Scopes.LOCAL,id,original[2]);repo.restoreLocal(before)
            assertEquals(original,repo.entries(Scopes.LOCAL,id).map{it.entryId})
            repo.delete(Scopes.LOCAL,id);assertTrue(repo.list(Scopes.LOCAL).isEmpty())
            repo.restoreLocal(before);assertEquals(original,repo.entries(Scopes.LOCAL,id).map{it.entryId})
            assertEquals(listOf("a","b","a"),repo.entries(Scopes.LOCAL,id).map{it.track.id})
            val extra=repo.add(Scopes.LOCAL,id,second);repo.restoreLocal(before)
            assertEquals(original+extra,repo.entries(Scopes.LOCAL,id).map{it.entryId})
        }}finally{root.deleteRecursively()}
    }
}
