package com.musicglass.desktop

import java.io.File

/**
 * Explicit component-test doubles. Production has no generated decoder or silent sink selection.
 * [resetCount] and [setPlayingCalls] record what the mixer asked of the output (PLAN.md Task 2.1): a queue edit
 * must leave both untouched.
 */
internal class TestPcmOutput : PcmOutput {
    override val sampleRate=48000
    override val channels=2
    @Volatile private var presented=0L
    private var submitted=0L
    private var playing=false
    val resetCount=java.util.concurrent.atomic.AtomicInteger()
    val setPlayingCalls=java.util.concurrent.CopyOnWriteArrayList<Boolean>()
    override fun write(samples:FloatArray,offsetFrames:Int,frames:Int):Int {Thread.sleep(2);submitted+=frames;if(playing)presented=submitted;return frames}
    override fun setPlaying(playing:Boolean){setPlayingCalls+=playing;this.playing=playing;if(playing)presented=submitted}
    override fun reset(){resetCount.incrementAndGet();presented=0;submitted=0}
    override fun presentedFrames()=presented
    override fun close(){}
}
internal val TestDecoderFactory=PcmDecoderFactory { source ->
    val known=FixtureTracks.all.firstOrNull{it.id==source}
    val duration=if(known!=null)known.durationMs else {
        val file=if(source.startsWith("file:"))File(java.net.URI(source)) else File(source)
        if(!file.isFile)throw java.io.IOException("Unknown test source")
        val info=javax.sound.sampled.AudioSystem.getAudioFileFormat(file)
        info.frameLength*1000L/info.format.frameRate.toLong()
    }
    object:PcmDecoder {
        override val durationMs=duration
        private var frame=0L
        override fun read(target:FloatArray,frames:Int):Int {
            val count=minOf(frames.toLong(),durationMs*48-frame).coerceAtLeast(0).toInt()
            for(i in 0 until count)for(ch in 0..1)target[i*2+ch]=(((frame+i)%96)/96f-.5f)*.1f
            frame+=count;return count
        }
        override fun seek(frame:Long):Long {this.frame=frame;return frame}
        override fun close(){}
    }
}
// Fixtures with no route events can still acknowledge the host’s default-enabled output watch.
internal val IdleTestOutputMonitor = OutputRouteMonitorFactory { _, _, _, _ -> AutoCloseable {} }

internal fun testAudioBridge(directory: File? = null, decoder: PcmDecoderFactory = TestDecoderFactory) =
    DesktopAudioBridge(runtimeFactory = { emit ->
        DesktopAudioRuntime(
            emit, { TestPcmOutput() }, decoder,
            analysisDirectory = File(directory ?: DesktopPaths.root, "automix"),
            endpointEnumerator = { emptyList() },
            routeMonitorFactory = IdleTestOutputMonitor,
            musicSessions = WorkerMusicSessions({ _, _ ->
                object : WorkerMusicSessions.AccountAudioClient {
                    override fun open(id: String) = emptyAccountBytes()
                    override fun close() = Unit
                }
            }),
            pitchProcessor = { source, rate, steps ->
                object : PcmDecoder by SkippingTempo(source, rate) {
                    override val pitchSemitones = steps
                }
            },
        )
    })
/**
 * PLAN.md Task 2.12, test only: a tempo stage without native SoundTouch. Each output frame is the source frame at
 * `n x rate`, so content time advances at [playbackRate] per output frame, as through [TempoDecoder]. Not audio-quality.
 */
internal class SkippingTempo(private val source: PcmDecoder, override val playbackRate: Float) : PcmDecoder by source {
    private val input = FloatArray(8192 * 2)
    override fun read(target: FloatArray, frames: Int): Int {
        val wanted = kotlin.math.round(frames * playbackRate).toInt().coerceIn(1, 8192)
        val got = source.read(input, wanted)
        if (got <= 0) return got
        val out = if (got == wanted) frames else (got / playbackRate).toInt().coerceIn(1, frames)
        for (i in 0 until out) { val from = minOf((i * playbackRate).toInt(), got - 1); target[i * 2] = input[from * 2]; target[i * 2 + 1] = input[from * 2 + 1] }
        return out
    }
}

/** Network journeys have their own explicitly invoked probe; ordinary host tests resolve only local documents. */
internal val LocalOnlyTestLyricsLookup=LyricsLookup{song,repository,_->repository.load(song)}
