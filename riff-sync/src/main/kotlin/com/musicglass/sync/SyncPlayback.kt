package com.musicglass.sync

import java.time.LocalDate
import java.time.temporal.IsoFields

/**
 * One song as it travels in a handoff or a "play on": its YouTube Music video id, and what the other device shows for
 * it until its own lookup answers (owner, 22 November 2026: titles travel, not only ids). Never a stream address: each
 * device fetches its own (plan item 23). Songs only on one device (its files) do not travel.
 */
data class SyncSong(val id: String, val title: String, val artist: String, val artworkUrl: String = "", val durationMs: Long = 0)

/** Wi-Fi sync Phase 3, handoff: the queue with the current song and its position, shuffle and repeat. */
data class HandoffState(val queue: List<SyncSong>, val index: Int, val positionMs: Long,
    val shuffle: Boolean = false, val repeat: Int = REPEAT_OFF, val account: String = "") {
    init { require(index in queue.indices) { "the current song is outside the queue" } }
    val song: SyncSong get() = queue[index]

    fun toMessage() = SyncMessage("handoff", mapOf("queue" to SyncCodec.songs(queue), "index" to index.toString().utf8(),
        "position" to positionMs.toString().utf8(), "shuffle" to shuffle.toString().utf8(), "repeat" to repeat.toString().utf8(), "account" to account.utf8()))

    companion object {
        const val REPEAT_OFF = 0; const val REPEAT_ALL = 1; const val REPEAT_ONE = 2
        fun from(m: SyncMessage) = try {
            HandoffState(SyncCodec.songs(m.bytes("queue")), m.int("index"), m.long("position").coerceAtLeast(0), m.text("shuffle") == "true",
                m.int("repeat").takeIf { it in REPEAT_OFF..REPEAT_ONE } ?: REPEAT_OFF, m.textOrNull("account").orEmpty())
        } catch (e: IllegalArgumentException) { throw SyncFailure.BadMessage(e.message ?: "bad handoff") }
    }
}

/** What one device is playing, for the other's remote screen and its lyrics screen (plan items 26 and 33). */
data class NowPlaying(val songId: String, val title: String, val artist: String, val artworkUrl: String, val positionMs: Long,
    val durationMs: Long, val playing: Boolean, val sentAt: Long,
    val shuffle: Boolean = false, val repeat: Int = HandoffState.REPEAT_OFF, val volume: Float = -1f) {
    /** Where the song is [now], counting the time since it was sent while it plays. */
    fun positionAt(now: Long) = if (playing) (positionMs + (now - sentAt).coerceAtLeast(0)).coerceAtMost(durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE) else positionMs

    /**
     * Where the song is at receiver monotonic time [nowNanos], anchored to when this snapshot arrived
     * ([receivedAtNanos]). Avoids comparing sender and receiver wall clocks so cross-device clock skew
     * never shifts lyrics or progress bars. Falls back to [positionAt] only if [receivedAtNanos] <= 0.
     */
    fun positionAtNanos(receivedAtNanos: Long, nowNanos: Long, wallNowMs: Long = System.currentTimeMillis()): Long {
        if (!playing) return positionMs.coerceAtLeast(0L)
        if (receivedAtNanos <= 0L) return positionAt(wallNowMs)
        val elapsedMs = (nowNanos - receivedAtNanos).coerceAtLeast(0L) / 1_000_000L
        val raw = (positionMs + elapsedMs).coerceAtLeast(0L)
        return if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
    }

    fun toMessage() = SyncMessage.of("now_playing", "song" to songId, "title" to title, "artist" to artist, "artwork" to artworkUrl,
        "position" to positionMs, "duration" to durationMs, "playing" to playing, "at" to sentAt,
        "shuffle" to shuffle, "repeat" to repeat, "volume" to volume.toString())

    companion object {
        fun from(m: SyncMessage) = NowPlaying(m.text("song"), m.text("title"), m.text("artist"), m.textOrNull("artwork").orEmpty(),
            m.long("position"), m.long("duration"), m.text("playing") == "true", m.long("at"),
            m.textOrNull("shuffle") == "true",
            m.textOrNull("repeat")?.toIntOrNull()?.takeIf { it in HandoffState.REPEAT_OFF..HandoffState.REPEAT_ONE }
                ?: HandoffState.REPEAT_OFF,
            m.textOrNull("volume")?.toFloatOrNull()?.takeIf { it in 0f..1f } ?: -1f)
    }
}

/** Remote control, both ways (plan items 25, 27, 30, 31 and 32). */
sealed class RemoteCommand(val name: String, private val messageType: String = "remote") {
    object RequestHandoff : RemoteCommand("request_handoff", "remote_output")
    data class SetVolume(val volume: Float) : RemoteCommand("set_volume", "remote_output") {
        init { require(volume in 0f..1f) }
    }
    object ToggleShuffle : RemoteCommand("toggle_shuffle", "remote_output")
    object CycleRepeat : RemoteCommand("cycle_repeat", "remote_output")
    /** Opens live synced lyrics for the sender's current song on the receiver without pausing or transferring control. */
    object ProjectLyrics : RemoteCommand("project_lyrics", "project_lyrics")

