package com.musicglass.personal

import androidx.compose.animation.core.animateDpAsState
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.util.Locale
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.runtime.remember

internal enum class WordsBehind { Box, Shadow, Nothing }
/** How the words are drawn: their size as a share of the usual one, what is behind them, and which of [RiffWords.colours]. */
internal data class WordsLook(val size: Float = 1f, val behind: WordsBehind = WordsBehind.Box, val colour: Int = 0)

/** The words under a moving picture. The service writes them as the stream says them; whoever shows the picture reads them. */
internal object VideoWords {
    var line by mutableStateOf("")
    /** The same in another language, under it. */
    var second by mutableStateOf("")
    /** What stands along the lower edge of the picture, over which the words then rise. */
    var over by mutableStateOf(RiffShell.none)
    var look by mutableStateOf(WordsLook())
    /** How far up the picture they stand, from 0 at its lower edge to 1. */
    var high by mutableFloatStateOf(0f)
    /** Told of the word a finger is put on, with its line; null where words are only to be read. */
    var onWord by mutableStateOf<((line: String, word: String) -> Unit)?>(null)
    /** The language wanted first; empty for the phone's. */
    var language by mutableStateOf("")
    /** What the stream has itself, which of it shows, and which one the user picked. */
    var inStream by mutableStateOf<List<String>>(emptyList())
    var shown by mutableStateOf<Int?>(null)
    var picked by mutableStateOf<Int?>(null)
    fun say(cues: CueGroup) { line = cues.cues.mapNotNull { it.text?.toString()?.trim()?.ifEmpty { null } }.joinToString("\n") }
    fun over() { line = ""; second = ""; picked = null }
}

/** Which of the text tracks [languages] is shown: [mine] first, English next, else the first there is. */
internal fun wordsTrack(languages: List<String?>, mine: String): Int? {
    fun at(one: String) = languages.indexOfFirst { it != null && Locale.forLanguageTag(it).isO3() == Locale.forLanguageTag(one).isO3() }
    return if (languages.isEmpty()) null else at(mine).takeIf { it >= 0 } ?: at("en").coerceAtLeast(0)
}
private fun Locale.isO3() = runCatching { isO3Language }.getOrDefault(language)

/** Films often come with subtitles that none is marked as first, and the player then shows none at all, so Riff picks one. */
@OptIn(UnstableApi::class)
internal fun ExoPlayer.chooseWords(tracks: Tracks = currentTracks) {
    val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isTrackSupported(0) }; val languages = groups.map { it.getTrackFormat(0).language }
    VideoWords.inStream = groups.mapIndexed { at, one -> one.getTrackFormat(0).label ?: languages[at]?.let { Locale.forLanguageTag(it).displayName }.orEmpty() }
    val one = VideoWords.picked?.takeIf { it in groups.indices } ?: wordsTrack(languages, VideoWords.language.ifEmpty { Locale.getDefault().language }); VideoWords.shown = one
    if (one == null || C.TRACK_TYPE_TEXT in trackSelectionParameters.disabledTrackTypes || groups[one].isSelected) return
    trackSelectionParameters = trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(groups[one].mediaTrackGroup, 0)).build()
}

@Composable internal fun WordsLine(modifier: Modifier = Modifier) {
    val first = VideoWords.line; val second = VideoWords.second; if (!PlaybackModes.words || first.isEmpty() && second.isEmpty()) return
    val look = VideoWords.look; val motion = LocalMotionPolicy.current; val over by animateDpAsState(VideoWords.over, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "words rise")
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val style = (if (maxWidth > RiffWords.wideFrom) RiffWords.wide.here(RiffWords.wideKept) else RiffWords.small.here(RiffWords.smallKept)).let { val size = look.size * (maxWidth / RiffWords.tinyUnder).coerceIn(RiffWords.LEAST, 1f); it.copy(fontSize = it.fontSize * size, lineHeight = it.lineHeight * size, shadow = if (look.behind == WordsBehind.Shadow) RiffWords.shadow else null) }
        Column(Modifier.padding(bottom = RiffWords.rise + over + (maxHeight - over) * (VideoWords.high * RiffWords.HIGHEST)).widthIn(max = maxWidth * RiffWords.PART).clip(RoundedCornerShape(RiffWords.corner)).background(if (look.behind == WordsBehind.Box) RiffWords.box else Color.Transparent).padding(horizontal = RiffWords.side, vertical = RiffWords.above).testTag("video_words"),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (first.isNotEmpty()) Text(tapped(first), color = RiffWords.colours.getOrElse(look.colour) { White }, style = style, textAlign = TextAlign.Center)
            if (second.isNotEmpty()) Text(second, color = White.copy(alpha = RiffWords.SECOND), style = style, textAlign = TextAlign.Center)
        }
    }
}

/** The line with every word of it to be tapped, where somebody listens for that. */
@Composable private fun tapped(line: String): AnnotatedString { val tell = VideoWords.onWord ?: return AnnotatedString(line)
    return remember(line, tell) { buildAnnotatedString { append(line); Regex("[\\p{L}\\p{M}\\p{N}'’-]+").findAll(line).forEach { word -> addLink(LinkAnnotation.Clickable("word", TextLinkStyles()) { tell(line, word.value) }, word.range.first, word.range.last + 1) } } } }
