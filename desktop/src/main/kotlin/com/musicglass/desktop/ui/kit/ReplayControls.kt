package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role

/**
 * Audit S3 (owner, 20 November): how far the notice pill sits above the window's bottom edge, below its own 12 dp gap:
 * the visible 72 dp bar, plus the replay pill above it when one shows. The mini-player has no bar.
 */
internal fun noticeClearance(peak:Long?,main:Boolean)=when {
    !main->RiffDesktop.zero
    peak==null->RiffPlayerBar.height
    else->RiffPlayerBar.height+RiffPlayerBar.replayLift
}

@Composable internal fun ReplayPeakPill(peak:Long,onJump:()->Unit) {
    val at=formatDuration(peak)
    RiffTooltip("Jump to most replayed · $at","Ctrl+Alt+R") {
        Box(Modifier.testTag("replay_peak").clip(RoundedCornerShape(RiffRadius.pill)).background(RiffColors.white.copy(alpha=RiffImmersive.replayPillWash))
            .riffClickable(focusShape=RoundedCornerShape(RiffRadius.pill),role=Role.Button,label="Jump to most replayed · $at",onClick=onJump)
            .heightIn(min=RiffDesktop.screenVerticalInset).padding(horizontal=RiffDesktop.cardInset,vertical=RiffDesktop.detailGap)) {
            RiffText("Most replayed · $at",style=RiffText.subtitle,color=RiffColors.white)
        }
    }
}
