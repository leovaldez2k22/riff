package com.musicglass.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay

/**
 * Owner, 10 December 2026 ("make it just like youtube and the phone riff app where fullscreening means the player
 * expands on the screen itself"): a picture's full screen, drawn over the player it came from, with the window filling
 * the screen. A bar along its foot (play, the title, leave full screen) hides after three still seconds while playing;
 * a move brings it back. Esc leaves, Space plays or pauses, a click on the picture plays or pauses.
 */
@Composable
internal fun PictureFullScreen(
    picture: ImageBitmap?,
    title: String,
    playing: Boolean,
    onPlay: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    fallback: @Composable BoxScope.() -> Unit = {},
) {
    val setFull = LocalWindowFullScreen.current
    DisposableEffect(Unit) { setFull(true); onDispose { setFull(false) } }
    val motion = LocalMotionPolicy.current
    val bar = remember { ControlsAutoHide() }
    val focus = remember { FocusRequester() }
    val playingNow by rememberUpdatedState(playing)
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(bar) { while (true) { bar.update(System.currentTimeMillis(), playingNow); delay(FULL_TICK_MS) } }
    Box(
        modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                bar.interaction(System.currentTimeMillis())
                when (event.key) {
                    Key.Escape -> { onClose(); true }
                    Key.Spacebar -> { onPlay(); true }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Move || event.type == PointerEventType.Press) bar.interaction(System.currentTimeMillis())
                    }
                }
            }
            .testTag("picture_full_screen"),
    ) {
        Box(Modifier.fillMaxSize().riffClickable(role = Role.Button, label = if (playing) "Pause" else "Play", hover = HoverKind.None, onClick = onPlay)) {
            if (picture != null) Image(picture, contentDescription = title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else fallback()
        }
        AnimatedVisibility(bar.visible, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)),
            exit = fadeOut(GlassMotion.timed(GlassMotion.selectionMs, motion)), modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = RiffEpisodePlayer.fullShade)))
                    .padding(RiffEpisodePlayer.fullBarPad),
                horizontalArrangement = Arrangement.spacedBy(RiffEpisodePlayer.fullBarGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FullScreenButton(if (playing) RiffIcons.Pause else RiffIcons.Play, if (playing) "Pause" else "Play", "picture_full_play", onPlay)
                RiffText(title, style = RiffEpisodePlayer.title, color = RiffColors.white, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f))
                FullScreenButton(RiffIcons.FullscreenExit, "Leave full screen", "picture_full_close", onClose)
            }
        }
    }
}

@Composable
private fun FullScreenButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.size(RiffEpisodePlayer.touch).clip(CircleShape)
            .background(Color.Black.copy(alpha = RiffEpisodePlayer.fullButtonGround))
            .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) { RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffEpisodePlayer.iconSize)) }
}

private const val FULL_TICK_MS = 250L
