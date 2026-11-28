package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role

/**
 * Audit S3 (owner, 20 November): how far the notice pill sits above the window's bottom edge, below its own 12 dp gap:
 * the visible 72 dp bar (the bar no longer carries a replay pill: owner, 20 November). The mini-player has no bar.
 */
@Suppress("UNUSED_PARAMETER")
internal fun noticeClearance(peak:Long?,main:Boolean)=if(main)RiffPlayerBar.footprint else RiffDesktop.zero

@Composable internal fun ReplayPeakPill(peak:Long,onJump:()->Unit) {
    val at=formatDuration(peak)
    RiffTooltip("Jump to most replayed · $at","Ctrl+Alt+R") {
        Box(Modifier.testTag("replay_peak").clip(RoundedCornerShape(RiffRadius.pill)).background(RiffColors.white.copy(alpha=RiffImmersive.replayPillWash))
            .riffClickable(focusShape=RoundedCornerShape(RiffRadius.pill),role=Role.Button,label="Jump to most replayed · $at",onClick=onJump)
            .heightIn(min=RiffDesktop.screenVerticalInset).padding(horizontal=RiffDesktop.cardInset,vertical=RiffDesktop.detailGap),
            // Owner, 22 November 2026: the label sat in the top corner of the taller pill; it is centred in it.
            contentAlignment=Alignment.Center) {
            RiffText("Most replayed · $at",style=RiffText.subtitle,color=RiffColors.white)
        }
    }
}
