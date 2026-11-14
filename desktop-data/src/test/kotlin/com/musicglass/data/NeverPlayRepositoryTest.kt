package com.musicglass.data

import org.junit.Test
import kotlin.test.*
import java.io.File
import kotlinx.coroutines.runBlocking

class NeverPlayRepositoryTest {
    private val song=NeverPlayEntry("Ab-_12345cd",false,"A song")
    private val artist=NeverPlayEntry("UCabcdefghijklmnopqrstuv",true,"An artist")
    private fun rig(block:(File,SqliteLibraryRepository)->Unit){val root=kotlin.io.path.createTempDirectory("riff-never-play-").toFile();try{SqliteLibraryRepository(File(root,"db")).use{block(root,it)}}finally{root.deleteRecursively()}}
    @Test fun onlyStableIdsAreKeptAndAMalformedListIsEmpty(){
        assertEquals(listOf(song,artist),decodeNeverPlay(encodeNeverPlay(listOf(song,artist,NeverPlayEntry("short",false),NeverPlayEntry("notachannel",true),song))))
        assertTrue(decodeNeverPlay("{not json").isEmpty());assertTrue(decodeNeverPlay(null).isEmpty())
    }
    @Test fun aSongMatchesByIdAndAnArtistByChannelNeverByName(){
        val set=NeverPlaySet(listOf(song,artist));assertTrue(set.blocks(song.key,null));assertTrue(set.blocks("zzzzzzzzzzz",artist.key))
        assertFalse(set.blocks("zzzzzzzzzzz",null));assertFalse(set.blocks(null,"UCsomeoneelse000000000"));assertTrue(NeverPlaySet(emptyList()).isEmpty)
    }
    @Test fun playbackPassesOverBlockedEntriesAndStopsWhenNoneAreLeft(){
        val blocked=setOf(1,2,4)
        assertEquals(3,neverPlayNext(1,6,blocked::contains));assertEquals(5,neverPlayNext(4,6,blocked::contains));assertEquals(-1,neverPlayNext(5,6,blocked::contains))
        assertEquals(-1,neverPlayNext(0,10){it>0});assertEquals(-1,neverPlayNext(0,500){it<=NEVER_PLAY_SKIP_LIMIT})
    }
    @Test fun eachAccountHasItsOwnDurableListAndUndo()=rig{_,db->
        val repo=NeverPlayRepository(db);repo.add("account_owner_a",song);repo.add("account_owner_a",NeverPlayEntry("bad",false))
        assertTrue(repo.contains("account_owner_a",song.key,false));assertFalse(repo.contains("account_owner_b",song.key,false));assertTrue(repo.entries("guest").isEmpty())
        assertEquals(1,repo.entries("account_owner_a").size);repo.remove("account_owner_a",song.key,false);assertTrue(repo.entries("account_owner_a").isEmpty())
        repo.add("guest",artist);assertEquals(1,repo.clear("guest"));assertTrue(repo.entries("guest").isEmpty())
    }
    @Test fun boundedImportKeepsExistingMetadataAndDatabaseReopens()=rig{_,db->
        val repo=NeverPlayRepository(db);repo.add("guest",song.copy(name="Kept",at=1))
        assertEquals(1,repo.addAll("guest",listOf(song.copy(name="Replacement"),artist)));assertEquals("Kept",repo.entries("guest").first().name)
        val wanted=List(1100){NeverPlayEntry("%011d".format(it),false,"Song $it",it.toLong())}
        repo.addAll("guest",wanted);assertEquals(NEVER_PLAY_LIMIT,repo.entries("guest").size)
        repo.add("guest",NeverPlayEntry("zzzzzzzzzzz",false,"Fresh",9999));assertEquals(NEVER_PLAY_LIMIT,repo.entries("guest").size);assertTrue(repo.contains("guest","zzzzzzzzzzz",false))
        SqliteLibraryRepository(db.directory).use{second->assertEquals(repo.entries("guest"),NeverPlayRepository(second).entries("guest"))}
    }
    @Test fun versionNineMigrationPreservesExistingRows(){
        val root=kotlin.io.path.createTempDirectory("riff-never-migration-").toFile()
        try{
            SqliteLibraryRepository(root).use{it.upsert(TrackRecord("local","kept","Kept"))}
            java.sql.DriverManager.getConnection("jdbc:sqlite:${File(root,"library.sqlite").path}").use{c->c.createStatement().use{it.execute("DROP TABLE never_play");it.dropTransitionFacts();it.execute("PRAGMA user_version=9")}}
            SqliteLibraryRepository(root).use{db->assertEquals("Kept",db.get("local","kept")!!.title);assertEquals(15L,db.query("PRAGMA user_version"){it.getLong(1)}.single());NeverPlayRepository(db).add("guest",song);assertEquals("ok",db.integrity())}
        }finally{root.deleteRecursively()}
    }
    @Test fun neverPlayBackupRoundTripsAllKnownOwnersWithoutSendingAnything()=rig{root,db->runBlocking{
        val scope="account_android_"+"a".repeat(64);val repo=NeverPlayRepository(db);repo.add("guest",song.copy(at=123));repo.add(scope,artist.copy(at=456));repo.add("account_unmapped",song)
        val file=File(root,"export.jsonl");val exported=DesktopBackupExporter(db).export(file)
        assertEquals(2,exported.counts["never_play"]);assertEquals(1,exported.skipped["unmapped_owner"])
        SqliteLibraryRepository(File(root,"restore")).use{restored->val importer=AndroidBackupImporter(restored);val p=importer.preview(file);assertTrue(p.valid,p.problems.toString());assertFalse("never_play" in p.notImported);assertEquals(2,importer.import(p).added)
            assertEquals(repo.entries("guest"),NeverPlayRepository(restored).entries("guest"));assertEquals(repo.entries(scope),NeverPlayRepository(restored).entries(scope));assertEquals(2,importer.import(importer.preview(file)).present)
        }
    }}
}
