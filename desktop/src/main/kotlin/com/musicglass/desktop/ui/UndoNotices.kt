package com.musicglass.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay

/**
 * R4.21 (G51, M54): one notice pill above the player bar. The message is 15 sp, an available undo is pink, and the
 * pill stays 4 s, or 6 s with Undo, pausing while the pointer is over it. A newer notice cross-fades over the old.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable internal fun RiffNotice(message: String?, undoLabel: String? = null, onUndo: (() -> Unit)? = null,
    onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    var hovered by remember { mutableStateOf(false) }
    val policy = LocalMotionPolicy.current
    val enter = GlassMotion.timed<Float>(GlassMotion.selectionMs, policy)
    val slide = GlassMotion.timed<androidx.compose.ui.unit.IntOffset>(GlassMotion.selectionMs, policy)
    AnimatedVisibility(visible = message != null, modifier = modifier, enter = fadeIn(enter) +
        slideInVertically(slide) { (it * RiffMotionTokens.noticeTravelFraction).toInt() },
        exit = fadeOut(enter) + slideOutVertically(slide) { (it * RiffMotionTokens.noticeTravelFraction).toInt() }) {
        // The last message stays during the exit, so the pill never goes blank before it leaves.
        val shown = remember { mutableStateOf(message.orEmpty()) }
        if (message != null) shown.value = message
        LaunchedEffect(shown.value, hovered) {
            if (!hovered) {
                delay((if (onUndo != null) RiffMotionTokens.noticeUndoMs else RiffMotionTokens.noticeMs).toLong())
                onDismiss()
            }
        }
        Row(Modifier.height(RiffNoticeTokens.height)
            .clip(RoundedCornerShape(RiffRadius.pill)).riffGlass(RiffGlassRole.Chrome, RoundedCornerShape(RiffRadius.pill))
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(shown.value, style = RiffText.body, maxLines = 2,
                modifier = Modifier.widthIn(max = RiffNoticeTokens.messageWidth)
                    .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
            if (onUndo != null && undoLabel != null) RiffText(undoLabel, style = RiffText.body,
                color = RiffColors.pink, modifier = Modifier.riffClickable(
                    role = androidx.compose.ui.semantics.Role.Button, label = undoLabel, onClick = onUndo))
        }
    }
}

/** Which undo a notice offers, if any; the notice's own message stays the host's. */
internal fun noticeUndo(dj:Boolean, playlist:Boolean, download:Boolean, dispatch:HostCommandSink):(() -> Unit)? = when {
    dj -> ({ dispatch(DesktopCommand.Dj(DjAction.Undo)) })
    playlist -> ({ dispatch(DesktopCommand.UndoPlaylistEdit) })
    download -> ({ dispatch(DesktopCommand.UndoDownloadRemoval) })
    else -> null
}
