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
    private fun withStore(work:(java.io.File)->Unit){
        val root=kotlin.io.path.createTempDirectory("riff-album-discs-").toFile()
        try{work(root)}finally{root.deleteRecursively()}
    }
    private fun song(id:String,disc:Int?,number:Int?,title:String=id,artist:String="Band",albumId:String?="record")=
        TrackRecord(Scopes.LOCAL,id,title,artist,"Record",albumId=albumId,trackNumber=number,discNumber=disc,sourcePath="C:\\Music\\Record\\$id.flac",addedMs=1)

    /** 23 December 2026: disc 1 track 1, disc 2 track 1, disc 1 track 2... was the order of a two-disc album. */
    @Test fun anAlbumPlaysOneDiscAfterTheOther()=withStore{root->SqliteLibraryRepository(root).use{store->
        // A first disc that names no number (read: 0, never read: null) still comes before the second.
        listOf(song("2-1",2,1),song("1-2",0,2),song("2-extra",2,null),song("1-1",null,1),song("bonus",0,null),song("3-1",3,1),song("2-2",2,2)).forEach(store::upsert)
        assertEquals(listOf("1-1","1-2","2-1","2-2","2-extra","3-1","bonus"),store.collection(Scopes.LOCAL,"album","record").map{it.id})
        store.upsert(song("2-1",null,1));assertEquals(2,store.get(Scopes.LOCAL,"2-1")!!.discNumber,"saving a song that was not read again keeps its disc")
        assertFailsWith<IllegalArgumentException>{store.upsert(song("x",-1,1))}
    }}

    /** The released 0.50.0 opens only version 19, so the column comes without raising it. */
    @Test fun aLibraryFromBeforeGetsTheDiscColumnAndStaysOpenToTheReleasedApp()=withStore{root->
        SqliteLibraryRepository(root).use{it.upsert(song("a",null,1))}
        java.sql.DriverManager.getConnection("jdbc:sqlite:${java.io.File(root,"library.sqlite").path}").use{c->c.createStatement().use{it.execute("ALTER TABLE track DROP COLUMN disc_number")}}
        repeat(2){SqliteLibraryRepository(root).use{store->
            assertEquals(listOf("a"),store.tracks(Scopes.LOCAL).map{it.id});assertEquals("ok",store.integrity())
            assertEquals(19L,store.query("PRAGMA user_version"){it.getLong(1)}.single())
        }}
        SqliteLibraryRepository(root).use{store->store.upsert(song("a",2,1));assertEquals(2,store.get(Scopes.LOCAL,"a")!!.discNumber)}
    }

    /** N12: a two-disc compilation has every track number twice, which used to keep it in pieces. */
    @Test fun aTwoDiscCompilationIsOneAlbum()=withStore{root->SqliteLibraryRepository(root).use{store->
        listOf(song("1-1",1,1,artist="Ann",albumId=null),song("1-2",1,2,artist="Bob",albumId=null),song("2-1",2,1,artist="Cat",albumId=null),song("2-2",2,2,artist="Dan",albumId=null)).forEach(store::upsert)
        assertEquals(3,store.joinSplitAlbums())
        val album=store.get(Scopes.LOCAL,"1-1")!!.albumId!!
        assertEquals(listOf("1-1","1-2","2-1","2-2"),store.collection(Scopes.LOCAL,"album",album).map{it.id})
    }}
}
