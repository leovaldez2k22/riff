package com.musicglass.desktop

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.win32.StdCallLibrary
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reading idle diagnostics must not initialize the native decoder/output backend. */
internal object NativeAudioState { @Volatile var loaded=false;internal set }

/** All decoder work runs on worker threads. WASAPI never calls into the JVM. */
internal object NativeAudio {
    private interface Loader : StdCallLibrary { fun AddDllDirectory(path: WString): Pointer? }
    init {
        val directory = File(checkNotNull(System.getProperty("riff.native.dir")) { "Native audio directory is not configured" }).canonicalFile
        check(directory.isDirectory) { "Native audio directory is missing" }
        if (DesktopOs.isWindows) {
            val cookie = Native.load("kernel32", Loader::class.java).AddDllDirectory(WString(directory.path))
            check(cookie != null) { "Could not configure native dependency search" }
            // Explicit absolute loads keep dependency selection independent of PATH/current directory.
            listOf("avutil-60.dll", "swresample-6.dll", "avcodec-62.dll", "avformat-62.dll", "riff_audio.dll").forEach {
                System.load(File(directory, it).absolutePath)
            }
        } else {
            val lib = File(directory, "libriff_audio.so")
            check(lib.isFile) { "Linux native audio library is missing: ${lib.absolutePath}" }
            System.load(lib.absolutePath)
        }
        NativeAudioState.loaded=true
    }
    external fun tempoOpen(speed:Float,pitchSemitones:Int=0):Long
    external fun tempoPut(handle:Long,buffer:ByteBuffer,frames:Int)
    external fun tempoRead(handle:Long,buffer:ByteBuffer,frames:Int):Int
    external fun tempoFlush(handle:Long)
    external fun tempoClear(handle:Long)
    external fun tempoClose(handle:Long)
    external fun tempoHandleCount():Int
    external fun tempoVersion():String
    external fun audioThreadEnter():Long
    external fun audioThreadLeave(handle:Long)
    external fun audioThreadRegistrationCount():Int
    external fun version(): String
    external fun exportAac(source:String,target:String,progress:M4aProgress)
    external fun exportConvertAac(source:String,target:String,progress:M4aProgress)
    external fun decoderOpen(path: String, sampleRate: Int, channels: Int): Long
    external fun decoderOpenReader(reader: CachedByteSource, sampleRate: Int, channels: Int): Long
    external fun decoderCodecName(handle: Long): String
    external fun decoderProfile(handle:Long):String
    external fun decoderSourceRate(handle:Long):Int
    external fun decoderSourceChannels(handle:Long):Int
    external fun handleCounts():LongArray
    external fun processHandleCount():Int
    external fun decoderArtwork(handle:Long):ByteArray?
    external fun decoderTags(handle: Long): Array<String?>
    external fun decoderDuration(handle: Long): Long
    external fun decoderRead(handle: Long, buffer: ByteBuffer, frames: Int): Int
    external fun decoderRewind(handle: Long): Boolean
    external fun decoderIndexedSeek(handle: Long, frame: Long): Long
    external fun decoderClose(handle: Long)
    external fun captureLoopback(buffer: ByteBuffer, milliseconds: Int): Long
    external fun routeWatchContractProbe():LongArray
    external fun routeWatchOpen(endpointId:String?):Long
    external fun routeWatchPoll(handle:Long):Array<String>
    external fun routeWatchClose(handle:Long)
    external fun sinkOpen(endpointId:String?):Long
    external fun endpointList():Array<String>
    fun listEndpoints():List<AudioEndpoint> = decodeEndpointList(endpointList().toList())
    external fun sinkWrite(handle: Long, buffer: ByteBuffer, frames: Int): Int
    external fun sinkPlaying(handle: Long, playing: Boolean)
    external fun sinkReset(handle: Long)
    external fun sinkPosition(handle: Long): Long
    external fun sinkUnderruns(handle: Long): Long
    external fun sinkTelemetry(handle:Long):LongArray
    external fun sinkClose(handle: Long)
}