    object Play : RemoteCommand("play")
    object Pause : RemoteCommand("pause")
    object Next : RemoteCommand("next")
    object Previous : RemoteCommand("previous")
    data class Seek(val positionMs: Long) : RemoteCommand("seek")
    /** "Play on laptop": these songs replace the other device's queue and start. */
    data class PlayOn(val songs: List<SyncSong>) : RemoteCommand("play_on")
    /** "Add to laptop's queue". */
    data class AddToQueue(val songs: List<SyncSong>) : RemoteCommand("add_to_queue")
    /** A sleep timer set on one device for both: [endsAt] in wall-clock milliseconds, 0 cancels it. */
    data class SleepTimer(val endsAt: Long) : RemoteCommand("sleep_timer")
    /** The phone rang: the other device pauses, and resumes after the call when [resumeAfter] is set. */
    data class CallStarted(val resumeAfter: Boolean) : RemoteCommand("call_started")
    object CallEnded : RemoteCommand("call_ended")

    // Older peers ignore unrecognized message types, but reject unknown commands inside the original "remote" type.
    fun toMessage(): SyncMessage = when (this) {
        is SetVolume -> SyncMessage.of(messageType, "do" to name, "volume" to volume.toString())
        is Seek -> SyncMessage.of("remote", "do" to name, "position" to positionMs)
        is PlayOn -> SyncMessage("remote", mapOf("do" to name.utf8(), "songs" to SyncCodec.songs(songs)))
        is AddToQueue -> SyncMessage("remote", mapOf("do" to name.utf8(), "songs" to SyncCodec.songs(songs)))
        is SleepTimer -> SyncMessage.of("remote", "do" to name, "ends" to endsAt)
        is CallStarted -> SyncMessage.of("remote", "do" to name, "resume" to resumeAfter)
        else -> SyncMessage.of(messageType, "do" to name)
    }

    companion object {
        fun from(m: SyncMessage): RemoteCommand = when (val name = m.text("do")) {
            "play" -> Play; "pause" -> Pause; "next" -> Next; "previous" -> Previous; "call_ended" -> CallEnded
            "seek" -> Seek(m.long("position").coerceAtLeast(0))
            "request_handoff" -> RequestHandoff
            "toggle_shuffle" -> ToggleShuffle
            "cycle_repeat" -> CycleRepeat
            "project_lyrics" -> ProjectLyrics
            "set_volume" -> SetVolume(m.text("volume").toFloatOrNull()?.takeIf { it in 0f..1f }
                ?: throw SyncFailure.BadMessage("remote volume outside 0..1"))
            "play_on" -> PlayOn(SyncCodec.songs(m.bytes("songs")).also { if (it.isEmpty()) throw SyncFailure.BadMessage("play_on without songs") })
            "add_to_queue" -> AddToQueue(SyncCodec.songs(m.bytes("songs")))
            "sleep_timer" -> SleepTimer(m.long("ends").coerceAtLeast(0))
            "call_started" -> CallStarted(m.text("resume") == "true")
            else -> throw SyncFailure.BadMessage("unknown remote $name")
        }
    }
}

/**
 * "Copy settings once" (plan item 20): a one-time copy, not sync. The values are each app's own strings for these
 * names; a device ignores a name it does not know.
 */
object CopiedSettings {
    const val EQUALIZER = "equalizer"; const val CROSSFADE = "crossfade"; const val AUTOMIX = "automix"; const val BACKGROUND = "background"
    val names = setOf(EQUALIZER, CROSSFADE, AUTOMIX, BACKGROUND)
    fun toMessage(values: Map<String, String>) = SyncMessage("settings_copy", mapOf("values" to SyncCodec.map(values.filterKeys { it in names })))
    fun from(m: SyncMessage): Map<String, String> = SyncCodec.map(m.bytes("values")).filterKeys { it in names }
}

/**
 * The laptop's dated backups of the phone's data (plan item 19): every day of the last week, then the newest of each
 * ISO week for a month. Returns the days to keep.
 */
fun backupsToKeep(days: Collection<LocalDate>, today: LocalDate): Set<LocalDate> {
    val past = days.filter { !it.isAfter(today) }
    val daily = past.filter { !it.isBefore(today.minusDays(6)) }
    val weekly = past.filter { it.isBefore(today.minusDays(6)) && !it.isBefore(today.minusDays(30)) }
        .groupBy { it.get(IsoFields.WEEK_BASED_YEAR) * 100 + it.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) }.values.map { week -> week.max() }
    return (daily + weekly).toSet()
}

internal fun SyncMessage.long(name: String): Long = text(name).toLongOrNull() ?: throw SyncFailure.BadMessage("$type with a bad $name")

/**
 * Smooths small LAN arrival jitter (< 250 ms) between periodic [NowPlaying] heartbeats by slewing
 * monotonically at ±5% playback rate (0.95x–1.05x), while snapping immediately on seeks, track
 * changes, pause/resume, or jumps >= 250 ms. Keeps nanosecond precision so high-refresh displays
 * (90/120/144 Hz) never accumulate integer-millisecond truncation drift.
 */
