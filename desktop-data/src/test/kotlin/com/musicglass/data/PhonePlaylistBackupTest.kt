package com.musicglass.data

import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*
class PhonePlaylistBackupTest {
    @Test fun compatibleNamedListsRoundTripWithOrderRepeatsAndNoCopyBinding()=runBlocking {
        val root=kotlin.io.path.createTempDirectory("riff-phone-backup-").toFile()
        try{SqliteLibraryRepository(File(root,"source")).use {source->
            val id=UUID.randomUUID().toString();val scope="account_android_"+"a".repeat(64);val repo=PlaylistImportRepository(source)
            repo.save(scope,id,"From phone",listOf("song0000001","song0000002","song0000001").map{TrackRecord(scope,"youtube:$it",it,sourceKind="youtube")});repo.bindCopy(scope,id,"PLold")
            val out=File(root,"backup.jsonl");val exported=DesktopBackupExporter(source).export(out);assertEquals(1,exported.counts["phone_list"]);assertEquals(3,exported.counts["phone_song"]);assertFalse(out.readText().contains("PLold"))
            SqliteLibraryRepository(File(root,"target")).use{target->val importer=AndroidBackupImporter(target);val preview=importer.preview(out);assertTrue(preview.valid,preview.problems.toString());assertTrue(preview.notImported.isEmpty());assertEquals(4,importer.import(preview).added)
                val copied=PlaylistImportRepository(target);assertEquals(listOf("youtube:song0000001","youtube:song0000002","youtube:song0000001"),copied.entries(scope,id).map{it.track.id});assertNull(copied.copyState(scope,id).remoteId);assertEquals(4,importer.import(importer.preview(out)).present)
            }
        }}finally{root.deleteRecursively()}
    }
    @Test fun orphanPhoneSongsFailAtomicallyAndEmptyListsSurvive()=runBlocking {
        val root=kotlin.io.path.createTempDirectory("riff-phone-orphan-").toFile()
        try{SqliteLibraryRepository(File(root,"db")).use{db->
            fun file(records:String)=File(root,"in.jsonl").apply{writeText("{\"riff\":\"local-data\",\"schema\":1}\n{\"t\":\"owner\",\"kind\":\"guest\"}\n"+records+"\n{\"t\":\"end\"}\n")}
            val importer=AndroidBackupImporter(db)
            val orphan=file("{\"t\":\"phone_song\",\"pid\":\"missing\",\"id\":\"song0000001\"}")
            assertFailsWith<Exception>{importer.import(importer.preview(orphan))};assertTrue(PlaylistRepository(db).list("guest").isEmpty())
            val empty=file("{\"t\":\"phone_list\",\"pid\":\"empty\",\"name\":\"Empty\"}")
            assertEquals(1,importer.import(importer.preview(empty)).added);assertEquals("Empty",PlaylistRepository(db).list("guest").single().title)
        }}finally{root.deleteRecursively()}
    }
}
