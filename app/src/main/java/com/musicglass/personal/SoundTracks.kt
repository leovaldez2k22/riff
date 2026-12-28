package com.musicglass.personal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.concurrent.ConcurrentHashMap

/** One language a video is spoken in: its [id] at YouTube ("de.10"), and what YouTube calls it. */
internal data class SoundTrack(val id: String, val name: String, val original: Boolean, /** Somebody tells what is to be seen. */ val described: Boolean = false)

private val ORIGINAL_WORD = Regex("\\s*\\(?\\boriginal\\b\\)?\\s*$", RegexOption.IGNORE_CASE)
internal fun soundTrackId(format: JsonObject): String? = ((format["audioTrack"] as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull

/** The languages in a player answer, the original first and the others as YouTube lists them; empty where it names none. */
internal fun soundTracks(answer: JsonElement?): List<SoundTrack> =
    (((answer as? JsonObject)?.get("streamingData") as? JsonObject)?.get("adaptiveFormats") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter(::audioFormat)
        .mapNotNull { one -> val id = soundTrackId(one)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = ((one["audioTrack"] as? JsonObject)?.get("displayName") as? JsonPrimitive)?.contentOrNull.orEmpty()
            SoundTrack(id, name.replace(ORIGINAL_WORD, "").ifBlank { name.ifBlank { id.substringBefore('.') } }, ORIGINAL_TAG.containsMatchIn(formatTags(one)) || name.contains("original", true), DESCRIBED_TAG.containsMatchIn(formatTags(one)) || name.contains("descriptive", true)) }
        .groupBy { it.id }.map { (_, same) -> same.firstOrNull { it.original } ?: same.first() }.sortedByDescending { it.original }

private val DESCRIBED_TAG = Regex("(?:^|[:;&])acont=descriptive(?:$|[:;&])")
/** Whether the video of [answer] was filmed all around. */
internal fun roundPicture(answer: JsonObject): Boolean = ((answer["streamingData"] as? JsonObject)?.get("adaptiveFormats") as? JsonArray).orEmpty()
    .any { one -> ((one as? JsonObject)?.get("projectionType") as? JsonPrimitive)?.contentOrNull.let { it != null && it != "RECTANGULAR" } }

/**
 * The languages of the videos that were asked for, learned from the very answers they play from, and the one that was picked
 * for a video. A pick counts for that video alone and goes before what the settings say. Only the full Riff ever picks one.
 */
internal object SoundTracks {
    private const val MOST = 60
    /** [original]: what YouTube gives by itself, so no answer lacks it. */
    data class Pick(val id: String, val original: Boolean)
    private val known = mutableStateMapOf<String, List<SoundTrack>>()
    private val order = ArrayDeque<String>()
    private val picks = ConcurrentHashMap<String, Pick>()
    private val missed = ConcurrentHashMap.newKeySet<String>()

    val none get() = picks.isEmpty()
    fun of(videoId: String): List<SoundTrack>? = known[videoId]
    fun picked(videoId: String?): Pick? = videoId?.let(picks::get)

    fun learn(answer: JsonObject) {
        val id = ((answer["videoDetails"] as? JsonObject)?.get("videoId") as? JsonPrimitive)?.contentOrNull ?: return
        learn(id, soundTracks(answer)); RoundPictures.learn(id, roundPicture(answer))
    }
    /** Answers to different clients differ; together they say what there is. An empty one says nothing. */
    fun learn(videoId: String, tracks: List<SoundTrack>) {
        if (tracks.isEmpty()) return
        synchronized(order) {
            Snapshot.withMutableSnapshot {
                known[videoId] = (known[videoId].orEmpty() + tracks).distinctBy { it.id }.sortedByDescending { it.original }
                if (videoId !in order) order.addLast(videoId)
                if (order.size > MOST) known.remove(order.removeFirst())
            }
        }
    }

    /** Rises with every pick, for the player, which then takes the stream of [changed] anew at the same place. */
    var turn by mutableIntStateOf(0); private set
    @Volatile var changed: String? = null; private set
    /** What was picked earlier, before anything plays. */
    fun remember(videoId: String, pick: Pick) { picks[videoId] = pick }
    fun pick(videoId: String, track: SoundTrack) { val pick = Pick(track.id, track.original); if (picks.put(videoId, pick) == pick) return; missed -= videoId; changed = videoId; turn++ }
    /** The player has the stream of [videoId] as it was picked, or knows that it cannot. */
    fun taken(videoId: String) { if (changed == videoId) changed = null }

    /** The clients are asked for [videoId] from the first one on. */
    fun looks(videoId: String) { missed -= videoId }
    /** An answer had no such language; another client's may. */
    fun misses(videoId: String) { missed += videoId }
    fun missing(videoId: String) = videoId in missed && picks.containsKey(videoId)
    /** The video whose picked language could not be had from anywhere: it plays as it would have without. */
    var lost by mutableStateOf<String?>(null)
    fun giveUp(videoId: String) { picks -= videoId; missed -= videoId; lost = videoId }
}
