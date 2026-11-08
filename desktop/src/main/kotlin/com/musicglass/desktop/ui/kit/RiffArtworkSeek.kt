package com.musicglass.desktop

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

internal fun artworkSeekPosition(position:Long,duration:Long,forward:Boolean,far:Boolean=false)=
    (position+(if(forward)1 else -1)*(if(far)30000L else 5000L)).coerceIn(0,duration.coerceAtLeast(0))

/** Artwork retains Android's left/right double-tap seek while adding keyboard access. */
internal fun Modifier.riffArtworkSeek(position:()->Long,duration:Long,onSeek:(Long)->Unit):Modifier=composed {
    val currentPosition by rememberUpdatedState(position)
    val seek by rememberUpdatedState(onSeek)
    this.riffFocusRing().focusable().pointerHoverIcon(PointerIcon.Hand)
        .semantics {contentDescription="Artwork. Double-click left or right to seek 5 seconds. Arrow keys seek; Shift seeks 30 seconds."}
        .onKeyEvent {event->
            if(event.type==KeyEventType.KeyDown&&event.key in listOf(Key.DirectionLeft,Key.DirectionRight)) {
                seek(artworkSeekPosition(currentPosition(),duration,event.key==Key.DirectionRight,event.isShiftPressed));true
            }else false
        }.pointerInput(duration) {
            detectTapGestures(onDoubleTap={at->seek(artworkSeekPosition(currentPosition(),duration,at.x>=size.width/2f))})
        }
}
