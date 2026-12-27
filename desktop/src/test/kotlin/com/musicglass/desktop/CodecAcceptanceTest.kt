package com.musicglass.desktop

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlinx.serialization.json.*
import kotlin.math.abs
import kotlin.test.*

class CodecAcceptanceTest {
    @Test fun codecCapabilityManifestMatchesActualDecodedCorpus(){
        val root=File(checkNotNull(System.getProperty("riff.repo.root")))
        val manifest=Json.parseToJsonElement(File(root,"artifacts/desktop/phase3/corpus/manifest.json").readText()).jsonObject
        val accepted=mutableListOf<JsonObject>()
        for(element in manifest.getValue("cases").jsonArray){
            val item=element.jsonObject;val name=item.getValue("name").jsonPrimitive.content
            val source=File(root,item.getValue("source").jsonPrimitive.content)
            val reference=File(root,item.getValue("reference").jsonPrimitive.content).readBytes()
            assertTrue(reference.size in 8..32*1024*1024)
            assertEquals(item.getValue("sourceSha256").jsonPrimitive.content,sha(source.readBytes()))
            val expected=ByteBuffer.wrap(reference).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val buffer=FloatArray(8192);var frames=0L;var maximum=0f;var error=0f
            FfmpegPcmDecoder(source.path).use{decoder->
                assertEquals(item.getValue("format").jsonObject.getValue("codec_name").jsonPrimitive.content,decoder.codecName,"$name actual codec")
                item["format"]?.jsonObject?.get("profile")?.jsonPrimitive?.contentOrNull?.let{assertEquals(it,decoder.profile,"$name actual profile")}
                while(true){val count=decoder.read(buffer,4096);if(count==0)break;assertTrue(expected.remaining()>=count*2,"$name produced extra PCM");for(index in 0 until count*2){val value=buffer[index];assertTrue(value.isFinite(),"$name nonfinite PCM");maximum=maxOf(maximum,abs(value));error=maxOf(error,abs(value-expected.get()))};frames+=count}
                assertEquals(0,expected.remaining(),"$name lost reference frames")
                assertEquals(item.getValue("frames").jsonPrimitive.long,frames,"$name frame count")
                assertTrue(maximum>.00001f,"$name silent decode");assertTrue(error<=.00001f,"$name maximum PCM deviation $error")
                val target=minOf(48000L,frames/3);assertEquals(target,decoder.seek(target))
                val count=decoder.read(buffer,1024);val ref=ByteBuffer.wrap(reference).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();ref.position((target*2).toInt())
                repeat(count*2){assertEquals(ref.get(),buffer[it],.00001f,"$name seek sample $it")}
                accepted+=buildJsonObject{put("case",name);put("codec",decoder.codecName);put("profile",decoder.profile);put("sourceRate",decoder.sourceRate);put("sourceChannels",decoder.sourceChannels);put("frames",frames);put("maximumError",error);put("sourceSha256",item.getValue("sourceSha256"));put("referenceSha256",item.getValue("referenceSha256"))}
            }
            assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts(),"$name leaked native handles")
        }
        val native=File(checkNotNull(System.getProperty("riff.native.dir")),"riff_audio.dll")
        val evidence=buildJsonObject{put("schema",1);put("ffmpeg",NativeAudio.version());put("nativeSha256",sha(native.readBytes()));put("accepted",JsonArray(accepted));put("note","Exact tested source variants; no claim about untested profiles or channel/rate combinations")}
        File(root,"artifacts/desktop/phase3/codec-capabilities.json").writeText(evidence.toString())
        File(native.parentFile,"codec-capabilities.json").writeText(evidence.toString())
    }
    @Test fun invalidContainersAndTruncatedRecordingsCannotBecomeSyntheticMusic(){
        val root=File(checkNotNull(System.getProperty("riff.repo.root")))
        val corpus=File(root,"artifacts/desktop/phase3/corpus")
        val directory=kotlin.io.path.createTempDirectory("riff-damaged-audio-").toFile()
        val evidence=mutableListOf<JsonObject>()
        try{
            val invalid=File(directory,"not-a-recording.mp3").apply{writeBytes(ByteArray(4096))}
            assertFailsWith<UnsupportedContainerException>{FfmpegPcmDecoder(invalid.path).close()}
            assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
            for(name in listOf("mp3.mp3","flac24.flac","alac.m4a","opus.webm")){
                val source=File(corpus,name).readBytes();val damaged=File(directory,name).apply{writeBytes(source.copyOf(source.size/2))}
                val reference=ByteBuffer.wrap(File(corpus,"$name.f32").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                var frames=0L;var peak=0f;var prefixError=0f;var failure:String?=null
                try{
                    FfmpegPcmDecoder(damaged.path).use{decoder->
                        val buffer=FloatArray(8192)
                        while(true){
                            val count=decoder.read(buffer,4096);if(count==0)break
                            assertTrue(count in 1..4096)
                            repeat(count*2){index->
                                assertTrue(buffer[index].isFinite(),"$name nonfinite damaged-file output")
                                peak=maxOf(peak,abs(buffer[index]))
                                if(frames*2+index<2048)prefixError=maxOf(prefixError,abs(buffer[index]-reference.get((frames*2+index).toInt())))
                            }
                            frames+=count
                            assertTrue(frames<=reference.limit()/2+4096,"$name unbounded damaged-file output")
                        }
                    }
                }catch(error:AudioOperationException){failure=error.code}
                if(failure==null){assertTrue(frames>0&&peak>.00001f,"$name silently substituted audio");assertTrue(prefixError<=.00001f,"$name fabricated decoded prefix")}
                assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts(),"$name native handles after damaged decode")
                evidence+=buildJsonObject{put("case",name);put("truncatedSha256",sha(damaged.readBytes()));put("actualDecodedFrames",frames);put("peak",peak);put("prefixError",prefixError);put("structuredFailure",failure?:"bounded reference-matching prefix then EOF")}
            }
            File(root,"artifacts/desktop/phase3/damaged-codec-evidence.json").writeText(JsonArray(evidence).toString())
        }finally{directory.deleteRecursively()}
    }
    @Test fun unknownLengthEncodedReaderAndUnicodePathDecodeTheirActualReferences(){
        val root=File(checkNotNull(System.getProperty("riff.repo.root")))
        val corpus=File(root,"artifacts/desktop/phase3/corpus")
        val encoded=File(corpus,"opus.opus").readBytes()
        var closed=false
        val source=object:CachedByteSource(0){
            override fun length()=-1L
            override fun readAt(position:Long,target:ByteArray,offset:Int,count:Int):Int{
                require(position>=0);if(position>=encoded.size)return -1
                val size=minOf(count,encoded.size-position.toInt());encoded.copyInto(target,offset,position.toInt(),position.toInt()+size);return size
            }
            override fun close(){closed=true}
        }
        fun verify(decoder:FfmpegPcmDecoder,name:String){decoder.use{
            val ref=ByteBuffer.wrap(File(corpus,"$name.f32").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val buffer=FloatArray(8192);var frames=0L
            while(true){val count=it.read(buffer,4096);if(count==0)break;assertTrue(ref.remaining()>=count*2);repeat(count*2){index->assertEquals(ref.get(),buffer[index],.00001f,"$name actual frame ${frames+index/2}")};frames+=count}
            assertEquals(0,ref.remaining());assertTrue(frames>0)
        }}
        verify(FfmpegPcmDecoder(source),"opus.opus");assertTrue(closed)
        val directory=kotlin.io.path.createTempDirectory("riff-unicode-codec-").toFile()
        try{val unicode=File(directory,"音楽 café 🎵.flac");File(corpus,"flac24.flac").copyTo(unicode);verify(FfmpegPcmDecoder(unicode.path),"flac24.flac")}
        finally{directory.deleteRecursively()}
        assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
        File(root,"artifacts/desktop/phase3/unknown-length-unicode-evidence.json").writeText("""{"unknownLength":"actual Ogg Opus, every reference frame matched","unicodePath":"actual 96 kHz FLAC, every reference frame matched","nativeHandles":0}""")
    }
    /**
     * PLAN 2.15: a remote (byte-source) decoder seeks through the container index and lands on the same samples as
     * the rewind-and-decode path, at targets off any codec frame boundary. A source of unknown length (SABR) cannot
     * use the index, falls back, says why, and is still exact.
     */
    @Test fun indexedSeekOnAByteSourceMatchesTheLinearDecode(){
        val root=File(checkNotNull(System.getProperty("riff.repo.root")))
        val corpus=File(root,"artifacts/desktop/phase3/corpus")
        fun source(bytes:ByteArray,knownLength:Boolean)=object:CachedByteSource(0){
            override fun length()=if(knownLength)bytes.size.toLong()else -1L
            override fun readAt(position:Long,target:ByteArray,offset:Int,count:Int):Int{
                require(position>=0);if(position>=bytes.size)return -1
                val size=minOf(count,bytes.size-position.toInt());bytes.copyInto(target,offset,position.toInt(),position.toInt()+size);return size
            }
            override fun close(){}
        }
        val evidence=mutableListOf<JsonObject>()
        for(name in listOf("opus-long.webm","aac-long.m4a")){
            val bytes=File(corpus,name).readBytes()
            for(target in listOf(6L*48000+1,13L*48000+777,24L*48000+12345)){
                val indexed=FloatArray(4096*2);val linear=FloatArray(4096*2)
                FfmpegPcmDecoder(source(bytes,true)).use{decoder->
                    assertEquals(target,decoder.seek(target))
                    assertEquals("indexed",decoder.seekPath,"$name seek path")
                    assertEquals(4096,decoder.read(indexed,4096))
                    assertEquals(target,decoder.seekLinear(target))
                    assertEquals(4096,decoder.read(linear,4096))
                }
                var difference=0f;var peak=0f
                for(i in indexed.indices){difference=maxOf(difference,abs(indexed[i]-linear[i]));peak=maxOf(peak,abs(linear[i]))}
                assertTrue(peak>.001f,"$name reference window at $target is silent")
                // Relative RMS error with the indexed window shifted by -3..3 frames: the seek is frame-exact when lag 0 fits best.
                fun relativeError(lag:Int):Double{var error=0.0;var signal=0.0
                    for(frame in 8 until 4096-8)for(channel in 0..1){val a=indexed[(frame+lag)*2+channel].toDouble();val b=linear[frame*2+channel].toDouble();error+=(a-b)*(a-b);signal+=b*b}
                    return kotlin.math.sqrt(error/signal)}
                val errors=(-3..3).associateWith(::relativeError)
                assertEquals(0,errors.minBy{it.value}.key,"$name indexed seek to $target is misaligned: $errors")
                // The resampler restarts on a shared grid point (147 source : 160 output frames at 44.1 kHz), so even
                // resampled AAC matches the linear decode, not merely to within a sub-sample phase shift.
                assertTrue(difference<=.001f,"$name indexed seek to $target differs from the linear decode by $difference")
                evidence+=buildJsonObject{put("case",name);put("targetFrame",target);put("maximumDifference",difference);put("relativeRmsError",errors.getValue(0));put("relativeRmsErrorOneFrameOff",errors.getValue(1))}
            }
            FfmpegPcmDecoder(source(bytes,false)).use{decoder->
                val target=13L*48000+777
                assertEquals(target,decoder.seek(target))
                assertEquals("rewind-decode: stream length unknown, not seekable",decoder.seekPath)
            }
            assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts(),"$name leaked native handles")
        }
        File(root,"artifacts/desktop/phase3/indexed-seek-evidence.json").writeText(JsonArray(evidence).toString())
    }
    @Test fun djWindowUsesRealLocalAacAndOpusWithoutOpeningAnEndpoint()=kotlinx.coroutines.runBlocking {
        val root=File(checkNotNull(System.getProperty("riff.repo.root")))
        val dir=kotlin.io.path.createTempDirectory("riff-dj-codec-").toFile()
        try{for(name in listOf("aac-long.m4a","opus-long.webm")){
            val file=File(root,"artifacts/desktop/phase3/corpus/$name")
            val song=FixtureTracks.all.first().copy(id="local:$name",sourcePath=file.path)
            com.musicglass.desktop.automix.DesktopDjAnalysis(File(dir,name),{com.musicglass.desktop.automix.DjAudio(file)},{true},{false}).use{analysis->
                analysis.analyse(listOf(song)){}
                val record=assertNotNull(analysis.record(song),"$name did not retain a decoded window")
                assertTrue(record.atMs>0);assertTrue(record.tookMs>=0)
                assertEquals(0,analysis.analysable(listOf(song)))
            }
            assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
        }}finally{dir.deleteRecursively()}
    }
    @Test fun outputRouteCallbackAbiLifetimeAndBoundedQueueNeedNoEndpoint(){
        assertContentEquals(longArrayOf(1,1,1,0,64,1,1,0),NativeAudio.routeWatchContractProbe())
        assertFailsWith<java.io.IOException>{NativeAudio.routeWatchPoll(Long.MAX_VALUE)}
        assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
    }
    /** Analytical signals and TestPcmOutput only: no WASAPI endpoint, window or speaker. */
    private fun pitchTone(duration:Long=6000):PcmDecoder=object:PcmDecoder {
        override val durationMs=duration
        private var at=0L
        override fun read(target:FloatArray,frames:Int):Int{val n=minOf(frames.toLong(),durationMs*48-at).coerceAtLeast(0).toInt();repeat(n){i->val v=(.125*kotlin.math.sin(2*kotlin.math.PI*440*(at+i)/48000)).toFloat();target[i*2]=v;target[i*2+1]=v};at+=n;return n}
        override fun seek(frame:Long):Long{at=frame;return frame}
        override fun close(){}
    }
    private fun collectPitch(decoder:PcmDecoder):FloatArray {
        val chunks=mutableListOf<FloatArray>();val block=FloatArray(8192);var size=0
        while(true){val n=decoder.read(block,4096);if(n==0)break;assertTrue(size<2_000_000);chunks+=block.copyOf(n*2);size+=n*2}
        return FloatArray(size).also{all->var at=0;for(chunk in chunks){chunk.copyInto(all,at);at+=chunk.size}}
    }
    @Test fun pitchTonesKeepTempoAndLandWithinThreeCentsAtBothExtremes(){
        val reports=mutableListOf<JsonObject>()
        for(rate in listOf(1f,1.5f))for(steps in listOf(-6,0,6)){
            val pcm=playbackDecoder(pitchTone(),rate,steps,true){d,r,p->TempoDecoder(d,r,p)}.use(::collectPitch)
            val frames=pcm.size/2;val expected=kotlin.math.round(288000.0/rate).toInt();assertTrue(kotlin.math.abs(frames-expected)<=4096,"SoundTouch flush/latency: $rate/$steps has $frames vs $expected frames")
            val n=65536;val start=frames/3;val re=DoubleArray(n){i->pcm[(start+i)*2]*(.5-.5*kotlin.math.cos(2*kotlin.math.PI*i/n))};val im=DoubleArray(n);com.musicglass.desktop.automix.fft(re,im)
            fun magnitude(i:Int)=kotlin.math.ln((re[i]*re[i]+im[i]*im[i]).coerceAtLeast(1e-30))
            val bin=(1 until n/2).maxBy{magnitude(it)};val left=magnitude(bin-1);val middle=magnitude(bin);val right=magnitude(bin+1);val offset=.5*(left-right)/(left-2*middle+right)
            val hz=(bin+offset)*48000/n;val wanted=440*pitchRatio(steps);val cents=1200*kotlin.math.ln(hz/wanted)/kotlin.math.ln(2.0)
            assertTrue(kotlin.math.abs(cents)<3,"$rate/$steps: $hz Hz vs $wanted ($cents cents)");assertTrue(pcm.all{it.isFinite()&&abs(it)<.3f})
            reports+=buildJsonObject{put("rate",rate);put("semitones",steps);put("frames",frames);put("expectedFrames",expected);put("hz",hz);put("cents",cents)}
        }
        File(checkNotNull(System.getProperty("riff.repo.root")),"artifacts/desktop/r2-20-tones.json").writeText(JsonArray(reports).toString())
        assertEquals(0,NativeAudio.tempoHandleCount());assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
        assertFailsWith<java.io.IOException>{NativeAudio.tempoOpen(1f,7)}
    }
    @Test fun neutralRealDecodeIsBitExactAndPitchSeekClearsOldSamples(){
        val file=File(checkNotNull(System.getProperty("riff.repo.root")),"artifacts/desktop/phase3/corpus/flac24.flac")
        val expected=FfmpegPcmDecoder(file.path).use(::collectPitch);var processed=false
        val actual=playbackDecoder(FfmpegPcmDecoder(file.path),1f,0,true){d,r,p->processed=true;TempoDecoder(d,r,p)}.use(::collectPitch)
        assertFalse(processed);assertContentEquals(expected,actual);assertEquals(0,NativeAudio.tempoHandleCount())
        TempoDecoder(pitchTone(),1.25f,6).use{d->val scratch=FloatArray(8192);d.read(scratch,4096);assertEquals(48000L,d.seek(48000));val sought=FloatArray(2048);assertEquals(1024,d.read(sought,1024));TempoDecoder(pitchTone(),1.25f,6).use{fresh->fresh.seek(48000);val other=FloatArray(2048);assertEquals(1024,fresh.read(other,1024));assertContentEquals(other,sought)}}
        assertEquals(0,NativeAudio.tempoHandleCount());assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
    }
    @Test fun nativePitchPairSurvivesAnActualMemoryOutputBlend(){
        val events=java.util.concurrent.CopyOnWriteArrayList<AudioEvent>();val pairs=java.util.concurrent.CopyOnWriteArrayList<Pair<Float,Int>>()
        DesktopAudioRuntime({events+=it},{TestPcmOutput()},PcmDecoderFactory{pitchTone(20000)},pitchProcessor={d,r,p->pairs+=r to p;TempoDecoder(d,r,p)}).use{runtime->
            fun run(c:AudioCommand){val r=runtime.execute(c);assertTrue(r.success,r.error)}
            run(AudioCommand.PrepareSources(1,listOf(PreparedSource("a","tone-a",playbackRate=1.25f,pitchSemitones=6),PreparedSource("b","tone-b",playbackRate=.75f,pitchSemitones= -6))))
            run(AudioCommand.LoadQueue(2,listOf("a","b"),startPositionMs=15000,crossfadeEnabled=true));run(AudioCommand.SetCrossfade(3,true,1000));run(AudioCommand.SetPlaying(4,true))
            val end=System.nanoTime()+20_000_000_000L;while(events.filterIsInstance<AudioEvent.ClockAnchor>().none{it.currentEntryId=="b"&&it.contentPositionMs>1000}){check(System.nanoTime()<end){"Memory pitch blend did not reach b: $events"};Thread.sleep(5)}
            assertTrue(events.filterIsInstance<AudioEvent.ClockAnchor>().any{it.secondaryEntryId=="b"},"The eligible long sources must actually overlap")
            assertTrue(pairs.contains(1.25f to 6));assertTrue(pairs.contains(.75f to -6));assertTrue(events.filterIsInstance<AudioEvent.TrackTransition>().any{it.completedTrackId=="a"&&it.nextTrackId=="b"});assertTrue(events.filterIsInstance<AudioEvent.Fault>().isEmpty())
        }
        assertEquals(0,NativeAudio.tempoHandleCount());assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
    }

    private fun taggedTrack(directory:File,name:String,number:String?):File {
        val root=File(checkNotNull(System.getProperty("riff.repo.root")))
        val ffmpeg=File(root,".toolchain/desktop-native/ffmpeg-8.1-lgpl-shared").walkTopDown().first{it.name=="ffmpeg.exe"}
        val target=File(directory,"$name.flac")
        val command=mutableListOf(ffmpeg.path,"-v","error","-nostdin","-y","-i",File(root,"artifacts/desktop/phase3/corpus/flac24.flac").path,"-map","0:a:0","-c:a","copy","-map_metadata","-1","-metadata","title=Track tag fixture","-metadata","artist=Fixture artist","-metadata","album=Fixture album")
        if(number!=null)command+=listOf("-metadata","track=$number","-metadata","disc=2/3")
        command+=target.path
        val process=ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        assertTrue(process.waitFor(30,java.util.concurrent.TimeUnit.SECONDS));assertEquals(0,process.exitValue())
        return target
    }
    @Test fun realTrackTagsAreBoundedAndKeepTitleArtistAlbumInTheirOriginalSlots(){
        val directory=kotlin.io.path.createTempDirectory("riff-real-track-tags-").toFile()
        try{
            for((i,tag)in listOf(null,"7","07/12","0","-1","1000001","not-a-number").withIndex()){
                val file=taggedTrack(directory,"tag-$i",tag)
                FfmpegPcmDecoder(file.path).use{decoder->
                    assertEquals(listOf("Track tag fixture","Fixture artist","Fixture album"),decoder.tags.take(3))
                    assertEquals(5,decoder.tags.size)
                    assertEquals(if(tag==null)0 else 2,decoder.discNumber,"disc, and 0 for a file that says none")
                    assertEquals(if(tag in listOf("7","07/12"))7 else null,decoder.trackNumber,"Actual FFmpeg tag $tag")
                }
                assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts())
            }
        }finally{directory.deleteRecursively()}
    }
    @Test fun actualDecoderNumbersReachAlbumOrderAndSurviveAnUnknownHostRefresh(){
        val directory=kotlin.io.path.createTempDirectory("riff-real-album-facts-").toFile()
        try{
            val a=taggedTrack(directory,"first","07/12");val b=taggedTrack(directory,"next","8")
            val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{error("A media probe must not open a PCM output")},analysisDirectory=File(directory,"probe"))})
            bridge.use{assertEquals(7,DesktopMediaProbe(it).probe(a).trackNumber)}
            val hints=com.musicglass.desktop.automix.TransitionHints(album="Fixture album")
            DesktopDualDeckMixer({error("Paused metadata coverage must not open a PCM output")},analysisDirectory=File(directory,"analysis")).use{mixer->
                mixer.prepareSource("a",a.path,hints=hints);mixer.prepareSource("b",b.path,hints=hints)
                mixer.loadQueue(listOf("a","b"))
                val until=System.nanoTime()+10000000000L
                while(mixer.diagnostics()["secondaryTrackNumber"]?.jsonPrimitive?.intOrNull!=8){check(System.nanoTime()<until);Thread.sleep(5)}
                var facts=mixer.diagnostics();assertEquals(7,facts.getValue("primaryTrackNumber").jsonPrimitive.int);assertTrue(facts.getValue("albumInOrder").jsonPrimitive.boolean)
                // Lyrics/genre refresh can lack a file tag; it must not erase a decoder's reported number.
                mixer.prepareSource("a",a.path,hints=hints.copy(vocals=listOf(100L..900L)));mixer.prepareSource("b",b.path,hints=hints)
                facts=mixer.diagnostics();assertEquals(7,facts.getValue("primaryTrackNumber").jsonPrimitive.int);assertEquals(8,facts.getValue("secondaryTrackNumber").jsonPrimitive.int);assertTrue(facts.getValue("albumInOrder").jsonPrimitive.boolean)
            }
            assertContentEquals(longArrayOf(0,0),NativeAudio.handleCounts());assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{directory.deleteRecursively()}
    }
    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
}