class RemotePositionSmoother {
    private var lastSongId: String? = null
    private var lastPlaying = false
    private var lastSeekStamp = 0L
    private var lastNowNanos = 0L
    private var smoothedNanos = 0L

    fun reset() {
        lastSongId = null
        lastPlaying = false
        lastSeekStamp = 0L
        lastNowNanos = 0L
        smoothedNanos = 0L
    }

    fun sampleMs(
        now: NowPlaying,
        receivedAtNanos: Long,
        nowNanos: Long,
        pendingSeekSongId: String? = null,
        pendingSeekPosMs: Long = 0L,
        pendingSeekAtNanos: Long = 0L,
        wallNowMs: Long = System.currentTimeMillis(),
    ): Long {
        val targetNanos = targetPositionNanos(
            now = now,
            receivedAtNanos = receivedAtNanos,
            nowNanos = nowNanos,
            pendingSeekSongId = pendingSeekSongId,
            pendingSeekPosMs = pendingSeekPosMs,
            pendingSeekAtNanos = pendingSeekAtNanos,
            wallNowMs = wallNowMs,
        )
        val seekChanged = pendingSeekAtNanos != lastSeekStamp
        val snap = !now.playing || !lastPlaying || lastSongId != now.songId || seekChanged || lastNowNanos == 0L || nowNanos < lastNowNanos
        val resultNanos = if (snap) {
            targetNanos
        } else {
            val dtNanos = (nowNanos - lastNowNanos).coerceIn(0L, MAX_FRAME_STEP_NANOS)
            val predictedNanos = smoothedNanos + dtNanos
            val errorNanos = targetNanos - predictedNanos
            if (kotlin.math.abs(errorNanos) >= SNAP_THRESHOLD_NANOS) {
                targetNanos
            } else {
                val maxCorrection = dtNanos / SLEW_DIVISOR
                predictedNanos + errorNanos.coerceIn(-maxCorrection, maxCorrection)
            }
        }
        val maxNanos = now.durationMs.takeIf { it > 0L }?.let { it * 1_000_000L } ?: Long.MAX_VALUE
        val clampedNanos = resultNanos.coerceIn(0L, maxNanos)
        lastSongId = now.songId
        lastPlaying = now.playing
        lastSeekStamp = pendingSeekAtNanos
        lastNowNanos = nowNanos
        smoothedNanos = clampedNanos
        return clampedNanos / 1_000_000L
    }

    companion object {
        private const val SEEK_HOLD_NANOS = 2_000_000_000L
        private const val SEEK_SETTLE_NANOS = 500_000_000L
        private const val SNAP_THRESHOLD_NANOS = 250_000_000L
        private const val MAX_FRAME_STEP_NANOS = 250_000_000L
        private const val SLEW_DIVISOR = 20L // ±5% rate adjustment, always monotonic forward

        fun targetPositionNanos(
            now: NowPlaying,
            receivedAtNanos: Long,
            nowNanos: Long,
            pendingSeekSongId: String? = null,
            pendingSeekPosMs: Long = 0L,
            pendingSeekAtNanos: Long = 0L,
            wallNowMs: Long = System.currentTimeMillis(),
        ): Long {
            val maxNanos = now.durationMs.takeIf { it > 0L }?.let { it * 1_000_000L } ?: Long.MAX_VALUE
            val liveNanos = if (!now.playing) {
                now.positionMs.coerceAtLeast(0L) * 1_000_000L
            } else if (receivedAtNanos > 0L) {
                (now.positionMs.coerceAtLeast(0L) * 1_000_000L + (nowNanos - receivedAtNanos).coerceAtLeast(0L))
                    .coerceAtMost(maxNanos)
            } else {
                now.positionAt(wallNowMs).coerceAtLeast(0L) * 1_000_000L
            }
            val ageNanos = (nowNanos - pendingSeekAtNanos).coerceAtLeast(0L)
            if (pendingSeekSongId != now.songId || pendingSeekAtNanos <= 0L || ageNanos >= SEEK_HOLD_NANOS) {
                return liveNanos
            }
            val optimisticNanos = (pendingSeekPosMs.coerceAtLeast(0L) * 1_000_000L + if (now.playing) ageNanos else 0L)
                .coerceAtMost(maxNanos)
            return if (kotlin.math.abs(liveNanos - optimisticNanos) < SEEK_SETTLE_NANOS) liveNanos else optimisticNanos
        }

        fun targetPositionMs(
            now: NowPlaying,
            receivedAtNanos: Long,
            nowNanos: Long,
            pendingSeekSongId: String? = null,
            pendingSeekPosMs: Long = 0L,
            pendingSeekAtNanos: Long = 0L,
            wallNowMs: Long = System.currentTimeMillis(),
        ): Long = targetPositionNanos(
            now = now,
            receivedAtNanos = receivedAtNanos,
            nowNanos = nowNanos,
            pendingSeekSongId = pendingSeekSongId,
            pendingSeekPosMs = pendingSeekPosMs,
            pendingSeekAtNanos = pendingSeekAtNanos,
            wallNowMs = wallNowMs,
        ) / 1_000_000L
    }
}
