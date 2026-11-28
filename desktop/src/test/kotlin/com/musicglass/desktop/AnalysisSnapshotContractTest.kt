package com.musicglass.desktop
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.flow
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import com.sun.net.httpserver.HttpServer

/** Transport-only byte coverage tests. These bytes are not offered as audio/player acceptance. */
class AnalysisSnapshotContractTest {
    @Test fun rangeSnapshotNeverFetchesMissingBlocksAndPreservesExistingDestination(){
        val root=Files.createTempDirectory("riff-analysis-range-").toFile();val bytes=ByteArray(300000){(it%251).toByte()};val requests=AtomicInteger()
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/media"){exchange->
            requests.incrementAndGet();val values=Regex("bytes=(\\d+)-(\\d+)").matchEntire(exchange.requestHeaders.getFirst("Range"))!!
            val start=values.groupValues[1].toInt();val end=minOf(values.groupValues[2].toInt(),bytes.lastIndex)
            exchange.responseHeaders.add("Content-Range","bytes $start-$end/${bytes.size}");exchange.responseHeaders.add("ETag","\"stable\"")
            exchange.sendResponseHeaders(206,(end-start+1).toLong());exchange.responseBody.use{it.write(bytes,start,end-start+1)}
        };server.start()
        try{
            HttpRangeByteSource(java.net.URI("http://127.0.0.1:${server.address.port}/media"),emptyMap(),root).use{source->
                val target=File(root,"analysis.media");assertEquals(1,requests.get());assertFalse(source.cachedEncodedSnapshot(target));assertFalse(target.exists());assertEquals(1,requests.get())
                assertTrue(source.readAt(262144,ByteArray(1024),0,1024)>0);assertEquals(2,requests.get())
                source.readAt(262143,ByteArray(1),0,1) // block 0 may still be arriving (startup plan Phase 4)
                assertTrue(source.cachedEncodedSnapshot(target));assertContentEquals(bytes,target.readBytes());assertEquals(2,requests.get())
                val original=target.readBytes();assertFails{source.cachedEncodedSnapshot(target)};assertContentEquals(original,target.readBytes())
            }
        }finally{server.stop(0);root.deleteRecursively()}
    }
    @Test fun growingSnapshotRequiresActualCompletedAcquisition()=runBlocking{
        val root=Files.createTempDirectory("riff-analysis-growing-").toFile();val release=CompletableDeferred<Unit>();val bytes=ByteArray(5000){(it%173).toByte()}
        try{
            GrowingMediaByteSource(root,0,flow{emit(bytes.copyOfRange(0,2000));release.await();emit(bytes.copyOfRange(2000,bytes.size))}).use{source->
                val prefix=ByteArray(100);assertEquals(100,withContext(Dispatchers.IO){source.readAt(0,prefix,0,100)})
                val target=File(root,"analysis.media");assertFalse(source.cachedEncodedSnapshot(target));assertFalse(target.exists())
                release.complete(Unit);withTimeout(3000){while(source.length()<0)delay(10)}
                assertTrue(source.cachedEncodedSnapshot(target));assertContentEquals(bytes,target.readBytes())
                val cancelled=File(root,"cancelled.media")
                try{Thread.currentThread().interrupt();assertFails{source.cachedEncodedSnapshot(cancelled)}}finally{Thread.interrupted()}
                assertFalse(cancelled.exists());assertEquals(100,source.readAt(0,ByteArray(100),0,100),"Analysis cancellation must not close the playback channel")
            }
        }finally{release.complete(Unit);root.deleteRecursively()}
    }
    @Test fun cachedHeaderAndTailRemainReadableWithoutFetchingTheMissingMiddle(){
        val root=Files.createTempDirectory("riff-acquired-tail-").toFile()
        val bytes=ByteArray(4*262144){(it%251).toByte()};val requests=AtomicInteger()
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/media"){exchange->
            requests.incrementAndGet();val range=Regex("bytes=(\\d+)-(\\d+)").matchEntire(exchange.requestHeaders.getFirst("Range"))!!
            val start=range.groupValues[1].toInt();val end=minOf(range.groupValues[2].toInt(),bytes.lastIndex)
            exchange.responseHeaders.add("Content-Range","bytes $start-$end/${bytes.size}");exchange.responseHeaders.add("ETag","\"stable\"")
            exchange.sendResponseHeaders(206,(end-start+1).toLong());exchange.responseBody.use{it.write(bytes,start,end-start+1)}
        };server.start()
        try{
            val source=HttpRangeByteSource(java.net.URI("http://127.0.0.1:${server.address.port}/media"),emptyMap(),root,durationMs=120000)
            val tail=try{
                assertNull(source.cachedTailSnapshot());assertEquals(1,requests.get())
                source.readAt(3L*262144,ByteArray(1),0,1);assertEquals(2,requests.get())
                source.readAt(262143,ByteArray(1),0,1) // block 0 may still be arriving (startup plan Phase 4)
                assertFalse(source.cachedEncodedSnapshot(File(root,"full.media")))
                val snapshot=assertNotNull(source.cachedTailSnapshot());assertEquals(27000,snapshot.tailWindowMs)
                val data=ByteArray(64)
                assertEquals(64,snapshot.readAt(0,data,0,data.size));assertContentEquals(bytes.copyOfRange(0,64),data)
                assertFailsWith<java.io.IOException>{snapshot.readAt(262144,data,0,data.size)}
                assertEquals(2,requests.get(),"Reading a snapshot hole fetched provider bytes")
                snapshot
            }finally{source.close()}
            tail.use{snapshot->
                val data=ByteArray(64);snapshot.readAt(3L*262144,data,0,data.size)
                assertContentEquals(bytes.copyOfRange(3*262144,3*262144+64),data)
                assertEquals(bytes.size.toLong(),snapshot.length());assertEquals(2,requests.get())
            }
            assertFailsWith<IllegalStateException>{tail.length()}
            assertFalse(java.awt.Window.getWindows().isNotEmpty())
        }finally{server.stop(0);root.deleteRecursively()}
    }

    @Test fun smartHeadHydratesOnlyVerifiedDiskBlocksAndKeepsMissingRangesUnfetched(){
        val root=Files.createTempDirectory("riff-smart-head-blocks-").toFile();val bytes=ByteArray(16*262144){(it%251).toByte()};val requests=AtomicInteger()
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/media"){exchange->
            requests.incrementAndGet();val range=Regex("bytes=(\\d+)-(\\d+)").matchEntire(exchange.requestHeaders.getFirst("Range"))!!
            val start=range.groupValues[1].toInt();val end=minOf(range.groupValues[2].toInt(),bytes.lastIndex)
            exchange.responseHeaders.add("Content-Range","bytes $start-$end/${bytes.size}");exchange.responseHeaders.add("ETag","\"stable\"")
            exchange.sendResponseHeaders(206,(end-start+1).toLong());exchange.responseBody.use{it.write(bytes,start,end-start+1)}
        };server.start()
        fun source()=HttpRangeByteSource(java.net.URI("http://127.0.0.1:${server.address.port}/media"),emptyMap(),root,durationMs=120000,representationKey="smart-test-representation")
        try{
            source().use{input->
                assertNull(input.cachedHeadSnapshot());assertEquals(1,requests.get())
                for(block in listOf(1,2,3,4,5,12,13,14,15))input.readAt(block*262144L,ByteArray(1),0,1)
                input.readAt(262143,ByteArray(1),0,1) // block 0 may still be arriving (startup plan Phase 4)
                assertNotNull(input.cachedHeadSnapshot()).close();assertEquals(10,requests.get())
                assertFalse(input.cachedEncodedSnapshot(File(root,"full.media")))
            }
            val before=requests.get()
            source().use{input->
                try{Thread.currentThread().interrupt();assertFails{input.cachedHeadSnapshot()}}finally{Thread.interrupted()}
                assertEquals(1,input.readAt(0,ByteArray(1),0,1),"Cancelled disk hydration closed playback")
                val snapshot=assertNotNull(input.cachedHeadSnapshot());assertEquals(30000,snapshot.headWindowMs)
                assertEquals(before,requests.get(),"An already acquired disk range must not be refetched")
                assertFailsWith<java.io.IOException>{snapshot.readAt(8*262144L,ByteArray(1),0,1)}
                try{Thread.currentThread().interrupt();assertFails{input.cachedHeadSnapshot()}}finally{Thread.interrupted()}
                assertEquals(1,input.readAt(0,ByteArray(1),0,1),"Cancelling a snapshot closed the playback channel")
                input.close();snapshot.use{val data=ByteArray(64);it.readAt(0,data,0,64);assertContentEquals(bytes.copyOfRange(0,64),data)}
                assertEquals(before,requests.get())
            }
        }finally{server.stop(0);root.deleteRecursively()}
    }

}
