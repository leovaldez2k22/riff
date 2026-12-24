package com.musicglass.data

import com.musicglass.data.encore.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.time.*
import kotlin.test.*

class AndroidBackupImporterTest {
    private val now=1_794_441_600_000L
    private fun test(action:suspend (File,SqliteLibraryRepository,AndroidBackupImporter)->Unit)=runBlocking {
        val root=Files.createTempDirectory("riff-android-backup-").toFile()
        try{SqliteLibraryRepository(File(root,"db")).use{action(root,it,AndroidBackupImporter(it,{now}))}}finally{root.deleteRecursively()}
    }
    private fun file(root:File,vararg rows:String)=File(root,"backup.jsonl").apply{writeText((listOf("""{"riff":"local-data","schema":1,"exported_at":$now}""")+rows+"""{"t":"end"}""").joinToString("\n")+"\n")}
    private val device="""{"t":"owner","kind":"device"}"""
    private val guest="""{"t":"owner","kind":"guest"}"""
    private val account="""{"t":"owner","kind":"provider","id":"s2_${"a".repeat(64)}"}"""
    private val play="""{"t":"play","e":"original-android-event","id":"yt:fixture0001","title":"Song","artist":"Artist","at":$now,"dur":200000}"""

    @Test fun androidRecordCasesImportWithStableEventsAndIsolatedOwners()=test{root,store,importer->
        val f=file(root,device,"""{"t":"setting","k":"accessibility_display.reduce_motion","v":true}""",
            """{"t":"pin","id":"fixture0001","title":"Pinned","kind":"Song"}""",
            """{"t":"hidden","key":"fixture0002"}""",guest,"""{"t":"search","q":"  two   words "}""",play,
            """{"t":"never_play","key":"fixture0002"}""","""{"t":"phone_list","pid":"list-1","name":"Mix"}""",
            """{"t":"phone_song","pid":"list-1","id":"fixture0001"}""",account,play,
            """{"t":"track","list":"favorites","id":"fixture0001","title":"Song","artist":"Artist"}""",
            """{"t":"track","list":"playlist","id":"fixture0002","title":"Saved"}""",
            """{"t":"track","list":"recents","id":"fixture0003","title":"Recent"}""",
            """{"t":"download","id":"fixture0004","title":"Download"}""",
            """{"t":"encore","plays":9999}""")
        val preview=importer.preview(f);assertTrue(preview.valid,preview.problems.toString());assertEquals(3,preview.owners.size)
        assertEquals(emptyMap(),preview.notImported)
        assertEquals(1,preview.counts["hidden"])
        val result=importer.import(preview);assertEquals(9,result.added);assertTrue(result.backup!!.isFile)
        val scope=preview.owners.single{it.kind=="provider"}.scope
        assertNotEquals(Scopes.GUEST,scope);assertTrue(scope.startsWith("account_android_"))
        assertEquals(listOf("original-android-event"),store.query("SELECT occurrence FROM history_occurrence WHERE scope=?",scope){it.getString(1)})
        assertEquals(0L,store.count(Scopes.LOCAL));assertEquals(1L,store.count(Scopes.GUEST));assertEquals(4L,store.count(scope))
        assertEquals(3,PlaylistRepository(store).list(scope).size)
        assertEquals(DownloadState.Paused,DownloadRepository(store).get(scope,"youtube:fixture0004")!!.state)
        assertEquals(listOf("fixture0002"),NeverPlayRepository(store).entries(Scopes.GUEST).map{it.key})
        assertEquals(4,result.deviceRecords.size);assertEquals("two words",result.deviceRecords.single{it.type=="search"}.value["q"]!!.toString().trim('"'));assertEquals("fixture0002",result.deviceRecords.single{it.type=="hidden"}.value["key"]!!.toString().trim('"'))
        assertEquals("ok",store.integrity())
        val again=importer.import(importer.preview(f));assertEquals(0,again.added);assertEquals(9,again.present)
        EncoreRepository(EncoreReadDatabase(store)).use{encore->
            val day=Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
            val summary=encore.summary(listOf(scope),EncorePeriod.containing(EncoreRange.Day,day,DayOfWeek.MONDAY,null),now)
            assertEquals(1,summary.plays);assertEquals(0,summary.listenedMs);assertFalse(summary.estimated)
            val older=encore.summary(listOf(scope),EncorePeriod.containing(EncoreRange.Day,day,DayOfWeek.MONDAY,null),now+7*3_600_000L)
            assertEquals(180000,older.listenedMs);assertTrue(older.estimated)
            assertEquals(0L,store.query("SELECT listened_ms FROM history_occurrence WHERE scope=?",scope){it.getLong(1)}.single())
        }
        val extra=file(root,account,"""{"t":"track","list":"favorites","id":"fixture0005","title":"New saved song"}""")
        importer.import(importer.preview(extra))
        assertEquals(listOf("youtube:fixture0001","youtube:fixture0005"),PlaylistRepository(store).entries(scope,"android-favorites").map{it.track.id})
    }
    @Test fun corruptInputsLeaveTheDatabaseBytesUnchanged()=test{root,store,importer->
        store.upsert(TrackRecord("local","kept","Original"));val original=File(store.directory,"library.sqlite").readBytes()
        val invalid=listOf("{}\n",file(root,guest,play).readText().substringBeforeLast("{\"t\":\"end\"}"),
            """{"riff":"local-data","schema":77}"""+"\n",file(root,guest,play).readText().replace("Song","x".repeat(AndroidBackupImporter.MAX_LINE)),
            file(root,guest,play).readText().replace("\"title\":\"Song\"","\"title\":{\"a\":{\"b\":1}}"))
        for(text in invalid){val f=File(root,"bad.jsonl").apply{writeText(text)};val preview=importer.preview(f);assertFalse(preview.valid);assertFailsWith<Exception>{importer.import(preview)};assertContentEquals(original,File(store.directory,"library.sqlite").readBytes());assertEquals("Original",store.get("local","kept")!!.title)}
    }
    @Test fun changedFileAndStagingFailureNeverPublish()=test{root,store,importer->
        val f=file(root,guest,play);val preview=importer.preview(f);f.appendText("{}\n")
        assertFailsWith<Exception>{importer.import(preview)};assertEquals(0L,store.count("guest"))
        file(root,guest,play)
        val broken=AndroidBackupImporter(store,{now},checkpoint={if(it=="before_integrity")error("injected staged failure")})
        assertFailsWith<IllegalStateException>{broken.import(broken.preview(f))};assertEquals(0L,store.count("guest"));assertEquals("ok",store.integrity())
    }
    @Test fun existingDataAndOpenEncoreReaderSurviveTheSwap()=test{root,store,importer->
        store.upsert(TrackRecord("local","kept","Original"))
        EncoreReadDatabase(store).use{reader->
            assertEquals(0,reader.read("SELECT count(*) FROM history_occurrence",emptyArray()){it.moveToFirst();it.getInt(0)})
            val result=importer.import(importer.preview(file(root,guest,play)))
            java.sql.DriverManager.getConnection("jdbc:sqlite:${result.backup!!.absolutePath}",org.sqlite.SQLiteConfig().apply{setReadOnly(true)}.toProperties()).use{old->
                old.createStatement().use{statement->
                    statement.executeQuery("SELECT count(*) FROM history_occurrence").use{assertTrue(it.next());assertEquals(0,it.getInt(1))}
                    statement.executeQuery("SELECT title FROM track WHERE scope='local' AND id='kept'").use{assertTrue(it.next());assertEquals("Original",it.getString(1))}
                    statement.executeQuery("PRAGMA integrity_check").use{assertTrue(it.next());assertEquals("ok",it.getString(1))}
                }
            }
            assertEquals(1,reader.read("SELECT count(*) FROM history_occurrence",emptyArray()){it.moveToFirst();it.getInt(0)})
            assertEquals("Original",store.get("local","kept")!!.title)
        }
    }
    @Test fun settingsAreAllowlistedAndSecretFieldsNeverReachDeviceRecords()=test{root,_,importer->
        val p=importer.preview(file(root,device,
            """{"t":"setting","k":"provider_session.cookie","v":"test-only-not-a-real-session"}""",
            """{"t":"setting","k":"audio_boost.percent","v":200,"password":"test-only"}""",
            """{"t":"setting","k":"accessibility_display.haptic_feedback","v":true}"""))
        assertEquals(listOf("provider_session.cookie","accessibility_display.haptic_feedback"),p.skippedSettings)
        val result=importer.import(p);assertEquals(1,result.deviceRecords.size);assertFalse(result.deviceRecords.toString().contains("test-only"))
        assertFalse(importer.preview(file(root,guest,"""{"t":"cookie","v":"test-only"}""")).valid)
    }
    @Test fun identityConflictRejectsWholeImportAndInvalidOwnerNeverFallsBackToGuest()=test{root,store,importer->
        val f=file(root,guest,play);importer.import(importer.preview(f))
        f.writeText(f.readText().replace("fixture0001","fixture0002"));assertFailsWith<Exception>{importer.import(importer.preview(f))}
        assertNull(store.get("guest","youtube:fixture0002"))
        assertFalse(importer.preview(file(root,"""{"t":"owner","kind":"provider","id":"not-a-digest"}""",play)).valid)
    }
    @Test fun deviceLocalHistoryNeverBecomesAPlayableWindowsPath()=test{root,store,importer->
        importer.import(importer.preview(file(root,device,play.replace("yt:fixture0001","local:73"))))
        val t=store.tracks("local").single();assertFalse(t.available);assertNull(t.sourcePath)
    }
    @Test fun existingRetainedLifetimeTotalsAreNotRebuiltAway()=test{root,store,importer->
        val prior=TrackRecord("guest","youtube:fixture0009","Prior",sourceKind="youtube")
        store.upsert(prior)
        val history=HistoryRepository(store);history.record(ListeningSpan("guest","span-prior","event-prior",prior.id,now-1000,5000))
        store.transaction{store.execute("DELETE FROM history_span WHERE scope='guest'");store.execute("DELETE FROM history_occurrence WHERE scope='guest'")}
        importer.import(importer.preview(file(root,guest,play)))
        assertEquals(2L,store.query("SELECT SUM(plays) FROM encore_lifetime WHERE scope='guest' AND kind='song'"){it.getLong(1)}.single())
    }
    @Test fun expiredHistoryIsReportedAndAccountMappingCannotAdoptGuest()=test{root,store,importer->
        val old=play.replace(now.toString(),(now-100*86_400_000L).toString())
        // History is kept for good unless a limit was chosen (owner, 24 December 2026).
        store.setPrivacy("guest",PrivacyPreferences(retentionDays=90))
        val result=importer.import(importer.preview(file(root,guest,old)))
        assertEquals(0,result.added);assertEquals(1,result.notImported["expired_play"])
        val invalid=AndroidBackupImporter(store,{now},mapOf("s2_${"a".repeat(64)}" to "guest"))
        assertFalse(invalid.preview(file(root,account,play)).valid)
    }
    @Test fun schemaEightMigratesWithoutLosingTracks() {
        val root=Files.createTempDirectory("riff-import-v8-").toFile()
        try{
            SqliteLibraryRepository(root).use{it.upsert(TrackRecord("local","old","Preserved"))}
            java.sql.DriverManager.getConnection("jdbc:sqlite:${File(root,"library.sqlite").path}").use{db->db.createStatement().use{it.execute("DROP VIEW encore_plays");it.execute("ALTER TABLE history_occurrence DROP COLUMN estimated");it.execute("ALTER TABLE history_occurrence DROP COLUMN import_duration_ms");it.execute("""CREATE VIEW encore_plays AS SELECT h.scope,h.started_ms AS played_at,h.track_id AS media_id,t.title,h.listened_ms,t.duration_ms,
 CASE WHEN h.completed=1 THEN 1 ELSE 0 END AS ended,CASE WHEN t.source_kind='local' THEN 'device' ELSE NULL END AS source,1 AS music
 FROM history_occurrence h JOIN track t ON t.scope=h.scope AND t.id=h.track_id WHERE t.is_episode=0;""");it.execute("DROP TABLE never_play");it.dropTransitionFacts();it.execute("PRAGMA user_version=8")}}
            SqliteLibraryRepository(root).use{store->assertEquals(19L,store.query("PRAGMA user_version"){it.getLong(1)}.single());assertEquals("Preserved",store.get("local","old")!!.title);assertEquals("ok",store.integrity())}
        }finally{root.deleteRecursively()}
    }
    @Test fun boundedRecordCountInvalidUtf8AndBomCrlfAreHandled()=test{root,_,importer->
        val f=file(root,guest,*Array(2001){"""{"t":"search","q":"q$it"}"""})
        assertFalse(importer.preview(f).valid)
        assertFalse(importer.preview(file(root,guest,"""{"t":"never_play","key":"invalid"}""")).valid)
        assertFalse(importer.preview(file(root,guest,*Array(201){"""{"t":"phone_list","pid":"list-$it"}"""})).valid)
        f.writeBytes(byteArrayOf(0xc3.toByte(),0x28));assertFalse(importer.preview(f).valid)
        file(root,guest,play);f.writeText("\uFEFF"+f.readText().replace("\n","\r\n"))
        assertTrue(importer.preview(f).valid)
    }

    @Test fun encoreSnapshotCanQueryTheWriterWhileAnImportWaits()=test{root,store,importer->
        val jobs=java.util.concurrent.Executors.newFixedThreadPool(2){r->Thread(r,"riff-import-lock-test").apply{isDaemon=true}}
        val entered=java.util.concurrent.CountDownLatch(1);val release=java.util.concurrent.CountDownLatch(1)
        try{EncoreReadDatabase(store).use{reader->
            val reading=jobs.submit{reader.snapshot{entered.countDown();check(release.await(10,java.util.concurrent.TimeUnit.SECONDS));store.count("guest")}}
            assertTrue(entered.await(10,java.util.concurrent.TimeUnit.SECONDS))
            val preview=importer.preview(file(root,guest,play))
            val importing=jobs.submit{runBlocking{importer.import(preview)}}
            Thread.sleep(50);release.countDown()
            reading.get(10,java.util.concurrent.TimeUnit.SECONDS);importing.get(10,java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(1L,store.count("guest"))
        }}finally{release.countDown();jobs.shutdownNow()}
    }

}
