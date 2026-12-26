package com.musicglass.personal.watch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.delay

/** Which of the account's lists have a video, as YouTube said last. It is asked once for each video that is watched for a moment. */
@Stable internal class HeldIn(private val ask: suspend (String) -> Result<List<SaveList>>) {
    private val all = mutableStateMapOf<String, List<SaveList>>()
    fun of(video: String): List<SaveList>? = all[video]
    fun learn(video: String, lists: List<SaveList>) { if (all.size > MOST) all.clear(); all[video] = lists }
    suspend fun look(video: String) { if (video !in all) ask(video).onSuccess { learn(video, it) } }
    private companion object { const val MOST = 60 }
}

/** In how many lists [video] lies, with what was changed just now. 0 also while nobody knows. */
@Composable internal fun heldCount(model: WatchModel, video: WatchVideo): Int {
    if (!model.signedIn) return model.kept(emptyList()) { savedIn(model.owner, video.id) }.count { it.holds }
    if (!watchActs || !isVideoId(video.id)) return 0
    LaunchedEffect(video.id) { delay(SETTLES_MS); model.inLists.look(video.id) }
    return countHeld(model.inLists.of(video.id).orEmpty(), video.id, model.mine.saved)
}
/** [changed]: "list|video", as the user put it in or took it out since. */
internal fun countHeld(lists: List<SaveList>, video: String, changed: Map<String, Boolean>): Int {
    val known = lists.associate { it.id to it.holds }.toMutableMap()
    changed.forEach { (key, on) -> if (key.endsWith("|$video")) known[key.removeSuffix("|$video")] = on }
    return known.count { it.value }
}
/** Watch later first, then those that have the video, and the rest as they came. */
internal fun List<SaveList>.heldFirst(): List<SaveList> = sortedWith(compareByDescending<SaveList> { it.id == LATER }.thenByDescending { it.holds })

/** A video that is left after a moment is not asked about. */
private const val SETTLES_MS = 2_500L
