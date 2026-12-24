package com.musicglass.desktop

import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/** A part of a music video that is not music (feature 58), as SponsorBlock's listeners marked it. */
internal data class TalkPart(val startMs: Long, val endMs: Long)
internal const val TALK_PARTS_CREDIT = "Uses data from SponsorBlock (CC BY-NC-SA 4.0), sponsor.ajay.app"
/** Riff names only the first five letters of the video's fingerprint, which hundreds of videos share, so nobody learns which one plays. */
internal fun talkPartsAddress(videoId: String): String = "https://sponsor.ajay.app/api/skipSegments/" + videoFingerprint(videoId).take(5) + "?category=music_offtopic&actionType=skip"
internal fun videoFingerprint(videoId: String): String = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray()).joinToString("") { "%02x".format(it) }

/** The parts for [videoId] in the answer. A mark made for another cut of the video (3 s longer or shorter) is left out. */
internal fun talkParts(answer: String, videoId: String, durationMs: Long): List<TalkPart> {
    val mine = (Json.parseToJsonElement(answer) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.firstOrNull { (it["videoID"] as? JsonPrimitive)?.contentOrNull == videoId } ?: return emptyList()
    return (mine["segments"] as? JsonArray).orEmpty().mapNotNull { node ->
        val s = node as? JsonObject ?: return@mapNotNull null
        fun word(key: String) = (s[key] as? JsonPrimitive)?.contentOrNull
        if (word("category") != "music_offtopic" || word("actionType") != "skip" || (word("votes")?.toIntOrNull() ?: 0) < 0) return@mapNotNull null
        val marked = ((word("videoDuration")?.toDoubleOrNull() ?: 0.0) * 1000).toLong()
        if (marked > 0 && durationMs > 0 && kotlin.math.abs(marked - durationMs) > 3_000) return@mapNotNull null
        val (from, to) = (s["segment"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }?.takeIf { it.size == 2 } ?: return@mapNotNull null
        TalkPart((from * 1000).toLong().coerceAtLeast(0), (to * 1000).toLong().let { if (durationMs > 0) it.coerceAtMost(durationMs) else it }).takeIf { it.endMs - it.startMs >= 1_000 }
    }.sortedBy { it.startMs }
}
/** Where to go from [atMs], or null: a part already skipped or sought into once is left to play. */
internal fun talkSkip(parts: List<TalkPart>, atMs: Long, durationMs: Long): Pair<TalkPart, Long>? {
    val part = parts.firstOrNull { atMs >= it.startMs && atMs < it.endMs - 500 } ?: return null
    // Talking up to the end: the song ends as it always does, so repeat, Automix and the queue keep their own rules.
    return part to if (durationMs > 0 && part.endMs >= durationMs - 1_500) (durationMs - 300).coerceAtLeast(0) else part.endMs
}

private data class TalkSong(val on: Boolean, val entry: String?, val id: String, val durationMs: Long)
/** Off until it is switched on: it asks a service that is not YouTube. */
internal fun HostContext.observeTalkParts(read: suspend (String) -> String? = openData::read) {
    scope.launch(Dispatchers.IO) {
        state.map { s ->
            val shown = s.asPresented(); val song = shown.currentTrack
            TalkSong(s.skipTalking && s.remoteTargetPeerId == null && !song.isLive && !song.isEpisode, shown.currentEntryId, song.id, song.durationMs)
        }.distinctUntilChanged().collectLatest { song ->
            val id = replayVideoId(song.id)?.substringAfter(':')
            if (!song.on || song.entry == null || id == null || !PLAYABLE_ID.matches(id) || song.durationMs <= 0) return@collectLatest
            val parts = try { read(talkPartsAddress(id))?.let { talkParts(it, id, song.durationMs) } } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null }.orEmpty().toMutableList()
            while (parts.isNotEmpty()) {
                val at = clock.first { c -> c.asPresented().let { it.playing && it.entryId == song.entry && talkSkip(parts, it.positionMs, song.durationMs) != null } }.asPresented().positionMs
                val (part, to) = talkSkip(parts, at, song.durationMs) ?: continue
                parts.remove(part)
                enqueue {
                    if (snapshot.running && snapshot.asPresented().currentEntryId == song.entry && snapshot.loopPart == null) {
                        playback.handle(DesktopCommand.SeekTo(to))
                        mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = "Skipped a part without music")
                    }
                }
            }
        }
    }
}