/**
 * One native endpoint row is `id`, friendly name, the default flag, and `PKEY_AudioEndpoint_FormFactor` as decimal
 * text (Windows' `EndpointFormFactor`; 10 is `UnknownFormFactor` when Windows cannot report it). Keeping the form
 * factor in the same enumeration as the identity stops a hot-plug from pairing a name with another device's shape.
 */
internal fun decodeEndpointList(values:List<String>):List<AudioEndpoint> {
    require(values.size%4==0 && values.size<=512){"Invalid endpoint list"}
    return checkedAudioEndpoints(values.chunked(4).map{
        val formFactor=requireNotNull(it[3].toIntOrNull()){"Invalid endpoint form factor"}
        require(formFactor in 0..ENDPOINT_FORM_FACTOR_MAX){"Invalid endpoint form factor"}
        AudioEndpoint(it[0],it[1],when(it[2]){"1"->true;"0"->false;else->error("Invalid endpoint default flag")},formFactor)
    })
}

/**
 * AUDIO-19: a linear seek begins by reopening the source. If that fails, the old decoder is already consumed, so the
 * seek must fail instead of decoding un-rewound frames. The native call returns false when no replacement opened and
 * throws [java.io.IOException] for the same failure; both paths fail here.
 */
internal fun requireRewound(rewind:() -> Boolean) {
    if(!rewind()) throw java.io.IOException("Audio source could not be rewound for the seek")
}

internal interface PcmDecoder : AutoCloseable {
    val durationMs: Long
    val tags: List<String?> get() = emptyList()
    val codecName: String get() = "unknown"
    val sourceKind:String get()="unknown"
    /** How the last seek was done, for diagnostics: "indexed", or "rewind-decode" with the reason. */
    val seekPath:String get()="none"
    val loudnessDb:Double? get()=null
    val analysisFile:File? get()=null
    fun retainAnalysisInput():com.musicglass.desktop.automix.AnalysisFileLease?=analysisFile?.let{com.musicglass.desktop.automix.AnalysisFileLease.borrowed(it)}
    fun cachedEncodedSnapshot(destination:File):Boolean=false
    fun cachedTailSnapshot():CachedTailByteSource?=null
    fun cachedHeadSnapshot():CachedTailByteSource?=null
    /** Bytes fetched ahead of the read position, for the seek bar's loaded layer; null when unknown. */
    fun loadedThroughByte():Long?=null
    /** The whole representation's byte length when it is known. */
    fun byteLength():Long?=null
    val trackNumber:Int? get()=null
    /** 0 when the file names no disc; null when the reader cannot tell. */
    val discNumber:Int? get()=null
    val sourceChannelCount:Int get()=2
    /** The source's own sample rate before decoding to 48 kHz, or 0 when unknown (the player's format line). */
    val sourceSampleRate:Int get()=0
    val playbackRate:Float get()=1f
    val pitchSemitones:Int get()=0
    val artworkBytes:ByteArray? get()=null
    fun read(target: FloatArray, frames: Int): Int
    fun seek(frame: Long): Long
}
internal fun interface PcmDecoderFactory { fun open(source: String): PcmDecoder }
internal interface PcmOutput : AutoCloseable {
    val sampleRate: Int
    val channels: Int
    fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int
    fun setPlaying(playing: Boolean)
    fun reset()
    fun presentedFrames(): Long
    fun underrunFrames(): Long = 0
    fun schedulingTelemetry():LongArray=LongArray(5)
    fun acquireProducerScheduling():AutoCloseable=AutoCloseable{}
    val producerSchedulingActive:Boolean get()=false
}

/** The fifth tag ("2" or "2/3"). A riff_audio.dll from before 23 December 2026 gives four, which says nothing about discs. */
internal fun discNumber(tags:List<String?>):Int? =
    if(tags.size<5)null else tags[4]?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf{it in 1..com.musicglass.data.MOST_DISCS}?:0

