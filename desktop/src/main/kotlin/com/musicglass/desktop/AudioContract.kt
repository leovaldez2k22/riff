package com.musicglass.desktop

/**
 * Typed IPC Command and Event Protocol between persistent Desktop Host and Audio Engine.
 */

internal object AudioProtocol {
    const val MAJOR_VERSION = 2
    /**
     * 2.11 (PLAN.md Task 3.9) removed SetPlaybackRate, SetDSPConfig and FeatureSpectrumFrame, which nothing sent or read.
     * 2.26 (T9.1, AUDIO-13): `SetCanonicalDSP` carries Night mode, Vocal clarity, Spatial audio, headphone state and
     * Sing stems, and `SeekToLive` exists for the live-edge jump. Both sides must run 2.26: the DSP frame grew.
     * 2.27 (owner, 12 December 2026): `LookAhead`, the start-up look-up of the restored song.
     */
    const val MINOR_VERSION = 27
    const val BUILD_ID = "riff-audio/2.27"
    /** Wire bounds for queue entry ids (PLAN.md Task 2.3). Host entry ids are UUIDs, 36 bytes. */
    const val MAX_QUEUE_ENTRIES = 5000
    const val MAX_ENTRY_ID_BYTES = 256
    /** PLAN.md Task 2.10: a load prepares the current entry and the next ones up to this many sources in all. */
    const val PREPARE_WINDOW = 3
    /** Wire bound for one `PrepareSources` batch. */
    const val MAX_PREPARED_SOURCES = 64
}

/** One entry's source, as `PrepareSource` carries it (PLAN.md Task 2.10 batches them in `PrepareSources`). */
internal data class PreparedSource(
    val entryId: String,
    val streamUrl: String,
    val expiryEpochMs: Long = 0,
    val playbackRate: Float = 1f,
    val transitionHints: com.musicglass.desktop.automix.TransitionHints = com.musicglass.desktop.automix.TransitionHints(),
    val pitchSemitones:Int=0,
    val singReference:String?=null
)

/** Envelope for commands sent from Desktop Host to the Audio Engine. */
internal sealed interface AudioCommand {
    val requestId: Long

    data class Handshake(
        override val requestId: Long,
        val clientBuild: String,
        val processNonce: Long
    ) : AudioCommand

    data class LoadQueue(
        override val requestId: Long,
        val trackIds: List<String>,
        val startIndex: Int = 0,
        val startPositionMs: Long = 0L,
        val secondaryPositionMs: Long = 0L,
        val crossfadeEnabled: Boolean = false,
        val repeatMode: RepeatMode = RepeatMode.Off,
        val incomingPresented: Boolean = false
    ) : AudioCommand

    data class SetPlaying(
        override val requestId: Long,
        val isPlaying: Boolean
    ) : AudioCommand

    data class Seek(
        override val requestId: Long,
        val positionMs: Long,
        val timelineEpoch: Long
    ) : AudioCommand

    data class SetVolume(
        override val requestId: Long,
        val volume: Float // 0.0f .. 1.0f
    ) : AudioCommand

    data class PrepareSource(
        override val requestId: Long,
        val trackId: String,
        val streamUrl: String,
        val expiryEpochMs: Long,
        val playbackRate:Float=1f,
        val transitionHints:com.musicglass.desktop.automix.TransitionHints=com.musicglass.desktop.automix.TransitionHints(),
        val pitchSemitones:Int=0,
        val singReference:String?=null
    ) : AudioCommand

    /** Private-pipe-only credential frame. Never part of durable playback state. */
    class MusicSessionUpdate(override val requestId:Long,val sequence:Long,val session:MusicSession?):AudioCommand { init{require(sequence>0)};override fun toString()="MusicSessionUpdate([redacted])" }

