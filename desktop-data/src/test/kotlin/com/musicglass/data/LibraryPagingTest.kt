package com.musicglass.data

import java.nio.file.Files
import org.junit.Test
import kotlin.test.*

class LibraryPagingTest {
    @Test fun everySortPagesExactlyTheWholeStableOrderAndInvalidatesOnEdits() {
        val root=Files.createTempDirectory("library-pages").toFile()
        try{SqliteLibraryRepository(root).use {store->
            store.upsertAll((0 until 1100).asSequence().map{n->TrackRecord(Scopes.LOCAL,"id-${n.toString().padStart(5,'0')}","Title ${n%7}","Artist ${n%5}","Album ${n%3}",n.toLong(),"local",addedMs=2000L-n)})
            for(sort in TrackSort.entries)for(descending in listOf(false,true)) {
                val ids=store.trackIdentities(Scopes.LOCAL,sort,descending)
                val paged=(0 until 1100 step 128).flatMap{store.pagedTracks(Scopes.LOCAL,sort,it,128,descending)}
                assertEquals(ids,paged.map{it.id},"$sort $descending")
                assertEquals(1100,ids.toSet().size)
                assertEquals(ids.reversed(),store.trackIdentities(Scopes.LOCAL,sort,!descending))
            }
            store.upsert(TrackRecord(Scopes.LOCAL,"new","A first","A","A",1,"local"))
            assertEquals("new",store.pagedTracks(Scopes.LOCAL,TrackSort.TITLE,0,1).single().id)
            assertFailsWith<IllegalArgumentException>{store.pagedTracks(Scopes.LOCAL,TrackSort.TITLE,-1,128)}
        }}finally{root.deleteRecursively()}
    }
}