internal class FfmpegPcmDecoder(source: String?, private val byteSource: CachedByteSource? = null) : PcmDecoder {
    constructor(source: CachedByteSource) : this(null, source)
    private val sourceFile=source?.let{if(it.startsWith("file:"))File(java.net.URI(it))else File(it)}
    private var handle: Long
    private val buffer = ByteBuffer.allocateDirect(4096 * 8).order(ByteOrder.nativeOrder())
    init {
        handle = if (byteSource != null) {
            try { NativeAudio.decoderOpenReader(byteSource, 48000, 2) } catch(t:Exception) { byteSource.close();throw t }
        } else {
            val name=checkNotNull(source)
            val file = if (name.startsWith("file:")) File(java.net.URI(name)) else File(name)
            require(file.isFile) { "Audio source is not a readable local/cache file" }
            try {NativeAudio.decoderOpen(file.canonicalPath, 48000, 2)} catch(error:java.io.IOException){throw UnsupportedContainerException(error)}
        }
    }
    override val analysisFile:File? get()=sourceFile
    override fun cachedEncodedSnapshot(destination:File)=byteSource?.cachedEncodedSnapshot(destination)==true
    override fun cachedTailSnapshot()=byteSource?.cachedTailSnapshot()
    override fun cachedHeadSnapshot()=byteSource?.cachedHeadSnapshot()
    override fun loadedThroughByte()=byteSource?.loadedThroughByte()
    override fun byteLength()=byteSource?.byteLength()
    override val sourceChannelCount:Int get()=sourceChannels
    override val sourceSampleRate:Int get()=sourceRate
    // Owner's bug round, 10 December 2026: a station's live reader reports "live", so the mixer's live rules (no seek,
    // no crossfade, no pitch, no Sing, go-live) apply; it used to report "network" and none of them did.
    override val sourceKind:String get()=when(byteSource){null->"local";is LiveHlsByteSource,is StationByteSource->"live";else->"network"}
    override val loudnessDb:Double?=if(byteSource!=null)validLoudnessDb(byteSource.loudnessDb)else source?.let{DesktopLoudnessReceipt.read(File(if(it.startsWith("file:"))java.net.URI(it).path else it))}
    override val artworkBytes:ByteArray? get()=NativeAudio.decoderArtwork(handle)
    override val codecName=NativeAudio.decoderCodecName(handle)
    val profile=NativeAudio.decoderProfile(handle)
    val sourceRate get()=NativeAudio.decoderSourceRate(handle)
    val sourceChannels get()=NativeAudio.decoderSourceChannels(handle)
    override val tags = NativeAudio.decoderTags(handle).toList()
    override val trackNumber=tags.getOrNull(3)?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf{it in 1..1000000}
    override val discNumber=discNumber(tags)
    override val durationMs = NativeAudio.decoderDuration(handle).takeIf { it > 0 } ?: byteSource?.durationMs ?: 0
    @Synchronized override fun read(target: FloatArray, frames: Int): Int {
        check(handle != 0L) { "Decoder closed" }
        require(frames in 0..4096 && target.size >= frames * 2)
        val count = decodeFrames{NativeAudio.decoderRead(handle, buffer, frames)}
        buffer.asFloatBuffer().get(target, 0, count * 2)
        return count
    }
    /** Which path the last [seek] took, for diagnostics and the seek timing probe. */
    @Volatile var lastSeekPath: String = "none"; private set
    override val seekPath: String get() = lastSeekPath
    /**
     * Remote streams seek through the container's index (PLAN 2.15): the demuxer jumps to the cue before the target and
     * only the last few seconds are fetched and decoded. Local files, targets near the start, and streams the index
     * cannot serve (SABR, whose length is unknown until it finishes, or a file without cues) rewind and decode forward.
     */
    @Synchronized override fun seek(frame: Long): Long {
        require(frame >= 0)
        if (byteSource == null) return seekLinear(frame).also { lastSeekPath = "rewind-decode: local file" }
        if (frame < INDEXED_SEEK_MIN_FRAME) return seekLinear(frame).also { lastSeekPath = "rewind-decode: near the start" }
        var result = indexedSeek(frame)
        if (result == -8L) { requireRewound { NativeAudio.decoderRewind(handle) }; result = indexedSeek(frame) }
        if (result >= 0) { lastSeekPath = "indexed"; return result }
        val reason = when (result) {
            -2L -> "stream length unknown, not seekable"
            -3L -> "no cues or index in the container"
            -4L -> "demuxer seek failed"
            -5L -> "stream ended after the index seek"
            -6L -> "no timestamps"
            -7L -> "index seek landed after the target"
            else -> "index seek failed"
        }
        return seekLinear(frame).also { lastSeekPath = "rewind-decode: $reason" }
    }
    private fun indexedSeek(frame: Long): Long = try { NativeAudio.decoderIndexedSeek(handle, frame) } catch (error: java.io.IOException) {
        if (Thread.currentThread().isInterrupted) throw error
        -1L
    }
    /** Reopen the source and decode forward, discarding everything before [frame]. Exact for every source, but slow on a cold remote stream. */
    @Synchronized fun seekLinear(frame: Long): Long {
        require(frame >= 0)
        lastSeekPath = "rewind-decode"
        requireRewound { NativeAudio.decoderRewind(handle) }
        var remaining = frame
        val discarded = FloatArray(4096 * 2)
        while (remaining > 0) {
            if (Thread.currentThread().isInterrupted) throw InterruptedException("Seek cancelled")
            val count = read(discarded, minOf(remaining, 4096).toInt())
            if (count == 0) break
            remaining -= count
        }
        return frame-remaining
    }
    @Synchronized override fun close() { if (handle != 0L) { NativeAudio.decoderClose(handle); handle = 0; byteSource?.close() } }
    private companion object { const val INDEXED_SEEK_MIN_FRAME = 5L * 48_000 }
}