    data class CancelPendingOperation(override val requestId:Long):AudioCommand
    /**
     * Owner, 12 December 2026 ("starting a song for the first time ... is pretty poor"): look up a song's stream ahead
     * of a play, as the mixer does for the next song. The host sends it once after start-up for the song it restored,
     * so the first press on play finds the address (and YouTube's player script) ready. Never plays or loads anything.
     */
    data class LookAhead(override val requestId:Long,val source:String):AudioCommand { init { checkedLookAheadSource(source) } }
    data class QueryDiagnostics(override val requestId:Long):AudioCommand
    data class SetSleepTimer(override val requestId:Long,val plan:SleepPlan):AudioCommand
    /**
     * Protocol 2.26 (T9.1, AUDIO-13): the output stage's full state in one command, so the worker's Float32 thread
     * runs Night mode, Vocal clarity and Spatial audio from what the person actually chose. The Riff+ fields are
     * defaulted so every pre-2.26 caller still compiles and still means "off".
     */
    data class SetCanonicalDSP(
        override val requestId:Long,
        val equalizer:EqualizerConfig,
        val boost:Float=1f,
        val trim:Float=1f,
        val normalize:Boolean=false,
        val nightMode:String="off",
        val vocalClarity:String="off",
        val spatialAudioEnabled:Boolean=false,
        val headphonesActive:Boolean=false,
        val singStemsActive:Boolean=false
    ):AudioCommand {
        init { checkedNightModeKey(nightMode);checkedVocalClarityKey(vocalClarity) }
    }
    /**
     * Protocol 2.26 (T9.1/T9.6): jump a live stream back to its edge. A source with no live edge answers cleanly
     * without changing anything; a live edge is owned by the producer, so the runtime only reports what it knows.
     */
    data class SeekToLive(override val requestId:Long):AudioCommand
    data class ProbeMedia(override val requestId:Long,val source:String):AudioCommand
    data class Shutdown(override val requestId: Long) : AudioCommand

    // Protocol 2.8 (PLAN.md Task 2.3): incremental queue commands. Defined on the wire only; the engine applies them
    // from Tasks 2.4 (repeat, crossfade), 2.5 (patch) and 2.8 (select). Until then the runtime rejects them.
    /** The queue around the playing entry changed. [revision] orders patches; older ones are ignored. */
    data class PatchQueue(override val requestId: Long, val revision: Long, val entryIds: List<String>, val currentEntryId: String) : AudioCommand
    /** Play [entryId] from [positionMs]: Next, Previous or a pick. */
    data class SelectEntry(override val requestId: Long, val revision: Long, val entryId: String, val positionMs: Long = 0) : AudioCommand
    data class SetRepeatMode(override val requestId: Long, val mode: RepeatMode) : AudioCommand
    /** 2.12: atomically configure the transition choice, length and enabled state without loading a queue. */
    data class SetBlend(override val requestId:Long,val mode:com.musicglass.desktop.automix.BlendMode,val durationMs:Int,val enabled:Boolean=true):AudioCommand
    data class ListOutputDevices(override val requestId:Long):AudioCommand
    data class SetSing(override val requestId:Long,val generation:Long,val enabled:Boolean):AudioCommand
    data class AcquireSingSource(override val requestId:Long,val entryId:String,val transfer:String):AudioCommand
    data class SetVisualizer(override val requestId:Long,val generation:Long,val enabled:Boolean):AudioCommand
    data class WatchOutput(override val requestId:Long,val generation:Long,val enabled:Boolean):AudioCommand
    data class SetOutputDevice(override val requestId:Long,val endpointId:String?):AudioCommand
    data class SetStreamingPolicy(override val requestId:Long,val policy:DesktopStreamingPolicy):AudioCommand
    data class SetSkipAllSilence(override val requestId:Long,val enabled:Boolean):AudioCommand
    data class SetSkipEndSilence(override val requestId:Long,val enabled:Boolean):AudioCommand
    data class SetCrossfade(override val requestId: Long, val enabled: Boolean, val durationMs: Int = 2000) : AudioCommand

    // Protocol 2.9 (PLAN.md Task 2.10): lazy sources. The host sends a few at a time; the engine asks for the rest.
    /** Several entries' sources in one message. */
    data class PrepareSources(override val requestId: Long, val sources: List<PreparedSource>) : AudioCommand

    // Protocol 2.10 (PLAN.md Task 2.12): a new speed for one entry, applied without a reload.
    /** [rate] in 0.05 steps from 0.5 to 2. The current entry switches with a 20 ms crossfade; the next one reopens. */
    data class SetEntryRate(override val requestId: Long, val entryId: String, val rate: Float, val pitchSemitones:Int=0) : AudioCommand
}

/** The Night mode preset keys a 2.26 DSP frame may carry; anything else is a corrupt frame, not a silent "off". */
internal fun checkedNightModeKey(key:String):String=
    com.musicglass.desktop.audio.NightModePreset.entries.firstOrNull{it.key==key}?.key
        ?:throw IllegalArgumentException("Invalid night mode")
