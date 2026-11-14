package com.musicglass.data
import java.io.File
import org.junit.Test
import kotlin.test.*
class TransitionFactsMigrationTest {
 @Test fun schema14KeepsOldRowsAndRoundTripsScopedTransitionFacts(){
  val root=kotlin.io.path.createTempDirectory("riff-v14-facts-").toFile()
  try{
   SqliteLibraryRepository(root).use{it.upsert(TrackRecord("guest","youtube:fixture0001","Existing song"))}
   java.sql.DriverManager.getConnection("jdbc:sqlite:${File(root,"library.sqlite")}").use{c->c.createStatement().use{s->s.dropTransitionFacts();s.execute("PRAGMA user_version=14")}}
   SqliteLibraryRepository(root).use{db->val row=db.get("guest","youtube:fixture0001")!!;assertNull(row.trackNumber);assertFalse(row.isLive);assertFalse(row.isVideo);db.upsert(row.copy(trackNumber=4,isVideo=true));assertEquals(15L,db.query("PRAGMA user_version"){it.getLong(1)}.single())}
   SqliteLibraryRepository(root).use{db->assertEquals(4,db.get("guest","youtube:fixture0001")!!.trackNumber);assertTrue(db.get("guest","youtube:fixture0001")!!.isVideo);assertEquals("ok",db.integrity())}
  }finally{root.deleteRecursively()}
 }
}
