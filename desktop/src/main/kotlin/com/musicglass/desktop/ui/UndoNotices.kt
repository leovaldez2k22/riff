package com.musicglass.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay

/**
 * R4.21 (G51, M54): one notice pill above the player bar. The message is 15 sp, an available undo is pink, and the
 * pill stays 4 s, or 6 s with Undo, pausing while the pointer is over it. A newer notice cross-fades over the old.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable internal fun RiffNotice(message: String?, undoLabel: String? = null, onUndo: (() -> Unit)? = null,
    onDismiss: () -> Unit, modifier: Modifier = Modifier, serial: Long = 0L) {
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
        // G4: each notice has its own full time, even when it says the same as the one before it; none runs once it leaves.
        LaunchedEffect(shown.value, serial, message == null, hovered) {
            if (message != null && !hovered) {
                delay((if (onUndo != null) RiffMotionTokens.noticeUndoMs else 0).coerceAtLeast(noticeReadingMs(message)).toLong())
                onDismiss()
            }
        }
        Row(Modifier.height(RiffNoticeTokens.height)
            .clip(RoundedCornerShape(RiffRadius.pill)).riffGlass(RiffGlassRole.Chrome, RoundedCornerShape(RiffRadius.pill))
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            // B7: a newer notice fades in over the older one, and the pill changes its width with it.
            androidx.compose.animation.AnimatedContent(shown.value,
                transitionSpec = {
                    androidx.compose.animation.ContentTransform(fadeIn(GlassMotion.timed(GlassMotion.menuMs, policy)), fadeOut(GlassMotion.leaving(GlassMotion.menuOutMs, policy)),
                        sizeTransform = androidx.compose.animation.SizeTransform(clip = false) { _, _ -> GlassMotion.timed(GlassMotion.menuMs, policy) })
                }, contentAlignment = Alignment.CenterStart, label = "notice") { words ->
                RiffText(words, style = RiffText.body, maxLines = 2, modifier = Modifier.widthIn(max = RiffNoticeTokens.messageWidth)
                    // On the words themselves, so a screen reader says them; only the newest while two are fading.
                    .semantics { if (words == shown.value) liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
            }
            if (onUndo != null && undoLabel != null) RiffText(undoLabel, style = RiffText.body,
                color = LocalAccent.current, modifier = Modifier.riffClickable(
                    role = androidx.compose.ui.semantics.Role.Button, label = undoLabel, onClick = onUndo).wrapContentHeight())
        }
    }
}

/** 28 December 2026: two lines about a song that would not play were gone before they were read; long words stay longer. */
internal fun noticeReadingMs(words: String): Int = (words.length * 70).coerceIn(RiffMotionTokens.noticeMs, 9_000)

internal const val REMOVED_FROM_QUEUE="Removed from queue"
internal const val QUEUE_REPLACED="Queue replaced"
/** Feature 24: how many replaced queues can be brought back. */
internal const val REPLACED_QUEUES_KEPT=5
internal const val SEARCHES_CLEARED="Recent searches cleared"
internal const val HISTORY_CLEARED="Listening history cleared"
internal const val PLAYLIST_UPDATED="Playlist updated"
internal const val PLAYLIST_DELETED="Playlist deleted"
internal const val DJ_ORDER_APPLIED="DJ order applied"
internal const val DOWNLOAD_REMOVED="Download removed"
/** Android's removed_from_playlist and added_back_at_the_end, word for word. */
internal const val DOWNLOADS_REMOVED="Downloads removed"
internal const val REMOVED_FROM_PLAYLIST="Removed from playlist"
internal const val ADDED_BACK_AT_THE_END="Added back, at the end of the playlist"
internal data class RemovedRemoteEntry(val playlistId:String,val videoId:String,val token:AccountToken)

/**
 * Which undo a notice offers, if any (Feature 26). Only the notice the offer was made with carries it: a later notice
 * about something else shows no Undo, and pressing Undo can never take back a removal the message does not name.
 */
internal fun noticeUndo(snapshot:HostSnapshot, dispatch:HostCommandSink):(() -> Unit)? {
    if(snapshot.notificationMessage==null||snapshot.notificationMessage!=snapshot.undoMessage)return null
    // Each Undo belongs to the words it came with: an older undo state left behind must not answer a newer notice.
    snapshot.undoCommand?.takeIf { it.first == snapshot.undoMessage }?.let { (_, command) -> return { dispatch(command) } }
    return when (snapshot.undoMessage) {
        REMOVED_FROM_PLAYLIST -> snapshot.removedRemoteEntry?.let { entry ->
            { dispatch(DesktopCommand.AccountWrite(AccountWriteAction.AddBackToRemotePlaylist(entry.playlistId, entry.videoId, entry.token))) } }
        DJ_ORDER_APPLIED -> if (snapshot.djUndoAvailable) ({ dispatch(DesktopCommand.Dj(DjAction.Undo)) }) else null
        PLAYLIST_UPDATED, PLAYLIST_DELETED -> if (snapshot.playlistUndoAvailable) ({ dispatch(DesktopCommand.UndoPlaylistEdit) }) else null
        DOWNLOAD_REMOVED -> if (snapshot.pendingDownloadRemoval != null) ({ dispatch(DesktopCommand.UndoDownloadRemoval) }) else null
        DOWNLOADS_REMOVED -> if (snapshot.pendingDownloadRemovals.isNotEmpty()) ({ dispatch(DesktopCommand.UndoDownloadRemoval) }) else null
        REMOVED_FROM_QUEUE -> if (snapshot.lastRemovedQueueItem != null) ({ dispatch(DesktopCommand.UndoQueueAction) }) else null
        QUEUE_REPLACED -> if (snapshot.replacedQueues > 0) ({ dispatch(DesktopCommand.RestoreReplacedQueue) }) else null
        SEARCHES_CLEARED -> if (snapshot.clearedSearches != null) ({ dispatch(DesktopCommand.UndoClearSearchHistory) }) else null
        else -> null
    }
}
