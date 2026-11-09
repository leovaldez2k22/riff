package com.musicglass.desktop

import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*

class SilenceAcquisitionTest {
    private fun await(what:String,condition:()->Boolean){val end=System.nanoTime()+10_000_000_000;while(!condition()){
        check(System.nanoTime()<end){"Timed out: $what"};Thread.sleep(5)
    }}
    @Test fun cachedTailWaitsForAcquisitionAndDeletesItsOwnedSnapshotAfterReading(){
        val root=kotlin.io.path.createTempDirectory("riff-silence-acquisition-").toFile()
        val acquired=AtomicBoolean();val opens=AtomicInteger();val snapshot=AtomicReference<File>()
        val source=object:PcmDecoder by SilenceFixtureDecoder(10000,{.5f}){
            override fun cachedEncodedSnapshot(destination:File):Boolean {
                if(!acquired.get())return false
                destination.writeText("Fully acquired synthetic descriptor");snapshot.set(destination);return true
            }
        }
        try{BufferedAudioDeck("memory-source",PcmDecoderFactory{source}).use{deck->
            deck.durationMs
            SilenceTailAnalysis(root,PcmDecoderFactory{path->
                opens.incrementAndGet();assertEquals(root.canonicalFile,File(path).canonicalFile.parentFile)
                assertTrue(File(path).name.startsWith("analysis-input-"))
                SilenceFixtureDecoder(10000,{if(it<7000).5f else 0f})
            },pollMs=10,waitMs=10000).use{analysis->
                val end=AtomicReference<Long>();analysis.prepare(deck){end.set(it)}
                Thread.sleep(60);assertEquals(0,opens.get());assertNull(end.get())
                acquired.set(true);await("acquired end"){end.get()!=null}
                assertEquals(7300,end.get());assertEquals(1,opens.get())
                await("released snapshot"){snapshot.get()?.exists()==false}
            }
        }}finally{root.deleteRecursively()}
        assertFalse(NativeAudioState.loaded)
    }
    @Test fun cancellationDoesNotOpenAProviderOrLaterConsumeNewlyAcquiredBytes(){
        val root=kotlin.io.path.createTempDirectory("riff-silence-cancel-").toFile()
        val opens=AtomicInteger()
        try{BufferedAudioDeck("unacquired-memory",PcmDecoderFactory{SilenceFixtureDecoder(10000,{.5f})}).use{deck->
            deck.durationMs
            SilenceTailAnalysis(root,PcmDecoderFactory{opens.incrementAndGet();error("An unacquired source must not be opened")},pollMs=10,waitMs=100).use{analysis->
                analysis.prepare(deck){error("No input was acquired")}
                await("waiting for cache"){analysis.state=="WAITING_FOR_ACQUIRED_AUDIO"}
                analysis.cancel();Thread.sleep(60)
                assertEquals("IDLE",analysis.state);assertEquals(0,opens.get())
            }
        }}finally{root.deleteRecursively()}
    }
    @Test fun aChangedBorrowedFileCannotInstallATailResult(){
        val root=kotlin.io.path.createTempDirectory("riff-silence-changing-").toFile()
        val file=File(root,"borrowed.media").apply{writeText("before")}
        val installed=AtomicBoolean()
        try{BufferedAudioDeck("memory-source",PcmDecoderFactory{SilenceFixtureDecoder(10000,{.5f},analysisFile=file)}).use{deck->
            deck.durationMs
            SilenceTailAnalysis(root,PcmDecoderFactory{
                val decoder=SilenceFixtureDecoder(10000,{if(it<7000).5f else 0f})
                object:PcmDecoder by decoder{
                    private var changed=false
                    override fun read(target:FloatArray,frames:Int):Int {
                        if(!changed){file.appendText("changed");changed=true}
                        return decoder.read(target,frames)
                    }
                }
            },pollMs=10,waitMs=10000).use{analysis->
                analysis.prepare(deck){installed.set(true)}
                await("changed input refusal"){analysis.state=="ANALYSIS_UNAVAILABLE"}
                assertFalse(installed.get());assertTrue(file.exists(),"A borrowed input must not be deleted")
            }
        }}finally{root.deleteRecursively()}
    }
    @Test fun cachedHeaderAndTailUseASeparateOwnedReaderWhenTheMiddleWasNeverAcquired(){
        val root=kotlin.io.path.createTempDirectory("riff-silence-sparse-").toFile()
        val closed=AtomicReference<CachedTailByteSource>()
        val original=object:PcmDecoder by SilenceFixtureDecoder(120000,{.5f}){
            override fun cachedTailSnapshot()=CachedTailByteSource.fromAcquired(1048576,120000,ByteArray(262144){1},786432,ByteArray(262144){2})
        }
        try{BufferedAudioDeck("memory-stream",PcmDecoderFactory{original}).use{deck->
            deck.durationMs
            SilenceTailAnalysis(root,PcmDecoderFactory{error("A partial cached tail is not a complete file")},pollMs=10,waitMs=10000,cachedDecoderFactory={bytes->
                closed.set(bytes);val sample=ByteArray(1)
                bytes.readAt(0,sample,0,1);assertEquals(1,sample[0].toInt())
                assertFailsWith<java.io.IOException>{bytes.readAt(262144,sample,0,1)}
                bytes.readAt(786432,sample,0,1);assertEquals(2,sample[0].toInt())
                val decoder=SilenceFixtureDecoder(120000,{if(it<117000).5f else 0f})
                object:PcmDecoder by decoder{
                    override fun seek(frame:Long):Long{assertEquals(93000*48,frame);return decoder.seek(frame)}
                }
            }).use{analysis->
                val end=AtomicReference<Long>();analysis.prepare(deck){end.set(it)}
                await("partial cached tail result"){end.get()!=null}
                assertEquals(117300,end.get());assertEquals("READY_CACHED_TAIL",analysis.state)
                await("partial reader release"){runCatching{closed.get().length()}.isFailure}
            }
        }}finally{root.deleteRecursively()}
        assertFalse(NativeAudioState.loaded)
    }

}
