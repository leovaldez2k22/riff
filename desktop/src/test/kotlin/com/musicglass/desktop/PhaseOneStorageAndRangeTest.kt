package com.musicglass.desktop

import java.io.File
import java.net.InetSocketAddress
import java.net.URI
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.*
import kotlin.test.*

class PhaseOneStorageAndRangeTest {
    @Test fun sqliteIsRealFullSynchronousAndRejectsRevisionRegression() {
        val directory=kotlin.io.path.createTempDirectory("riff-phase1-db").toFile()
        try {
            val payload=buildJsonObject{put("schema",1);put("revision",7);put("queue",JsonArray(emptyList()))}
            DesktopSessionRepository(directory).use { db ->
                assertEquals("wal",db.pragma("journal_mode"));assertEquals("2",db.pragma("synchronous"))
                db.save(payload,7,"stable-command");assertEquals(payload,db.load())
                db.save(payload,7,"stable-command")
                assertFailsWith<IllegalStateException>{db.save(buildJsonObject{put("schema",1);put("other",true)},7,"stable-command")}
                assertFailsWith<IllegalStateException>{db.save(payload,6)}
                assertEquals("ok",db.pragma("integrity_check"))
            }
            assertEquals("SQLite format 3\u0000",File(directory,"session.sqlite").inputStream().use{String(it.readNBytes(16))})
            DesktopSessionRepository(directory).use{assertEquals(payload,it.load())}
        } finally { directory.deleteRecursively() }
    }
    @Test fun byteRangesNeverReturnUnfetchedSparseHolesAndRejectShortRanges() {
        val bytes=ByteArray(750000){(it*31).toByte()}
        val requests=mutableListOf<Long>()
        var truncate=false
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/audio") { request ->
            val range=Regex("bytes=(\\d+)-(\\d+)").matchEntire(request.requestHeaders.getFirst("Range"))!!
            val start=range.groupValues[1].toInt();val end=minOf(range.groupValues[2].toInt(),bytes.lastIndex)
            synchronized(requests){requests+=start.toLong()}
            val body=bytes.copyOfRange(start,if(truncate)end else end+1)
            request.responseHeaders.add("Content-Range","bytes $start-$end/${bytes.size}")
            request.responseHeaders.add("ETag","\"actual-v1\"")
            request.sendResponseHeaders(206,body.size.toLong());request.responseBody.use{it.write(body)}
        }
        server.start();val directory=kotlin.io.path.createTempDirectory("riff-phase1-range").toFile()
        try {
            val uri=URI("http://127.0.0.1:${server.address.port}/audio")
            HttpRangeByteSource(uri,emptyMap(),directory).use { source ->
                val target=ByteArray(4096);assertEquals(4096,source.readAt(530000,target,0,target.size))
                assertContentEquals(bytes.copyOfRange(530000,534096),target)
                assertTrue(524288L in requests)
                source.readAt(262_143,ByteArray(1),0,1) // let block 0 finish arriving (startup plan Phase 4) before counting
                val fetched=source.networkBytes
                source.readAt(530000,target,0,target.size);assertEquals(fetched,source.networkBytes);assertTrue(source.cacheHits>0)
                assertEquals(-1,source.readAt(bytes.size.toLong(),target,0,target.size))
            }
            truncate=true
            // Startup plan Phase 4: block 0 opens on its first bytes, so a short block fails at the read that needs the
            // missing byte (after one fresh request), never as sparse zeroes.
            HttpRangeByteSource(uri,emptyMap(),directory).use{source->assertFailsWith<java.io.EOFException>{source.readAt(262_143,ByteArray(4096),0,4096)}}
            assertTrue(directory.walk().none{it.isFile},"Failed source leaked its temporary media file") // audit W9: in its worker's scratch folder
        } finally {server.stop(0);directory.deleteRecursively()}
    }
    @Test fun descriptorsRejectExpiringUrlsAndTrackRealFileChanges() {
        val file=kotlin.io.path.createTempFile("riff-source-", ".flac").toFile()
        try {
            file.writeBytes(byteArrayOf(1,2,3));val original=describeAudioSource(file.path)
            assertEquals(original,sourceFromJson(original.toJson()))
            file.writeBytes(byteArrayOf(1,2,4));assertNotEquals(original,describeAudioSource(file.path))
            assertFails {describeAudioSource("riff://stream/not-real")}
            assertFails {describeAudioSource("https://media.invalid/expiring")}
        } finally {file.delete()}
    }
    @Test fun legacyPreviewIdsAreBackedUpAndRejectedInsteadOfRestoredAsAudio() {
        val root=kotlin.io.path.createTempDirectory("riff-legacy").toFile()
        try {
            val legacy=File(root,"old").apply{mkdirs()};val destination=File(root,"new")
            val text="SCHEMA|2\nSNAP|default|track-1|4500|1|track-1,track-2\n"
            File(legacy,"library-state.db").writeText(text)
            assertFailsWith<IllegalArgumentException>{LegacySessionImporter.inspect(legacy,destination)}
            val copy=File(destination,"legacy-backup").listFiles()!!.single()
            assertEquals(text,copy.readText());assertEquals(text,File(legacy,"library-state.db").readText())
        }finally{root.deleteRecursively()}
    }
    @Test fun theLoadedLayerFollowsTheRunOfCompleteBlocks() {
        val bytes=ByteArray(1_048_576){(it*7).toByte()}
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/audio") { request ->
            val range=Regex("bytes=(\\d+)-(\\d+)").matchEntire(request.requestHeaders.getFirst("Range"))!!
            val start=range.groupValues[1].toInt();val end=minOf(range.groupValues[2].toInt(),bytes.lastIndex)
            val body=bytes.copyOfRange(start,end+1)
            request.responseHeaders.add("Content-Range","bytes $start-$end/${bytes.size}")
            request.responseHeaders.add("ETag","\"actual-v1\"")
            request.sendResponseHeaders(206,body.size.toLong());request.responseBody.use{it.write(body)}
        }
        server.start();val directory=kotlin.io.path.createTempDirectory("riff-loaded-range").toFile()
        try {
            val uri=URI("http://127.0.0.1:${server.address.port}/audio")
            HttpRangeByteSource(uri,emptyMap(),directory,durationMs=200_000).use { source ->
                val target=ByteArray(1024)
                // Only block 0 has arrived: the layer ends where the hole starts.
                source.readAt(0,target,0,target.size)
                // Block 0 may still be arriving (startup plan Phase 4); the layer reaches its end once it has.
                val deadline=System.nanoTime()+10_000_000_000L
                while(source.loadedThroughByte()!=262_144L&&System.nanoTime()<deadline)Thread.sleep(5)
                assertEquals(262_144L,source.loadedThroughByte())
                // Blocks 1 and 2 arrive; the run from the read position ends after block 2, not at the file's end.
                source.readAt(300_000,target,0,target.size)
                source.readAt(600_000,target,0,target.size)
                source.readAt(300_000,target,0,target.size)
                assertEquals(786_432L,source.loadedThroughByte())
                assertEquals(bytes.size.toLong(),source.byteLength())
            }
        } finally {server.stop(0);directory.deleteRecursively()}
    }
    /** Startup plan Phase 4: a server that sends block 0 in 16 KB pieces, [pauseMs] apart; [cut] ends it early. */
    private class TrickleServer(val bytes:ByteArray,val pauseMs:Long,var cut:Int?=null):AutoCloseable {
        val requests=java.util.concurrent.atomic.AtomicInteger()
        val server:HttpServer=HttpServer.create(InetSocketAddress("127.0.0.1",0),0).apply{
            executor=java.util.concurrent.Executors.newCachedThreadPool()
            createContext("/audio"){request->
                try{
                    requests.incrementAndGet()
                    val range=Regex("bytes=(\\d+)-(\\d+)").matchEntire(request.requestHeaders.getFirst("Range"))!!
                    val start=range.groupValues[1].toInt();val end=minOf(range.groupValues[2].toInt(),bytes.lastIndex)
                    val body=bytes.copyOfRange(start,cut?.takeIf{start==0}?.let{minOf(it,end+1)}?:(end+1))
                    request.responseHeaders.add("Content-Range","bytes $start-$end/${bytes.size}")
                    request.responseHeaders.add("ETag","\"trickle-v1\"")
                    request.sendResponseHeaders(206,body.size.toLong())
                    request.responseBody.use{out->for(at in body.indices step 16384){out.write(body,at,minOf(16384,body.size-at));out.flush();if(start==0)Thread.sleep(pauseMs)}}
                }catch(_:java.io.IOException){}finally{request.close()}
            }
            start()
        }
        val uri get()=URI("http://127.0.0.1:${server.address.port}/audio")
        override fun close(){server.stop(0);(server.executor as java.util.concurrent.ExecutorService).shutdownNow()}
    }
    @Test fun blockZeroOpensOnItsFirstBytesAndIsPersistedWhole() {
        val bytes=ByteArray(600_000){(it*13).toByte()}
        val directory=kotlin.io.path.createTempDirectory("riff-first-block").toFile()
        try{
            TrickleServer(bytes,pauseMs=100).use{server->
                val started=System.nanoTime()
                HttpRangeByteSource(server.uri,emptyMap(),directory,representationKey="trickle-rep").use{source->
                    val opened=(System.nanoTime()-started)/1_000_000
                    // All of block 0 takes 16 pieces x 100 ms; the source opens after the first two.
                    assertTrue(opened<1_000,"The source waited for the whole first block: $opened ms")
                    val head=ByteArray(4096);assertEquals(4096,source.readAt(0,head,0,head.size));assertContentEquals(bytes.copyOfRange(0,4096),head)
                    // A read near the block's end waits for those bytes, then returns them exactly.
                    val tail=ByteArray(1000);var got=0
                    while(got<tail.size){val n=source.readAt(261_000L+got,tail,got,tail.size-got);assertTrue(n>0);got+=n}
                    assertContentEquals(bytes.copyOfRange(261_000,262_000),tail)
                    val deadline=System.nanoTime()+10_000_000_000L
                    while(source.loadedThroughByte()!=262_144L&&System.nanoTime()<deadline)Thread.sleep(5)
                    assertEquals(262_144L,source.loadedThroughByte())
                }
                // The whole block was verified and kept: a new source opens from disk with no request for block 0.
                val before=server.requests.get()
                HttpRangeByteSource(server.uri,emptyMap(),directory,representationKey="trickle-rep").use{source->
                    val head=ByteArray(262_144);var got=0
                    while(got<head.size){val n=source.readAt(got.toLong(),head,got,head.size-got);assertTrue(n>0);got+=n}
                    assertContentEquals(bytes.copyOfRange(0,262_144),head)
                }
                assertEquals(before,server.requests.get(),"Block 0 was asked for again instead of read from disk")
            }
        }finally{directory.deleteRecursively()}
    }
    @Test fun blockZeroThatEndsEarlyFailsTheReadAndIsNeverPersisted() {
        val bytes=ByteArray(600_000){(it*17).toByte()}
        val directory=kotlin.io.path.createTempDirectory("riff-first-block-eof").toFile()
        try{
            TrickleServer(bytes,pauseMs=5,cut=100_000).use{server->
                HttpRangeByteSource(server.uri,emptyMap(),directory,representationKey="cut-rep").use{source->
                    val head=ByteArray(4096);assertEquals(4096,source.readAt(0,head,0,head.size))
                    assertFailsWith<java.io.EOFException>{source.readAt(150_000,ByteArray(4096),0,4096)}
                }
                server.cut=null
                val before=server.requests.get()
                HttpRangeByteSource(server.uri,emptyMap(),directory,representationKey="cut-rep").use{source->
                    val target=ByteArray(4096);assertEquals(4096,source.readAt(150_000,target,0,target.size))
                    assertContentEquals(bytes.copyOfRange(150_000,154_096),target)
                }
                assertTrue(server.requests.get()>before,"A partial block 0 was persisted and served from disk")
            }
        }finally{directory.deleteRecursively()}
    }
    @Test fun closingWhileBlockZeroArrivesStopsItAndLeavesNoFiles() {
        val bytes=ByteArray(400_000){(it*19).toByte()}
        val directory=kotlin.io.path.createTempDirectory("riff-first-block-close").toFile()
        try{
            TrickleServer(bytes,pauseMs=200).use{server->
                HttpRangeByteSource(server.uri,emptyMap(),directory,representationKey="close-rep").close()
                val deadline=System.nanoTime()+5_000_000_000L
                while(Thread.getAllStackTraces().keys.any{it.name=="RiffFirstBlock"&&it.isAlive}&&System.nanoTime()<deadline)Thread.sleep(20)
                assertFalse(Thread.getAllStackTraces().keys.any{it.name=="RiffFirstBlock"&&it.isAlive},"Block 0's receiver outlived close")
                assertTrue(directory.walk().none{it.isFile&&it.name.startsWith("riff-range-")},"Closed source left its scratch file")
                assertTrue(directory.walk().none{it.isFile&&it.extension=="block"},"A partial block 0 was persisted")
            }
        }finally{directory.deleteRecursively()}
    }
    @Test fun stalledHttpBodyIsCancelledWithinItsBudget() {
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/stall"){exchange->
            try {
                exchange.responseHeaders.add("Content-Range","bytes 0-99/100")
                exchange.sendResponseHeaders(206,100);exchange.responseBody.write(1);exchange.responseBody.flush()
                Thread.sleep(1500)
            }finally{exchange.close()}
        }
        server.start();val directory=kotlin.io.path.createTempDirectory("riff-stall").toFile()
        try {
            val start=System.nanoTime()
            assertFailsWith<java.io.IOException>{HttpRangeByteSource(URI("http://127.0.0.1:${server.address.port}/stall"),emptyMap(),directory,requestBudget=java.time.Duration.ofMillis(300))}
            assertTrue(System.nanoTime()-start<1_000_000_000L,"A stalled response body outlived its request budget")
            assertTrue(directory.walk().none{it.isFile})
        }finally{server.stop(0);directory.deleteRecursively()}
    }
}
