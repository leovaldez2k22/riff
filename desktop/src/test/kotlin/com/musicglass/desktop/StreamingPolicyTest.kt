package com.musicglass.desktop

import com.metrolist.innertubex.extraction.*
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.*
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.*

class StreamingPolicyTest {
    private class Selected(val quality:AudioQuality):RuntimeException()
    @Test fun actualProviderResolutionUsesWindowsCostAndDataSaverWhileDownloadsKeepHigh()=runBlocking{
        val root=kotlin.io.path.createTempDirectory("riff-stream-policy-").toFile()
        var policy=DesktopStreamingPolicy(StreamQuality.High,StreamQuality.Low)
        var cost=WindowsNetworkCost.Result(1)
        try{DesktopProvider(root,policy={policy},networkCost={cost},extractOverride={_,quality->throw Selected(quality)}).use{provider->
            assertEquals(AudioQuality.HIGH,assertFailsWith<Selected>{provider.resolve("abcdefghijk")}.quality)
            cost=WindowsNetworkCost.Result(2);assertEquals(AudioQuality.LOW,assertFailsWith<Selected>{provider.resolve("abcdefghijk")}.quality)
            cost=WindowsNetworkCost.Result(null);assertEquals(AudioQuality.LOW,assertFailsWith<Selected>{provider.resolve("abcdefghijk")}.quality)
            cost=WindowsNetworkCost.Result(1);policy=policy.copy(dataSaver=true)
            assertEquals(AudioQuality.LOW,assertFailsWith<Selected>{provider.resolve("abcdefghijk")}.quality)
            assertEquals(AudioQuality.HIGH,assertFailsWith<Selected>{provider.openAudio("abcdefghijk",download=true)}.quality)
        }}finally{root.deleteRecursively()}
    }
    @Test fun policyWireIsBoundedAndInvalidValuesWriteNothing(){
        val policy=DesktopStreamingPolicy(StreamQuality.High,StreamQuality.Low,true,512L*1024*1024)
        val command=AudioCommand.SetStreamingPolicy(1,policy)
        val bytes=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(bytes),command)
        assertEquals(command,AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes.toByteArray()))))
        for(budget in listOf(-1L,0,1,Long.MAX_VALUE)){
            val rejected=ByteArrayOutputStream()
            assertFailsWith<IllegalArgumentException>{AudioIpcTransport.writeCommand(DataOutputStream(rejected),command.copy(policy=policy.copy(cacheSizeBytes=budget)))}
            assertEquals(0,rejected.size())
        }
        val defaults=DesktopStreamingPolicy()
        assertEquals(AudioQuality.HIGH,defaults.quality(WindowsNetworkCost.Result(1)))
        assertEquals(AudioQuality.HIGH,defaults.quality(WindowsNetworkCost.Result(null)))
    }
    @Test fun encodedCacheIdentityIncludesEffectiveQualityBitrateAndOriginalPolicy(){
        val root=kotlin.io.path.createTempDirectory("riff-stream-key-").toFile()
        try{DesktopProvider(root).use{provider->
            val stream=ExtractedStream(videoId="abcdefghijk",audioUrl="https://media.example/stream?lmt=123&sig=one",headers=emptyMap(),contentLengthBytes=262144,itag=251,mimeType="audio/webm",codecs="opus",bitrate=128000,loudnessDb=null,expiresAt=kotlin.time.Instant.fromEpochMilliseconds(3600000000),sampleRate=48000,clientName="test",profileId="test",requireBoundedRange=true,rangeChunkSizeBytes=262144)
            val medium=provider.representation(stream,AudioQuality.AUTO)
            assertNotNull(medium);assertNotEquals(medium,provider.representation(stream,AudioQuality.HIGH))
            assertNotEquals(medium,provider.representation(stream.copy(bitrate=96000),AudioQuality.AUTO))
            assertEquals(medium,provider.representation(stream.copy(audioUrl="https://media.example/stream?lmt=123&sig=renewed"),AudioQuality.AUTO))
        }}finally{root.deleteRecursively()}
    }
    @Test fun aReducedLiveCacheBudgetPreservesPinnedAudioAndEvictsRetiredRepresentations(){
        val root=kotlin.io.path.createTempDirectory("riff-cache-budget-").toFile();val budget=AtomicLong(8L*1024*1024)
        val block=ByteArray(262144){1}
        try{
            PersistentAudioBlocks(root,"first",budgetProvider=budget::get).use{first->
                repeat(8){first.write(it.toLong(),8L*262144,block)}
                budget.set(1024*1024)
                PersistentAudioBlocks(root,"second",budgetProvider=budget::get).use{second->
                    assertNotNull(first.read(0),"A playing representation was evicted")
                    second.write(0,262144,block);assertNull(second.read(0),"An over-budget cache accepted more bytes")
                }
            }
            PersistentAudioBlocks(root,"second",budgetProvider=budget::get).use{second->second.write(0,262144,block);assertNotNull(second.read(0))}
            PersistentAudioBlocks(root,"first",budgetProvider=budget::get).use{first->assertNull(first.read(0),"Retired over-budget bytes were kept")}
        }finally{root.deleteRecursively()}
    }
}