internal class WasapiPcmOutput(endpointId:String?=null) : PcmOutput {
    @Volatile override var producerSchedulingActive=false;private set
    override fun acquireProducerScheduling():AutoCloseable {
        check(!producerSchedulingActive){"Audio producer already registered"}
        val owner=Thread.currentThread()
        val registration=try{NativeAudio.audioThreadEnter()}catch(error:java.io.IOException){throw AudioSchedulingUnavailableException(error)}
        producerSchedulingActive=true
        var closed=false
        return AutoCloseable{
            check(Thread.currentThread()===owner){"Audio scheduling must close on its owning thread"}
            if(!closed){NativeAudio.audioThreadLeave(registration);closed=true;producerSchedulingActive=false}
        }
    }
    override val sampleRate = 48000
    override val channels = 2
    private var handle = endpointOperation{NativeAudio.sinkOpen(checkedOutputDeviceId(endpointId))}
    private val buffer = ByteBuffer.allocateDirect(4096 * 8).order(ByteOrder.nativeOrder())
    override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int {
        check(handle != 0L)
        require(frames in 0..4096 && offsetFrames >= 0 && (offsetFrames + frames) * 2 <= samples.size)
        buffer.asFloatBuffer().put(samples, offsetFrames * 2, frames * 2)
        return endpointOperation{NativeAudio.sinkWrite(handle, buffer, frames)}
    }
    override fun setPlaying(playing: Boolean) = endpointOperation{NativeAudio.sinkPlaying(handle, playing)}
    override fun reset() = endpointOperation{NativeAudio.sinkReset(handle)}
    override fun presentedFrames(): Long = endpointOperation{NativeAudio.sinkPosition(handle)}
    override fun underrunFrames(): Long = NativeAudio.sinkUnderruns(handle)
    override fun schedulingTelemetry()=NativeAudio.sinkTelemetry(handle)
    override fun close() {
        val closing=handle
        if(closing!=0L){
            // The native close is bounded and reports a wedged render thread as IOException (AUDIO_DEVICE_LOST).
            // Clear the handle first so a retry cannot double-close it.
            handle=0
            endpointOperation{NativeAudio.sinkClose(closing)}
        }
    }
}
