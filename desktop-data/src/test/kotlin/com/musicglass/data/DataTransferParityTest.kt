package com.musicglass.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.*

/** Parity audit of Android's LocalDataTransferScreen.kt (22 November 2026): Cancel and a file from a newer Riff. */
class DataTransferParityTest {
    private val now=1_794_441_600_000L
    private val guest="""{"t":"owner","kind":"guest"}"""
    private fun play(i:Int)="""{"t":"play","e":"event-$i","id":"yt:fixture${"%04d".format(i)}","title":"Song $i","artist":"Artist","at":${now-i*1000L},"dur":200000}"""

    @Test fun cancellingAnImportChangesNothing()=runBlocking {
        val root=Files.createTempDirectory("riff-transfer-cancel-").toFile()
        try {
            SqliteLibraryRepository(File(root,"db")).use{store->
                store.upsert(TrackRecord("local","kept","Original"))
                val before=File(store.directory,"library.sqlite").readBytes()
                val file=File(root,"backup.jsonl").apply{writeText((listOf("""{"riff":"local-data","schema":1,"exported_at":$now}""",guest)+(1..400).map(::play)+"""{"t":"end"}""").joinToString("\n")+"\n")}
                val importer=AndroidBackupImporter(store,{now})
                val preview=importer.preview(file);assertTrue(preview.valid,preview.problems.toString())
                assertFailsWith<CancellationException>{importer.import(preview,cancelled={true})}
                assertContentEquals(before,File(store.directory,"library.sqlite").readBytes())
                assertEquals("Original",store.get("local","kept")?.title)
                assertTrue(importer.import(preview).added>0,"the same file imports once not cancelled")
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun aFileFromANewerRiffSaysSo()=runBlocking {
        val root=Files.createTempDirectory("riff-transfer-newer-").toFile()
        try {
            SqliteLibraryRepository(File(root,"db")).use{store->
                val file=File(root,"backup.jsonl").apply{writeText("""{"riff":"local-data","schema":2,"exported_at":$now}"""+"\n"+guest+"\n"+"""{"t":"end"}"""+"\n")}
                val problems=AndroidBackupImporter(store,{now}).preview(file).problems;assertTrue(NEWER_BACKUP in problems,problems.toString())
            }
        } finally { root.deleteRecursively() }
    }
}