/** The Vocal clarity level keys a 2.26 DSP frame may carry. */
internal fun checkedVocalClarityKey(key:String):String=
    com.musicglass.desktop.audio.VocalClarityLevel.entries.firstOrNull{it.key==key}?.key
        ?:throw IllegalArgumentException("Invalid vocal clarity level")

/** Bounds shared by the encoder and the decoder, so an out-of-range 2.8 command can be neither sent nor accepted. */
internal fun checkedQueueCommand(command: AudioCommand): AudioCommand {
    fun entryId(id: String) = require(id.isNotBlank() && id.toByteArray(Charsets.UTF_8).size <= AudioProtocol.MAX_ENTRY_ID_BYTES) { "Invalid queue entry id" }
    when (command) {
        is AudioCommand.PatchQueue -> {
            require(command.revision >= 0) { "Invalid queue revision" }
            require(command.entryIds.size in 1..AudioProtocol.MAX_QUEUE_ENTRIES) { "Invalid queue size" }
            command.entryIds.forEach(::entryId)
            require(command.entryIds.toSet().size == command.entryIds.size) { "Duplicate queue entry id" }
            require(command.currentEntryId in command.entryIds) { "Current entry is not in the queue" }
        }
        is AudioCommand.SelectEntry -> {
            require(command.revision >= 0) { "Invalid queue revision" }
            entryId(command.entryId)
            require(command.positionMs in 0..86_400_000) { "Invalid position" }
        }
        is AudioCommand.SetBlend -> require(command.durationMs in 1000..12000) { "Invalid blend duration" }
        is AudioCommand.SetCrossfade -> require(command.durationMs in 1000..12000) { "Invalid crossfade duration" }
        is AudioCommand.SetEntryRate -> { entryId(command.entryId); checkedPlaybackRate(command.rate);checkedPitchSteps(command.pitchSemitones) }
        is AudioCommand.PrepareSources -> {
            require(command.sources.size in 1..AudioProtocol.MAX_PREPARED_SOURCES) { "Invalid source batch size" }
            command.sources.forEach { checkedSingReference(it.singReference);entryId(it.entryId); require(it.streamUrl.isNotBlank()) { "Invalid source" };checkedPitchSteps(it.pitchSemitones) }
            require(command.sources.map { it.entryId }.toSet().size == command.sources.size) { "Duplicate source entry id" }
        }
        else -> {}
    }
    return command
}

/** Acknowledgement result for commands. */
internal data class AudioResult(
    val requestId: Long,
    val success: Boolean,
    val appliedStateRevision: Long,
    val error: String? = null,
    val details: String? = null,
    /** The bridge connection the command ran on (-1 when unknown); stamped by the bridge, never sent over the wire. */
    val connection: Long = -1
)

/** Hardware-presented ownership, separate from the decoder that still owns an outgoing tail. */
internal data class AudioPresentation(val entryId:String,val positionMs:Long,val playbackRate:Float,val cycle:Long,val startedAtFrame:Long,val secondary:Boolean=false)
internal data class AudibleEntry(val entryId:String,val positionMs:Long,val playbackRate:Float,val cycle:Long)
internal fun checkedPresentation(value:AudioPresentation):AudioPresentation {
    require(value.entryId.isNotBlank()&&value.entryId.toByteArray(Charsets.UTF_8).size<=AudioProtocol.MAX_ENTRY_ID_BYTES)
    require(value.positionMs in 0..86_400_000&&value.cycle>=0&&value.startedAtFrame>=0)
    checkedPlaybackRate(value.playbackRate)
    return value
}
internal fun checkedAudibleEntries(values:List<AudibleEntry>):List<AudibleEntry> {
    require(values.size<=2&&values.map{it.entryId to it.cycle}.distinct().size==values.size)
    values.forEach{checkedPresentation(AudioPresentation(it.entryId,it.positionMs,it.playbackRate,it.cycle,0))}
    return values
}

/** Events emitted by the Audio Engine to the Desktop Host. */
internal sealed interface AudioEvent {
    val sequenceNumber: Long
    val timelineEpoch: Long

