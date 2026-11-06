package com.musicglass.desktop

/**
 * Milestone 3: Typed IPC Command and Event Protocol between persistent Desktop Host and Audio Engine.
 * Conforms to Section 4.4 of Riff Windows desktop architecture.
 */

internal object AudioProtocol {
    const val MAJOR_VERSION = 2
    const val MINOR_VERSION = 10
    const val BUILD_ID = "riff-audio/2.10"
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
    val transitionHints: com.musicglass.desktop.automix.TransitionHints = com.musicglass.desktop.automix.TransitionHints()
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
        val repeatMode: RepeatMode = RepeatMode.Off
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

    data class SetPlaybackRate(
        override val requestId: Long,
        val rate: Float // 0.5f .. 2.0f
    ) : AudioCommand

    data class SetDSPConfig(
        override val requestId: Long,
        val equalizerEnabled: Boolean,
        val eqBandsDb: FloatArray,
        val volumeBoostGain: Float, // 1.0f .. 3.0f
        val normalizeTrim: Float,   // <= 1.0f
        val bassCutDb: Float = 0f
    ) : AudioCommand {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SetDSPConfig) return false
            return requestId == other.requestId &&
                   equalizerEnabled == other.equalizerEnabled &&
                   eqBandsDb.contentEquals(other.eqBandsDb) &&
                   volumeBoostGain == other.volumeBoostGain &&
                   normalizeTrim == other.normalizeTrim &&
                   bassCutDb == other.bassCutDb
        }
        override fun hashCode(): Int = requestId.hashCode()
    }

    data class PrepareSource(
        override val requestId: Long,
        val trackId: String,
        val streamUrl: String,
        val expiryEpochMs: Long,
        val playbackRate:Float=1f,
        val transitionHints:com.musicglass.desktop.automix.TransitionHints=com.musicglass.desktop.automix.TransitionHints()
    ) : AudioCommand

    data class CancelPendingOperation(override val requestId:Long):AudioCommand
    data class QueryDiagnostics(override val requestId:Long):AudioCommand
    data class SetSleepTimer(override val requestId:Long,val plan:SleepPlan):AudioCommand
    data class SetCanonicalDSP(override val requestId:Long,val equalizer:EqualizerConfig,val boost:Float=1f,val trim:Float=1f,val normalize:Boolean=false):AudioCommand
    data class ProbeMedia(override val requestId:Long,val source:String):AudioCommand
    data class Shutdown(override val requestId: Long) : AudioCommand

    // Protocol 2.8 (PLAN.md Task 2.3): incremental queue commands. Defined on the wire only; the engine applies them
    // from Tasks 2.4 (repeat, crossfade), 2.5 (patch) and 2.8 (select). Until then the runtime rejects them.
    /** The queue around the playing entry changed. [revision] orders patches; older ones are ignored. */
    data class PatchQueue(override val requestId: Long, val revision: Long, val entryIds: List<String>, val currentEntryId: String) : AudioCommand
    /** Play [entryId] from [positionMs]: Next, Previous or a pick. */
    data class SelectEntry(override val requestId: Long, val revision: Long, val entryId: String, val positionMs: Long = 0) : AudioCommand
    data class SetRepeatMode(override val requestId: Long, val mode: RepeatMode) : AudioCommand
    data class SetCrossfade(override val requestId: Long, val enabled: Boolean, val durationMs: Int = 2000) : AudioCommand

    // Protocol 2.9 (PLAN.md Task 2.10): lazy sources. The host sends a few at a time; the engine asks for the rest.
    /** Several entries' sources in one message. */
    data class PrepareSources(override val requestId: Long, val sources: List<PreparedSource>) : AudioCommand

    // Protocol 2.10 (PLAN.md Task 2.12): a new speed for one entry, applied without a reload.
    /** [rate] in 0.05 steps from 0.5 to 2. The current entry switches with a 20 ms crossfade; the next one reopens. */
    data class SetEntryRate(override val requestId: Long, val entryId: String, val rate: Float) : AudioCommand
}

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
        is AudioCommand.SetCrossfade -> require(command.durationMs in 1000..12000) { "Invalid crossfade duration" }
        is AudioCommand.SetEntryRate -> { entryId(command.entryId); checkedPlaybackRate(command.rate) }
        is AudioCommand.PrepareSources -> {
            require(command.sources.size in 1..AudioProtocol.MAX_PREPARED_SOURCES) { "Invalid source batch size" }
            command.sources.forEach { entryId(it.entryId); require(it.streamUrl.isNotBlank()) { "Invalid source" } }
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
    val details: String? = null
)

/** Events emitted by the Audio Engine to the Desktop Host. */
internal sealed interface AudioEvent {
    val sequenceNumber: Long
    val timelineEpoch: Long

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
        val queueRevision: Long = 0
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
        val bufferedPositionMs: Long
    ) : AudioEvent

    data class FeatureSpectrumFrame(
        override val sequenceNumber: Long,
        override val timelineEpoch: Long,
        val sampleTimestampNanos: Long,
        val bins: ShortArray, // 256 uint16 FFT magnitude bins
        val peakRms: Float
    ) : AudioEvent {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is FeatureSpectrumFrame) return false
            return sequenceNumber == other.sequenceNumber &&
                   sampleTimestampNanos == other.sampleTimestampNanos &&
                   bins.contentEquals(other.bins) &&
                   peakRms == other.peakRms
        }
        override fun hashCode(): Int = sequenceNumber.hashCode()
    }

    data class Fault(
        override val sequenceNumber: Long,
        override val timelineEpoch: Long,
        val errorCode: String,
        val message: String,
        val isRecoverable: Boolean
    ) : AudioEvent

    /** Protocol 2.9 (PLAN.md Task 2.10): the engine needs [entryId]'s source and buffers until it arrives. Reliable. */
    data class NeedSource(
        override val sequenceNumber: Long,
        override val timelineEpoch: Long,
        val entryId: String
    ) : AudioEvent
}
