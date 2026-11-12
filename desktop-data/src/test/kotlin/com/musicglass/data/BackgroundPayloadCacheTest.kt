package com.musicglass.data

import org.junit.Test
import kotlin.test.*

class BackgroundPayloadCacheTest {
    @Test fun expiresAtThirtyDaysRejectsFutureAndOversizeAndKeepsOnlyOwnedFiles() {
        val dir=kotlin.io.path.createTempDirectory("riff-bg-cache").toFile();var now=1000000000000L
        try {
            val cache=BackgroundPayloadCache(dir){now}
            cache.put("one","answer");assertEquals("answer",cache.get("one"))
            now+=BackgroundPayloadCache.KEEP_MS+1;assertNull(cache.get("one"))
            cache.put("future","answer");now--;assertNull(cache.get("future"));now++
            assertFailsWith<IllegalArgumentException>{cache.put("large","x".repeat(65537))}
            val unrelated=java.io.File(dir,"keep.txt").apply{writeText("unrelated")}
            repeat(205){now++;cache.put("key$it","{}")}
            assertEquals(200,dir.listFiles()!!.count{it.extension=="json"});assertTrue(unrelated.exists())
            assertNull(cache.get("key0"));assertEquals("{}",cache.get("key204"))
        }finally{dir.deleteRecursively()}
    }
    @Test fun malformedOrOversizedDiskFileIsACacheMiss() {
        val dir=kotlin.io.path.createTempDirectory("riff-bg-cache").toFile()
        try {val cache=BackgroundPayloadCache(dir);cache.put("one","{}");dir.listFiles()!!.single().writeText("x".repeat(65537));assertNull(cache.get("one"))}
        finally{dir.deleteRecursively()}
    }
}