    data class VisualizerFrame(override val sequenceNumber:Long,override val timelineEpoch:Long,val generation:Long,val levels:List<Float>):AudioEvent
    data class OutputRoute(override val sequenceNumber:Long,override val timelineEpoch:Long,val generation:Long,val endpointId:String,val available:Boolean,val muted:Boolean,val volume:Float,val interrupted:Boolean=false):AudioEvent

    data class PlaybackStateChanged(
        override val sequenceNumber: Long,
        override val timelineEpoch: Long,
        val isPlaying: Boolean,
        val currentTrackId: String?,
        val positionMs: Long
    ) : AudioEvent

    /** Authoritative Clock Anchor emitted at 5Ã¢â‚¬â€œ10 Hz and on discontinuities (seek, pause, device shift). */
    data class ClockAnchor(
        override val sequenceNumber: Long,
        override val timelineEpoch: Long,
        val contentPositionMs: Long,
        val monotonicTimestampNanos: Long,
        val sampleRate: Int,
        val samplesRendered: Long,
        val latencyEstimateMs: Float,
        val playbackRate: Float = 1.0f,
        val currentEntryId: String? = null,
        val secondaryEntryId: String? = null,
        val secondaryPositionMs: Long = 0L,
        val sleep:SleepPlan=SleepPlan(),
        /** The last applied [AudioCommand.PatchQueue] or [AudioCommand.SelectEntry] revision (protocol 2.8). */
        val queueRevision: Long = 0,
        val presentation:AudioPresentation?=null,
        val audibleEntries:List<AudibleEntry> = emptyList(),
        /**
         * Owner, 22 November 2026: the main deck's entry and its length once decoding knows it (0 before). The length
         * used to reach the host only with a whole-queue load, so a song reached later with no stated length showed a
         * seek bar of 0:00 / -0:00 while it played.
         */
        val lengthEntryId:String?=null,
        val lengthMs:Long=0
    ) : AudioEvent

    data class TrackTransition(
        override val sequenceNumber: Long,
        override val timelineEpoch: Long,
        val completedTrackId: String,
        val nextTrackId: String,
        val isGapless: Boolean
    ) : AudioEvent

    data class BufferingState(
        override val sequenceNumber: Long,
        override val timelineEpoch: Long,
        val isBuffering: Boolean,
        /**
         * How far the current entry is loaded, in content time, for the seek bar's loaded layer; [isBuffering] stays
         * whatever it was when this is a periodic loaded-position report. Carried since protocol 2.x without a field
         * change: before R3.17 the worker wrote the play position here. Falls back to the play position when unknown.
         */
        val bufferedPositionMs: Long
    ) : AudioEvent

    class MusicCookiesRotated(
        val accountScope: String,
        val sessionSequence: Long,
        val rotation: MusicCookieRotation
    ) : AudioEvent {
        init {
            require(accountScope.matches(Regex("account_[0-9a-f]{64}")) && sessionSequence > 0)
        }

        override val sequenceNumber get() = sessionSequence
        override val timelineEpoch = 0L
        override fun toString() = "MusicCookiesRotated([redacted])"
    }

    data class Fault(
        override val sequenceNumber: Long,
        override val timelineEpoch: Long,
        val errorCode: String,
        val message: String,
        val isRecoverable: Boolean,
        val accountScope:String?=null,
        val sessionSequence:Long=0
    ) : AudioEvent

    /** Protocol 2.9 (PLAN.md Task 2.10): the engine needs [entryId]'s source and buffers until it arrives. Reliable. */
    data class NeedSource(
        override val sequenceNumber: Long,
        override val timelineEpoch: Long,
        val entryId: String
    ) : AudioEvent
}

internal fun checkedOutputRoute(event:AudioEvent.OutputRoute):AudioEvent.OutputRoute {
    require(event.sequenceNumber>0&&event.timelineEpoch>=0&&event.generation>0)
    require(checkedOutputDeviceId(event.endpointId)!=null)
    require(event.volume.isFinite()&&event.volume in 0f..1f)
    return event
}

/** A look-ahead names a public song (`youtube:<id>`) or an account's song ticket, nothing else. */
internal fun checkedLookAheadSource(source:String):String {
    require(source.length<=LOOK_AHEAD_SOURCE_MAX&&(Regex("youtube:[A-Za-z0-9_-]{11}").matches(source)||accountAudioTicket(source)!=null)){"Invalid look-ahead source"}
    return source
}
private const val LOOK_AHEAD_SOURCE_MAX=200
