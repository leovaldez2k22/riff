package com.musicglass.desktop.automix

import com.musicglass.desktop.*
import java.io.File
import java.security.MessageDigest

/**
 * Feature 7: Automix measures a streamed song's tempo from what it has loaded, but its record names the bytes, not the
 * song. This second list names the song, by a digest of its id, so that the file does not say what was played.
 */
internal class StreamedTempos(directory: File) {
    private val file = File(directory, "streamed.tsv")
    private val store = DjAnalysisStore(file)
    /** The end of a song says more than its start, so it is not replaced by one. */
    @Synchronized fun note(key: String, envelope: TrackEnvelope, tail: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val beats = envelope.beats?.takeIf { it.confidence >= BEAT_CONFIDENCE } ?: return
        if (key.isEmpty() || !tail && store.read(key) != null) return
        val tone = envelope.key
        store.write(key, DjRecord(beats.bpm, beats.confidence, tone?.let { MusicalKey(it.tonic, it.minor) }, tone?.sureness?.toDouble() ?: 0.0, 0.0, nowMs, 0))
    }
}
internal fun streamedTempos(directory: File): DjAnalysisStore = DjAnalysisStore(File(directory, "streamed.tsv"))
/** Empty for a file or a download: those are known by their own bytes. */
internal fun streamedTempoKey(song: SongItem): String {
    if (song.isLive || song.isEpisode) return ""
    val id = song.accountVideoId() ?: return ""
    return MessageDigest.getInstance("SHA-256").digest("tempo:$id".toByteArray()).take(16).joinToString("") { "%02x".format(it) }
}
