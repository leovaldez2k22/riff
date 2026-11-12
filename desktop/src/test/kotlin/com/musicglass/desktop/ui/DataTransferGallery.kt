package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.runBlocking

/** Synthetic backup lives only in test/gallery code, never in the release path. */
internal object DataTransferGallery {
    fun render():List<File> {
        val directory=kotlin.io.path.createTempDirectory("riff-import-gallery-").toFile()
        try{
            SqliteLibraryRepository(File(directory,"db")).use{store->
                val input=File(directory,"phone-backup.jsonl").apply{writeText("""
                    {"riff":"local-data","schema":1}
                    {"t":"owner","kind":"device"}
                    {"t":"setting","k":"accessibility_display.reduce_motion","v":true}
                    {"t":"hidden","key":"fixture0001"}
                    {"t":"owner","kind":"guest"}
                    {"t":"phone_list","pid":"phone-1","name":"Phone list"}
                    {"t":"end"}
                """.trimIndent()+"\n")}
                val preview=runBlocking{AndroidBackupImporter(store).preview(input)}
                val states=listOf("Choose" to DataTransferState(),"Preview" to DataTransferState(preview=preview),
                    "Progress" to DataTransferState(preview,busy=true,progress=.5f,message="Importing backup…"),
                    "Result" to DataTransferState(preview,progress=1f,message="Import finished. Previous database kept."),
                    "Exporting" to DataTransferState(busy=true,message="Exporting backup…"),
                    "Exported" to DataTransferState(message="Export saved. Audio files and account sign-in are not included.",exportResult=ExportResult(mapOf("play" to 42,"setting" to 21),mapOf("library_track" to 3,"playlist_entry" to 4,"unmapped_owner" to 2),4096)),
                    "ExportFailed" to DataTransferState(message="Export failed. No backup was replaced. Check the destination and try again."),
                    "Rejected" to DataTransferState(preview=runBlocking{AndroidBackupImporter(store).preview(File(directory,"missing"))},message="Backup rejected. Nothing changed."))
                return states.flatMap{(name,state)->listOf(IntSize(800,600),IntSize(1280,800)).map{size->
                    OffscreenGallery.renderScreen("DataTransfer-$name",size,1f){RiffTheme(true){DataTransferStage(state,{},chooseFile={null},chooseSaveFile={null})}}
                }}
            }
        }finally{directory.deleteRecursively()}
    }
}
