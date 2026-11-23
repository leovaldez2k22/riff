package com.musicglass.data
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlin.test.*
class ProviderLibraryCacheTest {
 private fun test(block:(File,SqliteLibraryRepository)->Unit){val root=kotlin.io.path.createTempDirectory("riff-account-cache-").toFile();try{SqliteLibraryRepository(root).use{block(root,it)}}finally{root.deleteRecursively()}}
 private fun row(id:String,position:Long=0)=ProviderLibraryRow("Albums",id,position,"{}")
 @Test fun completeRefreshReplacesOnlyItsOwnerAndReadsDoNotInvalidateMetadata()=test{root,db->
    val local=TrackRecord("local","kept","Kept");db.upsert(local);val playlist=PlaylistRepository(db).create("local","Local playlist")
    val cache=ProviderLibraryCache(db);cache.replace("account_a",1,listOf(row("first")));cache.replace("account_b",1,listOf(row("other")))
    cache.replace("account_a",2,listOf(row("second")));cache.replace("account_a",2,listOf(row("second")))
    val revision=db.revisions.value;assertEquals(listOf("second"),cache.load("account_a")!!.rows.map{it.id});assertEquals(revision,db.revisions.value)
    assertEquals(listOf("other"),cache.load("account_b")!!.rows.map{it.id});assertEquals(local.title,db.get("local","kept")!!.title);assertEquals(playlist,PlaylistRepository(db).list("local").single().id)
    assertFailsWith<IllegalArgumentException>{cache.load("guest")};assertFailsWith<IllegalArgumentException>{cache.load("local")}
    SqliteLibraryRepository(root).use{other->assertEquals(2L,ProviderLibraryCache(other).load("account_a")!!.revision);assertEquals("ok",other.integrity())}
 }
 @Test fun cancelledCommitRollsBackRowsAndRevision()=test{_,db->
    val cache=ProviderLibraryCache(db);cache.replace("account_a",1,listOf(row("before")))
    var calls=0;assertFailsWith<CancellationException>{cache.replace("account_a",2,listOf(row("after"))){++calls==1}}
    assertEquals(ProviderLibrarySnapshot(1,listOf(row("before"))),cache.load("account_a"));assertFailsWith<IllegalArgumentException>{cache.replace("account_a",0,listOf(row("older")))}
 }
 @Test fun schemaTwelveUpgradePreservesExistingLocalData(){
    val root=kotlin.io.path.createTempDirectory("riff-library-13-").toFile()
    try{SqliteLibraryRepository(root).use{it.upsert(TrackRecord("local","kept","Kept"));PlaylistRepository(it).create("guest","Kept playlist")}
        java.sql.DriverManager.getConnection("jdbc:sqlite:${File(root,"library.sqlite")}").use{c->c.createStatement().use{s->s.execute("DROP TABLE provider_library_entry");s.execute("DROP TABLE provider_library_snapshot");s.dropTransitionFacts();s.execute("PRAGMA user_version=12")}}
        SqliteLibraryRepository(root).use{db->assertEquals(18L,db.query("PRAGMA user_version"){it.getLong(1)}.single());assertEquals("Kept",db.get("local","kept")!!.title);assertEquals("Kept playlist",PlaylistRepository(db).list("guest").single().title);assertNull(ProviderLibraryCache(db).load("account_a"));assertEquals("ok",db.integrity())}
    }finally{root.deleteRecursively()}
 }
}
