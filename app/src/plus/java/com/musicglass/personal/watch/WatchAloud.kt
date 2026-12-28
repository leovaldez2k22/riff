package com.musicglass.personal.watch

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.R
import com.musicglass.personal.string
import kotlinx.coroutines.delay
import com.musicglass.personal.ownServer
import com.musicglass.personal.mediaIdOf

/** What a video's card offers a screen reader without its menu: the two things that are done most. */
internal fun cardActions(video: WatchVideo, model: WatchModel?): List<CustomAccessibilityAction> = if (model == null || video.upcoming || ownServer(video.id)) emptyList() else listOf(
    CustomAccessibilityAction(string(R.string.watch_play_next)) { model.queue(listOf(video), next = true); true },
    CustomAccessibilityAction(string(R.string.watch_save_later)) { model.save(LATER, video, true); true })

/** The chapter [seconds] is in; -1 before the first. */
internal fun chapterAt(chapters: List<WatchChapter>, seconds: Int): Int = chapters.indexOfLast { it.startSeconds <= seconds }
/** Tells a screen reader which chapter begins. Nobody else hears or sees any of it. */
@Composable internal fun SaysAloud(model: WatchModel) { val context = LocalContext.current; val reader = remember(context) { context.getSystemService(AccessibilityManager::class.java) }; if (!model.choices.on(WatchSwitch.Aloud) || reader?.isTouchExplorationEnabled != true) return
    val video = model.video ?: return; val chapters = model.known?.takeIf { it.video.id == video.id }?.chapters.orEmpty(); var said by remember(video.id) { mutableStateOf("") }; if (chapters.size < 2) return
    LaunchedEffect(video.id, chapters) { var last = Int.MIN_VALUE; while (true) { if (model.playback.state.mediaId == mediaIdOf(video.id)) { val at = chapterAt(chapters, (model.playback.currentPositionMs() / 1000).toInt()); if (at != last && last != Int.MIN_VALUE && at >= 0) said = string(R.string.watch_chapter_x, chapters[at].title); last = at }; delay(CHAPTER_LOOKS_MS) } }
    if (said.isNotEmpty()) Box(Modifier.size(WatchLook.line).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = said }.testTag("watch_aloud")) }
private const val CHAPTER_LOOKS_MS = 1_000L
