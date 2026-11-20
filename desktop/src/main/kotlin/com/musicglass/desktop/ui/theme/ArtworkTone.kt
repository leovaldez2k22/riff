package com.musicglass.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color

/**
 * Recovery R4.8 (M9): the page colour the full player fills itself with. The phone's `readableArtworkTone` was 48 % of
 * the artwork's dominant colour since the owner's 24 October decision; it moves to a new song over `artworkMs`.
 */
internal fun Color.readableTone() = Color(red * RiffImmersive.toneFactor, green * RiffImmersive.toneFactor,
    blue * RiffImmersive.toneFactor)

@Composable
internal fun rememberArtworkTone(track: SongItem): State<Color> {
    val motion = LocalMotionPolicy.current
    val colour by rememberArtworkColour(track)
    return animateColorAsState(colour.readableTone(),
        GlassMotion.timed(GlassMotion.artworkMs, motion), label = "player tone")
}

/** The player's colour for the surfaces above it (the chip faces and the Play pill's text read it). */
internal val LocalPageTint = androidx.compose.runtime.compositionLocalOf { RiffColors.ink }

/** Returns the actual cover colour once cached, retaining the track's known colour during acquisition/failure. */
@Composable internal fun rememberArtworkColour(track:SongItem):State<Color> {
    val repository=LocalArtworkRepository.current
    return produceState(track.dominantColor,track.artworkKey,track.artworkUrl,track.dominantColor,repository) {
        value=track.dominantColor
        if(repository!=null&&(track.artworkKey!=null||track.artworkUrl!=null))try {
            val colour=withContext(Dispatchers.IO) {
                val key=repository.obtain(track.record()).artworkKey
                key?.let{repository.metadata(it)?.dominant}?.let{Color(it)}
            }
            colour?.let{value=it}
        }catch(cancel:CancellationException){throw cancel}catch(_:Exception){value=track.dominantColor}
    }
}

/**
 * Owner, 20 November (bug 6): the top bar's band takes the colour of the album, playlist or artist page under it. A page
 * with a tone registers it here while it is shown; elsewhere the band stays black.
 */
internal class TopBarTone { var color by androidx.compose.runtime.mutableStateOf<Color?>(null) }
internal val LocalTopBarTone = androidx.compose.runtime.staticCompositionLocalOf<TopBarTone?> { null }
@Composable internal fun ShareToneWithTopBar(tone: Color) {
    val bar = LocalTopBarTone.current ?: return
    val latest by androidx.compose.runtime.rememberUpdatedState(tone)
    androidx.compose.runtime.SideEffect { bar.color = tone }
    androidx.compose.runtime.DisposableEffect(bar) { onDispose { if (bar.color == latest) bar.color = null } }
}
