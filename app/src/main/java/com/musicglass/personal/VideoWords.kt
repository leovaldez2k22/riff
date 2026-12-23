package com.musicglass.personal

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.util.Locale

/** The words under a moving picture. The service writes them as the stream says them; whoever shows the picture reads them. */
internal object VideoWords {
    var line by mutableStateOf("")
    fun say(cues: CueGroup) { line = cues.cues.mapNotNull { it.text?.toString()?.trim()?.ifEmpty { null } }.joinToString("\n") }
}

/** Which of the text tracks [languages] is shown: the phone's language first, English next, else the first there is. */
internal fun wordsTrack(languages: List<String?>, mine: String): Int? {
    fun at(one: String) = languages.indexOfFirst { it != null && Locale.forLanguageTag(it).isO3() == Locale.forLanguageTag(one).isO3() }
    return if (languages.isEmpty()) null else at(mine).takeIf { it >= 0 } ?: at("en").coerceAtLeast(0)
}
private fun Locale.isO3() = runCatching { isO3Language }.getOrDefault(language)

/** Films often come with subtitles that none is marked as first, and the player then shows none at all. */
@OptIn(UnstableApi::class)
internal fun ExoPlayer.chooseWords(tracks: Tracks) {
    if (C.TRACK_TYPE_TEXT in trackSelectionParameters.disabledTrackTypes || tracks.isTypeSelected(C.TRACK_TYPE_TEXT)) return
    val groups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isTrackSupported(0) }
    val one = wordsTrack(groups.map { it.getTrackFormat(0).language }, Locale.getDefault().language) ?: return
    trackSelectionParameters = trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(groups[one].mediaTrackGroup, 0)).build()
}

@Composable internal fun WordsLine(modifier: Modifier = Modifier) {
    val said = VideoWords.line; if (!PlaybackModes.captions || said.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Text(said, color = White, style = if (maxWidth > RiffWords.wideFrom) RiffWords.wide else RiffWords.small, textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = RiffWords.rise).widthIn(max = maxWidth * RiffWords.PART).clip(RoundedCornerShape(RiffWords.corner)).background(RiffWords.box).padding(horizontal = RiffWords.side, vertical = RiffWords.above).testTag("video_words"))
    }
}
