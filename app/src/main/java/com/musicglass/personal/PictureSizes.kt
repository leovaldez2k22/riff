package com.musicglass.personal

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The heights of a video's pictures in a player answer, by number and as YouTube writes them: 1080 as "1080p60". */
internal fun pictureSizes(answer: JsonElement?): Map<Int, String> =
    (((answer as? JsonObject)?.get("streamingData") as? JsonObject)?.get("adaptiveFormats") as? JsonArray).orEmpty()
        .mapNotNull { ((it as? JsonObject)?.get("qualityLabel") as? JsonPrimitive)?.contentOrNull }
        .mapNotNull { label -> label.substringBefore('p').toIntOrNull()?.let { it to label.substringBefore(' ') } }
        .sortedBy { it.second.length }.toMap()

/**
 * What sizes the videos that were asked for have, learned from the very answers they play from. No request of its own
 * is needed, and what is offered is what the player has. Kept for the last [MOST] videos of this session.
 */
internal object PictureSizes {
    private const val MOST = 60
    private val known = mutableStateMapOf<String, Map<Int, String>>()
    private val order = ArrayDeque<String>()

    fun of(videoId: String): Map<Int, String>? = known[videoId]

    fun learn(answer: JsonObject) {
        val id = ((answer["videoDetails"] as? JsonObject)?.get("videoId") as? JsonPrimitive)?.contentOrNull ?: return
        learn(id, pictureSizes(answer))
    }

    /** Answers to different clients differ; together they say what there is. An empty one says nothing. */
    fun learn(videoId: String, sizes: Map<Int, String>) {
        if (sizes.isEmpty()) return
        synchronized(order) {
            Snapshot.withMutableSnapshot {
                known[videoId] = known[videoId].orEmpty() + sizes
                if (videoId !in order) order.addLast(videoId)
                if (order.size > MOST) known.remove(order.removeFirst())
            }
        }
    }
}
