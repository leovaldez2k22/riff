package com.musicglass.data

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.*

/** Android LocalDataTransferTest EXP01, private-data, cancellation and storage cases, adapted to desktop. */
class DesktopBackupExporterTest {
    private val now=1_794_441_600_000L
    private val account="account_android_"+"a".repeat(64)
    private fun rig(action:suspend (File,SqliteLibraryRepository)->Unit)=runBlocking{
        val root=Files.createTempDirectory("riff-export-test-").toFile()
        try{SqliteLibraryRepository(File(root,"db")).use{action(root,it)}}finally{root.deleteRecursively()}
    }
    private fun input(root:File)=File(root,"android.jsonl").apply{writeText("""
        {"riff":"local-data","schema":1,"exported_at":$now,"app":"test"}
        {"t":"owner","kind":"device"}
        {"t":"setting","k":"audio_boost.percent","v":150}
        {"t":"pin","title":"Pinned episode","subtitle":"Show","kind":"Episode","id":"fixture0010"}
        {"t":"play","e":"local-event","id":"local:42","title":"Local","artist":"Me","at":$now,"dur":200000}
        {"t":"owner","kind":"guest"}
        {"t":"search","q":"recent search"}
        {"t":"play","e":"guest-event","id":"yt:fixture0001","title":"Song","artist":"Artist","at":$now}
        {"t":"owner","kind":"provider","id":"s2_${"a".repeat(64)}"}
        {"t":"play","e":"account-event","id":"yt:fixture0002","title":"Account song","artist":"Artist","at":$now,"dur":220000}
        {"t":"track","list":"favorites","id":"fixture0003","title":"Liked","artist":"Artist"}
        {"t":"track","list":"playlist","id":"fixture0004","title":"Saved list","artist":"Artist"}
        {"t":"track","list":"recents","id":"fixture0005","title":"Recent","artist":"Artist"}
        {"t":"download","id":"fixture0006","title":"Download","artist":"Artist","album":"Album","artistId":"UCfixture00000001","albumId":"MPREfixture","artwork":"https://i.ytimg.com/vi/fixture0006/hq.jpg"}
        {"t":"end","records":10}
    """.trimIndent()+"\n")}
    private fun device(type:String,value:JsonObject,scope:String=Scopes.LOCAL)=BackupDeviceRecord(scope,type,value)
    private fun lines(file:File)=file.readLines().map{Json.parseToJsonElement(it).jsonObject}
    private fun snapshot(store:SqliteLibraryRepository)=listOf(
        store.query("SELECT scope,occurrence,track_id,started_ms,estimated,import_duration_ms FROM history_occurrence ORDER BY scope,occurrence"){listOf(it.getString(1),it.getString(2),it.getString(3),it.getString(4),it.getString(5),it.getString(6))},
        store.query("SELECT scope,playlist_id,entry_id,ordinal,track_id FROM playlist_entry ORDER BY scope,playlist_id,ordinal"){(1..5).map(it::getString)},
        store.query("SELECT scope,track_id,state,bytes,total FROM download_job ORDER BY scope,track_id"){(1..5).map(it::getString)}
    )
    @Test fun androidCasesRoundTripIdenticallyAndReimportAddsNothing()=rig{root,source->
        val importer=AndroidBackupImporter(source,{now});val sourceFile=input(root)
        val imported=importer.import(importer.preview(sourceFile));val before=snapshot(source)
        val revision=source.revisions.value
        val output=File(root,"desktop.jsonl");val result=DesktopBackupExporter(source,imported.deviceRecords,{now}).export(output)
        assertEquals(revision,source.revisions.value,"export must not emit a write generation")
        assertTrue(result.skipped.isEmpty(),result.skipped.toString())
        assertEquals(mapOf("setting" to 1,"pin" to 1,"play" to 3,"search" to 1,"track" to 3,"download" to 1),result.counts)
        val parsed=importer.preview(output);assertTrue(parsed.valid,parsed.problems.toString());assertEquals(3,parsed.owners.size)
        assertEquals(0,importer.import(parsed).added);assertEquals(before,snapshot(source))
        SqliteLibraryRepository(File(root,"fresh")).use{fresh->
            val reader=AndroidBackupImporter(fresh,{now});val restored=reader.import(reader.preview(output))
            assertEquals(7,restored.added);assertEquals(before,snapshot(fresh));assertEquals(imported.deviceRecords,restored.deviceRecords)
            val again=File(root,"again.jsonl");DesktopBackupExporter(fresh,restored.deviceRecords,{now}).export(again)
            assertEquals(lines(output),lines(again))
        }
        val header=lines(output).first();assertEquals("local-data",header["riff"]!!.jsonPrimitive.content);assertEquals(1,header["schema"]!!.jsonPrimitive.int)
        assertTrue(output.readLines().all{it.length<=AndroidBackupImporter.MAX_LINE});assertEquals(output.length(),result.bytes)
        assertEquals(result.counts.values.sum(),lines(output).last()["records"]!!.jsonPrimitive.int)
    }
    @Test fun pathsCredentialsSignedArtworkAndUnmappedAccountsStayOut()=rig{root,store->
        val local=TrackRecord("local","windows-id","Windows song",sourcePath="C:\\Music\\secret.flac",fileIdentity="private-disk-key",artworkUrl="file:///C:/private.png")
        store.upsert(local);HistoryRepository(store).record(ListeningSpan("local","span","event",local.id,now,5000))
        store.upsert(TrackRecord(account,"youtube:fixture0001","Safe title",sourceKind="youtube",artworkUrl="https://i.ytimg.com/x.jpg?sig=SIGNEDVALUE"))
        store.transaction{execute("INSERT INTO download_job(scope,track_id,state,updated_ms) VALUES(?,?,'Paused',0)",account,"youtube:fixture0001")
            execute("INSERT INTO lyrics_cache VALUES('guest','private','secret','SAPISID=fixture-cookie-secret Authorization Bearer token password',0)")}
        store.upsert(TrackRecord("account_unknown","youtube:fixture0002","Unmapped",sourceKind="youtube"))
        HistoryRepository(store).record(ListeningSpan("account_unknown","s2","e2","youtube:fixture0002",now,5000))
        val settings=listOf(device("setting",buildJsonObject{put("k","provider_session.cookie");put("v","SAPISID=secret")}),device("setting",buildJsonObject{put("k","outputDeviceId");put("v","C:/private")}),device("pin",buildJsonObject{put("id","fixture0003");put("title","Safe");put("artwork","https://rr1.googlevideo.com/videoplayback?sig=SIGNEDVALUE")}))
        val f=File(root,"export.jsonl");val result=DesktopBackupExporter(store,settings,{now}).export(f)
        val text=f.readText()
        listOf("SAPISID","cookie","token","password","Authorization","Bearer","SIGNEDVALUE","googlevideo","videoplayback","file:","C:","private-disk-key","windows-id","account_unknown").forEach{assertFalse(text.contains(it,true),it)}
        assertEquals(1,result.skipped["play"]);assertEquals(1,result.skipped["unmapped_owner"]);assertEquals(2,result.skipped["setting"]);assertEquals(1,result.skipped["library_track"])
        assertTrue(AndroidBackupImporter(store,{now}).preview(f).valid)
    }
    @Test fun cancellationBeforeAndDuringAssemblyLeavesDestinationUntouched()=rig{root,store->
        for(limit in listOf(0,5)){
            val out=File(root,"existing.jsonl").apply{writeText("original")};var checks=0
            assertFailsWith<CancellationException>{DesktopBackupExporter(store,now={now},cancelled={checks++>=limit}).export(out)}
            assertEquals("original",out.readText());assertTrue(root.listFiles()!!.none{it.name.startsWith(".riff-export-")})
        }
    }
    @Test fun storageErrorsAndMoveFailureLeaveNoPartialFile()=rig{root,store->
        for(point in listOf("assembled","before_move")){
            val out=File(root,"existing.jsonl").apply{writeText("original")}
            assertFailsWith<IOException>{DesktopBackupExporter(store,now={now},checkpoint={if(it==point)throw IOException("fixture disk full")}).export(out)}
            assertEquals("original",out.readText());assertTrue(root.listFiles()!!.none{it.name.startsWith(".riff-export-")})
        }
        val directory=File(root,"destination-directory").apply{mkdir()}
        assertFails{DesktopBackupExporter(store,now={now}).export(directory)}
        assertTrue(directory.isDirectory);assertTrue(root.listFiles()!!.none{it.name.startsWith(".riff-export-")})
    }
    @Test fun fileSizeLimitAndProtectedDestinationCannotReplaceFiles()=rig{root,store->
        val out=File(root,"existing").apply{writeText("original")}
        assertFails{DesktopBackupExporter(store,now={now},maxBytes=20).export(out)};assertEquals("original",out.readText())
        val db=File(store.directory,"library.sqlite");val before=db.readBytes()
        assertFailsWith<IllegalArgumentException>{DesktopBackupExporter(store,now={now}).export(db)};assertContentEquals(before,db.readBytes())
        assertTrue(root.listFiles()!!.none{it.name.startsWith(".riff-export-")})
    }
    @Test fun boundsSettingsAndLegacyOwnerAreCompatibleWithReader()=rig{root,store->
        val records=(0..21).map{device("search",buildJsonObject{put("q","query $it")},"guest")}+
            listOf(device("setting",buildJsonObject{put("k","audio_boost.percent");put("v",301)}),device("setting",buildJsonObject{put("k","crossfade.seconds");put("v",2.5)}),device("setting",buildJsonObject{put("k","accessibility_display.reduce_motion");put("v",true)}))
        val scope="account_android_"+"b".repeat(32)
        store.upsert(TrackRecord(scope,"youtube:fixture0001","漢字".repeat(1000),sourceKind="youtube"))
        HistoryRepository(store).record(ListeningSpan(scope,"span","original-event","youtube:fixture0001",now,5000))
        val f=File(root,"export.jsonl");val result=DesktopBackupExporter(store,records,{now}).export(f)
        assertEquals(20,result.counts["search"]);assertEquals(2,result.skipped["search"]);assertEquals(2,result.skipped["setting"])
        assertEquals("b".repeat(32),lines(f).single{it["kind"]?.jsonPrimitive?.content=="provider"}["id"]!!.jsonPrimitive.content)
        assertEquals(180,lines(f).single{it["t"]?.jsonPrimitive?.content=="play"}["title"]!!.jsonPrimitive.content.length)
        assertTrue(AndroidBackupImporter(store,{now}).preview(f).valid)
    }
    @Test fun desktopPlaylistIdentityAndOrderAreNotSilentlyChanged()=rig{root,store->
        val playlists=PlaylistRepository(store);val p=playlists.create("local","Named desktop list")
        playlists.add("local",p,TrackRecord("local","youtube:fixture0001","Provider song",sourceKind="youtube"))
        val out=File(root,"export.jsonl");val result=DesktopBackupExporter(store,now={now}).export(out)
        // L1: it travels with the signed-out lists, marked as one made on a PC.
        assertEquals(null,result.skipped["playlist_entry"])
        val list=lines(out).single{it["t"]?.jsonPrimitive?.content=="phone_list"}
        assertEquals("Named desktop list",list["name"]!!.jsonPrimitive.content);assertEquals(p,pcListOf(list["pid"]!!.jsonPrimitive.content))
    }
    @Test fun nativeProviderPlayKeepsItsEventButCannotCarryMeasuredListeningTime()=rig{root,store->
        val track=TrackRecord("guest","youtube:fixture0001","Native provider song",durationMs=210000,sourceKind="youtube")
        store.upsert(track);HistoryRepository(store).record(ListeningSpan("guest","span","original-event",track.id,now,5000,completed=true))
        val out=File(root,"export.jsonl");DesktopBackupExporter(store,now={now}).export(out)
        val play=lines(out).single{it["t"]?.jsonPrimitive?.content=="play"}
        assertEquals("original-event",play["e"]!!.jsonPrimitive.content)
        assertFalse(play.containsKey("listened_ms"));assertFalse(play.containsKey("completed"))
        assertEquals(0,AndroidBackupImporter(store,{now}).import(AndroidBackupImporter(store,{now}).preview(out)).added)
        assertEquals(5000L,store.query("SELECT listened_ms FROM history_occurrence"){it.getLong(1)}.single())
        SqliteLibraryRepository(File(root,"fresh")).use{fresh->
            val importer=AndroidBackupImporter(fresh,{now});importer.import(importer.preview(out))
            assertEquals(0L,fresh.query("SELECT listened_ms FROM history_occurrence"){it.getLong(1)}.single())
            assertEquals(0,fresh.query("SELECT completed FROM history_occurrence"){it.getInt(1)}.single())
        }
    }

}
