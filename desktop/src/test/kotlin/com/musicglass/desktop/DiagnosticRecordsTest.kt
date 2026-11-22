package com.musicglass.desktop

import kotlinx.serialization.json.*
import org.junit.Test
import kotlin.test.*

/** Parity audit of Android's DiagnosticEvent.kt and ExitDiagnostics.kt (22 November 2026). */
class DiagnosticRecordsTest {
    @Test fun exportKeepsOnlyValuesWithTheShapeOfAWordOrNumber() {
        val values=buildJsonObject {
            put("underrunFrames",3);put("primarySourceKind","youtube");put("equalizerMode","Manual");put("lastRequestedQuality","AUTO")
            put("error","IllegalStateException>IOException")
            put("outputDeviceId","{0.0.0.00000000}.{6a1b2c3d-4e5f-6789-abcd-ef0123456789}")
            put("title","Never Gonna Give You Up");put("message","could not open C drive");put("hexId","a3f9c2e81b7d4f60")
        }
        val out=redactDiagnostics(values).jsonObject
        assertEquals(3,out.getValue("underrunFrames").jsonPrimitive.int)
        listOf("primarySourceKind" to "youtube","equalizerMode" to "Manual","lastRequestedQuality" to "AUTO","error" to "IllegalStateException>IOException")
            .forEach{(k,v)->assertEquals(v,out.getValue(k).jsonPrimitive.content,k)}
        listOf("outputDeviceId","title","message","hexId").forEach{assertEquals("[redacted]",out.getValue(it).jsonPrimitive.content,it)}
    }

    private class Boom:IllegalStateException("secret path C:\\Users\\someone\\song.flac")
    private fun thrown():Throwable=try{throw RuntimeException("https://example.com/watch?v=abc",Boom())}catch(e:Throwable){e}

    @Test fun aCrashKeepsClassNamesAndRiffFramesNeverAMessage() {
        val crash=reduceDesktopCrash(thrown(),DesktopProcessRole.App,3_700_000L,"0.40.0")
        assertEquals(listOf("RuntimeException","Boom"),crash.causes)
        assertEquals(3_600_000L,crash.hour,"kept to the hour")
        assertTrue(crash.frames.isNotEmpty()&&crash.frames.all{it.startsWith("DiagnosticRecordsTest")},crash.frames.toString())
        val text=crash.stored
        listOf("secret","someone","example.com","watch").forEach{assertFalse(text.contains(it),it)}
        assertEquals(crash,parseDesktopCrash(text))
        assertNull(parseDesktopCrash(text.replace("causes=RuntimeException","causes=Run time")),"a damaged line is dropped")
    }

    @Test fun theSameCrashCountsAndTheStoreKeepsFourPerProcess() {
        val dir=kotlin.io.path.createTempDirectory("riff-crash-").toFile()
        try {
            val store=DesktopCrashStore(dir)
            val crash=reduceDesktopCrash(thrown(),DesktopProcessRole.Worker,0,null)
            repeat(3){store.add(crash)}
            assertEquals(listOf(3),store.crashes().map{it.count})
            repeat(6){store.add(crash.copy(causes=listOf("Other$it"+"Exception")))}
            assertEquals(MAX_CRASH_RECORDS,store.crashes().size)
            val report=diagnosticsReport(buildJsonObject{put("underrunFrames",0)},store.crashes())
            assertEquals(MAX_CRASH_RECORDS,report.getValue("crashes").jsonArray.size)
            store.clear();assertTrue(store.crashes().isEmpty())
        } finally { dir.deleteRecursively() }
    }

    @Test fun theRecorderHandsTheErrorOnUnchanged() {
        val dir=kotlin.io.path.createTempDirectory("riff-crash-").toFile()
        try {
            var handed:Throwable?=null
            val recorder=DesktopCrashRecorder({DesktopCrashStore(dir)},DesktopProcessRole.App,{"0.40.0"},{0L},{_,e->handed=e})
            val error=thrown();recorder.uncaughtException(Thread.currentThread(),error)
            assertSame(error,handed);assertEquals(1,DesktopCrashStore(dir).crashes().size)
        } finally { dir.deleteRecursively() }
    }
}
