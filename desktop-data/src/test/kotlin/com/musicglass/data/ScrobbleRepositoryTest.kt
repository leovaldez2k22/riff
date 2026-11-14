package com.musicglass.data
import java.io.File
import kotlin.test.*
class ScrobbleRepositoryTest {
    private fun test(block:(File,SqliteLibraryRepository)->Unit){val root=kotlin.io.path.createTempDirectory("riff-scrobble-db-").toFile();try{SqliteLibraryRepository(root).use{block(root,it)}}finally{root.deleteRecursively()}}
    @Test fun pendingRowsAndCooldownsSurviveReopenAndOwnerClearKeepsTheDeviceConnection()=test{root,db->
        var now=1800000000000L;val repo=ScrobbleRepository(db){now}
        repo.add("listenbrainz",ScrobblePendingRecord("a","guest",now,"[]"));repo.add("listenbrainz",ScrobblePendingRecord("b","account_a",now,"[]"));repo.add("lastfm",ScrobblePendingRecord("c","account_a",now,"[]"))
        repo.set("listenbrainz_on","true");repo.set("listenbrainz_user","Fixture");repo.later("listenbrainz",listOf("a"),30000)
        SqliteLibraryRepository(root).use{other->val again=ScrobbleRepository(other){now};assertEquals(1,again.due("listenbrainz").size);assertEquals(1,again.rows("listenbrainz").first().attempts)}
        assertEquals(2,repo.clearScope("account_a"));assertEquals(listOf("a"),repo.rows("listenbrainz").map{it.id});assertTrue(repo.rows("lastfm").isEmpty());assertEquals("true",repo.preference("listenbrainz_on"))
        now+=30000;assertEquals(listOf("a"),repo.due("listenbrainz").map{it.id});repo.disconnect("listenbrainz");assertTrue(repo.rows("listenbrainz").isEmpty());assertNull(repo.preference("listenbrainz_user"))
    }
    @Test fun schemaElevenAddsOutboxWithoutChangingExistingPlaylists() {
        val root=kotlin.io.path.createTempDirectory("riff-scrobble-migrate-").toFile()
        try{var id="";SqliteLibraryRepository(root).use{db->id=PlaylistRepository(db).create("local","Kept")}
            java.sql.DriverManager.getConnection("jdbc:sqlite:${File(root,"library.sqlite")}").use{c->c.createStatement().use{s->s.execute("DROP TABLE scrobble_pending");s.execute("DROP TABLE scrobble_preference");s.dropTransitionFacts();s.execute("PRAGMA user_version=11")}}
            SqliteLibraryRepository(root).use{db->assertEquals(16L,db.query("PRAGMA user_version"){it.getLong(1)}.single());assertEquals(id,PlaylistRepository(db).list("local").single().id);assertEquals("ok",db.integrity());assertTrue(ScrobbleRepository(db).rows("listenbrainz").isEmpty())}
        }finally{root.deleteRecursively()}
    }
}
