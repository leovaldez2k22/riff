package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.rememberVectorPainter

// Exact canonical Android widget vector geometry; theme colors remain Riff-owned.
internal const val RiffHeartOutlineData="M16.5,3c-1.74,0 -3.41,0.81 -4.5,2.09C10.91,3.81 9.24,3 7.5,3 4.42,3 2,5.42 2,8.5c0,3.78 3.4,6.86 8.55,11.54L12,21.35l1.45,-1.32C18.6,15.36 22,12.28 22,8.5 22,5.42 19.58,3 16.5,3zM12.1,18.55l-0.1,0.1 -0.1,-0.1C7.14,14.24 4,11.39 4,8.5 4,6.5 5.5,5 7.5,5c1.54,0 3.04,0.99 3.57,2.36h1.87C13.46,5.99 14.96,5 16.5,5c2,0 3.5,1.5 3.5,3.5 0,2.89 -3.14,5.74 -7.9,10.05z"
internal const val RiffHeartFilledData="M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z"
internal val RiffHeartOutline=androidx.compose.ui.graphics.vector.PathParser().parsePathString(RiffHeartOutlineData).toPath()
internal val RiffHeartFilled=androidx.compose.ui.graphics.vector.PathParser().parsePathString(RiffHeartFilledData).toPath()

/**
 * Owner, 16 November 2026: like is a heart everywhere, not the phone's star. One composable draws it, so the player
 * bar, the full player, the mini-player, the tray and song rows all share the same shape.
 */
@Composable internal fun RiffLikeIcon(filled:Boolean,tint:Color,modifier:Modifier=Modifier) {
    Image(rememberVectorPainter(if(filled)RiffIcons.likeFilled else RiffIcons.like),
        contentDescription=null,colorFilter=ColorFilter.tint(tint),modifier=modifier)
}
