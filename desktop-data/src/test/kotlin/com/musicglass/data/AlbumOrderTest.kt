package com.musicglass.data

import kotlin.test.*

/** Desktop list N3 (22 December 2026): an album from this PC opened in the order its files were found. */
class AlbumOrderTest {
    @Test fun albumsFollowTheirTrackNumbersAndThenTheirTitles() {
        val root=kotlin.io.path.createTempDirectory("riff-album-order-").toFile()
        try{SqliteLibraryRepository(root).use{store->
            fun song(id:String,title:String,number:Int?,added:Long)=TrackRecord(Scopes.LOCAL,id,title,"Band","Record",albumId="record",trackNumber=number,addedMs=added)
            store.upsert(song("c","Closing",10,1));store.upsert(song("b","Middle",2,2));store.upsert(song("x","zebra",null,3));store.upsert(song("y","Apple",null,4));store.upsert(song("a","Opening",1,5))
            assertEquals(listOf("Opening","Middle","Closing","Apple","zebra"),store.collection(Scopes.LOCAL,"album","record").map{it.title})
        }}finally{root.deleteRecursively()}
    }
}
